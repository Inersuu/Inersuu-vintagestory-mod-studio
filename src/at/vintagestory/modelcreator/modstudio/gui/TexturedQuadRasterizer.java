package at.vintagestory.modelcreator.modstudio.gui;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.awt.image.SinglePixelPackedSampleModel;

/**
 * Fast nearest-neighbor textured quad software rasterizer for {@link Item3DPreviewPanel}.
 * Splits each screen-space quad (0-1-2-3) into two triangles (0-1-2) and (0-2-3),
 * rasterizes with barycentric edge functions, supports alpha cutout (alpha &lt; 128 skipped),
 * directional brightness shading, and strict bounds safety with zero exceptions.
 */
public final class TexturedQuadRasterizer {

    private static final double MIN_AREA = 1e-4;

    private TexturedQuadRasterizer() {
    }

    /**
     * Draws a nearest-neighbor textured quad onto {@code framebuffer} using 4 per-vertex UVs.
     *
     * @param framebuffer target ARGB framebuffer (ideally {@link BufferedImage#TYPE_INT_ARGB})
     * @param xs          screen X coordinates of the 4 vertices in order 0-1-2-3
     * @param ys          screen Y coordinates of the 4 vertices in order 0-1-2-3
     * @param us          normalized texture U coordinates in [0..1] for vertices 0-1-2-3
     * @param vs          normalized texture V coordinates in [0..1] for vertices 0-1-2-3
     * @param texture     source texture image
     * @param shade       brightness multiplier (typically 0.0f..1.5f)
     */
    public static void drawTexturedQuad(
            BufferedImage framebuffer,
            double[] xs,
            double[] ys,
            double[] us,
            double[] vs,
            BufferedImage texture,
            float shade
    ) {
        if (framebuffer == null || texture == null || xs == null || ys == null || us == null || vs == null) {
            return;
        }
        if (xs.length < 4 || ys.length < 4 || us.length < 4 || vs.length < 4) {
            return;
        }

        int fbW = framebuffer.getWidth();
        int fbH = framebuffer.getHeight();
        int texW = texture.getWidth();
        int texH = texture.getHeight();
        if (fbW <= 0 || fbH <= 0 || texW <= 0 || texH <= 0) {
            return;
        }

        for (int i = 0; i < 4; i++) {
            if (!Double.isFinite(xs[i]) || !Double.isFinite(ys[i])
                    || !Double.isFinite(us[i]) || !Double.isFinite(vs[i])) {
                return;
            }
        }

        float safeShade = Float.isFinite(shade) ? Math.max(0.0f, Math.min(4.0f, shade)) : 1.0f;

        int[] fbPixels = extractIntArgbPixels(framebuffer, fbW, fbH);
        int[] texPixels = extractIntArgbPixels(texture, texW, texH);
        boolean texOpaqueRgb = false;
        if (texPixels == null && texture.getType() == BufferedImage.TYPE_INT_RGB) {
            texPixels = extractIntRgbPixels(texture, texW, texH);
            texOpaqueRgb = texPixels != null;
        }

        // Split quad (0, 1, 2, 3) into triangles (0, 1, 2) and (0, 2, 3)
        rasterizeTriangle(
                framebuffer, fbPixels, fbW, fbH,
                texture, texPixels, texOpaqueRgb, texW, texH,
                xs[0], ys[0], us[0], vs[0],
                xs[1], ys[1], us[1], vs[1],
                xs[2], ys[2], us[2], vs[2],
                safeShade
        );
        rasterizeTriangle(
                framebuffer, fbPixels, fbW, fbH,
                texture, texPixels, texOpaqueRgb, texW, texH,
                xs[0], ys[0], us[0], vs[0],
                xs[2], ys[2], us[2], vs[2],
                xs[3], ys[3], us[3], vs[3],
                safeShade
        );
    }

    /**
     * Convenience overload that maps a rectangular UV region {@code [u0..u1] x [v0..v1]}
     * onto quad vertices 0-1-2-3.
     */
    public static void drawTexturedQuad(
            BufferedImage framebuffer,
            double[] xs,
            double[] ys,
            BufferedImage texture,
            double u0,
            double v0,
            double u1,
            double v1,
            float shade
    ) {
        double[] us = {u0, u1, u1, u0};
        double[] vs = {v0, v0, v1, v1};
        drawTexturedQuad(framebuffer, xs, ys, us, vs, texture, shade);
    }

    /**
     * Draws a perspective-correct, nearest-neighbor textured quad with per-pixel Z-buffer testing.
     *
     * @param framebuffer target ARGB framebuffer
     * @param zBuffer     depth buffer of size {@code fbW * fbH}, initialized to {@link Float#POSITIVE_INFINITY}
     * @param xs          screen X coordinates (4 vertices)
     * @param ys          screen Y coordinates (4 vertices)
     * @param zs          camera-space Z depths (&gt; 0) for each vertex (4 vertices)
     * @param us          normalized U coordinates (4 vertices)
     * @param vs          normalized V coordinates (4 vertices)
     * @param texture     source texture image
     * @param shade       brightness multiplier
     */
    public static void drawTexturedQuadZ(
            BufferedImage framebuffer,
            float[] zBuffer,
            double[] xs,
            double[] ys,
            double[] zs,
            double[] us,
            double[] vs,
            BufferedImage texture,
            float shade
    ) {
        if (framebuffer == null || zBuffer == null || texture == null
                || xs == null || ys == null || zs == null || us == null || vs == null) {
            return;
        }
        if (xs.length < 4 || ys.length < 4 || zs.length < 4 || us.length < 4 || vs.length < 4) {
            return;
        }
        int fbW = framebuffer.getWidth();
        int fbH = framebuffer.getHeight();
        int texW = texture.getWidth();
        int texH = texture.getHeight();
        if (fbW <= 0 || fbH <= 0 || texW <= 0 || texH <= 0 || zBuffer.length < (long) fbW * fbH) {
            return;
        }
        for (int i = 0; i < 4; i++) {
            if (!Double.isFinite(xs[i]) || !Double.isFinite(ys[i])
                    || !Double.isFinite(zs[i]) || zs[i] <= 1e-4
                    || !Double.isFinite(us[i]) || !Double.isFinite(vs[i])) {
                return;
            }
        }

        float safeShade = Float.isFinite(shade) ? Math.max(0.0f, Math.min(4.0f, shade)) : 1.0f;
        int[] fbPixels = extractIntArgbPixels(framebuffer, fbW, fbH);
        int[] texPixels = extractIntArgbPixels(texture, texW, texH);
        boolean texOpaqueRgb = false;
        if (texPixels == null && texture.getType() == BufferedImage.TYPE_INT_RGB) {
            texPixels = extractIntRgbPixels(texture, texW, texH);
            texOpaqueRgb = texPixels != null;
        }

        rasterizeTriangleZ(
                framebuffer, fbPixels, zBuffer, fbW, fbH,
                texture, texPixels, texOpaqueRgb, texW, texH,
                xs[0], ys[0], zs[0], us[0], vs[0],
                xs[1], ys[1], zs[1], us[1], vs[1],
                xs[2], ys[2], zs[2], us[2], vs[2],
                safeShade, 0
        );
        rasterizeTriangleZ(
                framebuffer, fbPixels, zBuffer, fbW, fbH,
                texture, texPixels, texOpaqueRgb, texW, texH,
                xs[0], ys[0], zs[0], us[0], vs[0],
                xs[2], ys[2], zs[2], us[2], vs[2],
                xs[3], ys[3], zs[3], us[3], vs[3],
                safeShade, 0
        );
    }

    /**
     * Draws a flat-shaded solid quad with per-pixel Z-buffer testing (eliminates painter's-algorithm artifacts).
     */
    public static void drawSolidQuadZ(
            BufferedImage framebuffer,
            float[] zBuffer,
            double[] xs,
            double[] ys,
            double[] zs,
            int fillArgb
    ) {
        if (framebuffer == null || zBuffer == null || xs == null || ys == null || zs == null) {
            return;
        }
        if (xs.length < 4 || ys.length < 4 || zs.length < 4) {
            return;
        }
        int fbW = framebuffer.getWidth();
        int fbH = framebuffer.getHeight();
        if (fbW <= 0 || fbH <= 0 || zBuffer.length < (long) fbW * fbH) {
            return;
        }
        for (int i = 0; i < 4; i++) {
            if (!Double.isFinite(xs[i]) || !Double.isFinite(ys[i])
                    || !Double.isFinite(zs[i]) || zs[i] <= 1e-4) {
                return;
            }
        }

        int[] fbPixels = extractIntArgbPixels(framebuffer, fbW, fbH);
        int opaqueFill = 0xFF000000 | (fillArgb & 0x00FFFFFF);

        rasterizeTriangleZ(
                framebuffer, fbPixels, zBuffer, fbW, fbH,
                null, null, false, 0, 0,
                xs[0], ys[0], zs[0], 0, 0,
                xs[1], ys[1], zs[1], 0, 0,
                xs[2], ys[2], zs[2], 0, 0,
                1.0f, opaqueFill
        );
        rasterizeTriangleZ(
                framebuffer, fbPixels, zBuffer, fbW, fbH,
                null, null, false, 0, 0,
                xs[0], ys[0], zs[0], 0, 0,
                xs[2], ys[2], zs[2], 0, 0,
                xs[3], ys[3], zs[3], 0, 0,
                1.0f, opaqueFill
        );
    }

    private static void rasterizeTriangleZ(
            BufferedImage framebuffer,
            int[] fbPixels,
            float[] zBuffer,
            int fbW,
            int fbH,
            BufferedImage texture,
            int[] texPixels,
            boolean texOpaqueRgb,
            int texW,
            int texH,
            double x0, double y0, double z0, double u0, double v0,
            double x1, double y1, double z1, double u1, double v1,
            double x2, double y2, double z2, double u2, double v2,
            float shade,
            int solidArgb
    ) {
        double area = (x1 - x0) * (y2 - y0) - (y1 - y0) * (x2 - x0);
        if (Math.abs(area) < MIN_AREA) {
            return;
        }
        if (area < 0.0) {
            double tx = x1; x1 = x2; x2 = tx;
            double ty = y1; y1 = y2; y2 = ty;
            double tz = z1; z1 = z2; z2 = tz;
            double tu = u1; u1 = u2; u2 = tu;
            double tv = v1; v1 = v2; v2 = tv;
            area = -area;
        }

        int minX = (int) Math.floor(Math.min(x0, Math.min(x1, x2)));
        int maxX = (int) Math.ceil(Math.max(x0, Math.max(x1, x2)));
        int minY = (int) Math.floor(Math.min(y0, Math.min(y1, y2)));
        int maxY = (int) Math.ceil(Math.max(y0, Math.max(y1, y2)));

        if (maxX < 0 || minX >= fbW || maxY < 0 || minY >= fbH) {
            return;
        }
        if (minX < 0) minX = 0;
        if (minY < 0) minY = 0;
        if (maxX >= fbW) maxX = fbW - 1;
        if (maxY >= fbH) maxY = fbH - 1;

        double invArea = 1.0 / area;
        double edgeEps = -1e-6 * area;

        double invZ0 = 1.0 / z0;
        double invZ1 = 1.0 / z1;
        double invZ2 = 1.0 / z2;
        double u0z = u0 * invZ0, v0z = v0 * invZ0;
        double u1z = u1 * invZ1, v1z = v1 * invZ1;
        double u2z = u2 * invZ2, v2z = v2 * invZ2;

        double dw0dx = y1 - y2;
        double dw0dy = x2 - x1;
        double dw1dx = y2 - y0;
        double dw1dy = x0 - x2;
        double dw2dx = y0 - y1;
        double dw2dy = x1 - x0;

        double startPx = minX + 0.5;
        double startPy = minY + 0.5;

        double w0Row = (x2 - x1) * (startPy - y1) - (y2 - y1) * (startPx - x1);
        double w1Row = (x0 - x2) * (startPy - y2) - (y0 - y2) * (startPx - x2);
        double w2Row = (x1 - x0) * (startPy - y0) - (y1 - y0) * (startPx - x0);

        for (int y = minY; y <= maxY; y++) {
            double w0 = w0Row;
            double w1 = w1Row;
            double w2 = w2Row;
            int rowOffset = y * fbW;

            for (int x = minX; x <= maxX; x++) {
                if (w0 >= edgeEps && w1 >= edgeEps && w2 >= edgeEps) {
                    double b0 = w0 * invArea;
                    double b1 = w1 * invArea;
                    double b2 = w2 * invArea;

                    double invZ = b0 * invZ0 + b1 * invZ1 + b2 * invZ2;
                    if (invZ > 1e-6) {
                        float depth = (float) (1.0 / invZ);
                        int pIdx = rowOffset + x;
                        if (depth < zBuffer[pIdx]) {
                            if (texture == null) {
                                zBuffer[pIdx] = depth;
                                if (fbPixels != null) {
                                    fbPixels[pIdx] = solidArgb;
                                } else {
                                    framebuffer.setRGB(x, y, solidArgb);
                                }
                            } else {
                                double u = (b0 * u0z + b1 * u1z + b2 * u2z) * depth;
                                double v = (b0 * v0z + b1 * v1z + b2 * v2z) * depth;

                                int tx = (int) Math.floor(u * texW);
                                if (tx < 0) tx = 0;
                                else if (tx >= texW) tx = texW - 1;

                                int ty = (int) Math.floor(v * texH);
                                if (ty < 0) ty = 0;
                                else if (ty >= texH) ty = texH - 1;

                                int texArgb;
                                if (texPixels != null) {
                                    int raw = texPixels[ty * texW + tx];
                                    texArgb = texOpaqueRgb ? (0xFF000000 | raw) : raw;
                                } else {
                                    texArgb = texture.getRGB(tx, ty);
                                }

                                int alpha = (texArgb >>> 24) & 0xFF;
                                if (alpha >= 128) {
                                    zBuffer[pIdx] = depth;
                                    int r = (int) (((texArgb >>> 16) & 0xFF) * shade + 0.5f);
                                    int g = (int) (((texArgb >>> 8) & 0xFF) * shade + 0.5f);
                                    int b = (int) ((texArgb & 0xFF) * shade + 0.5f);
                                    if (r < 0) r = 0; else if (r > 255) r = 255;
                                    if (g < 0) g = 0; else if (g > 255) g = 255;
                                    if (b < 0) b = 0; else if (b > 255) b = 255;

                                    int outArgb = 0xFF000000 | (r << 16) | (g << 8) | b;
                                    if (fbPixels != null) {
                                        fbPixels[pIdx] = outArgb;
                                    } else {
                                        framebuffer.setRGB(x, y, outArgb);
                                    }
                                }
                            }
                        }
                    }
                }

                w0 += dw0dx;
                w1 += dw1dx;
                w2 += dw2dx;
            }

            w0Row += dw0dy;
            w1Row += dw1dy;
            w2Row += dw2dy;
        }
    }

    private static void rasterizeTriangle(
            BufferedImage framebuffer,
            int[] fbPixels,
            int fbW,
            int fbH,
            BufferedImage texture,
            int[] texPixels,
            boolean texOpaqueRgb,
            int texW,
            int texH,
            double x0, double y0, double u0, double v0,
            double x1, double y1, double u1, double v1,
            double x2, double y2, double u2, double v2,
            float shade
    ) {
        double area = (x1 - x0) * (y2 - y0) - (y1 - y0) * (x2 - x0);
        if (Math.abs(area) < MIN_AREA) {
            return;
        }

        // Normalize winding so area is strictly positive (handles both CW and CCW quads)
        if (area < 0.0) {
            double tx = x1; x1 = x2; x2 = tx;
            double ty = y1; y1 = y2; y2 = ty;
            double tu = u1; u1 = u2; u2 = tu;
            double tv = v1; v1 = v2; v2 = tv;
            area = -area;
        }

        // Screen-space bounding box clamped strictly to [0, fbW - 1] x [0, fbH - 1]
        int minX = (int) Math.floor(Math.min(x0, Math.min(x1, x2)));
        int maxX = (int) Math.ceil(Math.max(x0, Math.max(x1, x2)));
        int minY = (int) Math.floor(Math.min(y0, Math.min(y1, y2)));
        int maxY = (int) Math.ceil(Math.max(y0, Math.max(y1, y2)));

        if (maxX < 0 || minX >= fbW || maxY < 0 || minY >= fbH) {
            return;
        }
        if (minX < 0) minX = 0;
        if (minY < 0) minY = 0;
        if (maxX >= fbW) maxX = fbW - 1;
        if (maxY >= fbH) maxY = fbH - 1;

        double invArea = 1.0 / area;
        // Tiny negative epsilon avoids 1-pixel cracks along the shared quad diagonal
        double edgeEps = -1e-6 * area;

        // Edge function increments per pixel step
        double dw0dx = y1 - y2;
        double dw0dy = x2 - x1;
        double dw1dx = y2 - y0;
        double dw1dy = x0 - x2;
        double dw2dx = y0 - y1;
        double dw2dy = x1 - x0;

        double startPx = minX + 0.5;
        double startPy = minY + 0.5;

        double w0Row = (x2 - x1) * (startPy - y1) - (y2 - y1) * (startPx - x1);
        double w1Row = (x0 - x2) * (startPy - y2) - (y0 - y2) * (startPx - x2);
        double w2Row = (x1 - x0) * (startPy - y0) - (y1 - y0) * (startPx - x0);

        for (int y = minY; y <= maxY; y++) {
            double w0 = w0Row;
            double w1 = w1Row;
            double w2 = w2Row;
            int rowOffset = y * fbW;

            for (int x = minX; x <= maxX; x++) {
                if (w0 >= edgeEps && w1 >= edgeEps && w2 >= edgeEps) {
                    double b0 = w0 * invArea;
                    double b1 = w1 * invArea;
                    double b2 = w2 * invArea;

                    double u = b0 * u0 + b1 * u1 + b2 * u2;
                    double v = b0 * v0 + b1 * v1 + b2 * v2;

                    int tx = (int) Math.floor(u * texW);
                    if (tx < 0) tx = 0;
                    else if (tx >= texW) tx = texW - 1;

                    int ty = (int) Math.floor(v * texH);
                    if (ty < 0) ty = 0;
                    else if (ty >= texH) ty = texH - 1;

                    int texArgb;
                    if (texPixels != null) {
                        int raw = texPixels[ty * texW + tx];
                        texArgb = texOpaqueRgb ? (0xFF000000 | raw) : raw;
                    } else {
                        texArgb = texture.getRGB(tx, ty);
                    }

                    int alpha = (texArgb >>> 24) & 0xFF;
                    if (alpha >= 128) {
                        int r = (int) (((texArgb >>> 16) & 0xFF) * shade + 0.5f);
                        int g = (int) (((texArgb >>> 8) & 0xFF) * shade + 0.5f);
                        int b = (int) ((texArgb & 0xFF) * shade + 0.5f);
                        if (r < 0) r = 0; else if (r > 255) r = 255;
                        if (g < 0) g = 0; else if (g > 255) g = 255;
                        if (b < 0) b = 0; else if (b > 255) b = 255;

                        int outArgb = 0xFF000000 | (r << 16) | (g << 8) | b;
                        if (fbPixels != null) {
                            fbPixels[rowOffset + x] = outArgb;
                        } else {
                            framebuffer.setRGB(x, y, outArgb);
                        }
                    }
                }

                w0 += dw0dx;
                w1 += dw1dx;
                w2 += dw2dx;
            }

            w0Row += dw0dy;
            w1Row += dw1dy;
            w2Row += dw2dy;
        }
    }

    private static int[] extractIntArgbPixels(BufferedImage img, int w, int h) {
        if (img.getType() != BufferedImage.TYPE_INT_ARGB) {
            return null;
        }
        return extractPackedIntBuffer(img, w, h);
    }

    private static int[] extractIntRgbPixels(BufferedImage img, int w, int h) {
        if (img.getType() != BufferedImage.TYPE_INT_RGB) {
            return null;
        }
        return extractPackedIntBuffer(img, w, h);
    }

    private static int[] extractPackedIntBuffer(BufferedImage img, int w, int h) {
        if (!(img.getRaster().getDataBuffer() instanceof DataBufferInt dbi)) {
            return null;
        }
        if (!(img.getRaster().getSampleModel() instanceof SinglePixelPackedSampleModel sm)) {
            return null;
        }
        if (sm.getScanlineStride() != w || dbi.getOffset() != 0) {
            return null;
        }
        int[] data = dbi.getData();
        long required = (long) w * (long) h;
        if (data == null || data.length < required) {
            return null;
        }
        return data;
    }
}
