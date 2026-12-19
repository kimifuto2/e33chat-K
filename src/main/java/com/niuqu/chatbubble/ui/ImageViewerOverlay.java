package com.niuqu.chatbubble.ui;

import com.niuqu.chatbubble.ChatBubbleScreen;
import com.niuqu.chatbubble.ChatBubbleClientSetup;
import com.niuqu.chatbubble.image.FullImageLoader;
import com.niuqu.chatbubble.image.ImageEntry;
import com.niuqu.chatbubble.image.ImageFolderStore;
import com.niuqu.chatbubble.compat.NativeFileDialog;
import com.niuqu.chatbubble.render.ChatBubbleTheme;
import com.niuqu.chatbubble.render.RoundRectRenderer;
import com.niuqu.chatbubble.render.UiTokens;
import com.niuqu.chatbubble.render.AnimationStyle;
import com.niuqu.chatbubble.render.Animation;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;
import net.minecraft.util.Util;

/** 全屏图片查看器：双击/单击图片打开；滚轮缩放、拖动平移、双击复位、Esc/背景关闭。 */
public final class ImageViewerOverlay {
    public boolean visible;
    private String url;
    private float scale;
    private float panX, panY;
    private float fitScale;
    private boolean needInit;
    private boolean startActual;
    private boolean dragging;
    private double dragX, dragY;
    private float dragPanX, dragPanY;
    private int drawX, drawY, drawW, drawH;
    private int imageW, imageH;
    private int actionW = 80;
    private boolean emote;
    private long openStartMs;
    private long closeStartMs;
    private long saveToastUntil;
    private long saveToastStartMs;
    private String saveToastKey = "e33chat.toast.saved";

    public void open(String url, boolean actualSize) {
        open(url, actualSize, false);
    }

    public void open(String url, boolean actualSize, boolean emote) {
        this.url = url;
        this.emote = emote;
        this.visible = true;
        this.scale = 0f;
        this.panX = 0f;
        this.panY = 0f;
        this.fitScale = 0f;
        this.needInit = true;
        this.startActual = actualSize;
        this.dragging = false;
        this.openStartMs = Util.getMeasuringTimeMs();
        this.closeStartMs = 0L;
        this.saveToastUntil = 0L;
        this.saveToastStartMs = 0L;
    }

    public void close() {
        if (!visible || closeStartMs > 0L) return;
        dragging = false;
        closeStartMs = Util.getMeasuringTimeMs();
    }

    private boolean insideImage(double mx, double my) {
        return drawW > 0 && drawH > 0 && mx >= drawX && mx <= drawX + drawW
            && my >= drawY && my <= drawY + drawH;
    }

    private void applyFit(int screenW, int screenH, ImageEntry entry) {
        float fit = Math.min((screenW * 0.90f) / entry.width(), (screenH * 0.82f) / entry.height());
        fit = Math.max(0.01f, fit);
        fitScale = fit;
        if (needInit) {
            scale = startActual ? 1f : fit;
            needInit = false;
        }
    }

    private void clampPan(int screenW, int screenH) {
        if (drawW <= 0 || drawH <= 0) return;
        float maxX = Math.max(0, (drawW - screenW) / 2f + 32f);
        float maxY = Math.max(0, (drawH - screenH) / 2f + 32f);
        if (drawW <= screenW) maxX = Math.max(32f, drawW / 2f);
        if (drawH <= screenH) maxY = Math.max(32f, drawH / 2f);
        panX = Math.max(-maxX, Math.min(maxX, panX));
        panY = Math.max(-maxY, Math.min(maxY, panY));
    }

    public void render(DrawContext g, TextRenderer font, int mouseX, int mouseY,
                       int screenW, int screenH, ChatBubbleTheme.Colors c) {
        if (!visible) return;
        long now = Util.getMeasuringTimeMs();
        AnimationStyle style = AnimationStyle.parse(ChatBubbleClientSetup.config().popupAnimStyle());
        boolean animate = ChatBubbleClientSetup.config().animationEnabled()
            && style != AnimationStyle.NONE;
        float a = 1f;
        boolean closing = closeStartMs > 0L;
        if (closing) {
            float tc = Math.max(0f, Math.min(1f,
                (now - closeStartMs) / (float) UiTokens.POPUP_CLOSE_MS));
            a = (1f - tc) * (1f - tc);
            if (tc >= 1f) {
                visible = false;
                dragging = false;
                url = null;
                return;
            }
        } else if (animate && openStartMs > 0L) {
            float t = Math.max(0f, Math.min(1f,
                (now - openStartMs) / (float) UiTokens.POPUP_OPEN_MS));
            a = Animation.styleCurve(style, t);
        }
        g.getMatrices().pushMatrix();
        if (animate && style == AnimationStyle.ZOOM) {
            float s = 0.85f + 0.15f * a;
            g.getMatrices().translate(screenW / 2f, screenH / 2f);
            g.getMatrices().scale(s, s);
            g.getMatrices().translate(-screenW / 2f, -screenH / 2f);
        } else if (animate && style == AnimationStyle.SLIDE) {
            g.getMatrices().translate(0, (1f - a) * 10f);
        }
        renderBody(g, font, mouseX, mouseY, screenW, screenH, c, a);
        g.getMatrices().popMatrix();
    }

    private void renderBody(DrawContext g, TextRenderer font, int mouseX, int mouseY,
                            int screenW, int screenH, ChatBubbleTheme.Colors c, float a) {
        int a255 = Math.max(0, Math.min(255, Math.round(255f * a)));
        g.fill(0, 0, screenW, screenH, ChatBubbleTheme.alphaBlend(c.panelBg(), Math.round(235f * a)));
        ImageEntry entry = FullImageLoader.getOrLoad(url);
        net.minecraft.util.Identifier frame = entry != null
            ? entry.textureAt(Util.getMeasuringTimeMs()) : null;
        if (entry != null && entry.state() == ImageEntry.State.LOADED && frame != null
            && entry.width() > 0 && entry.height() > 0) {
            applyFit(screenW, screenH, entry);
            imageW = entry.width();
            imageH = entry.height();
            drawW = Math.max(1, (int) (imageW * scale));
            drawH = Math.max(1, (int) (imageH * scale));
            drawX = (int) (screenW / 2f + panX - drawW / 2f);
            drawY = (int) (screenH / 2f + panY - drawH / 2f);
            g.drawTexture(net.minecraft.client.gl.RenderPipelines.GUI_TEXTURED, frame,
                drawX, drawY, 0f, 0f, drawW, drawH, entry.width(), entry.height(), entry.width(), entry.height(),
                ChatBubbleTheme.alphaBlend(0xFFFFFFFF, a255));
        } else {
            drawW = drawH = 0;
            String txt = entry != null && entry.state() == ImageEntry.State.FAILED
                ? "图片加载失败" : "图片加载中…";
            g.drawText(font, txt, screenW / 2 - font.getWidth(txt) / 2, screenH / 2,
                ChatBubbleTheme.alphaBlend(c.textSecondary(), a255), false);
        }

        int closeSize = 22;
        int cx = screenW - closeSize - 10, cy = 10;
        boolean hoverClose = mouseX >= cx && mouseX <= cx + closeSize && mouseY >= cy && mouseY <= cy + closeSize;
        RoundRectRenderer.panel(g, cx, cy, closeSize, closeSize, 6f,
            ChatBubbleTheme.alphaBlend(hoverClose ? c.popupHover() : c.popupBg(), a255),
            ChatBubbleTheme.alphaBlend(c.divider(), a255));
        ChatBubbleScreen.drawCenteredCloseGlyph(g, font, cx + closeSize / 2f, cy + closeSize / 2f, 1f,
            ChatBubbleTheme.alphaBlend(c.closeText(), a255));

        if (url != null) {
            String action;
            if (emote) action = "保存表情";
            else if (url.startsWith("http://") || url.startsWith("https://")) action = "在浏览器打开";
            else action = "保存图片";
            actionW = font.getWidth(action) + 16;
            int ox = 10, oy = screenH - 28;
            boolean hoverOpen = mouseX >= ox && mouseX <= ox + actionW && mouseY >= oy && mouseY <= oy + 18;
            RoundRectRenderer.panel(g, ox, oy, actionW, 18, 6f,
                ChatBubbleTheme.alphaBlend(hoverOpen ? c.popupHover() : c.popupBg(), a255),
                ChatBubbleTheme.alphaBlend(c.divider(), a255));
            g.drawText(font, action, ox + 8, oy + 4,
                ChatBubbleTheme.alphaBlend(c.textPrimary(), a255), false);
        }

        // 保存表情后的主题色圆角提示；显示/消失都走 popup 动画。
        long toastNow = Util.getMeasuringTimeMs();
        long remain = saveToastUntil - toastNow;
        if (saveToastStartMs > 0L && remain > 0L) {
            AnimationStyle toastStyle = AnimationStyle.parse(ChatBubbleClientSetup.config().popupAnimStyle());
            boolean toastAnimate = ChatBubbleClientSetup.config().animationEnabled()
                && toastStyle != AnimationStyle.NONE;
            float ta = 1f;
            if (toastAnimate && toastNow - saveToastStartMs < UiTokens.POPUP_OPEN_MS) {
                float t = Math.max(0f, Math.min(1f,
                    (toastNow - saveToastStartMs) / (float) UiTokens.POPUP_OPEN_MS));
                ta = Animation.styleCurve(toastStyle, t);
            } else if (toastAnimate && remain < UiTokens.POPUP_CLOSE_MS) {
                float t = Math.max(0f, Math.min(1f,
                    1f - remain / (float) UiTokens.POPUP_CLOSE_MS));
                ta = (1f - t) * (1f - t);
            }
            if (ta > 0.01f) {
                String saved = Text.translatable(saveToastKey).getString();
                int tw = font.getWidth(saved);
                int tx = screenW / 2 - tw / 2;
                int ty = screenH - 52;
                g.getMatrices().pushMatrix();
                if (toastAnimate && toastStyle == AnimationStyle.ZOOM) {
                    float sc = 0.85f + 0.15f * ta;
                    g.getMatrices().translate(tx + tw / 2f, ty + font.fontHeight / 2f);
                    g.getMatrices().scale(sc, sc);
                    g.getMatrices().translate(-(tx + tw / 2f), -(ty + font.fontHeight / 2f));
                } else if (toastAnimate && toastStyle == AnimationStyle.SLIDE) {
                    g.getMatrices().translate(0, (1f - ta) * 8f);
                }
                int toastA = Math.round(190f * ta);
                RoundRectRenderer.panel(g, tx - 8, ty - 4, tw + 16, font.fontHeight + 8, 6f,
                    ChatBubbleTheme.alphaBlend(c.popupBg(), toastA),
                    ChatBubbleTheme.alphaBlend(c.divider(), Math.min(toastA, 160)));
                g.drawText(font, saved, tx, ty,
                    ChatBubbleTheme.alphaBlend(c.textPrimary(), Math.round(255f * ta)), false);
                g.getMatrices().popMatrix();
            }
        }
    }

    public boolean mouseClicked(Click click, boolean doubleClick, int screenW, int screenH) {
        if (!visible) return false;
        int closeSize = 22;
        int cx = screenW - closeSize - 10, cy = 10;
        if (click.x() >= cx && click.x() <= cx + closeSize && click.y() >= cy && click.y() <= cy + closeSize) {
            close();
            return true;
        }
        if (url != null) {
            int ow = actionW, ox = 10, oy = screenH - 28;
            if (click.x() >= ox && click.x() <= ox + ow && click.y() >= oy && click.y() <= oy + 18) {
                if (emote) {
                    EmoteStore.saveFromUrl(url, ok -> {
                        if (ok) {
                            long now = Util.getMeasuringTimeMs();
                            saveToastKey = "e33chat.toast.saved";
                            saveToastStartMs = now;
                            saveToastUntil = now + 2500L;
                        }
                    });
                } else if (url.startsWith("http://") || url.startsWith("https://")) {
                    Util.getOperatingSystem().open(url);
                } else {
                    FullImageLoader.downloadBytes(url, bytes -> {
                        if (bytes != null) ImageFolderStore.saveBytes(bytes, ok -> {
                            if (ok) {
                                long now = Util.getMeasuringTimeMs();
                                saveToastKey = "e33chat.toast.image_saved";
                                saveToastStartMs = now;
                                saveToastUntil = now + 2500L;
                            }
                        });
                    });
                }
                return true;
            }
        }
        if (!insideImage(click.x(), click.y())) {
            close();
            return true;
        }
        // 不因 doubleClick 拦截：双击不再承担缩放，任何一次按在图片上的拖动都应生效。
        dragging = true;
        dragX = click.x();
        dragY = click.y();
        dragPanX = panX;
        dragPanY = panY;
        return true;
    }

    public boolean mouseDragged(Click click, int screenW, int screenH) {
        if (!visible) return false;
        if (!dragging) {
            // 兜底：即使按下事件被前一次 doubleClick 吞掉，只要在图片内拖动也重新开始。
            if (!insideImage(click.x(), click.y())) return false;
            dragging = true;
            dragX = click.x();
            dragY = click.y();
            dragPanX = panX;
            dragPanY = panY;
            return true;
        }
        // 拖动保持 1:1 跟手，不做边界 clamp —— 否则在高倍率/边缘会被吸回，表现为“拖不动/闪回”。
        panX = dragPanX + (float) (click.x() - dragX);
        panY = dragPanY + (float) (click.y() - dragY);
        return true;
    }

    public boolean mouseReleased() {
        if (!visible) return false;
        dragging = false;
        return true;
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double amount, int screenW, int screenH) {
        if (!visible || scale <= 0 || imageW <= 0 || imageH <= 0) return false;
        float old = scale;
        float next = (float) (scale * (amount > 0 ? 1.15 : 1 / 1.15));
        next = Math.max(fitScale * 0.25f, Math.min(8f, next));
        if (next == old) return true;

        // 只有鼠标在图片上时才以鼠标为锚点；在图片外滚动则围绕图片中心缩放，
        // 避免因为锚点落在图片外而把整张图突然甩到一边。
        if (insideImage(mouseX, mouseY)) {
            float sourceX = (float) ((mouseX - drawX) / old);
            float sourceY = (float) ((mouseY - drawY) / old);
            scale = next;
            drawW = Math.max(1, (int) (imageW * scale));
            drawH = Math.max(1, (int) (imageH * scale));
            float newX = (float) mouseX - sourceX * scale;
            float newY = (float) mouseY - sourceY * scale;
            panX = newX - screenW / 2f + drawW / 2f;
            panY = newY - screenH / 2f + drawH / 2f;
            drawX = (int) newX;
            drawY = (int) newY;
        } else {
            scale = next;
            drawW = Math.max(1, (int) (imageW * scale));
            drawH = Math.max(1, (int) (imageH * scale));
            // 保持图片中心不动，不再做边界 clamp，避免缩放瞬间跳位
            drawX = (int) (screenW / 2f + panX - drawW / 2f);
            drawY = (int) (screenH / 2f + panY - drawH / 2f);
        }
        return true;
    }

    public boolean keyPressed(int keyCode) {
        if (!visible) return false;
        if (keyCode == 256) { // GLFW ESC
            close();
            return true;
        }
        return false;
    }
}
