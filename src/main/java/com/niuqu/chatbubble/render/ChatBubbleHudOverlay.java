package com.niuqu.chatbubble.render;
import com.niuqu.chatbubble.ChatBubbleClientSetup;
import com.niuqu.chatbubble.store.ChatMessageStore;
import com.niuqu.chatbubble.ChatBubbleScreen;
import com.niuqu.chatbubble.compat.SpatialGuiCompat;
import com.niuqu.chatbubble.ChatBubbleMod;
import com.niuqu.chatbubble.texture.UiTextureManager;
import com.niuqu.chatbubble.texture.ColoredTextureRenderer;
import com.niuqu.chatbubble.config.ChatBubbleConfig;
import com.niuqu.chatbubble.render.ChatBubbleTheme;
import com.niuqu.chatbubble.render.Appearance;

import com.mojang.blaze3d.systems.RenderSystem;
import com.niuqu.chatbubble.chat.notification.MentionNotificationBanner;
import com.niuqu.chatbubble.chat.notification.MusicIslandBanner;
import com.niuqu.chatbubble.config.ChatBubbleConfig;
import java.util.List;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.client.gui.widget.ButtonWidget;

public class ChatBubbleHudOverlay {

    private static final int ICON_S = 16;
    private static final int SRC_U = 6;
    private static final int SRC_V = 6;
    private static final int SRC_S = 4;
    private static final int TIP_DISP = 4;

    /** 睡觉时在 HUD 层画的那颗「起床」按钮（尺寸变化时重建）。 */
    private static ButtonWidget leaveBedButton;
    private static int leaveBedW = -1, leaveBedH = -1;

    private static ChatBubbleConfig cfg() { return ChatBubbleClientSetup.config(); }

    private static Identifier chatIconTex() {
        return UiTextureManager.png("chat_icon", Appearance.resolvedTheme());
    }

    private static ChatBubbleTheme theme() {
        return Appearance.resolvedTheme();
    }

    private static ChatBubbleTheme.Colors c() { return Appearance.snapshot(); }

    public static void render(DrawContext g) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.options == null) return;
        // F1 隐藏 HUD 时，本模组的聊天图标/提示条/通知横幅也一起隐藏（与原生 HUD 行为一致）
        if (mc.options.hudHidden) return;

        g.getMatrices().pushMatrix();
        g.getMatrices().translate(0, 0);

        MentionNotificationBanner.INSTANCE.tick();
        boolean chatPanelOpen = mc.currentScreen instanceof ChatBubbleScreen;

        // 睡觉时那颗原版「起床」按钮：画在 **HUD 层**（在屏幕内容之前绘制）。
        // 于是它「一直显示」（打开聊天面板也不消失），而任何界面（聊天面板 / BedScreen）
        // 都画在它上面 —— 面板永远压着它，不会被它盖住。
        drawLeaveBedButton(g, mc);

        if (mc.currentScreen == null) {
            MentionNotificationBanner.INSTANCE.render(g,
                mc.getWindow().getScaledWidth(),
                mc.getWindow().getScaledHeight());
        } else if (chatPanelOpen
            && (mc.currentScreen instanceof ChatBubbleScreen scr)
            && (scr.isSpatialRendering() || SpatialGuiCompat.isSpatialScreen(scr))) {
            // 仅 Spatial：3D 面板在 world 层，HUD 在其后；这里画才是真正的平面顶部居中。
            MentionNotificationBanner.INSTANCE.render(g,
                mc.getWindow().getScaledWidth(),
                mc.getWindow().getScaledHeight(),
                true);
            g.getMatrices().popMatrix();
            return;
        } else if (chatPanelOpen) {
            // 普通模式：音乐岛仍画在 HUD 层，被聊天面板盖住；通知横幅走屏内层。
            MusicIslandBanner.INSTANCE.render(g,
                mc.getWindow().getScaledWidth(),
                mc.getWindow().getScaledHeight());
        }

        // Spatial 的 3D 面板在 world 层绘制，HUD 在其后；查看器在这里画=不动聊天面板的平面覆盖层。
        if (chatPanelOpen && ((ChatBubbleScreen) mc.currentScreen).isImageViewerVisible()) {
            ((ChatBubbleScreen) mc.currentScreen).renderSpatialImageViewer(g);
            g.getMatrices().popMatrix();
            return;
        }

        // 睡觉时（BedScreen）也显示左下角的聊天图标 / [T] 提示（用户要求），
        // 面板打开时仍按原样隐藏。
        if (mc.currentScreen != null && !(mc.currentScreen instanceof com.niuqu.chatbubble.ui.BedScreen)) {
            g.getMatrices().popMatrix(); return;
        }

        String keyName = mc.options.chatKey.getBoundKeyLocalizedText().getString();
        int screenH = mc.getWindow().getScaledHeight();
        int x = 3;
        int iconY = screenH - ICON_S - 20;
        int textY = iconY + ICON_S + 1;

        // 公屏消息小窗：只有聊天面板关闭时才画（上面已对 currentScreen 早退，F1 也在入口早退），
        // 位置钉在聊天图标正上方、与图标左对齐，先画面板再画图标，两者不会互相遮挡
        PublicChatOverlay.render(g, x, iconY);

        if (!cfg().hideChatIcon()) {
            drawIcon(g, x, iconY);

            if (cfg().redDotEnabled() && ChatMessageStore.getUnreadCount() > 0) {
                double wave = Math.abs(Math.sin(System.currentTimeMillis() / 300.0)) * 3;
                int tipX = x + ICON_S - TIP_DISP / 2;
                int tipY = iconY - TIP_DISP / 2 + (int) wave;
                drawScaledTip(g, tipX, tipY, TIP_DISP);
            }

            String keyDisplay = "[" + keyName + "]";
            int keyW = mc.textRenderer.getWidth(keyDisplay);
            int keyX = keyW > ICON_S ? x : x + (ICON_S - keyW) / 2;
            // 与图标同色：当前主题强调色；不开阴影（像素字加阴影会看起来像重影）
            g.drawText(mc.textRenderer, keyDisplay, keyX, textY, hintColor(), false);
        }

        g.getMatrices().popMatrix();
    }

    // Fabric's HUD layer draws behind the screen batch; screens that render over
    // it re-invoke this so the banner stays visible on top.
    // 音乐岛不在这里画：面板打开时它已改由 HUD 层画在面板下方（见 render），
    // 否则会挡住聊天内容。@ 等瞬时横幅仍叠在最上层。
    public static void renderBannerForScreen(DrawContext g) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.options == null) return;
        if (mc.currentScreen instanceof ChatBubbleScreen screen) {
            // Spatial 已在 HUD 层画过（在 3D 平面之后）；普通模式才走屏内叠层。
            if (screen.isSpatialRendering() || com.niuqu.chatbubble.compat.SpatialGuiCompat.isSpatialScreen(screen)) return;
            // 普通模式只叠 @ 横幅；音乐岛已在 HUD 层画在面板下方。
            MentionNotificationBanner.INSTANCE.render(g,
                mc.getWindow().getScaledWidth(),
                mc.getWindow().getScaledHeight(),
                false);
        }
    }

    /**
     * 睡觉时在 HUD 层画一颗原版「起床」按钮（与 {@code SleepingChatScreen} 里那颗同款、同坐标）。
     *
     * <p>HUD 层在屏幕内容**之前**绘制，所以这颗按钮「一直存在」：打开聊天面板不会让它消失，
     * 而任何界面（聊天面板 / 床上的 BedScreen）都画在它上面 —— 面板永远压在它上面。
     * 这里只负责显示，点击由当前界面的按钮处理（在床上界面是 BedScreen 自己那颗）。
     */
    private static void drawLeaveBedButton(DrawContext g, MinecraftClient mc) {
        if (mc.player == null || !mc.player.isSleeping()) return;
        int w = mc.getWindow().getScaledWidth();
        int h = mc.getWindow().getScaledHeight();
        if (leaveBedButton == null || leaveBedW != w || leaveBedH != h) {
            leaveBedW = w;
            leaveBedH = h;
            leaveBedButton = ButtonWidget.builder(Text.translatable("multiplayer.stopSleeping"), b -> { })
                .dimensions(w / 2 - 100, h - 40, 200, 20).build();
        }
        int mx = (int) (mc.mouse.getX() * (double) w / Math.max(1, mc.getWindow().getWidth()));
        int my = (int) (mc.mouse.getY() * (double) h / Math.max(1, mc.getWindow().getHeight()));
        leaveBedButton.render(g, mx, my, 0f);
    }

    public static boolean isMouseOverIcon(double mx, double my) {
        if (cfg().hideChatIcon()) return false;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.currentScreen != null && !(mc.currentScreen instanceof com.niuqu.chatbubble.ui.BedScreen)) return false;
        int screenH = mc.getWindow().getScaledHeight();
        int iconY = screenH - ICON_S - 20;
        return mx >= 3 && mx <= 3 + ICON_S && my >= iconY && my <= iconY + ICON_S + mc.textRenderer.fontHeight + 2;
    }


    /** 左下角图标与 [按键] 提示取主题的主文字色；浅色主题用它自己的深色，
     *  不再复用 quoteBar（米色主题的 quoteBar 偏橙，会与橙色主题撞色）。 */
    private static int hintColor() {
        return 0xFF000000 | (c().nameColor() & 0xFFFFFF);
    }

    private static void drawIcon(DrawContext g, int x, int y) {
        // 白色剪影 PNG × 主题强调色 tint（资源包仍可覆盖 PNG，F3+T 即时生效）
        ColoredTextureRenderer.drawTinted(g, chatIconTex(), x, y, ICON_S, ICON_S, hintColor());
    }

    private static void drawScaledTip(DrawContext g, int x, int y, int disp) {
        Identifier tex = ChatBubbleScreen.iconTex("private_tip");
        ColoredTextureRenderer.drawTinted(g, tex, x, y, disp, disp,
            SRC_U, SRC_V, SRC_S, SRC_S, 16, 16, 0xFFFFFFFF);
    }
}
