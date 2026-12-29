package at.vintagestory.modelcreator.modstudio.gui;

import at.vintagestory.modelcreator.ModelCreator;
import at.vintagestory.modelcreator.Project;
import at.vintagestory.modelcreator.model.Element;
import at.vintagestory.modelcreator.model.Face;
import at.vintagestory.modelcreator.model.TextureEntry;
import at.vintagestory.modelcreator.modstudio.I18n;
import at.vintagestory.modelcreator.modstudio.ModStudioContext;
import at.vintagestory.modelcreator.modstudio.items.TransformSpec;
import at.vintagestory.modelcreator.modstudio.preview.TransformPreviewState;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Interactive, responsive 3D preview panel docked on the right side of VS Mod Studio.
 * Renders the active Vintage Story voxel model with live gui/hand/ground TransformSpec,
 * texture-tinted shading, orbit camera drag, and scroll zoom without touching LWJGL's native canvas.
 */
public class Item3DPreviewPanel extends JPanel {

    private record Vec3(double x, double y, double z) {
        Vec3 add(double dx, double dy, double dz) { return new Vec3(x + dx, y + dy, z + dz); }
        Vec3 sub(Vec3 o) { return new Vec3(x - o.x, y - o.y, z - o.z); }
        Vec3 cross(Vec3 o) { return new Vec3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x); }
        double dot(Vec3 o) { return x * o.x + y * o.y + z * o.z; }
        Vec3 normalize() {
            double len = Math.sqrt(x * x + y * y + z * z);
            return len > 1e-6 ? new Vec3(x / len, y / len, z / len) : new Vec3(0, 1, 0);
        }
    }

    private record ProjectedQuad(
            double[] xs,
            double[] ys,
            double[] us,
            double[] vs,
            double avgZ,
            float shade,
            BufferedImage texture,
            Color fill,
            Color stroke
    ) {}

    // 6 faces of a unit cuboid [0..w, 0..h, 0..d] matching VS face indices:
    // 0:North(-Z), 1:East(+X), 2:South(+Z), 3:West(-X), 4:Up(+Y), 5:Down(-Y)
    private static final int[][] FACE_CORNERS = {
            {0, 1, 5, 4}, // North (-Z)
            {1, 2, 6, 5}, // East (+X)
            {2, 3, 7, 6}, // South (+Z)
            {3, 0, 4, 7}, // West (-X)
            {4, 5, 6, 7}, // Up (+Y)
            {3, 2, 1, 0}  // Down (-Y)
    };

    private static final Color[] FALLBACK_FACE_PALETTE = {
            new Color(172, 146, 118),
            new Color(186, 158, 128),
            new Color(162, 136, 108),
            new Color(178, 150, 122),
            new Color(204, 174, 142),
            new Color(138, 114, 90)
    };

    private double yawDeg = 35.0;
    private double pitchDeg = 22.0;
    private double distance = 42.0;
    private int lastMouseX;
    private int lastMouseY;

    private final Map<String, Color> textureColorCache = new HashMap<>();
    private final Map<String, BufferedImage> textureImageCache = new HashMap<>();
    private final JLabel headerLabel = new JLabel();
    private final ViewportCanvas viewportCanvas = new ViewportCanvas();

    public Item3DPreviewPanel(Runnable onCloseRequested) {
        setLayout(new BorderLayout(0, 0));
        setBackground(VsTheme.BG_PANEL);
        setBorder(BorderFactory.createMatteBorder(0, 2, 0, 0, VsTheme.BORDER));

        JPanel header = new JPanel(new BorderLayout(6, 0));
        header.setBackground(VsTheme.BG_PANEL);
        header.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, VsTheme.BORDER),
                BorderFactory.createEmptyBorder(6, 10, 6, 8)
        ));

        headerLabel.setText(I18n.pick("3D-предпросмотр", "3D Preview"));
        headerLabel.setForeground(VsTheme.ACCENT_BRIGHT);
        headerLabel.setFont(headerLabel.getFont().deriveFont(Font.BOLD, 13f));
        header.add(headerLabel, BorderLayout.CENTER);

        JPanel headerBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        headerBtns.setOpaque(false);

        JButton resetCamBtn = new JButton(I18n.pick("Камера", "Reset"));
        resetCamBtn.setFocusable(false);
        resetCamBtn.setMargin(new Insets(1, 7, 1, 7));
        resetCamBtn.addActionListener(e -> {
            yawDeg = 35.0;
            pitchDeg = 22.0;
            distance = 42.0;
            viewportCanvas.repaint();
        });

        JButton closeBtn = new JButton("✕");
        closeBtn.setFocusable(false);
        closeBtn.setMargin(new Insets(1, 7, 1, 7));
        closeBtn.addActionListener(e -> {
            if (onCloseRequested != null) onCloseRequested.run();
        });

        headerBtns.add(resetCamBtn);
        headerBtns.add(closeBtn);
        header.add(headerBtns, BorderLayout.EAST);

        add(header, BorderLayout.NORTH);
        add(viewportCanvas, BorderLayout.CENTER);

        JLabel footerHint = new JLabel(
                I18n.pick("ЛКМ — вращать  •  Колесо — масштаб", "Drag — orbit  •  Wheel — zoom"),
                SwingConstants.CENTER
        );
        footerHint.setForeground(VsTheme.TEXT_MUTED);
        footerHint.setFont(footerHint.getFont().deriveFont(11f));
        footerHint.setBorder(BorderFactory.createEmptyBorder(4, 6, 5, 6));
        add(footerHint, BorderLayout.SOUTH);
    }

    public void clearTextureCache() {
        textureColorCache.clear();
        textureImageCache.clear();
    }

    public void refreshPreview() {
        TransformPreviewState st = ModStudioContext.getTransformPreview();
        String slot = st.isEnabled() ? st.getActiveSlot() : I18n.pick("Модель", "Model");
        headerLabel.setText(I18n.pick("3D-предпросмотр: ", "3D Preview: ") + slot);
        viewportCanvas.repaint();
    }

    private BufferedImage loadTextureImage(Face face) {
        if (face == null) return null;
        TextureEntry entry = face.getTextureEntry();
        if (entry == null || entry.getFilePath() == null || entry.getFilePath().isBlank()) {
            return null;
        }
        String path = entry.getFilePath();
        if (textureImageCache.containsKey(path)) {
            return textureImageCache.get(path);
        }
        BufferedImage loaded = null;
        try {
            File f = new File(path);
            if (f.isFile()) {
                BufferedImage raw = ImageIO.read(f);
                if (raw != null) {
                    if (raw.getType() == BufferedImage.TYPE_INT_ARGB) {
                        loaded = raw;
                    } else {
                        BufferedImage converted = new BufferedImage(raw.getWidth(), raw.getHeight(), BufferedImage.TYPE_INT_ARGB);
                        Graphics2D cg = converted.createGraphics();
                        cg.drawImage(raw, 0, 0, null);
                        cg.dispose();
                        loaded = converted;
                    }
                }
            }
        } catch (Exception ignored) {
        }
        textureImageCache.put(path, loaded);
        return loaded;
    }

    private Color sampleTextureColor(Face face, int sideIdx) {
        TextureEntry entry = face.getTextureEntry();
        if (entry == null || entry.getFilePath() == null) {
            return FALLBACK_FACE_PALETTE[sideIdx % FALLBACK_FACE_PALETTE.length];
        }
        String path = entry.getFilePath();
        return textureColorCache.computeIfAbsent(path, p -> {
            try {
                File f = new File(p);
                if (!f.isFile()) return FALLBACK_FACE_PALETTE[sideIdx % FALLBACK_FACE_PALETTE.length];
                BufferedImage img = ImageIO.read(f);
                if (img == null) return FALLBACK_FACE_PALETTE[sideIdx % FALLBACK_FACE_PALETTE.length];
                long r = 0, g = 0, b = 0, count = 0;
                int stepX = Math.max(1, img.getWidth() / 16);
                int stepY = Math.max(1, img.getHeight() / 16);
                for (int y = 0; y < img.getHeight(); y += stepY) {
                    for (int x = 0; x < img.getWidth(); x += stepX) {
                        int argb = img.getRGB(x, y);
                        int a = (argb >>> 24) & 0xFF;
                        if (a < 40) continue;
                        r += (argb >>> 16) & 0xFF;
                        g += (argb >>> 8) & 0xFF;
                        b += argb & 0xFF;
                        count++;
                    }
                }
                if (count == 0) return FALLBACK_FACE_PALETTE[sideIdx % FALLBACK_FACE_PALETTE.length];
                return new Color((int) (r / count), (int) (g / count), (int) (b / count));
            } catch (Exception ignored) {
                return FALLBACK_FACE_PALETTE[sideIdx % FALLBACK_FACE_PALETTE.length];
            }
        });
    }

    private final class ViewportCanvas extends JPanel {
        private BufferedImage framebuffer;

        ViewportCanvas() {
            setOpaque(true);
            setBackground(new Color(0x1B, 0x18, 0x15));
            setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));

            MouseAdapter ma = new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    lastMouseX = e.getX();
                    lastMouseY = e.getY();
                }

                @Override
                public void mouseDragged(MouseEvent e) {
                    int dx = e.getX() - lastMouseX;
                    int dy = e.getY() - lastMouseY;
                    lastMouseX = e.getX();
                    lastMouseY = e.getY();
                    yawDeg += dx * 0.65;
                    pitchDeg = Math.max(-85.0, Math.min(85.0, pitchDeg + dy * 0.55));
                    repaint();
                }
            };
            addMouseListener(ma);
            addMouseMotionListener(ma);
            addMouseWheelListener(e -> {
                distance = Math.max(14.0, Math.min(110.0, distance + e.getWheelRotation() * 3.0));
                repaint();
            });
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            int w = getWidth();
            int h = getHeight();
            if (w <= 10 || h <= 10) {
                g2.dispose();
                return;
            }

            // Warm subtle studio gradient background
            GradientPaint bg = new GradientPaint(0, 0, new Color(0x23, 0x1F, 0x1B), 0, h, new Color(0x16, 0x13, 0x11));
            g2.setPaint(bg);
            g2.fillRect(0, 0, w, h);

            double focal = Math.min(w, h) * 1.15;
            double cx = w * 0.5;
            double cy = h * 0.54;

            // Draw reference floor grid [-8..8]
            drawFloorGrid(g2, cx, cy, focal);

            TransformPreviewState preview = ModStudioContext.getTransformPreview();
            if (preview.isEnabled()) {
                drawSlotGuides(g2, preview.getActiveSlot(), cx, cy, focal);
            }

            Project proj = ModelCreator.currentProject;
            if (proj == null || proj.rootElements == null || proj.rootElements.isEmpty()) {
                g2.setColor(VsTheme.TEXT_MUTED);
                g2.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
                String msg = I18n.pick("Нет загруженной 3D-модели", "No 3D model loaded");
                int sw = g2.getFontMetrics().stringWidth(msg);
                g2.drawString(msg, (w - sw) / 2, h / 2);
                g2.dispose();
                return;
            }

            // Collect and project all cuboid faces
            List<ProjectedQuad> quads = new ArrayList<>();
            TransformSpec activeTransform = preview.isEnabled() ? preview.getActiveSpec() : null;
            int[] cubeCount = {0};

            for (Element root : proj.rootElements) {
                collectElementQuads(root, proj, activeTransform, cx, cy, focal, quads, cubeCount);
            }

            // Painter's algorithm: draw farthest faces first
            quads.sort(Comparator.comparingDouble(ProjectedQuad::avgZ).reversed());

            boolean anyTextured = false;
            for (ProjectedQuad q : quads) {
                if (q.texture() != null) {
                    anyTextured = true;
                    break;
                }
            }

            if (anyTextured) {
                if (framebuffer == null || framebuffer.getWidth() != w || framebuffer.getHeight() != h) {
                    framebuffer = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
                }
                Graphics2D fbg = framebuffer.createGraphics();
                fbg.setComposite(AlphaComposite.Clear);
                fbg.fillRect(0, 0, w, h);
                fbg.setComposite(AlphaComposite.SrcOver);
                fbg.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);

                for (ProjectedQuad q : quads) {
                    if (q.texture() != null) {
                        TexturedQuadRasterizer.drawTexturedQuad(
                                framebuffer, q.xs(), q.ys(), q.us(), q.vs(), q.texture(), q.shade()
                        );
                    } else {
                        Path2D poly = new Path2D.Double();
                        poly.moveTo(q.xs()[0], q.ys()[0]);
                        for (int i = 1; i < 4; i++) poly.lineTo(q.xs()[i], q.ys()[i]);
                        poly.closePath();
                        fbg.setColor(q.fill());
                        fbg.fill(poly);
                        fbg.setColor(q.stroke());
                        fbg.setStroke(new BasicStroke(0.75f));
                        fbg.draw(poly);
                    }
                }
                fbg.dispose();
                g2.drawImage(framebuffer, 0, 0, null);
            } else {
                for (ProjectedQuad q : quads) {
                    Path2D poly = new Path2D.Double();
                    poly.moveTo(q.xs()[0], q.ys()[0]);
                    for (int i = 1; i < 4; i++) poly.lineTo(q.xs()[i], q.ys()[i]);
                    poly.closePath();

                    g2.setColor(q.fill());
                    g2.fill(poly);
                    g2.setColor(q.stroke());
                    g2.setStroke(new BasicStroke(0.75f));
                    g2.draw(poly);
                }
            }

            // Corner telemetry
            g2.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 11));
            g2.setColor(VsTheme.TEXT_MUTED);
            String modelName = proj.filePath != null ? new File(proj.filePath).getName() : "(untitled)";
            g2.drawString(modelName + " (" + cubeCount[0] + " cubes)", 10, 18);

            g2.dispose();
        }

        private void collectElementQuads(
                Element elem,
                Project proj,
                TransformSpec transformSpec,
                double cx,
                double cy,
                double focal,
                List<ProjectedQuad> out,
                int[] cubeCount
        ) {
            if (elem == null || !elem.getRenderInEditor()) return;
            cubeCount[0]++;

            // Local cuboid corners in element space
            double sx = elem.getStartX();
            double sy = elem.getStartY();
            double sz = elem.getStartZ();
            double w = elem.getWidth();
            double h = elem.getHeight();
            double d = elem.getDepth();

            Vec3[] local = {
                    new Vec3(sx, sy, sz),
                    new Vec3(sx + w, sy, sz),
                    new Vec3(sx + w, sy, sz + d),
                    new Vec3(sx, sy, sz + d),
                    new Vec3(sx, sy + h, sz),
                    new Vec3(sx + w, sy + h, sz),
                    new Vec3(sx + w, sy + h, sz + d),
                    new Vec3(sx, sy + h, sz + d)
            };

            Vec3[] worldPts = new Vec3[8];
            for (int i = 0; i < 8; i++) {
                Vec3 p = applyElementHierarchy(local[i], elem);
                // Shift block center [0..16] -> [-8..8] and Y centered around 8
                if (transformSpec != null) {
                    p = applyTransformSpec(p, transformSpec);
                }
                worldPts[i] = new Vec3(p.x - 8.0, p.y - 6.0, p.z - 8.0);
            }

            Vec3 lightDir = new Vec3(0.45, 0.8, 0.55).normalize();
            Face[] faces = elem.getAllFaces();
            for (int f = 0; f < 6; f++) {
                Face face = (faces != null && f < faces.length) ? faces[f] : null;
                if (face != null && !face.isEnabled()) {
                    continue;
                }
                int[] idx = FACE_CORNERS[f];
                Vec3 v0 = toCameraSpace(worldPts[idx[0]]);
                Vec3 v1 = toCameraSpace(worldPts[idx[1]]);
                Vec3 v2 = toCameraSpace(worldPts[idx[2]]);
                Vec3 v3 = toCameraSpace(worldPts[idx[3]]);

                if (v0.z <= 1.0 || v1.z <= 1.0 || v2.z <= 1.0 || v3.z <= 1.0) continue;

                // Directional shading in world space
                Vec3 e1 = worldPts[idx[1]].sub(worldPts[idx[0]]);
                Vec3 e2 = worldPts[idx[2]].sub(worldPts[idx[0]]);
                Vec3 normal = e1.cross(e2).normalize();
                double ndl = Math.abs(normal.dot(lightDir));
                double shade = 0.52 + 0.48 * ndl;

                BufferedImage texImg = loadTextureImage(face);
                double[] us = null;
                double[] vs = null;
                if (texImg != null && face != null) {
                    double texW = proj != null && proj.TextureWidth > 0 ? proj.TextureWidth : 16.0;
                    double texH = proj != null && proj.TextureHeight > 0 ? proj.TextureHeight : 16.0;
                    TextureEntry te = face.getTextureEntry();
                    if (proj != null && te != null && proj.TextureSizes != null) {
                        int[] szArr = proj.TextureSizes.get(te.code);
                        if (szArr != null && szArr.length >= 2 && szArr[0] > 0 && szArr[1] > 0) {
                            texW = szArr[0];
                            texH = szArr[1];
                        }
                    }
                    double u0 = face.textureU / texW;
                    double v0t = face.textureV / texH;
                    double u1 = face.textureUEnd / texW;
                    double v1t = face.textureVEnd / texH;

                    double[] rawU;
                    double[] rawV;
                    if (f == 4) { // Up
                        rawU = new double[]{u0, u1, u1, u0};
                        rawV = new double[]{v0t, v0t, v1t, v1t};
                    } else if (f == 5) { // Down
                        rawU = new double[]{u1, u0, u0, u1};
                        rawV = new double[]{v1t, v1t, v0t, v0t};
                    } else { // Side faces (bottom-0, bottom-1, top-2, top-3)
                        rawU = new double[]{u1, u0, u0, u1};
                        rawV = new double[]{v1t, v1t, v0t, v0t};
                    }

                    int rot = Math.floorMod(face.rotation, 4);
                    us = new double[4];
                    vs = new double[4];
                    for (int k = 0; k < 4; k++) {
                        int src = (k + rot) & 3;
                        us[k] = rawU[src];
                        vs[k] = rawV[src];
                    }
                }

                // Avoid a second ImageIO.read() on EDT when the texture image is already loaded
                Color base = (texImg != null)
                        ? FALLBACK_FACE_PALETTE[f]
                        : ((face != null) ? sampleTextureColor(face, f) : FALLBACK_FACE_PALETTE[f]);

                Color shaded = new Color(
                        clampByte(base.getRed() * shade),
                        clampByte(base.getGreen() * shade),
                        clampByte(base.getBlue() * shade)
                );
                Color stroke = new Color(
                        clampByte(shaded.getRed() * 0.65),
                        clampByte(shaded.getGreen() * 0.65),
                        clampByte(shaded.getBlue() * 0.65),
                        170
                );

                double[] xs = new double[4];
                double[] ys = new double[4];
                Vec3[] camVerts = {v0, v1, v2, v3};
                double zSum = 0;
                for (int k = 0; k < 4; k++) {
                    xs[k] = cx + (camVerts[k].x * focal) / camVerts[k].z;
                    ys[k] = cy - (camVerts[k].y * focal) / camVerts[k].z;
                    zSum += camVerts[k].z;
                }
                out.add(new ProjectedQuad(xs, ys, us, vs, zSum * 0.25, (float) shade, texImg, shaded, stroke));
            }

            for (Element child : elem.ChildElements) {
                collectElementQuads(child, proj, transformSpec, cx, cy, focal, out, cubeCount);
            }
        }

        private Vec3 applyElementHierarchy(Vec3 pt, Element elem) {
            Vec3 cur = pt;
            Element node = elem;
            while (node != null) {
                cur = rotateAround(cur, node.getOriginX(), node.getOriginY(), node.getOriginZ(),
                        node.getRotationX(), node.getRotationY(), node.getRotationZ());
                if (node.ParentElement != null) {
                    cur = cur.add(node.ParentElement.getStartX(), node.ParentElement.getStartY(), node.ParentElement.getStartZ());
                }
                node = node.ParentElement;
            }
            return cur;
        }

        private Vec3 applyTransformSpec(Vec3 p, TransformSpec spec) {
            double ox = spec.originX * 16.0;
            double oy = spec.originY * 16.0;
            double oz = spec.originZ * 16.0;
            Vec3 rel = new Vec3((p.x - ox) * spec.scale, (p.y - oy) * spec.scale, (p.z - oz) * spec.scale);
            Vec3 rot = rotateXYZ(rel, spec.rotationX, spec.rotationY, spec.rotationZ);
            return new Vec3(
                    rot.x + ox + spec.translationX * 16.0,
                    rot.y + oy + spec.translationY * 16.0,
                    rot.z + oz + spec.translationZ * 16.0
            );
        }

        private Vec3 rotateAround(Vec3 p, double ox, double oy, double oz, double rx, double ry, double rz) {
            Vec3 rel = new Vec3(p.x - ox, p.y - oy, p.z - oz);
            Vec3 rot = rotateXYZ(rel, rx, ry, rz);
            return new Vec3(rot.x + ox, rot.y + oy, rot.z + oz);
        }

        private Vec3 rotateXYZ(Vec3 v, double rxDeg, double ryDeg, double rzDeg) {
            double x = v.x, y = v.y, z = v.z;
            if (Math.abs(rzDeg) > 1e-4) {
                double r = Math.toRadians(rzDeg), c = Math.cos(r), s = Math.sin(r);
                double nx = x * c - y * s;
                double ny = x * s + y * c;
                x = nx; y = ny;
            }
            if (Math.abs(ryDeg) > 1e-4) {
                double r = Math.toRadians(ryDeg), c = Math.cos(r), s = Math.sin(r);
                double nx = x * c + z * s;
                double nz = -x * s + z * c;
                x = nx; z = nz;
            }
            if (Math.abs(rxDeg) > 1e-4) {
                double r = Math.toRadians(rxDeg), c = Math.cos(r), s = Math.sin(r);
                double ny = y * c - z * s;
                double nz = y * s + z * c;
                y = ny; z = nz;
            }
            return new Vec3(x, y, z);
        }

        private Vec3 toCameraSpace(Vec3 world) {
            double ry = Math.toRadians(yawDeg);
            double rx = Math.toRadians(pitchDeg);
            double cy = Math.cos(ry), sy = Math.sin(ry);
            double cx = Math.cos(rx), sx = Math.sin(rx);

            double x1 = world.x * cy - world.z * sy;
            double z1 = world.x * sy + world.z * cy;
            double y2 = world.y * cx - z1 * sx;
            double z2 = world.y * sx + z1 * cx + distance;
            return new Vec3(x1, y2, z2);
        }

        private void drawLine3D(Graphics2D g2, Vec3 a, Vec3 b, double cx, double cy, double focal) {
            Vec3 ca = toCameraSpace(a);
            Vec3 cb = toCameraSpace(b);
            if (ca.z <= 1.0 || cb.z <= 1.0) return;
            int x1 = (int) Math.round(cx + (ca.x * focal) / ca.z);
            int y1 = (int) Math.round(cy - (ca.y * focal) / ca.z);
            int x2 = (int) Math.round(cx + (cb.x * focal) / cb.z);
            int y2 = (int) Math.round(cy - (cb.y * focal) / cb.z);
            g2.drawLine(x1, y1, x2, y2);
        }

        private void drawFloorGrid(Graphics2D g2, double cx, double cy, double focal) {
            g2.setStroke(new BasicStroke(1f));
            g2.setColor(new Color(0x3D, 0x35, 0x2D));
            for (int i = -8; i <= 8; i += 2) {
                drawLine3D(g2, new Vec3(i, -6, -8), new Vec3(i, -6, 8), cx, cy, focal);
                drawLine3D(g2, new Vec3(-8, -6, i), new Vec3(8, -6, i), cx, cy, focal);
            }
            g2.setColor(new Color(0x63, 0x55, 0x46));
            drawLine3D(g2, new Vec3(-8, -6, -8), new Vec3(8, -6, -8), cx, cy, focal);
            drawLine3D(g2, new Vec3(8, -6, -8), new Vec3(8, -6, 8), cx, cy, focal);
            drawLine3D(g2, new Vec3(8, -6, 8), new Vec3(-8, -6, 8), cx, cy, focal);
            drawLine3D(g2, new Vec3(-8, -6, 8), new Vec3(-8, -6, -8), cx, cy, focal);
        }

        private void drawSlotGuides(Graphics2D g2, String slotKey, double cx, double cy, double focal) {
            g2.setStroke(new BasicStroke(1.8f));
            // RGB hand anchor axes at center
            g2.setColor(new Color(235, 90, 80));
            drawLine3D(g2, new Vec3(0, 2, 0), new Vec3(6, 2, 0), cx, cy, focal);
            g2.setColor(new Color(95, 220, 110));
            drawLine3D(g2, new Vec3(0, 2, 0), new Vec3(0, 8, 0), cx, cy, focal);
            g2.setColor(new Color(95, 145, 245));
            drawLine3D(g2, new Vec3(0, 2, 0), new Vec3(0, 2, 6), cx, cy, focal);

            if ("guiTransform".equals(slotKey)) {
                g2.setColor(VsTheme.ACCENT_BRIGHT);
                drawLine3D(g2, new Vec3(-8, -6, 0), new Vec3(8, -6, 0), cx, cy, focal);
                drawLine3D(g2, new Vec3(8, -6, 0), new Vec3(8, 10, 0), cx, cy, focal);
                drawLine3D(g2, new Vec3(8, 10, 0), new Vec3(-8, 10, 0), cx, cy, focal);
                drawLine3D(g2, new Vec3(-8, 10, 0), new Vec3(-8, -6, 0), cx, cy, focal);
            } else if ("groundTransform".equals(slotKey)) {
                g2.setColor(new Color(90, 215, 140));
                drawLine3D(g2, new Vec3(-8, -5.9, -8), new Vec3(8, -5.9, -8), cx, cy, focal);
                drawLine3D(g2, new Vec3(8, -5.9, -8), new Vec3(8, -5.9, 8), cx, cy, focal);
                drawLine3D(g2, new Vec3(8, -5.9, 8), new Vec3(-8, -5.9, 8), cx, cy, focal);
                drawLine3D(g2, new Vec3(-8, -5.9, 8), new Vec3(-8, -5.9, -8), cx, cy, focal);
            }
        }

        private static int clampByte(double v) {
            return Math.max(0, Math.min(255, (int) Math.round(v)));
        }
    }
}
