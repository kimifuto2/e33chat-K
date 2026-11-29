package com.niuqu.chatbubble.ui;

import com.niuqu.chatbubble.ChatBubbleClientSetup;
import com.niuqu.chatbubble.ChatBubbleScreen;
import com.niuqu.chatbubble.render.Appearance;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;

/**
 * 独立的图片/表情全屏查看器。
 *
 * <p>查看器不放进 {@link ChatBubbleScreen} 的渲染树里，因此 Spatial GUI 不会把它捕获到
 * 3D 屏幕纹理中；它始终是一个普通 Screen，保持原来的全屏显示与输入坐标。</p>
 */
public final class ImageViewerScreen extends Screen {
    private final Screen parent;
    private final String url;
    private final boolean emote;
    private final ImageViewerOverlay viewer = new ImageViewerOverlay();
    private boolean opened;

    public ImageViewerScreen(Screen parent, String url, boolean emote) {
        super(Text.empty());
        this.parent = parent;
        this.url = url;
        this.emote = emote;
    }

    @Override
    protected void init() {
        if (!opened) {
            opened = true;
            viewer.open(url, false, emote);
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (opened && !viewer.visible) returnToParent();
    }

    @Override
    public void render(DrawContext g, int mouseX, int mouseY, float delta) {
        viewer.render(g, textRenderer, mouseX, mouseY, width, height, Appearance.snapshot());
    }

    @Override
    public void renderBackground(DrawContext g, int mouseX, int mouseY, float delta) {
        // Viewer paints its own full-screen translucent background.
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        if (viewer.keyPressed(input.key())) return true;
        return super.keyPressed(input);
    }

    @Override
    public boolean mouseClicked(Click click, boolean doubleClick) {
        return viewer.mouseClicked(click, doubleClick, width, height);
    }

    @Override
    public boolean mouseDragged(Click click, double dragX, double dragY) {
        return viewer.mouseDragged(click, width, height);
    }

    @Override
    public boolean mouseReleased(Click click) {
        return viewer.mouseReleased();
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return viewer.mouseScrolled(mouseX, mouseY, scrollY, width, height);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    private void returnToParent() {
        if (client == null || client.currentScreen != this) return;
        Screen back = parent;
        if (back == null) back = new ChatBubbleScreen("");
        client.setScreen(back);
    }
}
