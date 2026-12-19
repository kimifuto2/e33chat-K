package com.niuqu.chatbubble.ui;
import com.niuqu.chatbubble.ChatBubbleScreen;
import com.niuqu.chatbubble.ChatBubbleClientSetup;
import com.niuqu.chatbubble.texture.UiTextureManager;
import com.niuqu.chatbubble.texture.ColoredTextureRenderer;
import com.niuqu.chatbubble.render.ChatBubbleTheme;
import com.niuqu.chatbubble.config.ChatBubbleConfig;
import com.niuqu.chatbubble.input.MouseButtons;

import net.minecraft.client.gui.Font;
import com.niuqu.chatbubble.render.UiCanvas;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.List;
import com.niuqu.chatbubble.texture.UiElement;

public class ChatQuickChatPanel {
    private static final int W = 140;
    private static final int ROW_H = 14;
    private static final int MAX_VISIBLE = 8;
    /** 输入框统一视觉：内层高 14、四边到外框各 4 逻辑像素（与搜索面板一致）。 */
    private static final int PAD = 4;
    private static final int INPUT_H = 14;
    /** 有常用语列表时，列表末行到输入框顶的间距：2px + 1px 分割线 + 2px = 5 逻辑像素。 */
    private static final int LIST_INPUT_GAP = 5;
    private static final int SCROLLBAR_W = 3;

    private static int panelHeight(int visiblePhrases) {
        int listH = visiblePhrases * ROW_H;
        return PAD + (visiblePhrases > 0 ? listH + LIST_INPUT_GAP : 0) + INPUT_H + PAD;
    }

    private static int inputY(int py, int visiblePhrases) {
        int listH = visiblePhrases * ROW_H;
        return py + PAD + (visiblePhrases > 0 ? listH + LIST_INPUT_GAP : 0);
    }

    /** 滚动条轨道 x：距外框右边 8（轨道 3px + 右侧留 5px），不再压到 1px 描边上。 */
    private static int scrollbarX(int px) {
        return px + W - 8;
    }

    /** 行 hover/删除按钮的右边界：有滚动条时让出轨道与 2px 间距，避免贴在一起。 */
    private static int rowHoverRight(int px, boolean hasScrollbar) {
        return hasScrollbar ? scrollbarX(px) - 2 : px + W - PAD;
    }

    private static int scrollThumbH(int listH, int totalPhrases) {
        return Math.min(listH, Math.max(6, listH * MAX_VISIBLE / totalPhrases));
    }

    public boolean visible;
    public int scrollOffset;
    private boolean scrollbarDragging;
    private int sbTrackY, sbTrackH, sbThumbH, sbMaxScroll, sbDragOffset;

    /** Screen 注入的关闭请求钩子（播放关闭动画，含输入框隐藏）；null 时直接隐藏（D07-6）。 */
    public Runnable closeRequest;

    private void requestClose() {
        if (closeRequest != null) closeRequest.run();
        else visible = false;
    }

    public void render(UiCanvas g, int mouseX, int mouseY,
            Font font, ChatBubbleTheme.Colors c,
            int panelX, int panelW, int barTop,
            EditBox input, float alpha) {
        if (!visible) { scrollbarDragging = false; sbMaxScroll = 0; return; }
        int a255 = (int) (255 * alpha);
        var phrases = ChatBubbleClientSetup.config().quickChatPhrases();
        int visiblePhrases = Math.min(phrases.size(), MAX_VISIBLE);
        int listH = visiblePhrases * ROW_H;
        int panelH = panelHeight(visiblePhrases);

        // 高 GUI 缩放（6x）时 panelW 收缩到 ~100 < 固定宽 140 → 居中会左溢出屏幕。
        // clamp 到面板内：min>max 时 Mth.clamp 返回下限（panelX+2），不会反转溢出
        int px = Mth.clamp(panelX + panelW / 2 - W / 2, panelX + 2, panelX + panelW - W - 2);
        int py = barTop - panelH - 4;

        int panelBg = ChatBubbleTheme.alphaBlend(c.popupBg(), a255);
        int border = ChatBubbleTheme.alphaBlend(c.divider(), a255);
        com.niuqu.chatbubble.render.RoundRectRenderer.panel(g, px, py, W, panelH, 9f, panelBg, border);

        int totalPhrases = phrases.size();
        boolean hasScrollbar = totalPhrases > MAX_VISIBLE;
        int hoverRight = rowHoverRight(px, hasScrollbar);
        int delXBase = hoverRight - 13;
        int textMaxW = Math.max(8, delXBase - (px + 6) - 2);
        if (hasScrollbar) {
            int trackX = scrollbarX(px);
            int trackTop = py + PAD;
            int trackBottom = trackTop + listH;
            int scrollColor = c.scrollbar();
            // 与消息区滚动条同一套取色与透明度（c.scrollbar()，轨道 0x1A、滑块 0x66）；纯色 fill 不再用蓝色贴图。
            g.fill(trackX, trackTop, trackX + SCROLLBAR_W, trackBottom,
                com.niuqu.chatbubble.render.ChatBubbleTheme.alphaBlend(scrollColor, (int) (0x1A * alpha)));
            int thumbH = scrollThumbH(listH, totalPhrases);
            int maxScrollOff = totalPhrases - MAX_VISIBLE;
            int travelRange = Math.max(0, listH - thumbH);
            int thumbY = trackTop + (maxScrollOff > 0 ? scrollOffset * travelRange / maxScrollOff : 0);
            g.fill(trackX, thumbY, trackX + SCROLLBAR_W, thumbY + thumbH,
                com.niuqu.chatbubble.render.ChatBubbleTheme.alphaBlend(scrollColor, (int) (0x66 * alpha)));
            sbTrackY = trackTop;
            sbTrackH = listH;
            sbThumbH = thumbH;
            sbMaxScroll = maxScrollOff;
        } else {
            sbMaxScroll = 0;
            scrollbarDragging = false;
        }

        int listY = py + PAD;
        int startIdx = scrollOffset;
        int endIdx = Math.min(startIdx + MAX_VISIBLE, phrases.size());
        for (int i = startIdx; i < endIdx; i++) {
            String phrase = phrases.get(i);
            int rowY = listY + (i - startIdx) * ROW_H;
            String display = font.plainSubstrByWidth(phrase, textMaxW);
            boolean hover = mouseX >= px + 4 && mouseX <= hoverRight
                && mouseY >= rowY && mouseY <= rowY + ROW_H;
            if (hover) com.niuqu.chatbubble.render.RoundRectRenderer.fill(g, px + 4, rowY, hoverRight, rowY + ROW_H, 4f,
                com.niuqu.chatbubble.render.ChatBubbleTheme.alphaBlend(c.popupHover(), a255));
            g.drawText(font, display, px + 6, rowY + 2, com.niuqu.chatbubble.render.ChatBubbleTheme.alphaBlend(c.textPrimary(), a255), false);
            int delX = hoverRight - 13;
            int delY = rowY + 1;
            boolean hoverDel = mouseX >= delX && mouseX <= delX + 12 && mouseY >= delY && mouseY <= delY + 12;
            // 圆角底色：正常 closeBg / 悬停 closeHoverBg（主题色），替代原先无圆角的纯色方块贴图。
            com.niuqu.chatbubble.render.RoundRectRenderer.fill(g, delX, delY, delX + 12, delY + 12, 4f,
                com.niuqu.chatbubble.render.ChatBubbleTheme.alphaBlend(hoverDel ? c.closeHoverBg() : c.closeBg(), a255));
            ChatBubbleScreen.drawCenteredCloseGlyph(g, font, delX + 6f, delY + 6f, 1f,
                com.niuqu.chatbubble.render.ChatBubbleTheme.alphaBlend(c.closeText(), a255));
        }

        if (visiblePhrases > 0) {
            // 常用语列表与输入框之间的 1px 分割线（上 2px、下 2px，总间距 5）。
            int dividerY = py + PAD + listH + 2;
            g.fill(px + PAD, dividerY, px + W - PAD, dividerY + 1,
                com.niuqu.chatbubble.render.ChatBubbleTheme.alphaBlend(c.divider(), a255));
        }

        int inputY = inputY(py, visiblePhrases);
        int inputX = px + PAD;
        int inputW = W - PAD * 2;
        int inputH = INPUT_H;
        com.niuqu.chatbubble.render.RoundRectRenderer.fill(g, inputX, inputY, inputX + inputW, inputY + inputH, 5f,
            com.niuqu.chatbubble.render.ChatBubbleTheme.alphaBlend(c.inputBg(), a255));
        boolean hoverInput = mouseX >= inputX && mouseX <= inputX + inputW
            && mouseY >= inputY && mouseY <= inputY + inputH;
        if (hoverInput || input.isFocused())
            com.niuqu.chatbubble.render.RoundRectRenderer.fill(g, inputX, inputY, inputX + inputW, inputY + inputH, 5f,
                com.niuqu.chatbubble.render.ChatBubbleTheme.alphaBlend(c.popupHover(), a255 * 0x55 / 255));
        if (input.getValue().isEmpty() && !input.isFocused())
            g.drawText(font, Component.translatable("e33chat.quick_chat.placeholder").getString(),
                inputX + 2, inputY + 3, com.niuqu.chatbubble.render.ChatBubbleTheme.alphaBlend(c.textMuted(), a255), false);

        input.setX(inputX + 2);
        input.setWidth(inputW - 4);
        input.setY(inputY + 3);
        input.setHeight(inputH - 2);
        input.setVisible(true);
    }

    // 输入框几何判定（与 render/handleClick 同款公式）：点击在输入框区域内直接聚焦，
    // 不依赖 widget 点击命中链路（yarn/1.21.1 TextFieldWidget 点击不自动聚焦）
    public static boolean isInsideInput(int mx, int my, int panelX, int panelW, int barTop, int totalPhrases) {
        int visiblePhrases = Math.min(totalPhrases, MAX_VISIBLE);
        int panelH = panelHeight(visiblePhrases);
        int px = Mth.clamp(panelX + panelW / 2 - W / 2, panelX + 2, panelX + panelW - W - 2);
        int py = barTop - panelH - 4;
        int inputX = px + PAD;
        int inputY = inputY(py, visiblePhrases);
        return mx >= inputX && mx <= inputX + (W - PAD * 2) && my >= inputY && my <= inputY + INPUT_H;
    }

    public int handleClick(int mx, int my,
            Font font, ChatBubbleTheme.Colors c,
            int panelX, int panelW, int barTop,
            EditBox input) {
        if (!visible) return -1;
        var phrases = ChatBubbleClientSetup.config().quickChatPhrases();
        int visiblePhrases = Math.min(phrases.size(), MAX_VISIBLE);
        int listH = visiblePhrases * ROW_H;
        int panelH = panelHeight(visiblePhrases);

        // 高 GUI 缩放（6x）时 panelW 收缩到 ~100 < 固定宽 140 → 居中会左溢出屏幕。
        // clamp 到面板内：min>max 时 Mth.clamp 返回下限（panelX+2），不会反转溢出
        int px = Mth.clamp(panelX + panelW / 2 - W / 2, panelX + 2, panelX + panelW - W - 2);
        int py = barTop - panelH - 4;

        if (mx < px || mx > px + W || my < py || my > py + panelH) {
            requestClose();
            return -1;
        }

        boolean hasScrollbar = phrases.size() > MAX_VISIBLE;
        int hoverRight = rowHoverRight(px, hasScrollbar);
        int listY = py + PAD;
        // 右侧滚动条拖动：命中区比 3px 轨道略宽（向左扩 2px、含右侧留白），优先于行/删除键。
        if (hasScrollbar) {
            int trackX = scrollbarX(px);
            int trackTop = listY;
            int trackBottom = listY + listH;
            if (mx >= trackX - 2 && mx <= px + W - 2 && my >= trackTop && my <= trackBottom) {
                int total = phrases.size();
                int maxScrollOff = Math.max(0, total - MAX_VISIBLE);
                int thumbH = scrollThumbH(listH, total);
                int travel = Math.max(0, listH - thumbH);
                if (maxScrollOff > 0 && travel > 0) {
                    int thumbY = trackTop + (int) ((long) scrollOffset * travel / maxScrollOff);
                    if (my >= thumbY && my <= thumbY + thumbH) {
                        sbDragOffset = my - thumbY; // 抓住滑块：拖动时不跳位
                    } else {
                        sbDragOffset = thumbH / 2; // 点轨道：先把滑块中心跳到鼠标处
                        int target = my - trackTop - sbDragOffset;
                        scrollOffset = Mth.clamp((int) ((long) target * maxScrollOff / travel), 0, maxScrollOff);
                    }
                    sbTrackY = trackTop;
                    sbTrackH = listH;
                    sbThumbH = thumbH;
                    sbMaxScroll = maxScrollOff;
                    scrollbarDragging = true;
                    return -3;
                }
            }
        }
        int startIdx = scrollOffset;
        int endIdx = Math.min(startIdx + MAX_VISIBLE, phrases.size());
        for (int i = startIdx; i < endIdx; i++) {
            int rowY = listY + (i - startIdx) * ROW_H;
            int delX = hoverRight - 13;
            int delY = rowY + 1;
            if (mx >= delX && mx <= delX + 12 && my >= delY && my <= delY + 12) {
                var list = new ArrayList<>(phrases);
                list.remove(i);
                ChatBubbleClientSetup.saveConfig(ChatBubbleClientSetup.config().withQuickChatPhrases(list));
                scrollOffset = Math.min(scrollOffset, Math.max(0, list.size() - MAX_VISIBLE));
                return -1;
            }
            if (mx >= px + 4 && mx <= hoverRight
                && my >= rowY && my <= rowY + ROW_H) {
                requestClose();
                return i;
            }
        }

        // 26.3 起原版控件用 SDL 键号判左键（AbstractWidget.isValidClickButton = button()==1），
        // 自造 MouseButtonEvent 必须传 1；传 0 会让 EditBox.mouseClicked 直接返回 false。
        if (input.mouseClicked(new net.minecraft.client.input.MouseButtonEvent(mx, my, new net.minecraft.client.input.MouseButtonInfo(MouseButtons.SDL_LEFT, 0)), false))
            return -2;
        return -1;
    }

    public void handleScroll(double scrollY) {
        var phrases = ChatBubbleClientSetup.config().quickChatPhrases();
        int maxScroll = Math.max(0, phrases.size() - MAX_VISIBLE);
        scrollOffset = Mth.clamp(scrollOffset - (int) scrollY, 0, maxScroll);
    }

    public boolean isScrollbarDragging() {
        return scrollbarDragging;
    }

    /** 拖动滚动条：按按下时的抓取偏移 1:1 跟手映射到 scrollOffset。 */
    public void dragScrollbar(int mouseY) {
        if (!scrollbarDragging || sbMaxScroll <= 0) return;
        int travel = sbTrackH - sbThumbH;
        if (travel <= 0) return;
        int target = mouseY - sbTrackY - sbDragOffset;
        scrollOffset = Mth.clamp((int) ((long) target * sbMaxScroll / travel), 0, sbMaxScroll);
    }

    public void endScrollbarDrag() {
        scrollbarDragging = false;
    }
}
