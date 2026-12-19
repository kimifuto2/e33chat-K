package com.niuqu.chatbubble.ui;

import com.niuqu.chatbubble.image.ImageLoader;
import com.niuqu.chatbubble.image.ImageUrlPolicy;
import com.niuqu.chatbubble.image.GifDecoder;
import com.niuqu.chatbubble.image.RasterImageDecoder;
import com.niuqu.chatbubble.image.MediaClient;
import com.mojang.blaze3d.platform.NativeImage;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;

import java.awt.Desktop;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Local emote pack: images in &lt;gameDir&gt;/E33Chat/emotes/ (png/jpg/gif).
 * Clicking one sends it through the normal image upload path.
 */
public final class EmoteStore {
    private static final Logger LOGGER = com.mojang.logging.LogUtils.getLogger();
    private static final AtomicLong SAVE_SEQ = new AtomicLong();
    /** 不再限制数量：文件夹里的全部表情都显示（滚动区承载）。 */
    public static final int EMOTE_MAX = Integer.MAX_VALUE;
    private static final List<File> emotes = new ArrayList<>();
    private static final Map<File, Identifier> textures = new HashMap<>();
    /** GIF 表情的多帧缩略图（只在主线程读；帧纹理由工作线程解码后回主线程注册）。 */
    private static final Map<File, GifFrames> gifFrames = new HashMap<>();
    private static final Set<File> gifLoading = ConcurrentHashMap.newKeySet();
    private static final Set<File> gifFailed = ConcurrentHashMap.newKeySet();
    /** 表情格只有 18 逻辑像素，缩略帧到 96px 足够清晰，同时控制解码耗时与显存。 */
    private static final int GIF_THUMB_MAX = 96;
    private static final int GIF_THUMB_FRAMES = 120;
    private static int textureSeq;
    private static boolean scanned;

    private static final class GifFrames {
        final Identifier[] ids;
        final long[] ends;
        final int totalMs;
        GifFrames(Identifier[] ids, long[] ends, int totalMs) {
            this.ids = ids;
            this.ends = ends;
            this.totalMs = totalMs;
        }
        Identifier at(long nowMs) {
            if (ids.length == 0) return null;
            if (ids.length == 1 || totalMs <= 0) return ids[0];
            long t = Math.floorMod(nowMs, totalMs);
            for (int i = 0; i < ends.length && i < ids.length; i++) {
                if (t < ends[i]) return ids[i];
            }
            return ids[ids.length - 1];
        }
    }

    private EmoteStore() {}

    private static boolean legacyMigrated;

    /** 实例根目录下的全局表情文件夹：<gameDir>/E33Chat/emotes。 */
    public static File dir() {
        return FabricLoader.getInstance().getGameDir().resolve("E33Chat/emotes").toFile();
    }

    /** 旧版 config/e33chat/emotes：首次访问时把已有表情无损复制到新目录。 */
    private static File legacyDir() {
        return FabricLoader.getInstance().getConfigDir().resolve("e33chat/emotes").toFile();
    }

    private static void ensureDir() {
        File d = dir();
        if (!d.isDirectory()) d.mkdirs();
        if (legacyMigrated) return;
        legacyMigrated = true;
        File old = legacyDir();
        if (!old.isDirectory() || old.equals(d)) return;
        File[] files = old.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (!isImageFile(f)) continue;
            File dest = new File(d, f.getName());
            if (dest.exists()) continue;
            try {
                java.nio.file.Files.copy(f.toPath(), dest.toPath());
            } catch (Throwable t) {
                LOGGER.warn("[e33chat] migrate emote failed: {}", f.getName(), t);
            }
        }
    }

    public static boolean isImageFile(File f) {
        if (f == null) return false;
        String n = f.getName().toLowerCase();
        return n.endsWith(".png") || n.endsWith(".jpg") || n.endsWith(".jpeg")
            || n.endsWith(".gif");
    }

    private static boolean isImage(File f) { return isImageFile(f); }

    /** Re-scans the emote dir. Called when the panel opens and after edits. */
    public static void refresh() {
        scanned = true;
        emotes.clear();
        ensureDir();
        File d = dir();
        File[] files = d.listFiles();
        if (files != null) {
            // Sort FIRST, then truncate — listFiles() order is unspecified,
            // truncating unsorted would pick a random subset when over the cap.
            for (File f : files) {
                if (isImage(f)) emotes.add(f);
            }
            emotes.sort((a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        }
        textures.keySet().removeIf(f -> !emotes.contains(f));
        gifFrames.keySet().removeIf(f -> !emotes.contains(f));
        gifFailed.removeIf(f -> !emotes.contains(f));
    }

    public static List<File> list() {
        if (!scanned) refresh();
        return emotes;
    }

    /** Copies the file into the emote dir. False when full or invalid. */
    public static boolean add(File f) {
        if (!isImage(f)) return false;
        try {
            File d = dir();
            ensureDir();
            if (!d.isDirectory() && !d.mkdirs()) return false;
            File dest = new File(d, f.getName());
            Files.copy(f.toPath(), dest.toPath(), StandardCopyOption.REPLACE_EXISTING);
            refresh();
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    public static boolean remove(File f) {
        if (f.delete()) {
            refresh();
            return true;
        }
        return false;
    }

    /** Saves clipboard/pasted image bytes into the emote dir. False when full or IO fails. */
    public static boolean addBytes(byte[] png, String name) {
        if (png == null || png.length == 0) return false;
        try {
            File d = dir();
            ensureDir();
            if (!d.isDirectory() && !d.mkdirs()) return false;
            String safe = name.replaceAll("[^A-Za-z0-9._-]", "_");
            if (!safe.endsWith(".png")) safe += ".png";
            File dest = new File(d, safe);
            Files.write(dest.toPath(), png);
            refresh();
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    public static boolean isFull() {
        return false;
    }

    /** 打开全局表情文件夹，由玩家直接把 jpg/png/gif 放进去。 */
    public static boolean openDir() {
        try {
            File d = dir();
            ensureDir();
            if (!d.isDirectory() && !d.mkdirs()) return false;
            if (!Desktop.isDesktopSupported()) return false;
            Desktop desktop = Desktop.getDesktop();
            if (!desktop.isSupported(Desktop.Action.OPEN)) return false;
            desktop.open(d);
            return true;
        } catch (Throwable t) {
            LOGGER.warn("[e33chat] open emote folder failed", t);
            return false;
        }
    }

    /**
     * 右键「保存」：把远端表情（包括服务端媒体与 GIF）原样下载到全局表情文件夹。
     * 下载在工作线程完成，回调在主线程执行。
     */
    public static void saveFromUrl(String url, java.util.function.Consumer<Boolean> done) {
        ImageLoader.executor().execute(() -> {
            boolean ok = false;
            try {
                byte[] body = fetchBytes(url);
                if (body != null && body.length > 0 && body.length <= 16 * 1024 * 1024) {
                    File d = dir();
                    ensureDir();
                    if (d.isDirectory()) {
                        String ext = detectExtension(body);
                        File dest = new File(d, "saved_" + System.currentTimeMillis() + "_"
                            + SAVE_SEQ.incrementAndGet() + ext);
                        Files.write(dest.toPath(), body);
                        ok = true;
                        LOGGER.info("[e33chat] emote saved -> {} ({} bytes)", dest.getName(), body.length);
                    }
                }
            } catch (Throwable t) {
                LOGGER.warn("[e33chat] save emote failed: {}", t.toString());
            }
            boolean result = ok;
            Minecraft.getInstance().execute(() -> {
                // refresh 会改 emotes/textures 两个集合，必须回主线程执行。
                if (result) refresh();
                done.accept(result);
            });
        });
    }

    private static byte[] fetchBytes(String url) throws Exception {
        if (url == null) return null;
        if (url.startsWith("e33chat://media/")) {
            return MediaClient.fetch(url.substring("e33chat://media/".length()));
        }
        return ImageUrlPolicy.fetch(url, 16 * 1024 * 1024, Duration.ofSeconds(30));
    }

    private static String detectExtension(byte[] b) {
        if (b.length >= 6 && b[0] == 'G' && b[1] == 'I' && b[2] == 'F') return ".gif";
        if (b.length >= 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') return ".png";
        if (b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8) return ".jpg";
        return ".png";
    }

    /** Lazily loads the file into a registered texture; null when it fails.
     * Decoding goes through RasterImageDecoder (PNG fast path + ImageIO
     * fallback for jpg/gif). */
    public static Identifier texture(File f) {
        Identifier id = textures.get(f);
        if (id != null) return id;
        if (f.getName().toLowerCase().endsWith(".gif")) queueGifLoad(f);
        try {
            RasterImageDecoder.DecodedImage dec =
                RasterImageDecoder.decode(Files.readAllBytes(f.toPath()));
            if (dec == null) {
                LOGGER.warn("[e33chat] emote decode failed: {}", f.getName());
                return null;
            }
            // NativeImage ownership transfers to the texture; never close it here.
            // Monotonic id: textures.size() reuses ids after removals, which
            // makes registerDynamicTexture return a stale texture for the new file.
            Identifier tex = Identifier.fromNamespaceAndPath("e33chat", "emote_" + (textureSeq++));
            Minecraft.getInstance().getTextureManager()
                .register(tex, new DynamicTexture(() -> "e33chat_emote", dec.image()));
            textures.put(f, tex);
            return tex;
        } catch (IOException e) {
            LOGGER.warn("[e33chat] emote read failed: {}", f.getName(), e);
            return null;
        }
    }

    /**
     * 取表情当前应显示的纹理：普通图片返回静态纹理；GIF 若多帧缩略图已解码完，
     * 按各帧 delay 的累计时间返回当前帧。未解码完/单帧时回退到第一帧静态纹理。
     */
    public static Identifier textureAt(File f, long nowMs) {
        texture(f);
        GifFrames gif = gifFrames.get(f);
        return gif != null ? gif.at(nowMs) : textures.get(f);
    }

    /** 后台解码多帧 GIF（不阻塞渲染线程）；全部帧解码完再回主线程一次注册。 */
    private static void queueGifLoad(File f) {
        if (gifFrames.containsKey(f) || gifFailed.contains(f) || !gifLoading.add(f)) return;
        ImageLoader.executor().execute(() -> {
            List<NativeImage> images = new ArrayList<>();
            int[] delays = null;
            try {
                byte[] bytes = Files.readAllBytes(f.toPath());
                GifDecoder.DecodedGif gif = GifDecoder.decode(bytes, GIF_THUMB_MAX, GIF_THUMB_MAX, GIF_THUMB_FRAMES);
                if (gif == null || gif.frames().size() <= 1) {
                    gifFailed.add(f);
                    gifLoading.remove(f);
                    return;
                }
                delays = new int[gif.frames().size()];
                for (int i = 0; i < gif.frames().size(); i++) {
                    GifDecoder.Frame frame = gif.frames().get(i);
                    images.add(RasterImageDecoder.fromBufferedImage(frame.image()));
                    delays[i] = Math.max(20, frame.delayMs());
                }
            } catch (Throwable t) {
                for (NativeImage image : images) image.close();
                gifFailed.add(f);
                gifLoading.remove(f);
                LOGGER.warn("[e33chat] emote gif decode failed: {}", f.getName(), t);
                return;
            }
            final int[] safeDelays = delays;
            Minecraft.getInstance().execute(() -> registerGifFrames(f, images, safeDelays));
        });
    }

    /** 主线程：把解码后的帧转成动态纹理（NativeImage 所有权交给 DynamicTexture）。 */
    private static void registerGifFrames(File f, List<NativeImage> images, int[] delays) {
        try {
            if (!f.isFile() || gifFrames.containsKey(f) || delays == null || delays.length != images.size()) {
                for (NativeImage image : images) image.close();
                gifLoading.remove(f);
                return;
            }
            Identifier[] ids = new Identifier[images.size()];
            long[] ends = new long[images.size()];
            long total = 0;
            int seq = textureSeq++;
            for (int i = 0; i < images.size(); i++) {
                Identifier id = Identifier.fromNamespaceAndPath("e33chat", "emote_gif_" + seq + "_" + i);
                Minecraft.getInstance().getTextureManager()
                    .register(id, new DynamicTexture(() -> "e33chat_emote_gif", images.get(i)));
                ids[i] = id;
                total += Math.max(20, delays[i]);
                ends[i] = total;
            }
            int totalMs = (int) Math.min(Integer.MAX_VALUE, total);
            gifFrames.put(f, new GifFrames(ids, ends, totalMs));
            textures.putIfAbsent(f, ids[0]);
        } catch (Throwable t) {
            // 仅关闭尚未成功交给纹理管理器的图片由注册失败方负责；避免重复释放。
            LOGGER.warn("[e33chat] emote gif register failed: {}", f.getName(), t);
            gifFailed.add(f);
        } finally {
            gifLoading.remove(f);
        }
    }
}
