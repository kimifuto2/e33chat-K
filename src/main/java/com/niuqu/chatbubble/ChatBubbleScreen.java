package com.niuqu.chatbubble;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.systems.RenderSystem;

import com.niuqu.chatbubble.config.ChatBubbleConfig;
import com.niuqu.chatbubble.chat.action.ActionMessages;
import com.niuqu.chatbubble.chat.action.PlayerActionScope;
import com.niuqu.chatbubble.chat.action.PlayerActionVerbs;
import com.niuqu.chatbubble.chat.group.GroupInvites;
import com.niuqu.chatbubble.chat.group.GroupModal;
import com.niuqu.chatbubble.chat.group.GroupUi;
import com.niuqu.chatbubble.compat.IMBlockerCompat;
import com.niuqu.chatbubble.compat.ModernUIEmojiCompat;
import com.niuqu.chatbubble.compat.SpatialGuiCompat;
import com.niuqu.chatbubble.chat.notification.MentionNotificationBanner;
import com.niuqu.chatbubble.compat.NativeFileDialog;
import com.niuqu.chatbubble.config.ChatBubbleConfigScreen;
import com.niuqu.chatbubble.config.SpatialPanelConfig;
import com.niuqu.chatbubble.render.Animation;
import com.niuqu.chatbubble.render.AnimationStyle;
import com.niuqu.chatbubble.render.BlurRenderer;
import com.niuqu.chatbubble.render.RoundRectRenderer;
import com.niuqu.chatbubble.render.UiLayout;
import com.niuqu.chatbubble.render.MessageGrouping;
import com.niuqu.chatbubble.render.UiTokens;
import com.niuqu.chatbubble.render.ChatTextSelection;
import com.niuqu.chatbubble.mixin.ChatInputSuggestorAccessor;
import com.niuqu.chatbubble.mixin.SuggestionWindowAccessor;
import com.niuqu.chatbubble.render.TextSpan;
import com.niuqu.chatbubble.store.GroupStore;
import com.niuqu.chatbubble.ui.EmoteStore;
import com.niuqu.chatbubble.ui.ImageMessageComposer;
import com.niuqu.chatbubble.ui.ImageViewerOverlay;
import com.niuqu.chatbubble.ui.ImageViewerScreen;
import com.niuqu.chatbubble.image.ImageBatchUploader;
import com.niuqu.chatbubble.image.ImageMessageClient;
import com.niuqu.chatbubble.network.ImageMessagePayload;
import com.niuqu.chatbubble.image.BracketCodec;
import com.niuqu.chatbubble.image.ImageEntry;
import com.niuqu.chatbubble.image.ImageLoader;
import com.niuqu.chatbubble.image.ImageUploader;
import com.niuqu.chatbubble.image.LocalImageSource;
import com.niuqu.chatbubble.render.Appearance;
import com.niuqu.chatbubble.render.ChatBubbleTheme;
import com.niuqu.chatbubble.store.ChatMessageStore;
import com.niuqu.chatbubble.network.QuoteSyncPayload;
import com.niuqu.chatbubble.texture.ColoredTextureRenderer;
import com.niuqu.chatbubble.texture.UiElement;
import com.niuqu.chatbubble.texture.UiTextureManager;
import com.niuqu.chatbubble.ui.ChatEmojiPanel;
import com.niuqu.chatbubble.ui.ChatQuickChatPanel;
import com.niuqu.chatbubble.ui.ChatSearchPanel;
import com.niuqu.chatbubble.ui.ChatSettingsMenu;
import com.niuqu.chatbubble.ui.PlayerActionCustomPopup;
import com.niuqu.chatbubble.ui.PlayerActionMenu;
import com.niuqu.chatbubble.network.PlayerActionPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ChatInputSuggestor;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.gui.Click;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.util.DefaultSkinHelper;
import net.minecraft.text.*;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.Language;
import net.minecraft.util.Util;
import net.minecraft.util.math.MathHelper;

import java.io.InputStream;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public class ChatBubbleScreen extends ChatScreen implements GroupModal.Host {

    // Layout
    private int panelX, panelW;
    /** Spatial 3D 模式下面板的高度与顶部留白；非 3D 模式为整屏。 */
    private int panelTop, panelHeight;
    private static final int TITLE_H = 24;
    private int titleY, msgTop, msgBottom, barTop;
    private static final int PAD = UiTokens.PAD;
    private static final int BUBBLE_PAD_X = UiTokens.BUBBLE_PAD_X;
    private static final int BUBBLE_PAD_Y = UiTokens.BUBBLE_PAD_Y;
    private static final int NAME_H = 10;
    private static final int TIME_SEP_H = 14;
    public static final int BAR_H = 26;
    private static final int SIDEBAR_W = 90;
    private static final int SIDEBAR_ITEM_H = 22;
    private static final int SIDEBAR_ICON_S = 20;
    /** 侧边栏行内「名字行 → 预览行」的**行距**（px）。两行文字 + 这个行距 = 一个整体文字块，
     *  整体在行内垂直居中（见 {@link #rowNameY(int, int)}）。
     *  为什么是 2：默认字体 fontHeight = 9，两行紧贴（+9）时上下沿几乎没有呼吸；
     *  +2 后文字块 = 20px，正好落在群聊行 28px（上下各 4px 留白）与私聊行 22px（上下各 1px）里。 */
    private static final int ROW_LINE_GAP = 2;
    /** 玩家行「私聊免打扰」纯月亮图标的边长（无圆角底，就是图标本身，故取 9px）。 */
    private static final int DND_ROW_ICON = 9;
    /** 月亮图标的 X：紧贴头像右侧（头像 16px 画在 x=4，外层 hat 扩到 x=21）。 */
    private static final int DND_ROW_ICON_X = 22;
    /** 图标与名字之间的间距：名字整体右移「图标宽 + 间距」，把宽度让给图标。 */
    private static final int DND_ROW_ICON_GAP = 2;
    /** 侧边栏行未读红点的边长：**私聊行与群聊行共用**（private_tip 贴图原尺寸 16×16，
     *  画在行右侧、行内竖向居中）。形状/大小/位置/节奏只有一份实现，见 {@link #drawRowUnreadTip}。 */
    private static final int UNREAD_TIP_S = 16;
    /** 未读红点的竖向跳动幅度（px）：{@code |sin(t / 300)| × 该值}，与 HUD 聊天图标红点同一条曲线。 */
    private static final int UNREAD_TIP_PULSE = 3;
    /** 侧边栏底部状态行（在线人数 / 单人游戏）的文字颜色：绿色，暗浅主题下都够亮。 */
    private static final int SIDEBAR_STATUS_COLOR = 0xFF55FF55;
    /** 玩家行头像右下角「在线/离线」状态点的颜色（3px 圆点，底衬见 drawSidebarStatusDot）。 */
    private static final int SIDEBAR_DOT_ONLINE_COLOR = 0xFF55FF55;
    private static final int SIDEBAR_DOT_OFFLINE_COLOR = 0xFF8A8A8A;
    /** 状态点深色底衬的 alpha（半透明纯黑，刚好是圆点外一圈 1px）：浅色/白色头像上也能读出颜色。 */
    private static final int SIDEBAR_DOT_RING_ALPHA = 0x99;

    private ChatBubbleTheme.Colors c() {
        return Appearance.snapshot();
    }

    private ChatBubbleTheme theme() {
        return Appearance.resolvedTheme();
    }

    private static final int INPUT_H = 14;
    /** 输入框底色/描边相对输入框本体向外扩的像素数（renderBottomBar 里的 -2 / +2）。
     *  输入框「看起来的那块矩形」= 本体上下各外扩这么多。 */
    private static final int INPUT_BOX_OUTSET = 2;
    private static final int ICON_S = 14;
    /**
     * 图标按钮（底栏设置/图片/表情/发送、顶栏齿轮）里图标实际绘制边长。
     * 外框 15×15、内层底色 13×13：取 9 时图标四周到内层底色各留 2 逻辑像素、到外描边各留 3，
     * 不再像旧值 11 那样只剩 1px 而紧贴外边框。按钮外框/热区不变。
     */
    private static final int BAR_ICON_S = 9;
    /** 标题栏齿轮/关闭按钮：矩形圆角（半径 6，与其它按钮一致），不再是 12×12 圆形。 */
    private static final int TITLE_BTN_W = 19;
    private static final int TITLE_BTN_H = 15;
    /** 输入框宽度的下限。窄窗口（或侧边栏展开后窗口又变窄）时
     *  {@code sendX - ICON_S - 8 - inputX} 会算出 0/负值，而
     *  {@code TextFieldWidget.getInnerWidth()} 直接把它当可视宽度交给
     *  {@code trimToWidth} —— 0/负值会把整行文字裁空或让窗口大小抖动，
     *  所以这里兜一个下限（正常窗口永远不会命中）。 */
    private static final int MIN_INPUT_W = 8;

    /** 底部输入框本体的顶部 Y（底栏内垂直居中）。
     *  绘制（renderBottomBar）、输入框 widget 定位（init/rebuildLayout）都从这里取值
     *  ——以前几处各算一遍 (BAR_H - INPUT_H)/2，改一个常量就可能错位。
     *  侧边栏状态行不再经它推导，而是直接对齐输入框 widget 的文字 y（见 sidebarStatusY）。 */
    private int inputBarY() {
        return barTop + (BAR_H - INPUT_H) / 2;
    }

    /** 底部输入框本体的高度（不含 {@link #INPUT_BOX_OUTSET} 的外扩描边）。 */
    private int inputBarH() {
        return INPUT_H;
    }

    public static Identifier iconTex(String name) {
        return UiTextureManager.png(name, Appearance.resolvedTheme());
    }


    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");

    private static String timeKey(long t) {
        return ChatMessageStore.timeKey(t, ChatBubbleClientSetup.config().timeSeparatorMinutes());
    }

    private ChatInputSuggestor commandSuggestions;
    private static int inputX, inputY;
    /** 输入框文字区宽度（视觉外框还要加光标/展开按钮预留与描边）。 */
    private static int inputBoxW;

    public static int getInputX() { return inputX; }
    public static int getInputY() { return inputY; }

    /** 用法/报错提示框的左边（原版 fill 会再从 x-1 开始画，所以这里少 1px）。 */
    public static int commandUsageLeft() {
        return inputX - 1;
    }

    /** 用法/报错提示框的宽度：与输入框视觉外框等宽（fill 会左右各多 1px）。 */
    public static int commandUsageWidth() {
        return inputBoxW + INPUT_CURSOR_RESERVE + INPUT_EDITOR_RESERVE + 2;
    }

    /**
     * 指令候选窗的底边 Y：贴着输入框视觉外框的上沿、留 1px 间距。
     * 输入框本体 top = {@link #getInputY()}，外框 top = 本体 top - {@link #INPUT_BOX_OUTSET}。
     */
    public static int suggestionWindowBottom() {
        // 没有用法提示行时贴输入框视觉上沿 1px；有提示行时由 syncSuggestionGeometry
        // 再向上让 12px（提示行高度），避免固定 14px 造成“候选框离输入框很远”。
        return inputY - INPUT_BOX_OUTSET - 1;
    }

    /**
     * 命令用法/报错提示行（ChatInputSuggestor.renderMessages）需要上移的像素数。
     *
     * <p>原版实现里第一行 y = {@code owner.height - 14 - 13}（即 height-27），
     * 是按「原版聊天栏贴屏幕底部」设计的；本模组的底栏占 {@link #BAR_H}=26px，
     * 于是提示行正好压在底栏和输入框上。
     *
     * <p>目标位置：提示行底边贴着输入框外描边的上沿（再留 1px）。
     * 输入框本体 top = {@link #inputBarY()}，视觉外框 top = 本体 top - {@link #INPUT_BOX_OUTSET}；
     * 提示行高 12px，所以目标顶 y = 外框 top - 12 - 1。
     */
    public int commandHintLift() {
        int vanillaTop = height - 27;
        int wantedTop = inputBarY() - INPUT_BOX_OUTSET - 13;
        return Math.max(0, vanillaTop - wantedTop);
    }
    private final String initialText;
    private String historyBuffer = "";
    private int historyPos = -1;
    private int scrollOffset;
    private int maxScroll;
    private boolean scrollToBottom = true;
    private boolean firstRender = true;
    // 切换私聊会话后的一次性请求：下一帧直接把 scrollOffset 钉到新会话底部，
    // 不从旧会话的偏移做 150ms 插值（否则会看到内容从旧位置滑/跳过去）。
    private boolean scrollSnapPending;
    private static String savedInput = "";
    private boolean emojiReplacing;


    final ChatEmojiPanel emojiPanel = new ChatEmojiPanel();
    final ImageMessageComposer imageComposer = new ImageMessageComposer();
    final ImageViewerOverlay imageViewer = new ImageViewerOverlay();
    private final List<ImageHit> imageHits = new ArrayList<>();
    /** 真正文字气泡的命中矩形（不含图片消息末尾那条覆盖整条消息的粗略 span）。 */
    private final List<int[]> textBubbleRects = new ArrayList<>();

    private record ImageHit(String url, int x, int y, int w, int h, int messageIndex, boolean emote) {}
    final ChatSettingsMenu settingsMenu = new ChatSettingsMenu();
    final ChatSearchPanel searchPanel = new ChatSearchPanel();
    private TextFieldWidget searchInput;
    private final List<Integer> searchMatches = new ArrayList<>();
    private int searchMatchIdx;
    private int searchHighlightIndex = -1;
    final ChatQuickChatPanel quickChatPanel = new ChatQuickChatPanel();
    private TextFieldWidget quickChatInput;
    private static final int QUICK_CHAT_W = 140;
    private static boolean sidebarOpen;
    /** Spatial 首次进入时默认展开侧栏；之后尊重玩家手动收起的状态。 */
    private static boolean sidebarStateInitialized;
    /** 一旦确认处于 Spatial GUI 3D 模式就缓存，避免每帧走反射。 */
    private boolean spatialModeCached;
    /** 本次查看器是否应作为屏幕外的平面覆盖层绘制。 */
    private boolean spatialViewerOverlay;

    // Popup open animation timestamps (opening only; closing stays instant)
    private long settingsAnimStart, emojiAnimStart, quickAnimStart, searchAnimStart;
    // Popup close animation timestamps (0 = not closing; D07-6)
    private long settingsCloseStart, emojiCloseStart, quickCloseStart, searchCloseStart;
    private String whisperPartner;
    private int sidebarScrollOffset;
    /** 当前帧侧边栏在屏幕上的左缘（scissor 不跟随矩阵，必须用屏幕坐标）。 */
    private int sidebarScreenX;
    private int sidebarMaxScroll;
    private TextFieldWidget sidebarSearchBox;

    // 私聊历史里出现过的对话对象名（侧边栏「私聊过但已下线」的玩家行用）。全量消息最多 1 万条，
    // 不能每帧遍历全量消息：这里按「消息条数 + 末条消息对象身份」做版本指纹懒重建，命中时每帧
    // 只做两次 int 比较并返回同一个不可变 List（零遍历、零分配）。指纹里带末条消息的对象身份
    // 是为了防 setCurrentWorld 的 clear → loadMessages → addAll(early) 把条数凑回原值
    // （重载走 fromLine 生成新对象，身份必变）。
    private List<String> whisperPartnerCache = List.of();
    private int whisperPartnerCacheSize = -1;
    private int whisperPartnerCacheTail;

    // 群会话行「最后一条消息预览」的缓存（第 5 轮）：key = 群会话键 "group:<uuid>"。
    // 指纹与 whisperPartnerNames 完全同构（消息条数 + 末条消息对象身份）：命中时每帧只做
    // 两次 int 比较 + 一次 Map.get，不遍历全量消息（最多 1 万条）；消息列表一变就重建一次。
    private Map<String, ChatMessageStore.ChatMessage> latestGroupCache = Map.of();
    private int latestGroupCacheSize = -1;
    private int latestGroupCacheTail;

    private long sidebarAnimStart;
    private boolean sidebarTargetOpen;
    private boolean sidebarAnimating;

    private static final int SCROLLBAR_WIDTH = 6;
    private static final int MIN_THUMB_H = 8;
    private boolean scrollbarDragging;
    private int scrollbarDragStartY;
    private int scrollbarDragStartOffset;
    private int messageTotalH;
    private boolean scrollbarHovered;
    private float scrollbarAlpha;
    private static final int SCROLLBAR_HOVER_ZONE = 20;
    private boolean scrollAnimActive;
    private long scrollAnimStart;
    private float scrollAnimFrom;
    private float scrollAnimTo;
    private int scrollAnimDuration;
    private long lastScrollTime;

    private boolean showMentions;
    private boolean mentionNavigated;
    private final List<String> mentionCandidates = new ArrayList<>();
    private int mentionIdx;
    private String mentionFilter = "";

    private int contextMsgIndex = -1;
    private int contextX, contextY;
    private static final int CTX_W = 80;
    private static final int CTX_ITEM_H = 18;
    /** 右键菜单外框圆角：沿用设置菜 ?表情面板/快捷聊天/搜索面板 ?9f（RoundRectRenderer.panel） ?*/
    private static final float CTX_RADIUS = 9f;
    /** 菜单内悬 ?选中高亮圆角：沿用设置菜单的「外框内 ?1px + 5f」相对关系 ?*/
    private static final float CTX_ITEM_RADIUS = 5f;
    // ── 玩家互动动作（拍了拍等，3.0.2）─────────────────────────────────────────────
    /** 头像右键菜单（8 个内置动作 + 末尾「自定义」）：位置以被右键的头像为锚。 */
    private final PlayerActionMenu actionMenu = new PlayerActionMenu();
    /** 「自定义」词条的小卡片（聊天输入框上方，一次性输入、不保存）。 */
    private final PlayerActionCustomPopup actionCustom = new PlayerActionCustomPopup();
    private TextFieldWidget actionCustomInput;
    /** 弹层动画时间戳（与设置/表情/快捷/搜索面板同一条曲线，0 = 没在动）。 */
    private long actionMenuStart, actionMenuCloseStart;
    private long actionCustomStart, actionCustomCloseStart;
    /** 已选动作、等待输入正文（输入框前缀 + 发送时组 payload）；null = 普通聊天。 */
    private PendingAction pendingAction;
    /** 动作前缀 `【…】` 内部最多允许的字符数：超过就不当动作前缀（不着色/不解析），
     *  免得把玩家手写的 `【提醒】…` 之类的普通文本吃成动作。 */
    private static final int ACTION_TAG_MAX_CHARS = 24;
    /** 退化发送（服务端没有 {@code e33chat:player_action} 通道）时的一次性开关：
     *  见 {@link #sendMessageText(String)} —— 本地已经插过系统行，这里抑制普通气泡。 */
    private boolean actionFallbackSend;

    /**
     * 已选中的动作：{@code verbId} 走协议（服务端按白名单解析权威词条），
     * {@code verbText} 是消息里显示的词条，{@code tagText} 是**输入框文本开头的前缀**
     * （内置动作用 {@code 【拍了拍】}，自定义用 {@code 【自定义】}）。
     *
     * <p>前缀是输入框文本的一部分（不是独立绘制的色块）：选中动作时把它插到文本最前面，
     * 光标落在它之后 —— 退格/选中删除都能像删普通字一样删掉它；删掉就等于取消动作
     * （见 {@link #onInputEdited(String)}），发送时按前缀剥离出正文。
     */
    private record PendingAction(String verbId, String verbText, String tagText,
                                 String targetName, UUID targetUUID) {}

    // Per-frame wrap cache: every message is measured once (layout pass) and
    // rendered once (bubble pass), and both call getMsgHeight -> wrapContent.
    // Without the cache each message gets re-wrapped 3x per frame.
    private final Map<ChatMessageStore.ChatMessage, Integer> msgHeightCache =
        new IdentityHashMap<>();

    // Image cards: parsed once per message (bracket strip + refs), invalidated
    // when ImageLoader flips any entry's state (VERSION bumps).
    private final Map<ChatMessageStore.ChatMessage, BracketCodec.ParseResult> imageParseCache =
        new IdentityHashMap<>();
    private int lastImageVersion = -1;
    private int uploadToastTicks = 0;
    /** Upload-in-progress hint; set while a job is running, cleared on completion. */
    private int uploadBusyTicks = 0;
    /** 表情包 tab 打开时低频重扫全局文件夹，玩家在资源管理器里加图后无需重开面板。 */
    private int emoteFolderRefreshTicks;

    private final com.niuqu.chatbubble.image.UploadQueue uploadQueue =
        new com.niuqu.chatbubble.image.UploadQueue(new com.niuqu.chatbubble.image.UploadQueue.Callbacks() {
            @Override public void onBusyStart() { uploadBusyTicks = 60; }
            @Override public void onIdle() { uploadBusyTicks = 0; }
            @Override public void onFailure() { uploadBusyTicks = 0; uploadToastTicks = 60; }
            @Override public void onEmoteSent(String url) { sendMessageText(url); }
            @Override public void onSendText(String text) { sendMessageText(text); }
            @Override public void onInputImage(String code) {
                String cur = chatField.getText();
                if (cur.contains("[[CICode,url=file://")) {
                    cur = cur.replaceFirst("\\[\\[CICode,url=file://[^]]*]]", code);
                } else {
                    cur = cur.isEmpty() ? code : cur + " " + code;
                }
                chatField.setText(cur);
                chatField.setCursorToEnd(false);
            }
            @Override public void onRestoreInput(String text) { chatField.setText(text); }
        });
    private static final int EMOTE_MAX_SIZE = 32;
    private static final int IMAGE_MAX_GUI = 160;
    private static final int IMAGE_MAX_PHYSICAL = 320;
    /** 一条消息内多张图片的垂直间距。 */
    private static final int IMAGE_STACK_GAP = 8;

    // ── 第 4 轮：进群邀请消息里的「接受 / 拒绝」按钮（自绘，不走 ClickEvent）──────────
    // 复用 GroupUi.button 的圆角描边样式（与群设置/新建群聊的按钮同一套观感），
    // 命中矩形在渲染时按消息矩形回填（所以滚动/消息动画都自动跟随）。
    private static final int INVITE_BTN_W = 44;
    private static final int INVITE_BTN_H = 16;
    /** 两个按钮之间的水平间距。 */
    private static final int INVITE_BTN_GAP = 6;
    /** 正文最后一行与按钮行之间的垂直间距。 */
    private static final int INVITE_ROW_GAP = 3;


    private final List<int[]> bubbleRects = new ArrayList<>();
    private final List<ClickableSpan> clickableSpans = new ArrayList<>();
    /** 第 4 轮：进群邀请消息里的「接受 / 拒绝」按钮命中矩形（屏幕坐标，每帧随滚动回填）。 */
    private final List<InviteButton> inviteButtons = new ArrayList<>();
    /** 一个邀请按钮：矩形 + accept/decline 语义 + 它所属的邀请消息（点击时要按对象身份回查）。 */
    private record InviteButton(int x, int y, int w, int h, boolean accept,
                                ChatMessageStore.ChatMessage message, GroupInvites.Invite invite) {}
    /** 引用块命中矩形（屏幕坐标，每帧随滚动/气泡缩放回填）：{x, y, w, h, 持有该引用的消息下标} ?*/
    private final List<int[]> quoteRects = new ArrayList<>();
    /** 引用精确跳转表（主键 = 对象身份）：自己消息 -> (发送时自己的下标 - 被引用消息的全量下标)。
     *  存「相对距离」而不是绝对下标：消息列表从头部淘汰旧消息时两者同步位移，距离仍指向正确那条。
     *  查表用 IdentityHashMap，内容完全重复时也能跳到用户当初引用的那一条。 */
    private final java.util.Map<ChatMessageStore.ChatMessage, Integer> quoteTargetByMessage =
        new java.util.IdentityHashMap<>();
    /** 同一批关联的「指纹别名」= messageHash@time：自己消息的回显到达时 EchoTracker 会用
     *  withSenderName 换掉实例（身份键随之失效），指纹在这种替换后不变，可继续精确命中。 */
    private final java.util.Map<String, Integer> quoteTargetByFingerprint = new java.util.HashMap<>();
    /** 关联的插入顺序（存对象），按 FIFO 淘汰，保证两张表合计最多 QUOTE_TARGET_MAX 条 */
    private final java.util.ArrayDeque<ChatMessageStore.ChatMessage> quoteTargetOrder = new java.util.ArrayDeque<>();
    private static final int QUOTE_TARGET_MAX = 64;
    /** 左键按在引用块上：按下只吞掉这次点击（保持选字/无操作语义），跳转只由 mouseClicked 的 doubleClick 分支触发 */
    private boolean quotePressPending;
    private double quotePressX, quotePressY;
    /** 引用跳转高亮：目标消息（用对象身份，列表变动时不会高亮错消息 ? 起始时间；null = 无 ?*/
    private ChatMessageStore.ChatMessage quoteFlashMsg;
    private long quoteFlashStart;
    private static final int QUOTE_FLASH_MS = 1700;
    /** 引用命中矩形 ?quoteRects 里的下标（仅调试日志用，-1 = 未命中） ?*/
    private int quoteOwnerRectIndex = -1;
    /** 跳转后还要打印几帧的 scrollOffset（诊断「是否被自动到底/动画覆盖」，有限次） ?*/
    private int quoteJumpFrameLogs;
    /** QUOTEJUMP 诊断行：debugLog 关闭时落盘到 <runDir>/e33chat/quotejump-debug.log   *  保证「点了引用却什么都没有」也能被取证（点一次只写几行） ?*/
    private static void quoteJumpLog(java.util.function.Supplier<String> msg) {
        String line = msg.get();
        ChatMessageStore.debugLog(line);
        try {
            java.nio.file.Path dir = net.minecraft.client.MinecraftClient.getInstance()
                .runDirectory.toPath().resolve("e33chat");
            java.nio.file.Files.createDirectories(dir);
            java.nio.file.Path f = dir.resolve("quotejump-debug.log");
            if (java.nio.file.Files.exists(f) && java.nio.file.Files.size(f) > 262_144L)
                java.nio.file.Files.deleteIfExists(f);
            java.nio.file.Files.writeString(f, line + System.lineSeparator(),
                java.nio.charset.StandardCharsets.UTF_8,
                java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
        } catch (Throwable ignored) {
            // 诊断写盘失败绝不能影响交互
        }
    }
    /** Per-frame list of rendered text runs (screen space) used for drag selection. */
    private final List<TextSpan> textSpans = new ArrayList<>();
    private final ChatTextSelection textSelection = new ChatTextSelection();
    private double selectionStartX;
    private double selectionStartY;

    private int replyTargetIndex = -1;
    /** 输入框上方「全文编辑」面板：打开时复制原文本到独立 buffer，原输入框保持不动。 */
    private boolean inputEditorOpen;
    /** Sounds 模组（GUI 音效）的打字音效：反射调用，未安装/失败时静默降级。 */
    private static boolean inputEditorSoundResolved;
    private static Object inputEditorTypingSound;
    private static java.lang.reflect.Method inputEditorTypingPlay;
    private long inputEditorStart, inputEditorCloseStart;
    private int inputEditorScroll;
    private boolean inputEditorDragging;
    private String inputEditorText = "";
    private int inputEditorCursor;
    private int inputEditorAnchor;
    /** 最近一次鼠标拖拽/按下位置：用于按住不动时每 tick 继续横向自动滚动选字。 */
    private double lastInputDragX, lastInputDragY;
    /** 只有真正发生过 mouseDragged 才允许 tick 自动滚选；单击也会 setDragging(true)。 */
    private boolean inputDragMoved;
    private int copyToastTicks;
    /** 右键复制表情后粘贴到输入框：显示 [表情]，发送时还原为 E33Emote 代码。 */
    private String pastedEmoteCode;
    private int saveToastTicks;
    private String saveToastKey = "e33chat.toast.saved";

    private long animStart;
    private boolean closing;
    private static final int ANIM_MS = 150;
    private static final int NOTIF_H = 14;
    private int newMessageCount;
    private boolean hasNewMentionOrQuote;
    private int latestMentionIndex = -1;
    private int lastSeenMessageCount;
    private int notifCountLeft, notifCountRight;
    private int notifMentionLeft = -1, notifMentionRight = -1;
    private int notifBarTextY;

    public ChatBubbleScreen(String initialText) {
        super("", false);
        this.initialText = initialText;
    }

    @Override
    protected void init() {
        historyPos = client.inGameHud.getChatHud().getMessageHistory().size();
        ChatMessageStore.setScreenOpen(true);
        historyPos = client.inGameHud.getChatHud().getMessageHistory().size();
        animStart = Util.getMeasuringTimeMs();
        closing = false;
        firstRender = true;

        int physicalW = ChatBubbleClientSetup.config().panelWidth();
        int guiScale = (int) Math.round(client.getWindow().getScaleFactor());
        boolean spatial = isSpatialMode();
        if (spatial) {
            // Spatial GUI's 3D plane is centered on screen; keep the whole
            // E33Chat interface centered inside that plane. The first 3D open
            // starts with the sidebar visible; later opens keep the player's
            // last hamburger state.
            if (!sidebarStateInitialized) {
                sidebarOpen = true;
                sidebarStateInitialized = true;
            }
            sidebarTargetOpen = sidebarOpen;
        }
        panelW = Math.max(100, Math.min(physicalW / Math.max(1, guiScale), width));
        applySpatialPanelBounds();
        if (sidebarOpen) {
            panelX = SIDEBAR_W;
            sidebarAnimating = false; // sidebar is already in place; the panel's
            // own open animation (by style) handles its entrance  ?don't let the
            // sidebar state machine re-drive panelX (slides the whole panel)
        } else {
            panelX = 0;
            sidebarAnimating = false;
            sidebarTargetOpen = false;
        }
        applySpatialPanelX();
        if (panelX + panelW > width) panelW = width - panelX;
        applySpatialPanelX();
        titleY = panelTop;
        msgTop = titleY + TITLE_H + 1;
        barTop = panelTop + panelHeight - BAR_H;
        msgBottom = barTop - 1;

        int ibY = inputBarY();
        inputY = ibY;
        inputX = panelX + 4 + ICON_S + 3;
        int sendX = panelX + panelW - PAD - ICON_S + 2;
        int inputW = inputFieldWidth(inputX, sendX);

        inputBoxW = inputW;
        chatField = new TextFieldWidget(textRenderer, inputX, ibY + 3, inputW, INPUT_H, Text.literal(""));
        // 复制整条图片消息时会有多个 [[CICode]] URL；256 会在粘贴时截掉第 5 张之后的图片。
        chatField.setMaxLength(4096);
        chatField.setDrawsBackground(false);
        int editColor = c().textPrimary();
        chatField.setEditableColor(editColor);
        chatField.setUneditableColor(c().textMuted());
        chatField.setText(initialText.isEmpty() && ChatBubbleClientSetup.config().preserveInput() && !savedInput.isEmpty() ? savedInput : initialText);
        chatField.setChangedListener(this::onInputEdited);
        // 动作前缀着色：TextFieldWidget 一行只画一种颜色，addFormatter 允许我们换成带样式的
        // OrderedText（样式颜色优先于传入色）→ 只给开头 `【…】` 上强调色，其余不变。
        chatField.addFormatter(this::formatActionPrefix);
        chatField.addFormatter(this::formatEmotePlaceholder);
        chatField.setFocusUnlocked(false);
        addDrawableChild(chatField);
        // 构造参数只是初值；再走一遍唯一出口，保证 widget 内部的 textX/textY 与
        // inputX/宽度一致（直接给 .x 赋值不会同步这两个字段）。
        layoutInputField();

        int cmdBgAlpha = theme().isLight() ? 0x99 : 0xDD;
        commandSuggestions = new ChatInputSuggestor(client, this, chatField, textRenderer,
            false, false, 1, 8, true, 0xE0000000 | (c().quoteBar() & 0xFFFFFF));
        commandSuggestions.setWindowActive(true);
        commandSuggestions.refresh();


        sidebarSearchBox = new TextFieldWidget(textRenderer, 2 + SIDEBAR_SEARCH_TEXT_INSET, 8,
            SIDEBAR_SEARCH_W - 6, SIDEBAR_SEARCH_H, Text.literal(""));
        sidebarSearchBox.setMaxLength(20);
        sidebarSearchBox.setDrawsBackground(false);
        sidebarSearchBox.setEditableColor(editColor);
        sidebarSearchBox.setUneditableColor(editColor);
        sidebarSearchBox.setVisible(sidebarOpen);
        sidebarSearchBox.setChangedListener(s -> sidebarScrollOffset = 0);
        sidebarSearchBox.setFocusUnlocked(true);
        if (sidebarOpen) {
            sidebarSearchBox.setX(sidebarBaseX() + 2 + SIDEBAR_SEARCH_TEXT_INSET);
            sidebarSearchBox.setY(panelTop + SIDEBAR_SEARCH_TEXT_Y);
        }
        addDrawableChild(sidebarSearchBox);

        quickChatInput = new TextFieldWidget(textRenderer, 0, 0, QUICK_CHAT_W - 8, 12, Text.translatable("e33chat.menu.quick_chat"));
        quickChatInput.setMaxLength(256);
        quickChatInput.setDrawsBackground(false);
        quickChatInput.setEditableColor(editColor);
        quickChatInput.setUneditableColor(c().textMuted());
        quickChatInput.setVisible(false);
        quickChatInput.setFocusUnlocked(true);
        addDrawableChild(quickChatInput);

        searchInput = new TextFieldWidget(textRenderer, 0, 0, 160, 12, Text.translatable("e33chat.menu.search"));
        searchInput.setMaxLength(128);
        searchInput.setDrawsBackground(false);
        searchInput.setEditableColor(editColor);
        searchInput.setUneditableColor(c().textMuted());
        searchInput.setVisible(false);
        searchInput.setChangedListener(this::onSearchEdited);
        searchInput.setFocusUnlocked(true);
        addDrawableChild(searchInput);

        // 动作菜单最底下「自定义」的输入框：无背景，坐标由 PlayerActionCustomPopup.render 回填
        // （卡片挪到哪、输入框就画在哪），这里只负责创建 + 默认不可见。
        actionCustomInput = new TextFieldWidget(textRenderer, 0, 0, 100, PlayerActionCustomPopup.INPUT_H,
            Text.translatable("e33chat.action.custom_hint"));
        actionCustomInput.setMaxLength(PlayerActionVerbs.MAX_CUSTOM_LEN);
        actionCustomInput.setDrawsBackground(false);
        actionCustomInput.setEditableColor(editColor);
        actionCustomInput.setUneditableColor(c().textMuted());
        actionCustomInput.setVisible(false);
        actionCustomInput.setFocusUnlocked(true);
        addDrawableChild(actionCustomInput);

        // 输入框文字统一关闭原版阴影：浅色主题下 1px 错位的阴影会被看成“重影”
        for (net.minecraft.client.gui.Element e : this.children()) {
            if (e instanceof net.minecraft.client.gui.widget.TextFieldWidget tf) tf.setTextShadow(false);
        }

        // 重建界面（resize / 从配置屏回来）时关掉动作弹层：它们的矩形是按旧面板算好的，
        // 继续留着会「画在新位置、点得到旧位置」。已选动作（输入框前缀）保留。
        actionMenu.visible = false;
        actionMenuStart = 0;
        actionMenuCloseStart = 0;
        actionCustom.visible = false;
        actionCustomStart = 0;
        actionCustomCloseStart = 0;

        setFocused(chatField);
        // The chat field's initial text is set before setChangedListener binds,
        // so the open-time value (e.g. "/" from the chat key) never flows through
        // onInputEdited  ?sync it once so the IMBlocker IME state is correct.
        onInputEdited(chatField.getText());

        // D07-6: 弹层关闭动画钩子——visible 延迟 ?false，先 ?150ms 关闭动画
        settingsMenu.closeRequest = () -> beginPopupClose(s -> settingsCloseStart = s,
            () -> settingsMenu.visible = false);
        emojiPanel.closeRequest = () -> beginPopupClose(s -> emojiCloseStart = s,
            () -> emojiPanel.visible = false);
        quickChatPanel.closeRequest = () -> beginPopupClose(s -> quickCloseStart = s, () -> {
            quickChatPanel.visible = false;
            quickChatInput.setVisible(false);
        });
    }

    private void rebuildLayout() {
        int physicalW = ChatBubbleClientSetup.config().panelWidth();
        int guiScale = (int) Math.round(client.getWindow().getScaleFactor());
        panelW = Math.max(100, Math.min(physicalW / Math.max(1, guiScale), width));
        applySpatialPanelBounds();
        if (isSpatialMode()) {
            applySpatialPanelX();
            if (panelX + panelW > width) panelW = width - panelX;
            applySpatialPanelX();
        }
        if (panelX + panelW > width) panelW = width - panelX;
        titleY = panelTop;
        msgTop = titleY + TITLE_H + 1;
        barTop = panelTop + panelHeight - BAR_H;
        msgBottom = barTop - 1;

        layoutInputField();
    }

    /** 输入框宽度里给「光标」预留的一个字母宽度。
     *
     *  <p>TextFieldWidget 关掉背景（{@code setDrawsBackground(false)}）后
     *  {@code getInnerWidth()} 不再减 8，光标会被 clamp 到 {@code x + width} ——
     *  也就是输入框最右边。长文本时它正好压在圆角边框上/溢出边框外。这里把文本区
     *  收窄一个字母宽、同时把底板加宽同样的量（见 {@code drawInputBar} 的 pillW），
     *  于是总视觉宽度不变、光标永远停在底板内侧。
     */
    private static final int INPUT_CURSOR_RESERVE = 6;
    /** 输入框右侧给「展开编辑」箭头预留的宽度；箭头只画 ^，不要竖杆。 */
    private static final int INPUT_EDITOR_RESERVE = 10;
    /** 输入框右上角圆形展开按钮直径（同时是输入框文字区右侧预留量）。 */
    private static final int INPUT_EDITOR_BTN_S = 6;
    private static final int INPUT_EDITOR_MAX_H = 160;

    /** 输入框宽度的唯一算法（窄窗口下不能算出 0/负值，见 {@link #MIN_INPUT_W}）。 */
    private int inputFieldWidth(int inputX, int sendX) {
        return Math.max(MIN_INPUT_W, sendX - ICON_S * 2 - 12 - inputX - INPUT_CURSOR_RESERVE - INPUT_EDITOR_RESERVE);
    }

    /** 底栏输入框**本体**的左边界（不含已选动作前缀）；绘制与布局都从这里取值。 */
    private int inputBaseX() {
        return panelX + 4 + ICON_S + 3;
    }

    /**
     * 文本开头 `【…】` 段的**字符**长度（0 = 没有前缀）。
     *
     * <p>着色（{@link #formatActionPrefix}）与发送解析（{@link #sendMessage()}）共用这一个
     * 判据：前缀是输入框文本的一部分，所以只能按文本形态判断，不能再靠"已选动作"这类状态
     * —— 玩家可能把前缀退格删掉、也可能把光标移到最前面在它之前打字。
     */
    private static int actionPrefixLength(String text) {
        if (text == null || text.isEmpty() || text.charAt(0) != '【') return 0;
        int end = text.indexOf('】');
        if (end <= 1 || end - 1 > ACTION_TAG_MAX_CHARS) return 0;
        return end + 1;
    }

    /**
     * 输入框前缀着色：`TextFieldWidget` 只会用**一个**颜色画整行文字，但它暴露的
     * {@code addFormatter} 允许把可视文本换成自带样式的 {@code OrderedText} —— 样式里的
     * 颜色会覆盖传入的单色（`TextRenderer` 的 `Drawer#accept` 优先取 `Style.getColor()`）。
     * 所以这里只给开头的 `【…】` 段上强调色，其余字符原样返回（null = 不改，走默认色）。
     *
     * <p>第二个参数是 `visible` 首字符在整行文本里的下标：渲染会把可视文本切成两段各调一次
     * 本方法（光标前 / 光标后），两段都按这个下标换算前缀范围，选中高亮与光标不受影响。
     */
    private OrderedText formatActionPrefix(String visible, int offset) {
        if (visible.isEmpty()) return null;
        int prefixLen = actionPrefixLength(chatField != null ? chatField.getText() : "");
        MutableText out = Text.literal("");
        boolean changed = false;
        int i = 0;
        while (i < visible.length()) {
            int cp = visible.codePointAt(i);
            int step = Character.charCount(cp);
            int color = isFluentEmoji(cp) ? 0xFFFFFF
                : (offset + i < prefixLen ? actionPrefixColor() : -1);
            int j = i + step;
            while (j < visible.length()) {
                int next = visible.codePointAt(j);
                int nextColor = isFluentEmoji(next) ? 0xFFFFFF
                    : (offset + j < prefixLen ? actionPrefixColor() : -1);
                if (nextColor != color) break;
                j += Character.charCount(next);
            }
            MutableText part = Text.literal(visible.substring(i, j));
            if (color >= 0) {
                part.setStyle(Style.EMPTY.withColor(TextColor.fromRgb(color)));
                changed = true;
            }
            out.append(part);
            i = j;
        }
        return changed ? out.asOrderedText() : null;
    }

    /** 表情复制粘贴后的 [表情] 占位：用主题色绘制，发送时由 pastedEmoteCode 还原代码。 */
    private OrderedText formatEmotePlaceholder(String visible, int offset) {
        if (visible == null || visible.isEmpty() || !visible.contains("[表情]")) return null;
        MutableText out = Text.literal("");
        int i = 0;
        boolean changed = false;
        while (i < visible.length()) {
            int at = visible.indexOf("[表情]", i);
            if (at < 0) {
                out.append(Text.literal(visible.substring(i)));
                break;
            }
            if (at > i) out.append(Text.literal(visible.substring(i, at)));
            MutableText mark = Text.literal("[表情]");
            mark.setStyle(Style.EMPTY.withColor(TextColor.fromRgb(actionPrefixColor())));
            out.append(mark);
            changed = true;
            i = at + 4;
        }
        return changed ? out.asOrderedText() : null;
    }

    /** Ctrl+V：剪贴板里是 E33Emote 代码时插入 [表情]，不把整段代码显示在输入框。 */
    private boolean pasteEmotePlaceholderFromClipboard() {
        String clip;
        try {
            clip = client.keyboard.getClipboard();
        } catch (Throwable t) {
            return false;
        }
        if (clip == null || !clip.contains("[[E33Emote")) return false;
        BracketCodec.ParseResult parsed = BracketCodec.parse(Text.literal(clip));
        if (parsed.images().isEmpty()
            || !parsed.images().stream().allMatch(BracketCodec.ImageRef::emote)) return false;
        StringBuilder code = new StringBuilder();
        for (BracketCodec.ImageRef ref : parsed.images()) {
            if (code.length() > 0) code.append(' ');
            code.append("[[E33Emote,url=").append(ref.url()).append("]]");
        }
        pastedEmoteCode = code.toString();
        chatField.write("[表情]");
        chatField.setCursorToEnd(false);
        setFocused(chatField);
        return true;
    }

    /** 只对 [表情] 占位符生效：光标紧邻占位符时整个删掉。 */
    private boolean deleteEmotePlaceholderToken(int keyCode) {
        String text = chatField.getText();
        if (!text.contains("[表情]")) return false;
        int cursor = chatField.getCursor();
        int start = -1;
        if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_BACKSPACE
            && cursor >= 4 && text.startsWith("[表情]", cursor - 4)) {
            start = cursor - 4;
        } else if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_DELETE
            && cursor + 4 <= text.length() && text.startsWith("[表情]", cursor)) {
            start = cursor;
        }
        if (start < 0) return false;
        String out = text.substring(0, start) + text.substring(start + 4);
        chatField.setText(out);
        chatField.setCursor(start, false);
        if (!out.contains("[表情]")) pastedEmoteCode = null;
        return true;
    }

    /** Fluent Emoji 私有区字形；位图字体是彩色的，不能被浅色主题的文字色 tint 压暗。 */
    private static boolean isFluentEmoji(int cp) {
        return cp >= 0xE000 && cp <= 0xE21C;
    }

    /** 动作前缀的强调色：主题 `nameColor` 已向强调色混合 0.85，深浅两套主题都可读。 */
    private int actionPrefixColor() {
        return c().nameColor() & 0xFFFFFF;
    }

    /**
     * 输入框布局的**唯一出口**：{@code init()} / {@link #rebuildLayout()} / resize 都走这里。
     *
     * <p>1.21.11 的 {@code TextFieldWidget} 把文字画在内部的 {@code textX/textY} 上（两者由
     * {@code updateTextPosition()} 在 {@code setX/setY/onChanged} 里重算），直接给 {@code .x}
     * 赋值不会同步 —— 表现就是「文字画在旧位置、右侧还多露出一个字」。
     * 所以这里一律用 setter，并且 {@code setWidth} 必须在 {@code setX/setY} 之前，
     * 让最后一次 {@code updateTextPosition()} 拿到最终宽度。
     *
     * <p>宽度变化后内部的 {@code firstCharacterIndex}（横向滚动偏移）会停在旧值上，
     * 用 {@code setSelectionStart(当前位置)} 触发一次内部的 {@code updateFirstCharacterIndex}
     * 重新 clamp —— 它只 clamp、不触发 {@code onChanged}，也不动选区另一端。
     */
    private void layoutInputField() {
        if (chatField == null) return;
        int ibY = inputBarY();
        // 动作前缀现在是输入框文本的一部分（不再是独立色块），所以输入框恒从 inputBaseX()
        // 起、宽度也不再给前缀让位：文字自己会跟着前缀长度往右排。
        int newInputX = inputBaseX();
        int sendX = panelX + panelW - PAD - ICON_S + 2;
        int newInputW = inputFieldWidth(newInputX, sendX);
        boolean widthChanged = chatField.getWidth() != newInputW;
        inputX = newInputX;
        inputY = ibY;
        inputBoxW = newInputW;
        chatField.setWidth(newInputW);
        chatField.setX(newInputX);
        chatField.setY(ibY + 3);
        if (widthChanged) chatField.setSelectionStart(chatField.getCursor());
    }

    private String getDisplayTitle() {
        if (whisperPartner != null) {
            if (isGroupConversation()) {
                GroupStore.Group group = currentGroup();
                return group != null ? group.displayName()
                    : Text.translatable("e33chat.group.default_name").getString();
            }
            return whisperPartner;
        }
        return Text.translatable("e33chat.sidebar.public").getString();
    }

    private float getSidebarAnimProgress() {
        if (!ChatBubbleClientSetup.config().animationEnabled()) return sidebarOpen ? 1f : 0f;
        AnimationStyle style = AnimationStyle.parse(ChatBubbleClientSetup.config().panelAnimStyle());
        // Hamburger toggle always slides, regardless of the panel animation style
        if (sidebarAnimating) {
            long elapsed = Util.getMeasuringTimeMs() - sidebarAnimStart;
            float t = MathHelper.clamp((float) elapsed / ANIM_MS, 0f, 1f);
            float progress = Animation.styleCurve(AnimationStyle.SLIDE, t);
            return sidebarTargetOpen ? progress : 1.0f - progress;
        }
        // FADE/NONE have no horizontal displacement: the sidebar fades in place.
        if (style == AnimationStyle.FADE || style == AnimationStyle.NONE) return sidebarOpen ? 1f : 0f;
        if (!sidebarOpen) return 0f;
        return getAnimProgress(); // follow the panel's open animation
    }

    private float spatialSidebarAlpha() {
        float p = getSidebarAnimProgress();
        if (!sidebarAnimating) return sidebarOpen ? 1f : 0f;
        // 打开：快速淡入；关闭：二次曲线让文字先退场，只剩背景骨架滑出。
        return sidebarTargetOpen ? 1f - (1f - p) * (1f - p) : p * p;
    }

    private int getSidebarScreenX() {
        if (isSpatialMode()) return 0;
        return (int) ((getSidebarAnimProgress() - 1.0f) * SIDEBAR_W);
    }

    private void tickSidebarAnimation() {
        if (!sidebarAnimating) return;
        long elapsed = Util.getMeasuringTimeMs() - sidebarAnimStart;
        float t = MathHelper.clamp((float) elapsed / ANIM_MS, 0f, 1f);
        if (t >= 1f) {
            sidebarAnimating = false;
            sidebarOpen = sidebarTargetOpen;
            panelX = sidebarOpen ? SIDEBAR_W : 0;
            applySpatialPanelX();
            sidebarSearchBox.setX(sidebarBaseX() + 2 + SIDEBAR_SEARCH_TEXT_INSET);
            sidebarSearchBox.setY(panelTop + SIDEBAR_SEARCH_TEXT_Y);
            sidebarSearchBox.setVisible(sidebarOpen);
            if (!sidebarOpen && sidebarSearchBox.isFocused()) setFocused(chatField);
            rebuildLayout();
            return;
        }
        float progress = getSidebarAnimProgress();
        panelX = (int) (SIDEBAR_W * progress);
        applySpatialPanelX();
        sidebarSearchBox.setX(sidebarBaseX() + 2 + SIDEBAR_SEARCH_TEXT_INSET + getSidebarScreenX());
        sidebarSearchBox.setY(panelTop + SIDEBAR_SEARCH_TEXT_Y);
        sidebarSearchBox.setVisible(isSpatialMode() ? progress > 0.99f : progress > 0.01f);
        rebuildLayout();
    }

    private static final int SIDEBAR_SEARCH_H = 15;
    /** 搜索框顶边：与右侧标题栏的 menu/DND/close 按钮同一条水平基线。 */
    private static final int SIDEBAR_SEARCH_Y = 5;
    /** 输入文字/占位符的顶边：no-background TextFieldWidget 的 textY=getY()，
     *  所以 widget 的 y 必须直接等于这里；框内 (15-8)/2 = 3px 上下留白。 */
    private static final int SIDEBAR_SEARCH_TEXT_Y = 8;
    /** 侧边栏搜索框宽度：**缩短**让位给「+」按钮，但两者要挨紧——
     *  行内布局（侧边栏宽 90、右侧 1px 分隔线、左右各留 2px 边距）：
     *  搜索框 [1, 2+64]，「+」按钮 [71, 87]，两者间距 5px，右侧到分隔线 2px。
     *  高度 15：只保留输入框自身高度，不再拉满整个标题栏；文字/占位符在框内垂直居中。 */
    private static final int SIDEBAR_SEARCH_W = 64;
    /** 搜索框内文字的左侧缩进（相对搜索框左缘 sbx）。加描边后内壁比原来内缩 1px，
     *  这里再留 2px 内边距，文字/占位符与描边之间才不会贴死 —— 字段 x 与占位符 x 共用这个值。 */
    private static final int SIDEBAR_SEARCH_TEXT_INSET = 2;
    /** 「+」新建群聊按钮：右对齐；圆角/描边与其它图标按钮同一套（6/5）。
     *  **尺寸必须为偶数**：加号用 fill 的整数像素画，15px 按钮的几何中心落在 x.5/y.5，
     *  十字必然偏左上 0.5px（用户看到的就是"不居中"）；16px 按钮中心是整数，横竖条严格对称。
     *  按钮 [71, 87]，顶边 y=5，与右侧标题栏按钮同一水平基线。 */
    private static final int SIDEBAR_ADD_S = 16;
    private static final int SIDEBAR_ADD_X = SIDEBAR_W - 1 - 2 - SIDEBAR_ADD_S;
    private static final int SIDEBAR_ADD_Y = 5;
    /** 群聊行高 **28px**（用户选的 B 方案：只把群行加高，好让九宫格头像更大更清晰）。
     *  私聊/玩家行仍是 {@link #SIDEBAR_ITEM_H} = 22px —— 两种行高由 {@link #rowHeight}
     *  按行类型给出，绘制、点击命中带、滚动总高三处都按它逐行累加，不存在"统一行高"的假设。
     *  群名左缘见 {@link #GROUP_NAME_X}（第 3 轮微调：由 25 右移到 30，与头像块拉开 4~6px）。 */
    private static final int SIDEBAR_GROUP_H = 28;
    /** 九宫格单格尺寸与间隙。3 列 = 8*3 + 1*2 = 26px，落在 28px 行里（上下各 1px 余量）。
     *  比 22px 时代的 6px 单格大一档，头像更清楚。 */
    private static final int GRID_CELL = 8;
    private static final int GRID_GAP = 1;
    /** 2×2 分支的单格（11*2 + 1 = 23px，比 3×3 更大，人数少时头像更好认）。 */
    private static final int GRID_CELL_2X2 = 11;
    /** 单人分支的头像边长（20px：比私聊 16px 头像大一号，仍是行内最大的一张）。 */
    private static final int GRID_CELL_SINGLE = 20;
    /** 头像块左边缘的 x。第 3 轮微调（用户：群名太贴近九宫格头像）：
     *  以群名左缘 {@link #GROUP_NAME_X} = 30 为基准，三个分支让「头像块右缘 → 群名」都留 4~6px，
     *  且左缘都 ≥ 0（不会被侧边栏左边界裁掉）：
     *  <ul>
     *   <li>单人 20px（帽子层 21px，hatOff = 0）= [3,24) → 间隙 6px；</li>
     *   <li>2×2 23px（每格帽子层 12px，hatOff = 0）= [1,25) → 间隙 5px；</li>
     *   <li>3×3 26px（单格 8px、帽子层不放大）= [0,26) → 间隙 4px。</li>
     *  </ul>
     *  私聊/玩家行的头像与文字（左缘 25）完全不受影响，仍是原来的位置。 */
    private static final int GRID_SINGLE_X = 3;
    private static final int GRID_2X2_X = 1;
    private static final int GRID_3X3_X = 0;
    /** 群聊行群名文字左缘：**30**（原来与私聊行同为 25，九宫格右缘最近只差 3~4px，看起来贴着字）。
     *  私聊/玩家行仍是 {@code 2 + SIDEBAR_ICON_S + 3} = 25（未改动）；群行头像块右缘最大 26，
     *  所以文字与头像之间至少 4px。群名是短标签（「群聊」/自建群名），窄 5px 不影响可读性。
     *  第 5 轮：群免打扰的紫月亮改成画在**这里**（与私聊行「🌙 名字」一致），群名右移到
     *  {@code 30 + 9 + 2 = 41}（与私聊行的 {@code 22 + 9 + 2 = 33} 同一套算法，见 renderGroupRow）。 */
    private static final int GROUP_NAME_X = 30;
    /** 侧边栏玩家列表可见区顶部 Y：世界频道行从 TITLE_H+1 开始（与右侧消息区同一条线），
     *  世界频道行（22）+ 2 间隔。搜索框本体的 15px 高度只影响自身，不再撑大这一段。
     *  绘制与点击命中共用这一个值，滚动夹紧也用它算可见高度。 */
    private static final int SIDEBAR_LIST_TOP = (TITLE_H + 1) + SIDEBAR_ITEM_H + 2;

    /** 侧边栏文字统一套用当前淡入淡出 alpha；否则 drawText 会一直保持满不透明，产生残留字。 */
    private int sidebarTextColor(int color, float alpha) {
        int a = Math.max(0, Math.min(255, Math.round(255f * alpha)));
        return ChatBubbleTheme.alphaBlend(color, a);
    }

    private void renderSidebar(DrawContext g, int mouseX, int mouseY, float alpha) {
        ColoredTextureRenderer.drawWithAlpha(g, UiTextureManager.rl(UiElement.SIDEBAR_BG), 0, 0, SIDEBAR_W, panelHeight, alpha);
        ColoredTextureRenderer.drawWithAlpha(g, UiTextureManager.rl(UiElement.DIVIDER), SIDEBAR_W - 1, 0, 1, panelHeight, alpha);
        // 搜索框/「+」与玩家列表之间的分割线：与右侧标题栏的分隔线同一 y=24，
        // 不画的话搜索行和「世界频道」行会直接粘在一起（用户截图里的红线位置）。
        ColoredTextureRenderer.drawWithAlpha(g, UiTextureManager.rl(UiElement.DIVIDER),
            0, TITLE_H, SIDEBAR_W - 1, 1, alpha);
        // 侧边栏底部状态行与上方列表的分割线：与聊天区底栏上沿同一条 barTop 线，
        // 这样侧边栏的「列表区 / 状态带」也和主区「消息区 / 输入栏」对齐。
        ColoredTextureRenderer.drawWithAlpha(g, UiTextureManager.rl(UiElement.DIVIDER), 0, barTop - panelTop, SIDEBAR_W - 1, 1, alpha);

        int y = 2;
        int itemH = SIDEBAR_ITEM_H;

        int sbx = 2;
        int sby = SIDEBAR_SEARCH_Y;
        int sbw = SIDEBAR_SEARCH_W;
        int sbh = SIDEBAR_SEARCH_H;
        // 搜索框：**1px 圆角描边**（外层圆角 5 / 内层圆角 4，与 GroupUi.fieldBox 同一套弧度），
        // 与右侧「+」按钮（描边 6 / 内层 5）风格统一 —— 第 3 轮微调，原来是纯色底没有任何描边。
        // 描边色：未聚焦 = textMuted 浅灰（与「+」按钮的描边同色，一行里观感统一）；
        //         聚焦   = 纯白（更亮，明确"现在能在这里打字"）。
        int searchA = (int) (255 * alpha);
        int searchBorder = ChatBubbleTheme.alphaBlend(
            sidebarSearchBox.isFocused() ? 0xFFFFFFFF : c().textMuted(), searchA);
        RoundRectRenderer.fill(g, sbx - 1, sby, sbx + sbw, sby + sbh, 5f, searchBorder);
        RoundRectRenderer.fill(g, sbx, sby + 1, sbx + sbw - 1, sby + sbh - 1, 4f,
            ChatBubbleTheme.alphaBlend(c().inputBg(), searchA));
        boolean hoverSearch = mouseX >= sbx - 1 && mouseX <= sbx + sbw && mouseY >= sby && mouseY < sby + sbh;
        if (hoverSearch && !sidebarSearchBox.isFocused())
            RoundRectRenderer.fill(g, sbx, sby + 1, sbx + sbw - 1, sby + sbh - 1, 4f,
                ChatBubbleTheme.alphaBlend(c().popupHover(), searchA));
        if (sidebarSearchBox.getText().isEmpty() && !sidebarSearchBox.isFocused()) {
            g.drawText(textRenderer, Text.translatable("e33chat.sidebar.search").getString(),
                sbx + SIDEBAR_SEARCH_TEXT_INSET, SIDEBAR_SEARCH_TEXT_Y,
                sidebarTextColor(c().textMuted(), alpha), false);
        }
        // 「+」新建群聊：右对齐圆角按钮（描边 6 / 内层 5，与聊天面板其它图标按钮同一套弧度）
        // 可用性判定只有一份：groupAddUsable()（绘制置灰 / 悬停高亮 / 点击命中全走它）
        drawGroupAddButton(g, SIDEBAR_ADD_X, SIDEBAR_ADD_Y, SIDEBAR_ADD_S, alpha,
            isMouseOverGroupAdd(mouseX, mouseY), groupAddUsable());
        y = TITLE_H + 1;

        boolean isPublic = whisperPartner == null;
        boolean hoverTab = mouseX >= 0 && mouseX <= SIDEBAR_W && mouseY >= y && mouseY <= y + itemH;
        if (isPublic)
            ColoredTextureRenderer.drawWithAlpha(g, UiTextureManager.rl(UiElement.SIDEBAR_SELECTED), 0, y, SIDEBAR_W, itemH, alpha);
        else if (hoverTab)
            ColoredTextureRenderer.drawWithAlpha(g, UiTextureManager.rl(UiElement.SIDEBAR_HOVER), 0, y, SIDEBAR_W, itemH, alpha);
        drawTextureIconAlpha(g, iconTex("public_icon"), 2, y + 1, SIDEBAR_ICON_S, alpha);
        int nameX = 2 + SIDEBAR_ICON_S + 3;
        String publicLabel = Text.translatable("e33chat.sidebar.public").getString();
        // 两行文字的位置与世界频道行（22px）同一套公式：两行作为一组在行内居中
        g.drawText(textRenderer, publicLabel, nameX, rowNameY(y, itemH),
            sidebarTextColor(c().textPrimary(), alpha), false);
        ChatMessageStore.ChatMessage latestPub = ChatMessageStore.getLatestPublicMessage();
        if (latestPub != null) {
            int previewMaxW = SIDEBAR_W - nameX - 4;
            String preview = ChatMessageStore.singleLine(latestPub.content().getString());
            g.drawText(textRenderer, ellipsize(preview, previewMaxW), nameX, rowPreviewY(y, itemH),
                sidebarTextColor(c().textMuted(), alpha), false);
        }
        y += itemH + 2;

        if (client.player != null && client.player.networkHandler != null) {
            // 行列表 = 在线玩家（TAB 列表顺序）+ 私聊历史里已下线的玩家（接在后面，按名字排序），
            // 见 sidebarRows()。绘制 / 点击命中 / 滚动夹紧三处都只认这一份行列表，不会错位。
            List<SidebarRow> rows = sidebarRows();

            int startY = SIDEBAR_LIST_TOP;
            // 列表可见区底部 = 原版表达式（见 sidebarListBottom 的注释）；状态行画在它下面那条带里
            int visibleBottom = sidebarListBottom();
            int totalH = sidebarRowsHeight(rows);

            if (totalH == 0) {
                // 列表空（全员离线且无历史 / 过滤无命中）时没有可滚动内容：把偏移一起归零，
                // 否则旧偏移会一直留到下次有人上线，首行被裁掉半截。
                clampSidebarScroll(rows);
                int iconS = 32;
                drawTextureIconAlpha(g, iconTex("no_online"), (SIDEBAR_W - iconS) / 2, startY + 8, iconS, alpha);
                String noPlayers = Text.translatable("e33chat.sidebar.no_players").getString();
                int textW = textRenderer.getWidth(noPlayers);
                g.drawText(textRenderer, noPlayers,
                    (SIDEBAR_W - textW) / 2, startY + 8 + iconS + 4,
                    sidebarTextColor(c().textMuted(), alpha), false);
            } else {
                // 行数每帧都可能变（上下线 / 搜索词 / 隐藏规则）：画之前先把偏移夹回
                // [0, 上限]。越界 offset 会把首行画到可见区上方、被 scissor 裁掉半截，
                // 看起来就像"列表自己滚到了中间"。
                clampSidebarScroll(rows);

                g.enableScissor(sidebarScreenX, panelTop + startY,
                    sidebarScreenX + SIDEBAR_W, panelTop + visibleBottom);
                int scrollY = startY - sidebarScrollOffset;
                for (SidebarRow row : rows) {
                    String name = row.name;
                    int rowH = rowHeight(row);

                    if (scrollY + rowH > startY && scrollY < visibleBottom) {
                        boolean sel = name.equals(whisperPartner);
                        boolean hoverRow = mouseX >= 0 && mouseX <= SIDEBAR_W && mouseY >= scrollY && mouseY <= scrollY + rowH;
                        if (sel)
                            ColoredTextureRenderer.drawWithAlpha(g, UiTextureManager.rl(UiElement.SIDEBAR_SELECTED), 0, scrollY, SIDEBAR_W, rowH, alpha);
                        else if (hoverRow)
                            ColoredTextureRenderer.drawWithAlpha(g, UiTextureManager.rl(UiElement.SIDEBAR_HOVER), 0, scrollY, SIDEBAR_W, rowH, alpha);

                        if (row.isGroup()) {
                            renderGroupRow(g, row, scrollY, rowH, alpha, name.equals(whisperPartner));
                            scrollY += rowH + 2;
                            continue;
                        }

                        // 头像：在线行走 TAB 列表里的 UUID；离线行（只在私聊历史里出现）用
                        // ChatMessageStore.findSeenUuid 记住的 UUID，拿不到就是 null ——
                        // SkinResolver 对 null UUID 是安全的（先查名字缓存，miss 就异步拉、
                        // 当帧回退 DefaultSkinHelper 的默认皮肤）。
                        Identifier skin = com.niuqu.chatbubble.render.SkinResolver.getSkin(row.uuid, name);
                        drawPlayerHead(g, skin, 4, scrollY + 3, 16, 18, alpha);
                        // 在线/离线小圆点：贴在头像本体右下角。头像 16px 画在 x=4、y=scrollY+3，
                        // 右下角 = (4+16, scrollY+3+16) = (20, scrollY+19)，圆点 3x3 从「右下角往内
                        // 4px」起步 = (16, scrollY+15)；深色底衬再往左上各扩 1px（5x5，仍在头像内）。
                        // 口径来自行本身：row.online（在 getPlayerList() 里 = 绿点，只在私聊历史里 = 灰点）。
                        drawSidebarStatusDot(g, 16, scrollY + 15, row.online, alpha);

                        // 该玩家的私聊是否被单独设为免打扰：是则在头像右侧、名字左侧的图形区
                        // 画一个「纯月亮图标」（无圆角底，与标题栏的免打扰按钮共用同一张图）。
                        // 图标染成紫色（深/浅主题各一档，见 ChatBubbleTheme.dndAccent）：
                        // 白色/深棕的月亮与玩家名（白/深米色）太接近，紫色才能一眼区分
                        // "这个名字旁边有个静音标记"。
                        boolean dndRow = ChatBubbleClientSetup.config().isWhisperDnd(name);
                        if (dndRow) {
                            // 月亮按**第一行文字**垂直居中（rowNameY 已按行高居中，月亮跟着一起走）；
                            // 群聊行用的是同一个式子（见 renderGroupRow）
                            int dndIconY = rowNameY(scrollY, rowH) + (textRenderer.fontHeight - DND_ROW_ICON) / 2;
                            drawDndRowIcon(g, DND_ROW_ICON_X, dndIconY, alpha);
                        }
                        // 有月亮图标时名字整体右移，可用宽度相应扣掉「图标宽 + 间距」——
                        // 不扣的话名字/省略号会压到图标上。
                        int rowNameX = dndRow ? DND_ROW_ICON_X + DND_ROW_ICON + DND_ROW_ICON_GAP : nameX;

                        // 未读红点占的宽度：与群聊行同一个常量（方形贴图 16px + 右侧留边），
                        // 这样「名字 + 预览」的可用宽度在两种行里是同一套算法。
                        int tipW = ChatMessageStore.hasUnreadWhisper(name) ? UNREAD_TIP_S : 0;
                        int maxNameW = SIDEBAR_W - rowNameX - 4 - tipW - 2;
                        // 第一行 = 名字，第二行 = 灰色预览。y 一律走共用的 rowNameY / rowPreviewY，
                        // 群聊行调用同一对方法（见 renderGroupRow），三处基线不会再各走一份。
                        g.drawText(textRenderer, ellipsize(name, maxNameW), rowNameX, rowNameY(scrollY, rowH),
                            sidebarTextColor(c().textPrimary(), alpha), false);

                        ChatMessageStore.ChatMessage latest = ChatMessageStore.getLatestWhisperWith(name);
                        if (latest != null) {
                            String preview = ChatMessageStore.singleLine(latest.content().getString());
                            g.drawText(textRenderer, ellipsize(preview, maxNameW), rowNameX,
                                rowPreviewY(scrollY, rowH),
                                sidebarTextColor(c().textMuted(), alpha), false);
                        }

                        // 未读红点：与群聊行调用**同一个方法**（方形贴图 + 竖向脉冲 + 行右侧居中）
                        if (ChatMessageStore.hasUnreadWhisper(name)) {
                            drawRowUnreadTip(g, scrollY, rowH, alpha);
                        }
                    }
                    scrollY += rowH + 2;
                }
                g.disableScissor();
            }
        }

        // 底部状态行：在线人数 / 单人游戏，画在底部输入栏那条带子里（不占列表高度）。
        // 列表的 scissor 停在 sidebarListBottom()（= 原版表达式 msgBottom > 0 ? msgBottom : height - BAR_H，
        // 也就是「加状态行之前」列表停下的那条线），状态行在这条线**下面**的输入栏带子里、
        // 垂直位置等于原版输入框文字所在的那一行（sidebarStatusY() = chatField.getY()）。
        // 所以状态行既不会被 scissor 裁到，也不随玩家列表滚动；玩家列表为空 / 搜索无结果时照常显示。
        // 在线人数取 TAB 列表口径（getPlayerList()，含自己）。
        String statusText;
        if (client.isInSingleplayer()) {
            statusText = "【单人游戏中】";
        } else {
            int online = (client.player != null && client.player.networkHandler != null)
                ? client.player.networkHandler.getPlayerList().size() : 0;
            statusText = "【在线" + online + "人】";
        }
        // 侧边栏有淡入淡出：文字色必须走 alphaBlend 归一化 alpha，
        // 否则 1.21.11 的 drawText 在 alpha==0 时直接不画（裸色值也会丢掉淡入效果）。
        // 水平居中：renderSidebar 是在 g.getMatrices().translate(sidebarOffset, 0) 之后
        // 调用的，所以这里的 x 已经是「侧边栏本地坐标」——不要再加 sidebarOffset，
        // 加了开合/滑入时文字会整体偏出去（淡出态更是直接飞出可视区）。
        // 度量与绘制用同一个 Text 实例，居中基准取扣掉右侧 1px 分隔线后的内容宽度；
        // 再给左边缘留 2px 兜底，避免某些字体下量出来的宽度偏大时文字贴到左边。
        Text statusLabel = Text.literal(statusText);
        int statusW = textRenderer.getWidth(statusLabel);
        int statusX = Math.max(2, (SIDEBAR_W - 1 - statusW) / 2);
        g.drawText(textRenderer, statusLabel, statusX,
            sidebarStatusY(), ChatBubbleTheme.alphaBlend(SIDEBAR_STATUS_COLOR, (int) (255 * alpha)), false);
    }

    /** 侧边栏底部状态行文字的顶部 Y = **原版输入框文字的 y**，不再用 BAR_H/fontHeight 推导。
     *
     *  依据（原版/1.21.11 的 TextFieldWidget 自己的算法，javap -c 可验证）：
     *  {@code updateTextPosition()} 里 {@code textY = getY() + (drawsBackground ? (height - 8) / 2 : 0)}；
     *  本屏的输入框是 {@code setDrawsBackground(false)}（见 rebuildLayout），所以
     *  **输入框文字的画布 y 就恒等于 chatField.getY()**（= ibY + 3，ibY = inputBarY()）。
     *  直接借这个 widget 自己的 y，等于「照抄原版输入框文字画在哪一行」，渲染时两者必然同高；
     *  chatField 还没建好（理论上不该发生）时退回同一个表达式 ibY + 3。 */
    private int sidebarStatusY() {
        int absolute = chatField != null ? chatField.getY() : inputBarY() + 3;
        return absolute - panelTop;
    }

    /** 侧边栏玩家列表**可见区底部**的 Y —— **原版（未加在线人数状态行之前）的表达式，原样恢复**。
     *
     *  唯一依据是 `git show 6c0f130:src/main/java/com/niuqu/chatbubble/ChatBubbleScreen.java`
     *  （6c0f130 = 「加状态行之前」的已提交版本）里 renderSidebar 中的这一行：
     *
     *      {@code int visibleBottom = msgBottom > 0 ? msgBottom : height - BAR_H;}
     *
     *  原版它被用在三处：maxSideScroll 计算、{@code g.enableScissor(0, startY, SIDEBAR_W, visibleBottom)}、
     *  以及行绘制条件 {@code scrollY + itemH > startY && scrollY < visibleBottom}。
     *  这里把同一个表达式收进方法，让 scissor / 点击命中 / 滚动夹紧（sidebarListViewH）
     *  三处继续共用这**一条**值（值必须与原表达式完全相等，不再做任何估算或取 max）。
     *
     *  msgBottom = barTop - 1、barTop = height - BAR_H（见 rebuildLayout），所以正常情况下它等于
     *  height - BAR_H - 1 —— 正好是「加状态行之前」列表停下的那条线：列表底部与底部输入栏
     *  那条带子的上沿齐齐，状态行随后画在这条线**下面的带子里**（见 sidebarStatusY），
     *  既不占列表高度，也不会在列表和状态行之间留出多余空带。 */
    private int sidebarListBottom() {
        int absolute = msgBottom > 0 ? msgBottom : panelTop + panelHeight - BAR_H;
        return absolute - panelTop;
    }

    /** 侧边栏玩家列表可见区高度（底部 = 原版表达式 sidebarListBottom()，再扣掉顶部
     *  搜索框 / 世界频道那一行占掉的高度，与 renderSidebar 里的 visibleBottom 同源）。 */
    private int sidebarListViewH() {
        return Math.max(0, sidebarListBottom() - SIDEBAR_LIST_TOP);
    }

    /** 侧边栏的一行。三种来源：
     *  <ul>
     *   <li>在线玩家行：{@code online=true}、{@code groupId=null}（绿点）；</li>
     *   <li>离线私聊行：只在私聊历史里出现、已经下线（灰点）；</li>
     *   <li>群聊行：{@code groupId != null}，name = 群会话键 {@code "group:<uuid>"}，
     *       显示名在 {@link #displayName}（未命名时是「【群聊】」），行高 {@link #SIDEBAR_GROUP_H}。</li>
     *  </ul>
     *  uuid 只用于取皮肤，可能为 null（离线行找不到记住的 UUID → SkinResolver 回退默认皮肤）。 */
    private static final class SidebarRow {
        final String name;
        final boolean online;
        final UUID uuid;
        final UUID groupId;
        final String displayName;

        SidebarRow(String name, boolean online, UUID uuid) {
            this(name, online, uuid, null, null);
        }

        SidebarRow(String name, boolean online, UUID uuid, UUID groupId, String displayName) {
            this.name = name;
            this.online = online;
            this.uuid = uuid;
            this.groupId = groupId;
            this.displayName = displayName;
        }

        boolean isGroup() {
            return groupId != null;
        }
    }

    /** 行高**按行类型**给：群聊行 28px（{@link #SIDEBAR_GROUP_H}），玩家/私聊行 22px
     *  （{@link #SIDEBAR_ITEM_H}）。
     *  绘制循环、点击命中带、滚动总高（{@link #sidebarRowsHeight}）三处都只认这一个方法，
     *  所以两种行高混排时没有任何一处会按"行数 × 固定行高"去估算（旧实现恒返回 22，
     *  一旦群行改高，滚动上限与命中带就会与画面对不上）。 */
    private static int rowHeight(SidebarRow row) {
        return row.isGroup() ? SIDEBAR_GROUP_H : SIDEBAR_ITEM_H;
    }

    /** 行列表总高（每行后面跟 2px 间隔），绘制/夹紧/命中共用。 */
    private static int sidebarRowsHeight(List<SidebarRow> rows) {
        int h = 0;
        for (SidebarRow r : rows) h += rowHeight(r) + 2;
        return h;
    }

    /** 行内两行文字（名字 + 预览，含行距 {@link #ROW_LINE_GAP}）作为一个整体的高度。
     *  默认字体下 = 2×9 + 2 = 20px，与行高无关，行高只决定上下留白。 */
    private int rowTextBlockH() {
        return textRenderer.fontHeight * 2 + ROW_LINE_GAP;
    }

    /** 侧边栏任一行的**第一行文字（玩家名 / 群名）顶部 y** —— 两行文字作为**一组**在行内垂直居中。
     *
     *  <p>公式（用户第 8 轮定的口径）：{@code rowY + (rowH - (2 * fontHeight + 2)) / 2}。
     *  以前是 {@code rowY + 1}（贴顶部）：群聊行 28px 时两行只占顶部 ~20px，下方留 9px 空白，
     *  用户看到的就是「群名和预览都挤在行顶」。改成居中后：
     *  <ul>
     *   <li>群聊行 rowH = 28 → 文字块 20px → 上边距 4px（名字 y = rowY+4，预览 y = rowY+15）；</li>
     *   <li>私聊行 rowH = 22 → 上边距 1px（名字 y 仍是原来的 rowY+1，预览比旧值低 2px）；</li>
     *   <li>世界频道行同样是 22px 行，走同一个式子，三处基线自然对齐。</li>
     *  </ul>
     *  私聊行与群聊行都只调这一个方法 —— 群名与私聊行名字在同一条基线上，
     *  月亮图标也基于它的返回值定位，一起下移，不会出现「文字沉下去、月亮还在上面」。
     *
     *  <p>行高不变（群行仍 28px、私聊行仍 22px），改动只发生在文字块的起点。
     */
    private int rowNameY(int rowY, int rowH) {
        return rowY + (rowH - rowTextBlockH()) / 2;
    }

    /** 侧边栏行的**第二行文字（灰色预览）顶部 y** = 名字行 + 一行字高 + 行距 {@link #ROW_LINE_GAP}。
     *  私聊行与群聊行共用（群行预览因此与名字一起下移，不再是「名字在顶部、预览紧贴其下」）。 */
    private int rowPreviewY(int rowY, int rowH) {
        return rowNameY(rowY, rowH) + textRenderer.fontHeight + ROW_LINE_GAP;
    }

    /** 侧边栏行的**未读红点**：私聊行与群聊行都调这一个方法，所以形状（private_tip 方形贴图）、
     *  尺寸（{@link #UNREAD_TIP_S}）、水平位置（行右侧 {@code SIDEBAR_W - 16 - 2}）、
     *  行内垂直居中与跳动节奏**必然一致**，不存在第二份实现。
     *
     *  跳动沿用私聊行原来的表达式：{@code tipY = 行内居中 + |sin(now / 300)| × 3}，
     *  与 HUD 聊天图标的未读红点（{@code ChatBubbleHudOverlay.drawScaledTip}）同一条曲线。 */
    private void drawRowUnreadTip(DrawContext g, int rowY, int rowH, float alpha) {
        int tipX = SIDEBAR_W - UNREAD_TIP_S - 2;
        int tipY = rowY + (rowH - UNREAD_TIP_S) / 2
            + (int) (Math.abs(Math.sin(System.currentTimeMillis() / 300.0)) * UNREAD_TIP_PULSE);
        drawTextureIconAlpha(g, iconTex("private_tip"), tipX, tipY, UNREAD_TIP_S, alpha);
    }

    /** 画一行群聊：仿微信会话列表 —— 左侧成员头像（**按人数分支**：1 人 = 单头像、
     *  2~4 人 = 2×2、≥5 人 = 3×3，最多取前 9 个）、右侧两行文字（第一行群名 / 第二行
     *  最后一条消息预览）、未读时右侧红点（开了群免打扰则群名**前面**画一颗紫色月亮，
     *  月亮与红点**可以同时出现**：免打扰只静默横幅/提示音，未读照常计）。
     *  **第 5 轮恢复了最后一条消息预览**（第 4 轮曾一度去掉，用户更正为与私聊行一致）：
     *  预览是灰字、按剩余行宽省略号截断、过窄时直接消失（与私聊行同一套 ellipsize）。
     *
     *  <p>尺寸（B 方案：群行 28px，私聊行仍 22px）：
     *  <ul>
     *   <li>1 人：单头像 20px（帽子层 21px）→ 占 [3,24)；</li>
     *   <li>2~4 人：2×2，单格 11 + 间隙 1 = 23px → 占 [1,25)；</li>
     *   <li>≥5 人：3×3，单格 8 + 间隙 1 = 26px → 占 [0,26)。</li>
     *  </ul>
     *  **群名左缘 = {@link #GROUP_NAME_X} = 30**（第 3 轮微调：原来 25，九宫格右缘离字只有 1~4px，
     *  看起来贴着；现在三个分支与文字之间分别留 6 / 5 / 4px）。私聊/玩家行仍是 25，位置完全没动。
     *
     *  <p>**文字/月亮/红点的垂直位置与私聊行共用同一套表达式**（第 6 轮统一方法，第 8 轮改成居中）：
     *  <ul>
     *   <li>群名 = 第一行 = {@link #rowNameY rowNameY(scrollY, rowH)} —— 两行文字作为**一组**在
     *       28px 行里垂直居中（文字块 2×fontHeight + 2 = 20px，上下各留 4px）；</li>
     *   <li>预览 = 第二行 = {@link #rowPreviewY rowPreviewY(scrollY, rowH)}（群名 y + fontHeight + 2）；</li>
     *   <li>月亮按**第一行文字**垂直居中：{@code rowNameY + (fontHeight - DND_ROW_ICON) / 2}，
     *       与私聊行月亮同一个式子 —— 文字下移，月亮随之一起下移；</li>
     *   <li>未读红点 = {@link #drawRowUnreadTip}（与私聊行同一个方法：方形贴图 + 竖向脉冲 + 行内居中）。</li>
     *  </ul>
     *  行高仍是 28px（两行文字只用 20px，上下各 4px 余量，不会重叠，也不需要加高）；
     *  开了免打扰时群名在 30 的基础上再右移「月亮宽 9 + 间距 2」= 41。
     */
    private void renderGroupRow(DrawContext g, SidebarRow row, int scrollY, int rowH,
                                float alpha, boolean selected) {
        GroupStore.Group group = GroupStore.byId(row.groupId);
        List<GroupStore.Member> avatars = group != null ? group.avatarMembers() : List.of();
        int n = avatars.size();
        if (n == 0) {
            // 成员表还没到（GroupSync 在途）：画默认皮肤占位，避免行内空白
            drawPlayerHead(g, com.niuqu.chatbubble.render.SkinResolver.getSkin(null, null),
                GRID_SINGLE_X, scrollY + (rowH - GRID_CELL_SINGLE) / 2,
                GRID_CELL_SINGLE, GRID_CELL_SINGLE + 2, alpha);
        } else if (n == 1) {
            // 1 人：单头像 20px（帽子层 22px，四周各 1px 描边），与私聊头像同一条中线
            GroupStore.Member m = avatars.get(0);
            Identifier skin = com.niuqu.chatbubble.render.SkinResolver.getSkin(m.uuid(), m.name());
            drawPlayerHead(g, skin, GRID_SINGLE_X, scrollY + (rowH - GRID_CELL_SINGLE) / 2,
                GRID_CELL_SINGLE, GRID_CELL_SINGLE + 2, alpha);
        } else if (n <= 4) {
            // 2~4 人：2×2，单格 11 + 间隙 1 = 23px（帽子层 12px 与间隙同宽，格子之间刚好贴齐）
            int total = GRID_CELL_2X2 * 2 + GRID_GAP;
            int gx = GRID_2X2_X;
            int gy = scrollY + (rowH - total) / 2;
            for (int i = 0; i < n && i < 4; i++) {
                GroupStore.Member m = avatars.get(i);
                int cx = gx + (i % 2) * (GRID_CELL_2X2 + GRID_GAP);
                int cy = gy + (i / 2) * (GRID_CELL_2X2 + GRID_GAP);
                Identifier skin = com.niuqu.chatbubble.render.SkinResolver.getSkin(m.uuid(), m.name());
                drawPlayerHead(g, skin, cx, cy, GRID_CELL_2X2, GRID_CELL_2X2 + 1, alpha);
            }
        } else {
            // ≥5 人：3×3，最多 9 个（单格 8 + 间隙 1 = 26px；帽子层不再 +1，
            // 否则每格外扩 1px 会把整块撑到 27px、压到群名）
            int total = GRID_CELL * 3 + GRID_GAP * 2;
            int gx = GRID_3X3_X;
            int gy = scrollY + (rowH - total) / 2;
            for (int i = 0; i < n && i < 9; i++) {
                GroupStore.Member m = avatars.get(i);
                int cx = gx + (i % 3) * (GRID_CELL + GRID_GAP);
                int cy = gy + (i / 3) * (GRID_CELL + GRID_GAP);
                Identifier skin = com.niuqu.chatbubble.render.SkinResolver.getSkin(m.uuid(), m.name());
                drawPlayerHead(g, skin, cx, cy, GRID_CELL, GRID_CELL, alpha);
            }
        }

        String key = row.name;
        boolean dnd = GroupStore.isDnd(row.groupId);
        // 未读红点**不再看免打扰**：DND 只静默横幅/提示音（GroupStore.receiveMessage），
        // 未读照常记录（ChatMessageStore.addGroupMessage），所以 DND 群有新消息时红点照常亮
        // —— 与私聊 DND 完全一致（那边 markWhisperUnread 也从不受 isWhisperDnd 影响）。
        boolean unread = ChatMessageStore.hasUnreadWhisper(key);
        // 红点占的宽度：与私聊行同一个常量 UNREAD_TIP_S（原来群行是 6px 圆角方块，现在共用 16px 方形贴图）
        int tipW = unread ? UNREAD_TIP_S : 0;
        // 群名左缘 = 30（第 3 轮：从 25 右移 5px，让开九宫格/单头像；私聊行仍是 25，不动）。
        // 开了免打扰时群名再右移「月亮宽 9 + 间距 2」= 41，与私聊行的 22+9+2=33 同一套算法。
        int textX = dnd ? GROUP_NAME_X + DND_ROW_ICON + DND_ROW_ICON_GAP : GROUP_NAME_X;
        int maxTextW = SIDEBAR_W - textX - 4 - tipW;
        String title = row.displayName != null ? row.displayName
            : Text.translatable("e33chat.group.default_name").getString();
        // 两行文字 = 第一行群名 + 第二行灰色预览，y **直接复用私聊行那一对方法**
        // （rowNameY / rowPreviewY）：两行作为一个文字块在 28px 行里垂直居中（上边距 4px），
        // 群名与私聊行名字仍在同一条基线上，预览落在第二行。
        // 预览为空（只有系统提示 / 还没消息）时第二行不画，群名仍停在文字块第一行（与私聊行一致）。
        ChatMessageStore.ChatMessage latest = latestGroupMessage(row.groupId);
        String preview = latest != null ? previewLine(latest.content()) : "";
        int textY = rowNameY(scrollY, rowH);
        g.drawText(textRenderer, ellipsize(title, maxTextW), textX, textY,
            ChatBubbleTheme.alphaBlend(c().textPrimary(), (int) (255 * alpha)), false);
        if (!preview.isEmpty()) {
            // 灰字（textMuted，与私聊行预览同色），按行宽省略号截断；alpha 走 alphaBlend
            // 归一化 —— 侧边栏淡入淡出时两行文字一起淡，不会出现"名字淡没了、预览还亮着"。
            g.drawText(textRenderer, ellipsize(preview, maxTextW), textX,
                rowPreviewY(scrollY, rowH),
                ChatBubbleTheme.alphaBlend(c().textMuted(), (int) (255 * alpha)), false);
        }
        if (dnd) {
            // 免打扰的视觉状态：群名**前面**一颗紫月亮（与标题栏月亮按钮同一张白色剪影贴图、
            // 与私聊行同一个 DND_ROW_ICON 尺寸），按**第一行文字**垂直居中 ——
            // 与私聊行同一个式子（textY + (fontHeight - 9) / 2，textY = rowNameY(...)）。
            // 月亮与红点不再互斥：DND 群有新消息时两者同时出现。
            int iconY = textY + (textRenderer.fontHeight - DND_ROW_ICON) / 2;
            drawDndRowIcon(g, GROUP_NAME_X, iconY, alpha);
        }
        if (unread) {
            // 与私聊行**同一个方法**：方形贴图、16px、行右侧竖向居中、|sin| 竖向脉冲，
            // 形状/大小/节奏/位置完全一致（不再画 6px 圆角方块）。
            drawRowUnreadTip(g, scrollY, rowH, alpha);
        }
    }

    /** 名字归一化键：去掉 § 颜色码、去首尾空白、全小写。
     *  在线行用 profile 名、离线行用私聊历史里存的对象名，两者可能只差大小写或带色码；
     *  判重必须归一后再比，否则同一个玩家会占两行。
     *  实现只有一份：{@link ChatBubbleClientSetup#normalizePlayerName(String)}（私聊「服务器
     *  没装 E33Chat」提示的去重表也用同一个键，两边不能各写一套）。 */
    private static String sidebarNameKey(String name) {
        return ChatBubbleClientSetup.normalizePlayerName(name);
    }

    /** 私聊历史里出现过的对话对象名（按首次出现顺序去重；含已下线 / 已退出服务器的人）。
     *  **每帧只读缓存**：遍历全量消息只发生在「消息列表变了」之后的第一帧。
     *  数据来源就是 store 的 messages 里的 whisper + whisperPartner —— 与
     *  getLatestWhisperWith / hasUnreadWhisper 用的是同一个字段，所以离线行点进去照样能看历史。 */
    private List<String> whisperPartnerNames() {
        List<ChatMessageStore.ChatMessage> msgs = ChatMessageStore.getMessages();
        int size = msgs.size();
        int tail = size == 0 ? 0 : System.identityHashCode(msgs.get(size - 1));
        if (size == whisperPartnerCacheSize && tail == whisperPartnerCacheTail)
            return whisperPartnerCache;
        java.util.LinkedHashSet<String> names = new java.util.LinkedHashSet<>();
        for (ChatMessageStore.ChatMessage msg : msgs) {
            if (msg == null || !msg.whisper()) continue;
            String partner = msg.whisperPartner();
            if (partner != null && !partner.isBlank() && !ChatMessageStore.isGroupPartner(partner)) {
                names.add(partner);
            }
        }
        whisperPartnerCache = List.copyOf(names);
        whisperPartnerCacheSize = size;
        whisperPartnerCacheTail = tail;
        return whisperPartnerCache;
    }

    /** 某个群会话的**最后一条消息**（侧边栏群行预览用；系统提示不算）。
     *
     *  <p>实现是 {@link ChatMessageStore#getLatestGroupMessage} 的**带缓存版本**：那个方法每次
     *  都要从尾往前扫全量消息（最多 1 万条），而群行是每帧都画的，群一多就是 O(群数 × 消息数)/帧。
     *  这里改成「消息列表一变才重建整张 Map」的套路，与 {@link #whisperPartnerNames()} 同一套
     *  指纹（条数 + 末条消息对象身份，后者防 clear → loadMessages 把条数凑回原值），重建时
     *  一次 O(n) 反向扫描即可拿到**每个群各自的最新一条**，之后每帧只查 Map。
     *  null groupId / 该群还没有消息 → null。 */
    private ChatMessageStore.ChatMessage latestGroupMessage(UUID groupId) {
        if (groupId == null) return null;
        List<ChatMessageStore.ChatMessage> msgs = ChatMessageStore.getMessages();
        int size = msgs.size();
        int tail = size == 0 ? 0 : System.identityHashCode(msgs.get(size - 1));
        if (size != latestGroupCacheSize || tail != latestGroupCacheTail) {
            java.util.HashMap<String, ChatMessageStore.ChatMessage> map = new java.util.HashMap<>();
            for (int i = msgs.size() - 1; i >= 0; i--) {
                ChatMessageStore.ChatMessage m = msgs.get(i);
                if (m == null || m.isSystem() || !m.whisper()) continue;
                String key = m.whisperPartner();
                if (key == null || !ChatMessageStore.isGroupPartner(key)) continue;
                if (!map.containsKey(key)) map.put(key, m);   // 反向扫描：先到 = 最新
            }
            latestGroupCache = map;
            latestGroupCacheSize = size;
            latestGroupCacheTail = tail;
        }
        return latestGroupCache.get(ChatMessageStore.groupPartnerKey(groupId));
    }

    /** 会话行预览文本：压成单行、去掉 § 颜色码、合并多余空白（第 5 轮群行预览用）。
     *  与气泡正文不同，预览只占一行且必须干净 —— 群消息正文可能带插件塞进来的 § 码 /
     *  连续空格 / 换行（服务端只转发明文，不做解释），直接画会出现奇怪的空白段。 */
    private static String previewLine(Text content) {
        if (content == null) return "";
        String s = ChatMessageStore.singleLine(content.getString());
        if (s.indexOf('§') >= 0) s = s.replaceAll("§.", "");
        return s.replaceAll("\\s+", " ").trim();
    }

    /** 侧边栏玩家行的唯一数据源（绘制 / 点击命中 / 滚动夹紧共用）。
     *
     *  1) 在线：client.player.networkHandler.getPlayerList()（与 TAB 列表同一份数据，只含在线玩家），
     *     保持它原来的顺序，排在最前。
     *  2) 离线：whisperPartnerNames()（私聊历史里出现过的对话对象）。它按「消息条数 +
     *     末条消息对象身份」做版本指纹懒重建，每帧只读缓存，不会遍历最多 10000 条全量消息。
     *     这些行接在在线行之后，按名字排序
     *     （String::compareToIgnoreCase，简单稳定：同一批人每次都得到同一顺序）。
     *  3) 判重：sidebarNameKey（去 § 色码 + 小写）。同一玩家既在线又有私聊历史时只保留在线那一行。
     *  搜索过滤与隐藏规则对两类行一视同仁（与改动前一致）。 */
    private List<SidebarRow> sidebarRows() {
        List<SidebarRow> rows = new ArrayList<>();
        if (client == null || client.player == null) return rows;
        String selfName = client.player.getName().getString();
        String selfKey = sidebarNameKey(selfName);
        String filter = sidebarSearchBox != null ? sidebarSearchBox.getText().toLowerCase().trim() : "";
        java.util.Set<String> seen = new java.util.HashSet<>();

        // 1) 群聊会话：排在「世界频道」之后、玩家之前（仿微信：会话列表在上、联系人往下）。
        //    搜索框对群名同样生效；关掉群聊开关时整段跳过。
        if (ChatBubbleClientSetup.config().groupChatEnabledResolved()) {
            for (GroupStore.Group group : GroupStore.groups()) {
                String display = group.displayName();
                if (!filter.isEmpty() && !display.toLowerCase().contains(filter)) continue;
                rows.add(new SidebarRow(ChatMessageStore.groupPartnerKey(group.id()),
                    true, null, group.id(), display));
            }
        }

        if (client.player.networkHandler != null) {
            for (var info : client.player.networkHandler.getPlayerList()) {
                String name = info.getProfile().name();
                if (name == null || name.equals(selfName)) continue;
                if (!filter.isEmpty() && !name.toLowerCase().contains(filter)) continue;
                if (ChatBubbleClientSetup.config().isSidebarHidden(name)) continue;
                if (!seen.add(sidebarNameKey(name))) continue;
                rows.add(new SidebarRow(name, true, info.getProfile().id()));
            }
        }

        List<String> offline = new ArrayList<>();
        for (String name : whisperPartnerNames()) {
            if (name == null || name.isBlank()) continue;
            String key = sidebarNameKey(name);
            if (key.isEmpty() || key.equals(selfKey)) continue;
            if (!filter.isEmpty() && !name.toLowerCase().contains(filter)) continue;
            if (ChatBubbleClientSetup.config().isSidebarHidden(name)) continue;
            if (!seen.add(key)) continue;
            offline.add(name);
        }
        offline.sort(String::compareToIgnoreCase);
        for (String name : offline) rows.add(new SidebarRow(name, false, ChatMessageStore.findSeenUuid(name)));
        return rows;
    }

    /** 把侧边栏滚动偏移夹进 [0, 当前上限]（行数由调用方给出，避免同一帧重复建行列表）。
     *  列表是每帧按在线玩家 / 私聊历史 / 搜索词 / 隐藏规则重建的，行数随时可能变少（有人下线、
     *  过滤词变化、切换会话时清空搜索框、隐藏规则变更）。offset 一旦停在越界值，首行就会被
     *  画到可见区上方并被 scissor 裁掉半截，看起来像"列表自己滚到了中间"。因此凡是
     *  可能改变行数的地方都夹一次，不只依赖 render 里的那一处。 */
    private void clampSidebarScroll(int rows) {
        int totalH = rows * (SIDEBAR_ITEM_H + 2);
        sidebarMaxScroll = Math.max(0, totalH - sidebarListViewH());
        if (sidebarScrollOffset < 0) sidebarScrollOffset = 0;
        if (sidebarScrollOffset > sidebarMaxScroll) sidebarScrollOffset = sidebarMaxScroll;
    }

    /** 按真实行列表夹紧（群聊行 28px、玩家行 22px，不能再用「行数 × 固定行高」估）。 */
    private void clampSidebarScroll(List<SidebarRow> rows) {
        int totalH = sidebarRowsHeight(rows);
        sidebarMaxScroll = Math.max(0, totalH - sidebarListViewH());
        if (sidebarScrollOffset < 0) sidebarScrollOffset = 0;
        if (sidebarScrollOffset > sidebarMaxScroll) sidebarScrollOffset = sidebarMaxScroll;
    }

    /** 自己数一遍行数再夹 —— 给「不在 render 里、手上没有行列表」的调用点用。 */
    private void clampSidebarScroll() {
        clampSidebarScroll(sidebarRows());
    }

    /** 按像素宽度截断并补 "..."（项目里原有 trimToWidth + "..." 写法抽成一处）。
     *  放得下就原样返回（不无脑加省略号）；连 "..." 都放不下时只做硬截断。 */
    private String ellipsize(String text, int maxWidth) {
        if (text == null || text.isEmpty()) return "";
        if (maxWidth <= 0) return "";
        int ellipsisW = textRenderer.getWidth("...");
        if (maxWidth <= ellipsisW) return textRenderer.trimToWidth(text, maxWidth);
        String trimmed = textRenderer.trimToWidth(text, maxWidth - ellipsisW);
        return trimmed.equals(text) ? text : trimmed + "...";
    }

    private void insertMention(String name) {
        String text = chatField.getText();
        int atIdx = text.lastIndexOf('@');
        chatField.setText(text.substring(0, atIdx) + "@" + name + " ");
        chatField.setCursorToEnd(false);
        showMentions = false;
        mentionNavigated = false;
    }

    private void onInputEdited(String text) {
        if (pastedEmoteCode != null && (text == null || !text.contains("[表情]"))) pastedEmoteCode = null;
        // 动作前缀是输入框文本的一部分：玩家退格/选中删除把开头 `【…】` 删掉，就等于
        // 取消这次动作（否则发送时还会按状态把它当动作，但文本里已经没有前缀了）。
        // 这里不碰文本（前缀已经不在），所以不会回调死循环。
        if (pendingAction != null && actionPrefixLength(text) == 0) {
            ChatMessageStore.debugLog("[e33chat] action prefix deleted | now plain chat");
            clearPendingAction();
        }
        // ModernUI hooks vanilla ChatScreen.onEdited; E33Chat installs its own
        // responder, so mirror the shortcode transformation here when ModernUI
        // is installed and has the feature enabled.
        if (!emojiReplacing && ModernUIEmojiCompat.isEnabled() && !text.startsWith("/")) {
            emojiReplacing = true;
            try {
                if (ModernUIEmojiCompat.replaceIn(chatField)) {
                    return; // reentrant onInputEdited already did post-processing
                }
            } finally {
                emojiReplacing = false;
            }
        }
        showMentions = false;
        mentionNavigated = false;
        int atIdx = text.lastIndexOf('@');
        // Commands use vanilla selectors (@s/@p/...) instead of player names:
        // do not offer player-name completion inside a command.
        if (atIdx >= 0 && !text.startsWith("/") && client.player != null && client.player.networkHandler != null) {
            String after = text.substring(atIdx + 1);
            if (!after.contains(" ")) {
                mentionFilter = after.toLowerCase();
                mentionCandidates.clear();
                for (var info : client.player.networkHandler.getPlayerList()) {
                    String name = info.getProfile().name();
                    if (name.toLowerCase().contains(mentionFilter))
                        mentionCandidates.add(name);
                }
                mentionCandidates.sort(String::compareToIgnoreCase);
                mentionIdx = 0;
                showMentions = !mentionCandidates.isEmpty();
            }
        }
        if (commandSuggestions != null) {
            commandSuggestions.refresh();
        }
        // IMBlocker listens to vanilla ChatScreen.onChatFieldUpdate, which we
        // bypass; mirror its command-detection hook so the IME still switches
        // to English while typing a command. No-op when IMBlocker is absent.
        IMBlockerCompat.setCommandMode(chatField, text.startsWith("/"));
    }

    private void onSearchEdited(String text) {
        searchMatches.clear();
        searchMatchIdx = -1;
        searchHighlightIndex = -1;
        if (text.isEmpty()) return;
        String lower = text.toLowerCase();
        var msgs = ChatMessageStore.getMessages();
        for (int i = 0; i < msgs.size(); i++) {
            var msg = msgs.get(i);
            if (msg == null) continue;
            if (msg.content().getString().toLowerCase().contains(lower)
                || (msg.senderName() != null && msg.senderName().getString().toLowerCase().contains(lower)))
                searchMatches.add(i);
        }
        if (!searchMatches.isEmpty()) {
            searchMatchIdx = 0;
            searchHighlightIndex = searchMatches.get(0);
            jumpToMessage(searchHighlightIndex);
        }
    }

    @Override
    public void tick() {
        if (emojiPanel.visible && emojiPanel.tab == 2 && ++emoteFolderRefreshTicks >= 20) {
            emoteFolderRefreshTicks = 0;
            EmoteStore.refresh();
        }
        tickInputDragScroll();
        if (copyToastTicks > 0) copyToastTicks--;
        if (saveToastTicks > 0) saveToastTicks--;
        if (uploadToastTicks > 0) uploadToastTicks--;
        finishGroupModalClose();
        finishPopupClose(inputEditorCloseStart, () -> {
            inputEditorCloseStart = 0;
            inputEditorOpen = false;
        });
        finishPopupClose(settingsCloseStart, () -> { settingsCloseStart = 0; settingsMenu.visible = false; });
        finishPopupClose(emojiCloseStart, () -> { emojiCloseStart = 0; emojiPanel.visible = false; });
        finishPopupClose(quickCloseStart, () -> {
            quickCloseStart = 0;
            quickChatPanel.visible = false;
            quickChatInput.setVisible(false);
        });
        finishPopupClose(searchCloseStart, () -> {
            searchCloseStart = 0;
            searchPanel.visible = false;
            searchInput.setVisible(false);
        });
        // 动作菜单 / 自定义词条卡片：与其它弹层同一套 150ms 关闭动画
        finishPopupClose(actionMenuCloseStart, () -> {
            actionMenuCloseStart = 0;
            actionMenu.visible = false;
        });
        finishPopupClose(actionCustomCloseStart, () -> {
            actionCustomCloseStart = 0;
            actionCustom.visible = false;
            if (actionCustomInput != null) actionCustomInput.setVisible(false);
        });
        if (closing && Util.getMeasuringTimeMs() - animStart >= ANIM_MS)
            client.setScreen(null);
    }

    @Override
    public void renderBackground(DrawContext g, int mouseX, int mouseY, float delta) {
        // no-op: disable vanilla blur
    }

    private boolean isSpatialMode() {
        if (spatialModeCached) return true;
        spatialModeCached = SpatialGuiCompat.isSpatialScreen(this);
        return spatialModeCached;
    }

    /** Spatial 模式查看器按原始窗口鼠标坐标交互，不经过 3D 平面的坐标映射。 */
    private int rawMouseX() {
        var mc = MinecraftClient.getInstance();
        return (int) (mc.mouse.getX() * (double) width
            / Math.max(1, mc.getWindow().getWidth()));
    }

    private int rawMouseY() {
        var mc = MinecraftClient.getInstance();
        return (int) (mc.mouse.getY() * (double) height
            / Math.max(1, mc.getWindow().getHeight()));
    }

    private Click rawViewerClick(Click source) {
        return new Click(rawMouseX(), rawMouseY(), source.buttonInfo());
    }

    public boolean isImageViewerVisible() {
        return spatialViewerOverlay && imageViewer.visible;
    }

    /** 由 HUD 在 3D 平面之后调用：保持查看器为普通全屏叠层。 */
    public void renderSpatialImageViewer(DrawContext g) {
        imageViewer.render(g, textRenderer, rawMouseX(), rawMouseY(), width, height, c());
        if (!imageViewer.visible) spatialViewerOverlay = false;
    }

    /** 供 HUD/屏幕叠层判断：Spatial 捕获本屏时，通知横幅必须画进屏幕纹理。 */
    public boolean isSpatialRendering() {
        return isSpatialMode();
    }

    /** HUD 横幅按 Spatial 面板实际宽度等比缩放；普通模式为 1。 */
    public float bannerLayoutScale() {
        if (!isSpatialMode()) return 1f;
        // The banner's authored geometry is based on the normal 280px Spatial
        // panel. Use the live clamped panelW, not the raw config width: narrow
        // windows, sidebar animation and resize can all change the real bounds.
        return Math.max(0.35f, Math.min(1.25f, panelW / 280f));
    }

    /** Actual center of the rendered chat panel, including Spatial sidebar offset. */
    public float bannerLayoutCenterX() {
        if (!isSpatialMode()) return width / 2f;
        return panelX + panelW / 2f;
    }

    /** Spatial GUI 3D 模式：面板横坐标随侧边栏宽度整体居中。 */
    private int spatialSidebarVisibleWidth() {
        // Spatial 模式下侧栏宽度随动画连续变化：面板与消息区向右滑，
        // 侧栏同时向左滑出，二者都不再瞬间重排，避免开关时闪跳。
        float progress = (sidebarOpen || sidebarAnimating) ? getSidebarAnimProgress() : 0f;
        return Math.round(SIDEBAR_W * MathHelper.clamp(progress, 0f, 1f));
    }

    /** 面板/侧边栏整体最左侧；非 Spatial 模式保持原来的 x=0 贴左布局。 */
    private int sidebarBaseX() {
        if (!isSpatialMode()) return 0;
        // 与 applySpatialPanelX 使用同一 visible 宽度：面板右移多少，
        // 侧栏基座就左移多少，保证整体连续居中。
        int visible = spatialSidebarVisibleWidth();
        return Math.max(0, (width - panelW - visible) / 2);
    }

    /** Spatial 3D 模式使用配置里的固定面板尺寸（逻辑像素，默认 280×240）。 */
    private void applySpatialPanelBounds() {
        if (!isSpatialMode()) {
            panelTop = 0;
            panelHeight = height;
            return;
        }
        panelHeight = Math.max(80, Math.min(SpatialPanelConfig.height(), height));
        panelTop = Math.max(0, (height - panelHeight) / 2);
        applySpatialPanelWidth();
    }

    private void applySpatialPanelWidth() {
        if (!isSpatialMode()) return;
        panelW = Math.max(80, Math.min(SpatialPanelConfig.width(), width));
    }

    private void applySpatialPanelX() {
        if (!isSpatialMode()) return;
        int visible = spatialSidebarVisibleWidth();
        int base = Math.max(0, (width - panelW - visible) / 2);
        panelX = base + visible;
    }

    private float getAnimProgress() {
        // Spatial GUI already plays the plane's open/close animation; disabling
        // the horizontal E33Chat slide avoids a second, conflicting motion.
        if (isSpatialMode()) return 1.0f;
        if (!ChatBubbleClientSetup.config().animationEnabled()) return 1.0f;
        AnimationStyle style = AnimationStyle.parse(ChatBubbleClientSetup.config().panelAnimStyle());
        if (style == AnimationStyle.NONE) return 1.0f;
        long elapsed = Util.getMeasuringTimeMs() - animStart;
        float t = MathHelper.clamp((float) elapsed / ANIM_MS, 0f, 1f);
        if (closing) return 1.0f - (t * t);
        return Animation.styleCurve(style, t);
    }

    // 上下栏背景透明度：跟面板开合动画同步（150ms），但用线性曲线—  // easeOutCubic  ?75ms 就到 87% 不透明，观 ?瞬间出现 ?.3.13 用户反馈）
private float getBarAlpha() {
        if (!ChatBubbleClientSetup.config().animationEnabled()) return 1.0f;
        AnimationStyle style = AnimationStyle.parse(ChatBubbleClientSetup.config().panelAnimStyle());
        if (style == AnimationStyle.NONE) return 1.0f;
        long elapsed = Util.getMeasuringTimeMs() - animStart;
        float t = MathHelper.clamp((float) elapsed / ANIM_MS, 0f, 1f);
        if (closing) return 1.0f - t;
        return t;
    }

    // Popup open animation (opening only  ?closing stays instant). The panel
    // renders itself with the given alpha (per-element fade); ZOOM additionally
    // scales it in around the screen center with overshoot.
    // Popup open/close animation (D07-6: closing is no longer instant).
    // Open: 200ms style curve (ease-out); close: 150ms ease-in fade + style displacement.
    private void renderPopupWithAnim(DrawContext g, long openStartMs, long closeStartMs,
                                     java.util.function.Function<Float, Runnable> renderer) {
        AnimationStyle style = AnimationStyle.parse(ChatBubbleClientSetup.config().popupAnimStyle());
        float alpha = 1f;
        float t = 1f;
        if (closeStartMs > 0) {
            // Closing: ease-in fade-out (07 §2.6: exit 150ms ease-in)
            float tc = MathHelper.clamp((float) (Util.getMeasuringTimeMs() - closeStartMs) / UiTokens.POPUP_CLOSE_MS, 0f, 1f);
            float a = (1f - tc) * (1f - tc);
            Runnable render = renderer.apply(a);
            if (style == AnimationStyle.ZOOM) {
                g.getMatrices().pushMatrix();
                float s = 0.85f + 0.15f * a;
                g.getMatrices().translate(width / 2f, height / 2f);
                g.getMatrices().scale(s, s);
                g.getMatrices().translate(-width / 2f, -height / 2f);
                render.run();
                g.getMatrices().popMatrix();
            } else if (style == AnimationStyle.SLIDE) {
                // 与打开同向位移：打开从下往上滑入，关闭向下滑出
                g.getMatrices().pushMatrix();
                g.getMatrices().translate(0, (1f - a) * 10f);
                render.run();
                g.getMatrices().popMatrix();
            } else {
                render.run();
            }
            return;
        }
        if (ChatBubbleClientSetup.config().animationEnabled() && style != AnimationStyle.NONE) {
            t = MathHelper.clamp((float) (Util.getMeasuringTimeMs() - openStartMs) / UiTokens.POPUP_OPEN_MS, 0f, 1f);
            alpha = Animation.styleCurve(style, t);
        }
        Runnable render = renderer.apply(alpha);
        if (t >= 1f || style == AnimationStyle.NONE) { render.run(); return; }
        if (style == AnimationStyle.ZOOM) {
            g.getMatrices().pushMatrix();
            float s = 0.85f + 0.15f * Animation.easeOutBack(alpha);
            g.getMatrices().translate(width / 2f, height / 2f);
            g.getMatrices().scale(s, s);
            g.getMatrices().translate(-width / 2f, -height / 2f);
            render.run();
            g.getMatrices().popMatrix();
        } else if (style == AnimationStyle.SLIDE) {
            // SLIDE: rise up from below while fading in
            g.getMatrices().pushMatrix();
            g.getMatrices().translate(0, (1f - alpha) * 10f);
            render.run();
            g.getMatrices().popMatrix();
        } else {
            render.run();
        }
    }

    /** 开始弹层关闭动画（D07-6）：动画 ?风格 NONE 时立即隐藏，否则 150ms 后由 tick 隐藏 ?*/
    private void beginPopupClose(java.util.function.LongConsumer setCloseStart, Runnable hide) {
        if (!ChatBubbleClientSetup.config().animationEnabled()
                || AnimationStyle.parse(ChatBubbleClientSetup.config().popupAnimStyle()) == AnimationStyle.NONE) {
            setCloseStart.accept(0);
            hide.run();
            return;
        }
        setCloseStart.accept(Util.getMeasuringTimeMs());
    }

    /** tick 调用：关闭动画到期后真正隐藏（D07-6） ?*/
    private void finishPopupClose(long closeStart, Runnable hide) {
        if (closeStart > 0 && Util.getMeasuringTimeMs() - closeStart >= UiTokens.POPUP_CLOSE_MS) {
            hide.run();
        }
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        if (imageViewer.visible) {
            imageViewer.keyPressed(input.key());
            return true;
        }
        // 群聊模态层优先：键盘（含 ESC = 只关模态、不关聊天面板 / 回车提交）全部先给它。
        // 模态打开时不希望聊天输入框、@ 补全、命令补全、侧边栏搜索框收到任何按键。
        if (activeGroupModal != null) {
            activeGroupModal.ensureLayout();
            if (activeGroupModal.keyPressed(input)) return true;
        }
        if (inputEditorOpen) return handleInputEditorKey(input);
        int keyCode = input.key();
        int scanCode = input.scancode();
        int modifiers = input.modifiers();
        // 「自定义」词条卡片是模态小面板：Esc = 取消、回车 = 确定，其余按键交给卡片里的输入框
        // （卡片打开时不允许按键漏到聊天输入框 —— 否则回车会把「刚打的词」当正文发出去）。
        if (actionCustom.visible) {
            if (keyCode == 256) { closeActionCustom(); return true; }
            if (keyCode == 257 || keyCode == 335) { confirmActionCustom(); return true; }
            if (actionCustomInput != null && actionCustomInput.keyPressed(input)) return true;
            return true;
        }
        // 动作菜单只负责选词：Esc 收起（其余按键不拦截，玩家可以直接继续打字）。
        if (actionMenu.visible && keyCode == 256) { closeActionMenu(); return true; }
        // Ctrl+C with a message-text selection copies the selected runs (one per
        // selected span, joined with '\n') and reuses the existing "copied" toast.
        // 输入框自己有选区时让给输入框（复制输入框内选中的文本），否则复制消息选区。
        // 原判断是「输入框没聚焦」，可本屏 init 里就 setFocused(chatField)，于是选中消息
        // 文本后 Ctrl+C 会被输入框那边吃掉 —— 系统消息没有气泡、只能靠选区复制，表现就是
        // "能选中（有高亮）但复制不出来"。改成只看输入框有没有可复制的选区，
        // 输入框里真的选中了文字时仍然优先复制输入框，原有行为不变。
        boolean fieldCopiesFirst = chatField.isFocused() && !chatField.getSelectedText().isEmpty();
        if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_C && (modifiers & 0x2) != 0
                && !fieldCopiesFirst && textSelection.hasSelection()) {
            String copied = textSelection.copyText(textSpans);
            if (copied.isEmpty()) {
                // 兜底：选区没有落进任何 span（例如某条消息的行没注册 span）时，
                // 复制选区起点那条消息的完整正文 —— 至少不会出现「明明选中了却什么都没复制」。
                ChatMessageStore.ChatMessage anchor = ChatMessageStore.getMessageAt(textSelection.anchorMessage());
                if (anchor != null && anchor.content() != null) copied = anchor.content().getString();
            }
            if (!copied.isEmpty()) {
                client.keyboard.setClipboard(copied);
                copyToastTicks = 30;
            }
            final String copyResult = copied;
            ChatMessageStore.debugLog(() -> "[e33chat] COPY | spans=" + textSpans.size()
                + " | chars=" + copyResult.length() + " | fieldFocused=" + chatField.isFocused());
            return true;
        }
        // Ctrl+V with an image in the clipboard uploads it and inserts the code;
        // on the custom-emote tab it adds the image to the emote pack instead.
        if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_V && (modifiers & 0x2) != 0) {
            if (pasteEmotePlaceholderFromClipboard()) return true;
            if (pasteImageCodesFromClipboard()) return true;
            if (emojiPanel.visible && emojiPanel.tab == 2) {
                addClipboardEmote();
            } else {
                startUploadFromClipboard();
            }
        }
        // [表情] 是粘贴表情生成的占位符：退格/Delete 一次删掉整个占位，而不是逐字删。
        if (chatField.isFocused() && chatField.getSelectedText().isEmpty()
            && deleteEmotePlaceholderToken(keyCode)) return true;
        if (settingsMenu.visible && keyCode == 256) {
            beginPopupClose(s -> settingsCloseStart = s, () -> settingsMenu.visible = false);
            return true;
        }
        if (emojiPanel.visible && keyCode == 256) {
            beginPopupClose(s -> emojiCloseStart = s, () -> emojiPanel.visible = false);
            return true;
        }
        if (quickChatPanel.visible && keyCode == 256) {
            beginPopupClose(s -> quickCloseStart = s, () -> {
                quickChatPanel.visible = false;
                quickChatInput.setVisible(false);
            });
            setFocused(chatField);
            return true;
        }
        if (searchPanel.visible && keyCode == 256) { closeSearchPanel(); return true; }

        if (searchPanel.visible && !searchMatches.isEmpty()) {
            if (keyCode == 265) {
                searchMatchIdx = searchMatchIdx > 0 ? searchMatchIdx - 1 : searchMatches.size() - 1;
                searchHighlightIndex = searchMatches.get(searchMatchIdx);
                jumpToMessage(searchHighlightIndex); return true;
            }
            if (keyCode == 264) {
                searchMatchIdx = searchMatchIdx < searchMatches.size() - 1 ? searchMatchIdx + 1 : 0;
                searchHighlightIndex = searchMatches.get(searchMatchIdx);
                jumpToMessage(searchHighlightIndex); return true;
            }
            if (keyCode == 257 || keyCode == 335) { closeSearchPanel(); return true; }
        }

        if (sidebarSearchBox.isFocused()) {
            if (keyCode == 256 || keyCode == 257 || keyCode == 335) {
                sidebarSearchBox.setFocused(false); setFocused(chatField); return true;
            }
        }

        if (showMentions) {
            if (keyCode == 258) { insertMention(mentionCandidates.get(mentionIdx)); return true; }
            if (keyCode == 256) { showMentions = false; mentionNavigated = false; return true; }
            if (keyCode == 265) { mentionIdx = mentionIdx > 0 ? mentionIdx - 1 : mentionCandidates.size() - 1; mentionNavigated = true; return true; }
            if (keyCode == 264) { mentionIdx = mentionIdx < mentionCandidates.size() - 1 ? mentionIdx + 1 : 0; mentionNavigated = true; return true; }
            if (keyCode == 257 || keyCode == 335) {
                // Only apply the highlighted candidate when the player actually
                // navigated it (arrow keys); otherwise Enter just sends the text.
                if (mentionNavigated) { insertMention(mentionCandidates.get(mentionIdx)); return true; }
            }
        }

        if (commandSuggestions != null && commandSuggestions.keyPressed(input))
            return true;
        if (keyCode == 256) { onClose(); return true; }
        if (quickChatInput.isFocused() && (keyCode == 257 || keyCode == 335)) {
            String text = quickChatInput.getText().trim();
            if (!text.isEmpty()) {
                var phrases = new ArrayList<>(ChatBubbleClientSetup.config().quickChatPhrases());
                phrases.add(text);
                ChatBubbleClientSetup.saveConfig(ChatBubbleClientSetup.config().withQuickChatPhrases(phrases));
                quickChatInput.setText("");
            }
            return true;
        }
        if (keyCode == 257 || keyCode == 335) {
            sendMessage(); return true;
        }
        if (keyCode == 265 && this.getFocused() == chatField) { setChatFromHistory(-1); return true; }
        if (keyCode == 264 && this.getFocused() == chatField) { setChatFromHistory(1); return true; }

        // 不调 super.keyPressed ? ChatScreen，内部访 ?package-private chatInputSuggestor = null  ?NPE）
// self 实现 Screen.keyPressed 等价分发：先 ?focused widget（chatField TextFieldWidget 处理
        // backspace/删除/左右/Home/End/Ctrl+A/C/V/X）， ?Tab/箭头焦点导航
if (this.getFocused() != null && this.getFocused().keyPressed(input))
            return true;
        net.minecraft.client.gui.navigation.GuiNavigation nav = switch (keyCode) {
            case 258 -> new net.minecraft.client.gui.navigation.GuiNavigation.Tab((input.modifiers() & 0x2) != 0);
            case 262 -> new net.minecraft.client.gui.navigation.GuiNavigation.Arrow(net.minecraft.client.gui.navigation.NavigationDirection.RIGHT);
            case 263 -> new net.minecraft.client.gui.navigation.GuiNavigation.Arrow(net.minecraft.client.gui.navigation.NavigationDirection.LEFT);
            case 264 -> new net.minecraft.client.gui.navigation.GuiNavigation.Arrow(net.minecraft.client.gui.navigation.NavigationDirection.DOWN);
            case 265 -> new net.minecraft.client.gui.navigation.GuiNavigation.Arrow(net.minecraft.client.gui.navigation.NavigationDirection.UP);
            default -> null;
        };
        if (nav != null) {
            net.minecraft.client.gui.navigation.GuiNavigationPath path = super.getNavigationPath(nav);
            if (path == null && nav instanceof net.minecraft.client.gui.navigation.GuiNavigation.Tab) {
                this.blur();
                path = super.getNavigationPath(nav);
            }
            if (path != null) this.switchFocus(path);
        }
        return false;
    }

    /** 字符输入：模态打开时转给模态层里的输入框（群名），否则交回原版焦点链。
     *  模态层的 TextFieldWidget **不在** children() 里（它只活在模态对象内部，
     *  由模态自己 render / 分发事件），所以必须在这里显式转发，否则群名一个字都打不进去。 */
    @Override
    public boolean charTyped(net.minecraft.client.input.CharInput input) {
        if (activeGroupModal != null) {
            activeGroupModal.ensureLayout();
            if (activeGroupModal.charTyped(input)) return true;
        }
        if (inputEditorOpen) return handleInputEditorChar(input.codepoint());
        // 等价于原版 ContainerEventHandler#charTyped：转给当前聚焦的子控件
        net.minecraft.client.gui.Element focused = this.getFocused();
        return focused != null && focused.charTyped(input);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (imageViewer.visible) {
            if (spatialViewerOverlay) return imageViewer.mouseScrolled(rawMouseX(), rawMouseY(), scrollY, width, height);
            return imageViewer.mouseScrolled(mouseX, mouseY, scrollY, width, height);
        }
        // 群聊模态层优先：滚轮只滚模态里的成员/玩家列表，不穿透到聊天记录
        if (activeGroupModal != null) {
            activeGroupModal.ensureLayout();
            if (activeGroupModal.mouseScrolled(mouseX, mouseY, scrollX, scrollY)) return true;
        }
        // 动作弹层：卡片打开时滚轮不穿透到消息列表；菜单一旦滚动就收起 ——
        // 菜单矩形是打开时按头像位置算好的，消息一滚锚点就变了，继续留着会看起来「飘走」。
        if (actionCustom.visible) return true;
        if (actionMenu.visible) { closeActionMenu(); return true; }
        if (emojiPanel.visible) { emojiPanel.handleScroll(scrollY); return true; }
        if (quickChatPanel.visible) { quickChatPanel.handleScroll(scrollY); return true; }
        if (searchPanel.visible && !searchMatches.isEmpty()) {
            searchMatchIdx = MathHelper.clamp(searchMatchIdx - (int) scrollY, 0, searchMatches.size() - 1);
            searchHighlightIndex = searchMatches.get(searchMatchIdx);
            jumpToMessage(searchHighlightIndex); return true;
        }
        if (showMentions && !mentionCandidates.isEmpty()) {
            mentionIdx = MathHelper.clamp(mentionIdx - (int) scrollY, 0, mentionCandidates.size() - 1);
            mentionNavigated = true;
            return true;
        }
        if (inputEditorOpen) {
            int[] er = inputEditorRect();
            if (mouseX >= er[0] && mouseX <= er[0] + er[2] && mouseY >= er[1] && mouseY <= er[1] + er[3]) {
                List<InputEditorLine> ls = buildInputEditorLines(inputEditorText, er[2] - 14);
                int visible = Math.max(1, (er[3] - 22) / (textRenderer.fontHeight + 1));
                int maxScroll = Math.max(0, ls.size() - visible);
                inputEditorScroll = MathHelper.clamp(inputEditorScroll - (int) scrollY, 0, maxScroll);
                return true;
            }
        }
        int sidebarX = sidebarBaseX() + getSidebarScreenX();
        if ((sidebarOpen || sidebarAnimating) && mouseX >= sidebarX && mouseX <= sidebarX + SIDEBAR_W) {
            // 先用真实的当前行数刷新上限，避免拿上一帧的旧上限滚出越界偏移。
            clampSidebarScroll();
            sidebarScrollOffset = MathHelper.clamp(sidebarScrollOffset - (int) (scrollY * 20), 0, sidebarMaxScroll);
            return true;
        }
        if (commandSuggestions != null && commandSuggestions.mouseScrolled(scrollY)) return true;
        // 滚轮只在消息区生效：顶栏（标题/免打扰）和底栏（输入框）不属于消息列表，
        // 在它们上面滚轮不能带动消息滚动条。
        if (mouseY < msgTop || mouseY > msgBottom
                || mouseX < panelX || mouseX > panelX + panelW) {
            return true;
        }
        scrollToBottom = false;
        lastScrollTime = Util.getMeasuringTimeMs();
        float newTarget = MathHelper.clamp(scrollOffset - (int) (scrollY * 40), 0, maxScroll);
        scrollAnimFrom = scrollOffset;
        scrollAnimTo = newTarget;
        scrollAnimStart = Util.getMeasuringTimeMs();
        if (!scrollAnimActive) { scrollAnimDuration = 120; scrollAnimActive = true; }
        return true;
    }

    @Override
    public boolean mouseClicked(Click click, boolean doubleClick) {
        lastInputDragX = click.x();
        lastInputDragY = click.y();
        inputDragMoved = false;
        if (imageViewer.visible) {
            if (spatialViewerOverlay) return imageViewer.mouseClicked(rawViewerClick(click), doubleClick, width, height);
            return imageViewer.mouseClicked(click, doubleClick, width, height);
        }
        double mouseX = click.x();
        double mouseY = click.y();
        int button = click.button();
        // 群聊模态层（新建群聊 / 群聊设置）优先吃下所有点击：它在聊天面板内居中，
        // 命中测试用屏幕坐标；返回 true 才拦截（模态层实际总是 true —— 点卡片外 = 关闭）。
        if (activeGroupModal != null) {
            activeGroupModal.ensureLayout();
            if (activeGroupModal.mouseClicked(click, doubleClick)) return true;
        }
        // 动作菜单 / 自定义词条卡片：都是按**屏幕坐标**算好的矩形（与面板滑动无关，
        // 打开时面板不在动），所以必须在 panelOffset 还原之前判。
        if (actionCustom.visible) {
            int hit = actionCustom.handleClick((int) mouseX, (int) mouseY);
            if (hit == PlayerActionCustomPopup.CLICK_CONFIRM) { confirmActionCustom(); return true; }
            if (hit == PlayerActionCustomPopup.CLICK_CANCEL
                || hit == PlayerActionCustomPopup.CLICK_OUTSIDE) { closeActionCustom(); return true; }
            // 卡片内部：只有输入框那一块交给 TextFieldWidget（拖选需要 setFocused+setDragging）
            if (actionCustom.isInsideInput((int) mouseX, (int) mouseY) && button == 0
                && actionCustomInput != null && actionCustomInput.mouseClicked(click, doubleClick)) {
                setFocused(actionCustomInput);
                setDragging(true);
            }
            return true;
        }
        if (actionMenu.visible) {
            int row = actionMenu.rowAt((int) mouseX, (int) mouseY);
            if (button == 0 && row >= 0) selectActionRow(row);
            closeActionMenu();
            return true;
        }
        // Panel contents are translated by panelOffset during the open/close slide;
        // undo the shift here so hit-testing matches what is drawn. The sidebar and
        // EditBox render outside that translate (they set their own x), so they keep
        // the original coordinate.
        double origX = mouseX;
        if (isPanelSliding()) mouseX -= currentPanelOffset();

        // 表情面板打开时，点击面板外的任意位置（包括扩展输入框区域）优先关闭面板；
        // 否则扩展输入框会先吞掉这次点击，表现为“点外面关不掉”。
        if (button == 0 && emojiPanel.visible
            && !emojiPanel.isInsidePanel((int) mouseX, (int) mouseY, panelX, panelW, barTop, ICON_S, PAD)) {
            if (emojiCloseStart <= 0) {
                beginPopupClose(s -> emojiCloseStart = s, () -> emojiPanel.visible = false);
            }
            return true;
        }

        if (button == 0 && isMouseOverInputEditorArrow(mouseX, mouseY)) {
            toggleInputEditor();
            return true;
        }
        // 扩展输入框打开时点表情按钮：只打开/关闭表情面板，不要先把编辑器关掉。
        if (button == 0 && inputEditorOpen && isMouseOverEmojiButton((int) mouseX, (int) mouseY)) {
            return handleIconClick((int) mouseX, (int) mouseY);
        }
        // 表情面板本身也在编辑器之上：点面板内部交给表情逻辑，不能触发编辑器的“点外面关闭”。
        boolean clickInsideEmojiPanel = emojiPanel.visible
            && emojiPanel.isInsidePanel((int) mouseX, (int) mouseY, panelX, panelW, barTop, ICON_S, PAD);
        if (button == 0 && inputEditorOpen && !clickInsideEmojiPanel
            && handleInputEditorClick(mouseX, mouseY)) return true;

        if (button == 0 && !settingsMenu.visible && !emojiPanel.visible && !quickChatPanel.visible
                && !searchPanel.visible && !actionMenu.visible && !actionCustom.visible
                && imageComposer.isInsideStrip(mouseX, mouseY, panelX, panelW, barTop)) {
            int hit = imageComposer.handleClick(mouseX, mouseY, panelX, panelW, barTop);
            if (hit >= 0) imageComposer.remove(hit);
            else if (hit == ImageMessageComposer.CLICK_ADD) openImagePicker();
            return true;
        }

        // 第 4 轮：群聊「进群邀请」消息里的「接受 / 拒绝」按钮。
        // 命中矩形由上一帧渲染回填（屏幕坐标，已含滚动偏移），所以必须在面板位移还原之后、
        // 消息选区块之前判 —— 否则点击会先被选区/链接逻辑吞掉。
        if (button == 0 && handleInviteButtonClick(mouseX, mouseY)) return true;

        // @mention popup click
        if (showMentions && button == 0) {
            int popupX = chatField.getX();
            int popupH = Math.min(mentionCandidates.size(), 8) * textRenderer.fontHeight + 4;
            int popupY = chatField.getY() - popupH - 2;
            if (popupY < msgTop) popupY = chatField.getY() + chatField.getHeight() + 2;
            int maxW = 60;
            for (String name : mentionCandidates) maxW = Math.max(maxW, textRenderer.getWidth(name));
            int popupW = maxW + 12;
            if (mouseX >= popupX && mouseX <= popupX + popupW && mouseY >= popupY && mouseY <= popupY + popupH) {
                int relY = (int) mouseY - popupY - 2;
                int idx = relY / textRenderer.fontHeight;
                int startIdx = Math.max(0, mentionIdx - Math.min(mentionCandidates.size(), 8) + 1);
                idx += startIdx;
                if (idx >= 0 && idx < mentionCandidates.size()) {
                    insertMention(mentionCandidates.get(idx)); return true;
                }
            }
        }

        // Sidebar clicks
        int sidebarX = sidebarBaseX() + getSidebarScreenX();
        if ((sidebarOpen || sidebarAnimating) && button == 0 && origX >= sidebarX && origX <= sidebarX + SIDEBAR_W) {
            // 侧边栏绘制时整体向下平移了 panelTop，命中带也要用本地 y。
            double sidebarMouseY = mouseY - panelTop;
            // 搜索框那一行的命中带：覆盖搜索框本体（含外框圆角），也覆盖「+」按钮。
            int searchY = SIDEBAR_SEARCH_Y;
            int searchH = SIDEBAR_SEARCH_H;
            // 侧边栏本地坐标（滑动过程中 origX 与本地 x 差一个 sidebarX）
            double localX = origX - sidebarX;
            if (sidebarMouseY >= searchY && sidebarMouseY <= searchY + searchH) {
                // 「+」新建群聊按钮优先（与搜索框同一行，位置在右侧）。
                // 不可用（功能关闭 / 服务端没装或不支持群聊）时按钮已置灰：点击**直接吞掉不响应**，
                // 既不打开界面也不刷聊天提示（「服务端不支持」由 JOIN 后的本地系统提示说明一次）。
                if (isMouseOverGroupAdd(localX, sidebarMouseY)) {
                    if (groupAddUsable()) openGroupCreate();
                    return true;
                }
                if (localX >= 1 && localX <= 2 + SIDEBAR_SEARCH_W
                    && sidebarMouseY >= SIDEBAR_SEARCH_Y && sidebarMouseY < SIDEBAR_SEARCH_Y + SIDEBAR_SEARCH_H) {
                    sidebarSearchBox.mouseClicked(click, doubleClick);
                    setFocused(sidebarSearchBox);
                    if (button == 0) setDragging(true);
                    chatField.setFocused(false);
                    return true;
                }
            }
            if (sidebarSearchBox.isFocused()) setFocused(chatField);

            int y2 = TITLE_H + 1;
            if (sidebarMouseY >= y2 && sidebarMouseY <= y2 + SIDEBAR_ITEM_H) {
                enterConversation(null); return true;
            }
            y2 += SIDEBAR_ITEM_H + 2;
            // 命中测试必须用与绘制同一份行列表、同一套夹紧后的偏移：列表行数变了以后旧 offset
            // 可能越界，不夹就会点到"看起来在别处"的那一行；行列表同源才能保证第 n 行就是第 n 行
            // （离线行也一并参与命中——点离线行同样切到该私聊，只是发不出去而已）。
            // 群聊行比玩家行高（28 / 22），行高统一走 rowHeight()。
            List<SidebarRow> rows = sidebarRows();
            clampSidebarScroll(rows);
            int scrollY = y2 - sidebarScrollOffset;
            // 状态行所在的底部一条不参与行命中：列表被 scissor 在它上方截断后，
            // 下半截被裁掉的那一行不该还能点中。
            int listBottom = sidebarListBottom();
            for (SidebarRow row : rows) {
                String name = row.name;
                int rowH = rowHeight(row);
                if (sidebarMouseY >= scrollY && sidebarMouseY <= scrollY + rowH && sidebarMouseY < listBottom) {
                    enterConversation(name);
                    return true;
                }
                scrollY += rowH + 2;
            }
        }

        if (button == 0 && contextMsgIndex >= 0) { handleContextClick((int) mouseX, (int) mouseY); return true; }
        if (contextMsgIndex >= 0) { contextMsgIndex = -1; return true; }

        // 免打扰月亮按钮只剩标题栏左上角那一个（汉堡右侧），按当前视图切换作用对象：
        // 公屏视图 → 公屏 DND，私聊视图 → 该私聊对象的 DND（见 toggleDndForCurrentView）。
        // 它的命中在下面「button == 0」段里判（与汉堡同一优先级段），这里不再单独处理
        // 私聊标题条上的按钮——那个按钮已经删掉，滚动条命中优先级保持原样。

        // Notification bar clicks
        if (button == 0 && newMessageCount > 0) {
            if (mouseX >= notifCountLeft && mouseX <= notifCountRight
                && mouseY >= notifBarTextY && mouseY <= notifBarTextY + textRenderer.fontHeight) {
                scrollToBottom = true; newMessageCount = 0; hasNewMentionOrQuote = false;
                latestMentionIndex = -1; lastSeenMessageCount = ChatMessageStore.getMessages().size(); return true;
            }
            if (hasNewMentionOrQuote && notifMentionLeft >= 0
                && mouseX >= notifMentionLeft && mouseX <= notifMentionRight
                && mouseY >= notifBarTextY && mouseY <= notifBarTextY + textRenderer.fontHeight) {
                jumpToMessage(latestMentionIndex); return true;
            }
        }

        if (button == 0 && replyTargetIndex >= 0 && isMouseOverReplyCancel(mouseX, mouseY)) {
            replyTargetIndex = -1; return true;
        }

        // 表情面板在消息区之上：面板内的滚动条/内容必须先于消息区滚动条命中。
        boolean clickInsideEmojiForScroll = emojiPanel.visible
            && emojiPanel.isInsidePanel((int) mouseX, (int) mouseY, panelX, panelW, barTop, ICON_S, PAD);
        if (button == 0 && emojiPanel.pressScrollbarAt((int) mouseX, (int) mouseY,
                panelX, panelW, barTop, ICON_S, PAD)) {
            return true;
        }

        // Scrollbar interaction
        if (button == 0 && maxScroll > 0 && !clickInsideEmojiForScroll) {
            int trackX = panelX + panelW - SCROLLBAR_WIDTH;
            // 命中区比 6px 可视条宽一点（左扩 6px），不然很难抓住、容易「拖了个寂寞」
            int hitLeft = trackX - 6;
            int effBottom = newMessageCount > 0 ? barTop - NOTIF_H - 1 : msgBottom;
            if (mouseX >= hitLeft && mouseX < panelX + panelW
                && mouseY >= msgTop && mouseY < effBottom) {
                int trackH = effBottom - msgTop;
                int thumbH = Math.max(MIN_THUMB_H, (int) ((long) trackH * trackH / messageTotalH));
                thumbH = Math.min(thumbH, trackH);
                int travelRange = trackH - thumbH;
                int thumbY = msgTop + (int) ((long) scrollOffset * travelRange / maxScroll);
                if (mouseY < thumbY) { scrollOffset = Math.max(0, scrollOffset - trackH); }
                else if (mouseY > thumbY + thumbH) { scrollOffset = Math.min(maxScroll, scrollOffset + trackH); }
                else { scrollbarDragging = true; scrollbarDragStartY = (int) mouseY; scrollbarDragStartOffset = scrollOffset; }
                scrollToBottom = false; return true;
            }
        }

        if (commandSuggestions != null && commandSuggestions.mouseClicked(click))
            return true;

        if (button == 0) {
            if (isMouseOverDnd(mouseX, mouseY)) { toggleDndForCurrentView(); return true; }
            if (isMouseOverHamburger(mouseX, mouseY)) {
                if (!ChatBubbleClientSetup.config().animationEnabled()) {
                    sidebarOpen = !sidebarOpen; sidebarAnimating = false;
                    panelX = sidebarOpen ? SIDEBAR_W : 0;
                    applySpatialPanelX();
                    sidebarSearchBox.setX(sidebarBaseX() + 2 + SIDEBAR_SEARCH_TEXT_INSET);
                    sidebarSearchBox.setY(panelTop + SIDEBAR_SEARCH_TEXT_Y);
                    sidebarSearchBox.setVisible(sidebarOpen);
                    if (!sidebarOpen && sidebarSearchBox.isFocused()) setFocused(chatField);
                    rebuildLayout();
                } else if (sidebarAnimating) {
                    sidebarTargetOpen = !sidebarTargetOpen;
                    long elapsed = Util.getMeasuringTimeMs() - sidebarAnimStart;
                    float currentT = MathHelper.clamp((float) elapsed / ANIM_MS, 0f, 1f);
                    sidebarAnimStart = Util.getMeasuringTimeMs() - (long) ((1.0f - currentT) * ANIM_MS);
                } else {
                    sidebarTargetOpen = !sidebarOpen; sidebarAnimating = true;
                    sidebarAnimStart = Util.getMeasuringTimeMs();
                }
                return true;
            }
            if (mouseX >= titleCloseOuterX() && mouseX <= titleCloseOuterX() + ICON_S + 1
                && mouseY >= titleCloseOuterY() && mouseY <= titleCloseOuterY() + ICON_S + 1) { onClose(); return true; }
            // 群聊：关闭键左侧的「设置」按钮 → 群聊设置在聊天面板内以**模态层**打开
            // （不再 client.setScreen：那样会把整个聊天面板替换掉）
            if (isMouseOverGroupSettings(mouseX, mouseY)) {
                UUID gid = currentGroupId();
                if (gid != null) {
                    openGroupModal(new com.niuqu.chatbubble.chat.group.GroupSettingsScreen(this, gid));
                }
                return true;
            }
            if (settingsMenu.visible) {
                int action = settingsMenu.handleClick((int) mouseX, (int) mouseY, panelX, panelW, barTop, ICON_S);
                if (action >= 0) executeMenuAction(action);
                return true;
            }
            if (emojiPanel.visible) {
                String emojiText = emojiPanel.handleClick((int) mouseX, (int) mouseY, textRenderer, c(), panelX, panelW, barTop, ICON_S, PAD);
                if (emojiText != null && !emojiText.isEmpty()) {
                    if (emojiText.startsWith("@EMOTE:")) {
                        java.io.File f = new java.io.File(emojiText.substring(7));
                        if (f.isFile()) {
                            beginPopupClose(s -> emojiCloseStart = s, () -> emojiPanel.visible = false);
                            uploadQueue.enqueue(new com.niuqu.chatbubble.image.UploadQueue.UploadJob(f, null, null, true, null));
                        }
                    } else if (emojiText.startsWith("@EMOTE_DEL:")) {
                        java.io.File f = new java.io.File(emojiText.substring(11));
                        if (f.isFile()) EmoteStore.remove(f);
                    } else if (emojiText.equals("@EMOTE_ADD")) {
                        // 全局表情文件夹：由玩家直接放 jpg/png/gif；面板重新打开/切 tab 时刷新。
                        EmoteStore.refresh();
                        EmoteStore.openDir();
                    } else if (inputEditorOpen) {
                        int pos = MathHelper.clamp(inputEditorCursor, 0, inputEditorText.length());
                        inputEditorText = inputEditorText.substring(0, pos) + emojiText
                            + inputEditorText.substring(pos);
                        inputEditorCursor += emojiText.length();
                        inputEditorAnchor = inputEditorCursor;
                    } else {
                        chatField.write(emojiText);
                    }
                }
                return true;
            }
            if (quickChatPanel.visible) {
                // 输入框聚焦不依赖 widget 点击命中链路 ?.21.1/yarn TextFieldWidget 点击不自动聚焦）
// 直接几何判定命中就聚焦，覆盖所有情
if (ChatQuickChatPanel.isInsideInput((int) mouseX, (int) mouseY, panelX, panelW, barTop,
                        ChatBubbleClientSetup.config().quickChatPhrases().size())) {
                    //  ?sidebar 搜索框聚焦同款（Fabric 实测需显式失焦主输入框，否则焦点链 ?chatField 占用
quickChatInput.setVisible(true);
                    quickChatInput.mouseClicked(click, doubleClick);
                    setFocused(quickChatInput);
                    if (button == 0) setDragging(true);
                    chatField.setFocused(false);
                    return true;
                }
                int result = quickChatPanel.handleClick((int) mouseX, (int) mouseY, textRenderer, c(), panelX, panelW, barTop, quickChatInput);
                if (result >= 0) {
                    chatField.setText(ChatBubbleClientSetup.config().quickChatPhrases().get(result));
                    setFocused(chatField);
                } else if (result == -2) {
                    setFocused(quickChatInput);
                } else if (result == -3 && button == 0) {
                    // 常用语面板滚动条开始拖动：保持拖拽标记，mouseDragged/mouseReleased 才能收到事件。
                    setDragging(true);
                }
                return true;
            }
            if (searchPanel.visible) {
                if (searchPanel.isClickOnPanel((int) mouseX, (int) mouseY, panelX, panelW, barTop)) {
                    searchInput.mouseClicked(click, doubleClick);
                    setFocused(searchInput);
                    if (button == 0) setDragging(true);
                    return true;
                }
                closeSearchPanel(); return true;
            }
            if (mouseY >= barTop) {
                if (handleIconClick((int) mouseX, (int) mouseY)) return true;
            }
        }

        // Avatar click for @mention
        if (button == 0) {
            for (int[] r : bubbleRects) {
                ChatMessageStore.ChatMessage msg = ChatMessageStore.getMessageAt(r[4]);
                if (msg == null || msg.isSystem()) continue;
                int avatarX = msg.isOwn() ? r[0] + r[2] + 4 : r[0] - Appearance.avatarSize() - 4;
                int avatarY = msg.replyContent() != null ? r[1] - textRenderer.fontHeight - 2 : r[1] - NAME_H;
                if (mouseX >= avatarX && mouseX <= avatarX + Appearance.avatarSize()
                    && mouseY >= avatarY && mouseY <= avatarY + Appearance.avatarSize()) {
                    String mentionName = (msg.rawPlayerName() != null && !msg.rawPlayerName().isEmpty())
                        ? msg.rawPlayerName() : msg.senderName().getString();
                    chatField.setText(chatField.getText() + "@" + mentionName + " ");
                    chatField.setCursorToEnd(false);
                    return true;
                }
            }
        }

        // Image right-click: image messages are bubble-less, so the normal bubble
        // hit-test never covers the picture. Open the same copy/quote context menu.
        if (button == 1) {
            ImageHit ih = imageAt(mouseX, mouseY);
            if (ih != null && ih.messageIndex() >= 0) {
                contextMsgIndex = ih.messageIndex();
                contextX = (int) mouseX;
                contextY = (int) mouseY;
                return true;
            }
        }

        // Avatar right-click → 玩家互动动作菜单（拍了拍等；8 个动作 + 末尾「自定义」）。
        // 命中矩形与消息气泡同源（每帧渲染回填的 bubbleRects），所以滚动/消息动画后仍然准。
        // 需求：公屏 / 群聊 / 私聊三种会话都支持 —— 这三种视图走的是同一套渲染，
        // 这里不按会话类型分支，scope 在发送时按当前会话推导。
        if (button == 1) {
            for (int[] r : bubbleRects) {
                ChatMessageStore.ChatMessage msg = ChatMessageStore.getMessageAt(r[4]);
                if (msg == null || msg.isSystem() || msg.isOwn()) continue;
                if (!parseImages(msg).images().isEmpty()) continue; // 图片消息只认图片右键
                if (msg.rawPlayerName() == null || msg.rawPlayerName().isEmpty()) continue;
                int avatarX = r[0] - Appearance.avatarSize() - 4;
                int avatarY = msg.replyContent() != null ? r[1] - textRenderer.fontHeight - 2 : r[1] - NAME_H;
                if (mouseX >= avatarX && mouseX <= avatarX + Appearance.avatarSize()
                    && mouseY >= avatarY && mouseY <= avatarY + Appearance.avatarSize()) {
                    openActionMenu(msg, avatarX, avatarY);
                    return true;
                }
            }
        }

        // 文字气泡右键：图片消息的说明文字也有自己的气泡，不能因为它带图就跳过。
        if (button == 1) {
            for (int[] r : textBubbleRects) {
                if (mouseX >= r[0] && mouseX <= r[0] + r[2]
                    && mouseY >= r[1] && mouseY <= r[1] + r[3]) {
                    contextMsgIndex = r[4]; contextX = (int) mouseX; contextY = (int) mouseY;
                    return true;
                }
            }
        }

        // Bubble right-click
        if (button == 1) {
            for (int[] r : bubbleRects) {
                ChatMessageStore.ChatMessage m = ChatMessageStore.getMessageAt(r[4]);
                if (m != null && !parseImages(m).images().isEmpty()) continue; // 只由图片命中区打开
                if (mouseX >= r[0] && mouseX <= r[0] + r[2]
                    && mouseY >= r[1] && mouseY <= r[1] + r[3]) {
                    contextMsgIndex = r[4]; contextX = (int) mouseX; contextY = (int) mouseY;
                    return true;
                }
            }
        }

        if (button == 0) {
            ImageHit ih = imageAt(mouseX, mouseY);
            if (ih != null) {
                if (doubleClick) {
                    if (isSpatialMode()) {
                        if (client != null) client.setScreen(new ImageViewerScreen(this, ih.url(), ih.emote()));
                    } else {
                        spatialViewerOverlay = false;
                        imageViewer.open(ih.url(), false, ih.emote());
                    }
                }
                return true;
            }
        }

        // 引用块跳转只认双击：单击不跳（保持选字/无操作），拖选经过引用块也不跳。
        // MC 把同一按键的快速第二击标成 doubleClick=true；第一击仍走下面的选区按下逻辑
        // 被吞掉，第二击在这里只跳一次（释放路径不再派发引用跳转，所以不会双跳）。
        if (button == 0 && doubleClick) {
            int owner = quoteOwnerAt(mouseX, mouseY);
            final double dbgX = mouseX, dbgY = mouseY;
            quoteJumpLog(() -> "[e33chat] QUOTEJUMP | DBLCLICK | raw=(" + click.x() + "," + click.y()
                + ") local=(" + dbgX + "," + dbgY + ") owner=" + owner
                + " rects=" + quoteRects.size());
            if (owner >= 0) {
                // 清掉第一击可能留下的选区与待派发状态，避免跳转后残留选区 / 二次派发
                quotePressPending = false;
                textSelection.clear();
                handleQuoteClick(mouseX, mouseY);
                return true;
            }
        }

        // Text selection: a left press that lands on rendered message text starts a
        // selection and swallows the click. The link dispatch itself is deferred to
        // mouseReleased (see handleClickableTextClick) so that it only fires when the
        // press did not drag  ?otherwise drag-selecting across a link would also
        // activate the link on press.
        if (button == 0) {
            // 消息 textSelection 只在消息区按下时才激活：底栏（输入框等）里按下不能开始消息选区
// 否则 ?scissor 裁掉 ?rect 仍被记录的消 ?span 会抢走输入框的按 ?拖选
TextSpan hit = (mouseY >= msgTop && mouseY <= msgBottom) ? findSelectionSpanAt(mouseX, mouseY) : null;
            if (hit != null) {
                if (textSelection.hasSelection()) textSelection.clear();
                textSelection.begin(hit.messageIndex(), hit.lineIndex(), hit.kind(), charAt(hit, mouseX));
                selectionStartX = mouseX;
                selectionStartY = mouseY;
                return true;
            }
            if (textSelection.hasSelection() || textSelection.isDragActive()) textSelection.clear();
            // 引用块（文本 span 之外的内边距也算）：按下同样吞掉这次点击，避免顺手触发
            // 链接/命令；真正的跳转只由上面的 doubleClick 分支触发（单击不跳）
            quotePressPending = beginQuotePress(mouseX, mouseY);
            final double dbgLocalX = mouseX, dbgLocalY = mouseY;
            final boolean dbgHit = quotePressPending;
            quoteJumpLog(() -> "[e33chat] QUOTEJUMP | PRESS | raw=(" + click.x() + "," + click.y()
                + ") local=(" + dbgLocalX + "," + dbgLocalY + ") sliding=" + isPanelSliding()
                + " panelOffset=" + currentPanelOffset() + " rects=" + quoteRects.size()
                + " hit=" + dbgHit);
            if (quotePressPending) return true;
        }

        // Clickable text (also reached from mouseReleased for a non-dragged press on text)
        if (button == 0 && handleClickableTextClick(mouseX, mouseY)) return true;
        // 动作前缀已并入输入框文本：它不再有点击区域（以前点 chip 取消动作），
        // 取消动作 = 像删普通字一样把前缀删掉（见 onInputEdited）。
        // 输入框：本屏自己分发点击，必须补上原 ?ParentElement.mouseClicked 的记
// （setFocused(命中的子控件) + setDragging(true)）。漏了这两步 ?screen.isDragging()
        // 恒为 false  ?ParentElement.mouseDragged 直接 return  ?TextFieldWidget 永远收不
// mouseDragged  ?鼠标拖选（以及依赖选区的复 ?粘贴/整段删除）全部失效
        boolean inputVisualHit = mouseX >= inputBaseX() - INPUT_BOX_OUTSET
            && mouseX <= inputBaseX() + chatField.getWidth() + INPUT_CURSOR_RESERVE + INPUT_BOX_OUTSET
            && mouseY >= inputBarY() - INPUT_BOX_OUTSET
            && mouseY <= inputBarY() + INPUT_H + INPUT_BOX_OUTSET;
        boolean inputHandled = this.chatField.mouseClicked(click, doubleClick);
        if (!inputHandled && inputVisualHit && button == 0) {
            // 视觉底板右侧比 chatField 宽（光标 reserve + 描边）；原版会判“未命中”，这里补起点，
            // 让从最右侧开始拖选时能选中最后几个字符。
            setFocused(chatField);
            chatField.setCursorToEnd(false);
            setDragging(true);
            return true;
        }
        if (inputHandled && button == 0) {
            setFocused(chatField);
            setDragging(true);
        }
        return inputHandled;
    }

    /** Dispatches the ClickEvent of the hovered clickable span. Shared by mouseClicked
     * (clicks that miss text) and mouseReleased (press-on-text that did not drag). */
    private boolean handleClickableTextClick(double mouseX, double mouseY) {
        // 引用块不在单击/释放路径里派发：跳转只认 mouseClicked(doubleClick=true)。
        // 单击引用文字保持原有用途（选字/无操作），拖选经过引用块也绝不跳转。
        quoteJumpLog(() -> "[e33chat] QUOTEJUMP | TEXTCLICK | local=(" + mouseX + "," + mouseY
            + ") rects=" + quoteRects.size());
        Style style = getHoveredStyle(mouseX, mouseY);
        if (style == null || style.getClickEvent() == null) return false;
        ClickEvent cev = style.getClickEvent();
        if (cev instanceof ClickEvent.SuggestCommand sc) {
            chatField.setText(sc.command()); return true;
        }
        if (cev instanceof ClickEvent.OpenFile of) {
            Util.getOperatingSystem().open(of.file()); return true;
        }
        if (cev instanceof ClickEvent.OpenUrl ou) {
            // Local file:// links (e.g. legacy chatimage messages) are not
            // browser URLs; opening them throws URISyntaxException. Only
            // hand http(s) to the browser.
            String clickUrl = ou.uri() != null ? ou.uri().toString() : null;
            if (clickUrl != null && (clickUrl.startsWith("http://") || clickUrl.startsWith("https://"))) {
                // Vanilla semantics: clicking a link OPENS it. This used to push the URL
                // into chat as a message instead, so a link click sent it to everyone.
                Util.getOperatingSystem().open(clickUrl);
            }
            return true;
        }
        if (cev instanceof ClickEvent.RunCommand rc) {
            if (client.player != null && client.player.networkHandler != null) {
                String cmd = rc.command();
                if (cmd.startsWith("/")) cmd = cmd.substring(1);
                client.player.networkHandler.sendChatCommand(cmd);
            }
            return true;
        }
        if (cev instanceof ClickEvent.CopyToClipboard cc) {
            client.keyboard.setClipboard(cc.value()); return true;
        }
        // 未识别的 ClickEvent 类型（1.21.11 的 ClickEvent.Custom / ShowDialog / ChangePage，
        // 以及以后新增的类型）交回原版分发，不要再“吞掉但不执行”。
        // 原版入口：Screen.handleClickEvent(ClickEvent, MinecraftClient, Screen)，1.21.11 起
        // 由 Screen 统一分派（protected static，本类是 Screen 子类，可直接调用）：
        //   RunCommand  → handleRunCommand(...)
        //   ShowDialog  → player.networkHandler.showDialog(dialog, this)
        //   Custom      → player.networkHandler.sendPacket(new CustomClickActionC2SPacket(id, payload))
        //                 即原版的自定义载荷通道，插件服自带的「点击打开签到菜单」走的就是它
        //   其余（ChangePage 等）→ handleBasicClickEvent(...)
        // 注：handleClickEvent 第一句就是 requireNonNull(mc.player)，所以先确认玩家存在。
        if (client.player != null) {
            Screen.handleClickEvent(cev, client, this);
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(Click click, double dragX, double dragY) {
        lastInputDragX = click.x();
        lastInputDragY = click.y();
        inputDragMoved = true;
        if (imageViewer.visible) {
            if (spatialViewerOverlay) return imageViewer.mouseDragged(rawViewerClick(click), width, height);
            return imageViewer.mouseDragged(click, width, height);
        }
        if (emojiPanel.visible && emojiPanel.isScrollbarDragging()) {
            emojiPanel.dragScrollbar((int) click.y());
            return true;
        }
        if (quickChatPanel.visible && quickChatPanel.isScrollbarDragging()) {
            quickChatPanel.dragScrollbar((int) click.y());
            return true;
        }
        // 群聊模态层优先：拖拽只用于模态输入框的拖选，不能变成聊天记录的选区/滚动条拖动
        if (activeGroupModal != null) {
            activeGroupModal.ensureLayout();
            if (activeGroupModal.mouseDragged(click, dragX, dragY)) return true;
        }
        // 引用块上按下之后又拖动了 = 不是一次点击：清掉待派发标记（拖选经过引用块绝不跳转）
if (quotePressPending
            && Math.abs(click.x() - quotePressX) + Math.abs(click.y() - quotePressY) > 3.0) {
            quotePressPending = false;
        }
        // 输入框横向拖选：鼠标超出输入框左右边界时，原版 TextFieldWidget 只把光标夹在
        // 可见首/尾，既不会自动横向滚动，反向拖回还会直接跳回第一个字符。这里在边界外
        // 按超出的距离推进光标（selecting=true），让被隐藏的文字能被连续选中。
        if (inputEditorOpen && inputEditorDragging && isDragging()) {
            int[] er = inputEditorRect();
            List<InputEditorLine> ls = buildInputEditorLines(inputEditorText, er[2] - 14);
            inputEditorCursor = inputEditorCursorAt(click.x(), click.y(), ls);
            return true;
        }
        if (handleInputDragScroll(click.x(), click.y())) return true;
        // Selection drag first (a press either started a selection or the scrollbar
        // drag, never both  ?the scrollbar hit-test in mouseClicked returns earlier).
        if (textSelection.isDragActive()) {
            double mouseY = click.y();
            double mx = click.x();
            if (isPanelSliding()) mx -= currentPanelOffset();
            TextSpan hit = findTextSpanAt(mx, mouseY);
            if (hit == null) {
                // Off the text: keep extending with the nearest span so a sloppy drag
                // still grows the selection instead of freezing it.
                textSelection.markMoved();
                hit = findNearestTextSpan(mx, mouseY);
            } else if (Math.abs(mx - selectionStartX) + Math.abs(mouseY - selectionStartY) > 3.0) {
                textSelection.markMoved();
            }
            if (hit != null) {
                textSelection.update(hit.messageIndex(), hit.lineIndex(), hit.kind(), charAt(hit, mx));
            }
            autoScrollSelection(mouseY);
            return true;
        }
        if (scrollbarDragging && maxScroll > 0) {
            if (textSelection.hasSelection()) textSelection.clear();
            lastScrollTime = Util.getMeasuringTimeMs();
            int effBottom = newMessageCount > 0 ? barTop - NOTIF_H - 1 : msgBottom;
            int trackH = effBottom - msgTop;
            int thumbH = Math.max(MIN_THUMB_H, (int) ((long) trackH * trackH / messageTotalH));
            thumbH = Math.min(thumbH, trackH);
            int travelRange = trackH - thumbH;
            if (travelRange > 0) {
                int dy = (int) click.y() - scrollbarDragStartY;
                // 拖动必须 1:1 跟手：直接落位。原来这里每次都开一个 80ms 的滚动补间，
                // 鼠标一动就重置目标，滑块永远慢半拍（用户反馈「滚动条不跟手」）。
                scrollOffset = MathHelper.clamp(
                    scrollbarDragStartOffset + (int) ((long) dy * maxScroll / travelRange), 0, maxScroll);
                scrollAnimActive = false;
                scrollToBottom = false;
            }
            return true;
        }
        return super.mouseDragged(click, dragX, dragY);
    }

    /** 按住鼠标停在输入框边缘时，每 tick 继续推进光标（不依赖下一次 mouseDragged 事件）。 */
    private void tickInputDragScroll() {
        if (!inputDragMoved || !isDragging() || lastInputDragX == 0 && lastInputDragY == 0) return;
        handleInputDragScroll(lastInputDragX, lastInputDragY);
    }

    /** 输入框拖选越过左右边界时平滑推进/后退光标（只在输入框纵向范围内生效）。 */
    private boolean handleInputDragScroll(double mouseX, double mouseY) {
        if (!isDragging() || chatField == null || !chatField.isFocused()) return false;
        int top = inputBarY() - INPUT_BOX_OUTSET;
        int bottom = inputBarY() + INPUT_H + INPUT_BOX_OUTSET;
        if (mouseY < top || mouseY > bottom) return false;
        int left = chatField.getX();
        int right = left + chatField.getWidth();
        // 左右边界内各留 2px 仍交给原版；贴边/越界时才接管，避免反向拖到边界瞬间跳回行首。
        if (mouseX > left + 6 && mouseX < right - 8) return false;
        int len = chatField.getText().length();
        int cur = chatField.getCursor();
        int step = 1 + (int) (Math.abs(mouseX - (mouseX > right - 8 ? right - 8 : left + 6)) / 8.0);
        step = Math.min(step, 4);
        int target = MathHelper.clamp(mouseX > right ? cur + step : cur - step, 0, len);
        if (target == cur) return false;
        chatField.setCursor(target, true);
        return true;
    }

    @Override
    public boolean mouseReleased(Click click) {
        inputDragMoved = false;
        inputEditorDragging = false;
        if (imageViewer.visible) return imageViewer.mouseReleased();
        if (emojiPanel.visible && emojiPanel.isScrollbarDragging()) {
            emojiPanel.endScrollbarDrag();
            return true;
        }
        if (quickChatPanel.visible && quickChatPanel.isScrollbarDragging()) {
            quickChatPanel.endScrollbarDrag();
            return true;
        }
        // 群聊模态层优先：释放只用于模态输入框结束拖选
        if (activeGroupModal != null) {
            activeGroupModal.ensureLayout();
            if (activeGroupModal.mouseReleased(click)) return true;
        }
        // 每一路都留一 ?QUOTEJUMP 痕迹，用来区分「释放路径没走到」还是「走到了但没命中
boolean selDrag = textSelection.isDragActive();
        boolean selMoved = textSelection.didMove();
        quoteJumpLog(() -> "[e33chat] QUOTEJUMP | RELEASE | raw=(" + click.x() + "," + click.y()
            + ") selDrag=" + selDrag + " selMoved=" + selMoved
            + " pending=" + quotePressPending
            + " sliding=" + isPanelSliding() + " panelOffset=" + currentPanelOffset()
            + " rects=" + quoteRects.size());
        if (textSelection.isDragActive()) {
            textSelection.endDrag();
            if (!textSelection.didMove()) {
                // Press without drag: this was a click on text, so deliver the
                // deferred link dispatch now (the press swallowed it).
                double mx = click.x();
                if (isPanelSliding()) mx -= currentPanelOffset();
                if (handleClickableTextClick(mx, click.y())) return true;
                textSelection.clear();
            }
            return true;
        }
        if (scrollbarDragging) { scrollbarDragging = false; return true; }
        // 引用块：按下时已被吞掉，这里不再派发跳转（单击不跳；双击由 mouseClicked 的
        // doubleClick 分支处理）。只复位标记并吞掉这次释放，保持与按下对称。
        if (quotePressPending) {
            quotePressPending = false;
            return true;
        }
        return super.mouseReleased(click);
    }

    private ImageHit imageAt(double mx, double my) {
        // 图片可能被底栏盖住：底栏/输入框区域的点击绝不能命中图片。
        if (my >= barTop || my < msgTop || my > msgBottom) return null;
        for (int i = imageHits.size() - 1; i >= 0; i--) {
            ImageHit h = imageHits.get(i);
            if (mx >= h.x() && mx <= h.x() + h.w() && my >= h.y() && my <= h.y() + h.h()) return h;
        }
        return null;
    }

    private boolean isMouseOverEmojiButton(int mx, int my) {
        int sendX = panelX + panelW - PAD - ICON_S + 2;
        int emojiX = sendX - ICON_S - 4;
        int iconY = barTop + (BAR_H - ICON_S) / 2;
        return mx >= emojiX && mx <= emojiX + ICON_S && my >= iconY && my <= iconY + ICON_S;
    }

    private boolean handleIconClick(int mx, int my) {
        int iconY = barTop + (BAR_H - ICON_S) / 2;
        int gearX = panelX + 4;
        if (mx >= gearX && mx <= gearX + ICON_S && my >= iconY && my <= iconY + ICON_S) {
            if (emojiPanel.visible) beginPopupClose(s -> emojiCloseStart = s, () -> emojiPanel.visible = false);
            if (searchPanel.visible) closeSearchPanel();
            boolean opening = !settingsMenu.visible;
            if (opening) {
                settingsMenu.visible = true;
                settingsAnimStart = Util.getMeasuringTimeMs();
            } else {
                beginPopupClose(s -> settingsCloseStart = s, () -> settingsMenu.visible = false);
            }
            return true;
        }
        int sendX = panelX + panelW - PAD - ICON_S + 2;
        int emojiX = sendX - ICON_S - 4;
        int imageX = emojiX - ICON_S - 4;
        if (mx >= imageX && mx <= imageX + ICON_S && my >= iconY && my <= iconY + ICON_S) {
            if (settingsMenu.visible) beginPopupClose(s -> settingsCloseStart = s, () -> settingsMenu.visible = false);
            if (emojiPanel.visible) beginPopupClose(s -> emojiCloseStart = s, () -> emojiPanel.visible = false);
            if (searchPanel.visible) closeSearchPanel();
            openImagePicker();
            return true;
        }
        if (mx >= emojiX && mx <= emojiX + ICON_S && my >= iconY && my <= iconY + ICON_S) {
            if (settingsMenu.visible) beginPopupClose(s -> settingsCloseStart = s, () -> settingsMenu.visible = false);
            if (searchPanel.visible) closeSearchPanel();
            boolean opening = !emojiPanel.visible;
            if (opening) {
                emojiPanel.visible = true;
                EmoteStore.refresh();
                emojiAnimStart = Util.getMeasuringTimeMs();
                showMentions = false;
                emojiPanel.scroll = 0;
            } else {
                beginPopupClose(s -> emojiCloseStart = s, () -> emojiPanel.visible = false);
            }
            return true;
        }
        if (mx >= sendX && mx <= sendX + ICON_S && my >= iconY && my <= iconY + ICON_S) {
            sendMessage(); return true;
        }
        return false;
    }


    // ---- Local image upload (2.3.11) ----

    /** OS file drag onto the window (vanilla drop hook): upload the first image dropped. */
    @Override
    public void onFilesDropped(List<java.nio.file.Path> paths) {
        com.mojang.logging.LogUtils.getLogger().info("[e33chat] filesDrop {} paths | emojiTab={}",
            paths.size(), emojiPanel.visible && emojiPanel.tab == 2);
        // Emote tab open: dropping adds to the pack instead of uploading.
        if (emojiPanel.visible && emojiPanel.tab == 2) {
            for (java.nio.file.Path p : paths) {
                java.io.File f = p.toFile();
                if (f.isFile() && EmoteStore.isImageFile(f)) {
                    EmoteStore.add(f);
                    break;
                }
            }
            return;
        }
        java.util.List<java.io.File> dropped = new java.util.ArrayList<>();
        for (java.nio.file.Path p : paths) {
            java.io.File f = p.toFile();
            if (ImageMessageComposer.isImage(f)) dropped.add(f);
        }
        if (!dropped.isEmpty()) {
            if (imageComposer.addAll(dropped) > 0) {
                // OS drop can steal focus; give it back so the caption can be typed immediately.
                client.execute(() -> setFocused(chatField));
            } else {
                uploadToastTicks = 60;
            }
        }
    }

    private void addClipboardEmote() {
        ImageLoader.executor().execute(() -> {
            LocalImageSource.PreparedImage prep = readClipboard();
            if (prep == null) return; // no image in clipboard
            client.execute(() -> EmoteStore.addBytes(prep.bytes(), "paste_" + System.currentTimeMillis() + ".png"));
        });
    }

    /** 复制图片消息后再粘贴：把 CICode/E33Emote 代码还原成待发送图片，而不是把代码塞进输入框。 */
    private boolean pasteImageCodesFromClipboard() {
        String clip;
        try {
            clip = client.keyboard.getClipboard();
        } catch (Throwable t) {
            return false;
        }
        if (clip == null || !clip.contains("[[CICode")) return false;
        BracketCodec.ParseResult parsed = BracketCodec.parse(Text.literal(clip));
        if (parsed.images().isEmpty()) return false;
        int added = 0;
        for (BracketCodec.ImageRef ref : parsed.images()) {
            if (ref.emote()) continue;
            if (ref.url().startsWith("file://")) {
                String path = extractLocalPath("[[CICode,url=" + ref.url() + "]]");
                if (path != null) {
                    java.io.File f = new java.io.File(path);
                    if (imageComposer.add(f)) added++;
                }
            } else if (imageComposer.addUrl(ref.url())) {
                added++;
            }
        }
        if (added == 0) return false;
        setFocused(chatField);
        return true;
    }

    private void startUploadFromClipboard() {
        ImageLoader.executor().execute(() -> {
            LocalImageSource.PreparedImage prep = readClipboard();
            if (prep == null) return; // no image in clipboard  ?let vanilla paste text
            client.execute(() -> uploadQueue.enqueue(new com.niuqu.chatbubble.image.UploadQueue.UploadJob(null, prep.bytes(), "clipboard", false, null)));
        });
    }

    private static LocalImageSource.PreparedImage readClipboard() {
        try {
            return LocalImageSource.fromClipboard();
        } catch (Throwable t) {
            return null;
        }
    }



    /** Runs queued uploads one at a time; the completion callback in
     * finishUpload calls this again for the next job. */




    /** 当前右键的是不是纯表情包消息（E33Emote-only）。 */
    private boolean isEmoteOnlyMessage(ChatMessageStore.ChatMessage msg) {
        if (msg == null) return false;
        BracketCodec.ParseResult parsed = parseImages(msg);
        return !parsed.images().isEmpty()
            && parsed.images().stream().allMatch(BracketCodec.ImageRef::emote)
            && parsed.textWithoutImages().getString().isBlank();
    }

    private boolean hasContextImage(ChatMessageStore.ChatMessage msg) {
        return msg != null && !parseImages(msg).images().isEmpty();
    }

    /** 右键「保存」：图片进实例/E33Chat/images，表情进实例/E33Chat/emotes。 */
    private void saveContextImage(ChatMessageStore.ChatMessage msg) {
        if (msg == null) return;
        BracketCodec.ParseResult parsed = parseImages(msg);
        for (BracketCodec.ImageRef ref : parsed.images()) {
            if (ref.emote()) {
                saveToastKey = "e33chat.toast.saved";
                EmoteStore.saveFromUrl(ref.url(), ok -> {
                    if (ok) saveToastTicks = 30;
                    else uploadToastTicks = 60;
                });
            } else {
                saveToastKey = "e33chat.toast.image_saved";
                com.niuqu.chatbubble.image.ImageFolderStore.saveFromUrl(ref.url(), ok -> {
                    if (ok) saveToastTicks = 30;
                    else uploadToastTicks = 60;
                });
            }
            // 继续处理同一消息里的其余图片/表情；不能在第一张后 return。
        }
    }

    private void saveContextEmote(ChatMessageStore.ChatMessage msg) {
        if (msg == null) return;
        BracketCodec.ParseResult parsed = parseImages(msg);
        for (BracketCodec.ImageRef ref : parsed.images()) {
            if (!ref.emote()) continue;
            EmoteStore.saveFromUrl(ref.url(), ok -> {
                if (ok) saveToastTicks = 30;
                else uploadToastTicks = 60;
            });
        }
    }

    /** 消息右键菜单的条目数：系统消息只给「复制」（引用对系统消息没有意义），
     *  玩家消息维持「复制 + 引用」两项。 */
    private int contextMenuItemCount() {
        ChatMessageStore.ChatMessage msg = ChatMessageStore.getMessageAt(contextMsgIndex);
        if (msg == null) return 0;
        if (msg.isSystem()) return 1;
        return hasContextImage(msg) ? 3 : 2;
    }

    /** 消息右键菜单的高度：按实际条目数算（1 项 = 一行 + 2px 边距，2 项 = 两行 + 2px），
     *  绘制与点击命中共用，避免菜单"看起来少一行、点上去却按两行算"的错位。 */
    private int contextMenuHeight() {
        return CTX_ITEM_H * contextMenuItemCount() + 2;
    }

    /** 图片消息复制成**可重新解析的代码**：去掉换行/格式，图片用 CICode、表情用 E33Emote。 */
    private static String copyPayload(ChatMessageStore.ChatMessage msg) {
        if (msg == null) return "";
        BracketCodec.ParseResult parsed = BracketCodec.parse(msg.content());
        if (parsed.images().isEmpty()) return msg.content().getString();
        StringBuilder sb = new StringBuilder(parsed.textWithoutImages().getString().trim());
        for (BracketCodec.ImageRef ref : parsed.images()) {
            if (sb.length() > 0) sb.append(' ');
            sb.append(ref.emote() ? "[[E33Emote,url=" : "[[CICode,url=").append(ref.url()).append("]]");
        }
        return sb.toString();
    }

    /** 引用图片消息时显示 [图片]（可附说明），不要把整段 e33chat:// URL 塞进引用块。 */
    private static String quoteDisplay(ChatMessageStore.ChatMessage msg) {
        if (msg == null) return "";
        BracketCodec.ParseResult parsed = BracketCodec.parse(msg.content());
        if (parsed.images().isEmpty()) return ChatMessageStore.singleLine(msg.content().getString());
        String caption = parsed.textWithoutImages().getString().trim();
        boolean emote = parsed.images().stream().allMatch(BracketCodec.ImageRef::emote);
        String mark = Text.translatable(emote
            ? "e33chat.emote.placeholder" : "e33chat.image.placeholder").getString();
        return caption.isEmpty() ? mark : mark + " " + caption;
    }

    private void handleContextClick(int mx, int my) {
        int items = contextMenuItemCount();
        int menuH = contextMenuHeight();
        int menuX = Math.min(contextX, panelX + panelW - CTX_W - 2);
        int menuY = contextY - menuH;
        if (menuY < msgTop) menuY = contextY + 4;
        ChatMessageStore.ChatMessage msg = ChatMessageStore.getMessageAt(contextMsgIndex);
        boolean imageMenu = hasContextImage(msg);
        if (msg != null && mx >= menuX && mx <= menuX + CTX_W) {
            if (my >= menuY && my <= menuY + CTX_ITEM_H) {
                // 第一行：图片/表情 → 引用；普通文本/系统 → 复制
                if (imageMenu) {
                    if (!msg.isSystem()) replyTargetIndex = contextMsgIndex;
                } else {
                    client.keyboard.setClipboard(copyPayload(msg));
                    copyToastTicks = 30;
                }
            } else if (items > 1 && my >= menuY + CTX_ITEM_H + 1 && my <= menuY + CTX_ITEM_H * 2 + 1) {
                // 第二行：图片/表情 → 复制；普通文本 → 引用
                if (imageMenu) {
                    client.keyboard.setClipboard(copyPayload(msg));
                    copyToastTicks = 30;
                } else {
                    replyTargetIndex = contextMsgIndex;
                }
            } else if (items > 2 && my >= menuY + CTX_ITEM_H * 2 + 2 && my <= menuY + CTX_ITEM_H * 3 + 2) {
                saveContextImage(msg);
            }
        }
        contextMsgIndex = -1;
    }

    // ===== 玩家互动动作（拍了拍等，3.0.2）=========================================
    // 入口：右键聊天消息里的玩家头像（公屏 / 群聊 / 私聊三种视图共用同一套渲染与命中）。
    // 选中动作 → 输入框出现前缀 `【拍了拍】` → 输入正文回车 → 按当前会话范围广播：
    // 公屏全服 / 群聊全体成员 / 私聊只有双方；收到的客户端把它插进对应会话，渲染成
    // 系统信息样式的一行 `A 拍了拍 B 说：正文`（见 ChatMessageStore.addActionMessage）。

    /** 右键头像 → 以该头像为原点打开动作菜单。 */
    private void openActionMenu(ChatMessageStore.ChatMessage msg, int avatarX, int avatarY) {
        if (msg == null || client.player == null) return;
        String name = (msg.rawPlayerName() != null && !msg.rawPlayerName().isEmpty())
            ? msg.rawPlayerName() : msg.senderName().getString();
        if (name == null || name.isEmpty()) return;
        int size = Appearance.avatarSize();
        int[] pos = PlayerActionMenu.layout(avatarX, avatarY, size, panelX, panelW, msgTop, msgBottom);
        actionMenu.open(pos[0], pos[1], avatarX + size / 2, avatarY + size / 2,
            name, msg.senderUUID());
        actionMenuStart = Util.getMeasuringTimeMs();
        actionMenuCloseStart = 0;
        contextMsgIndex = -1; // 与消息右键菜单互斥（同时开着会重叠）
        ChatMessageStore.debugLog(() -> "[e33chat] action menu open | target=" + name
            + " | avatar=(" + avatarX + "," + avatarY + ")"
            + " | menu=(" + pos[0] + "," + pos[1] + ")");
    }

    /** 菜单行 → 动作：0..7 = 内置词条，8（最底下）= 自定义。 */
    private void selectActionRow(int row) {
        if (row >= 0 && row < PlayerActionVerbs.count()) {
            String verb = PlayerActionVerbs.textAt(row);
            setPendingAction(PlayerActionVerbs.idAt(row), verb, "【" + verb + "】");
            return;
        }
        openActionCustom();
    }

    /** 打开「自定义」词条卡片：每次都是空的一次性输入（不保存）。 */
    private void openActionCustom() {
        if (actionCustomInput == null) return;
        int[] pos = PlayerActionCustomPopup.layout(panelX, panelW, barTop);
        actionCustom.open(pos[0], pos[1]);
        actionCustomStart = Util.getMeasuringTimeMs();
        actionCustomCloseStart = 0;
        // setText 无条件触发 changedListener，这里没有监听器；仍先判空避免无意义调用
        if (!actionCustomInput.getText().isEmpty()) actionCustomInput.setText("");
        actionCustomInput.setVisible(true);
        actionCustomInput.setCursorToEnd(false);
        setFocused(actionCustomInput);
        ChatMessageStore.debugLog("[e33chat] action custom open | target=" + actionMenu.targetName);
    }

    /** 确定自定义词条：清洗后作为 verbText；输入框前缀固定显示 `【自定义】`。 */
    private void confirmActionCustom() {
        String word = PlayerActionVerbs.sanitizeVerb(
            actionCustomInput != null ? actionCustomInput.getText() : "");
        if (word.isEmpty()) {
            ChatMessageStore.debugLog("[e33chat] action custom confirm ignored | empty word");
            return; // 还没填词：不关卡片、不选动作
        }
        closeActionCustom();
        setPendingAction(PlayerActionVerbs.CUSTOM_ID, word,
            "【" + Text.translatable("e33chat.action.custom").getString() + "】");
    }

    private void closeActionCustom() {
        if (!actionCustom.visible && actionCustomCloseStart <= 0) return;
        beginPopupClose(s -> actionCustomCloseStart = s, () -> {
            actionCustom.visible = false;
            if (actionCustomInput != null) actionCustomInput.setVisible(false);
        });
        setFocused(chatField); // 焦点立刻回聊天输入框，玩家可以接着打正文
    }

    private void closeActionMenu() {
        if (!actionMenu.visible && actionMenuCloseStart <= 0) return;
        beginPopupClose(s -> actionMenuCloseStart = s, () -> actionMenu.visible = false);
    }

    /**
     * 选定动作：记下目标玩家，并把前缀 `【拍了拍】` **插进输入框文本的最前面**
     * （光标落在前缀之后，玩家直接打正文即可）。
     *
     * <p>前缀之所以放进文本而不是独立绘制：玩家要求它能像普通字一样被退格/选中删除。
     * 换动作时先摘掉旧前缀；已有的输入内容原样保留在前缀之后。
     */
    private void setPendingAction(String verbId, String verbText, String tagText) {
        pendingAction = new PendingAction(verbId, verbText, tagText,
            actionMenu.targetName, actionMenu.targetUUID);
        if (chatField != null) {
            String cur = chatField.getText();
            int oldLen = actionPrefixLength(cur);
            if (oldLen > 0) cur = cur.substring(oldLen);   // 换动作：别叠成 `【拍了拍】【戳了戳】`
            String newText = tagText + cur;
            // setText 无条件回调 onChanged（1.21.11 不比较新旧文本）→ 只在真的不同时调，
            // 免得白跑一遍 onInputEdited 的副作用（@ 补全/命令模式重算）。
            if (!newText.equals(chatField.getText())) chatField.setText(newText);
            // setText 会把光标挪到末尾；动作流程要求光标在前缀之后。
            chatField.setCursor(tagText.length(), false);
        }
        layoutInputField();
        setFocused(chatField);
        ChatMessageStore.debugLog(() -> "[e33chat] action picked | verb=" + verbId
            + " | verbText=" + verbText + " | tag=" + tagText
            + " | target=" + actionMenu.targetName);
    }

    /**
     * 取消已选动作（删掉前缀 / 切换会话 / 发完一条）。
     *
     * <p>前缀在文本里，所以这里必须**把它从文本里摘掉**：否则它会跟着正文一起被当成普通
     * 聊天发出去（`【拍了拍】在吗`）。摘掉后若文本变空，输入框就是空的（正常状态）。
     */
    private void clearPendingAction() {
        if (pendingAction == null) return;
        pendingAction = null;
        if (chatField != null) {
            String cur = chatField.getText();
            int prefixLen = actionPrefixLength(cur);
            if (prefixLen > 0) chatField.setText(cur.substring(prefixLen));
        }
        layoutInputField();
        scrollToBottom = false;
        ChatMessageStore.debugLog("[e33chat] action cleared");
    }

    /** 当前会话范围：群聊 → GROUP，私聊 → PRIVATE，公屏 → PUBLIC。 */
    private PlayerActionScope currentActionScope() {
        if (isGroupConversation()) return PlayerActionScope.GROUP;
        if (whisperPartner != null) return PlayerActionScope.PRIVATE;
        return PlayerActionScope.PUBLIC;
    }

    /** 当前会话的会话键（本地回显用）：null = 公屏，{@code "group:<uuid>"} = 群聊，其它 = 私聊对象。 */
    private String currentActionPartner() {
        return whisperPartner;
    }

    /** 收端判断用：当前是否正看着某个会话（partner = null 表示公屏）。 */
    public boolean isViewingConversation(String partner) {
        return whisperPartner == null ? partner == null : whisperPartner.equals(partner);
    }

    /**
     * 发送一条动作消息：协议（{@code e33chat:player_action}）→ 服务端校验后按 scope 广播；
     * 发送者本地**立即回显同一句**（服务端不回给发送者，所以不需要去重表）。
     *
     * <p>**本地系统行无论如何都插**（这是本次修复的关键）：以前只有 {@code sent=true} 才插，
     * 于是「服务端没有动作通道」（Paper + 插件没实现 player_action、或服务端版本较旧）时
     * 走 {@link #sendMessageText(String)} 的普通聊天退路，本地出现的是一个**普通气泡**
     * `A 拍了拍 B 说：正文` —— 用户实测截图里的蓝色气泡就是这条。现在：
     * <ol>
     *   <li>先插系统行（居中、与「xxx 加入了游戏」同一样式），发送者一定是系统行；</li>
     *   <li>通道可用 → 发 payload，收端由 {@link ActionMessages#receive} 插同款系统行；</li>
     *   <li>通道不可用 → 仍用普通聊天把 {@code 拍了拍 B 说：正文} 发出去（否则别人完全
     *       看不到这次动作），但**抑制本地气泡**（{@link #actionFallbackSend}）；
     *       收到这行文字的 E33Chat 客户端会把它还原成同样的系统行
     *       （{@link ActionMessages#plainActionLine} + {@link ActionMessages#receivePlain}），
     *       所以两端看到的都是居中系统行。</li>
     * </ol>
     */
    private void sendActionMessage(PendingAction action, String content) {
        if (action == null || client.player == null) return;
        // 动作消息是系统行、不挂引用块：顺手清掉可能残留的引用目标，免得它漏给下一条
        // 普通消息（退化路径会走 sendMessageText，那里会把 pendingReply 取走用掉）。
        replyTargetIndex = -1;
        String sender = client.player.getName().getString();
        String line = PlayerActionVerbs.composeLine(sender, action.verbText(), action.targetName(), content);
        PlayerActionScope scope = currentActionScope();
        String groupId = scope == PlayerActionScope.GROUP && currentGroupId() != null
            ? currentGroupId().toString() : "";
        boolean sent = false;
        if (ClientPlayNetworking.canSend(PlayerActionPayload.ID)) {
            try {
                ClientPlayNetworking.send(new PlayerActionPayload(
                    action.targetUUID() == null ? "" : action.targetUUID().toString(),
                    action.targetName(),
                    action.verbId(),
                    PlayerActionVerbs.CUSTOM_ID.equals(action.verbId()) ? action.verbText() : "",
                    content,
                    scope.wire(),
                    groupId));
                sent = true;
            } catch (Throwable t) {
                ChatMessageStore.debugLog("[e33chat] action send failed | " + t);
            }
        } else {
            ChatMessageStore.debugLog("[e33chat] action send skipped | server has no e33chat:player_action channel");
        }
        // ① 本地系统行：收发两端样式一致的前提，通道可用不可用都插。
        ActionMessages.echoLocal(line, currentActionPartner(), scope);
        clearPendingAction();
        chatField.setText("");
        savedInput = "";
        scrollToBottom = true;
        client.inGameHud.getChatHud().addToMessageHistory(content);
        historyPos = client.inGameHud.getChatHud().getMessageHistory().size();
        final boolean viaPayload = sent;
        ChatMessageStore.debugLog(() -> "[e33chat] action sent | scope=" + scope.wire()
            + " | channel=" + (viaPayload ? "payload" : "fallback-chat")
            + " | target=" + action.targetName() + " | line=" + line);
        if (viaPayload) {
            if (ChatBubbleClientSetup.config().closeChatOnSend()) onClose();
            return;
        }
        // ② 退化：服务端不支持动作通道 → 普通聊天发正文段（私聊仍走 /msg，群聊走群中继）。
        //    只发「拍了拍 B 说：正文」—— 收端会补上发送者名还原成整行，带全行会重复名字。
        //    actionFallbackSend 让 sendMessageText 不再生成本地气泡（上面已经有系统行了）。
        actionFallbackSend = true;
        try {
            sendMessageText(PlayerActionVerbs.composeBody(
                action.verbText(), action.targetName(), content));
        } finally {
            actionFallbackSend = false;
        }
    }

    @Override
    public void render(DrawContext g, int mouseX, int mouseY, float delta) {
        tickSidebarAnimation();
        applySpatialPanelWidth();
        applySpatialPanelX();

        float anim = getAnimProgress();
        AnimationStyle pstyle = AnimationStyle.parse(ChatBubbleClientSetup.config().panelAnimStyle());
        int panelOffset = (pstyle == AnimationStyle.SLIDE) ? currentPanelOffset() : 0;
        boolean zoom = (pstyle == AnimationStyle.ZOOM) && anim < 1f;
        float panelScale = 1f;
        if (zoom) panelScale = 0.8f + 0.2f * Animation.easeOutBack(anim);

        g.getMatrices().pushMatrix();
        g.getMatrices().translate(panelOffset, 0);
        if (zoom) {
            float cx = panelX + panelW / 2f;
            g.getMatrices().translate(cx, height / 2f);
            g.getMatrices().scale(panelScale, panelScale);
            g.getMatrices().translate(-cx, -height / 2f);
        }

        float panelOpacity = ChatBubbleClientSetup.config().panelOpacity() / 100f * anim;
        // When sidebar is synced to main animation, extend panel bg to
        // sidebar's right edge so there's no gap between them. Only SLIDE
        // moves horizontally (the panel slides in); FADE/ZOOM keep the bg
        // in place and fade/scale it in place instead.
        int fillLeft = (!sidebarAnimating && sidebarOpen && pstyle == AnimationStyle.SLIDE)
            ? (isSpatialMode() ? panelX : (int)(anim * SIDEBAR_W)) : panelX;
        if (ChatBubbleClientSetup.config().blurEnabled() && panelOpacity < 0.999f && !zoom) {
            BlurRenderer.blurPanel(g, panelOffset + fillLeft, panelTop, panelX + panelW - fillLeft, panelHeight);
        }
        ColoredTextureRenderer.drawWithAlpha(g, UiTextureManager.rl(UiElement.PANEL_BG),
            fillLeft, panelTop, panelX + panelW - fillLeft, panelHeight, panelOpacity);

        // 上下栏背景只跟开合动画（fade 终点 1.0 不透明），不乘 PANEL_OPACITY ?.3.7 起永久半透明回归
        renderTitleBar(g, mouseX, mouseY, getBarAlpha());
        renderMessages(g, mouseX, mouseY);
        Style hovered = getHoveredStyle(mouseX, mouseY);
        if (hovered != null && hovered.getHoverEvent() != null) {
            g.drawHoverEvent(textRenderer, hovered, mouseX, mouseY);
        }

        g.getMatrices().translate(0, 0);
        renderNotificationBar(g, mouseX, mouseY);
        renderReplyBar(g, mouseX, mouseY);
        renderContextMenu(g, mouseX, mouseY);
        renderToast(g);
        renderBottomBar(g, mouseX, mouseY, getBarAlpha());
        renderPopupWithAnim(g, imageComposer.openStartMs(), imageComposer.closeStartMs(),
            a -> () -> imageComposer.render(g, mouseX, mouseY, textRenderer, c(),
                panelX, panelW, barTop, getBarAlpha() * a));
        renderInputEditor(g, mouseX, mouseY);
        renderMentionPopup(g, mouseX, mouseY);
        // 弹层面板（设 ?表情/快捷/搜索）画在底栏之上，z 高一层——侧边栏 ?z 后画
        // 会盖住它们，提升弹层 z 到侧边栏之上避免遮挡
        g.getMatrices().pushMatrix();
        g.getMatrices().translate(0, 0);
        renderPopupWithAnim(g, settingsAnimStart, settingsCloseStart, a -> () -> settingsMenu.render(g, mouseX, mouseY, textRenderer, c(), panelX, panelW, barTop, ChatBubbleScreen::iconTex, a));
        renderPopupWithAnim(g, emojiAnimStart, emojiCloseStart, a -> () -> emojiPanel.render(g, mouseX, mouseY, textRenderer, c(), panelX, panelW, barTop, ICON_S, PAD, a));
        renderPopupWithAnim(g, quickAnimStart, quickCloseStart, a -> () -> quickChatPanel.render(g, mouseX, mouseY, textRenderer, c(), panelX, panelW, barTop, quickChatInput, a));
        renderPopupWithAnim(g, searchAnimStart, searchCloseStart, a -> () -> searchPanel.render(g, mouseX, mouseY, textRenderer, c(), panelX, panelW, barTop, searchInput, searchMatches, searchMatchIdx, a));
        // 输入 ?widget  ?z=50  ?children 循环渲染，会被这 ?z=100 的不透明面板背景盖住
        //  ?bb740e 弹层 z 提升引入）——面板打开时在 ?z 重画一次，文字/光标才可见
// widget 无背景（drawsBackground=false），只画文字/光标，不遮挡面板内容
        if (quickChatPanel.visible && quickChatInput != null) quickChatInput.render(g, mouseX, mouseY, delta);
        if (searchPanel.visible && searchInput != null) searchInput.render(g, mouseX, mouseY, delta);
        g.getMatrices().popMatrix();

        // 免打扰按钮 tooltip 画在弹层之后（最高一层），避免被消息区/弹层盖住

        g.getMatrices().popMatrix();

        // 动作菜单 / 自定义词条卡片：矩形是**屏幕坐标**（打开时算好），所以画在面板
        // 开合位移/缩放之外 —— 否则面板滑动或 ZOOM 时会被再平移/缩放一次而错位。
        // 侧边栏在面板左侧，与它们不重叠；输入框 widget 稍后由 children 循环渲染（压在最上层）。
        renderActionMenu(g, mouseX, mouseY);
        renderActionCustom(g, mouseX, mouseY);

        if (sidebarOpen || sidebarAnimating) {
            g.getMatrices().pushMatrix();
            // ZOOM: the sidebar scales with the panel around the panel center
            if (zoom) {
                float cx = panelX + panelW / 2f;
                g.getMatrices().translate(cx, height / 2f);
                g.getMatrices().scale(panelScale, panelScale);
                g.getMatrices().translate(-cx, -height / 2f);
            }
            // Fade/zoom-in-place applies only to the panel's own open/close
            // animation; the hamburger toggle always slides.
            boolean fadeSidebar = !sidebarAnimating && (pstyle == AnimationStyle.FADE || zoom);
            boolean spatialFade = isSpatialMode();
            // Spatial：从右往左滑入 + 淡入；关闭从左往右滑出 + 淡出。
            int sidebarOffset = spatialFade ? getSidebarScreenX() : ((closing && !fadeSidebar)
                ? (int) ((getAnimProgress() - 1.0f) * SIDEBAR_W)
                : (fadeSidebar ? 0 : getSidebarScreenX()));
            int sidebarBase = sidebarBaseX();
            sidebarScreenX = sidebarBase + sidebarOffset;
            g.getMatrices().translate(sidebarScreenX, panelTop);
            // Spatial 模式滑动 + 淡入淡出：关闭时用二次曲线提前淡出，
            // 避免滑到一半时文字/图标还清晰可见。
            float sidebarAlpha = spatialFade
                ? spatialSidebarAlpha()
                : (fadeSidebar ? getAnimProgress() : 1f);
            renderSidebar(g, mouseX - sidebarBase - sidebarOffset, mouseY - panelTop, sidebarAlpha);
            g.getMatrices().popMatrix();
            if (closing) {
                sidebarSearchBox.setX(sidebarBase + 2 + SIDEBAR_SEARCH_TEXT_INSET + sidebarOffset);
                sidebarSearchBox.setY(panelTop + SIDEBAR_SEARCH_TEXT_Y);
            }
        }

        g.getMatrices().pushMatrix();
        g.getMatrices().translate(0, 0);
        chatField.setX(inputX + panelOffset);
        // 不调 super.render（ChatScreen.render 访问 package-private chatInputSuggestor      // 跨包无法初始化）；复 ?Screen.render  ?widgets 遍历渲染
        for (net.minecraft.client.gui.Element w : this.children()) {
            if (w instanceof net.minecraft.client.gui.Drawable d) d.render(g, mouseX, mouseY, delta);
        }
        // 建议框定位基 ?chatField.getScreenX()（屏幕坐标），与 input 同坐标空间渲
        g.enableScissor(panelX, panelTop, panelX + panelW, panelTop + panelHeight);
        if (commandSuggestions != null) {
            syncSuggestionGeometry();
            commandSuggestions.render(g, mouseX, mouseY);
        }
        g.disableScissor();
        g.getMatrices().popMatrix();

        // 群聊二级界面（新建群聊 / 群聊设置）的模态层：**画在聊天面板之后**，只覆盖面板矩形
        // （侧边栏在 panelX 左侧，不在遮罩/卡片范围内），卡片在面板内居中。
        // 放在最后 = 一定压在所有面板内容与弹层之上；关闭动画期间 panelX 会滑动，ensureLayout
        // 每帧按当前 panelX/panelW 重算，所以卡片永远贴着面板。
        if (activeGroupModal != null) {
            activeGroupModal.ensureLayout();
            renderPopupWithAnim(g, groupModalOpenStart, groupModalCloseStart, a -> () -> {
                GroupUi.setRenderAlpha(a);
                try {
                    activeGroupModal.render(g, mouseX, mouseY, delta);
                } finally {
                    GroupUi.setRenderAlpha(1f);
                }
            });
        }

        // Spatial 模式下查看器要作为平面全屏叠层绘制（见 ChatBubbleHudOverlay），
        // 不能进入 Spatial 捕获的 3D 屏幕纹理。
        if (!(spatialViewerOverlay && imageViewer.visible)) {
            imageViewer.render(g, textRenderer, mouseX, mouseY, width, height, c());
        }
        if (!imageViewer.visible) spatialViewerOverlay = false;

    }

    /**
     * 每帧把「命令用法提示行」与「指令候选窗」的坐标同步到当前输入框位置。
     *
     * <p>ChatInputSuggestor 只在 {@code show()}（敲字/刷新候选）时算一次
     * {@code x/width} 和候选窗 {@code area}；而侧边栏开合会改变 panelOffset，
     * {@code chatField} 的 x 随之移动。不同步的话，提示行与候选窗会卡在打开侧边栏
     * 之前的位置，于是被侧边栏/面板挡住。
     */
    private void syncSuggestionGeometry() {
        if (commandSuggestions == null) return;
        ChatInputSuggestorAccessor acc = (ChatInputSuggestorAccessor) commandSuggestions;
        int fieldX = chatField.getX();
        int fieldW = chatField.getWidth();
        // 用法提示框与输入框视觉外框左右对齐；原版 fill 会从 x-1 画到 x+w+1，
        // 所以 x 取输入框 x-1、宽度补上光标/展开预留与左右各 1px。
        acc.e33chat$setSuggestX(fieldX - 1);
        acc.e33chat$setSuggestWidth(fieldW + INPUT_CURSOR_RESERVE + INPUT_EDITOR_RESERVE + 2);

        ChatInputSuggestor.SuggestionWindow window = acc.getWindow();
        if (window == null) return;
        net.minecraft.client.util.math.Rect2i area = ((SuggestionWindowAccessor) window).getArea();
        if (area == null) return;
        // 候选框始终贴输入框视觉上沿 1px；用法提示行只在没有候选框/独立绘制时占用空间，
        // 不能因为它存在就把候选框再抬高 12px（用户反馈的“间距巨大”）。
        int newY = suggestionWindowBottom() - area.getHeight();
        if (area.getX() != fieldX) area.setX(fieldX);
        if (area.getY() != newY) area.setY(newY);
    }

    private void renderTitleBar(DrawContext g, int mouseX, int mouseY, float panelAlpha) {
        int ty = titleY;
        int a255 = (int) (255 * panelAlpha);
        // Content (icons/text) alpha follows only the open/close animation       // panelOpacity must not tint it (2.3.7 regression: permanent 80%
        // opacity made icons/text lighter on light themes).
        int c255 = (int) (255 * getAnimProgress());
        ColoredTextureRenderer.drawWithAlpha(g, UiTextureManager.rl(UiElement.TITLE_BAR), panelX, ty, panelW, TITLE_H, panelAlpha);
        ColoredTextureRenderer.drawWithAlpha(g, UiTextureManager.rl(UiElement.DIVIDER), panelX, ty + TITLE_H, panelW, 1, panelAlpha);

        int menuX = panelX + 3;
        int menuY = ty + (TITLE_H - ICON_S) / 2;
        boolean hoverMenu = mouseX >= menuX && mouseX <= menuX + ICON_S && mouseY >= menuY && mouseY <= menuY + ICON_S;
        if (hoverMenu) ColoredTextureRenderer.drawWithAlpha(g, UiTextureManager.rl(UiElement.HOVER_BG), menuX - 1, menuY - 1, ICON_S + 2, ICON_S + 2, panelAlpha);
        drawTextureIconAlpha(g, iconTex("menu"), menuX, menuY, ICON_S, getAnimProgress());

        // 免打扰（DND）按钮：汉堡右侧，与齿轮按钮同尺寸的圆角按钮，启用态为紫色高亮底。
        // 全屏只有这一个月亮按钮，作用对象跟随当前视图（公屏 / 当前私聊对象），
        // 高亮也反映「当前作用对象」的状态——见 dndActiveForCurrentView()。
        drawDndButton(g, iconTex("dnd"), dndButtonX(), dndButtonY(), ICON_S - 1,
            getAnimProgress(), isMouseOverDnd(mouseX, mouseY),
            dndActiveForCurrentView());

        String title = getDisplayTitle();
        int titleW = textRenderer.getWidth(title);
        int titleX = UiLayout.centerX(panelX, panelW, titleW);
        int titleTextY = ty + 4;
        g.drawText(textRenderer, title, titleX, titleTextY, ChatBubbleTheme.alphaBlend(c().textPrimary(), c255), false);

        int closeOuterX = titleCloseOuterX();
        int closeOuterY = titleCloseOuterY();
        if (isGroupConversation()) {
            int gearOuterX = titleGearOuterX();
            boolean hoverGear = mouseX >= gearOuterX && mouseX <= gearOuterX + ICON_S + 1
                && mouseY >= closeOuterY && mouseY <= closeOuterY + ICON_S + 1;
            // 直接复用底栏 drawIconButton 的 15×15 圆角方形（size = ICON_S-1，外圈 pad 1）。
            drawIconButton(g, iconTex("settings"), gearOuterX + 1, closeOuterY + 1, ICON_S - 1,
                getAnimProgress(), hoverGear);
        }

        String time = LocalTime.now().format(TIME_FMT);
        if (client.getWindow().getScaleFactor() <= 2) {
            // 低 GUI 缩放下位图字体不能小数缩放：实测实际 GUI scale=2 时 0.72 倍仍会掉笔画
            // （“13:13” 末位看不清）；GUI scale ≤2 时用原生字号 + 整数坐标居中。
            g.drawText(textRenderer, time, panelX + panelW / 2 - textRenderer.getWidth(time) / 2, ty + 13,
                ChatBubbleTheme.alphaBlend(c().timeColor(), c255), false);
        } else {
            g.getMatrices().pushMatrix();
            g.getMatrices().translate(panelX + panelW / 2f, ty + 14f);
            g.getMatrices().scale(0.72f, 0.72f);
            g.drawText(textRenderer, time, -textRenderer.getWidth(time) / 2, 0,
                ChatBubbleTheme.alphaBlend(c().timeColor(), c255), false);
            g.getMatrices().popMatrix();
        }

        boolean hoverClose = mouseX >= closeOuterX && mouseX <= closeOuterX + ICON_S + 1
            && mouseY >= closeOuterY && mouseY <= closeOuterY + ICON_S + 1;
        drawTitleIconButton(g, closeOuterX, closeOuterY, panelAlpha, hoverClose);
        drawCenteredCloseGlyph(g, textRenderer, closeOuterX + (ICON_S + 1) / 2f,
            closeOuterY + (ICON_S + 1) / 2f, 1.5f,
            ChatBubbleTheme.alphaBlend(c().closeText(), c255));
    }

    /** 标题栏小图标按钮（群视图的齿轮 / 右侧关闭键）的**圆角**底：
     *  外圈 1px 描边（textMuted，圆角 6）+ 内缩 1px 的 inputBg 填充（圆角 5）+
     *  悬停时叠一层 popupHover —— 与底栏 {@code drawIconButton}、免打扰按钮完全同构。
     *  尺寸取 12px（沿用原来方角贴图的 12x12 矩形，命中区域不变）。 */
    private void drawTitleIconButton(DrawContext g, int outerX, int outerY, float alpha, boolean hover) {
        int outer = ICON_S + 1;   // 与底栏图标按钮完全相同的 15×15 外框
        int a255 = (int) (255 * alpha);
        if (a255 <= 2) return;
        int border = ChatBubbleTheme.alphaBlend(c().textMuted(), a255);
        int bg = ChatBubbleTheme.alphaBlend(c().inputBg(), a255);
        RoundRectRenderer.fill(g, outerX, outerY, outerX + outer, outerY + outer, 6f, border);
        RoundRectRenderer.fill(g, outerX + 1, outerY + 1, outerX + outer - 1, outerY + outer - 1, 5f, bg);
        if (hover) {
            RoundRectRenderer.fill(g, outerX + 1, outerY + 1, outerX + outer - 1, outerY + outer - 1, 5f,
                ChatBubbleTheme.alphaBlend(c().popupHover(), a255));
        }
    }

    private int titleCloseOuterX() { return panelX + panelW - 6 - (ICON_S + 1); }
    /** 标题栏按钮统一基线：15px 外框放在 y=5（与侧边栏搜索框同一顶边），
     *  不再用 floor 居中的 y=4，否则侧边栏搜索框和关闭键会差 1px。 */
    private int titleCloseOuterY() { return titleY + (TITLE_H - (ICON_S + 1) + 1) / 2; }
    private int titleGearOuterX() { return titleCloseOuterX() - 4 - (ICON_S + 1); }

    private int titleCloseX() { return panelX + panelW - 6 - TITLE_BTN_W; }
    private int titleCloseY() { return titleY + (TITLE_H - TITLE_BTN_H) / 2; }
    private int titleGearX() { return titleCloseX() - 4 - TITLE_BTN_W; }

    // ==== 群聊：标题栏设置按钮 / 侧边栏「+」按钮 ====

    /** 群聊会话（whisperPartner = "group:<uuid>"）判定。 */
    private boolean isGroupConversation() {
        return ChatMessageStore.isGroupPartner(whisperPartner);
    }

    private UUID currentGroupId() {
        return ChatMessageStore.groupIdFromPartner(whisperPartner);
    }

    private GroupStore.Group currentGroup() {
        return GroupStore.byId(currentGroupId());
    }

    /** 标题栏「设置」按钮命中矩形（与 renderTitleBar 里的绘制同源）。 */
    private boolean isMouseOverGroupSettings(double mx, double my) {
        if (!isGroupConversation()) return false;
        int gx = titleGearOuterX();
        int gy = titleCloseOuterY();
        return mx >= gx && mx <= gx + ICON_S + 1 && my >= gy && my <= gy + ICON_S + 1;
    }

    /** 侧边栏「+」按钮命中（坐标是侧边栏本地坐标，x 从 0 起）。 */
    private boolean isMouseOverGroupAdd(double mx, double my) {
        return mx >= SIDEBAR_ADD_X && mx <= SIDEBAR_ADD_X + SIDEBAR_ADD_S
            && my >= SIDEBAR_ADD_Y && my <= SIDEBAR_ADD_Y + SIDEBAR_ADD_S;
    }

    /** 「+」是否**真的可用**（唯一判定，绘制 / 悬停 / 点击三处共用）：
     *  ① 配置里群聊开关打开；② 服务端装了支持群聊的 E33Chat
     *  （{@link GroupStore#available()} = {@code ClientPlayNetworking.canSend(GroupCreatePayload.ID)}，
     *  旧版服务端没有群聊通道 → false）。任一不满足就置灰、悬停不高亮、点击无响应；
     *  「服务端不支持」这条会由 JOIN 后的本地系统提示说明一次，不靠点击刷屏。 */
    private boolean groupAddUsable() {
        return ChatBubbleClientSetup.config().groupChatEnabledResolved() && GroupStore.available();
    }

    /** 画「+」新建群聊按钮：描边 6 / 内层 5（与本屏其它图标按钮同一套弧度）+ 悬停高亮。
     *  不可用（功能关闭 / 服务端没装或不支持群聊）时整体压暗且不响应悬停。
     *
     *  <p>加号**不用字体字符**（默认字体的 "+" 笔画只有 1px、且基线偏上，在 14~16px 的
     *  圆角按钮里既小又不居中），改成两根 2px 粗的圆角短条几何绘制：
     *  横条 (cx-4..cx+4, cy-1..cy+1)、竖条 (cx-1..cx+1, cy-4..cy+4)，cx/cy 取按钮几何中心，
     *  因此无论按钮多大都严格居中，笔画也够粗。
     *
     *  @param usable 由 {@link #groupAddUsable()} 传入，方法内部不再自行判定（避免两份判定漂移） */
    private void drawGroupAddButton(DrawContext g, int x, int y, int size, float alpha,
                                    boolean hover, boolean usable) {
        int a255 = (int) (255 * alpha);
        if (a255 <= 2) return;
        int border = ChatBubbleTheme.alphaBlend(c().textMuted(), usable ? a255 : a255 / 2);
        int bg = ChatBubbleTheme.alphaBlend(c().inputBg(), usable ? a255 : a255 / 2);
        RoundRectRenderer.fill(g, x, y, x + size, y + size, 6f, border);
        RoundRectRenderer.fill(g, x + 1, y + 1, x + size - 1, y + size - 1, 5f, bg);
        if (hover && usable) {
            RoundRectRenderer.fill(g, x + 1, y + 1, x + size - 1, y + size - 1, 5f,
                ChatBubbleTheme.alphaBlend(c().popupHover(), a255));
        }
        int cx = x + size / 2;
        int cy = y + size / 2;
        int arm = Math.max(3, size / 2 - 3);   // 单侧臂长：16px 按钮 → 5（总长 10，占内区约 7 成）
        int thick = Math.max(1, Math.round(size / 8f));  // 笔画粗细：16px → 2
        int plusColor = ChatBubbleTheme.alphaBlend(usable ? c().textPrimary() : c().textMuted(), a255);
        RoundRectRenderer.fill(g, cx - arm, cy - thick / 2, cx + arm, cy + thick - thick / 2, 1f, plusColor);
        RoundRectRenderer.fill(g, cx - thick / 2, cy - arm, cx + thick - thick / 2, cy + arm, 1f, plusColor);
    }

    /** 当前正在看的群会话已经不存在（被解散 / 被踢 / 已退出）时切回公屏。
     *  由「群聊设置」界面关闭时调用（那里是唯一能触发这些操作的地方）。 */
    public void exitGroupIfGone() {
        if (isGroupConversation() && GroupStore.byId(currentGroupId()) == null) {
            ChatMessageStore.debugLog(() -> "[e33chat] group view closed | group no longer exists | "
                + whisperPartner);
            enterConversation(null);
        }
    }

    /** 点「+」：服务端支持群聊 → 在聊天面板内打开「添加新群聊」**模态层**。
     *  **调用方必须先过 {@link #groupAddUsable()}**（按钮置灰时根本不会走到这里）；
     *  下面两个早退只是「帧与点击之间状态变了」的兜底。 */
    private void openGroupCreate() {
        if (!ChatBubbleClientSetup.config().groupChatEnabledResolved()) {
            client.player.sendMessage(Text.translatable("e33chat.group.disabled"), false);
            return;
        }
        if (!GroupStore.available()) {
            client.player.sendMessage(Text.translatable("e33chat.group.unavailable"), false);
            ChatMessageStore.debugLog("[e33chat] group add declined | server has no e33chat group channels");
            return;
        }
        openGroupModal(new com.niuqu.chatbubble.chat.group.GroupCreateScreen(this));
    }

    // ==== 群聊二级界面的「面板内模态层」宿主 ====
    // 这两个界面（新建群聊 / 群聊设置）以前各是独立 Screen（client.setScreen），会把聊天面板
    // 整块替换掉。现在改成：ChatBubbleScreen 持有唯一的 activeGroupModal，聊天面板照常绘制，
    // 模态卡片只在**面板矩形内**居中画在它上面；所有输入在最前面优先分发给模态层。
    // 具体几何/遮罩/输入约定见 com.niuqu.chatbubble.chat.group.GroupModal。

    /** 当前打开的群聊模态（null = 没有）。同一时刻只有一个：设置页里开"添加玩家"会替换它。 */
    private GroupModal activeGroupModal;
    /** 群聊模态打开/关闭动画起点（与底部弹层共用 popupAnimStyle）。 */
    private long groupModalOpenStart, groupModalCloseStart;

    @Override
    public net.minecraft.client.font.TextRenderer font() {
        return textRenderer;
    }

    /** 模态可用区域左边界 = 聊天面板左边缘（侧边栏在 panelX 左侧，天然不会被覆盖）。 */
    @Override
    public int modalAreaX() {
        return panelX;
    }

    @Override
    public int modalAreaY() {
        return panelTop;
    }

    /** 模态可用区域宽 = 聊天面板宽。 */
    @Override
    public int modalAreaW() {
        return panelW;
    }

    @Override
    public int modalAreaH() {
        return panelHeight;
    }

    /** 打开/替换群聊模态：先布局一次，再通知它自己初始化（聚焦输入框 / 重新拉在线玩家）。 */
    @Override
    public void openGroupModal(GroupModal modal) {
        if (activeGroupModal != null && activeGroupModal != modal) activeGroupModal.onClosed();
        activeGroupModal = modal;
        if (modal != null) {
            modal.ensureLayout();
            modal.onOpened();
            groupModalOpenStart = Util.getMeasuringTimeMs();
            groupModalCloseStart = 0;
        }
        ChatMessageStore.debugLog(() -> "[e33chat] group modal opened | "
            + (modal == null ? "null" : modal.getClass().getSimpleName())
            + " | area=" + panelX + "," + panelW);
    }

    /** 关闭群聊模态：回到普通聊天面板（**不**关聊天界面本身）。
     *  顺手做两件事：① 让模态收尾（取消聚焦/丢弃编辑态）；② 当前群已经不存在
     *  （被解散/被踢/已退出）时把视图切回公屏。 */
    @Override
    public void closeGroupModal() {
        if (activeGroupModal == null || groupModalCloseStart > 0) return;
        groupModalCloseStart = Util.getMeasuringTimeMs();
    }

    /** 关闭动画结束：真正释放模态并恢复聊天输入焦点。 */
    private void finishGroupModalClose() {
        if (activeGroupModal == null || groupModalCloseStart == 0) return;
        if (Util.getMeasuringTimeMs() - groupModalCloseStart < UiTokens.POPUP_CLOSE_MS) return;
        GroupModal previous = activeGroupModal;
        activeGroupModal = null;
        groupModalCloseStart = 0;
        previous.onClosed();
        ChatMessageStore.debugLog("[e33chat] group modal closed | "
            + previous.getClass().getSimpleName());
        exitGroupIfGone();
        if (chatField != null) setFocused(chatField);
    }

    /** 模态层是否打开（输入拦截、绘制顺序都以它为准）。 */
    private boolean groupModalOpen() {
        return activeGroupModal != null;
    }

    private boolean isMouseOverHamburger(double mx, double my) {
        int menuX = panelX + 3;
        int menuY = titleY + (TITLE_H - ICON_S) / 2;
        return mx >= menuX && mx <= menuX + ICON_S && my >= menuY && my <= menuY + ICON_S;
    }

    // ==== 免打扰（DND）按钮 ====
    // 尺寸与底部栏设置（齿轮）按钮完全一致：齿轮用 drawIconButton(..., ICON_S - 1, ...)，
    // 图标 13x13 + 外圈 1px 描边 → 15x15 圆角框（半径 6/5，与本屏其它图标按钮同一套圆角）。
    //
    // 全屏只有这一颗月亮按钮（标题栏、汉堡右侧）。它没有固定语义，而是**按当前视图切换作用对象**：
    //   公屏视图（whisperPartner == null）  → 公屏/系统免打扰（dndEnabled）
    //   私聊视图（whisperPartner != null）  → 当前私聊对象的免打扰（isWhisperDnd(name)）
    // 高亮、点击、系统回执全部走这一对判定，避免"按钮亮的状态和它改的对象不是同一个"。
    // （私聊标题条右侧原来那颗只作用于本私聊的月亮按钮已删除——同一个开关没必要放两处。）

    /** 免打扰月亮图标的「白色剪影」贴图。
     *  dnd.png 在 dark/ 下是纯白 (255,255,255) + alpha 形状，在 light/ 下是深棕 (71,25,0)。
     *  GUI 纹理着色是**乘法**（纹理色 × tint）：白 × 紫 = 准确的紫；深棕 × 紫 ≈ 近黑，
     *  根本读不出"紫"。所以凡是需要染色的场合（玩家行的紫月亮、启用态按钮上的浅色图标）
     *  都取这张白色剪影，**贴图文件本身一个字节都不改**。 */
    private static Identifier dndMaskTex() {
        return Identifier.of("e33chat", "textures/gui/dark/dnd.png");
    }

    /** 玩家列表行里的「该玩家私聊免打扰」紫月亮：没有圆角底，就是纯图标；
     *  颜色随主题（dark 亮紫 / light 蓝紫），透明度跟随侧边栏淡入淡出。 */
    private void drawDndRowIcon(DrawContext g, int x, int y, float alpha) {
        int a = (int) (255 * alpha);
        if (a <= 1) return;
        drawTintedIcon(g, dndMaskTex(), x, y, DND_ROW_ICON,
            ChatBubbleTheme.alphaBlend(theme().dndAccent(), a));
    }

    /** 玩家行头像右下角的「在线/离线」状态点（3px 圆点 + 1px 深色底衬）。
     *  x/y = 彩色圆点左上角；底衬是 5x5 半透明纯黑（正好在圆点外留一圈 1px），
     *  这样白色/浅色头像上也能一眼读出绿点/灰点。两者都用 RoundRectRenderer 的圆角 fill
     *  （3x3 半径 1、5x5 半径 2 —— 该尺寸下等于圆），透明度跟随侧边栏淡入淡出，
     *  否则淡入过程中会冒出一颗"不跟着淡入的点"。
     *  只画在头像区域内：不碰右侧月亮图标、名字截断、行高，也不参与任何命中测试。 */
    private void drawSidebarStatusDot(DrawContext g, int x, int y, boolean online, float alpha) {
        int a = (int) (255 * alpha);
        if (a <= 1) return;
        RoundRectRenderer.fill(g, x - 1, y - 1, x + 4, y + 4, 2.5f,
            ChatBubbleTheme.alphaBlend(0xFF000000, (int) (SIDEBAR_DOT_RING_ALPHA * alpha)));
        RoundRectRenderer.fill(g, x, y, x + 3, y + 3, 2f,
            ChatBubbleTheme.alphaBlend(online ? SIDEBAR_DOT_ONLINE_COLOR : SIDEBAR_DOT_OFFLINE_COLOR, a));
    }

    /** 免打扰按钮左上角 X：紧跟汉堡按钮右侧（汉堡起于 panelX+3、宽 ICON_S，再留 4px 间隙）。 */
    private int dndButtonX() { return panelX + 3 + ICON_S + 4; }

    /** 免打扰按钮左上角 Y：与汉堡按钮同一条基线（TITLE_H 内居中 ICON_S）。 */
    private int dndButtonY() { return titleY + (TITLE_H - ICON_S) / 2; }

    private boolean isMouseOverDnd(double mx, double my) {
        int bx = dndButtonX() - 1, by = dndButtonY() - 1;
        int s = ICON_S - 1 + 2;   // 图标尺寸（= 齿轮）+ 两侧各 1px 描边
        return mx >= bx && mx <= bx + s && my >= by && my <= by + s;
    }

    /** 当前视图下免打扰是否已开启：公屏视图看公屏开关，私聊视图看「这个对象」的开关，
     *  群聊视图看「这个群」的本地开关（{@link GroupStore#isDnd}）。
     *  按钮高亮与点击分流共用它，保证画的亮态就是点下去会改的那个对象。 */
    private boolean dndActiveForCurrentView() {
        if (isGroupConversation()) {
            UUID gid = currentGroupId();
            return gid != null && GroupStore.isDnd(gid);
        }
        String partner = whisperPartner;
        return partner == null
            ? ChatBubbleClientSetup.config().dndEnabled()
            : ChatBubbleClientSetup.config().isWhisperDnd(partner);
    }

    /** 点击分流：按当前视图把这次切换派给「公屏」/「当前私聊对象」/「当前群聊」。
     *  三边的系统回执分别在 togglePublicDnd / toggleWhisperDnd / toggleGroupDnd 里插入，
     *  文案与作用对象一致。 */
    private void toggleDndForCurrentView() {
        if (isGroupConversation()) {
            toggleGroupDnd();
            return;
        }
        if (whisperPartner == null) togglePublicDnd();
        else toggleWhisperDnd();
    }

    /** 切换「当前群聊」的免打扰（客户端本地开关，落盘在 config/e33chat/group-dnd.txt）。
     *  开启后该群：不弹「[群聊]」横幅、不出非 @ 提示音、新消息静默入列表；
     *  **未读照常累计、侧边栏红点照常亮**（与私聊 DND 同一口径，月亮与红点可共存）。
     *  **例外**：群里有人 @我 时横幅照弹（@ 优先级高于免打扰，见 GroupStore.receiveMessage）。
     *  再点一次关闭即恢复。**只影响这一个群**，公屏与私聊开关互不干扰。
     *  按钮的紫底高亮由 {@link #dndActiveForCurrentView()} 反映；侧边栏该群行**群名之前**
     *  额外画一颗紫月亮（见 renderGroupRow），关掉即消失。 */
    private void toggleGroupDnd() {
        UUID gid = currentGroupId();
        if (gid == null) return;
        final String partner = whisperPartner;
        boolean next = !GroupStore.isDnd(gid);
        GroupStore.setDnd(gid, next);
        ChatMessageStore.addLocalNotice(
            Text.translatable(next ? "e33chat.dnd.group.on" : "e33chat.dnd.group.off"), partner);
        scrollToBottom = true;
        ChatMessageStore.debugLog(() -> "[e33chat] Group DND toggled | group=" + gid
            + " | enabled=" + next);
    }

    /** 免打扰按钮：与 drawIconButton 同尺寸/同圆角/同描边。
     *  - **启用态**：整块换成紫色（描边 = 主题免打扰紫，内层 = 深一档的紫填充），图标改用
     *    白色剪影（浅色主题的深棕月亮压在紫底上会糊掉）。紫色与选中行的强调色刻意不同，
     *    "我静音了" 与 "我正看着这条会话" 不会混。
     *  - **未启用态**：与其它图标按钮完全一致（textMuted 描边 + inputBg 内层 + 悬停 popupHover）。 */
    private void drawDndButton(DrawContext g, Identifier tex, int x, int y, int size,
                               float alpha, boolean hover, boolean active) {
        int a255 = (int) (255 * alpha);
        int pad = 1;
        int bx = x - pad, by = y - pad, bw = size + pad * 2, bh = size + pad * 2;
        if (bw <= 0 || bh <= 0) return;
        ChatBubbleTheme th = theme();
        int purpleBorder = th.dndAccent();
        int purpleFill = th.dndFill();
        int border = ChatBubbleTheme.alphaBlend(active ? purpleBorder : c().textMuted(), a255);
        int bg = ChatBubbleTheme.alphaBlend(active ? purpleFill : c().inputBg(), a255);
        // 圆角描边环：描边色圆角底 + 内缩 1px 的背景色圆角（与设置/表情/发送按钮同构）
        RoundRectRenderer.fill(g, bx, by, bx + bw, by + bh, 6f, border);
        RoundRectRenderer.fill(g, bx + 1, by + 1, bx + bw - 1, by + bh - 1, 5f, bg);
        if (hover) {
            // 启用态的 hover 用一层 27% 的白提亮（紫底不会被浅色 popupHover 洗掉）；
            // 未启用态照旧用 popupHover，与其它按钮的悬停观感一致。
            int hoverColor = active
                ? ChatBubbleTheme.alphaBlend(0xFFFFFFFF, (int) (0x44 * alpha))
                : ChatBubbleTheme.alphaBlend(c().popupHover(), a255);
            RoundRectRenderer.fill(g, bx + 1, by + 1, bx + bw - 1, by + bh - 1, 5f, hoverColor);
        }
        if (active) {
            drawTintedIcon(g, dndMaskTex(), x, y, size, ChatBubbleTheme.alphaBlend(0xFFFFFFFF, a255));
        } else {
            drawTextureIconAlpha(g, tex, x, y, size, alpha);
        }
    }

    /** 切换**公屏/系统**免打扰：写回配置（持久化）+ 往消息列表插一条系统回执。
     *  只在公屏视图下由 toggleDndForCurrentView 派发到这里；私聊是否免打扰由每个对话对象
     *  自己的开关决定（同一个月亮按钮在私聊视图下会派到 toggleWhisperDnd）。
     *  @提及/引用不受任何免打扰影响。 */
    private void togglePublicDnd() {
        boolean next = !ChatBubbleClientSetup.config().dndEnabled();
        ChatBubbleClientSetup.saveConfig(ChatBubbleClientSetup.config().withDndEnabled(next));
        ChatMessageStore.addLocalNotice(
            Text.translatable(next ? "e33chat.dnd.on" : "e33chat.dnd.off"), whisperPartner);
        scrollToBottom = true;
        ChatMessageStore.debugLog(() -> "[e33chat] Public DND toggled | enabled=" + next
            + " | whisperView=" + whisperPartner);
    }

    // ==== 私聊免打扰（按会话独立）的切换逻辑 ====
    // 这里不再有独立的按钮/命中区域：标题栏那颗月亮按钮在私聊视图下就是「本私聊」的开关
    // （见 toggleDndForCurrentView），所以只保留切换动作本身。

    /** 切换「当前私聊对象」的免打扰：写回配置（持久化）+ 在这条私聊里插一条系统回执。
     *  只影响这一个私聊：它的横幅与提示音静默，公屏/别的私聊不受影响；
     *  @提及/引用照旧穿透。 */
    private void toggleWhisperDnd() {
        if (whisperPartner == null) return;
        final String partner = whisperPartner;
        boolean next = !ChatBubbleClientSetup.config().isWhisperDnd(partner);
        ChatBubbleClientSetup.saveConfig(ChatBubbleClientSetup.config().withWhisperDnd(partner, next));
        ChatMessageStore.addLocalNotice(
            Text.translatable(next ? "e33chat.dnd.whisper.on" : "e33chat.dnd.whisper.off", partner), partner);
        scrollToBottom = true;
        ChatMessageStore.debugLog(() -> "[e33chat] Whisper DND toggled | partner=" + partner
            + " | enabled=" + next);
    }



    /** 进入某个会话：{@code partner == null} = 公屏，否则 = 与 partner 的私聊。
     *  这是「切换当前会话」的**唯一入口**：设置 whisperPartner、清该私聊的未读、清侧边栏
     *  过滤/滚动、下一帧落到新会话底部，私聊时再按需插一条「本服未装 E33Chat」的提示。
     *  侧边栏「公屏」行与侧边栏玩家行都走这里（3.0.2 起头像右键改成了互动动作菜单，
     *  不再有「私聊」入口），避免以后新增入口时漏掉提示。 */
    private void enterConversation(String partner) {
        whisperPartner = partner;
        // 切换会话必须清掉已选动作：动作消息的 scope 按当前会话推导，
        // 否则「在私聊选好动作 → 切到公屏 → 发送」会变成公屏广播（跨会话串台）。
        clearPendingAction();
        if (partner != null) {
            ChatMessageStore.clearUnreadWhisper(partner);
            // 群聊会话不做「本服未装 E33Chat」的私聊提示（群聊能不能用由「+」按钮统一判定）
            if (!ChatMessageStore.isGroupPartner(partner)) notifyWhisperUnavailableIfNeeded(partner);
        }
        beginConversationSwitch();
        setFocused(chatField);
        scrollToBottom = true;
    }

    /** 服务器没装 E33Chat 时的私聊提示：每个私聊会话在本次连接内只插一条（去重表在
     *  {@link ChatBubbleClientSetup}，连接边界清空；名字去掉 § 色码后小写归一化）。
     *  走 addLocalNotice —— 不计未读、不弹横幅、不发声、不置 historyDirty。
     *  状态还是 UNKNOWN（首次入服 / 探测失败 / 单机）时**不提示**：宁可晚一点，也不误报。 */
    private void notifyWhisperUnavailableIfNeeded(String partner) {
        if (!ChatBubbleClientSetup.claimWhisperUnavailableNotice(partner)) return;
        ChatMessageStore.addLocalNotice(Text.translatable("e33chat.whisper.unavailable"), partner);
        ChatMessageStore.debugLog(() ->
            "[e33chat] whisper notice inserted (server has no E33Chat) | partner=" + partner);
    }

    /** 切换私聊/公共频道的统一收尾：搜索框只在真有内容时清空 + 下一帧直接落到新会话底部。
     *  注意 TextFieldWidget.setText 不比较新旧文本、永远回调 changedListener，
     *  而侧边栏搜索框的监听器会把 sidebarScrollOffset 归零 —— 于是"点一下玩家行、
     *  玩家列表瞬间跳回顶部"。这里先判空，避免那次无意义的归零。 */
    private void beginConversationSwitch() {
        boolean clearedFilter = false;
        if (sidebarSearchBox != null && !sidebarSearchBox.getText().isEmpty()) {
            sidebarSearchBox.setText("");
            clearedFilter = true;
        }
        // 真的清掉了过滤词 → 玩家行从"过滤后的 N 行"突增成"全部"，旧偏移对新列表没有
        // 意义：显式归零（不依赖 changedListener 的副作用），否则列表会停在中段、
        // 首行被 scissor 裁掉半截。
        if (clearedFilter) sidebarScrollOffset = 0;
        // 没清过滤词时列表内容不变，只做夹紧：人数/可见高度可能已经变了，别留着越界偏移。
        clampSidebarScroll();
        scrollSnapPending = true;
        scrollAnimActive = false;
    }

    private void renderMessages(DrawContext g, int mouseX, int mouseY) {
        msgHeightCache.clear();
        int imgVersion = ImageLoader.version();
        if (imgVersion != lastImageVersion) {
            lastImageVersion = imgVersion;
            imageParseCache.clear();
        }
        bubbleRects.clear();
        imageHits.clear();
        textBubbleRects.clear();
        inviteButtons.clear();
        clickableSpans.clear();
        quoteRects.clear();
        textSpans.clear();
        List<ChatMessageStore.ChatMessage> messages;
        if (whisperPartner != null) {
            messages = ChatMessageStore.getWhisperMessages(whisperPartner);
        } else {
            messages = ChatMessageStore.getPublicMessages();
        }
        // 私聊视图顶部那条紫色「私聊 · 对象名」横条已整条删除：消息区直接从 msgTop 开始，
        // 不再有 14px 的顶部预留（原来的 indicatorH，绘制/底色/文字/预留高度一起删）。
        // 因此 effectiveMsgTop == msgTop，滚动范围/裁剪区/滚动条轨道都和公屏视图完全一致，
        // 顶部不会留下一条空白带。私聊对象名仍在标题栏显示（getDisplayTitle()），不受影响。

        if (messages.isEmpty()) {
            // 空会话没有可滚动内容：丢弃这一次吸附请求，并把上一会话的滚动状态归零，
            // 免得 maxScroll/scrollOffset 停留在旧会话的值上。
            scrollSnapPending = false;
            scrollOffset = 0; maxScroll = 0; scrollToBottom = false; scrollAnimActive = false;
            return;
        }

        int effectiveMsgTop = msgTop;
        int effectiveMsgBottom = newMessageCount > 0 ? barTop - NOTIF_H - 1 : msgBottom;
        int areaH = effectiveMsgBottom - effectiveMsgTop;

        String lastKey = null;
        ChatMessageStore.ChatMessage prevMsg = null;
        int totalH = 0;
        for (var msg : messages) {
            if (!msg.isSystem()) {
                String key = timeKey(msg.time());
                if (lastKey == null || !key.equals(lastKey)) {
                    lastKey = key;
                    totalH += TIME_SEP_H + Appearance.messageGap();
                    prevMsg = null;
                }
            }
            if (prevMsg != null) totalH += Appearance.messageGap();
            totalH += getMsgHeight(msg);
            prevMsg = msg;
        }
        // 底部内边距（最新消息与输入栏的间隙
        totalH += BOTTOM_MESSAGE_PAD;
        int prevMaxScroll = maxScroll;
        maxScroll = Math.max(0, totalH - areaH);
        this.messageTotalH = totalH;

        boolean wasAtBottom = scrollOffset >= prevMaxScroll - 2;

        String playerName = client.player != null ? client.player.getName().getString() : "";
        int currentMsgCount = messages.size();
        if (wasAtBottom) {
            newMessageCount = 0; hasNewMentionOrQuote = false;
            latestMentionIndex = -1; lastSeenMessageCount = currentMsgCount;
        } else if (currentMsgCount > lastSeenMessageCount) {
            for (int i = lastSeenMessageCount; i < currentMsgCount; i++) {
                var msg = messages.get(i);
                if (msg == null) continue;
                newMessageCount++;
                if (msg.content().getString().contains("@" + playerName)) {
                    hasNewMentionOrQuote = true; latestMentionIndex = i;
                }
                if (msg.replySender() != null && msg.replySender().equals(playerName)) {
                    hasNewMentionOrQuote = true;
                    if (i > latestMentionIndex) latestMentionIndex = i;
                }
            }
            lastSeenMessageCount = currentMsgCount;
        }

        if (firstRender || scrollSnapPending) {
            scrollOffset = maxScroll; scrollToBottom = false; firstRender = false; scrollAnimActive = false;
            scrollSnapPending = false;
        } else if (scrollAnimActive) {
            float t = Animation.progress(scrollAnimStart, scrollAnimDuration, false);
            scrollOffset = Math.round(scrollAnimFrom + (scrollAnimTo - scrollAnimFrom) * t);
            if (t >= 1.0f) { scrollOffset = Math.round(scrollAnimTo); scrollAnimActive = false; }
        } else if (scrollToBottom || wasAtBottom) {
            float newTarget = maxScroll;
            if (Math.abs(scrollOffset - newTarget) <= 3) {
                scrollOffset = Math.round(newTarget); scrollToBottom = false;
            } else {
                lastScrollTime = Util.getMeasuringTimeMs();
                scrollAnimFrom = scrollOffset; scrollAnimTo = newTarget;
                scrollAnimStart = Util.getMeasuringTimeMs(); scrollAnimDuration = 150; scrollAnimActive = true;
            }
        }
        scrollOffset = MathHelper.clamp(scrollOffset, 0, maxScroll);

        // 引用跳转后连 ?3 帧的 scrollOffset：判断是否被「自动到 ?/ 滚动动画」覆盖
// 只有刚跳转过才有值，点一次只 ?3 行，不会每帧刷屏
if (quoteJumpFrameLogs > 0) {
            int n = 4 - quoteJumpFrameLogs;
            quoteJumpFrameLogs--;
            quoteJumpLog(() -> "[e33chat] QUOTEJUMP | AFTER-FRAME" + n + " | scrollOffset=" + scrollOffset
                + " maxScroll=" + maxScroll + " wasAtBottom=" + wasAtBottom
                + " animActive=" + scrollAnimActive + " scrollToBottom=" + scrollToBottom);
        }

        g.enableScissor(panelX, effectiveMsgTop, panelX + panelW, effectiveMsgBottom);

        List<ChatMessageStore.ChatMessage> fullList = ChatMessageStore.getMessages();
        int fullIdx = 0;
        while (fullIdx < fullList.size() && fullList.get(fullIdx) != messages.get(0)) fullIdx++;

        int contentY = 0;
        lastKey = null;
        ChatMessageStore.ChatMessage prevRenderMsg = null;
        for (int i = 0; i < messages.size(); i++) {
            var msg = messages.get(i);
            while (fullIdx < fullList.size() && fullList.get(fullIdx) != msg) fullIdx++;

            if (!msg.isSystem()) {
                String key = timeKey(msg.time());
                if (lastKey == null || !key.equals(lastKey)) {
                    lastKey = key;
                    int ssy = effectiveMsgTop + contentY - scrollOffset;
                    if (ssy + TIME_SEP_H > effectiveMsgTop && ssy < effectiveMsgBottom)
                        renderTimeSeparator(g, msg.time(), ssy);
                    contentY += TIME_SEP_H + Appearance.messageGap();
                    prevRenderMsg = null;
                }
            }

            int h = getMsgHeight(msg);
            if (prevRenderMsg != null) contentY += Appearance.messageGap();
            int screenY = effectiveMsgTop + contentY - scrollOffset;
            // showAvatar 必须用“上一条消息”比较；先赋 ?prevRenderMsg 再比会恒自比 ?.3.16 回归
boolean showAvatar = !(ChatBubbleClientSetup.config().hideRepeatedAvatars() != null
                && ChatBubbleClientSetup.config().hideRepeatedAvatars()
                && MessageGrouping.isSameGroup(prevRenderMsg, msg));
            contentY += h;
            prevRenderMsg = msg;

            if (screenY + h <= effectiveMsgTop || screenY >= effectiveMsgBottom) { fullIdx++; continue; }

            // New-message enter animation, staggered 40ms per message from the
            // tail (250ms window, keyed on msg.time()).
            // SLIDE: slide in horizontally  ?own bubbles from right to left,
            // others from left to right  ?plus fade. FADE: pure fade, no
            // displacement. ZOOM: scale in around the bubble center with overshoot.
            float mAlpha = 1f;
            int mDx = 0;
            int mDy = 0;
            float mScale = 1f;
            if (ChatBubbleClientSetup.config().animationEnabled()) {
                AnimationStyle mstyle = AnimationStyle.parse(ChatBubbleClientSetup.config().messageAnimStyle());
                if (mstyle != AnimationStyle.NONE) {
                    int tailIdx = messages.size() - 1 - i;
                    // msg.time() is epoch millis (System.currentTimeMillis), so the
                    // "now" side must use the same clock  ?the MC render clock is
                    // nanoTime-based and subtracting it yields a huge negative raw.
                    float raw = (float) (System.currentTimeMillis() - msg.time() - tailIdx * 40L) / 250f;
                    if (raw < 1f) {
                        float curve = Animation.styleCurve(mstyle, raw);
                        mAlpha = curve;
                        switch (mstyle) {
                            case SLIDE -> mDx = Math.round((1f - curve) * 40f) * (msg.isOwn() ? 1 : -1);
                            case FADE -> { /* pure fade, no displacement */ }
                            case ZOOM -> mScale = 0.8f + 0.2f * Animation.easeOutBack(curve);
                            default -> { }
                        }
                    }
                }
            }
            g.getMatrices().pushMatrix();
            g.getMatrices().translate(mDx, mDy);
            if (mScale != 1f) {
                // Bubble top-left for the ZOOM pivot (mirrors renderBubble's layout incl. bubble_size)
                float bs = Appearance.bubbleScale(textRenderer.fontHeight);
                int zMaxW = panelW - Appearance.avatarSize() - PAD * 2 - BUBBLE_PAD_X * 2 - 16;
                int zW = 0;
                for (var zl : wrapContent(msg.content(), Appearance.bubbleWrapWidth(zMaxW, textRenderer.fontHeight)))
                    zW = Math.max(zW, textRenderer.getWidth(zl));
                int zBubbleW = (int)((zW + BUBBLE_PAD_X * 2) * bs);
                int zBubbleX = msg.isOwn()
                    ? panelX + panelW - PAD - Appearance.avatarSize() - 4 - zBubbleW
                    : panelX + PAD + Appearance.avatarSize() + 4;
                int zBubbleY = screenY + NAME_H;
                g.getMatrices().translate(zBubbleX + zBubbleW / 2f, zBubbleY);
                g.getMatrices().scale(mScale, mScale);
                g.getMatrices().translate(-(zBubbleX + zBubbleW / 2f), -zBubbleY);
            }
            renderBubble(g, msg, fullIdx, screenY, mouseX, mouseY, mAlpha, showAvatar);
            g.getMatrices().popMatrix();
            // 引用跳转高亮：整条消息盖一层临时圆角底色，1.7s 淡出（纯提示，不参与命中
            renderQuoteFlash(g, msg, screenY, h);
            fullIdx++;
        }
        renderScrollbar(g, mouseX, mouseY, effectiveMsgBottom);
        g.disableScissor();
    }

    private void renderScrollbar(DrawContext g, int mouseX, int mouseY, int effectiveMsgBottom) {
        if (maxScroll <= 0) return;
        boolean inZone = mouseX >= panelX + panelW - SCROLLBAR_HOVER_ZONE
            && mouseX <= panelX + panelW && mouseY >= msgTop && mouseY < effectiveMsgBottom;
        boolean recentlyScrolled = Util.getMeasuringTimeMs() - lastScrollTime < 1000;
        float target = (inZone || scrollbarDragging || recentlyScrolled) ? 1f : 0f;
        scrollbarAlpha = Animation.lerpTo(scrollbarAlpha, target, 0.15f, 0.005f);
        if (scrollbarAlpha <= 0.005f && !scrollbarDragging) return;

        int trackX = panelX + panelW - SCROLLBAR_WIDTH;
        int trackTop = msgTop;
        int trackBottom = effectiveMsgBottom;
        int trackH = trackBottom - trackTop;

        // 纯色填充替代 drawWithAlpha：绕开消息路径 blend/flush 污染
        //  ?844270a 同机制：上游 drawWithAlpha  ?scrollbar 渐显只显最后一帧）
        g.fill(trackX, trackTop, trackX + SCROLLBAR_WIDTH, trackBottom,
            ChatBubbleTheme.alphaBlend(c().scrollbar(), (int) (0x1A * scrollbarAlpha)));

        int thumbH = Math.max(MIN_THUMB_H, (int) ((long) trackH * trackH / messageTotalH));
        thumbH = Math.min(thumbH, trackH);
        int travelRange = trackH - thumbH;
        int thumbY = trackTop + (int) ((long) scrollOffset * travelRange / maxScroll);

        boolean hovering = !scrollbarDragging
            && mouseX >= trackX && mouseX < trackX + SCROLLBAR_WIDTH
            && mouseY >= thumbY && mouseY < thumbY + thumbH;
        scrollbarHovered = hovering || scrollbarDragging;

        float thumbBase = scrollbarDragging ? 0xAA : scrollbarHovered ? 0x88 : 0x66;
        g.fill(trackX, thumbY, trackX + SCROLLBAR_WIDTH, thumbY + thumbH,
            ChatBubbleTheme.alphaBlend(c().scrollbar(), (int) (thumbBase * scrollbarAlpha)));
    }

    private void renderTimeSeparator(DrawContext g, long timeMillis, int y) {
        String text = ChatMessageStore.formatTime(timeMillis);
        int tw = textRenderer.getWidth(text);
        int tx = UiLayout.centerX(panelX, panelW, tw);
        RoundRectRenderer.fill(g, tx - 6, y + 2, tx + tw + 6, y + TIME_SEP_H - 2, 6f,
            ChatBubbleTheme.alphaBlend(c().toastBg(), 0x44));
        g.drawText(textRenderer, text, tx, y + 3, c().timeColor(), false);
    }

    /** 计算一行文字去掉尾部空白后的宽度：图片消息的 CICode 被剥掉后会留下每张图一个空格，
     *  若按原始行宽算气泡，带 N 张图就会多出 N 个空格的空白（用户反馈的“文字后面一段空白”）。 */
    private int textWidthNoTrailingSpace(net.minecraft.text.OrderedText line) {
        StringBuilder sb = new StringBuilder();
        line.accept((index, style, codePoint) -> {
            sb.appendCodePoint(codePoint);
            return true;
        });
        int end = sb.length();
        while (end > 0 && Character.isWhitespace(sb.charAt(end - 1))) end--;
        return textRenderer.getWidth(sb.substring(0, end));
    }

    private List<OrderedText> wrapContent(Text c, int width) {
        List<Text> paras = new ArrayList<>();
        MutableText[] cur = { Text.empty() };
        c.visit((style, text) -> {
            int start = 0;
            for (int i = 0; i < text.length(); i++) {
                if (text.charAt(i) == '\n') {
                    if (i > start) cur[0].append(Text.literal(text.substring(start, i)).fillStyle(style));
                    paras.add(cur[0]);
                    cur[0] = Text.empty();
                    start = i + 1;
                }
            }
            if (start < text.length()) cur[0].append(Text.literal(text.substring(start)).fillStyle(style));
            return Optional.empty();
        }, Style.EMPTY);
        paras.add(cur[0]);
        while (!paras.isEmpty() && paras.get(0).getString().isEmpty()) paras.remove(0);
        while (!paras.isEmpty() && paras.get(paras.size() - 1).getString().isEmpty()) paras.remove(paras.size() - 1);
        List<OrderedText> out = new ArrayList<>();
        for (Text p : paras) out.addAll(textRenderer.wrapLines(p, width));
        if (out.isEmpty()) out.addAll(textRenderer.wrapLines(c, width));
        return out;
    }

    private boolean isPanelSliding() {
        return ChatBubbleClientSetup.config().animationEnabled() && getAnimProgress() < 1.0f;
    }

    private int currentPanelOffset() {
        if (AnimationStyle.parse(ChatBubbleClientSetup.config().panelAnimStyle()) != AnimationStyle.SLIDE)
            return 0; // FADE/ZOOM/NONE have no horizontal displacement
        float anim = getAnimProgress();
        int moveDist;
        if (sidebarOpen) {
            moveDist = closing ? panelW : SIDEBAR_W;
        } else {
            moveDist = panelW;
        }
        return (int) ((anim - 1.0f) * moveDist);
    }

    private int getMsgHeight(ChatMessageStore.ChatMessage msg) {
        Integer cached = msgHeightCache.get(msg);
        if (cached != null) return cached;
        int h;
        if (msg.isSystem()) {
            List<OrderedText> lines = wrapContent(msg.content(), panelW - PAD * 2 - 20);
            h = lines.size() * textRenderer.fontHeight + 4;
            // 第 4 轮：进群邀请消息在正文下面还有一行按钮（接受 / 拒绝），高度要一起算进去，
            // 否则按钮会画到下一条消息上（滚动范围也跟着不对）。
            if (GroupInvites.of(msg) != null) h += INVITE_ROW_GAP + INVITE_BTN_H;
        } else {
            int bubbleMaxW = panelW - Appearance.avatarSize() - PAD * 2 - BUBBLE_PAD_X * 2 - 16;
            BracketCodec.ParseResult parsed = parseImages(msg);
            if (!parsed.images().isEmpty()
                    && parsed.images().stream().allMatch(BracketCodec.ImageRef::emote)
                    && parsed.textWithoutImages().getString().isBlank()) {
                // 与图片消息同一套间距：高度 = 名字行 + 实际显示高度 + 2。
                // 不再额外加底部留白（之前 +8 导致连续表情离得太远）。
                int emoteH = 0;
                for (var ref : parsed.images()) emoteH += emoteEdgeHeight(ref.url()) + 2;
                h = NAME_H + emoteH;
                msgHeightCache.put(msg, h);
                return h;
            }
            if (!parsed.images().isEmpty()) {
                List<OrderedText> imgLines = wrapContent(parsed.textWithoutImages(), bubbleMaxW);
                int textH = imgLines.isEmpty() || parsed.textWithoutImages().getString().isBlank() ? 0
                    : imgLines.size() * textRenderer.fontHeight + BUBBLE_PAD_Y * 2 + 2;
                int imgH = 0;
                for (var ref : parsed.images()) imgH += imageEdgeHeight(ref.url()) + IMAGE_STACK_GAP;
                h = NAME_H + textH + imgH;
                if (msg.replyContent() != null) h += textRenderer.fontHeight + 7;
                msgHeightCache.put(msg, h);
                return h;
            }
            float s = Appearance.bubbleScale(textRenderer.fontHeight);
            List<OrderedText> lines = wrapContent(parsed.textWithoutImages(), Appearance.bubbleWrapWidth(bubbleMaxW, textRenderer.fontHeight));
            double contentH = lines.size() * textRenderer.fontHeight + BUBBLE_PAD_Y * 2;
            if (msg.replyContent() != null) contentH += textRenderer.fontHeight + 7;
            h = NAME_H + (int) (contentH * s);
        }
        msgHeightCache.put(msg, h);
        return h;
    }

    private BracketCodec.ParseResult parseImages(ChatMessageStore.ChatMessage msg) {
        if (!ChatBubbleClientSetup.config().receiveImages()) {
            // Receiving disabled: bracket codes render as a plain-text
            // placeholder, never downloaded (the flood limiter stays untouched).
            return new BracketCodec.ParseResult(
                BracketCodec.toPlaceholderText(msg.content()), java.util.List.of());
        }
        BracketCodec.ParseResult cached = imageParseCache.get(msg);
        if (cached != null) return cached;
        cached = BracketCodec.parseOrExtract(msg.content());
        imageParseCache.put(msg, cached);
        return cached;
    }

    /** Height in px for one bubble-less image (state-dependent, panel-clamped, never upscaled). */
    private int imageDisplayMaxWidth() {
        int usable = Math.max(80, panelW - Appearance.avatarSize() - PAD * 2 - 16);
        int guiScale = Math.max(1, (int) Math.round(client.getWindow().getScaleFactor()));
        int cap = Math.min(IMAGE_MAX_GUI, Math.max(80, IMAGE_MAX_PHYSICAL / guiScale));
        return Math.min(usable, cap);
    }

    /** 表情在聊天里实际占用的高度（与 renderEmoteMessage 的 maxE/ratio 完全同源）。 */
    private int emoteEdgeHeight(String url) {
        int maxE = Math.max(16, Math.min(EMOTE_MAX_SIZE,
            panelW - Appearance.avatarSize() - PAD * 2 - 16));
        ImageEntry entry = ImageLoader.getOrLoad(url);
        if (entry != null && entry.state() == ImageEntry.State.LOADED
            && entry.width() > 0 && entry.height() > 0) {
            float ratio = Math.min((float) maxE / entry.width(),
                (float) maxE / entry.height());
            ratio = Math.min(1f, ratio);
            return Math.max(1, (int) (entry.height() * ratio));
        }
        return maxE;
    }

    private int imageEdgeHeight(String url) {
        int maxW = imageDisplayMaxWidth();
        ImageEntry entry = ImageLoader.getOrLoad(url);
        if (entry != null && entry.state() == ImageEntry.State.LOADED
                && entry.width() > 0 && entry.height() > 0) {
            float ratio = Math.min((float) maxW / entry.width(),
                (float) maxW / entry.height());
            ratio = Math.min(1f, ratio);
            return Math.max(1, (int) (entry.height() * ratio));
        }
        return maxW;
    }

    /** 自己的气泡文字色：留空 / auto / 旧默认白 = 按气泡底色明暗自动取黑/白。 */
    private int ownBubbleFg(int bg) {
        String v = ChatBubbleClientSetup.config().ownTextColor();
        if (v == null || v.isBlank() || v.equalsIgnoreCase("auto") || v.equalsIgnoreCase("#FFFFFF")) {
            return isLightColor(bg) ? c().textPrimary() : 0xFFFFFFFF;
        }
        return ChatBubbleConfig.parseHexColor(v, 0xFFFFFFFF);
    }

    private static boolean isLightColor(int argb) {
        double l = 0.2126 * ((argb >> 16) & 255) + 0.7152 * ((argb >> 8) & 255) + 0.0722 * (argb & 255);
        return l > 140;
    }

    /** 自己的气泡底色：留空 / auto / 旧默认蓝 = 跟随主题强调色，否则用用户自定义 HEX。 */
    private int ownBubbleBg() {
        String v = ChatBubbleClientSetup.config().ownBubbleColor();
        if (v == null || v.isBlank() || v.equalsIgnoreCase("auto") || v.equalsIgnoreCase("#1E90FF")) {
            // 主题强调色与面板的混合：既跟着主题走，又不会和面板底色撞在一起
            return c().iconHover();
        }
        return ChatBubbleConfig.parseHexColor(v, c().iconHover());
    }

    private void renderBubble(DrawContext g, ChatMessageStore.ChatMessage msg, int index, int baseY, int mouseX, int mouseY, float alpha, boolean showAvatar) {
        if (msg.isSystem()) {
            // 第 4 轮：进群邀请（私聊里的系统消息）→ 正文 + 「接受 / 拒绝」按钮
            GroupInvites.Invite invite = GroupInvites.of(msg);
            if (invite != null) {
                renderInviteNotice(g, msg, invite, index, baseY, mouseX, mouseY, alpha);
                return;
            }
            List<OrderedText> lines = wrapContent(msg.content(), panelW - PAD * 2 - 20);
            int yy = baseY + 2;
            Style fb = findRootClickStyle(msg.content());
            int sysColor = ChatBubbleTheme.alphaBlend(c().systemText(), (int)(255 * alpha));
            int sysTextW = 0;
            for (var l : lines) sysTextW = Math.max(sysTextW, textRenderer.getWidth(l));
            drawSystemBg(g, sysTextW, baseY, lines.size() * textRenderer.fontHeight + 4, alpha);
            // 系统消息没有气泡，但同样要能被右键（右键菜单对系统消息只给「复制」）：
            // 补一条与玩家气泡同一套的命中矩形（第 5 项是全量列表下标）。左键的两个
            // 命中循环（头像 @ / 头像菜单）都会先跳过 isSystem，所以不会被这条矩形影响。
            bubbleRects.add(new int[]{panelX + PAD, baseY, panelW - PAD * 2,
                lines.size() * textRenderer.fontHeight + 4, index});
            int sysLi = 0;
            for (var line : lines) {
                int lw = textRenderer.getWidth(line);
                // 每一行都注册成可选中的 span（KIND_SYSTEM）：Ctrl+C 走的是
                // ChatTextSelection.copyText(textSpans)，没有 span 就永远复制不出来。
                // 系统消息居中、坐标已是屏幕空间，不需要矩阵回填。
                renderLineWithClicks(g, line, panelX + (panelW - lw) / 2, yy, sysColor, fb,
                    index, sysLi, TextSpan.KIND_SYSTEM, 1f);
                yy += textRenderer.fontHeight;
                sysLi++;
            }
            return;
        }

        boolean own = msg.isOwn();
        int bubbleMaxW = panelW - Appearance.avatarSize() - PAD * 2 - BUBBLE_PAD_X * 2 - 16;
        BracketCodec.ParseResult parsed = parseImages(msg);

        // E33Emote-only messages render bubble-less: max 64px, aligned by direction (QQ style).
        if (!parsed.images().isEmpty()
                && parsed.images().stream().allMatch(BracketCodec.ImageRef::emote)
                && parsed.textWithoutImages().getString().isBlank()) {
            renderEmoteMessage(g, msg, index, baseY, own, alpha, showAvatar);
            return;
        }

        List<OrderedText> lines = wrapContent(parsed.textWithoutImages(), bubbleMaxW);

        // Any message carrying images renders bubble-less too (320px long-edge,
        // aspect preserved, stacked vertically, direction-aligned).
        if (!parsed.images().isEmpty()) {
            renderNoBubbleMessage(g, msg, index, baseY, own, alpha, parsed, lines, showAvatar);
            return;
        }

        // Bubble path only: re-wrap at the scaled width so bigger bubbles fit fewer
        // characters per line (bubble-less emote/image paths above keep the unscaled lines).
        float s = Appearance.bubbleScale(textRenderer.fontHeight);
        lines = wrapContent(parsed.textWithoutImages(), Appearance.bubbleWrapWidth(bubbleMaxW, textRenderer.fontHeight));
        int textW = 0;
        for (var line : lines) textW = Math.max(textW, textRenderer.getWidth(line));
        int bubbleW = (int) ((textW + BUBBLE_PAD_X * 2) * s);
        int bubbleH = (int) ((lines.size() * textRenderer.fontHeight + BUBBLE_PAD_Y * 2) * s);

        int avatarX, bubbleX;
        if (own) {
            avatarX = panelX + panelW - PAD - Appearance.avatarSize();
            // 与名字/图片/表情统一：自己的正文气泡右边缘也用 AVATAR_NAME_GAP，
            // 否则文字会比表情/图片向右多出 4px。
            bubbleX = avatarX - UiTokens.AVATAR_NAME_GAP - bubbleW;
        } else {
            avatarX = panelX + PAD;
            bubbleX = avatarX + Appearance.avatarSize() + UiTokens.AVATAR_GAP;
        }

        int nameY = baseY;

        if (!msg.senderName().getString().isEmpty()) {
            int maxNameW = panelW - Appearance.avatarSize() - PAD * 2 - 20;
            Text sn = msg.senderName();
            OrderedText nameSeq;
            if (textRenderer.getWidth(sn) > maxNameW) {
                var cut = textRenderer.trimToWidth(sn, maxNameW - textRenderer.getWidth("..."));
                nameSeq = Language.getInstance().reorder(
                    StringVisitable.concat(cut, StringVisitable.plain("...")));
            } else {
                nameSeq = sn.asOrderedText();
            }
            int nameW = textRenderer.getWidth(nameSeq);
            int startX = own ? (bubbleX + bubbleW - nameW) : bubbleX;
            drawSelectableText(g, nameSeq, startX, nameY, ChatBubbleTheme.alphaBlend(c().nameColor(), (int)(255 * alpha)),
                index, 0, TextSpan.KIND_NAME, 1f);
        }

        int bubbleY = baseY + NAME_H;
        int avatarY = baseY;

        int bg = own
            ? ownBubbleBg()
            : ChatBubbleConfig.parseHexColor(ChatBubbleClientSetup.config().otherBubbleColor(), c().contextHover());
        int fg = own
            ? ownBubbleFg(bg)
            : ChatBubbleConfig.parseHexColor(ChatBubbleClientSetup.config().otherTextColor(), c().textPrimary());

        // 搜索命中高亮：先画一层圆角黄边（比气泡大 1px），再由气泡底色覆盖内部  ?圆角描边
        if (index == searchHighlightIndex)
            RoundRectRenderer.fill(g, bubbleX - 1, bubbleY - 1, bubbleX + bubbleW + 1, bubbleY + bubbleH + 1,
                ChatBubbleClientSetup.config().bubbleCornerRadius() * s, ChatSearchPanel.HIGHLIGHT);
        RoundRectRenderer.fill(g, bubbleX, bubbleY, bubbleX + bubbleW, bubbleY + bubbleH,
            ChatBubbleClientSetup.config().bubbleCornerRadius() * s, ChatBubbleTheme.alphaBlend(bg, (int)(255 * alpha)));

        Style fbP = findRootClickStyle(msg.content());
        int fgA = ChatBubbleTheme.alphaBlend(fg, (int)(255 * alpha));
        for (int li = 0; li < lines.size(); li++) {
            // Bubble text is drawn at the matrix origin; the translate must be unconditional
            // (s == 1 still needs the offset, only the scale is skipped), and clickable spans
            // are recorded in origin space then transformed back to screen space so
            // hit-testing and the visual position stay in sync at every bubble size.
            int textSX = bubbleX + (int)(BUBBLE_PAD_X * s);
            int textSY = bubbleY + (int)(BUBBLE_PAD_Y * s) + (int)(li * textRenderer.fontHeight * s);
            int beforeLine = clickableSpans.size();
            int beforeText = textSpans.size();
            g.getMatrices().pushMatrix();
            g.getMatrices().translate(textSX, textSY);
            if (s != 1f) g.getMatrices().scale(s, s);
            renderLineWithClicks(g, lines.get(li), 0, 0, fgA, fbP, index, li, TextSpan.KIND_CONTENT, s);
            g.getMatrices().popMatrix();
            for (int i = beforeLine; i < clickableSpans.size(); i++) {
                ClickableSpan sp = clickableSpans.get(i);
                clickableSpans.set(i, new ClickableSpan(
                    textSX + (int)(sp.x * s),
                    textSY + (int)(sp.y * s),
                    Math.max(1, (int)(sp.w * s)),
                    Math.max(1, (int)(sp.h * s)),
                    sp.style));
            }
            // Spans were recorded in the scaled matrix' origin space; bring them back
            // to screen space (same treatment as clickableSpans) or hit-testing would
            // be offset by the translate/scale.
            for (int i = beforeText; i < textSpans.size(); i++) {
                TextSpan sp = textSpans.get(i);
                textSpans.set(i, sp.withPosition(
                    textSX + (int)(sp.x() * s),
                    textSY + (int)(sp.y() * s),
                    Math.max(1, (int)(sp.w() * s)),
                    Math.max(1, (int)(sp.h() * s))));
            }
        }

        String skinName = (msg.rawPlayerName() != null && !msg.rawPlayerName().isEmpty())
            ? msg.rawPlayerName() : msg.senderName().getString();
        Identifier skin = com.niuqu.chatbubble.render.SkinResolver.getSkin(msg.senderUUID(), skinName);
        // Draw avatar (per-element alpha); D07: hidden on repeated same-sender messages
        if (showAvatar) drawPlayerHead(g, skin, avatarX, avatarY, Appearance.avatarSize(), Appearance.avatarSize() + 2, alpha);

        if (msg.duplicateCount() > 1) {
            String label = "x" + msg.duplicateCount();
            int labelW = (int)(textRenderer.getWidth(label) * s);
            int labelX, labelY = bubbleY + (bubbleH - (int)(textRenderer.fontHeight * s)) / 2;
            if (own) { labelX = bubbleX - labelW - 3; } else { labelX = bubbleX + bubbleW + 3; }
            g.getMatrices().pushMatrix();
            g.getMatrices().translate(labelX, labelY);
            if (s != 1f) g.getMatrices().scale(s, s);
            g.drawText(textRenderer, label, 0, 0, ChatBubbleTheme.alphaBlend(c().duplicateLabel(), (int)(255 * alpha)), false);
            g.getMatrices().popMatrix();
        }

        if (msg.replyContent() != null) {
            int quoteMaxW = panelW - PAD * 2 - Appearance.avatarSize() - 24;
            int quotePad = 4;
            int quotePrefix = QUOTE_ICON_W + QUOTE_ICON_GAP;
            String quoteText = msg.replySender() + ": " + msg.replyContent();
            // 省略号必须算进可用宽度：先截断再拼 "..." 会让文本比底框宽 3 个点。
            String quoteDisplay = ellipsize(quoteText,
                Math.max(8, (int)((quoteMaxW - (quotePad * 2 + quotePrefix) * s) / s)));
            int quoteTextW = (int)(textRenderer.getWidth(quoteDisplay) * s);
            int quoteW = Math.min(quoteTextW + (int)((quotePad * 2 + quotePrefix) * s), quoteMaxW);
            int quoteH = Math.max(1, (int)((textRenderer.fontHeight + 4) * s));
            int quoteY = bubbleY + bubbleH + 3;
            int quoteX;
            if (own) { quoteX = bubbleX + bubbleW - quoteW; } else { quoteX = bubbleX; }
            if (quoteX < panelX + PAD) quoteX = panelX + PAD;
            if (quoteX + quoteW > panelX + panelW - PAD) quoteW = panelX + panelW - PAD - quoteX;
            // 引用块：SDF 圆角（随 bubble_size 缩放
        RoundRectRenderer.fill(g, quoteX, quoteY, quoteX + quoteW, quoteY + quoteH, ChatBubbleClientSetup.config().bubbleCornerRadius() * s, ChatBubbleTheme.alphaBlend(c().contextHover(), (int)(255 * alpha)));
            // 点它跳到被引用的原消息（命中矩形与气 ?链接 span 同为屏幕坐标
            quoteRects.add(new int[]{quoteX, quoteY, quoteW, quoteH, index});
            int quoteTextX = quoteX + (int)((quotePad + quotePrefix) * s);
            int quoteTextY = quoteY + (int)(2 * s);
            drawQuoteEnterIcon(g, quoteX + Math.round(quotePad * s),
                quoteY + Math.max(0, Math.round((quoteH - QUOTE_ICON_H * s) / 2f)), s,
                ChatBubbleTheme.alphaBlend(c().quoteBar(), (int)(255 * alpha)));
            int beforeQuote = textSpans.size();
            g.getMatrices().pushMatrix();
            g.getMatrices().translate(quoteTextX, quoteTextY);
            if (s != 1f) g.getMatrices().scale(s, s);
            drawSelectableText(g, Text.literal(quoteDisplay).asOrderedText(), 0, 0,
                ChatBubbleTheme.alphaBlend(c().textSecondary(), (int)(255 * alpha)),
                index, 99, TextSpan.KIND_QUOTE, s);
            g.getMatrices().popMatrix();
            for (int i = beforeQuote; i < textSpans.size(); i++) {
                TextSpan sp = textSpans.get(i);
                textSpans.set(i, sp.withPosition(
                    quoteTextX + (int)(sp.x() * s),
                    quoteTextY + (int)(sp.y() * s),
                    Math.max(1, (int)(sp.w() * s)),
                    Math.max(1, (int)(sp.h() * s))));
            }
        }

        bubbleRects.add(new int[]{bubbleX, bubbleY, bubbleW, bubbleH, index});
        textBubbleRects.add(new int[]{bubbleX, bubbleY, bubbleW, bubbleH, index});
    }

    /**
     * 第 4 轮：**进群邀请消息**（私聊里的系统消息 + 「接受 / 拒绝」按钮）。
     *
     * <p>布局（居中，与系统消息同一套灰字观感）：
     * <pre>
     *            KimiFuto 邀请你加入群聊【我的世界221】
     *                 [ 接受 ]  [ 拒绝 ]
     * </pre>
     *
     * <p>按钮是**自绘 + 自己算命中**（不走 ClickEvent）：邀请需要发自定义 payload，
     * 而原版 ClickEvent 只有 RunCommand/OpenUrl/Copy/Custom 这类语义，套上去要么污染聊天
     * 命令、要么要服务端额外解析；自绘还能在已回应后原地灰显。命中矩形在这里回填到
     * {@link #inviteButtons}（屏幕坐标，滚动/消息动画随每帧重算，所以永远不会错位）。
     */
    private void renderInviteNotice(DrawContext g, ChatMessageStore.ChatMessage msg,
                                     GroupInvites.Invite invite, int index, int baseY,
                                     int mouseX, int mouseY, float alpha) {
        List<OrderedText> lines = wrapContent(msg.content(), panelW - PAD * 2 - 20);
        int textH = lines.size() * textRenderer.fontHeight;
        int sysColor = ChatBubbleTheme.alphaBlend(c().systemText(), (int) (255 * alpha));
        int textW = 0;
        for (var l : lines) textW = Math.max(textW, textRenderer.getWidth(l));
        int inviteBtnW = INVITE_BTN_W * 2 + INVITE_BTN_GAP;
        int bgW = invite.handled() ? textW : Math.max(textW, inviteBtnW);
        int bgH = textH + 4 + (invite.handled() ? 0 : INVITE_ROW_GAP + INVITE_BTN_H);
        drawSystemBg(g, bgW, baseY, bgH, alpha);
        bubbleRects.add(new int[]{panelX + PAD, baseY, panelW - PAD * 2,
            textH + 4 + INVITE_ROW_GAP + INVITE_BTN_H, index});

        int yy = baseY + 2;
        int li = 0;
        for (var line : lines) {
            int lw = textRenderer.getWidth(line);
            renderLineWithClicks(g, line, panelX + (panelW - lw) / 2, yy, sysColor, null,
                index, li, TextSpan.KIND_SYSTEM, 1f);
            yy += textRenderer.fontHeight;
            li++;
        }

        int btnY = baseY + 2 + textH + INVITE_ROW_GAP;
        if (invite.handled()) {
            // 已回应：按钮位置换成一行灰字（高度不变，消息列表不会因此跳动）
            String done = Text.translatable(invite.accepted()
                ? "e33chat.group.invite.accepted" : "e33chat.group.invite.declined").getString();
            g.drawText(textRenderer, done, panelX + (panelW - textRenderer.getWidth(done)) / 2,
                btnY + (INVITE_BTN_H - textRenderer.fontHeight) / 2, sysColor, false);
            return;
        }

        int totalW = INVITE_BTN_W * 2 + INVITE_BTN_GAP;
        int bx = panelX + (panelW - totalW) / 2;
        boolean hoverAccept = mouseX >= bx && mouseX <= bx + INVITE_BTN_W
            && mouseY >= btnY && mouseY <= btnY + INVITE_BTN_H;
        boolean hoverDecline = mouseX >= bx + INVITE_BTN_W + INVITE_BTN_GAP
            && mouseX <= bx + INVITE_BTN_W * 2 + INVITE_BTN_GAP
            && mouseY >= btnY && mouseY <= btnY + INVITE_BTN_H;
        GroupUi.button(g, textRenderer, bx, btnY, INVITE_BTN_W, INVITE_BTN_H,
            Text.translatable("e33chat.group.invite.accept"), hoverAccept, true, false, true);
        GroupUi.button(g, textRenderer, bx + INVITE_BTN_W + INVITE_BTN_GAP, btnY,
            INVITE_BTN_W, INVITE_BTN_H,
            Text.translatable("e33chat.group.invite.decline"), hoverDecline, false, true, true);
        inviteButtons.add(new InviteButton(bx, btnY, INVITE_BTN_W, INVITE_BTN_H, true, msg, invite));
        inviteButtons.add(new InviteButton(bx + INVITE_BTN_W + INVITE_BTN_GAP, btnY,
            INVITE_BTN_W, INVITE_BTN_H, false, msg, invite));
    }

    /**
     * 点击「接受 / 拒绝」的唯一入口：命中即发 C2S {@code group_invite_respond} 并本地标记
     * 已回应（按钮转灰字，重复点击不会再发）。命中矩形来自上一帧渲染，所以先判列表非空。
     *
     * @return true = 这次点击被判为邀请按钮（调用方应拦截，不再落到选区/链接/输入框）
     */
    private boolean handleInviteButtonClick(double mouseX, double mouseY) {
        for (InviteButton b : inviteButtons) {
            if (mouseX >= b.x() && mouseX <= b.x() + b.w()
                && mouseY >= b.y() && mouseY <= b.y() + b.h()) {
                if (b.invite().handled()) return true;      // 已回应（理论上画不出来），只吞点击
                GroupInvites.resolve(b.invite(), b.accept());
                GroupStore.respondInvite(b.invite().groupId(), b.accept());
                ChatMessageStore.debugLog(() -> "[e33chat] group invite respond | group="
                    + b.invite().groupId() + " | accept=" + b.accept()
                    + " | inviter=" + b.invite().inviterName());
                return true;
            }
        }
        return false;
    }

    /** Bubble-less image message: name + avatar + optional text + images
     * (320px long-edge, aspect preserved, stacked vertically, direction-aligned). */
    private void renderNoBubbleMessage(DrawContext g, ChatMessageStore.ChatMessage msg, int index, int baseY,
            boolean own, float alpha, BracketCodec.ParseResult parsed, List<OrderedText> lines, boolean showAvatar) {
        int avatarX = own ? panelX + panelW - PAD - Appearance.avatarSize() : panelX + PAD;

        if (!msg.senderName().getString().isEmpty()) {
            int maxNameW = panelW - Appearance.avatarSize() - PAD * 2 - 20;
            Text sn = msg.senderName();
            OrderedText nameSeq;
            if (textRenderer.getWidth(sn) > maxNameW) {
                var cut = textRenderer.trimToWidth(sn, maxNameW - textRenderer.getWidth("..."));
                nameSeq = Language.getInstance().reorder(
                    StringVisitable.concat(cut, StringVisitable.plain("...")));
            } else {
                nameSeq = sn.asOrderedText();
            }
            int nameW = textRenderer.getWidth(nameSeq);
            int startX = own ? (avatarX - UiTokens.AVATAR_NAME_GAP - nameW) : (avatarX + Appearance.avatarSize() + UiTokens.AVATAR_GAP);
            drawSelectableText(g, nameSeq, startX, baseY,
                ChatBubbleTheme.alphaBlend(c().nameColor(), (int) (255 * alpha)), index, 0, TextSpan.KIND_NAME, 1f);
        }

        Identifier skin = com.niuqu.chatbubble.render.SkinResolver.getSkin(msg.senderUUID(), msg.rawPlayerName());
        // 头像顶与名字行顶对齐 ?.3.16 曾改内容顶对齐，实测回退老锚点）
        if (showAvatar) drawPlayerHead(g, skin, avatarX, baseY, Appearance.avatarSize(), Appearance.avatarSize() + 2, alpha);

        int maxTextW = 0;
        for (var line : lines) maxTextW = Math.max(maxTextW, textWidthNoTrailingSpace(line));
        int textX = own ? (avatarX - UiTokens.AVATAR_NAME_GAP - maxTextW) : (avatarX + Appearance.avatarSize() + UiTokens.AVATAR_GAP);

        int y = baseY + NAME_H;
        if (!lines.isEmpty() && !parsed.textWithoutImages().getString().isBlank()) {
            // 图片带说明文字：说明部分必须有自己的气泡边框（纯图片才无气泡）。
            int bubbleW = Math.min(panelW - PAD * 2, maxTextW + BUBBLE_PAD_X * 2);
            int bubbleH = lines.size() * textRenderer.fontHeight + BUBBLE_PAD_Y * 2;
            int bubbleX = own ? (avatarX - UiTokens.AVATAR_NAME_GAP - bubbleW)
                : (avatarX + Appearance.avatarSize() + UiTokens.AVATAR_GAP);
            int bg = own
                ? ownBubbleBg()
                : ChatBubbleConfig.parseHexColor(ChatBubbleClientSetup.config().otherBubbleColor(), c().contextHover());
            int fg = own
                ? ownBubbleFg(bg)
                : ChatBubbleConfig.parseHexColor(ChatBubbleClientSetup.config().otherTextColor(), c().textPrimary());
            if (index == searchHighlightIndex) {
                RoundRectRenderer.fill(g, bubbleX - 1, y - 1, bubbleX + bubbleW + 1, y + bubbleH + 1,
                    ChatBubbleClientSetup.config().bubbleCornerRadius(), ChatSearchPanel.HIGHLIGHT);
            }
            RoundRectRenderer.fill(g, bubbleX, y, bubbleX + bubbleW, y + bubbleH,
                ChatBubbleClientSetup.config().bubbleCornerRadius(),
                ChatBubbleTheme.alphaBlend(bg, (int) (255 * alpha)));
            Style fb = findRootClickStyle(msg.content());
            int fgA = ChatBubbleTheme.alphaBlend(fg, (int) (255 * alpha));
            for (int li = 0; li < lines.size(); li++)
                renderLineWithClicks(g, lines.get(li), bubbleX + BUBBLE_PAD_X,
                    y + BUBBLE_PAD_Y + li * textRenderer.fontHeight, fgA, fb,
                    index, li, TextSpan.KIND_CONTENT, 1f);
            bubbleRects.add(new int[]{bubbleX, y, bubbleW, bubbleH, index});
            textBubbleRects.add(new int[]{bubbleX, y, bubbleW, bubbleH, index});
            y += bubbleH + 2;
        }

        // Long-edge clamped to the panel's usable width so a narrow window/guiScale
        // can never push the image off-screen; small images keep their real size.
        int maxImgW = imageDisplayMaxWidth();
        int firstImgX = -1, firstImgY = -1, firstImgW = 0, firstImgH = 0;

        boolean emoteOnlyRow = !parsed.images().isEmpty()
            && parsed.images().stream().allMatch(BracketCodec.ImageRef::emote)
            && parsed.textWithoutImages().getString().isBlank();
        for (var ref : parsed.images()) {
            int w = maxImgW, h = maxImgW;
            ImageEntry entry = ImageLoader.getOrLoad(ref.url());
            if (entry != null && entry.state() == ImageEntry.State.LOADED
                    && entry.width() > 0 && entry.height() > 0) {
                float ratio = Math.min((float) maxImgW / entry.width(),
                    (float) maxImgW / entry.height());
                ratio = Math.min(1f, ratio); // never upscale
                w = Math.max(1, (int) (entry.width() * ratio));
                h = Math.max(1, (int) (entry.height() * ratio));
            }
            int imgX = own ? (avatarX - UiTokens.AVATAR_NAME_GAP - w) : (avatarX + Appearance.avatarSize() + UiTokens.AVATAR_GAP);
            if (firstImgX < 0) { firstImgX = imgX; firstImgY = y; firstImgW = w; firstImgH = h; }
            Identifier imgTex = entry != null ? entry.textureAt(Util.getMeasuringTimeMs()) : null;
            if (entry != null && entry.state() == ImageEntry.State.LOADED && imgTex != null) {
                g.drawTexture(net.minecraft.client.gl.RenderPipelines.GUI_TEXTURED, imgTex, imgX, y, 0f, 0f, w, h,
                    entry.width(), entry.height(), entry.width(), entry.height());
            } else {
                boolean limited = entry != null && entry.state() == ImageEntry.State.FAILED
                    && entry.failure() != null && entry.failure().contains("rate limited");
                String txt = limited
                    ? Text.translatable("e33chat.image.ratelimited").getString()
                    : entry != null && entry.state() == ImageEntry.State.FAILED
                        ? Text.translatable("e33chat.image.failed").getString()
                        : Text.translatable("e33chat.image.loading").getString();
                g.drawText(textRenderer, txt, imgX, y,
                    ChatBubbleTheme.alphaBlend(limited ? 0xFFFF5555 : c().textSecondary(), (int) (255 * alpha)), false);
            }
            // Open the URL in the system browser on click; hover shows the URL
            Style st = Style.EMPTY
                .withClickEvent(new ClickEvent.OpenUrl(java.net.URI.create(ref.url())));
            clickableSpans.add(new ClickableSpan(imgX, y, w, h, st));
            imageHits.add(new ImageHit(ref.url(), imgX, y, w, h, index, ref.emote()));
            y += h + (emoteOnlyRow ? 2 : IMAGE_STACK_GAP);
        }

        if (msg.duplicateCount() > 1) {
            String label = "x" + msg.duplicateCount();
            int labelW = textRenderer.getWidth(label);
            int lx, ly;
            if (firstImgX >= 0) {
                // 图片消息的 xN 跟图片对齐：自己的图从右往左排，标记放图片左侧并在垂直方向居中；
                // 别人的图靠左侧头像，左侧没有空间时退回图片右侧。
                lx = own ? firstImgX - labelW - 3 : firstImgX + firstImgW + 3;
                ly = firstImgY + (firstImgH - textRenderer.fontHeight) / 2;
                if (lx < panelX + PAD) lx = firstImgX + firstImgW + 3;
            } else {
                lx = own ? (avatarX - UiTokens.AVATAR_NAME_GAP - labelW - 3)
                    : (avatarX + Appearance.avatarSize() + UiTokens.AVATAR_GAP + 3);
                ly = baseY + NAME_H + 2;
            }
            g.drawText(textRenderer, label, lx, ly,
                ChatBubbleTheme.alphaBlend(c().duplicateLabel(), (int) (255 * alpha)), false);
        }

        if (msg.replyContent() != null) {
            int quoteMaxW = panelW - PAD * 2 - Appearance.avatarSize() - 24;
            int quotePad = 4;
            int quotePrefix = QUOTE_ICON_W + QUOTE_ICON_GAP;
            String quoteText = msg.replySender() + ": " + msg.replyContent();
            // 省略号必须算进可用宽度：先截断再拼 "..." 会让文本比底框宽 3 个点。
            String quoteDisplay = ellipsize(quoteText, Math.max(8, quoteMaxW - quotePad * 2 - quotePrefix));
            int quoteW = Math.min(textRenderer.getWidth(quoteDisplay) + quotePad * 2 + quotePrefix, quoteMaxW);
            int quoteX = own ? (avatarX - UiTokens.AVATAR_NAME_GAP - quoteW) : (avatarX + Appearance.avatarSize() + UiTokens.AVATAR_GAP);
            if (quoteX < panelX + PAD) quoteX = panelX + PAD;
            if (quoteX + quoteW > panelX + panelW - PAD) quoteW = panelX + panelW - PAD - quoteX;
            RoundRectRenderer.fill(g, quoteX, y, quoteX + quoteW, y + textRenderer.fontHeight + 4, ChatBubbleClientSetup.config().bubbleCornerRadius(),
                ChatBubbleTheme.alphaBlend(c().contextHover(), (int) (255 * alpha)));
            // 点它跳到被引用的原消息（无气泡消息同样支持）
            quoteRects.add(new int[]{quoteX, y, quoteW, textRenderer.fontHeight + 4, index});
            drawQuoteEnterIcon(g, quoteX + quotePad, y + (textRenderer.fontHeight + 4 - QUOTE_ICON_H) / 2, 1f,
                ChatBubbleTheme.alphaBlend(c().quoteBar(), (int) (255 * alpha)));
            g.drawText(textRenderer, quoteDisplay, quoteX + quotePad + quotePrefix, y + 2,
                ChatBubbleTheme.alphaBlend(c().textSecondary(), (int) (255 * alpha)), false);
        }

        // Hit-test region for avatar clicks / context menus: the message span.
        bubbleRects.add(new int[]{own ? avatarX - 8 - maxTextW : avatarX + Appearance.avatarSize() + UiTokens.AVATAR_GAP,
            baseY, Math.max(maxTextW, maxImgW), y - baseY, index});
    }

    /** QQ-style emote: bubble-less image, max 64px, aligned by direction. */
    private void renderEmoteMessage(DrawContext g, ChatMessageStore.ChatMessage msg, int index, int baseY, boolean own, float alpha, boolean showAvatar) {
        BracketCodec.ParseResult parsed = parseImages(msg);
        if (parsed.images().isEmpty()) return;
        BracketCodec.ImageRef ref = parsed.images().get(0);

        int avatarX = own ? panelX + panelW - PAD - Appearance.avatarSize() : panelX + PAD;
        int nameY = baseY;

        if (!msg.senderName().getString().isEmpty()) {
            int maxNameW = panelW - Appearance.avatarSize() - PAD * 2 - 20;
            Text sn = msg.senderName();
            OrderedText nameSeq;
            if (textRenderer.getWidth(sn) > maxNameW) {
                var cut = textRenderer.trimToWidth(sn, maxNameW - textRenderer.getWidth("..."));
                nameSeq = Language.getInstance().reorder(
                    StringVisitable.concat(cut, StringVisitable.plain("...")));
            } else {
                nameSeq = sn.asOrderedText();
            }
            int nameW = textRenderer.getWidth(nameSeq);
            int startX = own ? (avatarX - UiTokens.AVATAR_NAME_GAP - nameW) : (avatarX + Appearance.avatarSize() + UiTokens.AVATAR_GAP);
            drawSelectableText(g, nameSeq, startX, nameY,
                ChatBubbleTheme.alphaBlend(c().nameColor(), (int) (255 * alpha)), index, 0, TextSpan.KIND_NAME, 1f);
        }

        Identifier skin = com.niuqu.chatbubble.render.SkinResolver.getSkin(msg.senderUUID(), msg.rawPlayerName());
        if (showAvatar) drawPlayerHead(g, skin, avatarX, baseY, Appearance.avatarSize(), Appearance.avatarSize() + 2, alpha);

        int emoteY = baseY + NAME_H + 2;
        int maxE = Math.max(16, Math.min(EMOTE_MAX_SIZE, panelW - Appearance.avatarSize() - PAD * 2 - 16));
        int w = maxE, h = maxE;
        ImageEntry entry = ImageLoader.getOrLoad(ref.url());
        if (entry != null && entry.state() == ImageEntry.State.LOADED
                && entry.width() > 0 && entry.height() > 0) {
            float ratio = Math.min((float) maxE / entry.width(),
                (float) maxE / entry.height());
            ratio = Math.min(1f, ratio); // never upscale
            w = Math.max(1, (int) (entry.width() * ratio));
            h = Math.max(1, (int) (entry.height() * ratio));
        }
        int emoteX = own ? (avatarX - UiTokens.AVATAR_NAME_GAP - w) : (avatarX + Appearance.avatarSize() + UiTokens.AVATAR_GAP);
        Identifier emoteTex = entry != null ? entry.textureAt(Util.getMeasuringTimeMs()) : null;
        if (entry != null && entry.state() == ImageEntry.State.LOADED && emoteTex != null) {
            g.drawTexture(net.minecraft.client.gl.RenderPipelines.GUI_TEXTURED, emoteTex, emoteX, emoteY, 0f, 0f, w, h,
                entry.width(), entry.height(), entry.width(), entry.height());
        } else {
            boolean limited = entry != null && entry.state() == ImageEntry.State.FAILED
                && entry.failure() != null && entry.failure().contains("rate limited");
            String txt = limited
                ? Text.translatable("e33chat.image.ratelimited").getString()
                : entry != null && entry.state() == ImageEntry.State.FAILED
                    ? Text.translatable("e33chat.image.failed").getString()
                    : Text.translatable("e33chat.image.loading").getString();
            g.drawText(textRenderer, txt, emoteX, emoteY,
                ChatBubbleTheme.alphaBlend(limited ? 0xFFFF5555 : c().textSecondary(), (int) (255 * alpha)), false);
        }
        // 表情包和图片共用一套命中：右键菜单、双击全屏都靠它。
        imageHits.add(new ImageHit(ref.url(), emoteX, emoteY, w, h, index, true));
    }

    private void renderLineWithClicks(DrawContext g, OrderedText line, int x, int y, int color) {
        renderLineWithClicks(g, line, x, y, color, null, -1, -1, 1, 1f);
    }

    private void renderLineWithClicks(DrawContext g, OrderedText line, int x, int y, int color, Style fallback) {
        renderLineWithClicks(g, line, x, y, color, fallback, -1, -1, 1, 1f);
    }

    /** Selectable variant: records a TextSpan (for hit-testing) and paints the
     * selection background before the glyphs, then draws with the selected run
     * recoloured. x/y are in the current matrix space; the caller back-fills the
     * span to screen space when the matrix is scaled (bubble path). */
    private void renderLineWithClicks(DrawContext g, OrderedText line, int x, int y, int color, Style fallback,
                                      int messageIndex, int lineIndex, int kind, float scale) {
        TextSpan span = null;
        if (messageIndex >= 0) {
            span = new TextSpan(messageIndex, lineIndex, kind, x, y, textRenderer.getWidth(line),
                textRenderer.fontHeight, orderedTextPlain(line), scale, line);
            textSpans.add(span);
        }

        int[] selRange = span != null && textSelection.hasSelection() ? textSelection.rangeFor(span) : null;
        if (selRange != null) {
            int sx0 = x + prefixWidth(line, selRange[0]);
            int sx1 = x + prefixWidth(line, selRange[1]);
            g.fill(sx0, y, Math.max(sx0 + 1, sx1), y + textRenderer.fontHeight, ChatTextSelection.selectionBg());
        }

        renderLineWithClicks(g, line, x, y, color, fallback, selRange);
    }

    private static String orderedTextPlain(OrderedText line) {
        StringBuilder sb = new StringBuilder();
        line.accept((i, st, cp) -> { sb.appendCodePoint(cp); return true; });
        return sb.toString();
    }

    private void renderLineWithClicks(DrawContext g, OrderedText line, int x, int y, int color, Style fallback, int[] selRange) {
        final List<Style> styles = new ArrayList<>();
        line.accept((i, st, cp) -> { styles.add(st); return true; });

        final int beforeCount = clickableSpans.size();
        int runStart = -1;
        Style runStyle = null;
        List<int[]> clickableCharRanges = new ArrayList<>();
        for (int idx = 0; idx <= styles.size(); idx++) {
            Style st = idx < styles.size() ? styles.get(idx) : null;
            boolean clickable = st != null && (st.getClickEvent() != null || st.getHoverEvent() != null);
            if (runStyle == null) {
                if (clickable) { runStart = idx; runStyle = st; }
            } else if (!clickable || !st.equals(runStyle)) {
                int x0 = prefixWidth(line, runStart);
                int x1 = prefixWidth(line, idx);
                clickableSpans.add(new ClickableSpan(x + x0, y, x1 - x0, textRenderer.fontHeight, runStyle));
                clickableCharRanges.add(new int[]{runStart, idx});
                runStart = clickable ? idx : -1;
                runStyle = clickable ? st : null;
            }
        }

        if (fallback != null && fallback.getClickEvent() != null) {
            if (clickableSpans.size() == beforeCount) {
                clickableSpans.add(new ClickableSpan(x, y, textRenderer.getWidth(line), textRenderer.fontHeight,
                    fallback.withUnderline(true)));
                clickableCharRanges.add(new int[]{0, styles.size()});
            } else {
                for (int i = beforeCount; i < clickableSpans.size(); i++) {
                    ClickableSpan s = clickableSpans.get(i);
                    if (s.style.getClickEvent() == null) {
                        clickableSpans.set(i, new ClickableSpan(s.x, s.y, s.w, s.h,
                            s.style.withClickEvent(fallback.getClickEvent())));
                    }
                }
            }
        }

        int styleLen = styles.size();
        boolean[] hasClickEvent = new boolean[styleLen];
        for (int ri = 0; ri < clickableCharRanges.size(); ri++) {
            int spanIdx = beforeCount + ri;
            if (spanIdx < clickableSpans.size()
                && clickableSpans.get(spanIdx).style.getClickEvent() != null) {
                int[] r = clickableCharRanges.get(ri);
                for (int i = r[0]; i < r[1]; i++) hasClickEvent[i] = true;
            }
        }

        int[] idx = {0};
        OrderedText decorated = sink -> line.accept((i, st, cp) -> {
            int pos = Math.min(idx[0]++, styleLen);
            Style st2 = st;
            // Selected glyphs are repainted white (selection bg is dark).
            if (selRange != null && pos >= selRange[0] && pos < selRange[1]) {
                st2 = st.withColor(TextColor.fromRgb(ChatTextSelection.selectionFg()));
            }
            boolean underline = pos < styleLen ? hasClickEvent[pos] : st2.getClickEvent() != null;
            Style outStyle = underline && !st2.isUnderlined() ? st2.withUnderline(true) : st2;
            // Fluent Emoji 是彩色位图字体；主题的浅色文字色若参与 tint 会把彩图压暗/染成深棕。
            if (cp >= 0xE000 && cp <= 0xE21C) outStyle = outStyle.withColor(TextColor.fromRgb(0xFFFFFF));
            return sink.accept(i, outStyle, cp);
        });
        g.drawText(textRenderer, decorated, x, y, color, false);

    }

    /** Draws one line as selectable text (name / quote rows that are not routed
     * through renderLineWithClicks) and paints its selection background. */
    private void drawSelectableText(DrawContext g, OrderedText line, int x, int y, int color,
                                    int messageIndex, int lineIndex, int kind, float scale) {
        TextSpan span = new TextSpan(messageIndex, lineIndex, kind, x, y, textRenderer.getWidth(line),
            textRenderer.fontHeight, orderedTextPlain(line), scale, line);
        if (messageIndex >= 0) textSpans.add(span);

        OrderedText draw = line;
        if (messageIndex >= 0 && textSelection.hasSelection()) {
            int[] r = textSelection.rangeFor(span);
            if (r != null) {
                int sx0 = x + prefixWidth(line, r[0]);
                int sx1 = x + prefixWidth(line, r[1]);
                g.fill(sx0, y, Math.max(sx0 + 1, sx1), y + textRenderer.fontHeight, ChatTextSelection.selectionBg());
                int fs = r[0];
                int fe = r[1];
                int[] idx = {0};
                draw = sink -> line.accept((i, st, cp) -> {
                    int pos = idx[0]++;
                    return sink.accept(i, pos >= fs && pos < fe
                        ? st.withColor(TextColor.fromRgb(ChatTextSelection.selectionFg())) : st, cp);
                });
            }
        }

        g.drawText(textRenderer, draw, x, y, color, false);
    }

    /** 系统消息/通知底色：主题侧边栏色 + 与输入框一致的圆角（6f）。 */
    private void drawSystemBg(DrawContext g, int contentW, int top, int contentH, float alpha) {
        int pad = 4;
        int w = Math.min(panelW - 8, contentW + pad * 2);
        int x = panelX + (panelW - w) / 2;
        // 与时间分隔信息一致的半透明观感：只铺 0x44 alpha，文字仍清晰可读。
        RoundRectRenderer.fill(g, x, top, x + w, top + Math.max(10, contentH), 6f,
            ChatBubbleTheme.alphaBlend(c().sidebarBg(), (int) (0x44 * alpha)));
    }

    /** 选区起点：精确文字优先；否则落在消息气泡矩形内时取最近文本行（空白边距也能起选）。 */
    private TextSpan findSelectionSpanAt(double mouseX, double mouseY) {
        TextSpan exact = findTextSpanAt(mouseX, mouseY);
        if (exact != null) return exact;
        int msgIndex = -1;
        for (int i = bubbleRects.size() - 1; i >= 0; i--) {
            int[] r = bubbleRects.get(i);
            if (mouseX >= r[0] && mouseX <= r[0] + r[2]
                && mouseY >= r[1] && mouseY <= r[1] + r[3]) {
                msgIndex = r[4];
                break;
            }
        }
        if (msgIndex < 0) return null;
        TextSpan best = null;
        double bestDist = Double.MAX_VALUE;
        for (TextSpan sp : textSpans) {
            if (sp.messageIndex() != msgIndex) continue;
            double cx = Math.max((double) sp.x(), Math.min(mouseX, (double) (sp.x() + sp.w())));
            double cy = Math.max((double) sp.y(), Math.min(mouseY, (double) (sp.y() + sp.h())));
            double dx = mouseX - cx;
            double dy = mouseY - cy;
            double dist = dx * dx + dy * dy;
            if (dist < bestDist) { bestDist = dist; best = sp; }
        }
        return best;
    }

    private TextSpan findTextSpanAt(double mouseX, double mouseY) {
        for (int i = textSpans.size() - 1; i >= 0; i--) {
            TextSpan s = textSpans.get(i);
            if (mouseX >= s.x() && mouseX <= s.x() + s.w() && mouseY >= s.y() && mouseY <= s.y() + s.h()) {
                return s;
            }
        }
        return null;
    }

    private TextSpan findNearestTextSpan(double mouseX, double mouseY) {
        TextSpan best = null;
        double bestDist = Double.MAX_VALUE;
        for (TextSpan s : textSpans) {
            double cx = Math.max((double) s.x(), Math.min(mouseX, (double) (s.x() + s.w())));
            double cy = Math.max((double) s.y(), Math.min(mouseY, (double) (s.y() + s.h())));
            double dx = mouseX - cx;
            double dy = mouseY - cy;
            double dist = dx * dx + dy * dy;
            if (dist < bestDist) {
                bestDist = dist;
                best = s;
            }
        }
        return best;
    }

    /** Code-point index inside the span that the given screen x falls on. */
    private int charAt(TextSpan span, double mouseX) {
        String text = span.text();
        if (text.isEmpty()) return 0;
        double localX = (mouseX - span.x()) / span.scale();
        if (span.visualLine() instanceof OrderedText ot) {
            int lo = 0;
            int hi = text.codePointCount(0, text.length());
            while (lo < hi) {
                int mid = (lo + hi + 1) >>> 1;
                if (prefixWidth(ot, mid) <= localX) lo = mid;
                else hi = mid - 1;
            }
            return lo;
        }
        return text.codePointCount(0, text.length());
    }

    /** Auto-scrolls while dragging past the top/bottom edge of the message area. */
    private void autoScrollSelection(double mouseY) {
        if (mouseY < msgTop + 16 && scrollOffset > 0) {
            scrollOffset = Math.max(0, scrollOffset - 4);
            textSelection.markMoved();
            scrollToBottom = false;
        } else if (mouseY > msgBottom - 16 && scrollOffset < maxScroll) {
            scrollOffset = Math.min(maxScroll, scrollOffset + 4);
            textSelection.markMoved();
            scrollToBottom = false;
        }
    }

    private int prefixWidth(OrderedText line, int count) {
        if (count <= 0) return 0;
        return textRenderer.getWidth((OrderedText) sink -> {
            int[] left = {count};
            line.accept((i, st, cp) -> left[0]-- > 0 && sink.accept(i, st, cp));
            return true;
        });
    }

    private Style findRootClickStyle(Text c) {
        // Only a click event on the root/wrapper style is a true "parent-level"
        // fallback. A click event buried in one sibling must NOT underline or
        // make clickable unrelated lines/segments; per-character styles already
        // carry inherited parent styles, so the recursive search is unnecessary
        // and caused whole-line underlines on system messages.
        Style s = c.getStyle();
        return s != null && s.getClickEvent() != null ? s : null;
    }

    private Style getHoveredStyle(double mouseX, double mouseY) {
        for (ClickableSpan s : clickableSpans) {
            if (mouseX >= s.x && mouseX <= s.x + s.w
                && mouseY >= s.y && mouseY <= s.y + s.h)
                return s.style;
        }
        return null;
    }

    private void renderNotificationBar(DrawContext g, int mouseX, int mouseY) {
        if (newMessageCount <= 0) return;
        int notifY = barTop - NOTIF_H;
        ColoredTextureRenderer.drawWithAlpha(g, UiTextureManager.rl(UiElement.DIVIDER), panelX, notifY - 1, panelW, 1, getAnimProgress());
        int yellow = c().notificationText();
        int textY = notifY + (NOTIF_H - textRenderer.fontHeight) / 2;
        String ct = Text.translatable("e33chat.notif.new_messages", newMessageCount).getString() + " ▽";
        notifCountLeft = panelX + PAD;
        notifCountRight = notifCountLeft + textRenderer.getWidth(ct);
        notifBarTextY = textY;
        boolean h = mouseX >= notifCountLeft && mouseX <= notifCountRight
            && mouseY >= textY && mouseY <= textY + textRenderer.fontHeight;
        g.drawText(textRenderer, ct, notifCountLeft, textY, h ? c().notificationText() : yellow, false);
        if (hasNewMentionOrQuote) {
            String mt = Text.translatable("e33chat.notif.mention").getString() + " ▽";
            notifMentionLeft = panelX + panelW - PAD - textRenderer.getWidth(mt);
            notifMentionRight = notifMentionLeft + textRenderer.getWidth(mt);
            h = mouseX >= notifMentionLeft && mouseX <= notifMentionRight
                && mouseY >= textY && mouseY <= textY + textRenderer.fontHeight;
            g.drawText(textRenderer, mt, notifMentionLeft, textY, h ? c().notificationText() : yellow, false);
        } else {
            notifMentionLeft = -1; notifMentionRight = -1;
        }
    }

    private void renderContextMenu(DrawContext g, int mouseX, int mouseY) {
        if (contextMsgIndex < 0) return;
        int items = contextMenuItemCount();
        if (items <= 0) return;
        int menuH = contextMenuHeight();
        int menuX = Math.min(contextX, panelX + panelW - CTX_W - 2);
        int menuY = contextY - menuH;
        if (menuY < msgTop) menuY = contextY + 4;
        float alpha = getAnimProgress();
        int a255 = (int) (255 * alpha);
        ChatMessageStore.ChatMessage msg = ChatMessageStore.getMessageAt(contextMsgIndex);
        boolean imageMenu = hasContextImage(msg);

        ChatBubbleTheme.Colors base = theme().colors();
        int menuA = Math.round(200f * alpha);
        RoundRectRenderer.panel(g, menuX, menuY, CTX_W, menuH, CTX_RADIUS,
            ChatBubbleTheme.alphaBlend(base.contextBg(), menuA),
            ChatBubbleTheme.alphaBlend(base.divider(), Math.min(menuA, 170)));

        for (int row = 0; row < items; row++) {
            int rowY = menuY + row * CTX_ITEM_H + (row == 0 ? 0 : 1);
            boolean hover = mouseX >= menuX && mouseX <= menuX + CTX_W
                && mouseY >= rowY && mouseY <= rowY + CTX_ITEM_H;
            RoundRectRenderer.fill(g, menuX + 1, rowY + 1, menuX + CTX_W - 1, rowY + CTX_ITEM_H,
                CTX_ITEM_RADIUS, ChatBubbleTheme.alphaBlend(base.contextHover(), hover ? a255 : 0));
            String icon;
            String labelKey;
            if (imageMenu) {
                if (row == 0) { icon = "quote"; labelKey = "e33chat.context.quote"; }
                else if (row == 1) { icon = "copy"; labelKey = "e33chat.context.copy"; }
                else { icon = "copy"; labelKey = "e33chat.context.save"; }
            } else if (items == 1) {
                icon = "copy"; labelKey = "e33chat.context.copy";
            } else if (row == 0) {
                icon = "copy"; labelKey = "e33chat.context.copy";
            } else {
                icon = "quote"; labelKey = "e33chat.context.quote";
            }
            drawTextureIconAlpha(g, iconTex(icon), menuX + 5, rowY + 3, 12, alpha);
            g.drawText(textRenderer, Text.translatable(labelKey).getString(),
                menuX + 22, rowY + 4, c().textPrimary(), false);
        }
    }

    /** 动作菜单：以被右键的头像为原点的弹出动画（曲线/时长与其它弹层完全一致）。 */
    private void renderActionMenu(DrawContext g, int mouseX, int mouseY) {
        if (!actionMenu.visible) return;
        String custom = Text.translatable("e33chat.action.custom").getString();
        renderActionPopupWithAnim(g, actionMenuStart, actionMenuCloseStart,
            actionMenu.pivotX, actionMenu.pivotY,
            a -> () -> actionMenu.render(g, textRenderer, c(), custom, mouseX, mouseY, a));
    }

    /** 自定义词条卡片（聊天输入框上方；输入框 widget 的位置在 render 里回填）。 */
    private void renderActionCustom(DrawContext g, int mouseX, int mouseY) {
        if (!actionCustom.visible) return;
        String confirm = Text.translatable("e33chat.action.confirm").getString();
        renderActionPopupWithAnim(g, actionCustomStart, actionCustomCloseStart,
            actionCustom.x + PlayerActionCustomPopup.W / 2f,
            actionCustom.y + PlayerActionCustomPopup.H / 2f,
            a -> () -> actionCustom.render(g, textRenderer, c(), actionCustomInput, confirm,
                mouseX, mouseY, a));
    }

    /**
     * 与 {@link #renderPopupWithAnim} **同一条动画**（进入 200ms style curve / 退出 150ms
     * ease-in 淡出 + 同款位移），唯一区别：ZOOM 的支点由屏幕中心换成参数给的支点 ——
     * 动作菜单传被右键的头像中心，于是弹层是「从头像那里长出来」，而不是从屏幕中间飞过来。
     */
    private void renderActionPopupWithAnim(DrawContext g, long openStartMs, long closeStartMs,
                                           float pivotX, float pivotY,
                                           java.util.function.Function<Float, Runnable> renderer) {
        AnimationStyle style = AnimationStyle.parse(ChatBubbleClientSetup.config().popupAnimStyle());
        if (closeStartMs > 0) {
            float tc = MathHelper.clamp(
                (float) (Util.getMeasuringTimeMs() - closeStartMs) / UiTokens.POPUP_CLOSE_MS, 0f, 1f);
            float a = (1f - tc) * (1f - tc);
            applyActionPopupTransform(g, style, a, 1f - a, pivotX, pivotY, renderer.apply(a));
            return;
        }
        float alpha = 1f;
        float t = 1f;
        if (ChatBubbleClientSetup.config().animationEnabled() && style != AnimationStyle.NONE) {
            t = MathHelper.clamp(
                (float) (Util.getMeasuringTimeMs() - openStartMs) / UiTokens.POPUP_OPEN_MS, 0f, 1f);
            alpha = Animation.styleCurve(style, t);
        }
        Runnable render = renderer.apply(alpha);
        if (t >= 1f || style == AnimationStyle.NONE) {
            render.run();
            return;
        }
        applyActionPopupTransform(g, style, alpha, 1f - alpha, pivotX, pivotY, render);
    }

    /** 弹层位移/缩放（与 renderPopupWithAnim 内联的三段完全同构，只是支点可传）。 */
    private void applyActionPopupTransform(DrawContext g, AnimationStyle style, float alpha,
                                           float fade, float pivotX, float pivotY, Runnable render) {
        if (style == AnimationStyle.ZOOM) {
            g.getMatrices().pushMatrix();
            float s = 0.85f + 0.15f * Animation.easeOutBack(alpha);
            g.getMatrices().translate(pivotX, pivotY);
            g.getMatrices().scale(s, s);
            g.getMatrices().translate(-pivotX, -pivotY);
            render.run();
            g.getMatrices().popMatrix();
        } else if (style == AnimationStyle.SLIDE) {
            g.getMatrices().pushMatrix();
            g.getMatrices().translate(0, fade * 10f);
            render.run();
            g.getMatrices().popMatrix();
        } else {
            render.run();
        }
    }

    private static final int REPLY_BAR_H = 18;
    private static final int BOTTOM_MESSAGE_PAD = 6;
    /** 引用块左侧回车箭头：逻辑尺寸 11×11，文字前留 3px 间距（见 drawQuoteEnterIcon）。 */
    private static final int QUOTE_ICON_W = 11;
    private static final int QUOTE_ICON_H = 11;
    private static final int QUOTE_ICON_GAP = 3;

    private void renderReplyBar(DrawContext g, int mouseX, int mouseY) {
        if (replyTargetIndex < 0) return;
        ChatMessageStore.ChatMessage target = ChatMessageStore.getMessageAt(replyTargetIndex);
        if (target == null) { replyTargetIndex = -1; return; }

        int notifOffset = (newMessageCount > 0) ? NOTIF_H : 0;
        int gearX = panelX + 4;
        int sendX = panelX + panelW - PAD - ICON_S + 2;
        int barX = gearX + ICON_S + 4;
        int barW = sendX - 6 - barX;
        int barY = barTop - REPLY_BAR_H - 4 - notifOffset;

        int a255 = (int) (255 * getAnimProgress());
        // 半透明底框只画一层：panel() 会先画整块描边再叠内层，两层半透明叠加后
        // 视觉上接近不透明（用户反馈“实际并没有透明”）。这里只保留一层 55% 填充。
        int barAlpha = (int) (a255 * 0.55f);
        RoundRectRenderer.fill(g, barX, barY, barX + barW, barY + REPLY_BAR_H, 7f,
            ChatBubbleTheme.alphaBlend(c().popupBg(), barAlpha));

        String sender = target.senderName().getString();
        if (sender.isEmpty()) sender = Text.translatable("e33chat.sender.system").getString();
        String preview = sender + ": " + quoteDisplay(target);
        int maxW = barW - 30;
        String display = ellipsize(preview, maxW);
        g.drawText(textRenderer, display, barX + 6, barY + (REPLY_BAR_H - textRenderer.fontHeight) / 2,
            c().textSecondary(), false);

        int cx = barX + barW - 16;
        int cy = barY + 3;
        boolean hoverX = mouseX >= cx && mouseX <= cx + 12 && mouseY >= cy && mouseY <= cy + 12;
        RoundRectRenderer.fill(g, cx, cy, cx + 12, cy + 12, 5f,
            ChatBubbleTheme.alphaBlend(c().textMuted(), a255));
        RoundRectRenderer.fill(g, cx + 1, cy + 1, cx + 11, cy + 11, 4f,
            ChatBubbleTheme.alphaBlend(c().inputBg(), a255));
        if (hoverX) {
            RoundRectRenderer.fill(g, cx + 1, cy + 1, cx + 11, cy + 11, 4f,
                ChatBubbleTheme.alphaBlend(c().popupHover(), a255));
        }
        drawCenteredCloseGlyph(g, textRenderer, cx + 6f, cy + 6f, 1f, c().closeText());
    }

    private boolean isMouseOverReplyCancel(double mx, double my) {
        if (replyTargetIndex < 0) return false;
        int notifOffset = (newMessageCount > 0) ? NOTIF_H : 0;
        int gearX = panelX + 4;
        int sendX = panelX + panelW - PAD - ICON_S + 2;
        int barX = gearX + ICON_S + 4;
        int barW = sendX - 6 - barX;
        int barY = barTop - REPLY_BAR_H - 4 - notifOffset;
        int cx = barX + barW - 16;
        int cy = barY + 3;
        return mx >= cx && mx <= cx + 12 && my >= cy && my <= cy + 12;
    }

    private void renderMentionPopup(DrawContext g, int mouseX, int mouseY) {
        if (!showMentions || mentionCandidates.isEmpty()) return;
        int maxW = 60;
        for (String name : mentionCandidates) maxW = Math.max(maxW, textRenderer.getWidth(name));
        int popupW = maxW + 12;
        int visible = Math.min(mentionCandidates.size(), 8);
        int popupH = visible * textRenderer.fontHeight + 4;
        int popupX = chatField.getX();
        int popupY = chatField.getY() - popupH - 2;
        if (popupY < msgTop) popupY = chatField.getY() + chatField.getHeight() + 2;

        int pa = (int) (255 * getAnimProgress());
        RoundRectRenderer.panel(g, popupX, popupY, popupW, popupH, 6f,
            ChatBubbleTheme.alphaBlend(c().popupBg(), pa), ChatBubbleTheme.alphaBlend(c().divider(), pa));

        int startIdx = Math.max(0, mentionIdx - visible + 1);
        int endIdx = Math.min(mentionCandidates.size(), startIdx + visible);
        if (endIdx - startIdx < visible) startIdx = Math.max(0, endIdx - visible);
        for (int i = startIdx; i < endIdx; i++) {
            int ly = popupY + 2 + (i - startIdx) * textRenderer.fontHeight;
            if (i == mentionIdx)
                g.fill(popupX + 1, ly, popupX + popupW - 1, ly + textRenderer.fontHeight, c().popupHover());
            g.drawText(textRenderer, mentionCandidates.get(i), popupX + 4, ly, c().textPrimary(), false);
        }
    }

    private void renderToast(DrawContext g) {
        int alpha;
        String text;
        int color;
        if (uploadToastTicks > 0) {
            alpha = Animation.fadeInOut(uploadToastTicks, 5, 20, 5);
            color = (alpha << 24) | 0x00FF5555;
            text = Text.translatable("e33chat.upload.failed").getString();
        } else if (uploadBusyTicks > 0) {
            // Upload-in-progress hint; cleared by the worker when the job finishes.
            // Same look as the copy toast (TOAST_BG texture + toastText color).
            alpha = 200;
            color = (alpha << 24) | (c().toastText() & 0x00FFFFFF);
            text = Text.translatable("e33chat.upload.start").getString();
        } else if (saveToastTicks > 0) {
            alpha = Animation.fadeInOut(saveToastTicks, 5, 20, 5);
            color = (alpha << 24) | (c().toastText() & 0x00FFFFFF);
            text = Text.translatable(saveToastKey).getString();
        } else {
            if (copyToastTicks <= 0) return;
            alpha = Animation.fadeInOut(copyToastTicks, 5, 20, 5);
            color = (alpha << 24) | (c().toastText() & 0x00FFFFFF);
            text = Text.translatable("e33chat.toast.copied").getString();
        }
        int tw = textRenderer.getWidth(text);
        int tx = UiLayout.centerX(panelX, panelW, tw);
        int ty = msgBottom - 24;
        // Background fades with the text, at half opacity like the strong-hint bar
        // TOAST_BG 烘焙不透明 toastBg；纹理 × 动画 alpha = 半透明淡入淡出（2.2.4 黑块根因：
        // 当时 blit 的 alpha 通道渲染不透明纯黑，改 drawWithAlpha 后纹理可覆盖 + 透明度可控
        // 已复制/上传提示也走圆角底，与其它 toast 同一套圆角；TOAST_BG 纹理是方角。
        RoundRectRenderer.fill(g, tx - 6, ty - 2, tx + tw + 6, ty + textRenderer.fontHeight + 2, 5f,
            ChatBubbleTheme.alphaBlend(c().toastBg(), alpha / 2));
        g.drawText(textRenderer, text, tx, ty, color, false);
    }

    private void executeMenuAction(int action) {
        switch (action) {
            case 0: // search
                if (quickChatPanel.visible) beginPopupClose(s -> quickCloseStart = s, () -> {
                    quickChatPanel.visible = false;
                    quickChatInput.setVisible(false);
                });
                if (emojiPanel.visible) beginPopupClose(s -> emojiCloseStart = s, () -> emojiPanel.visible = false);
                searchPanel.visible = true;
                searchAnimStart = Util.getMeasuringTimeMs();
                searchInput.setText("");
                searchMatches.clear(); searchMatchIdx = -1; searchHighlightIndex = -1;
                setFocused(searchInput);
                break;
            case 1: // quick_chat
                if (searchPanel.visible) closeSearchPanel();
                if (emojiPanel.visible) beginPopupClose(s -> emojiCloseStart = s, () -> emojiPanel.visible = false);
                quickChatPanel.visible = true;
                quickAnimStart = Util.getMeasuringTimeMs();
                quickChatPanel.scrollOffset = 0;
                quickChatInput.setText("");
                setFocused(chatField);
                break;
            case 2: { // theme
                ChatBubbleTheme next = theme().next();
                ChatBubbleClientSetup.saveConfig(ChatBubbleClientSetup.config().withTheme(next.key()));
                int editColor = c().textPrimary();
                chatField.setEditableColor(editColor);
                chatField.setUneditableColor(c().textMuted());
                sidebarSearchBox.setEditableColor(editColor);
                sidebarSearchBox.setUneditableColor(editColor);
                quickChatInput.setEditableColor(editColor);
                quickChatInput.setUneditableColor(c().textMuted());
                searchInput.setEditableColor(editColor);
                searchInput.setUneditableColor(c().textMuted());
                int cmdAlpha = next.isLight() ? 0x99 : 0xDD;
                commandSuggestions = new ChatInputSuggestor(client, this, chatField, textRenderer,
                    false, false, 1, 8, true, 0xE0000000 | (c().quoteBar() & 0xFFFFFF));
                commandSuggestions.setWindowActive(true);
                break;
            }
            case 3: // settings
                client.setScreen(new ChatBubbleConfigScreen(this));
                break;
        }
    }

    private void closeSearchPanel() {
        beginPopupClose(s -> searchCloseStart = s, () -> {
            searchPanel.visible = false;
            searchInput.setVisible(false);
        });
        searchInput.setVisible(false);
        searchMatches.clear(); searchMatchIdx = -1; searchHighlightIndex = -1;
        setFocused(chatField);
    }

    // ===== 输入框「展开全文」编辑面板 =========================================
    // 面板打开时原输入框文本**不动**，只在面板自己的 buffer 里编辑；按回车或「完成」时
    // 才把 buffer 写回 chatField 并发送。面板自己维护 cursor/anchor 和选区，因此拖选、
    // Ctrl+A/C/X/V、复制粘贴都不依赖原版单行 TextFieldWidget 的横向滚动。

    private static final class InputEditorLine {
        final String text;
        final int start;
        InputEditorLine(String text, int start) { this.text = text; this.start = start; }
    }

    private int[] inputEditorRect() {
        int h = Math.min(INPUT_EDITOR_MAX_H, Math.max(48, msgBottom - msgTop - 8));
        int x = panelX + 4;
        int w = panelW - 8;
        int y = barTop - 4 - h;
        return new int[]{x, y, w, h};
    }

    /** 「完成」按钮矩形（面板底部右侧）。 */
    private int[] inputEditorDoneRect() {
        int[] r = inputEditorRect();
        int bw = 46, bh = 16;
        return new int[]{r[0] + r[2] - bw - 6, r[1] + r[3] - bh - 4, bw, bh};
    }

    private List<InputEditorLine> buildInputEditorLines(String text, int maxW) {
        List<InputEditorLine> out = new java.util.ArrayList<>();
        StringBuilder cur = new StringBuilder();
        int start = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\n') {
                out.add(new InputEditorLine(cur.toString(), start));
                cur.setLength(0);
                start = i + 1;
                continue;
            }
            String trial = cur.toString() + c;
            if (!cur.isEmpty() && textRenderer.getWidth(trial) > maxW) {
                out.add(new InputEditorLine(cur.toString(), start));
                cur.setLength(0);
                start = i;
            }
            cur.append(c);
        }
        out.add(new InputEditorLine(cur.toString(), start));
        return out;
    }

    private int inputEditorCursorAt(double mx, double my, List<InputEditorLine> lines) {
        int[] r = inputEditorRect();
        int lineH = textRenderer.fontHeight + 1;
        int contentX = r[0] + 6;
        int firstY = r[1] + 5;
        int contentBottom = r[1] + r[3] - 22;
        int visible = Math.max(1, (contentBottom - firstY) / lineH);
        int line = MathHelper.clamp((int) ((my - firstY) / lineH) + inputEditorScroll, 0, lines.size() - 1);
        InputEditorLine l = lines.get(line);
        int rel = MathHelper.clamp((int) (mx - contentX), 0, Math.max(0, textRenderer.getWidth(l.text)));
        int best = 0;
        for (int i = 0; i <= l.text.length(); i++) {
            int w = textRenderer.getWidth(l.text.substring(0, i));
            if (w >= rel) { best = i; break; }
            best = i;
        }
        return MathHelper.clamp(l.start + best, 0, inputEditorText.length());
    }

    private void toggleInputEditor() {
        if (inputEditorOpen) { cancelInputEditor(); return; }
        inputEditorText = chatField.getText();
        inputEditorCursor = inputEditorText.length();
        inputEditorAnchor = inputEditorCursor;
        inputEditorOpen = true;
        inputEditorStart = Util.getMeasuringTimeMs();
        inputEditorCloseStart = 0;
        inputEditorScroll = 0;
        inputEditorDragging = false;
    }

    private void cancelInputEditor() {
        if (!inputEditorOpen || inputEditorCloseStart > 0) return;
        inputEditorDragging = false;
        beginPopupClose(s -> inputEditorCloseStart = s, () -> inputEditorOpen = false);
    }

    /** 回车/完成：只把面板 buffer 写回原输入框，不自动发送。 */
    private void commitInputEditor() {
        if (!inputEditorOpen) return;
        String text = inputEditorText;
        inputEditorOpen = false;
        inputEditorCloseStart = 0;
        inputEditorDragging = false;
        chatField.setText(text.replace('\n', ' ').replace('\r', ' '));
        setFocused(chatField);
        chatField.setCursorToEnd(false);
    }

    /** 输入框右上角圆形展开按钮：圆心落在右上圆角弧线上（45° 点）。 */
    private int[] inputEditorButtonRect() {
        int ibX = inputBaseX();
        int ibW = chatField.getWidth() + INPUT_CURSOR_RESERVE + INPUT_EDITOR_RESERVE;
        int ibY = inputBarY();
        int d = INPUT_EDITOR_BTN_S;
        // 输入框视觉矩形 = ibX-2 .. ibX+ibW+2、ibY-2 .. ibY+ibH+2，圆角半径 r=6。
        // 右上圆角圆心 = (视觉右-r, 视觉上+r)；45° 弧点 = 圆心 + (r/√2, -r/√2)。
        // r=6 时该点取整正好是内框右上角 (ibX+ibW, ibY)，即圆角边上。
        int cx = ibX + ibW;
        int cy = ibY;
        return new int[]{cx - d / 2, cy - d / 2, d, d};
    }

    private boolean isMouseOverInputEditorArrow(double mx, double my) {
        int[] r = inputEditorButtonRect();
        return mx >= r[0] - 2 && mx <= r[0] + r[2] + 2
            && my >= r[1] - 2 && my <= r[1] + r[3] + 2;
    }

    private void clampInputEditorCursor() {
        inputEditorCursor = MathHelper.clamp(inputEditorCursor, 0, inputEditorText.length());
        inputEditorAnchor = MathHelper.clamp(inputEditorAnchor, 0, inputEditorText.length());
    }

    private boolean inputEditorHasSelection() {
        return inputEditorAnchor != inputEditorCursor;
    }

    private void inputEditorDeleteSelection() {
        if (!inputEditorHasSelection()) return;
        int a = Math.min(inputEditorAnchor, inputEditorCursor);
        int b = Math.max(inputEditorAnchor, inputEditorCursor);
        inputEditorText = inputEditorText.substring(0, a) + inputEditorText.substring(b);
        inputEditorCursor = inputEditorAnchor = a;
    }

    private void inputEditorInsert(String value) {
        if (value == null || value.isEmpty()) return;
        inputEditorDeleteSelection();
        inputEditorText = inputEditorText.substring(0, inputEditorCursor) + value
            + inputEditorText.substring(inputEditorCursor);
        inputEditorCursor += value.length();
        inputEditorAnchor = inputEditorCursor;
        clampInputEditorCursor();
        playInputEditorTypingSound();
    }

    private void inputEditorMove(int target, boolean selecting) {
        inputEditorCursor = MathHelper.clamp(target, 0, inputEditorText.length());
        if (!selecting) inputEditorAnchor = inputEditorCursor;
    }

    /** 消息区扩展输入面板不是原版 TextFieldWidget，Sounds 模组不会给它打字音效；
     *  这里反射调用该模组配置好的 typingSoundEffect，保持与原输入框一致的音色/音量。 */
    private void playInputEditorTypingSound() {
        if (!inputEditorSoundResolved) {
            inputEditorSoundResolved = true;
            try {
                if (FabricLoader.getInstance().isModLoaded("sounds")) {
                    Class<?> configClass = Class.forName("dev.imb11.sounds.config.UISoundsConfig");
                    Class<?> soundsConfig = Class.forName("dev.imb11.sounds.config.SoundsConfig");
                    Object config = soundsConfig.getMethod("get", Class.class).invoke(null, configClass);
                    Object effect = configClass.getField("typingSoundEffect").get(config);
                    inputEditorTypingPlay = effect.getClass().getMethod("playSound");
                    inputEditorTypingSound = effect;
                }
            } catch (Throwable ignored) {
                // 未安装/版本变化：保持安静，不影响输入。
            }
        }
        if (inputEditorTypingSound == null || inputEditorTypingPlay == null) return;
        try {
            inputEditorTypingPlay.invoke(inputEditorTypingSound);
        } catch (Throwable ignored) {
            // 单个按键音效失败不能影响输入。
        }
    }

    private boolean handleInputEditorKey(net.minecraft.client.input.KeyInput input) {
        int key = input.key();
        boolean ctrl = (input.modifiers() & 0x2) != 0;
        boolean shift = (input.modifiers() & 0x1) != 0;
        if (key == 257
            || key == 335) {
            commitInputEditor();
            return true;
        }
        if (key == 256) {
            cancelInputEditor();
            return true;
        }
        if (ctrl) {
            if (key == 65) {
                inputEditorAnchor = 0; inputEditorCursor = inputEditorText.length(); return true;
            }
            if (key == 67) {
                if (inputEditorHasSelection()) {
                    int a = Math.min(inputEditorAnchor, inputEditorCursor);
                    int b = Math.max(inputEditorAnchor, inputEditorCursor);
                    client.keyboard.setClipboard(inputEditorText.substring(a, b));
                }
                return true;
            }
            if (key == 88) {
                if (inputEditorHasSelection()) {
                    int a = Math.min(inputEditorAnchor, inputEditorCursor);
                    int b = Math.max(inputEditorAnchor, inputEditorCursor);
                    client.keyboard.setClipboard(inputEditorText.substring(a, b));
                    inputEditorDeleteSelection();
                    playInputEditorTypingSound();
                }
                return true;
            }
            if (key == 86) {
                if (pasteImageCodesFromClipboard()) return true;
                inputEditorInsert(client.keyboard.getClipboard());
                return true;
            }
        }
        if (key == 259) {
            if (inputEditorHasSelection()) {
                inputEditorDeleteSelection();
                playInputEditorTypingSound();
            } else if (inputEditorCursor > 0) {
                inputEditorText = inputEditorText.substring(0, inputEditorCursor - 1) + inputEditorText.substring(inputEditorCursor);
                inputEditorCursor--; inputEditorAnchor = inputEditorCursor;
                playInputEditorTypingSound();
            }
            return true;
        }
        if (key == 261) {
            if (inputEditorHasSelection()) {
                inputEditorDeleteSelection();
                playInputEditorTypingSound();
            } else if (inputEditorCursor < inputEditorText.length()) {
                inputEditorText = inputEditorText.substring(0, inputEditorCursor) + inputEditorText.substring(inputEditorCursor + 1);
                playInputEditorTypingSound();
            }
            return true;
        }
        if (key == 263) {
            inputEditorMove(inputEditorCursor - 1, shift); return true;
        }
        if (key == 262) {
            inputEditorMove(inputEditorCursor + 1, shift); return true;
        }
        if (key == 265
                || key == 264) {
            List<InputEditorLine> ls = buildInputEditorLines(inputEditorText, inputEditorRect()[2] - 14);
            int line = 0, col = 0;
            for (int i = 0; i < ls.size(); i++) {
                InputEditorLine l = ls.get(i);
                if (inputEditorCursor >= l.start && inputEditorCursor <= l.start + l.text.length()) {
                    line = i; col = inputEditorCursor - l.start; break;
                }
            }
            int nl = MathHelper.clamp(line + (key == 264 ? 1 : -1), 0, ls.size() - 1);
            InputEditorLine target = ls.get(nl);
            inputEditorMove(target.start + Math.min(col, target.text.length()), shift);
            return true;
        }
        if (key == 268) {
            inputEditorMove(0, shift); return true;
        }
        if (key == 269) {
            inputEditorMove(inputEditorText.length(), shift); return true;
        }
        return true; // 面板打开时吞掉所有其它按键，避免漏给原输入框
    }

    private boolean handleInputEditorChar(int codepoint) {
        String s = new String(Character.toChars(codepoint));
        if (s.equals("\n") || s.equals("\r")) return true;
        inputEditorInsert(s);
        return true;
    }

    /** 输入框编辑弹层也用彩色 Fluent 字形：给私有区字符单独上白色样式，其余沿用 base color。 */
    private static Text styledInputText(String text) {
        if (text == null || text.isEmpty()) return Text.literal("");
        MutableText out = Text.literal("");
        int i = 0;
        while (i < text.length()) {
            int cp = text.codePointAt(i);
            int step = Character.charCount(cp);
            boolean emoji = isFluentEmoji(cp);
            int j = i + step;
            while (j < text.length() && isFluentEmoji(text.codePointAt(j)) == emoji) {
                j += Character.charCount(text.codePointAt(j));
            }
            MutableText part = Text.literal(text.substring(i, j));
            if (emoji) part.setStyle(Style.EMPTY.withColor(TextColor.fromRgb(0xFFFFFF)));
            out.append(part);
            i = j;
        }
        return out;
    }

    private void renderInputEditor(DrawContext g, int mouseX, int mouseY) {
        if (!inputEditorOpen) return;
        renderPopupWithAnim(g, inputEditorStart, inputEditorCloseStart,
            a -> () -> drawInputEditor(g, mouseX, mouseY, a));
    }

    private void drawInputEditor(DrawContext g, int mouseX, int mouseY, float alpha) {
        int[] r = inputEditorRect();
        int a255 = (int) (255 * alpha);
        RoundRectRenderer.panel(g, r[0], r[1], r[2], r[3], 8f,
            ChatBubbleTheme.alphaBlend(c().popupBg(), (int) (238 * alpha)),
            ChatBubbleTheme.alphaBlend(c().divider(), a255));
        List<InputEditorLine> lines = buildInputEditorLines(inputEditorText, r[2] - 14);
        int lineH = textRenderer.fontHeight + 1;
        int contentX = r[0] + 6;
        int firstY = r[1] + 5;
        int contentBottom = r[1] + r[3] - 22;
        int visible = Math.max(1, (contentBottom - firstY) / lineH);
        int maxScroll = Math.max(0, lines.size() - visible);
        inputEditorScroll = MathHelper.clamp(inputEditorScroll, 0, maxScroll);
        int selA = Math.min(inputEditorAnchor, inputEditorCursor);
        int selB = Math.max(inputEditorAnchor, inputEditorCursor);
        for (int i = 0; i < visible && i + inputEditorScroll < lines.size(); i++) {
            InputEditorLine l = lines.get(i + inputEditorScroll);
            int ly = firstY + i * lineH;
            int a = Math.max(selA, l.start) - l.start;
            int b = Math.min(selB, l.start + l.text.length()) - l.start;
            if (b > a) {
                int sx1 = contentX + textRenderer.getWidth(l.text.substring(0, a));
                int sx2 = contentX + textRenderer.getWidth(l.text.substring(0, b));
                g.fill(sx1, ly - 1, sx2, ly + textRenderer.fontHeight, ChatTextSelection.selectionBg());
            }
            g.drawText(textRenderer, styledInputText(l.text), contentX, ly,
                ChatBubbleTheme.alphaBlend(c().textPrimary(), a255), false);
        }
        if (inputEditorCursor == inputEditorAnchor) {
            int caretLine = lines.size() - 1;
            int caretCol = 0;
            for (int i = 0; i < lines.size(); i++) {
                InputEditorLine l = lines.get(i);
                if (inputEditorCursor >= l.start && inputEditorCursor <= l.start + l.text.length()) {
                    caretLine = i; caretCol = inputEditorCursor - l.start; break;
                }
            }
            int cy = firstY + (caretLine - inputEditorScroll) * lineH;
            if (cy >= firstY - 1 && cy <= contentBottom) {
                InputEditorLine l = lines.get(caretLine);
                int cx = contentX + textRenderer.getWidth(l.text.substring(0, Math.min(caretCol, l.text.length())));
                if (System.currentTimeMillis() / 500L % 2L == 0L) {
                    g.fill(cx, cy, cx + 1, cy + textRenderer.fontHeight,
                        ChatBubbleTheme.alphaBlend(c().nameColor(), a255));
                }
            }
        }
        if (maxScroll > 0) {
            int trackX = r[0] + r[2] - 4;
            int trackTop = r[1] + 4;
            int trackH = contentBottom - trackTop;
            g.fill(trackX, trackTop, trackX + 2, trackTop + trackH,
                ChatBubbleTheme.alphaBlend(c().divider(), a255));
            int thumbH = Math.max(8, trackH * visible / Math.max(1, lines.size()));
            int thumbY = trackTop + (maxScroll == 0 ? 0 : (trackH - thumbH) * inputEditorScroll / maxScroll);
            g.fill(trackX, thumbY, trackX + 2, thumbY + thumbH,
                ChatBubbleTheme.alphaBlend(c().quoteBar(), a255));
        }
        // 底部完成按钮
        int[] d = inputEditorDoneRect();
        boolean hover = mouseX >= d[0] && mouseX <= d[0] + d[2] && mouseY >= d[1] && mouseY <= d[3];
        RoundRectRenderer.fill(g, d[0], d[1], d[0] + d[2], d[1] + d[3], 5f,
            ChatBubbleTheme.alphaBlend(c().textMuted(), a255));
        RoundRectRenderer.fill(g, d[0] + 1, d[1] + 1, d[0] + d[2] - 1, d[1] + d[3] - 1, 4f,
            ChatBubbleTheme.alphaBlend(hover ? c().popupHover() : c().inputBg(), a255));
        String done = "完成";
        g.drawText(textRenderer, done, d[0] + (d[2] - textRenderer.getWidth(done)) / 2,
            d[1] + (d[3] - textRenderer.fontHeight) / 2,
            ChatBubbleTheme.alphaBlend(c().textPrimary(), a255), false);
    }

    /** 返回 true 表示这次点击已被编辑面板吞掉。 */
    private boolean handleInputEditorClick(double mx, double my) {
        if (!inputEditorOpen) return false;
        int[] d = inputEditorDoneRect();
        if (mx >= d[0] && mx <= d[0] + d[2] && my >= d[1] && my <= d[1] + d[3]) {
            commitInputEditor();
            return true;
        }
        int[] r = inputEditorRect();
        if (mx < r[0] || mx > r[0] + r[2] || my < r[1] || my > r[1] + r[3]) {
            cancelInputEditor();
            return false;
        }
        List<InputEditorLine> lines = buildInputEditorLines(inputEditorText, r[2] - 14);
        inputEditorCursor = inputEditorCursorAt(mx, my, lines);
        inputEditorAnchor = inputEditorCursor;
        inputEditorDragging = true;
        setDragging(true);
        return true;
    }

    private void renderBottomBar(DrawContext g, int mouseX, int mouseY, float panelAlpha) {
        int a255 = (int) (255 * panelAlpha);
        int barBg = ChatBubbleTheme.alphaBlend(c().barBg(), a255);
        g.fill(panelX, barTop, panelX + panelW, panelTop + panelHeight, barBg);
        ColoredTextureRenderer.drawWithAlpha(g, UiTextureManager.rl(UiElement.DIVIDER), panelX, barTop, panelW, 1, panelAlpha);

        int iconY = barTop + (BAR_H - ICON_S) / 2;

        int ibX = inputBaseX();
        int ibY = inputBarY();
        // 输入框本体宽 = 文字框宽 + 右侧给光标预留的一个字母宽（见 INPUT_CURSOR_RESERVE：
        // 文本区收窄、底板补回，总视觉宽度不变，光标不会压到边框外）。
        int ibW = chatField.getWidth() + INPUT_CURSOR_RESERVE + INPUT_EDITOR_RESERVE;
        int ibH = inputBarH();
        int inputBg = ChatBubbleTheme.alphaBlend(c().inputBg(), a255);
        // 输入框保持圆角（底栏已改为直角；输入框是独立控件，圆角半径与底栏图标按钮一致）
        RoundRectRenderer.fill(g, ibX - INPUT_BOX_OUTSET, ibY - INPUT_BOX_OUTSET,
            ibX + ibW + INPUT_BOX_OUTSET, ibY + ibH + INPUT_BOX_OUTSET, 6f, inputBg);
        boolean hoverInput = mouseX >= ibX - 1 && mouseX <= ibX + ibW && mouseY >= ibY && mouseY <= ibY + ibH;
        if (hoverInput || chatField.isFocused()) {
            int bcol = ChatBubbleTheme.alphaBlend(c().textMuted(), a255);
            RoundRectRenderer.fill(g, ibX - INPUT_BOX_OUTSET, ibY - INPUT_BOX_OUTSET,
                ibX + ibW + INPUT_BOX_OUTSET, ibY + ibH + INPUT_BOX_OUTSET, 6f, bcol);
            RoundRectRenderer.fill(g, ibX - 1, ibY - 1, ibX + ibW + 1, ibY + ibH + 1, 5f, inputBg);
        }

        // 动作前缀不再单独绘制：它是输入框文本的一部分，由 {@link #formatActionPrefix}
        // 用强调色染开头那段 `【…】`（同一行文字、同一字号，退格/选中删除都正常）。

        int gearX = panelX + 4;
        int sendX = panelX + panelW - PAD - ICON_S + 2;
        int emojiX = sendX - ICON_S - 4;
        int imageX = emojiX - ICON_S - 4;

        boolean hoverGear = mouseX >= gearX && mouseX <= gearX + ICON_S
            && mouseY >= iconY && mouseY <= iconY + ICON_S;
        drawIconButton(g, iconTex("settings"), gearX, iconY, ICON_S - 1, getAnimProgress(), hoverGear);

        boolean hoverImage = mouseX >= imageX && mouseX <= imageX + ICON_S
            && mouseY >= iconY && mouseY <= iconY + ICON_S;
        drawIconButton(g, iconTex("image"), imageX, iconY, ICON_S - 1, getAnimProgress(), hoverImage);

        boolean hoverEmoji = mouseX >= emojiX && mouseX <= emojiX + ICON_S
            && mouseY >= iconY && mouseY <= iconY + ICON_S;
        drawIconButton(g, iconTex("emoji"), emojiX, iconY, ICON_S - 1, getAnimProgress(), hoverEmoji || emojiPanel.visible);

        boolean hoverSend = mouseX >= sendX && mouseX <= sendX + ICON_S
            && mouseY >= iconY && mouseY <= iconY + ICON_S;
        drawIconButton(g, iconTex("send"), sendX, iconY, ICON_S - 1, getAnimProgress(), hoverSend);

        // 输入框右上角的圆形展开按钮：用圆盖住输入框该角，箭头在圆心。
        int[] ar = inputEditorButtonRect();
        boolean hoverEditorArrow = mouseX >= ar[0] - 2 && mouseX <= ar[0] + ar[2] + 2
            && mouseY >= ar[1] - 2 && mouseY <= ar[1] + ar[3] + 2;
        int arrowBorder = ChatBubbleTheme.alphaBlend(
            hoverEditorArrow ? c().nameColor() : c().textMuted(), a255);
        int arrowBg = ChatBubbleTheme.alphaBlend(c().inputBg(), a255);
        RoundRectRenderer.fill(g, ar[0], ar[1], ar[0] + ar[2], ar[1] + ar[3], 3f, arrowBorder);
        RoundRectRenderer.fill(g, ar[0] + 1, ar[1] + 1, ar[0] + ar[2] - 1, ar[1] + ar[3] - 1,
            2f, arrowBg);
        int arrowColor = ChatBubbleTheme.alphaBlend(
            hoverEditorArrow ? c().nameColor() : c().textMuted(), a255);
        // 边框保持原来的 6px（内层 4×4）不变，只在边框内把箭头画大：
        // 不再缩放 9px 的 “^” 位图字形（0.5 倍只有 2.5×1.5 逻辑像素；放大成小数在 2×/4× 下
        // 会丢笔画或发糊）。改按逻辑像素直接画一个 3×2 的 ∧：在 4×4 内层里左右各留 0.5、
        // 上下各留 1 逻辑像素，所有偶数 GUI 缩放下都是整数物理像素，清晰且比原 “^” 更大。
        int arrowX = ar[0] + 1;
        int arrowY = ar[1] + 2;
        g.getMatrices().pushMatrix();
        g.getMatrices().translate(0.5f, 0f);
        g.fill(arrowX + 1, arrowY, arrowX + 2, arrowY + 1, arrowColor);
        g.fill(arrowX, arrowY + 1, arrowX + 1, arrowY + 2, arrowColor);
        g.fill(arrowX + 2, arrowY + 1, arrowX + 3, arrowY + 2, arrowColor);
        g.getMatrices().popMatrix();
    }

    /** Each bottom-bar icon sits in its own rounded button with a thin border ring ( ? style). */
    private void drawIconButton(DrawContext g, Identifier tex, int x, int y, int size, float alpha, boolean hover) {
        int a255 = (int) (255 * alpha);
        int pad = 1;
        int bx = x - pad, by = y - pad, bw = size + pad * 2, bh = size + pad * 2;
        if (bw <= 0 || bh <= 0) return;
        int border = ChatBubbleTheme.alphaBlend(c().textMuted(), a255);
        int bg = ChatBubbleTheme.alphaBlend(c().inputBg(), a255);
        // Rounded border ring: border-coloured rounded fill, then inner bg rounded fill.
        RoundRectRenderer.fill(g, bx, by, bx + bw, by + bh, 6f, border);
        RoundRectRenderer.fill(g, bx + 1, by + 1, bx + bw - 1, by + bh - 1, 5f, bg);
        if (hover)
            // 只填内层，避免悬停色盖住 1px 圆角描边（所有图标按钮统一）
            RoundRectRenderer.fill(g, bx + 1, by + 1, bx + bw - 1, by + bh - 1, 5f,
                ChatBubbleTheme.alphaBlend(c().popupHover(), a255));
        int glyph = Math.min(BAR_ICON_S, size);
        drawTextureIconAlpha(g, tex, x + (size - glyph) / 2, y + (size - glyph) / 2, glyph, alpha);
    }



    static void drawTextureIcon(DrawContext g, Identifier tex, int x, int y, int size) {
        drawTextureIconAlpha(g, tex, x, y, size, 1f);
    }

    /** 带透明度图标的绘制：与 drawTextureIcon 同采样语义，但走 ?alpha 的渲染路径（弹层淡入用） ?*/
    public static void drawTextureIconAlpha(DrawContext g, Identifier tex, int x, int y, int size, float alpha) {
        if (alpha <= 0.003f) return;
        if (size < 16) {
            ColoredTextureRenderer.drawWithAlpha(g, tex, x, y, size, size, 1f, 1f, 14, 14, 16, 16, alpha);
        } else {
            ColoredTextureRenderer.drawWithAlpha(g, tex, x, y, size, size, 0f, 0f, size, size, size, size, alpha);
        }
    }

    /** 带 tint 的图标绘制：采样语义与 {@link #drawTextureIconAlpha} 完全一致（size<16 时
     *  裁掉 1px 边、从 14x14 区域缩放），颜色改成 **纹理色 × argb**（GUI_TEXTURED 顶点色调制）。
     *  只对白色剪影贴图有意义：白 × 紫 = 紫；深色贴图乘紫会发黑，所以染色前要先选对贴图。 */
    public static void drawTintedIcon(DrawContext g, Identifier tex, int x, int y, int size, int argb) {
        if (((argb >>> 24) & 0xFF) <= 1) return;
        if (size < 16) {
            ColoredTextureRenderer.drawTinted(g, tex, x, y, size, size, 1f, 1f, 14, 14, 16, 16, argb);
        } else {
            ColoredTextureRenderer.drawTinted(g, tex, x, y, size, size, 0f, 0f, size, size, size, size, argb);
        }
    }

    /**
     * 居中画 “✕” 字形（标题/回复条/图片预览/表情包/图片查看器/自定义词条等所有关闭按钮共用）。
     * 默认字体的 “✕” 墨迹中心比度量框中心偏左上 0.25 字体单位；按 scale 缩放前补
     * {@code 0.25 * scale} 逻辑像素，让墨迹包围盒（而不是度量框）落在 (centerX, centerY)。
     */
    public static void drawCenteredCloseGlyph(DrawContext g, net.minecraft.client.font.TextRenderer font, float centerX, float centerY,
                                              float scale, int color) {
        g.getMatrices().pushMatrix();
        g.getMatrices().translate(centerX + 0.25f * scale, centerY + 0.25f * scale);
        if (scale != 1f) g.getMatrices().scale(scale, scale);
        g.drawText(font, "✕", -font.getWidth("✕") / 2, -font.fontHeight / 2, color, false);
        g.getMatrices().popMatrix();
    }

    /**
     * 居中画几何 “+”（默认字体的 "+" 笔画只有 1px 且基线偏上，小按钮里用两条粗短条按中心线画）。
     * 横条 [cx-arm, cx+arm) × 2px，竖条 [cy-arm, cy+arm) × 2px，严格以 (cx, cy) 为中心。
     */
    public static void drawCenteredPlus(DrawContext g, int cx, int cy, int arm, int thick, int color) {
        int h0 = cy - thick / 2;
        RoundRectRenderer.fill(g, cx - arm, h0, cx + arm, h0 + thick, 1f, color);
        int v0 = cx - thick / 2;
        RoundRectRenderer.fill(g, v0, cy - arm, v0 + thick, cy + arm, 1f, color);
    }

    /**
     * 引用块的“回车”箭头（↳）：原 Unicode 字形细且垂直偏上，改为 11×11 抗锯齿图标
     * （轮廓由 {@link RoundRectRenderer#drawQuoteEnter} 烘焙；粗笔画、圆头圆角）。
     * 颜色由调用方传入（主题强调色 {@code c.quoteBar()}），并在引用条高度内垂直居中。
     * 注意：BEIGE 主题的 {@code iconHover} 是浅米色（#D5D0B8，用作默认气泡/悬停底），
     * 不是强调色；真正的主题强调色统一取 {@code quoteBar()}（BEIGE=#A66B24）。
     */
    private static void drawQuoteEnterIcon(DrawContext g, int x, int y, float scale, int color) {
        if (((color >>> 24) & 0xFF) <= 1) return;
        g.getMatrices().pushMatrix();
        g.getMatrices().translate(x, y);
        if (scale != 1f) g.getMatrices().scale(scale, scale);
        RoundRectRenderer.drawQuoteEnter(g, 0, 0, QUOTE_ICON_W, color);
        g.getMatrices().popMatrix();
    }

    private void drawPlayerHead(DrawContext g, Identifier skin, int x, int y, int baseSize, int hatSize, float alpha) {
        if (alpha <= 0.003f) return;
        ColoredTextureRenderer.drawWithAlpha(g, skin, x, y, baseSize, baseSize, 8.0F, 8.0F, 8, 8, 64, 64, alpha);
        int hatOff = (hatSize - baseSize) / 2;
        ColoredTextureRenderer.drawWithAlpha(g, skin, x - hatOff, y - hatOff, hatSize, hatSize, 40.0F, 8.0F, 8, 8, 64, 64, alpha);
    }





    /** 左键是否按在引用块上（引用文字之外的内边距也算）；命中则记为待派发的引用点击 ?*/
    private boolean beginQuotePress(double mouseX, double mouseY) {
        int owner = quoteOwnerAt(mouseX, mouseY);
        quoteJumpLog(() -> "[e33chat] QUOTEJUMP | PRESSPROBE | local=(" + mouseX + "," + mouseY
            + ") owner=" + owner + " rects=" + quoteRects.size() + " msgArea=[" + msgTop + "," + msgBottom + "]"
            + (owner >= 0 ? " rect=" + java.util.Arrays.toString(quoteRects.get(quoteOwnerRectIndex)) : ""));
        if (owner < 0) return false;
        quotePressX = mouseX;
        quotePressY = mouseY;
        return true;
    }

    /** 命中引用块时返回「持有该引用的消息」下标（全量列表下标，与 bubbleRects 同一套），否 ?-1 ?*/
    private int quoteOwnerAt(double mouseX, double mouseY) {
        quoteOwnerRectIndex = -1;
        if (mouseY < msgTop || mouseY > msgBottom) return -1;
        for (int i = quoteRects.size() - 1; i >= 0; i--) {
            int[] r = quoteRects.get(i);
            if (mouseX >= r[0] && mouseX <= r[0] + r[2] && mouseY >= r[1] && mouseY <= r[1] + r[3]) {
                quoteOwnerRectIndex = i;
                return r[4];
            }
        }
        return -1;
    }

    /** 双击引用块：滚动到被引用的原消息并短暂高亮；原消息已不在列表时静默无操作（只吞掉这次双击）。
     *  单击不会走到这里（单击保持选字/无操作），所以这里每触发一次只跳一次。 */
    private boolean handleQuoteClick(double mouseX, double mouseY) {
        int owner = quoteOwnerAt(mouseX, mouseY);
        quoteJumpLog(() -> "[e33chat] QUOTEJUMP | CLICK | local=(" + mouseX + "," + mouseY
            + ") owner=" + owner + " rects=" + quoteRects.size()
            + (quoteOwnerRectIndex >= 0 ? " rect=" + java.util.Arrays.toString(quoteRects.get(quoteOwnerRectIndex)) : ""));
        if (owner < 0) return false;
        int target = resolveQuoteTarget(owner);
        if (target >= 0) {
            // 先关掉「自动滚到底」和还在跑的旧滚动动画，**再**让 jumpToMessage 起一段跳转动画。
            // 顺序不能反：之前是在 jumpToMessage 之后把 scrollAnimActive 置 false，
            // 等于把刚起的那段跳转动画立刻掐掉 → 双击引用完全不跳。
            scrollToBottom = false;
            scrollAnimActive = false;
            int before = scrollOffset;
            jumpToMessage(target);
            lastScrollTime = Util.getMeasuringTimeMs();
            quoteFlashMsg = ChatMessageStore.getMessages().get(target);
            quoteFlashStart = Util.getMeasuringTimeMs();
            final int after = scrollOffset;
            final int tgt = target;
            quoteJumpLog(() -> "[e33chat] QUOTEJUMP | JUMP-EXEC | target=" + tgt
                + " scrollOffset " + before + " -> " + after + " maxScroll=" + maxScroll
                + " msgTotalH=" + messageTotalH + " scrollToBottom=" + scrollToBottom
                + " flash=" + (quoteFlashMsg != null));
            quoteJumpFrameLogs = 3;
        } else {
            quoteJumpLog(() -> "[e33chat] QUOTEJUMP | ABORT | owner=" + owner
                + " reason=no target (hash miss + map miss + content miss)");
        }
        return true;
    }

    /** 最后一级兜底（src=content）：指纹表也查不到时，在当前显示的列表里从该消息往前找
     *  「发送者 + 内容」都吻合的一条。内容重复时取「离引用消息最近」的那条（更可能是本人
     *  引用的目标）；找不到（已被历史清理 / 不在当前视图）返回 -1，由调用方静默处理。
     *  日志统一带 src=content 以便和 src=hash / src=map 区分。 */
    private int findQuotedMessage(int ownerIndex) {
        List<ChatMessageStore.ChatMessage> full = ChatMessageStore.getMessages();
        if (ownerIndex < 0 || ownerIndex >= full.size()) {
            quoteJumpLog(() -> "[e33chat] QUOTEJUMP | FIND | ownerIndex out of range | owner=" + ownerIndex
                + " full=" + full.size());
            return -1;
        }
        ChatMessageStore.ChatMessage owner = full.get(ownerIndex);
        String quoted = owner.replyContent();
        if (quoted == null || quoted.isEmpty()) {
            quoteJumpLog(() -> "[e33chat] QUOTEJUMP | FIND | replyContent EMPTY | owner=" + ownerIndex);
            return -1;
        }
        List<ChatMessageStore.ChatMessage> shown = whisperPartner != null
            ? ChatMessageStore.getWhisperMessages(whisperPartner)
            : ChatMessageStore.getPublicMessages();
        int scanned = 0;
        int cmpLogged = 0;
        StringBuilder nearMiss = new StringBuilder();
        // 先定位 owner 在「显示列表」里的位置，再只往前扫 —— owner 往往就是最新一条，
        // 若从末尾开始扫会在第一轮就撞到它自己并 break（这正是 scanned=0、永不命中的根因）。
        int ownerShown = -1;
        for (int i = shown.size() - 1; i >= 0; i--) {
            if (shown.get(i) == owner) { ownerShown = i; break; }
        }
        if (ownerShown < 0) {
            quoteJumpLog(() -> "[e33chat] QUOTEJUMP | FIND | owner not in shown list | owner=" + ownerIndex
                + " shown=" + shown.size());
            return -1;
        }
        // 从「离引用消息最近」的那条往前扫：内容完全相同的多条里，离得最近的最可能就是
        // 用户当初引用的那一条（精确表命中时根本不会走到这里，所以这仅是兜底猜测）。
        for (int i = ownerShown - 1; i >= 0; i--) {
            ChatMessageStore.ChatMessage m = shown.get(i);
            if (m.isSystem()) continue;
            scanned++;
            String cand = ChatMessageStore.singleLine(m.content().getString());
            if (!cand.equals(quoted)) {
                // 记录「发送者一致但文本不等」的最近几条：这是 B  ?bug 的直接证
if (cmpLogged < 3 && quoteSenderMatches(m, owner.replySender())) {
                    cmpLogged++;
                    nearMiss.append("\n  [SM] quoted='").append(quoted).append("' vs cand='").append(cand).append('\'');
                }
                continue;
            }
            if (!quoteSenderMatches(m, owner.replySender())) continue;
            // 命中必须落在全量下标空间里（jumpToMessage / 气泡绘制都用它）
            for (int f = ownerIndex - 1; f >= 0; f--) {
                if (full.get(f) == m) {
                    final int hit = f;
                    final int sc2 = scanned;
                    quoteJumpLog(() -> "[e33chat] QUOTEJUMP | FIND | src=content owner=" + ownerIndex
                        + " replySender='" + owner.replySender() + "' replyContent='" + quoted + "'"
                        + " shown=" + shown.size() + " scanned=" + sc2 + " result=" + hit);
                    return f;
                }
            }
        }
        final int sc = scanned;
        final String nm = nearMiss.toString();
        quoteJumpLog(() -> "[e33chat] QUOTEJUMP | FIND | src=content owner=" + ownerIndex
            + " replySender='" + owner.replySender() + "' replyContent='" + quoted + "'"
            + " shown=" + shown.size() + " scanned=" + sc + " result=-1" + nm);
        return -1;
    }

    /** 引用块里的发送者名与候选消息是否同一人（优先原始玩家名，其次显示名，可能带前缀/后缀） ?*/
    private static boolean quoteSenderMatches(ChatMessageStore.ChatMessage m, String replySender) {
        if (replySender == null || replySender.isEmpty()) return true;
        String raw = m.rawPlayerName();
        if (raw != null && raw.equals(replySender)) return true;
        String name = m.senderName().getString();
        return name.equals(replySender) || (!name.isEmpty() && name.contains(replySender));
    }

    /** 记住「刚发出的这条自己消息引用了谁」：offset = 自己的下标 - 目标下标。
     *  同时写身份键与指纹别名，表容量固定（FIFO 淘汰），不会随聊天无限增长。 */
    private void rememberQuoteTarget(ChatMessageStore.ChatMessage sent, int selfIndex, int targetIndex) {
        if (sent == null || selfIndex < 0 || targetIndex < 0 || selfIndex <= targetIndex) return;
        int offset = selfIndex - targetIndex;
        String fp = quoteFingerprint(sent);
        quoteTargetByMessage.put(sent, offset);
        quoteTargetByFingerprint.put(fp, offset);
        quoteTargetOrder.addLast(sent);
        while (quoteTargetOrder.size() > QUOTE_TARGET_MAX) {
            ChatMessageStore.ChatMessage old = quoteTargetOrder.pollFirst();
            if (old == null) continue;
            quoteTargetByMessage.remove(old);
            quoteTargetByFingerprint.remove(quoteFingerprint(old));
        }
    }

    /** 身份之外的稳定别名：内容哈希 + 发送毫秒（withSenderName / withReply 换实例时不变；
     *  withMerge 只发生在同内容连发，会改 time，那种情况退回内容匹配）。 */
    private static String quoteFingerprint(ChatMessageStore.ChatMessage m) {
        return m == null ? "" : m.messageHash() + "@" + m.time();
    }

    /** 按对象身份取全量下标（不能用 List.indexOf：ChatMessage 是 record，equals 是值相等）。 */
    private static int indexOfIdentity(List<ChatMessageStore.ChatMessage> list, ChatMessageStore.ChatMessage msg) {
        if (list == null || msg == null) return -1;
        for (int i = list.size() - 1; i >= 0; i--) {
            if (list.get(i) == msg) return i;
        }
        return -1;
    }

    /** 引用块指向哪条：① 服务端同步回来的被引用消息指纹（src=hash，跨客户端精确）
     *  → ② 发送时记下的本地精确关系（src=map）→ ③ 内容匹配兜底（src=content）。
     *  精确表两条通道：对象身份（同实例）+ 指纹（实例被 withSenderName 换掉后仍能接上）。
     *  命中后不删键（同一引用块重复双击仍精确），靠 QUOTE_TARGET_MAX 的 FIFO 上限回收。
     *  全程不抛异常：对象被替换 / 下标越界 / 表里没有，都只是走兜底。 */
    private int resolveQuoteTarget(int ownerIndex) {
        List<ChatMessageStore.ChatMessage> full = ChatMessageStore.getMessages();
        if (ownerIndex >= 0 && ownerIndex < full.size()) {
            ChatMessageStore.ChatMessage owner = full.get(ownerIndex);
            int byHash = findQuotedByHash(owner, ownerIndex);
            if (byHash >= 0) return byHash;
            Integer offset = quoteTargetByMessage.get(owner);
            String key = "id";
            if (offset == null) {
                offset = quoteTargetByFingerprint.get(quoteFingerprint(owner));
                key = "fp";
            }
            if (offset != null) {
                final int off = offset;
                final String srcKey = key;
                int target = ownerIndex - off;
                if (off > 0 && target >= 0 && target < ownerIndex) {
                    final int dbgTarget = target;
                    quoteJumpLog(() -> "[e33chat] QUOTEJUMP | FIND | src=map key=" + srcKey
                        + " owner=" + ownerIndex + " offset=" + off + " target=" + dbgTarget
                        + " full=" + full.size());
                    return target;
                }
                final int staleTarget = target;
                quoteJumpLog(() -> "[e33chat] QUOTEJUMP | FIND | src=map key=" + srcKey + " STALE owner="
                    + ownerIndex + " offset=" + off + " target=" + staleTarget + " -> fallback content");
            }
        }
        return findQuotedMessage(ownerIndex);
    }

    /** 候选气泡的内容是否就是这个指纹：既比 record 里存下的 messageHash（老数据/未剥 § 的情况），
     *  也比「重算的明文指纹」（跨客户端时唯一可靠的那个）。 */
    private static boolean quoteHashMatches(ChatMessageStore.ChatMessage m, String quotedHash) {
        if (m == null || quotedHash == null || quotedHash.isEmpty()) return false;
        if (quotedHash.equals(m.messageHash())) return true;
        return quotedHash.equals(ChatMessageStore.quoteHash(m.content().getString()));
    }

    /**
     * ① 精确通道：按服务端同步回来的「被引用消息指纹」在**当前显示列表**里找原文，
     * 命中返回全量下标，找不到返回 -1（交给 map / content 兜底）。
     *
     * <p>为什么优先「离引用消息最近的那条」：同内容消息的 hashCode 相同，指纹本身无法区分
     * 重复文本；引用总是发生在原文之后，所以离引用块最近的那条最可能就是用户当时引用的
     * 那一条（和内容兜底同一套启发式，但指纹不受前缀/换行/选字差异影响）。
     */
    private int findQuotedByHash(ChatMessageStore.ChatMessage owner, int ownerIndex) {
        String quotedHash = owner == null ? null : owner.quotedHash();
        if (quotedHash == null || quotedHash.isEmpty()) return -1;
        List<ChatMessageStore.ChatMessage> full = ChatMessageStore.getMessages();
        List<ChatMessageStore.ChatMessage> shown = whisperPartner != null
            ? ChatMessageStore.getWhisperMessages(whisperPartner)
            : ChatMessageStore.getPublicMessages();
        int ownerShown = -1;
        for (int i = shown.size() - 1; i >= 0; i--) {
            if (shown.get(i) == owner) { ownerShown = i; break; }
        }
        if (ownerShown < 0) {
            quoteJumpLog(() -> "[e33chat] QUOTEJUMP | FIND | src=hash MISS owner not in shown list | owner="
                + ownerIndex + " quotedHash=" + quotedHash);
            return -1;
        }
        int scanned = 0;
        int hits = 0;
        for (int i = ownerShown - 1; i >= 0; i--) {
            ChatMessageStore.ChatMessage m = shown.get(i);
            if (m.isSystem()) continue;
            scanned++;
            if (!quoteHashMatches(m, quotedHash)) continue;
            hits++;
            int f = indexOfIdentity(full, m);
            if (f < 0 || f >= ownerIndex) continue;
            final int hit = f;
            final int sc = scanned;
            final int hs = hits;
            quoteJumpLog(() -> "[e33chat] QUOTEJUMP | FIND | src=hash owner=" + ownerIndex
                + " quotedHash=" + quotedHash + " shown=" + shown.size() + " scanned=" + sc
                + " hits=" + hs + " result=" + hit);
            return f;
        }
        // 引用一般总在原文之后；万一数据错位（历史回填顺序、清屏），再往后找最近的一条
        int forward = -1;
        for (int i = ownerShown + 1; i < shown.size(); i++) {
            ChatMessageStore.ChatMessage m = shown.get(i);
            if (m.isSystem() || !quoteHashMatches(m, quotedHash)) continue;
            int f = indexOfIdentity(full, m);
            if (f >= 0 && f != ownerIndex) { forward = f; break; }
        }
        final int fwd = forward;
        final int sc2 = scanned;
        final int hs2 = hits;
        quoteJumpLog(() -> "[e33chat] QUOTEJUMP | FIND | src=hash owner=" + ownerIndex
            + " quotedHash=" + quotedHash + " shown=" + shown.size() + " scanned=" + sc2
            + " hits=" + hs2 + " result=" + fwd);
        return forward;
    }

    /** 引用跳转后的一次性高亮：目标消息整条盖一层圆角底色，随时间线性淡出后自然消失 ?*/
    private void renderQuoteFlash(DrawContext g, ChatMessageStore.ChatMessage msg, int screenY, int msgH) {
        if (quoteFlashMsg == null || msg != quoteFlashMsg) return;
        float t = MathHelper.clamp((float) (Util.getMeasuringTimeMs() - quoteFlashStart) / QUOTE_FLASH_MS, 0f, 1f);
        int a = (int) (0x66 * (1f - t));
        if (t >= 1f || a <= 0) { quoteFlashMsg = null; return; }   // 淡出结束：自动消失，无需用户操作
        // 颜色取主题里现成的“选中条目底色”（sidebarItemSelected），圆角沿用气泡圆角
        RoundRectRenderer.fill(g, panelX + PAD - 2, screenY - 2, panelX + panelW - PAD + 2, screenY + msgH + 2,
            ChatBubbleClientSetup.config().bubbleCornerRadius(),
            ChatBubbleTheme.alphaBlend(c().sidebarItemSelected(), a));
    }

    private void jumpToMessage(int msgIndex) {
        var msgs = ChatMessageStore.getMessages();
        if (msgIndex < 0 || msgIndex >= msgs.size()) return;
        int cy = 0;
        String lk = null;
        ChatMessageStore.ChatMessage prevMsg = null;
        for (int i = 0; i < msgIndex && i < msgs.size(); i++) {
            var m = msgs.get(i);
            if (!m.isSystem()) {
                String k = timeKey(m.time());
                if (lk == null || !k.equals(lk)) { lk = k; cy += TIME_SEP_H + Appearance.messageGap(); prevMsg = null; }
            }
            if (prevMsg != null) cy += Appearance.messageGap();
            cy += getMsgHeight(m);
            prevMsg = m;
        }
        // 引用跳转：不再是瞬移，走一段滚动动画（缓出，距离越远时长越久，120~320ms）。
        int target = MathHelper.clamp(cy - 20, 0, maxScroll);
        int dist = Math.abs(target - scrollOffset);
        if (dist <= 2) {
            scrollOffset = target;
            scrollAnimActive = false;
        } else {
            scrollAnimFrom = scrollOffset;
            scrollAnimTo = target;
            scrollAnimStart = Util.getMeasuringTimeMs();
            scrollAnimDuration = MathHelper.clamp(120 + dist / 6, 120, 320);
            scrollAnimActive = true;
        }
        scrollToBottom = false;
        lastScrollTime = Util.getMeasuringTimeMs();
        newMessageCount = 0; hasNewMentionOrQuote = false;
        latestMentionIndex = -1; lastSeenMessageCount = msgs.size();
    }

    private static Text parseColorCodes(String s) {
        if (s.indexOf('&') < 0) return Text.literal(s);
        MutableText out = Text.empty();
        Style style = Style.EMPTY;
        StringBuilder run = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '&' && i + 1 < s.length() && isFormatCode(s.charAt(i + 1))) {
                if (run.length() > 0) {
                    out.append(Text.literal(run.toString()).fillStyle(style));
                    run.setLength(0);
                }
                style = applyCode(style, s.charAt(i + 1));
                i++;
            } else {
                run.append(c);
            }
        }
        if (run.length() > 0) out.append(Text.literal(run.toString()).fillStyle(style));
        return out;
    }

    private static Style applyCode(Style st, char c) {
        switch (Character.toLowerCase(c)) {
            case '0': return st.withColor(Formatting.BLACK.getColorValue() != null ? Formatting.BLACK.getColorValue() : null);
            case '1': return st.withColor(Formatting.DARK_BLUE.getColorValue() != null ? Formatting.DARK_BLUE.getColorValue() : null);
            case '2': return st.withColor(Formatting.DARK_GREEN.getColorValue() != null ? Formatting.DARK_GREEN.getColorValue() : null);
            case '3': return st.withColor(Formatting.DARK_AQUA.getColorValue() != null ? Formatting.DARK_AQUA.getColorValue() : null);
            case '4': return st.withColor(Formatting.DARK_RED.getColorValue() != null ? Formatting.DARK_RED.getColorValue() : null);
            case '5': return st.withColor(Formatting.DARK_PURPLE.getColorValue() != null ? Formatting.DARK_PURPLE.getColorValue() : null);
            case '6': return st.withColor(Formatting.GOLD.getColorValue() != null ? Formatting.GOLD.getColorValue() : null);
            case '7': return st.withColor(Formatting.GRAY.getColorValue() != null ? Formatting.GRAY.getColorValue() : null);
            case '8': return st.withColor(Formatting.DARK_GRAY.getColorValue() != null ? Formatting.DARK_GRAY.getColorValue() : null);
            case '9': return st.withColor(Formatting.BLUE.getColorValue() != null ? Formatting.BLUE.getColorValue() : null);
            case 'a': return st.withColor(Formatting.GREEN.getColorValue() != null ? Formatting.GREEN.getColorValue() : null);
            case 'b': return st.withColor(Formatting.AQUA.getColorValue() != null ? Formatting.AQUA.getColorValue() : null);
            case 'c': return st.withColor(Formatting.RED.getColorValue() != null ? Formatting.RED.getColorValue() : null);
            case 'd': return st.withColor(Formatting.LIGHT_PURPLE.getColorValue() != null ? Formatting.LIGHT_PURPLE.getColorValue() : null);
            case 'e': return st.withColor(Formatting.YELLOW.getColorValue() != null ? Formatting.YELLOW.getColorValue() : null);
            case 'f': return st.withColor(Formatting.WHITE.getColorValue() != null ? Formatting.WHITE.getColorValue() : null);
            case 'k': return st.withObfuscated(true);
            case 'l': return st.withBold(true);
            case 'm': return st.withStrikethrough(true);
            case 'n': return st.withUnderline(true);
            case 'o': return st.withItalic(true);
            case 'r': return Style.EMPTY;
            default: return st;
        }
    }

    private static boolean isFormatCode(char c) {
        return (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f')
            || (c >= 'k' && c <= 'o') || (c >= 'A' && c <= 'F')
            || (c >= 'K' && c <= 'O');
    }

    /** Extracts the local path from [[CICode,url=file:///...]] (chatimage appends Windows backslash paths). */
    private static String extractLocalPath(String cicode) {
        int start = cicode.indexOf("url=file:///");
        if (start < 0) return null;
        start += "url=file:///".length();
        int end = cicode.indexOf("]]", start);
        if (end < 0) end = cicode.length();
        String path = cicode.substring(start, end);
        // file:///C:\...  ?C:\... (drop the leading slash before the drive letter)
        if (path.startsWith("/") && path.length() > 1 && path.charAt(1) == ':') return path.substring(1);
        return path;
    }

    private void openImagePicker() {
        if (imageComposer.isFull()) {
            client.player.sendMessage(Text.translatable("e33chat.image.full"), false);
            return;
        }
        NativeFileDialog.pickImages(files -> {
            if (files == null || files.isEmpty()) return;
            int added = imageComposer.addAll(files);
            if (added < files.size()) uploadToastTicks = 60;
            setFocused(chatField);
        });
    }

    private void sendPendingImages() {
        if (!imageComposer.hasImages()) return;
        if (uploadBusyTicks > 0) return;
        // 退场动画中的图已被用户取消，不能混进这次发送。
        imageComposer.flushPendingRemovals();
        if (!imageComposer.hasImages()) return;
        java.util.List<java.io.File> files = imageComposer.files();
        java.util.List<String> pastedUrls = imageComposer.urls();
        String caption = chatField.getText().trim();
        if (pendingAction != null) {
            int n = actionPrefixLength(caption);
            if (n > 0) caption = caption.substring(n).trim();
            clearPendingAction();
        }
        if (caption.startsWith("/")) caption = "";
        final String captionFinal = caption;
        imageComposer.clear();
        chatField.setText("");
        savedInput = "";
        if (files.isEmpty()) {
            // 复制图片粘贴来的远端 URL 已经在手上，不需要再上传。
            sendImageBatchOrPayload(captionFinal, pastedUrls);
            return;
        }
        uploadBusyTicks = 60;
        ImageBatchUploader.upload(files, urls -> {
            uploadBusyTicks = 0;
            java.util.List<String> all = new java.util.ArrayList<>(pastedUrls);
            all.addAll(urls);
            sendImageBatchOrPayload(captionFinal, all);
        }, () -> {
            uploadBusyTicks = 0;
            uploadToastTicks = 60;
            imageComposer.addAll(files);
            imageComposer.addAllUrls(pastedUrls);
            if (!captionFinal.isEmpty() && chatField.getText().isEmpty()) chatField.setText(captionFinal);
            setFocused(chatField);
        });
    }

    /**
     * P2/P3 优先：服务端（Fabric 模组或 Paper 插件）支持 image_message 时，把 9 张图
     * 放进一条专用载荷，不再受聊天 256 字符限制；不支持时才退回旧的文本分条。
     */
    private void sendImageBatchOrPayload(String caption, java.util.List<String> urls) {
        StringBuilder content = new StringBuilder(caption == null ? "" : caption);
        for (String url : urls) {
            if (content.length() > 0) content.append(' ');
            content.append("[[CICode,url=").append(url).append("]]");
        }
        String scope;
        String groupId = "";
        String targetName = "";
        if (isGroupConversation()) {
            java.util.UUID gid = currentGroupId();
            if (gid == null) { sendImageBatch(caption, urls); return; }
            scope = ImageMessagePayload.SCOPE_GROUP;
            groupId = gid.toString();
        } else if (whisperPartner != null && !whisperPartner.isBlank()) {
            scope = ImageMessagePayload.SCOPE_PRIVATE;
            targetName = whisperPartner;
        } else {
            scope = ImageMessagePayload.SCOPE_PUBLIC;
        }
        String text = content.toString();
        String hash = String.valueOf(text.hashCode());
        ImageMessagePayload payload = new ImageMessagePayload(scope, groupId, targetName, text, hash);
        if (!ClientPlayNetworking.canSend(ImageMessagePayload.ID)) {
            sendImageBatch(caption, urls);
            return;
        }
        try {
            ClientPlayNetworking.send(payload);
            try {
                ImageMessageClient.addLocal(payload);
            } catch (Throwable localError) {
                ChatMessageStore.debugLog("[e33chat] image local echo failed | " + localError);
            }
            scrollToBottom = true;
            client.inGameHud.getChatHud().addToMessageHistory(text);
            historyPos = client.inGameHud.getChatHud().getMessageHistory().size();
            ChatMessageStore.debugLog("[e33chat] image_message send | scope=" + scope
                + " | images=" + urls.size() + " | len=" + text.length());
        } catch (Throwable t) {
            ChatMessageStore.debugLog("[e33chat] image_message failed, text fallback | " + t);
            sendImageBatch(caption, urls);
        }
    }

    /** 一条聊天行放不下 9 个图片 URL 时自动分条（原版/Paper 聊天通常 256 字符）。 */
    private void sendImageBatch(String caption, java.util.List<String> urls) {
        int max = isGroupConversation() ? 480 : 220;
        StringBuilder line = new StringBuilder();
        String pendingCaption = caption == null ? "" : caption;
        if (!pendingCaption.isEmpty() && pendingCaption.length() > max) {
            sendMessageText(pendingCaption);
            pendingCaption = "";
        }
        for (String url : urls) {
            String code = "[[CICode,url=" + url + "]]";
            if (line.length() > 0 && line.length() + 1 + code.length() > max) {
                sendMessageText(line.toString());
                line.setLength(0);
            }
            if (line.length() == 0 && !pendingCaption.isEmpty()) {
                line.append(pendingCaption);
                pendingCaption = "";
            }
            if (line.length() > 0) line.append(' ');
            line.append(code);
        }
        if (line.length() > 0) sendMessageText(line.toString());
    }

    /** 复制/粘贴可能把长 URL 折成多行：把 CICode/E33Emote 括号内的空白去掉再交给解析器。 */
    private static String normalizeImageCodeWhitespace(String s) {
        if (s == null || !s.contains("[[")) return s;
        return java.util.regex.Pattern.compile("\\[\\[([^\\]]*)\\]\\]",
                java.util.regex.Pattern.DOTALL)
            .matcher(s)
            .replaceAll(m -> {
                String inner = m.group(1);
                if (inner.startsWith("CICode,") || inner.startsWith("E33Emote,")) {
                    inner = inner.replaceAll("\\s+", "");
                }
                return "[[" + inner + "]]";
            });
    }

    /** 粘贴/重发整条图片消息：文本里有 CICode 时走图片载荷，不能当普通聊天（256 上限会截断）。 */
    private boolean sendPastedImages(String raw) {
        BracketCodec.ParseResult parsed = BracketCodec.parse(Text.literal(raw));
        if (parsed.images().isEmpty() || parsed.images().size() > ImageMessageComposer.MAX_IMAGES) return false;
        java.util.List<String> urls = new java.util.ArrayList<>();
        for (BracketCodec.ImageRef ref : parsed.images()) {
            if (ref.emote() || ref.url().startsWith("file://")) return false;
            urls.add(ref.url());
        }
        String caption = parsed.textWithoutImages().getString().trim();
        if (caption.startsWith("/")) return false;
        chatField.setText("");
        savedInput = "";
        sendImageBatchOrPayload(caption, urls);
        return true;
    }

    private void sendMessage() {
        if (imageComposer.hasImages()) {
            sendPendingImages();
            return;
        }
        String raw = normalizeImageCodeWhitespace(chatField.getText().trim());
        if (raw.isEmpty()) return;
        if (pastedEmoteCode != null && raw.contains("[表情]")) {
            raw = raw.replace("[表情]", pastedEmoteCode);
            pastedEmoteCode = null;
        }
        // 已选动作（拍了拍等）：前缀在**输入框文本里**（`【拍了拍】正文`），发送时按文本形态
        // 剥离前缀 —— 前缀被玩家退格删掉/挪到中间时它就不再是动作，退回普通聊天（这里顺手
        // 清掉动作状态，免得下一次回车又当成动作发出去）。正文为空（只删剩前缀）直接不发。
        PendingAction action = pendingAction;
        if (action != null) {
            int prefixLen = actionPrefixLength(raw);
            if (prefixLen > 0) {
                String body = raw.substring(prefixLen).trim();
                if (body.isEmpty()) {
                    ChatMessageStore.debugLog("[e33chat] action skipped | empty content | tag="
                        + raw.substring(0, prefixLen));
                    return;
                }
                sendActionMessage(action, body);
                return;
            }
            ChatMessageStore.debugLog("[e33chat] action prefix gone | text=" + raw + " → plain chat");
            clearPendingAction(); // 前缀已不在开头：本次当普通聊天处理
            raw = chatField.getText().trim();
            if (raw.isEmpty()) return;
        }
        // 复制图片消息后直接粘贴重发：多个 CICode 必须走 image_message 载荷，
        // 普通聊天通道的 256 字符上限正是“只显示前 4 张”的原因。
        if (sendPastedImages(raw)) return;
        if (raw.contains("[[CICode,url=file://")) {
            // A local file:// CICode (chatimage's drag/paste handler inserts
            // these) is a local-only broken link. Queue our own upload and
            // finish the send automatically once the real URL is up  ?one
            // enter, no second press. The input is cleared so the enter can't
            // double-fire; the text is restored if the upload fails.
            //
            // Strict validity check: only a real, existing local file is an
            // upload candidate. Edited remnants (deleted brackets, stale paths)
            // fall through and are sent as plain text  ?never block the user
            // on a string prefix alone.
            String localPath = extractLocalPath(raw);
            if (localPath == null || !new java.io.File(localPath).isFile()) {
                ChatMessageStore.debugLog("[e33chat] upload skip | not a live file | raw=" + raw);
                sendMessageText(raw);
                return;
            }
            if (uploadQueue.enqueue(new com.niuqu.chatbubble.image.UploadQueue.UploadJob(new java.io.File(localPath), null, null, false, raw))) {
                chatField.setText("");
                savedInput = "";
                client.player.sendMessage(Text.translatable("e33chat.upload.wait"), false);
                ChatMessageStore.debugLog("[e33chat] upload block | queued=" + uploadQueue.pending() + " | raw=" + raw);
            } else {
                client.player.sendMessage(Text.translatable("e33chat.upload.queue_full"), false);
            }
            return;
        }
        // 原版 ServerboundChatPacket 的字符串上限是 256；输入框放宽到 4096 只是为了粘贴
        // 多张图片代码，普通聊天/指令仍必须先拦截，否则 Netty 编码异常会直接断线。
        int maxChat = isGroupConversation() ? 480 : 256;
        if (whisperPartner != null && !raw.startsWith("/")) {
            maxChat = Math.max(32, maxChat - ("/msg " + whisperPartner + " ").length());
        }
        if (raw.length() > maxChat) {
            if (client.player != null) {
                ChatMessageStore.addLocalNotice(Text.translatable("e33chat.chat.too_long", maxChat), whisperPartner);
            }
            return;
        }
        sendMessageText(raw);
    }

    private void sendMessageText(String text) {
        String raw = text;
        var cfg = ChatBubbleClientSetup.config();
        // 群聊会话：消息走服务端中继（GroupMessagePayload），**不再加 /msg 前缀**、
        // 也不经过原版聊天。本地回显由 GroupStore.sendMessage 里的 addGroupMessage 完成，
        // 因此气泡样式/头像/引用与私聊完全一致。
        if (isGroupConversation() && !text.startsWith("/")) {
            sendGroupMessageText(text);
            return;
        }
        // Send the text UNCHANGED (raw '&', never '§'): vanilla servers reject '§' in
        // player chat and kick, so converting client-side is a dead end. Server color
        // plugins (Essentials etc.) translate '&' for everyone; on plain servers others
        // see the literal '&'. Local coloring of our own bubble is done at addMessage.

        if (whisperPartner != null && !text.startsWith("/")) {
            text = "/msg " + whisperPartner + " " + text;
        }

        String whisperTarget = null;
        String displayText = text;
        if (text.startsWith("/msg ") || text.startsWith("/tell ") || text.startsWith("/w ")) {
            String[] parts = text.split(" ", 3);
            if (parts.length >= 3) { whisperTarget = parts[1]; displayText = parts[2]; }
        }

        boolean localBubble = !text.startsWith("/") || whisperTarget != null;
        // 发送前先取走引用目标：下面会把 replyTargetIndex 置 -1，之后就不知道引用了谁
        final int quoteTarget = replyTargetIndex;
        boolean quoteTargetValid = false;

        if (replyTargetIndex >= 0) {
            if (localBubble) {
                ChatMessageStore.ChatMessage target = ChatMessageStore.getMessageAt(replyTargetIndex);
                if (target != null) {
                    quoteTargetValid = true;
                    String quoteSender = (target.rawPlayerName() != null && !target.rawPlayerName().isEmpty())
                        ? target.rawPlayerName() : target.senderName().getString();
                    String quoted = quoteDisplay(target);
                    // 被引用消息的跨客户端指纹：服务端会原样广播，别人双击我这条的引用块时
                    // 靠它在全量消息里精确定位原文（src=hash）。必须用「明文去 § 码」算，
                    // 否则自己带 &颜色码的本地气泡与别人看到的内容算出的值不一致。
                    String quotedHash = ChatMessageStore.quoteHash(target.content().getString());
                    // messageHash 的契约：**本次消息明文 hashCode 的十进制串**，与接收端
                    // ChatMessageStore.addMessage 里的 messageHash = String.valueOf(content.hashCode())
                    // 完全同算法（服务端只做长度护栏后原样广播）。这里以前直接发 displayText，
                    // 于是服务端广播的 meta 谁也 match 不上 → 只有发起者（走本地 pendingReply）
                    // 看得到引用块，其他玩家只看到纯文本。
                    final String messageHash = String.valueOf(displayText.hashCode());
                    ChatMessageStore.setPendingReply(quoted, quoteSender);
                    // Optional payload: only send when the server registered e33chat:quote_sync.
                    // Without this guard, right-click quote on servers without the E33Chat
                    // server mod still works locally but can fail on the network layer.
                    if (ClientPlayNetworking.canSend(QuoteSyncPayload.ID)) {
                        try {
                            ClientPlayNetworking.send(new QuoteSyncPayload(quoteSender, quoted, messageHash, quotedHash));
                            ChatMessageStore.debugLog(() -> "[e33chat] quote_sync send | msgHash=" + messageHash
                                + " | quotedHash=" + quotedHash + " | quoteSender=" + quoteSender
                                + " | quoteLen=" + quoted.length());
                        } catch (Exception e) {
                            ChatMessageStore.debugLog(() -> "[e33chat] quote_sync failed | " + e.getMessage());
                        }
                    } else {
                        ChatMessageStore.debugLog(() -> "[e33chat] quote_sync skipped | server has no e33chat:quote_sync channel");
                    }
                }
            }
            replyTargetIndex = -1;
        }

        if (text.startsWith("/"))
            // yarn: sendChatCommand is the full signed path (vanilla ChatScreen
            // uses it); sendCommand silently drops commands with signable
            // arguments (/msg /tell /w)  ?regression from the 1.20 port
            client.player.networkHandler.sendChatCommand(text.substring(1));
        else
            client.player.networkHandler.sendChatMessage(text);
        client.inGameHud.getChatHud().addToMessageHistory(text);
        // Keep the history cursor at the newest end: this screen stays open after
        // send (vanilla closes), so init()'s one-time historyPos snapshot goes
        // stale and up-arrow would skip the freshly sent entries.
        historyPos = client.inGameHud.getChatHud().getMessageHistory().size();

        ChatMessageStore.debugLog("[e33chat] Send | cmd='" + text + "' | display='" + displayText + "' | whisperTarget=" + whisperTarget + " | localBubble=" + localBubble);
        if (localBubble) {
            // 动作消息的退化发送（服务端没有 player_action 通道）：本地已经插过系统行，
            // 这里若再建一条普通气泡就会「气泡 + 系统行」重复。只登记 pending echo，
            // 让服务端回显被 EchoTracker 吞掉（不再产生第二条消息）。
            boolean actionFallback = actionFallbackSend;
            if (actionFallback) {
                ChatMessageStore.incrementPendingEcho(text);
                ChatMessageStore.debugLog("[e33chat] action fallback | no local bubble | text='" + text + "'");
            } else {
                Text contentForSend = cfg != null && cfg.colorCodes() ? parseColorCodes(displayText) : Text.literal(displayText);
                // 2.3.10+: keep image bracket codes raw so the local bubble renders
                // the picture natively (BracketCodec + ImageLoader); the vanilla chat
                // echo is converted by ChatImage's own mixins when installed.
                String playerName = client.player.getName().getString();
                String replySender = ChatMessageStore.getPendingReplySender();

                ChatMessageStore.ChatMessage sentMsg = ChatMessageStore.addMessage(contentForSend,
                    client.player.getUuid(),
                    ChatMessageStore.ownDisplayName(),
                    false,
                    playerName,
                    whisperTarget != null, whisperTarget, true);
                // 把「这条自己消息」与发送时记下的引用目标关联起来，点击引用块时直接查表，
                // 不再靠内容和发送者去猜（内容重复时从最早/最近匹配都会跳错）。
                if (quoteTargetValid && quoteTarget >= 0 && sentMsg != null) {
                    int selfIndex = indexOfIdentity(ChatMessageStore.getMessages(), sentMsg);
                    if (selfIndex > quoteTarget) {
                        rememberQuoteTarget(sentMsg, selfIndex, quoteTarget);
                        ChatMessageStore.ChatMessage qTarget = ChatMessageStore.getMessageAt(quoteTarget);
                        final String qHash = qTarget == null ? ""
                            : ChatMessageStore.quoteHash(qTarget.content().getString());
                        quoteJumpLog(() -> "[e33chat] QUOTEJUMP | MAP-PUT | self=" + selfIndex
                            + " target=" + quoteTarget + " offset=" + (selfIndex - quoteTarget)
                            + " quotedHash=" + qHash);
                    }
                }
                ChatMessageStore.incrementPendingEcho(text);

                // Trigger mention detection directly from send path.
                // The echo will be consumed (preventing duplicate bubbles),
                // so the controller must fire here for self-@ notifications.
                if (com.niuqu.chatbubble.chat.MentionDetector.isMentioned(
                        contentForSend.getString(), playerName,
                        cfg.mentionRequireAt(), replySender)) {
                    com.niuqu.chatbubble.chat.notification.MentionNotificationController.INSTANCE.onMessageCaptured(
                        contentForSend,
                        new ChatMessageStore.SenderMeta(client.player.getUuid(),
                            Text.literal(playerName), contentForSend, false,
                            playerName, whisperTarget != null, whisperTarget),
                        ChatMessageStore.size(), replySender);
                }
            }
        }
        if (whisperTarget != null) ChatMessageStore.markPendingWhisperEcho(whisperTarget);

        chatField.setText("");
        savedInput = "";
        scrollToBottom = true;
        // Optional vanilla-style behaviour: close the chat screen right after the
        // message goes out (off by default  ?this screen supports multi-send).
        if (cfg != null && cfg.closeChatOnSend()) onClose();
    }

    /**
     * 群聊发送：走服务端中继（{@code GroupMessagePayload}），**完全不碰原版聊天**。
     *
     * <p>与私聊一致的地方：
     * <ul>
     *   <li>本地立即回显一条自己的气泡（{@code GroupStore.sendMessage} 内部 addGroupMessage）；</li>
     *   <li>引用块：先把引用信息交给 {@link ChatMessageStore#setPendingReply}，回显时被取走，
     *       因此群聊气泡上的引用样式与私聊完全相同（群消息的引用只在本机可见，
     *       服务端不解析、也不做跨客户端定位 —— MVP）。</li>
     * </ul>
     */
    private void sendGroupMessageText(String text) {
        UUID gid = currentGroupId();
        if (gid == null || client.player == null) return;
        if (!GroupStore.available()) {
            client.player.sendMessage(Text.translatable("e33chat.group.unavailable"), false);
            return;
        }
        if (replyTargetIndex >= 0) {
            ChatMessageStore.ChatMessage target = ChatMessageStore.getMessageAt(replyTargetIndex);
            if (target != null) {
                String quoteSender = (target.rawPlayerName() != null && !target.rawPlayerName().isEmpty())
                    ? target.rawPlayerName() : target.senderName().getString();
                ChatMessageStore.setPendingReply(
                    quoteDisplay(target), quoteSender);
            }
            replyTargetIndex = -1;
        }
        GroupStore.sendMessage(gid, text);
        client.inGameHud.getChatHud().addToMessageHistory(text);
        historyPos = client.inGameHud.getChatHud().getMessageHistory().size();
        ChatMessageStore.debugLog(() -> "[e33chat] group Send | group=" + gid + " | len=" + text.length());
        chatField.setText("");
        savedInput = "";
        scrollToBottom = true;
        if (ChatBubbleClientSetup.config().closeChatOnSend()) onClose();
    }


    // 父类 setChatFromHistory 访问 package-private chatInputSuggestor（跨 ?null），
    // override 用自己的实现（history 字段也私有化到本类）
    /**
     * 历史消息里如果是单条 E33Emote 代码，回显为和复制粘贴一致的 {@code [表情]}，
     * 并把原始代码暂存到 pastedEmoteCode，回车时原样发回，避免把内部代码显示在输入框。
     * 普通图片/多表情消息保持原样，防止占位符与多个代码错位。
     */
    private void setChatFromHistoryText(String raw) {
        if (raw == null) { chatField.setText(""); pastedEmoteCode = null; return; }
        BracketCodec.ParseResult parsed = BracketCodec.parse(Text.literal(raw));
        if (parsed.images().size() == 1 && parsed.images().get(0).emote()) {
            BracketCodec.ImageRef ref = parsed.images().get(0);
            String token = "[[E33Emote,url=" + ref.url() + "]]";
            String display = raw.replace(token, "[表情]");
            if (display.contains("[表情]") && !display.contains("[[E33Emote")) {
                chatField.setText(display);
                // setText 会触发 onInputEdited；必须在其后设置暂存代码。
                pastedEmoteCode = token;
                return;
            }
        }
        chatField.setText(raw);
        pastedEmoteCode = null;
    }

    @Override
    public void setChatFromHistory(int offset) {
        int size = client.inGameHud.getChatHud().getMessageHistory().size();
        int newPos = MathHelper.clamp(historyPos + offset, 0, size);
        if (newPos != historyPos) {
            if (newPos == size) {
                historyPos = size;
                chatField.setText(historyBuffer);
                pastedEmoteCode = null;
            } else {
                if (historyPos == size) historyBuffer = chatField.getText();
                setChatFromHistoryText(client.inGameHud.getChatHud().getMessageHistory().get(newPos));
                historyPos = newPos;
            }
        }
    }

    // 父类 resize 访问 package-private chatInputSuggestor（跨包拿不到）→ 自己实现。
    //
    // 1.21.11 的 Screen 生命周期（javap 取证）：
    //   Screen.init(int,int) 是 final，且只在**首次**调用 init()；之后再 init 走
    //   refreshWidgetPositions()（默认实现 = clearChildren() + init() + setInitialFocus，
    //   见 Screen.clearAndInit）。
    // 这里必须自己补上 clearChildren()：否则每 resize 一次就往 children() 里多留一整套
    // widget —— 旧的 chatField 仍在按**旧 x / 旧宽度**画同一段文字（它的 innerWidth 也
    // 还是旧值，所以右侧会多露出一个字符），呈现为「窗口拉窄后输入框文字错位 + 多一个字，
    // 关掉面板重开才正常」（重开是全新 Screen，children 是空的）。
    @Override
    public void resize(int width, int height) {
        rebuildScreen(width, height);
    }

    /** {@code Screen.init(width,height)} 在已初始化后走的钩子（例如从配置屏 setScreen(this) 回来），
     *  与 resize 同一套重建逻辑，避免两条路径行为不一致。 */
    @Override
    protected void refreshWidgetPositions() {
        rebuildScreen(this.width, this.height);
    }

    /** resize / refreshWidgetPositions 的共同实现：丢掉旧控件 → 重建 → 还原输入文本。
     *  {@code clearChildren()} 是这里的关键：保证任何时刻只有**一套**控件在 children() 里。 */
    private void rebuildScreen(int width, int height) {
        String keepText = chatField != null ? chatField.getText() : null;
        this.width = width;
        this.height = height;
        this.clearChildren();
        this.init();
        // init() 里已经按 initialText/savedInput 填过一次；只有内容真的不同才回写，
        // 免得 setText 无条件触发 onChanged（TextFieldWidget.setText 不比较新旧文本）。
        if (keepText != null && !keepText.equals(chatField.getText())) chatField.setText(keepText);
        layoutInputField();
    }

    @Override
    public void removed() {
        if (ChatBubbleClientSetup.config().preserveInput()) savedInput = chatField.getText();
        ChatMessageStore.setScreenOpen(false);
        client.inGameHud.getChatHud().reset();
    }

    public void onClose() {
        if (ChatBubbleClientSetup.config().preserveInput()) savedInput = chatField.getText();
        // Spatial 3D 模式：不再播放 E33 自己的滑出，直接交还屏幕，
        // 由 Spatial GUI 统一播放平面关闭动画。
        if (isSpatialMode() || !ChatBubbleClientSetup.config().animationEnabled()) {
            client.setScreen(null); return;
        }
        if (closing) return;
        closing = true;
        animStart = Util.getMeasuringTimeMs();
    }

    public boolean shouldPause() { return false; }

    private static class ClickableSpan {
        final int x, y, w, h;
        final Style style;
        ClickableSpan(int x, int y, int w, int h, Style style) {
            this.x = x; this.y = y; this.w = w; this.h = h; this.style = style;
        }
    }
}
