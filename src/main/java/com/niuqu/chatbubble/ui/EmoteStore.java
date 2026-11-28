package com.niuqu.chatbubble.ui;

import com.niuqu.chatbubble.image.ImageLoader;
import com.niuqu.chatbubble.image.RasterImageDecoder;
import com.niuqu.chatbubble.image.MediaClient;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;
import org.slf4j.Logger;

import java.awt.Desktop;
import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Local emote pack: images in &lt;gameDir&gt;/E33Chat/emotes/ (png/jpg/gif).
 * Clicking one sends it through the normal image upload path.
 */
public final class EmoteStore {
    private static final Logger LOGGER = com.mojang.logging.LogUtils.getLogger();
    /** 不再限制数量：文件夹里的全部表情都显示（滚动区承载）。 */
    public static final int EMOTE_MAX = Integer.MAX_VALUE;
    private static final List<File> emotes = new ArrayList<>();
    private static final Map<File, Identifier> textures = new HashMap<>();
    private static int textureSeq;
    private static boolean scanned;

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
                        File dest = new File(d, "saved_" + System.currentTimeMillis() + ext);
                        Files.write(dest.toPath(), body);
                        ok = true;
                        LOGGER.info("[e33chat] emote saved -> {} ({} bytes)", dest.getName(), body.length);
                    }
                }
            } catch (Throwable t) {
                LOGGER.warn("[e33chat] save emote failed: {}", t.toString());
            }
            boolean result = ok;
            MinecraftClient.getInstance().execute(() -> {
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
        HttpResponse<byte[]> resp = ImageLoader.client().send(
            HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(30)).build(),
            HttpResponse.BodyHandlers.ofByteArray());
        return resp.statusCode() >= 200 && resp.statusCode() < 300 ? resp.body() : null;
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
            Identifier tex = Identifier.of("e33chat", "emote_" + (textureSeq++));
            MinecraftClient.getInstance().getTextureManager()
                .registerTexture(tex, new NativeImageBackedTexture(() -> "e33chat_emote", dec.image()));
            textures.put(f, tex);
            return tex;
        } catch (IOException e) {
            LOGGER.warn("[e33chat] emote read failed: {}", f.getName(), e);
            return null;
        }
    }
}
