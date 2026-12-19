package com.niuqu.chatbubble.render;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;

/**
 * Rounded-rectangle fill.
 *
 * 1.21.1 used a custom SDF shader (rendertype_round_rect). 1.21.9+ replaced the
 * ShaderProgram/BufferRenderer path with the RenderPipeline system and makes per-draw
 * shader uniforms (u_Rect / u_Radius) awkward for mods, so we instead bake the rounded
 * rectangle into a white anti-aliased MASK texture per (w,h,radius) and draw it as a
 * colour-tinted texture via DrawContext.drawTexture(..., argb) (GUITextured pipeline tints
 * the texture with the vertex colour). This uses only public API and degrades to a plain
 * square g.fill on any failure — it never crashes the render.
 */
public class RoundRectRenderer {
    // 顶栏切换动画每帧都会为“当前面板宽度 / 胶囊宽度”生成新的圆角遮罩（宽度连续变化）；
    // 96 的上限会在一次切换中触发 clearCache()，在绘制中途 release 掉底栏等已提交绘制用的纹理 → 底栏闪烁。
    // 面板宽度范围约 100–188、胶囊宽度约 30–60，连同既有固定控件 < 400 个遮罩；512 足够覆盖且每个遮罩很小。
    private static final int MAX_CACHE = 512;
    private static final Map<String, Identifier> maskCache = new HashMap<>();
    private static final ArrayDeque<String> cacheOrder = new ArrayDeque<>();
    private static final Map<String, NativeImage> maskImages = new HashMap<>();
    /** 引用块“回车”箭头：96×96 白色抗锯齿轮廓，绘制时按主题强调色 tint（RL 时释放重建）。 */
    private static final int QUOTE_ICON_TEX = 96;
    private static final int QUOTE_ICON_SIZE = 11;
    private static Identifier quoteEnterId;

    private RoundRectRenderer() {}

    /** Resource-reload hook (kept for parity with the old resetShader). */
    public static void resetShader() {
        clearCache();
        if (quoteEnterId != null) {
            MinecraftClient.getInstance().getTextureManager().destroyTexture(quoteEnterId);
            quoteEnterId = null;
        }
    }

    private static void clearCache() {
        var tm = MinecraftClient.getInstance().getTextureManager();
        for (Identifier id : maskCache.values()) tm.destroyTexture(id);
        maskCache.clear();
        cacheOrder.clear();
        maskImages.clear();
    }

    private static Identifier maskFor(int w, int h, int radius) {
        w = Math.max(2, w);
        h = Math.max(2, h);
        radius = Math.max(1, Math.min(radius, Math.min(w, h) / 2));
        String key = w + "_" + h + "_" + radius;
        Identifier cached = maskCache.get(key);
        if (cached != null) return cached;
        if (maskCache.size() >= MAX_CACHE) clearCache();

        Identifier id = Identifier.of("e33chat", "round_" + key);
        NativeImage img = new NativeImage(w, h, true);
        float rx = w / 2f, ry = h / 2f, r = radius, rr = radius;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                // Signed distance to a rounded rectangle (Inigo Quilez sdRoundedBox).
                float px = x + 0.5f - rx;
                float py = y + 0.5f - ry;
                float qx = Math.abs(px) - (rx - r);
                float qy = Math.abs(py) - (ry - r);
                float dx = Math.max(qx, 0f);
                float dy = Math.max(qy, 0f);
                float dist = (float) Math.sqrt(dx * dx + dy * dy) + Math.min(Math.max(qx, qy), 0f) - r;
                float alpha = Math.max(0f, Math.min(1f, 0.5f - dist));
                int a = Math.round(alpha * 255f);
                img.setColorArgb(x, y, (a << 24) | 0x00FFFFFF);
            }
        }
        MinecraftClient.getInstance().getTextureManager()
            .registerTexture(id, new NativeImageBackedTexture(() -> "e33chat_round_rect", img));
        maskCache.put(key, id);
        maskImages.put(key, img);
        cacheOrder.addLast(key);
        return id;
    }

    public static void fill(DrawContext g, int x1, int y1, int x2, int y2, float radius, int argb) {
        int w = x2 - x1, h = y2 - y1;
        if (w <= 0 || h <= 0) return;
        int rad = Math.max(1, Math.round(radius));
        if (rad <= 0 || radius <= 0.01f) {
            g.fill(x1, y1, x2, y2, argb);
            return;
        }
        try {
            Identifier mask = maskFor(w, h, rad);
            g.drawTexture(RenderPipelines.GUI_TEXTURED, mask, x1, y1, 0f, 0f, w, h, w, h, argb);
        } catch (Throwable t) {
            g.fill(x1, y1, x2, y2, argb);
        }
    }

    /**
     * 9-slice 圆角矩形：用同一张 64×64（圆角 16px）遮罩按九宫格拉伸绘制，任意宽高/圆角(≤16) 都不再
     * 生成新的动态纹理。用于“每帧宽高都在变”的动画元素（如顶部音乐岛的收缩/展开），避免逐帧
     * NativeImage + 纹理上传造成掉帧/卡顿。静态元素仍用 {@link #fill}。
     */
    public static void fillSlice(DrawContext g, int x1, int y1, int x2, int y2, float radius, int argb) {
        int w = x2 - x1, h = y2 - y1;
        if (w <= 0 || h <= 0) return;
        int r = Math.min(16, Math.min(Math.round(radius), Math.min(w, h) / 2));
        if (r <= 0) { g.fill(x1, y1, x2, y2, argb); return; }
        try {
            Identifier mask = maskFor(64, 64, 16);
            int midW = w - 2 * r, midH = h - 2 * r;
            // 四角
            slice(g, mask, x1, y1, r, r, 0, 0, 16, 16, argb);
            slice(g, mask, x2 - r, y1, r, r, 48, 0, 16, 16, argb);
            slice(g, mask, x1, y2 - r, r, r, 0, 48, 16, 16, argb);
            slice(g, mask, x2 - r, y2 - r, r, r, 48, 48, 16, 16, argb);
            // 四边
            if (midW > 0) {
                slice(g, mask, x1 + r, y1, midW, r, 16, 0, 32, 16, argb);
                slice(g, mask, x1 + r, y2 - r, midW, r, 16, 48, 32, 16, argb);
            }
            if (midH > 0) {
                slice(g, mask, x1, y1 + r, r, midH, 0, 16, 16, 32, argb);
                slice(g, mask, x2 - r, y1 + r, r, midH, 48, 16, 16, 32, argb);
            }
            // 中心
            if (midW > 0 && midH > 0) {
                slice(g, mask, x1 + r, y1 + r, midW, midH, 16, 16, 32, 32, argb);
            }
        } catch (Throwable t) {
            g.fill(x1, y1, x2, y2, argb);
        }
    }

    private static void slice(DrawContext g, Identifier mask, int dx, int dy, int dw, int dh,
                              float u, float v, int rw, int rh, int argb) {
        if (dw <= 0 || dh <= 0) return;
        g.drawTexture(RenderPipelines.GUI_TEXTURED, mask, dx, dy, u, v,
            dw, dh, rw, rh, 64, 64, argb);
    }

    /**
     * Draw a rounded popup/panel with a thin rounded border ring.
     * @param x,y,w,h  the panel rect (top-left + size)
     * @param bg      interior colour (already alpha-blended)
     * @param border  border ring colour (already alpha-blended)
     */
    public static void panel(DrawContext g, int x, int y, int w, int h, float radius, int bg, int border) {
        if (w <= 0 || h <= 0) return;
        RoundRectRenderer.fill(g, x, y, x + w, y + h, radius, border);
        RoundRectRenderer.fill(g, x + 1, y + 1, x + w - 1, y + h - 1, Math.max(1f, radius - 1), bg);
    }

    /**
     * 绘制引用块左侧的“回车”箭头（↳）：11×11 逻辑像素，粗笔画 + 圆头圆角，白色轮廓贴图按 argb 着色。
     * 用 24 单位网格的 SDF 烘焙到 96×96（抗锯齿），避免小尺寸像素阶梯在 4× 下显得粗糙。
     */
    public static void drawQuoteEnter(DrawContext g, int x, int y, int size, int argb) {
        if (size <= 0 || ((argb >>> 24) & 0xFF) <= 1) return;
        try {
            Identifier id = quoteEnterId;
            if (id == null) id = buildQuoteEnterTexture();
            g.drawTexture(RenderPipelines.GUI_TEXTURED, id, x, y, 0f, 0f,
                size, size, QUOTE_ICON_TEX, QUOTE_ICON_TEX, QUOTE_ICON_TEX, QUOTE_ICON_TEX, argb);
        } catch (Throwable t) {
            // 渲染永不因图标崩溃：失败时退化为无图标，不阻断消息显示。
        }
    }

    private static Identifier buildQuoteEnterTexture() {
        NativeImage img = new NativeImage(QUOTE_ICON_TEX, QUOTE_ICON_TEX, true);
        final float scale = QUOTE_ICON_TEX / 24f;
        final float px = 24f / QUOTE_ICON_TEX; // 每像素对应的逻辑单位（抗锯齿宽度）
        // 24 单位网格：竖杆 → 圆角 → 横杆 → 右向箭头；笔画半径 2.4 单位（≈2.2 逻辑像素粗）。
        final float half = 2.4f;
        final float[] stem = {4.4f, 3.0f, 4.4f, 11.6f};
        final float[] bar = {8.4f, 15.6f, 16.4f, 15.6f};
        final float[] up = {14.4f, 10.2f, 19.6f, 15.6f};
        final float[] down = {14.4f, 21.0f, 19.6f, 15.6f};
        final float cx = 8.4f, cy = 11.6f, radius = 4.0f;
        for (int py = 0; py < QUOTE_ICON_TEX; py++) {
            float uy = (py + 0.5f) / scale;
            for (int x = 0; x < QUOTE_ICON_TEX; x++) {
                float ux = (x + 0.5f) / scale;
                float d = Math.min(
                    Math.min(distToSegment(ux, uy, stem), distToSegment(ux, uy, bar)),
                    Math.min(distToSegment(ux, uy, up), distToSegment(ux, uy, down)));
                // 圆角四分之一弧：圆心 (8.4,11.6)，从左侧 (4.4,11.6) 到底部 (8.4,15.6)
                float dx = ux - cx, dy = uy - cy;
                float dArc;
                if (dx <= 0f && dy >= 0f) {
                    dArc = Math.abs((float) Math.sqrt(dx * dx + dy * dy) - radius);
                } else {
                    float e1 = (float) Math.sqrt((ux - 4.4f) * (ux - 4.4f) + (uy - 11.6f) * (uy - 11.6f));
                    float e2 = (float) Math.sqrt((ux - 8.4f) * (ux - 8.4f) + (uy - 15.6f) * (uy - 15.6f));
                    dArc = Math.min(e1, e2);
                }
                d = Math.min(d, dArc);
                // 圆头端点：SDF 到线段已含圆头；笔画的覆盖度按像素宽度做 1px 抗锯齿
                float cov = Math.max(0f, Math.min(1f, 0.5f - (d - half) / px));
                int a = Math.round(cov * 255f);
                img.setColorArgb(x, py, (a << 24) | 0x00FFFFFF);
            }
        }
        Identifier id = Identifier.of("e33chat", "quote_enter");
        MinecraftClient.getInstance().getTextureManager()
            .registerTexture(id, new NativeImageBackedTexture(() -> "e33chat_quote_enter", img));
        quoteEnterId = id;
        return id;
    }

    private static float distToSegment(float px, float py, float[] s) {
        float vx = s[2] - s[0], vy = s[3] - s[1];
        float wx = px - s[0], wy = py - s[1];
        float len2 = vx * vx + vy * vy;
        float t = len2 <= 1e-6f ? 0f : Math.max(0f, Math.min(1f, (wx * vx + wy * vy) / len2));
        float dx = px - (s[0] + t * vx), dy = py - (s[1] + t * vy);
        return (float) Math.sqrt(dx * dx + dy * dy);
    }
}
