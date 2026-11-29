package com.niuqu.chatbubble.ui;

import com.niuqu.chatbubble.ChatBubbleScreen;
import com.niuqu.chatbubble.render.Appearance;
import com.niuqu.chatbubble.render.UiCanvas;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** 独立全屏查看器；不进入 Spatial GUI 的 3D 屏幕纹理。 */
public final class ImageViewerScreen extends Screen {
    private final Screen parent;
    private final String url;
    private final boolean emote;
    private final ImageViewerOverlay viewer = new ImageViewerOverlay();
    private boolean opened;

    public ImageViewerScreen(Screen parent, String url, boolean emote) {
        super(Component.empty());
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
    public void extractRenderState(GuiGraphicsExtractor raw, int mouseX, int mouseY, float delta) {
        UiCanvas g = UiCanvas.of(raw);
        viewer.render(g, font, mouseX, mouseY, width, height, Appearance.snapshot());
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor raw, int mouseX, int mouseY, float delta) {
        // Viewer paints its own full-screen translucent background.
    }

    @Override
    public boolean keyPressed(KeyEvent input) {
        if (viewer.keyPressed(input.key())) return true;
        return super.keyPressed(input);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean doubleClick) {
        return viewer.mouseClicked(click, doubleClick, width, height);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent click, double dragX, double dragY) {
        return viewer.mouseDragged(click, width, height);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent click) {
        return viewer.mouseReleased();
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return viewer.mouseScrolled(mouseX, mouseY, scrollY, width, height);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private void returnToParent() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui.screen() != this) return;
        Screen back = parent;
        if (back == null) back = new ChatBubbleScreen("");
        mc.gui.setScreen(back);
    }
}
