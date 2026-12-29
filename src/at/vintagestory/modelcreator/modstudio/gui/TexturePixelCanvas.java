package at.vintagestory.modelcreator.modstudio.gui;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;

/**
 * Interactive zoomable pixel-art canvas for {@link TextureStudioTab}:
 * renders checkerboard backdrop, nearest-neighbor pixels, toggleable pixel grid,
 * brush footprint hover cursor, mouse-wheel zoom, and stroke/eyedropper interaction.
 */
final class TexturePixelCanvas extends JPanel {

    interface Host {
        BufferedImage getDisplayImage();
        int getZoom();
        void requestZoomDelta(int delta);
        boolean isShowGrid();
        int getBrushFootprintSize();
        void onPrimaryPress(int px, int py);
        void onPrimaryDrag(int fromX, int fromY, int toX, int toY);
        void onSecondaryPick(int px, int py);
        void onHoverChanged(int px, int py);
    }

    private static final int CANVAS_PADDING = 16;

    private final Host host;
    private int hoverX = -1;
    private int hoverY = -1;
    private int lastDrawX = -1;
    private int lastDrawY = -1;
    private boolean strokeActive = false;

    TexturePixelCanvas(Host host) {
        this.host = host;
        setOpaque(true);
        setBackground(VsTheme.BG_INPUT);
        setCursor(Cursor.getPredefinedCursor(Cursor.CROSSHAIR_CURSOR));

        MouseAdapter mouseHandler = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                Point p = screenToPixel(e.getPoint());
                if (p == null) return;

                if (SwingUtilities.isRightMouseButton(e)) {
                    host.onSecondaryPick(p.x, p.y);
                    return;
                }
                if (!SwingUtilities.isLeftMouseButton(e)) {
                    return;
                }
                strokeActive = true;
                lastDrawX = p.x;
                lastDrawY = p.y;
                host.onPrimaryPress(p.x, p.y);
                repaint();
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                Point p = screenToPixel(e.getPoint());
                hoverX = p != null ? p.x : -1;
                hoverY = p != null ? p.y : -1;

                if (SwingUtilities.isRightMouseButton(e) && p != null) {
                    host.onSecondaryPick(p.x, p.y);
                    repaint();
                    return;
                }
                if (!strokeActive || p == null) {
                    host.onHoverChanged(hoverX, hoverY);
                    repaint();
                    return;
                }
                host.onPrimaryDrag(lastDrawX, lastDrawY, p.x, p.y);
                lastDrawX = p.x;
                lastDrawY = p.y;
                repaint();
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                strokeActive = false;
                lastDrawX = -1;
                lastDrawY = -1;
            }

            @Override
            public void mouseMoved(MouseEvent e) {
                Point p = screenToPixel(e.getPoint());
                int nx = p != null ? p.x : -1;
                int ny = p != null ? p.y : -1;
                if (nx != hoverX || ny != hoverY) {
                    hoverX = nx;
                    hoverY = ny;
                    host.onHoverChanged(hoverX, hoverY);
                    repaint();
                }
            }

            @Override
            public void mouseExited(MouseEvent e) {
                hoverX = -1;
                hoverY = -1;
                host.onHoverChanged(-1, -1);
                repaint();
            }
        };

        addMouseListener(mouseHandler);
        addMouseMotionListener(mouseHandler);
        addMouseWheelListener(e -> {
            int step = e.getWheelRotation() < 0 ? 1 : -1;
            if (host.getZoom() >= 12) {
                step *= 2;
            }
            host.requestZoomDelta(step);
            e.consume();
        });
    }

    void cancelStroke() {
        strokeActive = false;
        lastDrawX = -1;
        lastDrawY = -1;
    }

    @Override
    public Dimension getPreferredSize() {
        BufferedImage img = host.getDisplayImage();
        if (img == null) {
            return new Dimension(256, 256);
        }
        int z = host.getZoom();
        return new Dimension(
                img.getWidth() * z + CANVAS_PADDING * 2,
                img.getHeight() * z + CANVAS_PADDING * 2
        );
    }

    private Point getDrawOrigin(BufferedImage img) {
        int z = host.getZoom();
        int drawW = img.getWidth() * z;
        int drawH = img.getHeight() * z;
        int ox = Math.max(CANVAS_PADDING, (getWidth() - drawW) / 2);
        int oy = Math.max(CANVAS_PADDING, (getHeight() - drawH) / 2);
        return new Point(ox, oy);
    }

    private Point screenToPixel(Point pt) {
        BufferedImage img = host.getDisplayImage();
        if (img == null || pt == null) {
            return null;
        }
        int z = host.getZoom();
        Point origin = getDrawOrigin(img);
        int rx = pt.x - origin.x;
        int ry = pt.y - origin.y;
        if (rx < 0 || ry < 0) {
            return null;
        }
        int px = rx / z;
        int py = ry / z;
        if (px < 0 || px >= img.getWidth() || py < 0 || py >= img.getHeight()) {
            return null;
        }
        return new Point(px, py);
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        BufferedImage img = host.getDisplayImage();
        if (img == null) {
            return;
        }

        Graphics2D g2 = (Graphics2D) g.create();
        try {
            int z = host.getZoom();
            int imgW = img.getWidth();
            int imgH = img.getHeight();
            int drawW = imgW * z;
            int drawH = imgH * z;
            Point origin = getDrawOrigin(img);
            int ox = origin.x;
            int oy = origin.y;

            Shape prevClip = g2.getClip();
            g2.clipRect(ox, oy, drawW, drawH);
            int tile = Math.max(6, z >= 12 ? z / 2 : 8);
            for (int y = 0; y < drawH; y += tile) {
                int row = y / tile;
                for (int x = 0; x < drawW; x += tile) {
                    int col = x / tile;
                    g2.setColor(((row + col) & 1) == 0
                            ? TexturePixelUtil.CHECKER_LIGHT
                            : TexturePixelUtil.CHECKER_DARK);
                    g2.fillRect(ox + x, oy + y, tile, tile);
                }
            }

            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
            g2.drawImage(img, ox, oy, drawW, drawH, null);

            if (host.isShowGrid() && z >= 4) {
                g2.setColor(new Color(255, 255, 255, 36));
                for (int x = 1; x < imgW; x++) {
                    int gx = ox + x * z;
                    g2.drawLine(gx, oy, gx, oy + drawH);
                }
                for (int y = 1; y < imgH; y++) {
                    int gy = oy + y * z;
                    g2.drawLine(ox, gy, ox + drawW, gy);
                }
            }

            if (hoverX >= 0 && hoverX < imgW && hoverY >= 0 && hoverY < imgH) {
                int size = host.getBrushFootprintSize();
                int start = -(size - 1) / 2;
                int hx = ox + (hoverX + start) * z;
                int hy = oy + (hoverY + start) * z;
                g2.setColor(VsTheme.ACCENT_BRIGHT);
                g2.drawRect(hx, hy, size * z - 1, size * z - 1);
            }

            g2.setClip(prevClip);
            g2.setColor(VsTheme.BORDER);
            g2.drawRect(ox - 1, oy - 1, drawW + 1, drawH + 1);
        } finally {
            g2.dispose();
        }
    }
}
