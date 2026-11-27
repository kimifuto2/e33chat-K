package com.niuqu.chatbubble.ui;
import com.niuqu.chatbubble.texture.UiTextureManager;
import com.niuqu.chatbubble.texture.ColoredTextureRenderer;
import com.niuqu.chatbubble.render.ChatBubbleTheme;
import com.niuqu.chatbubble.ChatBubbleScreen;

import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;

public class ChatEmojiPanel {
    private static final int PANEL_H = 132;
    private static final int TAB_H = 18;
    private static final int COLS = 9;
    private static final int SLOT = 18;
    private static final int KAO_ITEM_H = 13;
    private static final int KAO_COLS = 2;
    private static final int KAO_COL_W = 90;
    private static final int EMOTE_SLOT = 26;
    private static final int EMOTE_COLS = 5;

    // 面板宽度自适应：聊天面板按固定物理宽设计（6x 时 panelW 收缩到 ~166），
    // 表情面板若固定 170 逻辑宽会反超面板 → clamp 边界反转 → 溢出屏幕左边。
    // 收缩到 panelW-4（保证 clamp 右界 ≥ 左界），最小 100。
    private static int fitWidth(int natural, int panelW) {
        return Math.max(100, Math.min(natural, panelW - 4));
    }

    // 表情列数随实际宽度收缩（SLOT 不变）
    private static int gridCols(int pw) {
        return Math.max(1, (pw - 8) / SLOT);
    }

    // 弹层 x 夹在聊天面板内且不超屏幕左右（表情/快捷/搜索共用模式）
    private static int clampX(int px, int pw, int panelX, int panelW) {
        int screenW = net.minecraft.client.MinecraftClient.getInstance().getWindow().getScaledWidth();
        int max = Math.min(panelX + panelW - pw - 2, screenW - pw - 2);
        return MathHelper.clamp(px, Math.min(panelX + 2, max), max);
    }

    private static final int HEADER_H = 18;

    private static final String[] CATEGORY_NAMES = {
        "\u8868\u60c5\u4e0e\u60c5\u611f",
        "\u4eba\u7269\u4e0e\u624b\u52bf",
        "\u52a8\u7269\u4e0e\u81ea\u7136",
        "\u98df\u7269\u4e0e\u996e\u54c1",
        "\u65c5\u884c\u4e0e\u5730\u70b9",
        "\u6d3b\u52a8",
        "\u7269\u54c1",
        "\u7b26\u53f7"
    };
    private static final int[] CATEGORY_START = {0, 142, 202, 272, 339, 394, 425, 473};
    private static final int[] CATEGORY_COUNT = {142, 60, 70, 67, 55, 31, 48, 52};

    /** Fluent Emoji bitmap-font glyphs (EmojiBox, MIT), in index.json order. */
    private static final String[] EMOTES = {
        "\uE000", "\uE001", "\uE002", "\uE003", "\uE004", "\uE005", "\uE006", "\uE007",
        "\uE008", "\uE009", "\uE00A", "\uE00B", "\uE00C", "\uE00D", "\uE00E", "\uE00F",
        "\uE010", "\uE011", "\uE012", "\uE013", "\uE014", "\uE015", "\uE016", "\uE017",
        "\uE018", "\uE019", "\uE01A", "\uE01B", "\uE01C", "\uE01D", "\uE01E", "\uE01F",
        "\uE020", "\uE021", "\uE022", "\uE023", "\uE024", "\uE025", "\uE026", "\uE027",
        "\uE028", "\uE029", "\uE02A", "\uE02B", "\uE02C", "\uE02D", "\uE02E", "\uE02F",
        "\uE030", "\uE031", "\uE032", "\uE033", "\uE034", "\uE035", "\uE036", "\uE037",
        "\uE038", "\uE039", "\uE03A", "\uE03B", "\uE03C", "\uE03D", "\uE03E", "\uE03F",
        "\uE040", "\uE041", "\uE042", "\uE043", "\uE044", "\uE045", "\uE046", "\uE047",
        "\uE048", "\uE049", "\uE04A", "\uE04B", "\uE04C", "\uE04D", "\uE04E", "\uE04F",
        "\uE050", "\uE051", "\uE052", "\uE053", "\uE054", "\uE055", "\uE056", "\uE057",
        "\uE058", "\uE059", "\uE05A", "\uE05B", "\uE05C", "\uE05D", "\uE05E", "\uE05F",
        "\uE060", "\uE061", "\uE062", "\uE063", "\uE064", "\uE065", "\uE066", "\uE067",
        "\uE068", "\uE069", "\uE06A", "\uE06B", "\uE06C", "\uE06D", "\uE06E", "\uE06F",
        "\uE070", "\uE071", "\uE072", "\uE073", "\uE074", "\uE075", "\uE076", "\uE077",
        "\uE078", "\uE079", "\uE07A", "\uE07B", "\uE07C", "\uE07D", "\uE07E", "\uE07F",
        "\uE080", "\uE081", "\uE082", "\uE083", "\uE084", "\uE085", "\uE086", "\uE087",
        "\uE088", "\uE089", "\uE08A", "\uE08B", "\uE08C", "\uE08D", "\uE08E", "\uE08F",
        "\uE090", "\uE091", "\uE092", "\uE093", "\uE094", "\uE095", "\uE096", "\uE097",
        "\uE098", "\uE099", "\uE09A", "\uE09B", "\uE09C", "\uE09D", "\uE09E", "\uE09F",
        "\uE0A0", "\uE0A1", "\uE0A2", "\uE0A3", "\uE0A4", "\uE0A5", "\uE0A6", "\uE0A7",
        "\uE0A8", "\uE0A9", "\uE0AA", "\uE0AB", "\uE0AC", "\uE0AD", "\uE0AE", "\uE0AF",
        "\uE0B0", "\uE0B1", "\uE0B2", "\uE0B3", "\uE0B4", "\uE0B5", "\uE0B6", "\uE0B7",
        "\uE0B8", "\uE0B9", "\uE0BA", "\uE0BB", "\uE0BC", "\uE0BD", "\uE0BE", "\uE0BF",
        "\uE0C0", "\uE0C1", "\uE0C2", "\uE0C3", "\uE0C4", "\uE0C5", "\uE0C6", "\uE0C7",
        "\uE0C8", "\uE0C9", "\uE0CA", "\uE0CB", "\uE0CC", "\uE0CD", "\uE0CE", "\uE0CF",
        "\uE0D0", "\uE0D1", "\uE0D2", "\uE0D3", "\uE0D4", "\uE0D5", "\uE0D6", "\uE0D7",
        "\uE0D8", "\uE0D9", "\uE0DA", "\uE0DB", "\uE0DC", "\uE0DD", "\uE0DE", "\uE0DF",
        "\uE0E0", "\uE0E1", "\uE0E2", "\uE0E3", "\uE0E4", "\uE0E5", "\uE0E6", "\uE0E7",
        "\uE0E8", "\uE0E9", "\uE0EA", "\uE0EB", "\uE0EC", "\uE0ED", "\uE0EE", "\uE0EF",
        "\uE0F0", "\uE0F1", "\uE0F2", "\uE0F3", "\uE0F4", "\uE0F5", "\uE0F6", "\uE0F7",
        "\uE0F8", "\uE0F9", "\uE0FA", "\uE0FB", "\uE0FC", "\uE0FD", "\uE0FE", "\uE0FF",
        "\uE100", "\uE101", "\uE102", "\uE103", "\uE104", "\uE105", "\uE106", "\uE107",
        "\uE108", "\uE109", "\uE10A", "\uE10B", "\uE10C", "\uE10D", "\uE10E", "\uE10F",
        "\uE110", "\uE111", "\uE112", "\uE113", "\uE114", "\uE115", "\uE116", "\uE117",
        "\uE118", "\uE119", "\uE11A", "\uE11B", "\uE11C", "\uE11D", "\uE11E", "\uE11F",
        "\uE120", "\uE121", "\uE122", "\uE123", "\uE124", "\uE125", "\uE126", "\uE127",
        "\uE128", "\uE129", "\uE12A", "\uE12B", "\uE12C", "\uE12D", "\uE12E", "\uE12F",
        "\uE130", "\uE131", "\uE132", "\uE133", "\uE134", "\uE135", "\uE136", "\uE137",
        "\uE138", "\uE139", "\uE13A", "\uE13B", "\uE13C", "\uE13D", "\uE13E", "\uE13F",
        "\uE140", "\uE141", "\uE142", "\uE143", "\uE144", "\uE145", "\uE146", "\uE147",
        "\uE148", "\uE149", "\uE14A", "\uE14B", "\uE14C", "\uE14D", "\uE14E", "\uE14F",
        "\uE150", "\uE151", "\uE152", "\uE153", "\uE154", "\uE155", "\uE156", "\uE157",
        "\uE158", "\uE159", "\uE15A", "\uE15B", "\uE15C", "\uE15D", "\uE15E", "\uE15F",
        "\uE160", "\uE161", "\uE162", "\uE163", "\uE164", "\uE165", "\uE166", "\uE167",
        "\uE168", "\uE169", "\uE16A", "\uE16B", "\uE16C", "\uE16D", "\uE16E", "\uE16F",
        "\uE170", "\uE171", "\uE172", "\uE173", "\uE174", "\uE175", "\uE176", "\uE177",
        "\uE178", "\uE179", "\uE17A", "\uE17B", "\uE17C", "\uE17D", "\uE17E", "\uE17F",
        "\uE180", "\uE181", "\uE182", "\uE183", "\uE184", "\uE185", "\uE186", "\uE187",
        "\uE188", "\uE189", "\uE18A", "\uE18B", "\uE18C", "\uE18D", "\uE18E", "\uE18F",
        "\uE190", "\uE191", "\uE192", "\uE193", "\uE194", "\uE195", "\uE196", "\uE197",
        "\uE198", "\uE199", "\uE19A", "\uE19B", "\uE19C", "\uE19D", "\uE19E", "\uE19F",
        "\uE1A0", "\uE1A1", "\uE1A2", "\uE1A3", "\uE1A4", "\uE1A5", "\uE1A6", "\uE1A7",
        "\uE1A8", "\uE1A9", "\uE1AA", "\uE1AB", "\uE1AC", "\uE1AD", "\uE1AE", "\uE1AF",
        "\uE1B0", "\uE1B1", "\uE1B2", "\uE1B3", "\uE1B4", "\uE1B5", "\uE1B6", "\uE1B7",
        "\uE1B8", "\uE1B9", "\uE1BA", "\uE1BB", "\uE1BC", "\uE1BD", "\uE1BE", "\uE1BF",
        "\uE1C0", "\uE1C1", "\uE1C2", "\uE1C3", "\uE1C4", "\uE1C5", "\uE1C6", "\uE1C7",
        "\uE1C8", "\uE1C9", "\uE1CA", "\uE1CB", "\uE1CC", "\uE1CD", "\uE1CE", "\uE1CF",
        "\uE1D0", "\uE1D1", "\uE1D2", "\uE1D3", "\uE1D4", "\uE1D5", "\uE1D6", "\uE1D7",
        "\uE1D8", "\uE1D9", "\uE1DA", "\uE1DB", "\uE1DC", "\uE1DD", "\uE1DE", "\uE1DF",
        "\uE1E0", "\uE1E1", "\uE1E2", "\uE1E3", "\uE1E4", "\uE1E5", "\uE1E6", "\uE1E7",
        "\uE1E8", "\uE1E9", "\uE1EA", "\uE1EB", "\uE1EC", "\uE1ED", "\uE1EE", "\uE1EF",
        "\uE1F0", "\uE1F1", "\uE1F2", "\uE1F3", "\uE1F4", "\uE1F5", "\uE1F6", "\uE1F7",
        "\uE1F8", "\uE1F9", "\uE1FA", "\uE1FB", "\uE1FC", "\uE1FD", "\uE1FE", "\uE1FF",
        "\uE200", "\uE201", "\uE202", "\uE203", "\uE204", "\uE205", "\uE206", "\uE207",
        "\uE208", "\uE209", "\uE20A", "\uE20B", "\uE20C",
    };

    private static final String[] KAO = {
        "(｡•̀ᴗ-)✧","(๑˃̵ᴗ˂̵)و","(๑•̀ㅂ•́)و✧","(◍•ᴗ•◍)",
        "╰(*°▽°*)╯","(≧∇≦)ﾉ","(＾▽＾)","✧٩(ˊωˋ*)و✧",
        "ฅ^•ﻌ•^ฅ","(•ω•)","(￣▽￣*)","(⌒▽⌒)☆",
        "(o゜▽゜)o☆","＼(￣▽￣)／","(◔◡◔)","／(=✪ x ✪=)＼",
        "¯\\_(ツ)_/¯","(ー_ー゛)","(￢_￢)","(¬_¬)",
        "(⇀‸↼‶)","(｡ŏ_ŏ)","(・∀・)","_(:з」∠)_",
        "(╯°□°）╯︵ ┻━┻","(´;ω;｀)","Σ(°△°|||)","(◎ロ◎)",
        "(∪.∪ )...zzz",
    };

    public boolean visible;
    public int scroll;
    public int tab;

    /** Screen 注入的关闭请求钩子（播放关闭动画）；null 时直接隐藏（D07-6）。 */
    public Runnable closeRequest;

    private void requestClose() {
        if (closeRequest != null) closeRequest.run();
        else visible = false;
    }

    public void render(DrawContext g, int mouseX, int mouseY,
            TextRenderer font, ChatBubbleTheme.Colors c,
            int panelX, int panelW, int barTop, int iconS, int pad, float alpha) {
        if (!visible) return;
        int a255 = (int) (255 * alpha);
        int sendX = panelX + panelW - pad - iconS + 2;

        boolean isKaomoji = tab == 1;
        boolean isCustom = tab == 2;
        int natural = isKaomoji ? KAO_COLS * KAO_COL_W + 8
            : isCustom ? EMOTE_COLS * EMOTE_SLOT + 8 : COLS * SLOT + 8;
        int pw = fitWidth(natural, panelW);
        int px = clampX(sendX + iconS / 2 - pw / 2, pw, panelX, panelW);
        int py = Math.max(2, barTop - PANEL_H - 4);

        String[] tabLabels = {
            Text.translatable("e33chat.emoji.tab_emoji").getString(),
            Text.translatable("e33chat.emoji.tab_kaomoji").getString(),
            Text.translatable("e33chat.emoji.tab_custom").getString()
        };
        int tabW = pw / tabLabels.length;
        int panelBg = ChatBubbleTheme.alphaBlend(c.popupBg(), a255);
        int border = ChatBubbleTheme.alphaBlend(c.divider(), a255);
        com.niuqu.chatbubble.render.RoundRectRenderer.panel(g, px, py, pw, PANEL_H, 9f, panelBg, border);
        for (int t = 0; t < tabLabels.length; t++) {
            int tx = px + t * tabW;
            if (t == tab)
                com.niuqu.chatbubble.render.RoundRectRenderer.fill(g, tx + 2, py + 2, tx + tabW - 2, py + TAB_H, 6f,
                    ChatBubbleTheme.alphaBlend(c.inputBg(), a255));
            String label = tabLabels[t];
            g.drawText(font, label,
                tx + tabW / 2 - font.getWidth(label) / 2,
                py + (TAB_H - font.fontHeight) / 2 + 2,
                ChatBubbleTheme.alphaBlend(c.textPrimary(), a255), false);
        }
        g.fill(px + 4, py + TAB_H, px + pw - 4, py + TAB_H + 1,
            ChatBubbleTheme.alphaBlend(c.divider(), a255));

        int cy = py + TAB_H + 1;
        int ch = PANEL_H - TAB_H - 1;

        if (isKaomoji) {
            renderKaomojiList(g, mouseX, mouseY, font, c, px, cy, pw, ch, alpha);
        } else if (isCustom) {
            renderEmoteGrid(g, mouseX, mouseY, font, c, px, cy, pw, ch, alpha);
        } else {
            renderEmojiGrid(g, mouseX, mouseY, font, c, px, cy, pw, ch, gridCols(pw), alpha);
        }
    }

    private void renderEmoteGrid(DrawContext g, int mouseX, int mouseY,
            TextRenderer font, ChatBubbleTheme.Colors c,
            int px, int cy, int pw, int ch, float alpha) {
        int a255 = (int) (255 * alpha);
        java.util.List<java.io.File> emotes = EmoteStore.list();
        int cols = Math.max(1, (pw - 8) / EMOTE_SLOT);
        int n = emotes.size() + 1; // +1 add slot
        int rows = (n + cols - 1) / cols;
        int totalH = rows * EMOTE_SLOT + 4;
        int maxScroll = Math.max(0, totalH - ch + 4);
        scroll = MathHelper.clamp(scroll, 0, maxScroll);

        g.enableScissor(px + 1, cy + 1, px + pw - 1, cy + ch - 1);
        int sy = cy + 2 - scroll;
        for (int i = 0; i < n; i++) {
            int col = i % cols;
            int row = i / cols;
            int ex = px + 4 + col * EMOTE_SLOT;
            int ey = sy + row * EMOTE_SLOT;
            if (ey + EMOTE_SLOT <= cy || ey >= cy + ch) continue;
            boolean hover = mouseX >= ex && mouseX <= ex + EMOTE_SLOT - 1
                && mouseY >= ey && mouseY <= ey + EMOTE_SLOT - 1;
            if (hover)
                com.niuqu.chatbubble.render.RoundRectRenderer.fill(g, ex, ey, ex + (EMOTE_SLOT - 1), ey + (EMOTE_SLOT - 1), 4f, com.niuqu.chatbubble.render.ChatBubbleTheme.alphaBlend(c.popupHover(), (int)(255 * alpha)));
            if (i < emotes.size()) {
                java.io.File f = emotes.get(i);
                net.minecraft.util.Identifier tex = EmoteStore.texture(f);
                if (tex != null)
                    com.niuqu.chatbubble.texture.ColoredTextureRenderer.drawWithAlpha(g, tex,
                        ex + 4, ey + 4, EMOTE_SLOT - 8, EMOTE_SLOT - 8, alpha);
                else
                    g.drawText(font, "?", ex + EMOTE_SLOT / 2 - 3,
                        ey + (EMOTE_SLOT - font.fontHeight) / 2,
                        com.niuqu.chatbubble.render.ChatBubbleTheme.alphaBlend(c.textMuted(), a255), false);
                if (hover) {
                    com.niuqu.chatbubble.texture.ColoredTextureRenderer.drawWithAlpha(g,
                        com.niuqu.chatbubble.texture.UiTextureManager.rl(com.niuqu.chatbubble.texture.UiElement.CLOSE_BG),
                        ex + EMOTE_SLOT - 10, ey, 10, 10, alpha);
                    g.drawText(font, "✕", ex + EMOTE_SLOT - 8, ey + 1, c.closeText(), false);
                }
            } else {
                g.drawText(font, "+", ex + EMOTE_SLOT / 2 - 3,
                    ey + (EMOTE_SLOT - font.fontHeight) / 2,
                    com.niuqu.chatbubble.render.ChatBubbleTheme.alphaBlend(c.textPrimary(), a255), false);
            }
        }
        g.disableScissor();
    }

    private static int emojiContentHeight(int cols) {
        int h = 0;
        for (int s = 0; s < CATEGORY_START.length; s++) {
            h += HEADER_H;
            h += ((CATEGORY_COUNT[s] + cols - 1) / cols) * SLOT;
        }
        return h + 4;
    }

    private static int emojiIndexAt(int mx, int my, int px, int cy, int pw, int scroll) {
        int cols = gridCols(pw);
        int y = cy + 2 - scroll;
        for (int s = 0; s < CATEGORY_START.length; s++) {
            y += HEADER_H;
            int rows = (CATEGORY_COUNT[s] + cols - 1) / cols;
            for (int j = 0; j < CATEGORY_COUNT[s]; j++) {
                int ex = px + 4 + (j % cols) * SLOT;
                int ey = y + (j / cols) * SLOT;
                if (mx >= ex && mx <= ex + SLOT - 1 && my >= ey && my <= ey + SLOT - 1) {
                    return CATEGORY_START[s] + j;
                }
            }
            y += rows * SLOT;
        }
        return -1;
    }

    private void renderEmojiGrid(DrawContext g, int mouseX, int mouseY,
            TextRenderer font, ChatBubbleTheme.Colors c,
            int px, int cy, int pw, int ch, int cols, float alpha) {
        int a255 = (int) (255 * alpha);
        int totalH = emojiContentHeight(cols);
        int maxScroll = Math.max(0, totalH - ch + 4);
        scroll = MathHelper.clamp(scroll, 0, maxScroll);

        g.enableScissor(px + 1, cy + 1, px + pw - 1, cy + ch - 1);
        int y = cy + 2 - scroll;
        for (int s = 0; s < CATEGORY_START.length; s++) {
            if (y + HEADER_H > cy && y < cy + ch) {
                String title = CATEGORY_NAMES[s];
                int ty = y + (HEADER_H - font.fontHeight) / 2;
                g.drawText(font, title, px + 6, ty,
                    com.niuqu.chatbubble.render.ChatBubbleTheme.alphaBlend(c.textSecondary(), a255), false);
                int lineX = px + 6 + font.getWidth(title) + 6;
                int lineY = y + HEADER_H / 2;
                if (lineX < px + pw - 6) {
                    g.fill(lineX, lineY, px + pw - 6, lineY + 1,
                        com.niuqu.chatbubble.render.ChatBubbleTheme.alphaBlend(c.divider(), a255));
                }
            }
            y += HEADER_H;
            int rows = (CATEGORY_COUNT[s] + cols - 1) / cols;
            for (int j = 0; j < CATEGORY_COUNT[s]; j++) {
                int ex = px + 4 + (j % cols) * SLOT;
                int ey = y + (j / cols) * SLOT;
                if (ey + SLOT <= cy || ey >= cy + ch) continue;
                String emoji = EMOTES[CATEGORY_START[s] + j];
                int gw = font.getWidth(emoji);
                int gh = font.fontHeight;
                int gx = ex + (SLOT - gw) / 2;
                int gy = ey + (SLOT - gh) / 2;
                boolean hover = mouseX >= ex && mouseX <= ex + SLOT - 1
                    && mouseY >= ey && mouseY <= ey + SLOT - 1;
                if (hover) {
                    // 收紧到字形本身（而不是整个 18px 格子），避免高亮框看起来偏心。
                    com.niuqu.chatbubble.render.RoundRectRenderer.fill(g,
                        gx - 2, gy - 2, gx + gw + 2, gy + gh + 2, 4f,
                        com.niuqu.chatbubble.render.ChatBubbleTheme.alphaBlend(c.popupHover(), a255));
                }
                g.drawText(font, emoji, gx, gy + 1,
                    com.niuqu.chatbubble.render.ChatBubbleTheme.alphaBlend(0xFFFFFFFF, a255), false);
            }
            y += rows * SLOT;
        }
        g.disableScissor();
    }

    private void renderKaomojiList(DrawContext g, int mouseX, int mouseY,
            TextRenderer font, ChatBubbleTheme.Colors c,
            int px, int cy, int pw, int ch, float alpha) {
        int a255 = (int) (255 * alpha);
        int kCols = KAO_COLS;
        int kColW = (pw - 8) / kCols;
        int totalH = ((KAO.length + kCols - 1) / kCols) * KAO_ITEM_H + 4;
        int maxScroll = Math.max(0, totalH - ch + 4);
        scroll = MathHelper.clamp(scroll, 0, maxScroll);

        g.enableScissor(px + 1, cy + 1, px + pw - 1, cy + ch - 1);
        int sy = cy + 2 - scroll;
        for (int i = 0; i < KAO.length; i++) {
            int col = i % kCols;
            int row = i / kCols;
            int ex = px + 4 + col * kColW;
            int ey = sy + row * KAO_ITEM_H;
            if (ey + KAO_ITEM_H <= cy || ey >= cy + ch) continue;
            if (mouseX >= ex && mouseX <= ex + kColW - 1
                && mouseY >= ey && mouseY <= ey + KAO_ITEM_H - 1)
                com.niuqu.chatbubble.render.RoundRectRenderer.fill(g, ex, ey, ex + (kColW - 1), ey + (KAO_ITEM_H - 1), 4f, com.niuqu.chatbubble.render.ChatBubbleTheme.alphaBlend(c.popupHover(), (int)(255 * alpha)));
            g.drawText(font, KAO[i],
                ex + 2, ey + (KAO_ITEM_H - font.fontHeight) / 2, com.niuqu.chatbubble.render.ChatBubbleTheme.alphaBlend(c.textPrimary(), a255), false);
        }
        g.disableScissor();
    }

    public String handleClick(int mx, int my,
            TextRenderer font, ChatBubbleTheme.Colors c,
            int panelX, int panelW, int barTop, int iconS, int pad) {
        if (!visible) return null;
        int sendX = panelX + panelW - pad - iconS + 2;

        int iconY = barTop + (ChatBubbleScreen.BAR_H - iconS) / 2;
        int emojiIconX = sendX - iconS - 6;
        if (mx >= emojiIconX && mx <= emojiIconX + iconS && my >= iconY && my <= iconY + iconS) {
            requestClose();
            return "";
        }

        boolean isKaomoji = tab == 1;
        boolean isCustom = tab == 2;
        int natural = isKaomoji ? KAO_COLS * KAO_COL_W + 8
            : isCustom ? EMOTE_COLS * EMOTE_SLOT + 8 : COLS * SLOT + 8;
        int pw = fitWidth(natural, panelW);
        int px = clampX(sendX + iconS / 2 - pw / 2, pw, panelX, panelW);
        int py = Math.max(2, barTop - PANEL_H - 4);

        if (mx < px || mx > px + pw || my < py || my > py + PANEL_H) {
            requestClose();
            return null;
        }

        if (my < py + TAB_H) {
            int tabW = pw / 3;
            int t = (mx - px) / tabW;
            if (t >= 0 && t <= 2) { tab = t; scroll = 0; }
            return "";
        }

        int cy = py + TAB_H + 1;
        if (isKaomoji) {
            int cw = (pw - 8) / KAO_COLS;
            int col = (mx - px - 4) / cw;
            int row = (my - cy - 2 + scroll) / KAO_ITEM_H;
            int idx = row * KAO_COLS + col;
            if (idx >= 0 && idx < KAO.length) return KAO[idx];
        } else if (isCustom) {
            int cols = Math.max(1, (pw - 8) / EMOTE_SLOT);
            java.util.List<java.io.File> emotes = EmoteStore.list();
            int col = (mx - px - 4) / EMOTE_SLOT;
            int row = (my - cy - 2 + scroll) / EMOTE_SLOT;
            int idx = row * cols + col;
            if (idx < 0) return null;
            if (idx < emotes.size()) {
                java.io.File f = emotes.get(idx);
                int ex = px + 4 + col * EMOTE_SLOT;
                int ey = cy + 2 - scroll + row * EMOTE_SLOT;
                if (mx >= ex + EMOTE_SLOT - 10 && mx <= ex + EMOTE_SLOT
                    && my >= ey && my <= ey + 10)
                    return "@EMOTE_DEL:" + f.getAbsolutePath();
                return "@EMOTE:" + f.getAbsolutePath();
            }
            if (idx == emotes.size()) return "@EMOTE_ADD";
            return null;
        } else {
            int idx = emojiIndexAt(mx, my, px, cy, pw, scroll);
            if (idx >= 0) return EMOTES[idx];
        }
        return null;
    }

    public void handleScroll(double scrollY) {
        boolean isKaomoji = tab == 1;
        boolean isCustom = tab == 2;
        int totalH;
        if (isKaomoji) {
            totalH = ((KAO.length + KAO_COLS - 1) / KAO_COLS) * KAO_ITEM_H + 4;
        } else if (isCustom) {
            int cols = Math.max(1, (EMOTE_COLS * EMOTE_SLOT + 8 - 8) / EMOTE_SLOT);
            int n = EmoteStore.list().size() + 1;
            totalH = ((n + cols - 1) / cols) * EMOTE_SLOT + 4;
        } else {
            totalH = emojiContentHeight(COLS);
        }
        int ch = PANEL_H - TAB_H - 1;
        int maxScroll = Math.max(0, totalH - ch + 4);
        scroll = MathHelper.clamp(scroll - (int) scrollY * 20, 0, maxScroll);
    }
}
