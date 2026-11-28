package com.niuqu.chatbubble.ui;

import com.niuqu.chatbubble.image.ImageEntry;
import com.niuqu.chatbubble.image.ImageLoader;
import com.niuqu.chatbubble.render.ChatBubbleTheme;
import com.niuqu.chatbubble.render.RoundRectRenderer;
import com.niuqu.chatbubble.texture.ColoredTextureRenderer;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * 图片消息附件条：最多 9 张，显示在输入框上方。
 *
 * <p>只负责「待发送图片列表 + 缩略图 + 删除 / 继续添加」；文字说明复用主聊天输入框，
 * 发送逻辑在 {@code ChatBubbleScreen.sendMessage()}：输入框里已有文字时作为 caption。
 */
public final class ImageMessageComposer {
    public static final int MAX_IMAGES = 9;
    public static final int CLICK_NONE = -1;
    public static final int CLICK_ADD = -2;

    private static final int GAP = 4;

    private final List<File> files = new ArrayList<>();
    /** 复制聊天里的图片后直接粘贴：保留远端 URL，不把它退化成文字代码。 */
    private final List<String> remoteUrls = new ArrayList<>();
    /** 关闭动画使用的一份快照：clear/remove 后仍能画出旧内容。 */
    private final List<File> closingFiles = new ArrayList<>();
    private final List<String> closingUrls = new ArrayList<>();
    private long openStartMs;
    private long closeStartMs;
    /** 单张缩略图的入场/退场动画时间（key = f:路径 / u:URL）。 */
    private final Map<String, Long> itemOpenStart = new HashMap<>();
    private final Map<String, Long> itemCloseStart = new HashMap<>();

    /** 是否还有待发送图片（本地选择 + 远端 URL）。 */
    public boolean hasImages() { return !files.isEmpty() || !remoteUrls.isEmpty(); }
    public boolean hasFiles() { return !files.isEmpty(); }
    public boolean isFull() { return size() >= MAX_IMAGES; }
    public int size() { return files.size() + remoteUrls.size(); }
    public long openStartMs() { return openStartMs; }
    public long closeStartMs() { return closeStartMs; }

    private static String itemKey(File f) { return "f:" + f.getAbsolutePath(); }
    private static String itemKeyUrl(String url) { return "u:" + url; }

    /** 删除动画到期后真正从列表移除，避免在绘制循环中边遍历边删。 */
    private void expireItemRemovals(long now) {
        Iterator<File> fit = files.iterator();
        while (fit.hasNext()) {
            String key = itemKey(fit.next());
            Long c = itemCloseStart.get(key);
            if (c != null && now - c >= 150L) {
                fit.remove();
                itemCloseStart.remove(key);
                itemOpenStart.remove(key);
            }
        }
        Iterator<String> uit = remoteUrls.iterator();
        while (uit.hasNext()) {
            String key = itemKeyUrl(uit.next());
            Long c = itemCloseStart.get(key);
            if (c != null && now - c >= 150L) {
                uit.remove();
                itemCloseStart.remove(key);
                itemOpenStart.remove(key);
            }
        }
    }

    /** 发送前调用：立即丢弃还在退场动画中的图片，避免把已取消的图发出去。 */
    public void flushPendingRemovals() {
        files.removeIf(f -> itemCloseStart.containsKey(itemKey(f)));
        remoteUrls.removeIf(u -> itemCloseStart.containsKey(itemKeyUrl(u)));
        itemCloseStart.clear();
    }

    private void rememberForClose() {
        closingFiles.clear();
        closingFiles.addAll(files);
        closingUrls.clear();
        closingUrls.addAll(remoteUrls);
        closeStartMs = Util.getMeasuringTimeMs();
    }

    private boolean hasRenderable() {
        return hasImages() || closeStartMs > 0L;
    }

    public List<File> files() { return new ArrayList<>(files); }
    public List<String> urls() { return new ArrayList<>(remoteUrls); }

    /** 粘贴 CICode 时加入远端图片；只接受 http/https，去重并受 9 张上限约束。 */
    public boolean addUrl(String url) {
        if (url == null || isFull()) return false;
        String u = url.trim();
        if (!(u.startsWith("http://") || u.startsWith("https://")
                || u.startsWith("e33chat://media/"))) return false;
        if (remoteUrls.contains(u) || files.stream().anyMatch(f -> u.equals(f.getPath()))) return false;
        boolean wasEmpty = !hasImages();
        remoteUrls.add(u);
        long now = Util.getMeasuringTimeMs();
        itemOpenStart.put(itemKeyUrl(u), now);
        itemCloseStart.remove(itemKeyUrl(u));
        if (wasEmpty) openStartMs = now;
        closingFiles.clear();
        closingUrls.clear();
        closeStartMs = 0L;
        return true;
    }

    public int addAllUrls(List<String> incoming) {
        int n = 0;
        if (incoming == null) return 0;
        for (String u : incoming) if (addUrl(u)) n++;
        return n;
    }

    public boolean add(File f) {
        if (f == null || !f.isFile() || isFull() || !isImage(f)) return false;
        for (File old : files) {
            if (old.equals(f)) return false;
        }
        boolean wasEmpty = !hasImages();
        files.add(f);
        long now = Util.getMeasuringTimeMs();
        itemOpenStart.put(itemKey(f), now);
        itemCloseStart.remove(itemKey(f));
        if (wasEmpty) openStartMs = now;
        closingFiles.clear();
        closingUrls.clear();
        closeStartMs = 0L;
        return true;
    }

    public int addAll(List<File> incoming) {
        int n = 0;
        if (incoming == null) return 0;
        for (File f : incoming) if (add(f)) n++;
        return n;
    }

    public void remove(int index) {
        if (index < 0) return;
        String key;
        if (index < files.size()) key = itemKey(files.get(index));
        else {
            int r = index - files.size();
            if (r < 0 || r >= remoteUrls.size()) return;
            key = itemKeyUrl(remoteUrls.get(r));
        }
        if (itemCloseStart.containsKey(key)) return; // 已经在退场
        itemCloseStart.put(key, Util.getMeasuringTimeMs());
        itemOpenStart.remove(key);
        if (size() <= 1) rememberForClose();
    }

    public void clear() {
        if (hasImages()) rememberForClose();
        files.clear();
        remoteUrls.clear();
        itemOpenStart.clear();
        itemCloseStart.clear();
    }

    public static boolean isImage(File f) {
        if (f == null) return false;
        String n = f.getName().toLowerCase(java.util.Locale.ROOT);
        return n.endsWith(".png") || n.endsWith(".jpg") || n.endsWith(".jpeg")
            || n.endsWith(".gif") || n.endsWith(".bmp");
    }

    private static int thumbSize(int panelW) {
        // 9 张 + 8 个间隙 + 左右内边距；窄面板自动缩小，绝不溢出。
        int avail = Math.max(80, panelW - 4 - 16);
        return Math.max(5, Math.min(28, (avail - (MAX_IMAGES - 1) * GAP) / MAX_IMAGES));
    }

    private int stripH() { return 46; }
    private int stripY(int barTop) { return Math.max(2, barTop - stripH() - 4); }

    public boolean isInsideStrip(double mx, double my, int panelX, int panelW, int barTop) {
        return hasImages() && mx >= panelX + 2 && mx <= panelX + panelW - 2
            && my >= stripY(barTop) && my <= stripY(barTop) + stripH();
    }

    public void render(DrawContext g, int mouseX, int mouseY,
                       TextRenderer font, ChatBubbleTheme.Colors c,
                       int panelX, int panelW, int barTop, float alpha) {
        if (!hasRenderable()) return;
        long itemNow = Util.getMeasuringTimeMs();
        expireItemRemovals(itemNow);
        boolean live = hasImages();
        java.util.List<File> drawFiles = live ? files : closingFiles;
        java.util.List<String> drawUrls = live ? remoteUrls : closingUrls;
        int drawCount = drawFiles.size() + drawUrls.size();
        if (drawCount <= 0) { closeStartMs = 0L; return; }
        int a255 = (int) (255 * alpha);
        int y = stripY(barTop);
        int x = panelX + 2;
        int w = panelW - 4;
        int h = stripH();
        int panelA = Math.round(200f * alpha);
        RoundRectRenderer.panel(g, x, y, w, h, 9f,
            ChatBubbleTheme.alphaBlend(c.popupBg(), panelA),
            ChatBubbleTheme.alphaBlend(c.divider(), Math.min(panelA, 170)));

        int ts = thumbSize(panelW);
        int total = drawCount + (live && !isFull() ? 1 : 0);
        int contentW = total * ts + (total - 1) * GAP;
        int startX = panelX + (panelW - contentW) / 2;
        int ty = y + (h - ts) / 2;
        for (int i = 0; i < drawCount; i++) {
            int ex = startX + i * (ts + GAP);
            String ik = i < drawFiles.size() ? itemKey(drawFiles.get(i))
                : itemKeyUrl(drawUrls.get(i - drawFiles.size()));
            Long io = itemOpenStart.get(ik);
            Long ic = itemCloseStart.get(ik);
            float itemA = 1f;
            float itemScale = 1f;
            if (io != null && itemNow - io < 180L) {
                float t = Math.max(0f, Math.min(1f, (itemNow - io) / 180f));
                itemA = t * t * (3f - 2f * t);
                itemScale = 0.65f + 0.35f * itemA;
            }
            boolean closingItem = ic != null;
            if (closingItem) {
                float t = Math.max(0f, Math.min(1f, (itemNow - ic) / 150f));
                itemA = (1f - t) * (1f - t);
                itemScale = 0.65f + 0.35f * itemA;
            }
            boolean hover = !closingItem && mouseX >= ex && mouseX <= ex + ts && mouseY >= ty && mouseY <= ty + ts;
            int ia = Math.max(0, Math.min(255, Math.round(a255 * itemA)));
            boolean transformed = itemA < 0.999f || itemScale < 0.999f;
            if (transformed) {
                g.getMatrices().pushMatrix();
                g.getMatrices().translate(ex + ts / 2f, ty + ts / 2f);
                g.getMatrices().scale(itemScale, itemScale);
                g.getMatrices().translate(-(ex + ts / 2f), -(ty + ts / 2f));
            }
            if (hover) {
                RoundRectRenderer.fill(g, ex - 1, ty - 1, ex + ts + 1, ty + ts + 1, 4f,
                    ChatBubbleTheme.alphaBlend(c.popupHover(), ia));
            }
            Identifier tex;
            if (i < drawFiles.size()) {
                tex = EmoteStore.texture(drawFiles.get(i));
            } else {
                ImageEntry entry = ImageLoader.getOrLoad(drawUrls.get(i - drawFiles.size()));
                tex = entry.state() == ImageEntry.State.LOADED ? entry.textureId() : null;
            }
            if (tex != null) {
                ColoredTextureRenderer.drawWithAlpha(g, tex, ex, ty, ts, ts, alpha * itemA);
            } else {
                RoundRectRenderer.fill(g, ex, ty, ex + ts, ty + ts, 3f,
                    ChatBubbleTheme.alphaBlend(c.inputBg(), ia));
                g.drawText(font, "?", ex + ts / 2 - 3, ty + (ts - font.fontHeight) / 2,
                    ChatBubbleTheme.alphaBlend(c.textMuted(), ia), false);
            }
            if (hover) {
                // 右上角删除键：与其它图标按钮同构的 1px 主题描边 + 内层圆角底，
                // 字形按 font.getWidth/fontHeight 真居中（不能用固定 +4 偏移）。
                int bs = 10;
                int bx = ex + ts - bs, by = ty;
                RoundRectRenderer.fill(g, bx, by, bx + bs, by + bs, 4f,
                    ChatBubbleTheme.alphaBlend(c.textMuted(), a255));
                RoundRectRenderer.fill(g, bx + 1, by + 1, bx + bs - 1, by + bs - 1, 3f,
                    ChatBubbleTheme.alphaBlend(c.inputBg(), a255));
                if (hover && mouseX >= bx && mouseX <= bx + bs && mouseY >= by && mouseY <= by + bs) {
                    RoundRectRenderer.fill(g, bx + 1, by + 1, bx + bs - 1, by + bs - 1, 3f,
                        ChatBubbleTheme.alphaBlend(c.popupHover(), a255));
                }
                g.getMatrices().pushMatrix();
                g.getMatrices().translate(bx + bs / 2f, by + bs / 2f);
                g.drawText(font, "✕", -font.getWidth("✕") / 2, -font.fontHeight / 2,
                    ChatBubbleTheme.alphaBlend(c.closeText(), ia), false);
                g.getMatrices().popMatrix();
            }
            if (transformed) g.getMatrices().popMatrix();
        }
        if (live && !isFull()) {
            int ex = startX + drawCount * (ts + GAP);
            boolean hover = mouseX >= ex && mouseX <= ex + ts && mouseY >= ty && mouseY <= ty + ts;
            if (hover) {
                RoundRectRenderer.fill(g, ex - 1, ty - 1, ex + ts + 1, ty + ts + 1, 4f,
                    ChatBubbleTheme.alphaBlend(c.popupHover(), a255));
            }
            RoundRectRenderer.fill(g, ex, ty, ex + ts, ty + ts, 4f,
                ChatBubbleTheme.alphaBlend(c.inputBg(), a255));
            g.getMatrices().pushMatrix();
            g.getMatrices().translate(ex + ts / 2f, ty + ts / 2f);
            g.drawText(font, "+", -font.getWidth("+") / 2, -font.fontHeight / 2,
                ChatBubbleTheme.alphaBlend(c.textPrimary(), a255), false);
            g.getMatrices().popMatrix();
        }
        if (!live && closeStartMs > 0L
            && Util.getMeasuringTimeMs() - closeStartMs >= 150L) {
            closeStartMs = 0L;
            closingFiles.clear();
            closingUrls.clear();
        }
    }

    /** @return 0..8 = 删除该下标；{@link #CLICK_ADD} = 继续添加；{@link #CLICK_NONE} = 无操作。 */
    public int handleClick(double mx, double my, int panelX, int panelW, int barTop) {
        if (!hasImages()) return CLICK_NONE;
        int y = stripY(barTop);
        int h = stripH();
        if (my < y || my > y + h) return CLICK_NONE;
        int ts = thumbSize(panelW);
        int total = size() + (isFull() ? 0 : 1);
        int contentW = total * ts + (total - 1) * GAP;
        int startX = panelX + (panelW - contentW) / 2;
        int ty = y + (h - ts) / 2;
        for (int i = 0; i < size(); i++) {
            int ex = startX + i * (ts + GAP);
            // 删除命中区比视觉 ✕ 略大，避免 1px 难点
            if (mx >= ex + ts - 12 && mx <= ex + ts && my >= ty && my <= ty + 12) return i;
        }
        if (!isFull()) {
            int ex = startX + size() * (ts + GAP);
            if (mx >= ex && mx <= ex + ts && my >= ty && my <= ty + ts) return CLICK_ADD;
        }
        return CLICK_NONE;
    }
}
