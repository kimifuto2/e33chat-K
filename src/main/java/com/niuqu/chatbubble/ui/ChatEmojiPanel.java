package com.niuqu.chatbubble.ui;
import com.niuqu.chatbubble.texture.UiTextureManager;
import com.niuqu.chatbubble.texture.ColoredTextureRenderer;
import com.niuqu.chatbubble.render.ChatBubbleTheme;
import com.niuqu.chatbubble.ChatBubbleScreen;
import com.niuqu.chatbubble.ChatBubbleClientSetup;
import com.niuqu.chatbubble.render.Animation;
import com.niuqu.chatbubble.store.RecentEmojiStore;

import net.minecraft.client.gui.Font;
import com.niuqu.chatbubble.render.UiCanvas;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;

import java.util.List;

public class ChatEmojiPanel {
    private static final int PANEL_H = 132;
    private static final int TAB_H = 18;
    private static final int TAB_COUNT = 3;
    /** 选中块 / 标签可点区域在顶栏内上下各留 2 个逻辑像素（贴着分隔线会显得脏）。 */
    private static final int TAB_PAD_Y = 2;
    /** 顶栏切换动画：面板宽度/位置 + 滑动胶囊 190ms（easeOutCubic）。 */
    private static final long TAB_ANIM_MS = 190L;
    /** 内容 fade-through：旧内容 60ms 淡出（完全退场后再进入），随后新内容用 125ms 淡入并从 tab 方向滑入 4px。 */
    private static final long TAB_CONTENT_OUT_MS = 60L;
    private static final long TAB_CONTENT_IN_DELAY_MS = TAB_CONTENT_OUT_MS;
    private static final long TAB_CONTENT_IN_MS = 125L;
    /** 顶栏标签文字相对原字体缩小：18px 顶栏里 9px 原字号偏大，选中块留边后只剩 14px 高。 */
    private static final float TAB_LABEL_SCALE = 0.75f;
    private static final int COLS = 9;
    private static final int SLOT = 18;
    private static final int EMOJI_RECENT_MAX = 18;
    private static final int KAO_RECENT_MAX = 10;
    private static final int KAO_ITEM_H = 13;
    private static final int KAO_COLS = 2;
    private static final int KAO_COL_W = 90;
    private static final int EMOTE_SLOT = 26;
    private static final int EMOTE_COLS = 5;
    /** 滚动条向面板内缩，避免滑块底部越过圆角。 */
    private static final int SCROLLBAR_INSET_X = 6;
    private static final int SCROLLBAR_INSET_Y = 5;

    // 面板宽度自适应：聊天面板按固定物理宽设计（6x 时 panelW 收缩到 ~166），
    // 表情面板若固定 170 逻辑宽会反超面板 → clamp 边界反转 → 溢出屏幕左边。
    // 收缩到 panelW-4（保证 clamp 右界 ≥ 左界），最小 100。
    private static int fitWidth(int natural, int panelW) {
        return Math.max(100, Math.min(natural, panelW - 4));
    }

    // 表情列数随实际宽度收缩（SLOT 不变）
    private static int gridCols(int pw) {
        // 右侧预留 12px 滚动条槽（4px 左边距 + 内容 + 6px 间隙 + 2px 滚动条 + 4px 右边距）。
        return Math.max(1, (pw - 16) / SLOT);
    }

    // 弹层 x 夹在聊天面板内且不超屏幕左右（表情/快捷/搜索共用模式）
    private static int clampX(int px, int pw, int panelX, int panelW) {
        int screenW = net.minecraft.client.Minecraft.getInstance().getWindow().getGuiScaledWidth();
        int max = Math.min(panelX + panelW - pw - 2, screenW - pw - 2);
        return Mth.clamp(px, Math.min(panelX + 2, max), max);
    }

    private static int naturalWidth(int tabIndex) {
        // +16：左右各 4px 边距之外，右侧多留 8px 给滚动条（内容右缘 pw-12，滚动条 pw-6..pw-4，间隙 6px）。
        return tabIndex == 1 ? KAO_COLS * KAO_COL_W + 16
            : tabIndex == 2 ? EMOTE_COLS * EMOTE_SLOT + 16 : COLS * SLOT + 16;
    }

    private static int panelWidthFor(int tabIndex, int panelW) {
        return fitWidth(naturalWidth(tabIndex), panelW);
    }

    private static int panelLeftFor(int pw, int panelX, int panelW, int iconS, int pad) {
        int sendX = panelX + panelW - pad - iconS + 2;
        return clampX(sendX + iconS / 2 - pw / 2, pw, panelX, panelW);
    }

    /** 当前帧渲染/命中应使用的面板宽度（动画中取插值结果；首帧/未初始化取目标值）。 */
    private float currentPanelW(int panelW) {
        return uiGeomInit ? animPw : panelWidthFor(tab, panelW);
    }

    private float currentPanelX(int panelX, int panelW, int iconS, int pad) {
        if (uiGeomInit) return animPx;
        int pw = panelWidthFor(tab, panelW);
        return panelLeftFor(pw, panelX, panelW, iconS, pad);
    }

    private static boolean animationOn() {
        return ChatBubbleClientSetup.config().animationEnabled();
    }

    private void resetTabAnimation() {
        uiGeomInit = false;
        tabAnimating = false;
        contentAnimating = false;
        prevTab = -1;
        suppressScrollbar = false;
        lastPillValid = false;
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

    // Kaomoji list curated from https://emoticon.io/kaomoji (183 faces, 20 categories).
    private static final int KAO_HEADER_H = 18;
    private static final String[] KAO_CATEGORY_NAMES = {
        "\u5f00\u5fc3",
        "\u96be\u8fc7",
        "\u559c\u6b22",
        "\u751f\u6c14",
        "\u53ef\u7231",
        "\u732b\u732b",
        "\u644a\u624b",
        "\u60ca\u8bb6",
        "\u54ed\u6ce3",
        "\u5174\u594b",
        "\u7591\u60d1",
        "\u718a\u718a",
        "\u72d7\u72d7",
        "\u6380\u684c",
        "\u5acc\u5f03",
        "\u97f3\u4e50",
        "\u9b54\u6cd5",
        "\u6218\u6597",
        "\u62b1\u62b1",
        "\u8df3\u821e"
    };
    private static final int[] KAO_CATEGORY_START = {0, 13, 19, 30, 41, 56, 68, 74, 84, 94, 102, 112, 122, 129, 136, 144, 151, 158, 165, 173};
    private static final int[] KAO_CATEGORY_COUNT = {13, 6, 11, 11, 15, 12, 6, 10, 10, 8, 10, 10, 7, 7, 8, 7, 7, 7, 8, 10};
    private static final String[] KAO = {
        // happy (13)
        "(\u25d5\u203f\u25d5)",
        "(\uff61\u25d5\u203f\u25d5\uff61)",
        "(\u25e0\u203f\u25e0)",
        "(\u25e0\u203f\u25e0\u273f)",
        "(\u30ce\u25d5\u30ee\u25d5)\u30ce",
        "(\u25d5\u203f\u25d5)\u2661",
        "(\u2312\u203f\u2312)",
        "(\u2727\u03c9\u2727)",
        "(\u2267\u25e1\u2266)",
        "(^\u25bd^)",
        "(\u25cf\u00b4\u03c9\uff40\u25cf)",
        "(\uff3e\u25bd\uff3e)",
        "(\u25cd\u2022\u1d17\u2022\u25cd)",
        // sad (6)
        "(\u00b4\u30fb\u03c9\u30fb`)",
        "(\u25de\u2038\u25df)",
        "(\u00b4;\ufe35;`)",
        "(\u256f\ufe35\u2570,)",
        "(\u4e2a_\u4e2a)",
        "(\u3063- \u2038 \u2013 \u03c2)",
        // love (11)
        "(\u2661\u00b0\u25bd\u00b0\u2661)",
        "(\uff61\u2665\u203f\u2665\uff61)",
        "(\u273f\u25e0\u203f\u25e0)",
        "(\u00b4\u2200\uff40)\u2661",
        "(*^3^)/~\u2661",
        "(\u00b4,,\u2022\u03c9\u2022,,)\u2661",
        "\u2661(\u25e1\u203f\u25e1)",
        "(\u0254\u02c6 \u00b3(\u02c6\u2323\u02c6c)",
        "(\u2665\u03c9\u2665*)",
        "(\u706c\u2665\u03c9\u2665\u706c)",
        "(\u00b4\u03b5\uff40 )\u2661",
        // angry (11)
        "(\u256c \u00d2\ufe4f\u00d3)",
        "(\u30ce\u0ca0\u76ca\u0ca0)\u30ce",
        "(\u256c\u2256_\u2256)",
        "(\u0e07'\u0300-'\u0301)\u0e07",
        "(\u21c0\u2038\u21bc\u2036)",
        "(\u251b\u25c9\u0414\u25c9)\u251b",
        "(\u15d2\u15e3\u15d5)\u055e",
        "\u0449(\u309d\u0414)\u0449",
        "(\u2021\u25bc\u76ca\u25bc)",
        "(\u2256_\u2256 )",
        "(\u2580\u033f\u0139\u032f\u2580\u033f \u033f)",
        // cute (15)
        "(\u25d5\u1d17\u25d5\u273f)",
        "(\u3002\u25d5\u203f\u25d5\u3002)",
        "(\u25e0\u1d17\u25e0\u273f)",
        "(\u2267\u25e1\u2266) \u2661",
        "(\u273f\u2579\u25e1\u2579)",
        "(\u25d5\u203f\u25d5\u273f)",
        "(\u2022\u1d17\u2022\u2741)",
        "(\u00b4\ua4b3`)\u2661",
        "(\u1d54\u1d25\u1d54)",
        "(\u25d5\u1d25\u25d5)",
        "\u2661(\u02c6\u203f\u02c6)\u2661",
        "(\u25cd\u2022\u1d17\u2022\u25cd)\u2764",
        "(\u2040\u15e2\u2040)",
        "(\ua20d\u1d17\ua20d)",
        "(\u273f \u2665\u203f\u2665)",
        // cat (12)
        "(=^\u30fb^=)",
        "(=^\uff65\uff6a\uff65^=)",
        "(=\u2460\u03c9\u2460=)",
        "(=\u2180\u03c9\u2180=)",
        "(=^-\u03c9-^=)",
        "(=^\u2025^=)",
        "\u2093\u02da. \u029a(=^\u30fb\u03c9\u30fb^=)\u025e .\u02da\u2093",
        "(^\u30fbo\u30fb^)",
        "(=^-^=)",
        "(=\uff40\u03c9\u00b4=)",
        "(=^\u30fb\u03c9\u30fb^=)",
        "\u3147\u3145\u3147",
        // shrug (6)
        "\u256e(\u256f_\u2570)\u256d",
        "\u256e(\u2500\u25bd\u2500)\u256d",
        "\u256e(\u256f\u2200\u2570)\u256d",
        "\u2510(\u00b4\u2200\uff40)\u250c",
        "\u2510(\u00b4\u0434`)\u250c",
        "\u256e(\u2032\uff5e\u2035\u301e)\u256d",
        // surprised (10)
        "(\u2299_\u2299)",
        "(\u00b0o\u00b0)",
        "(\u2609_\u2609)",
        "\u03a3(\u00b0\u25b3\u00b0|||)",
        "(((( ;\u00b0\u0414\u00b0))))",
        "(\u2299\u02cd\u2299)",
        "(\u00b0\u30ed\u00b0)",
        "(\u00b0\u25b3\u00b0)",
        "(;\u309c\u25cb\u309c)",
        "w(\u00b0o\u00b0)w",
        // crying (10)
        "(\u2565_\u2565)",
        "(;\u00b4\u0f0e\u0eb6\u0414\u0f0e\u0eb6`)",
        "(\u0ca5\ufe4f\u0ca5)",
        "(\u30ce\u0414`)\u30fb\u309c\u30fb\u3002",
        "(;\u03c9;)",
        "(\u00b4;\u03c9;`)",
        "(\u2565\u11ba\u2565;)",
        "\u3002\u309a(\u309a\u00b4\u0414`\u309a)\u309a\u3002",
        "( ;\u2200;)",
        "(;\u00b4\u03c1`)",
        // excited (8)
        "\u0669(\u25d5\u203f\u25d5\uff61)\u06f6",
        "(\uff89\u25d5\u30ee\u25d5)\uff89*:\u30fb\uff9f\u2727",
        "\u2606*:.\uff61.o(\u2267\u25bd\u2266)o.\uff61.:*\u2606",
        "(\u30ce\u2267\u2200\u2266)\u30ce",
        "\uff3c(\u25ceo\u25ce)\uff0f",
        "(\u2605\u03c9\u2605)",
        "(\u3063\u02d8\u03c9\u02d8\u03c2)",
        "\u30fd(\u2661\u203f\u2661)\u30ce",
        // confused (10)
        "(\u2299_\u2609)",
        "(\u30fb\u30fb?)",
        "(\u25ce_\u25ce;)",
        "(?_?)",
        "(\u2022\u0e34_\u2022\u0e34)?",
        "(\u00b4-\u03c9-`)",
        "(@_@)",
        "(\u309c-\u309c)",
        "(\u00ac\u203f\u00ac )",
        "(=\u03c9=;)",
        // bear (10)
        "\u0295\u2022\u1d25\u2022\u0294",
        "\u0295 \u2022\u0301\u0608\u2022\u0300 \u208e",
        "\u0295\u00b4\u2022\u1d25\u2022`\u0294",
        "\u0295 \u00b7\u1d25\u00b7\u0294",
        "\u0295\u2022\u032b\u0361\u2022\u0294",
        "\u0295\u00b7\u1d25\u00b7\u0294",
        "\u0295 \ua20d\u1d25\ua20d\u0294",
        "\u0295\u2609\u1d25\u2609\u0294",
        "(\uffe3(\uff74)\uffe3)",
        "\u0295\u2192\u1d25\u2190\u0294",
        // dog (7)
        "\u222a\u30fb\u03c9\u30fb\u222a",
        "\u222a \u033f\u2013\u22cf \u033f\u2013\u222a",
        "V\u25cf\u1d25\u25cfV",
        "U\u30fb\ufecc\u30fbU",
        "\u25bd\u30fb\u03c9\u30fb\u25bd",
        "U\u30fb\u1d25\u30fbU",
        "(\u25d5\u1d25\u25d5\u028b)",
        // tableflip (7)
        "(\u256f\u00b0\u25a1\u00b0)\u256f\ufe35 \u253b\u2501\u253b",
        "\u252c\u2500\u252c\u30ce( \u00ba _ \u00ba\u30ce)",
        "(\u256f\u2035\u25a1\u2032)\u256f\ufe35\u253b\u2501\u253b",
        "(\u30ce\u0ca0\u76ca\u0ca0)\u30ce\u5f61\u253b\u2501\u253b",
        "\u253b\u2501\u253b \ufe35\u30fd(`\u0414\u00b4)\uff89\ufe35 \u253b\u2501\u253b",
        "(\u251b\u25c9\u0414\u25c9)\u251b\u5f61\u253b\u2501\u253b",
        "(\uff89\u00b4\uff65\u03c9\uff65)\uff89 \uff90 \u253b\u2501\u253b",
        // disapproval (8)
        "\u0ca0_\u0ca0",
        "\u0ca0\u256d\u256e\u0ca0",
        "\u0ca0\u203f\u0ca0",
        "(\u0ca0_\u0ca0)",
        "\u0ca0\u2323\u0ca0",
        "( \u0360\u00b0 \u035f\u0296 \u0361\u00b0)",
        "(\u00ac_\u00ac)",
        "(\ub208_\ub208)",
        // music (7)
        "\u266a\u266b\u266a",
        "\u266a(\u00b4\u03b5` )",
        "\u266a\u30fd( \u2312o\u2312)\u4eba(\u2312-\u2312 )v \u266a",
        "(\u30ce\u2267\u2200\u2266)\u30ce \u2025\u2026\u2501\u2501\u2501\u2605",
        "\u266a\u266c((d\u2312\u03c9\u2312b))\u266c\u266a",
        "d(^_^)b",
        "\u266c\u2669\u266b\u266a\u263b",
        // magic (7)
        "(\u2229\uff40-\u00b4)\u2283\u2501\u2606\uff9f.*\u30fb\uff61\uff9f",
        "(\u30ce\u00b0\u2200\u00b0)\u30ce\u2312\u30fb*:.\uff61. .\uff61.:*\u30fb\u309c\uff9f\u30fb*",
        "\u2606.\u3002.:*(\u2312\u2207\u2312*).\u3002.:*\u2606",
        "\u2727*\u3002\u0669(\u02ca\u15dc\u02cb*)\u0648\u2727*\u3002",
        "(\uff89\u00b4\u30ee`)\uff89*: \u30fb\uff9f\u2727",
        "\u2282(\u25c9\u203f\u25c9)\u3064",
        "\u2501\u2501\u2501\u2501\u2501\u2501(\u309a\u2200\u309a)\u2501\u2501\u2501\u2501\u2501\u2501",
        // fight (7)
        "(\u0e07 \u2022\u0300_\u2022\u0301)\u0e07",
        "(\u0e07 \u0360\u00b0 \u035f\u0296 \u0361\u00b0)\u0e07",
        "(\u1557 \u0360\u00b0 \u0296\u032f \u0360\u00b0 )\u1557",
        "\u1566(\u00f2_\u00f3\u02c7)\u1564",
        "(\u00f2_\u00f3\u02c7)",
        "\u255a(\u0ca0_\u0ca0)=\u2510",
        "(\u2022\u0300\u1d17\u2022\u0301)\u0648 \u0311\u0311",
        // hug (8)
        "(\u3064\u25d5\u0c6a\u25d5)\u3064",
        "(\u3065\uffe3 \u00b3\uffe3)\u3065",
        "\u0f3c \u3064 \u25d5_\u25d5 \u0f3d\u3064",
        "(\u3063\u02d8\u0329\u256d\u256e\u02d8\u0329)\u3063",
        "\u2282(\u30fb\u25bd\u30fb\u2282)",
        "\u2282(\u00b4\u30fb\u03c9\u30fb\uff40\u2282)",
        "(o\u00b4\u2200`o)",
        "(\u2283\uff61\u2022\u0301\u203f\u2022\u0300\uff61)\u2283",
        // dance (10)
        "\u1555( \u141b )\u1557",
        "\u250c(\u2605\uff4f\u2606)\u2518",
        "\u266a\u250c|\u2235|\u2518\u266a",
        "\u2514(\uff3e\uff3e)\u2510",
        "\u250c(\u30fb\u3002\u30fb)\u2518\u266a",
        "(\u30ce^_^)\u30ce",
        "\u266a(\u250c\u30fb\u3002\u30fb)\u250c",
        "\u301c(\ua4aa\ua4b3\ua4aa)\u301c",
        "(~\u203e\u25bf\u203e)~",
        "~(\u02d8\u25be\u02d8~)",
    };
    public boolean visible;
    public int scroll;
    public int tab;

    private boolean scrollbarDragging;
    private int sbTrackX, sbTrackY, sbTrackH, sbThumbH, sbMaxScroll;
    /** 顶栏切换动画状态。tab 永远是目标标签；animPx/animPw 是当前帧绘制的面板几何。 */
    private boolean uiGeomInit;
    private boolean tabAnimating;
    private long tabAnimStartMs;
    private float tabFromPx, tabFromPw;
    private float animPx, animPw;
    /** 选中胶囊独立于面板宽度插值：从旧 tab 的胶囊矩形滑到新 tab 的目标矩形。 */
    private float tabFromPillL, tabFromPillR;
    private int lastPillL, lastPillR;
    private boolean lastPillValid;
    /** 内容 fade-through：prevTab/prevScroll 是淡出中的旧标签及其滚动位置。 */
    private boolean contentAnimating;
    private long contentAnimStartMs;
    private int prevTab = -1;
    private int prevScroll;
    private int contentDir;
    /** 淡出旧内容时临时禁止 drawScrollbar 写 sb* 字段，避免污染新标签的滚动条命中。 */
    private boolean suppressScrollbar;

    /** Screen 注入的关闭请求钩子（播放关闭动画）；null 时直接隐藏（D07-6）。 */
    public Runnable closeRequest;

    private void requestClose() {
        if (closeRequest != null) closeRequest.run();
        else visible = false;
    }

    public void render(UiCanvas g, int mouseX, int mouseY,
            Font font, ChatBubbleTheme.Colors c,
            int panelX, int panelW, int barTop, int iconS, int pad, float alpha) {
        if (!visible) { resetTabAnimation(); return; }
        int a255 = (int) (255 * alpha);
        long now = Util.getMillis();
        int targetW = panelWidthFor(tab, panelW);
        int targetX = panelLeftFor(targetW, panelX, panelW, iconS, pad);
        if (!uiGeomInit) {
            animPx = targetX;
            animPw = targetW;
            uiGeomInit = true;
        }
        int pw, px, pillL, pillR;
        if (!animationOn()) {
            tabAnimating = false;
            contentAnimating = false;
            prevTab = -1;
            animPx = targetX;
            animPw = targetW;
            pw = Math.round(animPw);
            px = Math.round(animPx);
            int[] b = tabBounds(px, pw);
            pillL = b[tab] + 2;
            pillR = b[tab + 1] - 2;
        } else if (tabAnimating) {
            float t = Mth.clamp((now - tabAnimStartMs) / (float) TAB_ANIM_MS, 0f, 1f);
            float e = Animation.easeOutCubic(t);
            animPx = tabFromPx + (targetX - tabFromPx) * e;
            animPw = tabFromPw + (targetW - tabFromPw) * e;
            // 胶囊的目标矩形按目标面板几何算；动画期间从旧胶囊矩形独立滑到新胶囊矩形。
            int[] tb = tabBounds(targetX, targetW);
            float toL = tb[tab] + 2;
            float toR = tb[tab + 1] - 2;
            pillL = Math.round(tabFromPillL + (toL - tabFromPillL) * e);
            pillR = Math.round(tabFromPillR + (toR - tabFromPillR) * e);
            if (t >= 1f) {
                tabAnimating = false;
                animPx = targetX;
                animPw = targetW;
                pillL = Math.round(toL);
                pillR = Math.round(toR);
            }
            pw = Math.round(animPw);
            px = Math.round(animPx);
        } else {
            // 窗口缩放 / 聊天面板宽度变化时，非动画态直接跟随目标几何。
            animPx = targetX;
            animPw = targetW;
            pw = Math.round(animPw);
            px = Math.round(animPx);
            int[] b = tabBounds(px, pw);
            pillL = b[tab] + 2;
            pillR = b[tab + 1] - 2;
        }
        lastPillL = pillL;
        lastPillR = pillR;
        lastPillValid = true;
        int py = Math.max(2, barTop - PANEL_H - 4);

        String[] tabLabels = {
            Component.translatable("e33chat.emoji.tab_emoji").getString(),
            Component.translatable("e33chat.emoji.tab_kaomoji").getString(),
            Component.translatable("e33chat.emoji.tab_custom").getString()
        };
        // 绘制、标签居中、点击命中共用这一组边界（把整条顶栏按 round 分成首尾相接的三块）。
        int[] tabBounds = tabBounds(px, pw);
        int tabTop = tabTop(py);
        int tabBottom = tabBottom(py);
        int panelBg = ChatBubbleTheme.alphaBlend(c.popupBg(), a255);
        int border = ChatBubbleTheme.alphaBlend(c.divider(), a255);
        com.niuqu.chatbubble.render.RoundRectRenderer.panel(g, px, py, pw, PANEL_H, 9f, panelBg, border);
        if (pillR - pillL > 2) {
            com.niuqu.chatbubble.render.RoundRectRenderer.fill(g, pillL, tabTop, pillR, tabBottom, 6f,
                ChatBubbleTheme.alphaBlend(c.inputBg(), a255));
        }
        for (int t = 0; t < tabLabels.length; t++) {
            int left = tabBounds[t];
            int right = tabBounds[t + 1];
            drawTabLabel(g, font, c, t, t == tab, tabLabels[t], left, right, tabTop, tabBottom, alpha);
        }
        int cy = py + TAB_H + 1;
        int ch = PANEL_H - TAB_H - 1;
        int contentTotalH = tab == 1 ? kaoContentHeight(KAO_COLS)
            : tab == 2 ? emoteContentHeight(pw) : emojiContentHeight(gridCols(pw));
        // 有滚动条时，顶部分隔线也在滚动条槽前停下，不与滚动条相接/重叠。
        int dividerRight = px + pw - (contentTotalH > ch ? 12 : 4);
        g.fill(px + 4, py + TAB_H, dividerRight, py + TAB_H + 1,
            ChatBubbleTheme.alphaBlend(c.divider(), a255));

        if (contentAnimating && prevTab >= 0
            && now - contentAnimStartMs >= TAB_CONTENT_OUT_MS + TAB_CONTENT_IN_MS) {
            contentAnimating = false;
            prevTab = -1;
        }
        if (contentAnimating && prevTab >= 0) {
            long elapsed = now - contentAnimStartMs;
            float outT = Mth.clamp(elapsed / (float) TAB_CONTENT_OUT_MS, 0f, 1f);
            if (outT < 1f) {
                float oldAlpha = alpha * (1f - outT * outT);
                int savedScroll = scroll;
                boolean savedSuppress = suppressScrollbar;
                scroll = prevScroll;
                suppressScrollbar = true;
                renderTabContent(g, prevTab, -9999, -9999, font, c, px, cy, pw, ch, oldAlpha);
                scroll = savedScroll;
                suppressScrollbar = savedSuppress;
            }
            float inT = Mth.clamp((elapsed - TAB_CONTENT_IN_DELAY_MS) / (float) TAB_CONTENT_IN_MS, 0f, 1f);
            if (inT > 0f) {
                float e = Animation.easeOutCubic(inT);
                float offsetX = contentDir * 4f * (1f - e);
                g.getMatrices().pushMatrix();
                g.getMatrices().translate(offsetX, 0f);
                renderTabContent(g, tab, mouseX, mouseY, font, c, px, cy, pw, ch, alpha * e);
                g.getMatrices().popMatrix();
            }
        } else {
            renderTabContent(g, tab, mouseX, mouseY, font, c, px, cy, pw, ch, alpha);
        }
    }

    private void renderTabContent(UiCanvas g, int tabIndex, int mouseX, int mouseY,
            Font font, ChatBubbleTheme.Colors c,
            int px, int cy, int pw, int ch, float alpha) {
        if (alpha <= 0.003f) return;
        if (tabIndex == 1) {
            renderKaomojiList(g, mouseX, mouseY, font, c, px, cy, pw, ch, alpha);
        } else if (tabIndex == 2) {
            renderEmoteGrid(g, mouseX, mouseY, font, c, px, cy, pw, ch, alpha);
        } else {
            renderEmojiGrid(g, mouseX, mouseY, font, c, px, cy, pw, ch, gridCols(pw), alpha);
        }
    }

    /**
     * 三个标签共用的水平边界：{ [0]=px, [1], [2], [3]=px+pw }。
     * 旧实现用 pw/3 截断，右侧余数不属于任何标签（点击会落到 t=3 被丢弃，标签中心也会偏）。
     * 改为 round 分配余数后，三块首尾相接覆盖整条顶栏，且绘制与点击用同一份数组。
     */
    private static int[] tabBounds(int px, int pw) {
        int[] bounds = new int[TAB_COUNT + 1];
        for (int i = 0; i <= TAB_COUNT; i++) {
            bounds[i] = px + Math.round(pw * i / (float) TAB_COUNT);
        }
        return bounds;
    }

    private static int tabTop(int py) { return py + TAB_PAD_Y; }
    private static int tabBottom(int py) { return py + TAB_H - TAB_PAD_Y; }

    /** 与绘制共用边界：只有落在 [tabTop, tabBottom) × [left, right) 内才算点中标签。 */
    private static int tabAt(int mx, int[] bounds) {
        for (int t = 0; t < TAB_COUNT; t++) {
            if (mx >= bounds[t] && mx < bounds[t + 1]) return t;
        }
        return -1;
    }

    /** 模组自带的 Fluent 彩色笑脸（emoji.png 第 3 格 😄，PUA 字形；白基色下保留原彩色）。 */
    private static String coloredTabEmoji() {
        return EMOTES[2];
    }

    /** 去掉旧标签开头无色的 Unicode 😊（U+1F60A）及紧跟的空格/变体选择符，后面改画彩色 PUA 字形。 */
    private static String stripLeadingTabEmoji(String label) {
        String s = label == null ? "" : label;
        int i = 0;
        while (i < s.length()) {
            int cp = s.codePointAt(i);
            if (cp == 0x1F60A || cp == 0xFE0F || Character.isWhitespace(cp)) {
                i += Character.charCount(cp);
                continue;
            }
            break;
        }
        return s.substring(i);
    }

    /**
     * 画单个标签。第 0 个标签的彩色笑脸按原生高度单独用白色基色绘制（否则会被标签文字色 tint 成
     * 暗色/单色），文字统一按 {@link #TAB_LABEL_SCALE} 缩小；其余两个标签整段文字按同一比例缩小。
     */
    private void drawTabLabel(UiCanvas g, Font font, ChatBubbleTheme.Colors c, int index, boolean selected,
                              String rawLabel, int left, int right, int top, int bottom, float alpha) {
        int a255 = (int) (255 * alpha);
        // 选中标签用主文字色、未选中用次文字色：滑动胶囊经过时选中状态的层次更清楚。
        int textColor = ChatBubbleTheme.alphaBlend(selected ? c.textPrimary() : c.textSecondary(), a255);
        boolean withIcon = index == 0;
        String text = withIcon ? stripLeadingTabEmoji(rawLabel) : rawLabel;
        int guiScale = net.minecraft.client.Minecraft.getInstance().getWindow().getGuiScale();
        if (guiScale <= 2) {
            // 低 GUI 缩放下不能对 9px 位图字体做小数缩放：实测 26.2 即便选项是 1×，实际生效的
            // GUI scale 也会到 2，此时 0.75 倍只剩 1.5 物理像素/字体像素，采样丢笔画（“Emoji”缺字）。
            // GUI scale ≤2 时改用原生字号、整数坐标画图标和文字，保证低缩放下完整可读。
            int iconW = withIcon ? font.width(coloredTabEmoji()) : 0;
            int gap = withIcon ? 3 : 0;
            int textW = font.width(text);
            int totalW = iconW + gap + textW;
            int x = left + ((right - left) - totalW) / 2;
            int y = top + ((bottom - top) - font.lineHeight) / 2;
            if (withIcon) {
                g.drawText(font, coloredTabEmoji(), x, y, ChatBubbleTheme.alphaBlend(0xFFFFFFFF, a255), false);
                x += iconW + gap;
            }
            g.drawText(font, text, x, y, textColor, false);
            return;
        }
        float textScale = TAB_LABEL_SCALE;
        float scaledTextW = font.width(text) * textScale;
        float naturalIconW = withIcon ? font.width(coloredTabEmoji()) : 0f;
        float iconGap = withIcon ? 3f : 0f;
        float contentW = naturalIconW + iconGap + scaledTextW;
        float centerY = (top + bottom) / 2f;
        float startX = left + ((right - left) - contentW) / 2f;

        if (withIcon) {
            g.getMatrices().pushMatrix();
            g.getMatrices().translate(startX, centerY - font.lineHeight / 2f);
            g.drawText(font, coloredTabEmoji(), 0, 0, ChatBubbleTheme.alphaBlend(0xFFFFFFFF, a255), false);
            g.getMatrices().popMatrix();
        }
        g.getMatrices().pushMatrix();
        g.getMatrices().translate(startX + naturalIconW + iconGap, centerY - font.lineHeight * textScale / 2f);
        g.getMatrices().scale(textScale, textScale);
        g.drawText(font, text, 0, 0, textColor, false);
        g.getMatrices().popMatrix();
    }

    private void renderEmoteGrid(UiCanvas g, int mouseX, int mouseY,
            Font font, ChatBubbleTheme.Colors c,
            int px, int cy, int pw, int ch, float alpha) {
        int a255 = (int) (255 * alpha);
        java.util.List<java.io.File> emotes = EmoteStore.list();
        int cols = Math.max(1, (pw - 16) / EMOTE_SLOT);
        int n = emotes.size() + 1; // +1 add slot
        int rows = (n + cols - 1) / cols;
        int totalH = rows * EMOTE_SLOT + 4;
        int maxScroll = Math.max(0, totalH - ch + 4);
        scroll = Mth.clamp(scroll, 0, maxScroll);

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
                // 悬停底色铺满整个 26×26 格子（原为 25×25，中心在 ex+12.5，导致图片与加号在视觉上偏右下 0.5 逻辑像素）。
                com.niuqu.chatbubble.render.RoundRectRenderer.fill(g, ex, ey, ex + EMOTE_SLOT, ey + EMOTE_SLOT, 4f, com.niuqu.chatbubble.render.ChatBubbleTheme.alphaBlend(c.popupHover(), (int)(255 * alpha)));
            if (i < emotes.size()) {
                java.io.File f = emotes.get(i);
                net.minecraft.resources.Identifier tex = EmoteStore.textureAt(f, Util.getMillis());
                if (tex != null)
                    com.niuqu.chatbubble.texture.ColoredTextureRenderer.drawWithAlpha(g, tex,
                        ex + 4, ey + 4, EMOTE_SLOT - 8, EMOTE_SLOT - 8, alpha);
                else
                    g.drawText(font, "?", ex + EMOTE_SLOT / 2 - 3,
                        ey + (EMOTE_SLOT - font.lineHeight) / 2,
                        com.niuqu.chatbubble.render.ChatBubbleTheme.alphaBlend(c.textMuted(), a255), false);
                if (hover) {
                    // 与发送图片预览删除键一致：单层圆角底色（不再画高对比外描边），✕ 字形居中。
                    int bs = 10;
                    int bx = ex + EMOTE_SLOT - bs;
                    int by = ey;
                    boolean closeHover = mouseX >= bx && mouseX <= bx + bs
                        && mouseY >= by && mouseY <= by + bs;
                    com.niuqu.chatbubble.render.RoundRectRenderer.fill(g, bx, by, bx + bs, by + bs, 3f,
                        com.niuqu.chatbubble.render.ChatBubbleTheme.alphaBlend(closeHover ? c.closeHoverBg() : c.closeBg(), a255));
                    ChatBubbleScreen.drawCenteredCloseGlyph(g, font, bx + bs / 2f, by + bs / 2f, 1f,
                        com.niuqu.chatbubble.render.ChatBubbleTheme.alphaBlend(c.closeText(), a255));
                }
            } else {
                ChatBubbleScreen.drawCenteredPlus(g, ex + EMOTE_SLOT / 2, ey + EMOTE_SLOT / 2, 5, 2,
                    com.niuqu.chatbubble.render.ChatBubbleTheme.alphaBlend(c.textPrimary(), a255));
            }
        }
        g.disableScissor();
        maxScroll = Math.max(0, totalH - ch + 4);
        drawScrollbar(g, c, px, pw, cy, ch, totalH, scroll, maxScroll, alpha);
    }

    private void drawScrollbar(UiCanvas g, ChatBubbleTheme.Colors c,
            int px, int pw, int cy, int ch, int totalH, int scroll, int maxScroll, float alpha) {
        // 旧标签淡出时只画网格，不画它的滚动条，也不要把 sb* 命中数据覆盖成旧内容。
        if (suppressScrollbar) return;
        sbMaxScroll = 0;
        if (totalH <= ch || maxScroll <= 0) return;
        int trackX = px + pw - SCROLLBAR_INSET_X;
        int top = cy + SCROLLBAR_INSET_Y;
        int trackH = Math.max(1, ch - SCROLLBAR_INSET_Y * 2);
        int thumbH = Math.max(8, (int) ((long) trackH * trackH / totalH));
        thumbH = Math.min(thumbH, trackH);
        int travel = trackH - thumbH;
        int thumbY = top + (travel <= 0 ? 0 : (int) ((long) scroll * travel / maxScroll));
        sbTrackX = trackX;
        sbTrackY = top;
        sbTrackH = trackH;
        sbThumbH = thumbH;
        sbMaxScroll = maxScroll;
        int trackColor = ChatBubbleTheme.alphaBlend(c.divider(), (int) (0x55 * alpha));
        int thumbColor = ChatBubbleTheme.alphaBlend(c.scrollbar(), (int) (0xB0 * alpha));
        g.fill(trackX, top, trackX + 2, top + trackH, trackColor);
        g.fill(trackX, thumbY, trackX + 2, thumbY + thumbH, thumbColor);
    }

    private static List<String> recentEmojis(int cols) {
        List<String> all = RecentEmojiStore.emoji();
        int limit = Math.min(EMOJI_RECENT_MAX, Math.max(1, cols) * 2);
        return all.size() > limit ? all.subList(0, limit) : all;
    }

    private static int emoteContentHeight(int pw) {
        int cols = Math.max(1, (pw - 16) / EMOTE_SLOT);
        int n = EmoteStore.list().size() + 1;
        return ((n + cols - 1) / cols) * EMOTE_SLOT + 4;
    }

    private static int emojiContentHeight(int cols) {
        int h = HEADER_H;
        int recent = recentEmojis(cols).size();
        h += ((recent + cols - 1) / cols) * SLOT;
        for (int s = 0; s < CATEGORY_START.length; s++) {
            h += HEADER_H;
            h += ((CATEGORY_COUNT[s] + cols - 1) / cols) * SLOT;
        }
        return h + 4;
    }

    private static int emojiIndexAt(int mx, int my, int px, int cy, int pw, int scroll) {
        int cols = gridCols(pw);
        int y = cy + 2 - scroll;
        y += HEADER_H;
        List<String> recent = recentEmojis(cols);
        for (int j = 0; j < recent.size(); j++) {
            int ex = px + 4 + (j % cols) * SLOT;
            int ey = y + (j / cols) * SLOT;
            if (mx >= ex && mx <= ex + SLOT - 1 && my >= ey && my <= ey + SLOT - 1) {
                return -(j + 1);
            }
        }
        y += ((recent.size() + cols - 1) / cols) * SLOT;
        for (int s = 0; s < CATEGORY_START.length; s++) {
            y += HEADER_H;
            for (int j = 0; j < CATEGORY_COUNT[s]; j++) {
                int ex = px + 4 + (j % cols) * SLOT;
                int ey = y + (j / cols) * SLOT;
                if (mx >= ex && mx <= ex + SLOT - 1 && my >= ey && my <= ey + SLOT - 1) {
                    return CATEGORY_START[s] + j;
                }
            }
            y += ((CATEGORY_COUNT[s] + cols - 1) / cols) * SLOT;
        }
        return Integer.MIN_VALUE;
    }

    private void renderEmojiGrid(UiCanvas g, int mouseX, int mouseY,
            Font font, ChatBubbleTheme.Colors c,
            int px, int cy, int pw, int ch, int cols, float alpha) {
        int a255 = (int) (255 * alpha);
        int totalH = emojiContentHeight(cols);
        int maxScroll = Math.max(0, totalH - ch + 4);
        scroll = Mth.clamp(scroll, 0, maxScroll);

        g.enableScissor(px + 1, cy + 1, px + pw - 1, cy + ch - 1);
        int y = cy + 2 - scroll;
        String recentTitle = Component.translatable("e33chat.emoji.recent").getString();
        if (y + HEADER_H > cy && y < cy + ch) {
            int ty = y + (HEADER_H - font.lineHeight) / 2;
            g.drawText(font, recentTitle, px + 6, ty,
                com.niuqu.chatbubble.render.ChatBubbleTheme.alphaBlend(c.textSecondary(), a255), false);
            int lineX = px + 6 + font.width(recentTitle) + 6;
            int lineY = y + HEADER_H / 2;
            if (lineX < px + pw - 12) {
                g.fill(lineX, lineY, px + pw - 12, lineY + 1,
                    com.niuqu.chatbubble.render.ChatBubbleTheme.alphaBlend(c.divider(), a255));
            }
        }
        y += HEADER_H;
        List<String> recent = recentEmojis(cols);
        for (int j = 0; j < recent.size(); j++) {
            int ex = px + 4 + (j % cols) * SLOT;
            int ey = y + (j / cols) * SLOT;
            if (ey + SLOT <= cy || ey >= cy + ch) continue;
            String emoji = recent.get(j);
            drawEmojiCell(g, mouseX, mouseY, font, c, ex, ey, emoji, alpha, a255);
        }
        y += ((recent.size() + cols - 1) / cols) * SLOT;
        for (int s = 0; s < CATEGORY_START.length; s++) {
            if (y + HEADER_H > cy && y < cy + ch) {
                String title = CATEGORY_NAMES[s];
                int ty = y + (HEADER_H - font.lineHeight) / 2;
                g.drawText(font, title, px + 6, ty,
                    com.niuqu.chatbubble.render.ChatBubbleTheme.alphaBlend(c.textSecondary(), a255), false);
                int lineX = px + 6 + font.width(title) + 6;
                int lineY = y + HEADER_H / 2;
                if (lineX < px + pw - 12) {
                    g.fill(lineX, lineY, px + pw - 12, lineY + 1,
                        com.niuqu.chatbubble.render.ChatBubbleTheme.alphaBlend(c.divider(), a255));
                }
            }
            y += HEADER_H;
            for (int j = 0; j < CATEGORY_COUNT[s]; j++) {
                int ex = px + 4 + (j % cols) * SLOT;
                int ey = y + (j / cols) * SLOT;
                if (ey + SLOT <= cy || ey >= cy + ch) continue;
                drawEmojiCell(g, mouseX, mouseY, font, c, ex, ey,
                    EMOTES[CATEGORY_START[s] + j], alpha, a255);
            }
            y += ((CATEGORY_COUNT[s] + cols - 1) / cols) * SLOT;
        }
        g.disableScissor();
        drawScrollbar(g, c, px, pw, cy, ch, totalH, scroll, maxScroll, alpha);
    }

    private void drawEmojiCell(UiCanvas g, int mouseX, int mouseY, Font font,
            ChatBubbleTheme.Colors c, int ex, int ey, String emoji, float alpha, int a255) {
        int gw = font.width(emoji);
        int gh = font.lineHeight;
        int gx = ex + (SLOT - gw) / 2;
        int gy = ey + (SLOT - gh) / 2;
        boolean hover = mouseX >= ex && mouseX <= ex + SLOT - 1
            && mouseY >= ey && mouseY <= ey + SLOT - 1;
        if (hover) {
            com.niuqu.chatbubble.render.RoundRectRenderer.fill(g,
                gx - 2, gy - 2, gx + gw + 2, gy + gh + 2, 4f,
                com.niuqu.chatbubble.render.ChatBubbleTheme.alphaBlend(c.popupHover(), (int) (255 * alpha)));
        }
        g.drawText(font, emoji, gx, gy,
            com.niuqu.chatbubble.render.ChatBubbleTheme.alphaBlend(0xFFFFFFFF, a255), false);
    }

    private static List<String> recentKaomoji() {
        List<String> all = RecentEmojiStore.kaomoji();
        return all.size() > KAO_RECENT_MAX ? all.subList(0, KAO_RECENT_MAX) : all;
    }

    private static int kaoContentHeight(int cols) {
        int h = KAO_HEADER_H;
        int recent = recentKaomoji().size();
        h += ((recent + cols - 1) / cols) * KAO_ITEM_H;
        for (int s = 0; s < KAO_CATEGORY_START.length; s++) {
            h += KAO_HEADER_H;
            h += ((KAO_CATEGORY_COUNT[s] + cols - 1) / cols) * KAO_ITEM_H;
        }
        return h + 4;
    }

    private static int kaoIndexAt(int mx, int my, int px, int cy, int pw, int scroll) {
        int cols = KAO_COLS;
        int colW = (pw - 16) / cols;
        int y = cy + 2 - scroll;
        y += KAO_HEADER_H;
        List<String> recent = recentKaomoji();
        for (int j = 0; j < recent.size(); j++) {
            int ex = px + 4 + (j % cols) * colW;
            int ey = y + (j / cols) * KAO_ITEM_H;
            if (mx >= ex && mx <= ex + colW - 1 && my >= ey && my <= ey + KAO_ITEM_H - 1) {
                return -(j + 1);
            }
        }
        y += ((recent.size() + cols - 1) / cols) * KAO_ITEM_H;
        for (int s = 0; s < KAO_CATEGORY_START.length; s++) {
            y += KAO_HEADER_H;
            for (int j = 0; j < KAO_CATEGORY_COUNT[s]; j++) {
                int ex = px + 4 + (j % cols) * colW;
                int ey = y + (j / cols) * KAO_ITEM_H;
                if (mx >= ex && mx <= ex + colW - 1 && my >= ey && my <= ey + KAO_ITEM_H - 1) {
                    return KAO_CATEGORY_START[s] + j;
                }
            }
            y += ((KAO_CATEGORY_COUNT[s] + cols - 1) / cols) * KAO_ITEM_H;
        }
        return Integer.MIN_VALUE;
    }

    private void renderKaomojiList(UiCanvas g, int mouseX, int mouseY,
            Font font, ChatBubbleTheme.Colors c,
            int px, int cy, int pw, int ch, float alpha) {
        int a255 = (int) (255 * alpha);
        int kCols = KAO_COLS;
        int kColW = (pw - 16) / kCols;
        int totalH = kaoContentHeight(kCols);
        int maxScroll = Math.max(0, totalH - ch + 4);
        scroll = Mth.clamp(scroll, 0, maxScroll);

        g.enableScissor(px + 1, cy + 1, px + pw - 1, cy + ch - 1);
        int y = cy + 2 - scroll;
        String recentTitle = Component.translatable("e33chat.emoji.recent").getString();
        if (y + KAO_HEADER_H > cy && y < cy + ch) {
            int ty = y + (KAO_HEADER_H - font.lineHeight) / 2;
            g.drawText(font, recentTitle, px + 6, ty,
                com.niuqu.chatbubble.render.ChatBubbleTheme.alphaBlend(c.textSecondary(), a255), false);
            int lineX = px + 6 + font.width(recentTitle) + 6;
            int lineY = y + KAO_HEADER_H / 2;
            if (lineX < px + pw - 12) {
                g.fill(lineX, lineY, px + pw - 12, lineY + 1,
                    com.niuqu.chatbubble.render.ChatBubbleTheme.alphaBlend(c.divider(), a255));
            }
        }
        y += KAO_HEADER_H;
        List<String> recent = recentKaomoji();
        for (int j = 0; j < recent.size(); j++) {
            int ex = px + 4 + (j % kCols) * kColW;
            int ey = y + (j / kCols) * KAO_ITEM_H;
            if (ey + KAO_ITEM_H <= cy || ey >= cy + ch) continue;
            drawKaoCell(g, mouseX, mouseY, font, c, ex, ey, kColW, recent.get(j), alpha, a255);
        }
        y += ((recent.size() + kCols - 1) / kCols) * KAO_ITEM_H;
        for (int s = 0; s < KAO_CATEGORY_START.length; s++) {
            if (y + KAO_HEADER_H > cy && y < cy + ch) {
                String title = KAO_CATEGORY_NAMES[s];
                int ty = y + (KAO_HEADER_H - font.lineHeight) / 2;
                g.drawText(font, title, px + 6, ty,
                    com.niuqu.chatbubble.render.ChatBubbleTheme.alphaBlend(c.textSecondary(), a255), false);
                int lineX = px + 6 + font.width(title) + 6;
                int lineY = y + KAO_HEADER_H / 2;
                if (lineX < px + pw - 12) {
                    g.fill(lineX, lineY, px + pw - 12, lineY + 1,
                        com.niuqu.chatbubble.render.ChatBubbleTheme.alphaBlend(c.divider(), a255));
                }
            }
            y += KAO_HEADER_H;
            for (int j = 0; j < KAO_CATEGORY_COUNT[s]; j++) {
                int ex = px + 4 + (j % kCols) * kColW;
                int ey = y + (j / kCols) * KAO_ITEM_H;
                if (ey + KAO_ITEM_H <= cy || ey >= cy + ch) continue;
                drawKaoCell(g, mouseX, mouseY, font, c, ex, ey, kColW,
                    KAO[KAO_CATEGORY_START[s] + j], alpha, a255);
            }
            y += ((KAO_CATEGORY_COUNT[s] + kCols - 1) / kCols) * KAO_ITEM_H;
        }
        g.disableScissor();
        drawScrollbar(g, c, px, pw, cy, ch, totalH, scroll, maxScroll, alpha);
    }

    private void drawKaoCell(UiCanvas g, int mouseX, int mouseY, Font font,
            ChatBubbleTheme.Colors c, int ex, int ey, int colW, String kao, float alpha, int a255) {
        boolean hover = mouseX >= ex && mouseX <= ex + colW - 1
            && mouseY >= ey && mouseY <= ey + KAO_ITEM_H - 1;
        if (hover) {
            com.niuqu.chatbubble.render.RoundRectRenderer.fill(g, ex, ey,
                ex + colW - 1, ey + KAO_ITEM_H - 1, 4f,
                com.niuqu.chatbubble.render.ChatBubbleTheme.alphaBlend(c.popupHover(), (int) (255 * alpha)));
        }
        int textW = font.width(kao);
        int ty = ey + (KAO_ITEM_H - font.lineHeight) / 2;
        float fit = Math.min(1f, (colW - 4) / (float) Math.max(1, textW));
        if (fit < 0.999f) {
            var m = g.getMatrices();
            m.pushMatrix();
            m.translate(ex + 2, ty);
            m.scale(fit, 1f);
            g.drawText(font, kao, 0, 0,
                com.niuqu.chatbubble.render.ChatBubbleTheme.alphaBlend(c.textPrimary(), a255), false);
            m.popMatrix();
        } else {
            g.drawText(font, kao, ex + 2, ty,
                com.niuqu.chatbubble.render.ChatBubbleTheme.alphaBlend(c.textPrimary(), a255), false);
        }
    }

    private boolean pressScrollbar(int mx, int my, int px, int pw, int cy, int ch, int totalH) {
        if (totalH <= ch) return false;
        int maxScroll = Math.max(0, totalH - ch + 4);
        if (maxScroll <= 0) return false;
        int trackX = px + pw - SCROLLBAR_INSET_X;
        int top = cy + SCROLLBAR_INSET_Y;
        int trackH = Math.max(1, ch - SCROLLBAR_INSET_Y * 2);
        if (mx < trackX || mx > trackX + 2 || my < top || my > top + trackH) return false;
        int thumbH = Math.max(8, (int) ((long) trackH * trackH / totalH));
        thumbH = Math.min(thumbH, trackH);
        int travel = trackH - thumbH;
        if (travel > 0) {
            int target = my - top - thumbH / 2;
            scroll = Mth.clamp(target * maxScroll / travel, 0, maxScroll);
        }
        sbTrackX = trackX;
        sbTrackY = top;
        sbTrackH = trackH;
        sbThumbH = thumbH;
        sbMaxScroll = maxScroll;
        scrollbarDragging = true;
        return true;
    }

    /** 面板打开时优先于消息区滚动条命中：坐标与绘制完全同源。 */
    public boolean pressScrollbarAt(int mx, int my, int panelX, int panelW, int barTop, int iconS, int pad) {
        if (!visible) return false;
        boolean isKaomoji = tab == 1;
        boolean isCustom = tab == 2;
        int pw = Math.round(currentPanelW(panelW));
        int px = Math.round(currentPanelX(panelX, panelW, iconS, pad));
        int py = Math.max(2, barTop - PANEL_H - 4);
        if (mx < px || mx > px + pw || my < py || my > py + PANEL_H) return false;
        int cy = py + TAB_H + 1;
        int ch = PANEL_H - TAB_H - 1;
        int totalH = isKaomoji ? kaoContentHeight(KAO_COLS)
            : isCustom ? emoteContentHeight(pw) : emojiContentHeight(gridCols(pw));
        return pressScrollbar(mx, my, px, pw, cy, ch, totalH);
    }

    public boolean isScrollbarDragging() {
        return scrollbarDragging;
    }

    public void dragScrollbar(int mouseY) {
        if (!scrollbarDragging || sbMaxScroll <= 0) return;
        int travel = sbTrackH - sbThumbH;
        if (travel <= 0) return;
        int target = mouseY - sbTrackY - sbThumbH / 2;
        scroll = Mth.clamp(target * sbMaxScroll / travel, 0, sbMaxScroll);
    }

    public void endScrollbarDrag() {
        scrollbarDragging = false;
    }

    public boolean isInsidePanel(int mx, int my, int panelX, int panelW, int barTop, int iconS, int pad) {
        if (!visible) return false;
        int pw = Math.round(currentPanelW(panelW));
        int px = Math.round(currentPanelX(panelX, panelW, iconS, pad));
        int py = Math.max(2, barTop - PANEL_H - 4);
        return mx >= px && mx <= px + pw && my >= py && my <= py + PANEL_H;
    }

    public String handleClick(int mx, int my,
            Font font, ChatBubbleTheme.Colors c,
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
        int pw = Math.round(currentPanelW(panelW));
        int px = Math.round(currentPanelX(panelX, panelW, iconS, pad));
        int py = Math.max(2, barTop - PANEL_H - 4);

        if (mx < px || mx > px + pw || my < py || my > py + PANEL_H) {
            requestClose();
            return null;
        }

        if (my < py + TAB_H) {
            // 与渲染共用同一组边界：选中块留白的上下 2px 和分隔线区域不切换标签，也不穿透到下方网格。
            int tabTop = tabTop(py);
            int tabBottom = tabBottom(py);
            if (my >= tabTop && my < tabBottom) {
                int t = tabAt(mx, tabBounds(px, pw));
                if (t >= 0) {
                    int oldTab = tab;
                    int oldScroll = scroll;
                    int newW = panelWidthFor(t, panelW);
                    int newX = panelLeftFor(newW, panelX, panelW, iconS, pad);
                    if (animationOn() && t != oldTab) {
                        // 从当前绘制几何出发（动画中途再点也不跳回起点），朝新 tab 的目标几何插值。
                        tabFromPx = uiGeomInit ? animPx : px;
                        tabFromPw = uiGeomInit ? animPw : pw;
                        int[] curB = tabBounds(px, pw);
                        tabFromPillL = lastPillValid ? lastPillL : curB[oldTab] + 2;
                        tabFromPillR = lastPillValid ? lastPillR : curB[oldTab + 1] - 2;
                        tabAnimStartMs = Util.getMillis();
                        tabAnimating = true;
                        contentAnimStartMs = tabAnimStartMs;
                        contentDir = Integer.compare(t, oldTab);
                        prevTab = oldTab;
                        prevScroll = oldScroll;
                        contentAnimating = true;
                        uiGeomInit = true;
                    } else {
                        tabAnimating = false;
                        contentAnimating = false;
                        prevTab = -1;
                        animPx = newX;
                        animPw = newW;
                        uiGeomInit = true;
                    }
                    tab = t;
                    scroll = 0;
                    if (t == 2) EmoteStore.refresh();
                }
            }
            return "";
        }

        int cy = py + TAB_H + 1;
        int ch = PANEL_H - TAB_H - 1;
        int totalH = isKaomoji ? kaoContentHeight(KAO_COLS)
            : isCustom ? emoteContentHeight(pw) : emojiContentHeight(gridCols(pw));
        if (pressScrollbar(mx, my, px, pw, cy, ch, totalH)) return "";
        if (isKaomoji) {
            int hit = kaoIndexAt(mx, my, px, cy, pw, scroll);
            if (hit == Integer.MIN_VALUE) return null;
            if (hit < 0) {
                int idx = -hit - 1;
                List<String> recent = recentKaomoji();
                if (idx >= 0 && idx < recent.size()) {
                    // 从【常用】里点选不重排，只有从正常分类点选才把该颜文字推到最前。
                    return recent.get(idx);
                }
                return null;
            }
            String value = KAO[hit];
            RecentEmojiStore.recordKaomoji(value);
            return value;
        } else if (isCustom) {
            int cols = Math.max(1, (pw - 16) / EMOTE_SLOT);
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
            int hit = emojiIndexAt(mx, my, px, cy, pw, scroll);
            if (hit == Integer.MIN_VALUE) return null;
            if (hit < 0) {
                int idx = -hit - 1;
                List<String> recent = recentEmojis(gridCols(pw));
                if (idx >= 0 && idx < recent.size()) {
                    // 从【常用】里点选不重排，只有从正常分类点选才把该表情推到最前。
                    return recent.get(idx);
                }
                return null;
            }
            String value = EMOTES[hit];
            RecentEmojiStore.recordEmoji(value);
            return value;
        }
    }

    public void handleScroll(double scrollY) {
        boolean isKaomoji = tab == 1;
        boolean isCustom = tab == 2;
        int totalH;
        if (isKaomoji) {
            totalH = kaoContentHeight(KAO_COLS);
        } else if (isCustom) {
            int cols = Math.max(1, (EMOTE_COLS * EMOTE_SLOT + 8 - 8) / EMOTE_SLOT);
            int n = EmoteStore.list().size() + 1;
            totalH = ((n + cols - 1) / cols) * EMOTE_SLOT + 4;
        } else {
            totalH = emojiContentHeight(COLS);
        }
        int ch = PANEL_H - TAB_H - 1;
        int maxScroll = Math.max(0, totalH - ch + 4);
        scroll = Mth.clamp(scroll - (int) scrollY * 20, 0, maxScroll);
    }
}
