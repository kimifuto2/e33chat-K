package com.niuqu.chatbubble.image;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.stream.ImageInputStream;
import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/**
 * Pure-AWT GIF decoder for chat images.
 *
 * <p>ImageIO's GIF reader returns individual sub-frames (with offsets), not the
 * composited logical screen. This decoder applies each frame's disposal method
 * and composites onto a logical-screen canvas, then scales every frame once to
 * the requested card size. All work happens on a worker thread.</p>
 */
public final class GifDecoder {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** Output frame cap; longer GIFs are sampled uniformly instead of rejected. */
    public static final int MAX_FRAMES = 64;
    /** Hard input bound: protects against a malicious stream with a huge frame count. */
    public static final int MAX_INPUT_FRAMES = 2000;
    public static final int MAX_DIMENSION = 4096;
    public static final int MAX_DURATION_MS = 60_000;

    public record Frame(BufferedImage image, int delayMs) {}
    public record DecodedGif(List<Frame> frames, int width, int height) {}

    private GifDecoder() {}

    public static boolean isGif(byte[] bytes) {
        if (bytes == null || bytes.length < 6) return false;
        return (bytes[0] & 0xFF) == 'G' && (bytes[1] & 0xFF) == 'I'
            && (bytes[2] & 0xFF) == 'F' && (bytes[3] == '8')
            && (bytes[4] == '7' || bytes[4] == '9') && (bytes[5] == 'a');
    }

    /** Decode and scale; null means "not a usable GIF". */
    public static DecodedGif decode(byte[] bytes, int maxW, int maxH) {
        return decode(bytes, maxW, maxH, MAX_FRAMES);
    }

    /** Decode and scale, keeping at most {@code maxFrames} uniformly sampled frames. */
    public static DecodedGif decode(byte[] bytes, int maxW, int maxH, int maxFrames) {
        if (!isGif(bytes)) return null;
        int frameLimit = Math.max(1, maxFrames);
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) return null;
            ImageReader reader = readers.next();
            try {
                reader.setInput(in, false, true);
                int frameCount = reader.getNumImages(true);
                if (frameCount <= 0 || frameCount > MAX_INPUT_FRAMES) return null;
                int sampleEvery = Math.max(1, (frameCount + frameLimit - 1) / frameLimit);

                int screenW = reader.getWidth(0);
                int screenH = reader.getHeight(0);
                try {
                    IIOMetadata streamMeta = reader.getStreamMetadata();
                    if (streamMeta != null) {
                        IIOMetadataNode stream = (IIOMetadataNode) streamMeta
                            .getAsTree("javax_imageio_gif_stream_1.0");
                        NodeList descriptors = stream.getElementsByTagName("LogicalScreenDescriptor");
                        if (descriptors.getLength() > 0) {
                            IIOMetadataNode d = (IIOMetadataNode) descriptors.item(0);
                            screenW = intAttr(d, "logicalScreenWidth", screenW);
                            screenH = intAttr(d, "logicalScreenHeight", screenH);
                        }
                    }
                } catch (Throwable ignored) {
                }
                if (screenW <= 0 || screenH <= 0
                    || screenW > MAX_DIMENSION || screenH > MAX_DIMENSION) return null;

                int[] outSize = scaledSize(screenW, screenH, maxW, maxH);
                BufferedImage canvas = new BufferedImage(screenW, screenH,
                    BufferedImage.TYPE_INT_ARGB);
                BufferedImage previousCanvas = null;
                int previousDisposal = 1;
                int previousX = 0, previousY = 0, previousW = 0, previousH = 0;

                List<Frame> frames = new ArrayList<>(Math.min(frameCount, frameLimit));
                int totalMs = 0;
                int pendingDelay = 0;
                for (int i = 0; i < frameCount; i++) {
                    IIOMetadata metadata = reader.getImageMetadata(i);
                    IIOMetadataNode root = metadata == null ? null
                        : (IIOMetadataNode) metadata.getAsTree("javax_imageio_gif_image_1.0");

                    int delayCs = 10;
                    int disposal = 1;
                    int fx = 0, fy = 0;
                    if (root != null) {
                        NodeList gce = root.getElementsByTagName("GraphicControlExtension");
                        if (gce.getLength() > 0) {
                            IIOMetadataNode n = (IIOMetadataNode) gce.item(0);
                            delayCs = intAttr(n, "delayTime", delayCs);
                            disposal = disposalMethod(strAttr(n, "disposalMethod"));
                        }
                        NodeList desc = root.getElementsByTagName("ImageDescriptor");
                        if (desc.getLength() > 0) {
                            IIOMetadataNode n = (IIOMetadataNode) desc.item(0);
                            fx = intAttr(n, "imageLeftPosition", 0);
                            fy = intAttr(n, "imageTopPosition", 0);
                        }
                    }

                    // Apply the *previous* frame's disposal before drawing this one.
                    applyDisposal(canvas, previousDisposal, previousCanvas,
                        previousX, previousY, previousW, previousH);

                    BufferedImage frameImage;
                    try {
                        frameImage = reader.read(i);
                    } catch (Throwable t) {
                        LOGGER.debug("[e33chat] gif frame {} read failed: {}", i, t.toString());
                        return null;
                    }
                    if (frameImage == null) return null;
                    if (disposal == 3) previousCanvas = copy(canvas);
                    if (fx < screenW && fy < screenH) {
                        Graphics2D g = canvas.createGraphics();
                        g.setComposite(AlphaComposite.SrcOver);
                        g.drawImage(frameImage, fx, fy, null);
                        g.dispose();
                    }

                    int delayMs = Math.max(20, delayCs * 10);
                    totalMs += delayMs;
                    if (totalMs > MAX_DURATION_MS) return null;
                    pendingDelay += delayMs;
                    boolean emit = (i % sampleEvery == 0) || (i == frameCount - 1);
                    if (emit) {
                        frames.add(new Frame(scale(canvas, outSize[0], outSize[1]), pendingDelay));
                        pendingDelay = 0;
                    }

                    previousDisposal = disposal;
                    previousX = fx;
                    previousY = fy;
                    previousW = frameImage.getWidth();
                    previousH = frameImage.getHeight();
                }
                return new DecodedGif(frames, outSize[0], outSize[1]);
            } finally {
                reader.dispose();
            }
        } catch (Throwable t) {
            LOGGER.debug("[e33chat] gif decode failed: {}", t.toString());
            return null;
        }
    }

    private static void applyDisposal(BufferedImage canvas, int disposal, BufferedImage previous,
                                      int x, int y, int w, int h) {
        if (disposal == 2) {
            Graphics2D g = canvas.createGraphics();
            g.setComposite(AlphaComposite.Clear);
            g.fillRect(x, y, Math.max(0, w), Math.max(0, h));
            g.dispose();
        } else if (disposal == 3 && previous != null) {
            Graphics2D g = canvas.createGraphics();
            g.setComposite(AlphaComposite.Src);
            g.drawImage(previous, 0, 0, null);
            g.dispose();
        }
    }

    private static BufferedImage copy(BufferedImage src) {
        BufferedImage out = new BufferedImage(src.getWidth(), src.getHeight(),
            BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setComposite(AlphaComposite.Src);
        g.drawImage(src, 0, 0, null);
        g.dispose();
        return out;
    }

    private static BufferedImage scale(BufferedImage src, int w, int h) {
        if (src.getWidth() == w && src.getHeight() == h) return copy(src);
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
            RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setRenderingHint(RenderingHints.KEY_RENDERING,
            RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(src, 0, 0, w, h, null);
        g.dispose();
        return out;
    }

    private static int[] scaledSize(int w, int h, int maxW, int maxH) {
        double scale = Math.min(1.0, Math.min((double) maxW / w, (double) maxH / h));
        return new int[]{
            Math.max(1, (int) Math.round(w * scale)),
            Math.max(1, (int) Math.round(h * scale))
        };
    }

    private static int disposalMethod(String value) {
        if (value == null) return 1;
        return switch (value) {
            case "restoreToBackgroundColor" -> 2;
            case "restoreToPrevious" -> 3;
            default -> 1;
        };
    }

    private static int intAttr(IIOMetadataNode node, String name, int fallback) {
        String value = node.getAttribute(name);
        if (value == null || value.isBlank()) return fallback;
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static String strAttr(IIOMetadataNode node, String name) {
        String value = node.getAttribute(name);
        return value == null || value.isBlank() ? null : value;
    }
}
