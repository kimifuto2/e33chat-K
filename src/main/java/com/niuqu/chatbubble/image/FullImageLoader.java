package com.niuqu.chatbubble.image;

import com.mojang.logging.LogUtils;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.texture.TextureManager;
import net.minecraft.util.Identifier;

import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * 查看器专用的高清图片加载：与聊天列表的 512px 缩略图分开，最高解码 2048×2048。
 * 只缓存最近 4 张，关闭/淘汰时销毁 GPU 纹理；不参与聊天图片的限流队列（用户主动双击才触发）。
 */
public final class FullImageLoader {
    private static final org.slf4j.Logger LOGGER = LogUtils.getLogger();
    private static final Map<String, ImageEntry> CACHE = new HashMap<>();
    private static final Deque<String> LRU = new ArrayDeque<>();
    private static final int CACHE_CAP = 4;
    private static final int MAX_W = 2048;
    private static final int MAX_H = 2048;
    private static final int MAX_BYTES = 16 * 1024 * 1024;
    private static final int GIF_MAX_W = 1024;
    private static final int GIF_MAX_H = 1024;
    private static final int GIF_MAX_FRAMES = 32;
    private static final long FAILED_RETRY_MS = 120_000L;

    private FullImageLoader() {}

    public static ImageEntry getOrLoad(String url) {
        if (url == null || url.isBlank() || !ImageLoader.isUsableUrl(url)) return null;
        synchronized (CACHE) {
            ImageEntry entry = CACHE.get(url);
            if (entry != null) {
                if (entry.state() == ImageEntry.State.FAILED
                    && System.currentTimeMillis() - entry.failedAtMillis() > FAILED_RETRY_MS) {
                    CACHE.remove(url);
                    entry = null;
                } else {
                    touch(url);
                    return entry;
                }
            }
            entry = new ImageEntry(url);
            CACHE.put(url, entry);
            touch(url);
            startLoad(url, entry);
            return entry;
        }
    }

    private static void touch(String url) {
        synchronized (CACHE) {
            LRU.remove(url);
            LRU.addLast(url);
            while (LRU.size() > CACHE_CAP) {
                String oldest = LRU.peekFirst();
                ImageEntry e = CACHE.get(oldest);
                if (e != null && e.state() == ImageEntry.State.LOADING) {
                    // 正在加载的留在队尾，优先淘汰已完成/失败项
                    LRU.remove(oldest);
                    LRU.addLast(oldest);
                    boolean removed = false;
                    Iterator<String> it = LRU.iterator();
                    while (it.hasNext()) {
                        String u = it.next();
                        ImageEntry x = CACHE.get(u);
                        if (x != null && x.state() != ImageEntry.State.LOADING) {
                            it.remove();
                            CACHE.remove(u);
                            destroyAll(x.textureIds());
                            removed = true;
                            break;
                        }
                    }
                    if (!removed) break;
                } else {
                    LRU.removeFirst();
                    CACHE.remove(oldest);
                    if (e != null) destroyAll(e.textureIds());
                }
            }
        }
    }

    private static void startLoad(String url, ImageEntry entry) {
        CompletableFuture.runAsync(() -> fetch(url, entry), ImageLoader.executor());
    }

    private static void fetch(String url, ImageEntry entry) {
        try {
            byte[] body;
            if (url.startsWith("e33chat://")) {
                body = MediaClient.fetch(url.substring("e33chat://media/".length()));
            } else {
                HttpResponse<byte[]> resp = ImageLoader.client().send(
                    HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(60)).build(),
                    HttpResponse.BodyHandlers.ofByteArray());
                if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
                    entry.markFailed("http " + resp.statusCode());
                    return;
                }
                body = resp.body();
            }
            if (body == null || body.length == 0 || body.length > MAX_BYTES) {
                entry.markFailed("empty or too large");
                return;
            }
            if (GifDecoder.isGif(body)) {
                GifDecoder.DecodedGif gif = GifDecoder.decode(body, GIF_MAX_W, GIF_MAX_H, GIF_MAX_FRAMES);
                if (gif != null && gif.frames().size() > 1) {
                    uploadGif(url, entry, gif);
                    return;
                }
            }
            RasterImageDecoder.DecodedImage decoded = RasterImageDecoder.decode(body);
            if (decoded == null) {
                entry.markFailed("unsupported format");
                return;
            }
            int[] sc = scaled(decoded.width(), decoded.height());
            if (sc[0] != decoded.width() || sc[1] != decoded.height()) {
                NativeImage resized = new NativeImage(NativeImage.Format.RGBA, sc[0], sc[1], false);
                try {
                    decoded.image().resizeSubRectTo(0, 0, decoded.width(), decoded.height(), resized);
                } catch (Throwable t) {
                    resized.close();
                    decoded.image().close();
                    entry.markFailed("scale: " + t);
                    return;
                }
                decoded.image().close();
                decoded = new RasterImageDecoder.DecodedImage(resized, sc[0], sc[1]);
            }
            final RasterImageDecoder.DecodedImage uploaded = decoded;
            MinecraftClient.getInstance().execute(() -> {
                if (entry.state() != ImageEntry.State.LOADING) {
                    uploaded.image().close();
                    return;
                }
                try {
                    Identifier id = Identifier.of("e33chat", "img_full/" + Math.abs(url.hashCode()));
                    TextureManager tm = MinecraftClient.getInstance().getTextureManager();
                    tm.destroyTexture(id);
                    tm.registerTexture(id, new NativeImageBackedTexture(() -> "e33chat_full", uploaded.image()));
                    entry.markLoaded(id, uploaded.image());
                } catch (Throwable t) {
                    uploaded.image().close();
                    entry.markFailed("upload: " + t);
                }
            });
        } catch (Throwable t) {
            LOGGER.warn("[e33chat] full image load failed: {}", url, t);
            entry.markFailed(t.toString());
        }
    }

    private static void uploadGif(String url, ImageEntry entry, GifDecoder.DecodedGif gif) {
        java.util.List<NativeImage> images = new java.util.ArrayList<>(gif.frames().size());
        java.util.List<Integer> delays = new java.util.ArrayList<>(gif.frames().size());
        try {
            for (GifDecoder.Frame frame : gif.frames()) {
                images.add(RasterImageDecoder.fromBufferedImage(frame.image()));
                delays.add(frame.delayMs());
            }
        } catch (Throwable t) {
            for (NativeImage image : images) image.close();
            entry.markFailed("gif convert: " + t);
            return;
        }
        MinecraftClient.getInstance().execute(() -> {
            if (entry.state() != ImageEntry.State.LOADING) {
                for (NativeImage image : images) image.close();
                return;
            }
            try {
                TextureManager tm = MinecraftClient.getInstance().getTextureManager();
                for (Identifier old : entry.textureIds()) tm.destroyTexture(old);
                java.util.List<Identifier> ids = new java.util.ArrayList<>(images.size());
                for (int i = 0; i < images.size(); i++) {
                    Identifier id = Identifier.of("e33chat", "img_full/" + Math.abs(url.hashCode()) + "/f" + i);
                    tm.destroyTexture(id);
                    tm.registerTexture(id, new NativeImageBackedTexture(() -> "e33chat_full_gif", images.get(i)));
                    ids.add(id);
                }
                entry.markLoadedFrames(ids, delays, gif.width(), gif.height());
                LOGGER.info("[e33chat] full gif OK {} -> {} frames {}x{}",
                    url, ids.size(), gif.width(), gif.height());
            } catch (Throwable t) {
                for (NativeImage image : images) image.close();
                entry.markFailed("gif upload: " + t);
            }
        });
    }

    /** 下载原图字节（保存图片按钮用）；回调在渲染线程。 */
    public static void downloadBytes(String url, java.util.function.Consumer<byte[]> callback) {
        if (url == null || url.isBlank() || !ImageLoader.isUsableUrl(url)) {
            callback.accept(null);
            return;
        }
        ImageLoader.executor().execute(() -> {
            byte[] body = null;
            try {
                if (url.startsWith("e33chat://")) {
                    body = MediaClient.fetch(url.substring("e33chat://media/".length()));
                } else {
                    HttpResponse<byte[]> resp = ImageLoader.client().send(
                        HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(60)).build(),
                        HttpResponse.BodyHandlers.ofByteArray());
                    if (resp.statusCode() >= 200 && resp.statusCode() < 300) body = resp.body();
                }
            } catch (Throwable t) {
                LOGGER.warn("[e33chat] image save fetch failed: {}", url, t);
            }
            byte[] out = body;
            MinecraftClient.getInstance().execute(() -> callback.accept(out));
        });
    }

    private static int[] scaled(int w, int h) {
        if (w <= 0 || h <= 0) return new int[]{1, 1};
        if (w <= MAX_W && h <= MAX_H) return new int[]{w, h};
        double s = Math.min((double) MAX_W / w, (double) MAX_H / h);
        return new int[]{Math.max(1, (int) (w * s)), Math.max(1, (int) (h * s))};
    }

    private static void destroy(Identifier id) {
        if (id == null) return;
        MinecraftClient.getInstance().execute(() ->
            MinecraftClient.getInstance().getTextureManager().destroyTexture(id));
    }

    private static void destroyAll(java.util.List<Identifier> ids) {
        if (ids == null || ids.isEmpty()) return;
        MinecraftClient.getInstance().execute(() -> {
            TextureManager tm = MinecraftClient.getInstance().getTextureManager();
            for (Identifier id : ids) tm.destroyTexture(id);
        });
    }
}
