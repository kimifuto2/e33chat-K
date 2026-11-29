package com.niuqu.chatbubble.compat;

import com.mojang.logging.LogUtils;
import com.niuqu.chatbubble.ChatBubbleScreen;
import net.fabricmc.loader.api.FabricLoader;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * Optional client-side bridge for Spatial GUI.
 *
 * <p>Spatial GUI only puts a screen on its 3D plane when the screen class is in
 * its global {@code enabledScreens} list (or when its "all screens" option is on).
 * E33Chat's chat screen is not one of the vanilla/container screens Spatial GUI
 * knows about, so without this bridge it stays a normal flat screen until the
 * player finds it in Spatial GUI's Screen Manager and enables it manually.</p>
 *
 * <p>The bridge is intentionally reflection-only: Spatial GUI is an optional
 * dependency, and none of its classes are referenced from E33Chat's constant
 * pool. It also respects an explicit entry in {@code disabledScreens} and never
 * force-enables a screen the user disabled.</p>
 */
public final class SpatialGuiCompat {
    private static final String SPATIAL_MOD_ID = "spatial_gui";
    private static final String SCREEN_CLASS = ChatBubbleScreen.class.getName();
    /** 独立全屏查看器不进入 3D；即使 Spatial 开了 allScreens，也强制保持平面。 */
    private static final String VIEWER_CLASS = "com.niuqu.chatbubble.ui.ImageViewerScreen";
    private static final int MAX_ATTEMPTS = 600;

    private static boolean done;
    private static int attempts;
    private static boolean loggedFailure;

    private SpatialGuiCompat() {}

    /** Called from the client tick loop; cheap after the first successful pass. */
    public static void tick() {
        if (done) return;
        if (!FabricLoader.getInstance().isModLoaded(SPATIAL_MOD_ID)) {
            done = true;
            return;
        }
        if (attempts++ > MAX_ATTEMPTS) {
            done = true;
            return;
        }
        try {
            // Wait until Spatial GUI has finished its own client initializer and
            // loaded its config, otherwise we'd save a config built from defaults.
            Class<?> client = Class.forName("org.tastytrash.spatialGUI.client.SpatialGUIClient");
            Object renderer = client.getMethod("renderer").invoke(null);
            if (renderer == null) return;

            Class<?> guiClass = Class.forName("org.tastytrash.spatialGUI.SpatialGUI");
            Object guiConfig = guiClass.getField("config").get(null);
            if (guiConfig == null) return;

            Class<?> configClass = guiConfig.getClass();
            Field enabledField = configClass.getField("enabledScreens");
            Field disabledField = configClass.getField("disabledScreens");
            Field seenField = configClass.getField("seenScreens");

            List<String> enabled = asMutableList(enabledField.get(guiConfig));
            List<String> disabled = asMutableList(disabledField.get(guiConfig));
            List<String> seen = asMutableList(seenField.get(guiConfig));

            boolean changed = false;
            if (!disabled.contains(VIEWER_CLASS)) {
                disabled.add(VIEWER_CLASS);
                disabledField.set(guiConfig, disabled);
                changed = true;
            }
            if (disabled.contains(SCREEN_CLASS)) {
                if (changed) saveConfig(guiConfig);
                done = true;
                LogUtils.getLogger().info("[e33chat] Spatial GUI: chat screen is explicitly disabled; leaving it flat");
                return;
            }

            if (!enabled.contains(SCREEN_CLASS)) {
                enabled.add(SCREEN_CLASS);
                enabledField.set(guiConfig, enabled);
                changed = true;
            }
            if (!seen.contains(SCREEN_CLASS)) {
                seen.add(SCREEN_CLASS);
                seenField.set(guiConfig, seen);
                changed = true;
            }

            if (changed) saveConfig(guiConfig);
            done = true;
            LogUtils.getLogger().info("[e33chat] Spatial GUI: chat screen registered for 3D rendering"
                + (changed ? "" : " (already enabled)"));
        } catch (Throwable t) {
            if (!loggedFailure) {
                loggedFailure = true;
                LogUtils.getLogger().info("[e33chat] Spatial GUI bridge not available yet: "
                    + t.getClass().getSimpleName() + ": " + t.getMessage());
            }
            // Keep retrying for a few seconds: mod initializers and config loading
            // are not ordered relative to E33Chat's first client ticks.
        }
    }


    private static void saveConfig(Object guiConfig) throws Exception {
        Class<?> configHandler = Class.forName("org.tastytrash.spatialGUI.config.SpatialGUIConfig");
        Object handler = configHandler.getField("HANDLER").get(null);
        Method save;
        try {
            save = Class.forName("dev.isxander.yacl3.config.v2.api.ConfigClassHandler")
                .getMethod("save");
        } catch (Throwable ignored) {
            save = handler.getClass().getMethod("save");
        }
        save.invoke(handler);
    }

    /** Whether Spatial GUI is currently rendering this exact E33Chat screen in 3D. */
    public static boolean isSpatialScreen(Object screen) {
        if (screen == null || !FabricLoader.getInstance().isModLoaded(SPATIAL_MOD_ID)) return false;
        try {
            Class<?> api = Class.forName("org.tastytrash.spatialGUI.api.SpatialGUIAPI");
            Object active = api.getMethod("isActive").invoke(null);
            if (Boolean.TRUE.equals(active)) {
                return api.getMethod("getCurrentScreen").invoke(null) == screen;
            }
            // BEFORE_INIT may run before the API reports active; ask the same
            // predicate Spatial GUI itself uses, but never override its on/off switch.
            Class<?> client = Class.forName("org.tastytrash.spatialGUI.client.SpatialGUIClient");
            Object enabled = client.getMethod("isEnabled").invoke(null);
            if (!Boolean.TRUE.equals(enabled)) return false;
            for (Method m : client.getMethods()) {
                if (!m.getName().equals("shouldHookScreen") || m.getParameterCount() != 1) continue;
                if (!m.getParameterTypes()[0].isInstance(screen)) continue;
                return Boolean.TRUE.equals(m.invoke(null, screen));
            }
            return false;
        } catch (Throwable ignored) {
            return false;
        }
    }

    @SuppressWarnings("unchecked")
    private static List<String> asMutableList(Object value) {
        if (value instanceof List<?> list) return new ArrayList<>((List<String>) list);
        return new ArrayList<>();
    }
}
