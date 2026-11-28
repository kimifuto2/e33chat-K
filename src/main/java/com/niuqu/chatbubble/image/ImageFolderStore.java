package com.niuqu.chatbubble.image;

import com.mojang.logging.LogUtils;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import org.slf4j.Logger;

import java.awt.Desktop;
import java.io.File;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.time.Duration;

/**
 * 实例根目录下的固定图片保存夹：<gameDir>/E33Chat/images。
 * 全屏「保存图片」和消息右键「保存」都写到这里，不再弹文件选择框。
 */
public final class ImageFolderStore {
    private static final Logger LOGGER = LogUtils.getLogger();

    private ImageFolderStore() {}

    public static File dir() {
        return FabricLoader.getInstance().getGameDir().resolve("E33Chat/images").toFile();
    }

    public static boolean openDir() {
        try {
            File d = dir();
            if (!d.isDirectory()) d.mkdirs();
            if (!Desktop.isDesktopSupported()) return false;
            Desktop desktop = Desktop.getDesktop();
            if (!desktop.isSupported(Desktop.Action.OPEN)) return false;
            desktop.open(d);
            return true;
        } catch (Throwable t) {
            LOGGER.warn("[e33chat] open image folder failed", t);
            return false;
        }
    }

    /** bytes 已下载好：写盘后打开文件夹；回调在主线程。 */
    public static void saveBytes(byte[] bytes, java.util.function.Consumer<Boolean> done) {
        ImageLoader.executor().execute(() -> {
            boolean ok = write(bytes);
            MinecraftClient.getInstance().execute(() -> {
                if (ok) openDir();
                done.accept(ok);
            });
        });
    }

    /** 从 e33chat:// 媒体或 http(s) 下载原图后写盘；回调在主线程。 */
    public static void saveFromUrl(String url, java.util.function.Consumer<Boolean> done) {
        ImageLoader.executor().execute(() -> {
            boolean ok = false;
            try {
                byte[] body;
                if (url != null && url.startsWith("e33chat://media/")) {
                    body = MediaClient.fetch(url.substring("e33chat://media/".length()));
                } else {
                    HttpResponse<byte[]> resp = ImageLoader.client().send(
                        HttpRequest.newBuilder(URI.create(url))
                            .timeout(Duration.ofSeconds(30)).build(),
                        HttpResponse.BodyHandlers.ofByteArray());
                    body = resp.statusCode() >= 200 && resp.statusCode() < 300 ? resp.body() : null;
                }
                ok = write(body);
            } catch (Throwable t) {
                LOGGER.warn("[e33chat] save image failed: {}", t.toString());
            }
            boolean result = ok;
            MinecraftClient.getInstance().execute(() -> {
                if (result) openDir();
                done.accept(result);
            });
        });
    }

    private static boolean write(byte[] bytes) {
        if (bytes == null || bytes.length == 0 || bytes.length > 16 * 1024 * 1024) return false;
        try {
            File d = dir();
            if (!d.isDirectory() && !d.mkdirs()) return false;
            File dest = new File(d, "image_" + System.currentTimeMillis() + extension(bytes));
            Files.write(dest.toPath(), bytes);
            LOGGER.info("[e33chat] image saved -> {} ({} bytes)", dest.getName(), bytes.length);
            return true;
        } catch (Throwable t) {
            LOGGER.warn("[e33chat] image write failed", t);
            return false;
        }
    }

    private static String extension(byte[] b) {
        if (b.length >= 6 && b[0] == 'G' && b[1] == 'I' && b[2] == 'F') return ".gif";
        if (b.length >= 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P'
            && b[2] == 'N' && b[3] == 'G') return ".png";
        if (b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8) return ".jpg";
        return ".png";
    }
}
