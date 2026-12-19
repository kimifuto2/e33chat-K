package com.niuqu.chatbubble.chat.notification;

import com.niuqu.chatbubble.ChatBubbleClientSetup;
import com.niuqu.chatbubble.compat.BossBarCompat;
import com.niuqu.chatbubble.compat.CoverTextureCache;
import com.niuqu.chatbubble.compat.DangoMusicCompat;
import com.niuqu.chatbubble.compat.JadeCompat;
import com.niuqu.chatbubble.render.Appearance;
import com.niuqu.chatbubble.render.ChatBubbleTheme;
import com.niuqu.chatbubble.render.RoundRectRenderer;
import com.niuqu.chatbubble.render.UiTokens;
import com.niuqu.chatbubble.texture.ColoredTextureRenderer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.util.List;

/**
 * 灵动岛 × DangoMusic 联动胶囊。
 *
 * <p>与 {@link MentionNotificationBanner}（@ 横幅）同位置（顶部居中，含 bannerOffsetX/Y 与
 * Jade 描述框 / 原版 Boss 血条避让）、宽度口径一致，高度略矮（{@value #H}，@ 横幅为 36）—— 本岛没有底部进度条，
 * 只留封面/曲名/艺术家/时间，所以不再为进度条预留底部内边距。独立一层：先画本岛，@ 横幅
 * 再按 {@link #stackShift()} 下移，两者不会重叠。
 *
 * <p>状态机（时间常数照抄 @ 横幅的常量，观感一致）：
 * <ul>
 *   <li>{@code alpha} 0..1；每帧 {@code alpha += (want?+1:-1) * min(100ms, now-lastMs) / (want?200:150)}；</li>
 *   <li>PLAYING / LOADING → {@code holdUntilMs = now + 1500}（播放中常驻）；</li>
 *   <li>PAUSED → 不再续期，1.5s 后按 150ms（= 原 EXIT_MS）淡出；</li>
 *   <li>STOPPED / 无曲目 → {@code holdUntilMs = 0}，立即淡出。</li>
 * </ul>
 * 没装 DangoMusic 时 {@link DangoMusicCompat#poll()} 恒为 {@code null} → alpha 永远 0 →
 * {@link #visible()} 恒 false，本模组行为与改动前完全一致（不建线程、不下载封面）。
 */
public final class MusicIslandBanner {

    public static final MusicIslandBanner INSTANCE = new MusicIslandBanner();

    /**
     * 胶囊高度：内容只有「封面 24 + 上下各 4」/「两行文字 20 + 上下各 6」，
     * 两者都以 16 为垂直中心，因此取 32（不再为底部进度条留出 3px + 间隙）。
     */
    private static final int H = 32;
    /** 宽度自适应：与 @ 横幅一致（头像位 + 文本区 + 右内边距），短标题不会撑成大胶囊。 */
    private static final int MIN_W = 120;
    private static final int COVER = 24;
    private static final int PAD_L = 8;
    private static final int GAP = 6;
    private static final int PAD_R = 12;
    /** 文本区最大宽度（与 @ 横幅的 MAX_TEXT_W 一致）。 */
    private static final int MAX_TEXT_W = 170;
    /** 文本起始 X（相对胶囊左边）：封面左内边距 + 封面 + 间隙 = 38（与 @ 横幅的 TEXT_X 一致）。 */
    private static final int TEXT_X = PAD_L + COVER + GAP;
    private static final int MAX_W = TEXT_X + MAX_TEXT_W + PAD_R;
    private static final int LINE1_Y = 6;
    private static final int LINE2_DY = 11;
    /** 播放中：每次 poll 把常驻期续到这个时刻之后。 */
    private static final long HOLD_MS = 1500L;
    /** 淡入时长（与 @ 横幅 POPUP_OPEN_MS 一致）。 */
    private static final float FADE_IN_MS = 200f;
    /** 淡出时长（= @ 横幅 EXIT_MS）。 */
    private static final float FADE_OUT_MS = 150f;
    private static final float ALPHA_EPS = 0.01f;
    /** 本岛与下方 @ 横幅之间的间距。 */
    private static final int STACK_GAP = 4;
    private static final int SHADOW_OFF = UiTokens.SHADOW_OFFSET_PANEL;
    /** Jade 描述框与胶囊之间的最小间距（与 @ 横幅一致）。 */
    private static final int JADE_GAP = 6;
    /** Boss 血条底边与胶囊之间的最小间距（血条是原版 HUD，位置不能动，只能胶囊让位）。 */
    private static final int BOSS_GAP = 4;
    private static final double JADE_SHIFT_TAU_MS = 90.0;
    /** 与 Jade / Boss 血条冲突时折叠成的小白条：宽 64、高 2、距屏幕上缘 1px。 */
    private static final int BAR_W = 64;
    private static final int BAR_H = 2;
    private static final int BAR_TOP = 1;
    /** 折叠/展开动画时长：固定 260ms 线性进度 + smoothstep 缓入缓出（比指数平滑更连贯，逐帧可复现）。 */
    private static final float COLLAPSE_MS = 260f;
    /** Jade / Boss 血条或 Tab 列表完全消失后，至少保持折叠 1 秒再展开。 */
    private static final long CONFLICT_CLEAR_DELAY_MS = 1000L;

    private float alpha;
    private long lastMs;
    private long holdUntilMs;
    private DangoMusicCompat.NowPlaying now;

    /** 0 = 完整胶囊，1 = 顶部白色小条；Jade/Boss 冲突时折叠而不是下移。 */
    private float collapse;
    private float collapseFrom;
    private float collapseTarget;
    private long collapseStartMs;
    /** 最后一次检测到 Jade / Boss / Tab 列表冲突的时间；用于 1 秒延迟展开。 */
    private long lastConflictMs;

    private MusicIslandBanner() {}

    /**
     * 每帧喂一次当前曲目（没装 DangoMusic / 无曲目就传 {@code null}）。
     * 同一毫秒内被调用多次（HUD 层与屏幕层各 tick 一次）时 dt=0，不会加速动画。
     */
    public void tick(DangoMusicCompat.NowPlaying next) {
        long nowMs = System.currentTimeMillis();
        // 淡出（暂停超时 / 停止播放）期间保留最后一张快照，否则 alpha 还没走完就没数据可画了
        if (next != null) this.now = next;
        if (next == null) {
            holdUntilMs = 0L;
        } else if (next.playing()) {
            holdUntilMs = nowMs + HOLD_MS;
        }
        boolean want = enabled() && next != null && nowMs < holdUntilMs;
        float dt = lastMs == 0L ? 0f : Math.min(100f, Math.max(0f, (float) (nowMs - lastMs)));
        lastMs = nowMs;
        float step = dt / (want ? FADE_IN_MS : FADE_OUT_MS);
        alpha += want ? step : -step;
        if (alpha < 0f) alpha = 0f;
        if (alpha > 1f) alpha = 1f;
        if (alpha <= 0f) this.now = null;   // 完全淡出后释放快照
        updateCollapse(nowMs);
    }

    /** 当前不透明度（0..1）。 */
    public float alpha() {
        return alpha;
    }

    /** 是否需要绘制/让位。 */
    public boolean visible() {
        return alpha > ALPHA_EPS && now != null;
    }

    /** 胶囊高度（px）。 */
    public int heightPx() {
        return H;
    }

    /**
     * 本岛被顶部元素（Jade 描述框 / 原版 Boss 血条）下压的当前量（px，已平滑）。
     * @ 横幅用它与 {@link #heightPx()} 算出本岛的真实底边，保证两者不会重叠。
     */
    public int topShiftPx() {
        return 0;
    }

    /** 本岛实际底边（含与下方 @ 横幅的 4px 间距），供 @ 横幅避让。 */
    public int stackBottomPx() {
        if (!visible()) return 0;
        float c = smoothstep(collapse);
        float top = lerp(ChatBubbleClientSetup.config().bannerOffsetY(), BAR_TOP, c);
        return (int) (top + lerp(H, BAR_H, c) + STACK_GAP);
    }

    /**
     * 本岛占据的顶部空间：可见时 = 高度 + 间距。
     * @ 横幅的 {@code stackTopY()} 直接加上它，避免与本岛重叠。
     * <p>注意：**不**为 DangoMusic 自带的灵动岛让位——按用户要求本岛位置固定不动，
     * 如果觉得两个岛重叠，请在 DangoMusic 的设置里关掉它自带的岛。</p>
     */
    public int stackShift() {
        if (!visible()) return 0;
        return Math.max(0, stackBottomPx() - ChatBubbleClientSetup.config().bannerOffsetY());
    }

    private static boolean enabled() {
        return ChatBubbleClientSetup.config().musicIslandEnabledResolved();
    }

    public void render(DrawContext g, int screenW, int screenH) {
        DangoMusicCompat.NowPlaying np = this.now;
        if (alpha <= ALPHA_EPS || np == null) return;

        MinecraftClient mc = MinecraftClient.getInstance();
        TextRenderer tr = mc.textRenderer;
        ChatBubbleTheme.Colors theme = Appearance.snapshot();

        String title = np.title() == null ? "" : np.title();
        if (np.state() != null && np.state().equals("LOADING")) {
            title = Text.translatable("e33chat.music.loading").getString();
        }
        String artist = joinArtists(np.artists());
        String time = formatTime(np.posMs(), np.durationMs());

        int contentMax = MAX_W - TEXT_X - PAD_R;
        int timeW = time.isEmpty() ? 0 : tr.getWidth(time);
        String titleShown = trim(tr, title, contentMax);
        int titleW = tr.getWidth(titleShown);
        int artistBudget = Math.max(24, contentMax - (timeW > 0 ? timeW + GAP : 0));
        String artistShown = trim(tr, artist, artistBudget);
        int artistW = tr.getWidth(artistShown) + (timeW > 0 ? timeW + GAP : 0);
        int textW = Math.max(titleW, artistW);

        int w = Math.max(MIN_W, Math.min(MAX_W, TEXT_X + textW + PAD_R));
        if (screenW > 16) w = Math.min(w, screenW - 8);
        if (w < TEXT_X + 24) w = TEXT_X + 24;

        float cfgAlphaMul = ChatBubbleClientSetup.config().bannerOpacity() / 100f;
        int cornerRadius = ChatBubbleClientSetup.config().bannerCornerRadius();
        int fullX = (screenW - w) / 2 + ChatBubbleClientSetup.config().bannerOffsetX();
        int fullY = ChatBubbleClientSetup.config().bannerOffsetY();
        float c = smoothstep(collapse);
        int x = Math.round(lerp(fullX, (screenW - BAR_W) / 2f, c));
        int y = Math.round(lerp(fullY, BAR_TOP, c));
        int drawW = Math.round(lerp(w, BAR_W, c));
        int drawH = Math.round(lerp(H, BAR_H, c));
        int drawRadius = Math.round(lerp(cornerRadius, 2f, c));

        float bgAlphaMul = alpha * cfgAlphaMul;
        // 暗色/浅色基础主题的小白条保持白色；其余彩色主题跟随主题强调色。
        ChatBubbleTheme baseTheme = Appearance.resolvedTheme();
        int collapsedBar = (baseTheme == ChatBubbleTheme.DARK || baseTheme == ChatBubbleTheme.BEIGE)
            ? 0xFFFFFFFF : theme.quoteBar();
        int bg = lerpArgb(theme.bannerBg(), collapsedBar, c);
        int shadowAlpha = (int) (UiTokens.SHADOW_ALPHA_PANEL * bgAlphaMul * (1f - c));
        // 收缩/展开途中宽高每帧都在变：改用 9-slice（复用一张 64×64 遮罩），不再逐帧创建新圆角纹理。
        boolean morphing = c > 0.001f && c < 0.999f;
        if (shadowAlpha > 0) {
            if (morphing) {
                RoundRectRenderer.fillSlice(g, x + SHADOW_OFF, y + SHADOW_OFF,
                    x + drawW + SHADOW_OFF, y + drawH + SHADOW_OFF, drawRadius, shadowAlpha << 24);
            } else {
                RoundRectRenderer.fill(g, x + SHADOW_OFF, y + SHADOW_OFF,
                    x + drawW + SHADOW_OFF, y + drawH + SHADOW_OFF, drawRadius, shadowAlpha << 24);
            }
        }
        int bgAlpha = (int) ((bg >>> 24) * bgAlphaMul);
        if (morphing) {
            RoundRectRenderer.fillSlice(g, x, y, x + drawW, y + drawH, drawRadius,
                (bgAlpha << 24) | (bg & 0x00FFFFFF));
        } else {
            RoundRectRenderer.fill(g, x, y, x + drawW, y + drawH, drawRadius,
                (bgAlpha << 24) | (bg & 0x00FFFFFF));
        }

        // 折叠时文字/封面只做短促淡出，避免缩到 4px 高时出现挤压重影。
        float contentAlpha = alpha * Math.max(0f, 1f - c * 1.8f);
        if (contentAlpha > 0.01f && drawH >= COVER) {
            drawCover(g, np.coverUrl(), x + PAD_L, y + (drawH - COVER) / 2, theme);
        }

        int line2Y = y + LINE1_Y + LINE2_DY;
        if (contentAlpha > 0.003f && drawW >= TEXT_X + 24) {
            int titleAlpha = (int) ((theme.textPrimary() >>> 24) * contentAlpha);
            g.drawText(tr, titleShown, x + TEXT_X, y + LINE1_Y,
                (titleAlpha << 24) | (theme.textPrimary() & 0x00FFFFFF), false);

            int subAlpha = (int) ((theme.textSecondary() >>> 24) * contentAlpha);
            int subColor = (subAlpha << 24) | (theme.textSecondary() & 0x00FFFFFF);
            g.drawText(tr, artistShown, x + TEXT_X, line2Y, subColor, false);
            if (timeW > 0) {
                g.drawText(tr, time, x + drawW - PAD_R - timeW, line2Y, subColor, false);
            }
        }
    }

    /** 封面：有纹理就圆角贴图，没有就占位块 + 手绘八分音符（不依赖字体是否含 ♪）。 */
    private void drawCover(DrawContext g, String coverUrl, int cx, int cy, ChatBubbleTheme.Colors theme) {
        Identifier cover = CoverTextureCache.get(coverUrl);
        if (cover != null) {
            ColoredTextureRenderer.drawWithAlpha(g, cover, cx, cy, COVER, COVER, alpha);
            return;
        }
        int placeholderAlpha = (int) (0x40 * alpha);
        RoundRectRenderer.fill(g, cx, cy, cx + COVER, cy + COVER, 6,
            (placeholderAlpha << 24) | 0x00FFFFFF);

        int noteAlpha = (int) ((theme.textSecondary() >>> 24) * alpha * 0.9f);
        int noteColor = (noteAlpha << 24) | (theme.textSecondary() & 0x00FFFFFF);
        // 符头（圆角块）
        RoundRectRenderer.fill(g, cx + 8, cy + 13, cx + 14, cy + 18, 2, noteColor);
        // 符干
        g.fill(cx + 13, cy + 6, cx + 15, cy + 14, noteColor);
        // 符尾
        g.fill(cx + 15, cy + 6, cx + 19, cy + 8, noteColor);
    }

    private static String joinArtists(List<String> artists) {
        if (artists == null || artists.isEmpty()) return "";
        if (artists.size() == 1) return artists.get(0) == null ? "" : artists.get(0);
        StringBuilder sb = new StringBuilder();
        for (String a : artists) {
            if (a == null || a.isEmpty()) continue;
            if (sb.length() > 0) sb.append(" / ");
            sb.append(a);
        }
        return sb.toString();
    }

    /** {@code 1:23 / 3:45}；时长未知时返回空串（不画时间）。 */
    private static String formatTime(long posMs, long durationMs) {
        if (durationMs <= 0L) return "";
        return clock(posMs) + " / " + clock(durationMs);
    }

    private static String clock(long ms) {
        if (ms < 0L) ms = 0L;
        long totalSeconds = ms / 1000L;
        long minutes = totalSeconds / 60L;
        long seconds = totalSeconds % 60L;
        if (seconds < 10L) return minutes + ":0" + seconds;
        return minutes + ":" + seconds;
    }

    private static String trim(TextRenderer tr, String text, int maxWidth) {
        if (text == null || text.isEmpty()) return "";
        if (maxWidth <= 0) return "";
        if (tr.getWidth(text) <= maxWidth) return text;
        String cut = tr.trimToWidth(text, Math.max(0, maxWidth - tr.getWidth("...")));
        return cut + "...";
    }

    /**
     * 顶部避让：Jade 描述框压到顶部中间时把胶囊下压到描述框下方；原版 Boss 血条显示时
     * 同样下压到血条下方（血条是原版 HUD，位置不能动，只能胶囊让位）。
     *
     * <p>两个条件同时成立时取**更靠下**的那个（取 max，不相加），下压量做指数平滑，
     * 避免打 BOSS 时胶囊突然跳位。Boss 血条固定水平居中（宽 182）且本岛也居中，
     * 所以不做水平重叠判定，屏上有血条就整体让位。
     */
    /**
     * 冲突折叠：Boss 血条、与其水平重叠的 Jade 描述框或 Tab 玩家列表出现时，完整胶囊平滑收缩成
     * 顶部居中的白色小条（距屏幕上缘 1px），而不是向下平移占用屏幕空间。
     * 使用 260ms 固定时长 + smoothstep 缓入缓出；Jade / Boss / Tab 列表都消失后还要再等 1 秒才展开，
     * 避免血条刚好消失一瞬间就弹回完整胶囊。
     */
    private void updateCollapse(long nowMs) {
        MinecraftClient mc = MinecraftClient.getInstance();
        int screenW = mc.getWindow().getScaledWidth();

        boolean conflict = BossBarCompat.bottomPx() > 0 || playerListVisible();

        JadeCompat.Rect jade = JadeCompat.tooltipRect();
        if (jade != null) {
            float centerX = screenW / 2f + ChatBubbleClientSetup.config().bannerOffsetX();
            float halfW = MAX_W / 2f + 16f;
            boolean overlapsX = jade.x() < centerX + halfW && jade.right() > centerX - halfW;
            if (overlapsX) conflict = true;
        }

        if (conflict) {
            lastConflictMs = nowMs;
        }
        boolean holdCollapsed = conflict
            || (lastConflictMs != 0L && nowMs - lastConflictMs < CONFLICT_CLEAR_DELAY_MS);
        float target = holdCollapsed ? 1f : 0f;
        if (collapseStartMs == 0L) {
            collapse = target;
            collapseFrom = target;
            collapseTarget = target;
            collapseStartMs = nowMs;
            return;
        }
        if (target != collapseTarget) {
            collapseFrom = collapse;
            collapseTarget = target;
            collapseStartMs = nowMs;
        }
        float t = Math.min(1f, Math.max(0f, (nowMs - collapseStartMs) / COLLAPSE_MS));
        collapse = collapseFrom + (collapseTarget - collapseFrom) * t;
    }

    /** 按住 Tab 后原版会显示玩家列表；此时完整音乐胶囊也折叠成小白条。 */
    private static boolean playerListVisible() {
        MinecraftClient mc = MinecraftClient.getInstance();
        return mc != null && mc.options != null && mc.options.playerListKey.isPressed();
    }

    private static float smoothstep(float t) {
        t = Math.max(0f, Math.min(1f, t));
        return t * t * (3f - 2f * t);
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static int lerpArgb(int a, int b, float t) {
        int aa = (int) Math.round(((a >>> 24) & 0xFF) + (((b >>> 24) & 0xFF) - ((a >>> 24) & 0xFF)) * t);
        int rr = (int) Math.round(((a >>> 16) & 0xFF) + (((b >>> 16) & 0xFF) - ((a >>> 16) & 0xFF)) * t);
        int gg = (int) Math.round(((a >>> 8) & 0xFF) + (((b >>> 8) & 0xFF) - ((a >>> 8) & 0xFF)) * t);
        int bb = (int) Math.round((a & 0xFF) + ((b & 0xFF) - (a & 0xFF)) * t);
        return (aa << 24) | (rr << 16) | (gg << 8) | bb;
    }
}
