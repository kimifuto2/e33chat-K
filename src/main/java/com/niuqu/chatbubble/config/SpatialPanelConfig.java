package com.niuqu.chatbubble.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Spatial GUI 3D 模式下面板的固定尺寸（逻辑像素）。
 *
 * <p>单独放在 config/e33chat/spatial-panel.json，而不是塞进 ChatBubbleConfig：
 * 这样可以在不重建 jar、也不改动主配置 record 构造链的情况下调尺寸。
 * 配置屏的「面板」页有对应数字框；直接改 JSON 也可以。</p>
 */
public final class SpatialPanelConfig {
    public static final int DEFAULT_WIDTH = 280;
    public static final int DEFAULT_HEIGHT = 240;
    /** 旧版默认值；首次加载到这两个值视为“未自定义”，迁移到新的 280×240。 */
    private static final int LEGACY_DEFAULT_WIDTH = 400;
    private static final int LEGACY_DEFAULT_HEIGHT = 438;
    private static final int MIN = 80;
    private static final int MAX = 2000;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static int width = DEFAULT_WIDTH;
    private static int height = DEFAULT_HEIGHT;
    private static boolean loaded;

    private SpatialPanelConfig() {}

    public static synchronized int width() {
        ensureLoaded();
        return width;
    }

    public static synchronized int height() {
        ensureLoaded();
        return height;
    }

    public static synchronized void save(int newWidth, int newHeight) {
        width = clamp(newWidth);
        height = clamp(newHeight);
        loaded = true;
        Path path = path();
        try {
            Files.createDirectories(path.getParent());
            Data data = new Data();
            data.width = width;
            data.height = height;
            Files.writeString(path, GSON.toJson(data), StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException ignored) {
            // 配置屏保存失败不应影响主配置；下次启动会继续使用内存值之外的值。
        }
    }

    private static void ensureLoaded() {
        if (loaded) return;
        loaded = true;
        Path path = path();
        if (!Files.isRegularFile(path)) return;
        try {
            Data data = GSON.fromJson(Files.readString(path, StandardCharsets.UTF_8), Data.class);
            if (data != null) {
                if (data.width > 0) width = clamp(data.width);
                if (data.height > 0) height = clamp(data.height);
                if (width == LEGACY_DEFAULT_WIDTH && height == LEGACY_DEFAULT_HEIGHT) {
                    width = DEFAULT_WIDTH;
                    height = DEFAULT_HEIGHT;
                }
            }
        } catch (IOException | RuntimeException ignored) {
            // 损坏/旧文件 → 保持默认值。
        }
    }

    private static Path path() {
        return FabricLoader.getInstance().getGameDir()
            .resolve("config").resolve("e33chat").resolve("spatial-panel.json");
    }

    private static int clamp(int value) {
        return Math.max(MIN, Math.min(MAX, value));
    }

    private static final class Data {
        int width = DEFAULT_WIDTH;
        int height = DEFAULT_HEIGHT;
    }
}
