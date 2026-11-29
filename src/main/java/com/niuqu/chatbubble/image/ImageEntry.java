package com.niuqu.chatbubble.image;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

/**
 * Loading state of one image URL. Texture upload happens on the render
 * thread; everything else happens on a worker thread.
 *
 * <p>A GIF entry owns N frame textures. {@link #textureId()} returns the first
 * frame for static callers, while animated callers use
 * {@link #textureAt(long)}.</p>
 */
public final class ImageEntry {
    public enum State { LOADING, LOADED, FAILED }

    private static final java.util.concurrent.atomic.AtomicLong NEXT_TEXTURE_SEQ =
        new java.util.concurrent.atomic.AtomicLong();

    private final String url;
    /** Unique across all image entries; never derive texture ids from URL.hashCode(). */
    private final long textureSeq = NEXT_TEXTURE_SEQ.incrementAndGet();
    private volatile State state = State.LOADING;
    private volatile Identifier textureId;
    private volatile List<Identifier> frameIds = List.of();
    private volatile long[] frameEnds = new long[0];
    private volatile int totalDurationMs;
    private volatile int width;
    private volatile int height;
    private volatile String failure;
    private volatile long failedAtMillis;

    ImageEntry(String url) {
        this.url = url;
    }

    public String url() { return url; }
    public State state() { return state; }
    long textureSeq() { return textureSeq; }

    /** First frame (or the only frame for a static image). */
    public Identifier textureId() {
        List<Identifier> ids = frameIds;
        if (!ids.isEmpty()) return ids.get(0);
        return textureId;
    }

    public int width() { return width; }
    public int height() { return height; }
    public String failure() { return failure; }
    public long failedAtMillis() { return failedAtMillis; }

    /** All textures owned by this entry (one for static images, N for GIF). */
    public List<Identifier> textureIds() {
        List<Identifier> ids = frameIds;
        if (!ids.isEmpty()) return ids;
        Identifier id = textureId;
        return id == null ? List.of() : List.of(id);
    }

    /** Current animated frame, or the static texture if this is not a GIF. */
    public Identifier textureAt(long nowMs) {
        List<Identifier> ids = frameIds;
        if (ids.isEmpty()) return textureId;
        if (ids.size() == 1 || totalDurationMs <= 0) return ids.get(0);
        long[] ends = frameEnds;
        long t = Math.floorMod(nowMs, totalDurationMs);
        for (int i = 0; i < ends.length && i < ids.size(); i++) {
            if (t < ends[i]) return ids.get(i);
        }
        return ids.get(ids.size() - 1);
    }

    synchronized void markLoaded(Identifier id, NativeImage img) {
        this.textureId = id;
        this.frameIds = List.of();
        this.frameEnds = new long[0];
        this.totalDurationMs = 0;
        this.width = img.getWidth();
        this.height = img.getHeight();
        this.state = State.LOADED;
        ImageLoader.VERSION.incrementAndGet();
    }

    synchronized void markLoadedFrames(List<Identifier> ids, List<Integer> delays,
                                       int w, int h) {
        if (ids == null || ids.isEmpty()) {
            markFailed("empty gif");
            return;
        }
        List<Identifier> copy = List.copyOf(ids);
        long[] ends = new long[copy.size()];
        long cursor = 0;
        List<Integer> safeDelays = new ArrayList<>(copy.size());
        for (int i = 0; i < copy.size(); i++) {
            int delay = delays != null && i < delays.size() && delays.get(i) != null
                ? Math.max(20, delays.get(i)) : 100;
            safeDelays.add(delay);
            cursor += delay;
            ends[i] = cursor;
        }
        this.textureId = copy.get(0);
        this.frameIds = copy;
        this.frameEnds = ends;
        this.totalDurationMs = (int) Math.min(Integer.MAX_VALUE, cursor);
        this.width = w;
        this.height = h;
        this.state = State.LOADED;
        ImageLoader.VERSION.incrementAndGet();
    }

    synchronized void markFailed(String reason) {
        this.failure = reason;
        this.state = State.FAILED;
        this.failedAtMillis = System.currentTimeMillis();
        ImageLoader.VERSION.incrementAndGet();
    }
}
