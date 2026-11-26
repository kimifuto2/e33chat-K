package com.niuqu.chatbubble.render;

import com.niuqu.chatbubble.ChatBubbleClientSetup;
import com.niuqu.chatbubble.config.ChatBubbleConfig;
import com.niuqu.chatbubble.store.PinnedMessageStore;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import com.niuqu.chatbubble.render.UiCanvas;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;

/** 关闭聊天面板后，在公屏小窗上方绘制常显消息（A 纯文字，B/C/D 单气泡）。 */
public final class PinnedChatOverlay {
    private static final int PAD = 4;
    private static final int RADIUS = 4;
    private static final int GAP = 3;
    private static final int MAX_W = 220;
    private static final int MIN_W = 96;
    private static final int MAX_ROWS = 3;
    private static final int BUBBLE_ALPHA = 176;

    private PinnedChatOverlay() {}

    public static void render(UiCanvas g, int x, int bottomY) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.font == null) return;
        ChatBubbleConfig cfg = ChatBubbleClientSetup.config();
        if (cfg == null || Boolean.FALSE.equals(cfg.publicOverlayEnabled())) return;
        List<PinnedMessageStore.Pinned> pins = PinnedMessageStore.all();
        if (pins.isEmpty()) return;

        Font tr = mc.font;
        int screenW = mc.getWindow().getGuiScaledWidth();
        int hotbarLeft = screenW / 2 - 91;
        int gap = Math.max(0, hotbarLeft - x - 8);
        int adaptiveMax = Math.max(MIN_W, (int) (gap * 0.72f));
        int maxW = Math.max(MIN_W, Math.min(MAX_W, Math.min(screenW - 8, adaptiveMax)));
        int textW = maxW - PAD * 2;

        List<View> views = new ArrayList<>();
        int totalH = 0;
        for (PinnedMessageStore.Pinned p : pins) {
            View v = layout(tr, p, textW);
            views.add(v);
            totalH += v.height(tr.lineHeight) + (views.size() > 1 ? GAP : 0);
        }

        int top = bottomY - GAP - totalH;
        PublicOverlayStyle style = PublicOverlayStyle.parse(cfg.publicOverlayStyle());
        if (style == null) style = PublicOverlayStyle.C;
        ChatBubbleTheme.Colors c = Appearance.snapshot();
        int y = top;
        boolean plain = style == PublicOverlayStyle.A;
        for (View v : views) {
            int h = v.height(tr.lineHeight);
            if (plain) {
                drawPlain(g, tr, c, v, x, y);
            } else {
                RoundRectRenderer.fill(g, x, y, x + v.width, y + h, RADIUS,
                    ChatBubbleTheme.alphaBlend(c.popupBg(), BUBBLE_ALPHA));
                drawTextLines(g, tr, c, v, x + PAD, y + PAD);
            }
            y += h + GAP;
        }
    }

    private record View(String name, String body, List<String> lines, int width, int indent) {
        int height(int fontHeight) {
            return lines.size() * (fontHeight + 1) + PAD * 2;
        }
    }

    private static View layout(Font tr, PinnedMessageStore.Pinned p, int textW) {
        String name = (p.sender() == null || p.sender().isBlank() ? "" : p.sender()) + ":";
        int nameW = Math.min(textW / 2, tr.width(name));
        String shownName = name;
        if (tr.width(shownName) > nameW) {
            shownName = tr.substrByWidth(Component.literal(shownName), Math.max(1, nameW - tr.width("..."))).getString() + "...";
        }
        int indent = Math.min(textW - 24, tr.width(shownName) + tr.width(" "));
        indent = Math.max(0, indent);
        int bodyW = Math.max(24, textW - indent);
        List<String> lines = new ArrayList<>();
        String body = p.body() == null ? "" : p.body().replace('\n', ' ').replace('\t', ' ');
        for (FormattedCharSequence line : tr.split(Component.literal(body), bodyW)) {
            lines.add(plain(line));
            if (lines.size() >= MAX_ROWS) break;
        }
        if (lines.isEmpty()) lines.add("");
        int width = PAD * 2;
        for (String line : lines) width = Math.max(width, indent + tr.width(line) + PAD * 2);
        width = Math.max(MIN_W, Math.min(textW + PAD * 2, width));
        return new View(shownName, body, lines, width, indent);
    }

    private static String plain(FormattedCharSequence line) {
        StringBuilder sb = new StringBuilder();
        line.accept((i, style, cp) -> {
            sb.appendCodePoint(cp);
            return true;
        });
        return sb.toString();
    }

    private static void drawTextLines(UiCanvas g, Font tr, ChatBubbleTheme.Colors c,
                                      View v, int x, int y) {
        g.drawText(tr, v.name, x, y, c.nameColor(), false);
        for (int i = 0; i < v.lines.size(); i++) {
            g.drawText(tr, v.lines.get(i), x + v.indent, y + i * (tr.lineHeight + 1),
                c.textPrimary(), false);
        }
    }

    private static void drawPlain(UiCanvas g, Font tr, ChatBubbleTheme.Colors c,
                                  View v, int x, int y) {
        g.drawText(tr, v.name, x, y, c.nameColor(), false);
        for (int i = 0; i < v.lines.size(); i++) {
            g.drawText(tr, v.lines.get(i), x + v.indent, y + i * (tr.lineHeight + 1),
                c.textPrimary(), false);
        }
    }
}
