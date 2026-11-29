package com.niuqu.chatbubble.image;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Locale;

/**
 * URL safety and bounded HTTP body reading for chat-sourced images.
 *
 * <p>Image URLs come from remote chat messages.  A plain {@code http(s)} check is not
 * enough: loopback / private / link-local / metadata addresses and redirects to them
 * would let a message make the client probe a local service.  Every request (including
 * each redirect hop) is resolved and checked here, and bodies are read with a hard cap
 * instead of buffering an untrusted Content-Length first.</p>
 */
public final class ImageUrlPolicy {
    private static final int MAX_REDIRECTS = 5;
    private static final HttpClient CLIENT = HttpClient.newBuilder()
        .version(HttpClient.Version.HTTP_1_1)
        .connectTimeout(Duration.ofSeconds(8))
        .followRedirects(HttpClient.Redirect.NEVER)
        .build();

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

    /** Resolve and validate every address; called immediately before each request hop. */
    private static void verifyResolvedHost(URI uri) throws IOException {
        if (!isHttpUri(uri) || !isSafeHostLiteral(uri.getHost())) {
            throw new IOException("blocked image URL host");
        }
        try {
            InetAddress[] addresses = InetAddress.getAllByName(uri.getHost());
            if (addresses.length == 0) throw new IOException("image URL resolved to no address");
            for (InetAddress address : addresses) {
                if (!isPublicAddress(address)) {
                    throw new IOException("blocked private/local image URL address");
                }
            }
        } catch (UnknownHostException e) {
            throw new IOException("unknown image URL host", e);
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
        int a = b[0] & 0xff, c = b[1] & 0xff, d = b[2] & 0xff, e = b[3] & 0xff;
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
     * GET an image URL with manual, validated redirects and a hard body-size cap.
     * The stream is consumed chunk-by-chunk; an oversized response never becomes a
     * large byte array.
     */
    public static byte[] fetch(String url, int maxBytes, Duration timeout) throws IOException, InterruptedException {
        if (maxBytes <= 0) throw new IllegalArgumentException("maxBytes must be positive");
        URI uri = URI.create(url);
        for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
            verifyResolvedHost(uri);
            HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(timeout)
                .header("User-Agent", "E33Chat/3.2.3")
                .GET()
                .build();
            HttpResponse<InputStream> response = CLIENT.send(request, HttpResponse.BodyHandlers.ofInputStream());
            int status = response.statusCode();
            if (status >= 300 && status < 400) {
                String location = response.headers().firstValue("Location").orElse(null);
                closeQuietly(response.body());
                if (location == null || location.isBlank()) {
                    throw new IOException("image redirect without Location");
                }
                uri = uri.resolve(location);
                continue;
            }
            if (status < 200 || status >= 300) {
                closeQuietly(response.body());
                throw new IOException("image HTTP " + status);
            }
            String length = response.headers().firstValue("Content-Length").orElse(null);
            if (length != null) {
                try {
                    if (Long.parseLong(length) > maxBytes) {
                        closeQuietly(response.body());
                        throw new IOException("image body too large (Content-Length)");
                    }
                } catch (NumberFormatException ignored) {
                    // Untrusted/invalid length: the bounded read below still protects us.
                }
            }
            try (InputStream in = response.body()) {
                return readBounded(in, maxBytes);
            }
        }
        throw new IOException("too many image redirects");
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

    private static void closeQuietly(InputStream in) {
        if (in == null) return;
        try { in.close(); } catch (IOException ignored) {}
    }
}
