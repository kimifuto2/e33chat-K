package com.niuqu.chatbubble.image;

import javax.net.ssl.SNIHostName;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicLong;

/**
 * URL safety and bounded HTTP body reading for chat-sourced images.
 *
 * <p>Image URLs come from remote chat messages.  A plain {@code http(s)} check is not
 * enough: loopback / private / link-local / metadata addresses and redirects to them
 * would let a message make the client probe a local service.  Every request (including
 * each redirect hop) is resolved, checked, and then **connected to the checked IP**
 * (no second DNS lookup), and bodies are read with a hard cap instead of buffering an
 * untrusted Content-Length first.</p>
 *
 * <p>This intentionally uses a tiny HTTP/1.1 client instead of {@link java.net.http.HttpClient}:
 * the JDK client always resolves the hostname again at connect time, which leaves a DNS
 * rebinding window between validation and connection.</p>
 */
public final class ImageUrlPolicy {
    private static final int MAX_REDIRECTS = 5;
    private static final int MAX_HEADER_BYTES = 64 * 1024;
    private static final int MAX_LINE_BYTES = 8 * 1024;
    /** Chunked bodies may legitimately use many chunks, but not one byte per chunk. */
    private static final int MAX_CHUNKS = 64 * 1024;
    /** Total bytes spent on chunk sizes/extensions, independent of the decoded body size. */
    private static final int MAX_CHUNK_METADATA_BYTES = 1024 * 1024;
    private static final SSLSocketFactory SSL_FACTORY;
    private static final ScheduledExecutorService DEADLINE_CLOSER =
        Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "e33chat-image-deadline");
            t.setDaemon(true);
            return t;
        });
    /**
     * DNS is a blocking native call; run it off the image worker pool with a timeout.
     * A pool uses a synchronous queue, so a saturated resolver fails fast instead of
     * accumulating an unbounded queue. A short burst only gets "resolver busy"; a pool
     * is replaced only when one of its active lookups outlives that lookup's own request
     * deadline. A retired pool stops counting against the budget once its threads exit.
     */
    private static final Object DNS_LOCK = new Object();
    private static final int DNS_THREADS = 2;
    private static final int MAX_RETIRED_DNS_POOLS = 7;
    private static final List<DnsPool> RETIRED_DNS_POOLS = new ArrayList<>();
    private static volatile DnsPool dnsPool = new DnsPool(0);
    private static int dnsGeneration;

    static {
        try {
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(null, null, null);
            SSL_FACTORY = context.getSocketFactory();
        } catch (Exception e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private ImageUrlPolicy() {}

    /** Cheap check used by rendering/layout code; DNS is intentionally not resolved here. */
    public static boolean isUsableHttpUrl(String url) {
        if (url == null || url.isBlank()) return false;
        try {
            URI uri = URI.create(url);
            return isHttpUri(uri) && isSafeHostLiteral(uri.getHost());
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static boolean isHttpUri(URI uri) {
        if (uri == null || uri.getHost() == null || uri.getUserInfo() != null) return false;
        String scheme = uri.getScheme();
        if (scheme == null) return false;
        scheme = scheme.toLowerCase(Locale.ROOT);
        return scheme.equals("http") || scheme.equals("https");
    }

    /** Reject obvious local/metadata hostnames and private IP literals without doing DNS. */
    private static boolean isSafeHostLiteral(String host) {
        if (host == null || host.isBlank()) return false;
        String h = host.toLowerCase(Locale.ROOT);
        if (h.equals("localhost") || h.endsWith(".localhost")
            || h.endsWith(".local") || h.endsWith(".internal")
            || h.equals("metadata.google.internal")) {
            return false;
        }
        if (h.startsWith("[") && h.endsWith("]")) h = h.substring(1, h.length() - 1);
        if (!looksLikeIpLiteral(h)) {
            return true; // hostname: final DNS check happens on the worker thread
        }
        try {
            return isPublicAddress(InetAddress.getByName(h));
        } catch (UnknownHostException e) {
            return false;
        }
    }

    private static boolean looksLikeIpLiteral(String host) {
        if (host.indexOf(':') >= 0) return true; // IPv6
        if (host.isEmpty()) return false;
        for (int i = 0; i < host.length(); i++) {
            char c = host.charAt(i);
            if ((c < '0' || c > '9') && c != '.') return false;
        }
        return true;
    }

    private static final class DnsPool {
        final ThreadPoolExecutor executor;
        final AtomicLong taskSeq = new AtomicLong();
        final Map<Long, Long> activeDeadlines = new ConcurrentHashMap<>();

        DnsPool(int generation) {
            this.executor = new ThreadPoolExecutor(DNS_THREADS, DNS_THREADS, 0L, TimeUnit.MILLISECONDS,
                new SynchronousQueue<>(), r -> {
                    Thread t = new Thread(r, "e33chat-image-dns-" + generation);
                    t.setDaemon(true);
                    return t;
                }, new ThreadPoolExecutor.AbortPolicy());
        }

        Future<InetAddress[]> submit(String host, long deadlineNanos) {
            long taskId = taskSeq.incrementAndGet();
            activeDeadlines.put(taskId, deadlineNanos);
            try {
                return executor.submit(() -> {
                    try {
                        return InetAddress.getAllByName(host);
                    } finally {
                        activeDeadlines.remove(taskId);
                    }
                });
            } catch (RejectedExecutionException e) {
                activeDeadlines.remove(taskId);
                throw e;
            }
        }

        boolean stuck(long nowNanos) {
            for (long deadline : activeDeadlines.values()) {
                if (nowNanos - deadline >= 0) return true;
            }
            return false;
        }
    }

    private static Future<InetAddress[]> submitDns(String host, long deadlineNanos) throws IOException {
        ensureTime(deadlineNanos);
        for (int attempt = 0; attempt <= MAX_RETIRED_DNS_POOLS + 2; attempt++) {
            DnsPool pool = dnsPool;
            try {
                return pool.submit(host, deadlineNanos);
            } catch (RejectedExecutionException e) {
                synchronized (DNS_LOCK) {
                    if (dnsPool != pool) continue;
                    if (!pool.stuck(System.nanoTime())) {
                        throw new IOException("image DNS resolver busy", e);
                    }
                    RETIRED_DNS_POOLS.removeIf(p -> p.executor.isTerminated());
                    if (RETIRED_DNS_POOLS.size() >= MAX_RETIRED_DNS_POOLS) {
                        throw new IOException("image DNS resolver exhausted", e);
                    }
                    RETIRED_DNS_POOLS.add(pool);
                    pool.executor.shutdownNow();
                    dnsPool = new DnsPool(++dnsGeneration);
                }
            }
        }
        throw new IOException("image DNS resolver exhausted");
    }

    /** Resolve, validate every address, and return the pinned address used for the connection. */
    private static InetAddress verifyResolvedHost(URI uri, long deadlineNanos) throws IOException {
        if (!isHttpUri(uri) || !isSafeHostLiteral(uri.getHost())) {
            throw new IOException("blocked image URL host");
        }
        Future<InetAddress[]> lookup = submitDns(uri.getHost(), deadlineNanos);
        try {
            InetAddress[] addresses = lookup.get(remainingMillis(deadlineNanos, 120_000), TimeUnit.MILLISECONDS);
            if (addresses.length == 0) throw new IOException("image URL resolved to no address");
            for (InetAddress address : addresses) {
                if (!isPublicAddress(address)) {
                    throw new IOException("blocked private/local image URL address");
                }
            }
            return addresses[0];
        } catch (SocketTimeoutException e) {
            // remainingMillis() may throw after the Future was submitted; cancel it here too.
            lookup.cancel(true);
            throw e;
        } catch (TimeoutException e) {
            lookup.cancel(true);
            throw new SocketTimeoutException("image DNS deadline exceeded");
        } catch (InterruptedException e) {
            lookup.cancel(true);
            Thread.currentThread().interrupt();
            throw new IOException("image DNS interrupted", e);
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof UnknownHostException) {
                throw new IOException("unknown image URL host", cause);
            }
            throw new IOException("image DNS resolution failed", cause);
        }
    }

    private static boolean isPublicAddress(InetAddress address) {
        if (address == null
            || address.isAnyLocalAddress()
            || address.isLoopbackAddress()
            || address.isLinkLocalAddress()
            || address.isSiteLocalAddress()
            || address.isMulticastAddress()) {
            return false;
        }
        byte[] b = address.getAddress();
        if (b.length == 4) return isPublicIpv4(b);
        if (b.length == 16) {
            // IPv4-mapped IPv6 ::ffff:a.b.c.d
            boolean mapped = true;
            for (int i = 0; i < 10; i++) if (b[i] != 0) { mapped = false; break; }
            if (mapped && (b[10] & 0xff) == 0xff && (b[11] & 0xff) == 0xff) {
                return isPublicIpv4(new byte[]{b[12], b[13], b[14], b[15]});
            }
            // fc00::/7 unique-local, fe80::/10 link-local, ff00::/8 multicast.
            int first = b[0] & 0xff;
            if ((first & 0xfe) == 0xfc) return false;
            if (first == 0xfe && (b[1] & 0xc0) == 0x80) return false;
            if (first == 0xff) return false;
        }
        return true;
    }

    private static boolean isPublicIpv4(byte[] b) {
        int a = b[0] & 0xff, c = b[1] & 0xff, d = b[2] & 0xff;
        if (a == 0 || a == 10 || a == 127) return false;
        if (a == 100 && c >= 64 && c <= 127) return false; // 100.64/10 CGNAT
        if (a == 169 && c == 254) return false;             // link-local / cloud metadata
        if (a == 172 && c >= 16 && c <= 31) return false;
        if (a == 192 && c == 168) return false;
        if (a == 192 && c == 0 && (d == 0 || d == 2)) return false;
        if (a == 198 && (c == 18 || c == 19)) return false;
        if (a == 198 && c == 51 && d == 100) return false;
        if (a == 203 && c == 0 && d == 113) return false;
        if (a >= 224) return false; // multicast / reserved
        return true;
    }

    /**
     * GET an image URL with manual, validated redirects, a pinned address per hop, and a
     * hard body-size cap.  The stream is consumed chunk-by-chunk; an oversized response
     * never becomes a large byte array.
     */
    public static byte[] fetch(String url, int maxBytes, Duration timeout) throws IOException {
        if (maxBytes <= 0) throw new IllegalArgumentException("maxBytes must be positive");
        long timeoutMs = Math.max(1_000L, Math.min(120_000L, timeout.toMillis()));
        long deadlineNanos = System.nanoTime() + timeoutMs * 1_000_000L;
        URI uri = URI.create(url);
        for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
            ensureTime(deadlineNanos);
            InetAddress pinned = verifyResolvedHost(uri, deadlineNanos);
            Response response = request(uri, pinned, maxBytes, deadlineNanos);
            if (response.status >= 300 && response.status < 400) {
                String location = response.headers.get("location");
                if (location == null || location.isBlank()) {
                    throw new IOException("image redirect without Location");
                }
                uri = uri.resolve(location.trim());
                continue;
            }
            if (response.status < 200 || response.status >= 300) {
                throw new IOException("image HTTP " + response.status);
            }
            return response.body;
        }
        throw new IOException("too many image redirects");
    }

    private static Response request(URI uri, InetAddress pinned, int maxBytes, long deadlineNanos)
        throws IOException {
        boolean https = "https".equalsIgnoreCase(uri.getScheme());
        int port = uri.getPort() > 0 ? uri.getPort() : (https ? 443 : 80);
        String host = uri.getHost();
        if (host == null) throw new IOException("image URL has no host");
        boolean ipv6 = host.indexOf(':') >= 0;
        String bareHost = (host.startsWith("[") && host.endsWith("]"))
            ? host.substring(1, host.length() - 1) : host;

        Socket raw = new Socket();
        Socket socket = raw;
        ScheduledFuture<?> deadlineTask = null;
        try {
            deadlineTask = DEADLINE_CLOSER.schedule(() -> {
                try { raw.close(); } catch (IOException ignored) {}
            }, remainingMillis(deadlineNanos, 120_000), TimeUnit.MILLISECONDS);
            raw.connect(new InetSocketAddress(pinned, port), remainingMillis(deadlineNanos, 8_000));
            raw.setSoTimeout(remainingMillis(deadlineNanos, 120_000));
            if (https) {
                SSLSocket ssl = (SSLSocket) SSL_FACTORY.createSocket(raw, bareHost, port, true);
                SSLParameters params = ssl.getSSLParameters();
                params.setEndpointIdentificationAlgorithm("HTTPS");
                if (!looksLikeIpLiteral(bareHost)) {
                    params.setServerNames(List.of(new SNIHostName(bareHost)));
                }
                ssl.setSSLParameters(params);
                ssl.setSoTimeout(remainingMillis(deadlineNanos, 120_000));
                ssl.startHandshake();
                ensureTime(deadlineNanos);
                socket = ssl;
            }
            String path = uri.getRawPath();
            if (path == null || path.isEmpty()) path = "/";
            if (uri.getRawQuery() != null) path += "?" + uri.getRawQuery();
            String hostHeader = (ipv6 ? "[" + bareHost + "]" : bareHost);
            if ((https && port != 443) || (!https && port != 80)) hostHeader += ":" + port;
            String request = "GET " + path + " HTTP/1.1\r\n"
                + "Host: " + hostHeader + "\r\n"
                + "User-Agent: E33Chat/3.2.3\r\n"
                + "Accept-Encoding: identity\r\n"
                + "Connection: close\r\n\r\n";
            OutputStream out = socket.getOutputStream();
            out.write(request.getBytes(StandardCharsets.ISO_8859_1));
            out.flush();

            BufferedInputStream in = new BufferedInputStream(
                new DeadlineInputStream(socket.getInputStream(), socket, deadlineNanos));
            int status;
            Map<String, String> headers;
            while (true) {
                String statusLine = readLine(in);
                if (statusLine == null) throw new EOFException("empty image HTTP response");
                String[] parts = statusLine.split(" ", 3);
                if (parts.length < 2) throw new IOException("bad image HTTP status line");
                try {
                    status = Integer.parseInt(parts[1]);
                } catch (NumberFormatException e) {
                    throw new IOException("bad image HTTP status code", e);
                }
                headers = readHeaders(in);
                if (status < 100 || status >= 200) break;
            }

            if (status < 200 || status >= 300) {
                return new Response(status, headers, new byte[0]);
            }
            long declared = -1;
            String length = headers.get("content-length");
            if (length != null) {
                try {
                    declared = Long.parseLong(length.trim());
                } catch (NumberFormatException e) {
                    throw new IOException("bad image Content-Length", e);
                }
                if (declared < 0) throw new IOException("bad image Content-Length");
                if (declared > maxBytes) throw new IOException("image body too large (Content-Length)");
            }
            byte[] body;
            String transfer = headers.get("transfer-encoding");
            if (transfer != null && transfer.toLowerCase(Locale.ROOT).contains("chunked")) {
                body = readChunked(in, maxBytes);
            } else if (declared >= 0) {
                body = readExact(in, (int) declared, maxBytes);
            } else {
                body = readBounded(in, maxBytes);
            }
            if (body.length == 0) throw new IOException("empty image body");
            return new Response(status, headers, body);
        } finally {
            if (deadlineTask != null) deadlineTask.cancel(false);
            try { socket.close(); } catch (IOException ignored) {}
            if (socket != raw) {
                try { raw.close(); } catch (IOException ignored) {}
            }
        }
    }

    private record Response(int status, Map<String, String> headers, byte[] body) {}

    private static void ensureTime(long deadlineNanos) throws SocketTimeoutException {
        if (System.nanoTime() - deadlineNanos >= 0) {
            throw new SocketTimeoutException("image request deadline exceeded");
        }
    }

    private static int remainingMillis(long deadlineNanos, int capMillis) throws SocketTimeoutException {
        long remaining = deadlineNanos - System.nanoTime();
        if (remaining <= 0) throw new SocketTimeoutException("image request deadline exceeded");
        long millis = (remaining + 999_999L) / 1_000_000L;
        return (int) Math.max(1L, Math.min(capMillis, millis));
    }

    /**
     * Re-arms SO_TIMEOUT before every blocking read so a server that trickles one byte
     * just before each timeout cannot extend a request beyond the caller's deadline.
     */
    private static final class DeadlineInputStream extends FilterInputStream {
        private final Socket socket;
        private final long deadlineNanos;

        DeadlineInputStream(InputStream in, Socket socket, long deadlineNanos) {
            super(in);
            this.socket = socket;
            this.deadlineNanos = deadlineNanos;
        }

        private void arm() throws IOException {
            socket.setSoTimeout(remainingMillis(deadlineNanos, 120_000));
        }

        @Override
        public int read() throws IOException {
            arm();
            return super.read();
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            arm();
            return super.read(b, off, len);
        }
    }

    private static Map<String, String> readHeaders(InputStream in) throws IOException {
        Map<String, String> headers = new LinkedHashMap<>();
        int total = 0;
        while (true) {
            String line = readLine(in);
            if (line == null) throw new EOFException("truncated image HTTP headers");
            if (line.isEmpty()) return headers;
            total += line.length();
            if (total > MAX_HEADER_BYTES) throw new IOException("image HTTP headers too large");
            int colon = line.indexOf(':');
            if (colon <= 0) continue;
            String name = line.substring(0, colon).trim().toLowerCase(Locale.ROOT);
            String value = line.substring(colon + 1).trim();
            headers.put(name, headers.containsKey(name) ? headers.get(name) + "," + value : value);
        }
    }

    private static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(128);
        int b;
        while ((b = in.read()) != -1) {
            if (b == '\n') {
                byte[] bytes = out.toByteArray();
                int length = bytes.length;
                if (length > 0 && bytes[length - 1] == '\r') length--;
                return new String(bytes, 0, length, StandardCharsets.ISO_8859_1);
            }
            out.write(b);
            if (out.size() > MAX_LINE_BYTES) throw new IOException("image HTTP line too long");
        }
        return out.size() == 0 ? null : out.toString(StandardCharsets.ISO_8859_1);
    }

    private static byte[] readExact(InputStream in, int length, int maxBytes) throws IOException {
        if (length < 0 || length > maxBytes) throw new IOException("image body too large");
        byte[] out = new byte[length];
        int offset = 0;
        while (offset < length) {
            int n = in.read(out, offset, length - offset);
            if (n == -1) throw new EOFException("truncated image body");
            offset += n;
        }
        return out;
    }

    static byte[] readChunked(InputStream in, int maxBytes) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(Math.min(maxBytes, 8192));
        byte[] transfer = new byte[8192];
        int chunks = 0;
        long metadataBytes = 0;
        while (true) {
            String line = readLine(in);
            if (line == null) throw new EOFException("truncated image chunks");
            metadataBytes += line.length() + 2L;
            if (metadataBytes > MAX_CHUNK_METADATA_BYTES) {
                throw new IOException("too much image chunk metadata");
            }
            int semicolon = line.indexOf(';');
            String sizeText = (semicolon >= 0 ? line.substring(0, semicolon) : line).trim();
            int size;
            try {
                size = Integer.parseInt(sizeText, 16);
            } catch (NumberFormatException e) {
                throw new IOException("bad image chunk size", e);
            }
            if (size < 0) throw new IOException("bad image chunk size");
            if (size == 0) return out.toByteArray();
            if (++chunks > MAX_CHUNKS) throw new IOException("too many image chunks");
            if ((long) out.size() + size > maxBytes) throw new IOException("image body too large");
            int remaining = size;
            while (remaining > 0) {
                int n = in.read(transfer, 0, Math.min(transfer.length, remaining));
                if (n == -1) throw new EOFException("truncated image chunk");
                out.write(transfer, 0, n);
                remaining -= n;
            }
            String end = readLine(in);
            if (end == null || !end.isEmpty()) throw new IOException("bad image chunk terminator");
            metadataBytes += end.length() + 2L;
            if (metadataBytes > MAX_CHUNK_METADATA_BYTES) {
                throw new IOException("too much image chunk metadata");
            }
        }
    }

    static byte[] readBounded(InputStream in, int maxBytes) throws IOException {
        if (in == null) throw new IOException("empty image body");
        ByteArrayOutputStream out = new ByteArrayOutputStream(Math.min(maxBytes, 8192));
        byte[] buffer = new byte[8192];
        int total = 0;
        int n;
        while ((n = in.read(buffer)) != -1) {
            total += n;
            if (total > maxBytes) throw new IOException("image body too large");
            out.write(buffer, 0, n);
        }
        if (total == 0) throw new IOException("empty image body");
        return out.toByteArray();
    }
}
