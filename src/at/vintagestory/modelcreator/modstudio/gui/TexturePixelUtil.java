package at.vintagestory.modelcreator.modstudio.gui;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Pure pixel-art image operations used by {@link TextureStudioTab} and {@link TexturePixelCanvas}:
 * HSB recolor, brush stamps, Bresenham strokes, BFS flood-fill, ARGB copying, and thumbnail rendering.
 */
final class TexturePixelUtil {

    static final Color CHECKER_DARK = new Color(0x36, 0x31, 0x2C);
    static final Color CHECKER_LIGHT = new Color(0x4B, 0x45, 0x3E);

    private TexturePixelUtil() {
    }

    static BufferedImage createBlankImage(int width, int height) {
        return new BufferedImage(Math.max(1, width), Math.max(1, height), BufferedImage.TYPE_INT_ARGB);
    }

    static BufferedImage toArgbImage(BufferedImage src) {
        if (src.getType() == BufferedImage.TYPE_INT_ARGB) {
            return copyImage(src);
        }
        BufferedImage copy = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = copy.createGraphics();
        try {
            g2.setComposite(AlphaComposite.Src);
            g2.drawImage(src, 0, 0, null);
        } finally {
            g2.dispose();
        }
        return copy;
    }

    static BufferedImage copyImage(BufferedImage src) {
        BufferedImage copy = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = copy.createGraphics();
        try {
            g2.setComposite(AlphaComposite.Src);
            g2.drawImage(src, 0, 0, null);
        } finally {
            g2.dispose();
        }
        return copy;
    }

    static BufferedImage applyHsbTransform(BufferedImage src, int hueDeg, int satDelta, int briDelta) {
        int w = src.getWidth();
        int h = src.getHeight();
        BufferedImage dst = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);

        float hueOffset = hueDeg / 360.0f;
        float satOffset = satDelta / 100.0f;
        float briOffset = briDelta / 100.0f;
        float[] hsbBuf = new float[3];

        int[] srcPixels = tryDirectIntBuffer(src, w, h);
        int[] dstPixels = tryDirectIntBuffer(dst, w, h);

        if (srcPixels != null && dstPixels != null) {
            int len = w * h;
            for (int i = 0; i < len; i++) {
                int argb = srcPixels[i];
                int a = (argb >>> 24) & 0xFF;
                if (a == 0) {
                    dstPixels[i] = 0;
                    continue;
                }
                Color.RGBtoHSB((argb >>> 16) & 0xFF, (argb >>> 8) & 0xFF, argb & 0xFF, hsbBuf);
                float nh = (hsbBuf[0] + hueOffset) % 1.0f;
                if (nh < 0.0f) nh += 1.0f;
                float ns = clamp01(hsbBuf[1] + satOffset);
                float nb = clamp01(hsbBuf[2] + briOffset);
                int rgb = Color.HSBtoRGB(nh, ns, nb) & 0x00FFFFFF;
                dstPixels[i] = (a << 24) | rgb;
            }
        } else {
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int argb = src.getRGB(x, y);
                    int a = (argb >>> 24) & 0xFF;
                    if (a == 0) {
                        dst.setRGB(x, y, 0);
                        continue;
                    }
                    Color.RGBtoHSB((argb >>> 16) & 0xFF, (argb >>> 8) & 0xFF, argb & 0xFF, hsbBuf);
                    float nh = (hsbBuf[0] + hueOffset) % 1.0f;
                    if (nh < 0.0f) nh += 1.0f;
                    float ns = clamp01(hsbBuf[1] + satOffset);
                    float nb = clamp01(hsbBuf[2] + briOffset);
                    int rgb = Color.HSBtoRGB(nh, ns, nb) & 0x00FFFFFF;
                    dst.setRGB(x, y, (a << 24) | rgb);
                }
            }
        }
        return dst;
    }

    static void paintBrushAt(BufferedImage img, int px, int py, int brushSize, int argb) {
        int w = img.getWidth();
        int h = img.getHeight();
        int size = Math.max(1, Math.min(3, brushSize));
        int start = -(size - 1) / 2;
        for (int dy = 0; dy < size; dy++) {
            int yy = py + start + dy;
            if (yy < 0 || yy >= h) continue;
            for (int dx = 0; dx < size; dx++) {
                int xx = px + start + dx;
                if (xx < 0 || xx >= w) continue;
                img.setRGB(xx, yy, argb);
            }
        }
    }

    static void paintStrokeLine(BufferedImage img, int x0, int y0, int x1, int y1, int brushSize, int argb) {
        int dx = Math.abs(x1 - x0);
        int dy = Math.abs(y1 - y0);
        int sx = x0 < x1 ? 1 : -1;
        int sy = y0 < y1 ? 1 : -1;
        int err = dx - dy;

        int cx = x0;
        int cy = y0;
        while (true) {
            paintBrushAt(img, cx, cy, brushSize, argb);
            if (cx == x1 && cy == y1) {
                break;
            }
            int e2 = 2 * err;
            if (e2 > -dy) {
                err -= dy;
                cx += sx;
            }
            if (e2 < dx) {
                err += dx;
                cy += sy;
            }
        }
    }

    /**
     * Iterative BFS flood-fill. Returns true if at least one pixel changed.
     */
    static boolean floodFill(BufferedImage img, int startX, int startY, int fillArgb) {
        int w = img.getWidth();
        int h = img.getHeight();
        if (startX < 0 || startX >= w || startY < 0 || startY >= h) {
            return false;
        }
        int targetArgb = img.getRGB(startX, startY);
        if (targetArgb == fillArgb) {
            return false;
        }

        boolean[] visited = new boolean[w * h];
        Deque<Integer> queue = new ArrayDeque<>();
        int startIdx = startY * w + startX;
        visited[startIdx] = true;
        queue.addLast(startIdx);

        while (!queue.isEmpty()) {
            int idx = queue.removeFirst();
            int x = idx % w;
            int y = idx / w;
            img.setRGB(x, y, fillArgb);

            if (x > 0) {
                int n = idx - 1;
                if (!visited[n] && img.getRGB(x - 1, y) == targetArgb) {
                    visited[n] = true;
                    queue.addLast(n);
                }
            }
            if (x + 1 < w) {
                int n = idx + 1;
                if (!visited[n] && img.getRGB(x + 1, y) == targetArgb) {
                    visited[n] = true;
                    queue.addLast(n);
                }
            }
            if (y > 0) {
                int n = idx - w;
                if (!visited[n] && img.getRGB(x, y - 1) == targetArgb) {
                    visited[n] = true;
                    queue.addLast(n);
                }
            }
            if (y + 1 < h) {
                int n = idx + w;
                if (!visited[n] && img.getRGB(x, y + 1) == targetArgb) {
                    visited[n] = true;
                    queue.addLast(n);
                }
            }
        }
        return true;
    }

    static ImageIcon renderThumbnailOffEdt(Path path) {
        try {
            BufferedImage src = ImageIO.read(path.toFile());
            if (src == null) return null;
            BufferedImage thumb = new BufferedImage(22, 22, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g2 = thumb.createGraphics();
            try {
                g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
                drawThumbChecker(g2);
                g2.drawImage(src, 0, 0, 22, 22, null);
                g2.setColor(VsTheme.BORDER);
                g2.drawRect(0, 0, 21, 21);
            } finally {
                g2.dispose();
            }
            return new ImageIcon(thumb);
        } catch (Exception ignored) {
            return null;
        }
    }

    static ImageIcon createPlaceholderThumb() {
        BufferedImage thumb = new BufferedImage(22, 22, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = thumb.createGraphics();
        try {
            drawThumbChecker(g2);
            g2.setColor(VsTheme.BORDER);
            g2.drawRect(0, 0, 21, 21);
        } finally {
            g2.dispose();
        }
        return new ImageIcon(thumb);
    }

    static void drawThumbChecker(Graphics2D g2) {
        g2.setColor(CHECKER_DARK);
        g2.fillRect(0, 0, 22, 22);
        g2.setColor(CHECKER_LIGHT);
        for (int y = 0; y < 22; y += 6) {
            for (int x = 0; x < 22; x += 6) {
                if (((x / 6 + y / 6) & 1) == 0) {
                    g2.fillRect(x, y, 6, 6);
                }
            }
        }
    }

    private static int[] tryDirectIntBuffer(BufferedImage img, int w, int h) {
        if (img.getType() != BufferedImage.TYPE_INT_ARGB) return null;
        if (img.getRaster().getDataBuffer() instanceof DataBufferInt dbi
                && dbi.getOffset() == 0
                && dbi.getData().length >= w * h) {
            return dbi.getData();
        }
        return null;
    }

    static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    static float clamp01(float value) {
        return Math.max(0.0f, Math.min(1.0f, value));
    }

    static String toHex(Color c) {
        return String.format("#%02X%02X%02X", c.getRed(), c.getGreen(), c.getBlue());
    }
}
