package at.vintagestory.modelcreator.modstudio.gui;

import at.vintagestory.modelcreator.modstudio.I18n;
import at.vintagestory.modelcreator.modstudio.project.ModWorkspace;

import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;

/**
 * Integrated Pixel-Art & HSB Recolor Texture Studio tab for VS Mod Studio.
 * Supports editing mod PNG textures with Pencil, Eraser, Eyedropper, Flood Fill,
 * 30-step Undo, Vintage Story material palette swatches, live HSB Hue-Shift preview,
 * and one-click PNG export with workspace refresh callback.
 */
public class TextureStudioTab extends JPanel {

    private enum Tool {
        PENCIL,
        ERASER,
        EYEDROPPER,
        FLOOD_FILL
    }

    private record MaterialSwatch(String nameRu, String nameEn, Color color) {}

    private static final ExecutorService THUMB_EXECUTOR = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "vs-texture-thumb-loader");
        t.setDaemon(true);
        return t;
    });

    private static final int ZOOM_MIN = 1;
    private static final int ZOOM_MAX = 24;
    private static final int ZOOM_DEFAULT = 12;

    private static final int BRUSH_MIN = 1;
    private static final int BRUSH_MAX = 3;
    private static final int BRUSH_DEFAULT = 1;

    private static final int HUE_MIN = -180;
    private static final int HUE_MAX = 180;
    private static final int SAT_MIN = -100;
    private static final int SAT_MAX = 100;
    private static final int BRI_MIN = -100;
    private static final int BRI_MAX = 100;

    private static final int MAX_UNDO = 30;
    private static final int CANVAS_PADDING = 16;

    private static final Color CHECKER_DARK = new Color(0x36, 0x31, 0x2C);
    private static final Color CHECKER_LIGHT = new Color(0x4B, 0x45, 0x3E);
    private static final ImageIcon PLACEHOLDER_THUMB = createPlaceholderThumb();

    private static final MaterialSwatch[] VS_PALETTE = {
            new MaterialSwatch("Медь", "Copper", new Color(0xC8, 0x6D, 0x3B)),
            new MaterialSwatch("Оловянная бронза", "Tin Bronze", new Color(0xC9, 0x9A, 0x4E)),
            new MaterialSwatch("Железо", "Iron", new Color(0x8A, 0x8E, 0x91)),
            new MaterialSwatch("Сталь", "Steel", new Color(0x59, 0x62, 0x6B)),
            new MaterialSwatch("Золото", "Gold", new Color(0xE6, 0xB8, 0x3E)),
            new MaterialSwatch("Дуб", "Oak", new Color(0x8B, 0x62, 0x39)),
            new MaterialSwatch("Сосна", "Pine", new Color(0xB8, 0x92, 0x5A)),
            new MaterialSwatch("Орех", "Walnut", new Color(0x4E, 0x35, 0x24)),
            new MaterialSwatch("Камень", "Stone", new Color(0x7B, 0x79, 0x75)),
            new MaterialSwatch("Глина", "Clay", new Color(0xA8, 0x6E, 0x50)),
            new MaterialSwatch("Кожа", "Leather", new Color(0x6E, 0x42, 0x28)),
            new MaterialSwatch("Лён", "Linen", new Color(0xD6, 0xCB, 0xB8)),
            new MaterialSwatch("Трава", "Grass", new Color(0x5E, 0x80, 0x36)),
            new MaterialSwatch("Ягодный красный", "Berry Red", new Color(0x9E, 0x2A, 0x2B)),
            new MaterialSwatch("Кость", "Bone", new Color(0xDF, 0xD7, 0xC3)),
            new MaterialSwatch("Уголь", "Coal", new Color(0x24, 0x22, 0x20))
    };

    private final Supplier<ModWorkspace> workspaceSupplier;
    private final Runnable onTextureSaved;

    // Document state
    private Path currentFile;
    private BufferedImage workingImage;
    private BufferedImage previewImage;
    private boolean dirty = false;
    private final Deque<BufferedImage> undoStack = new ArrayDeque<>();

    // Tool & drawing state
    private Tool activeTool = Tool.PENCIL;
    private Color currentColor = VS_PALETTE[0].color();
    private int zoom = ZOOM_DEFAULT;
    private int brushSize = BRUSH_DEFAULT;
    private boolean showGrid = true;

    // UI guards
    private boolean updatingList = false;
    private boolean updatingZoom = false;
    private boolean updatingHsb = false;

    // Left sidebar components
    private final DefaultListModel<Path> textureListModel = new DefaultListModel<>();
    private final JList<Path> textureList = new JList<>(textureListModel);
    private final Map<Path, ImageIcon> thumbCache = new ConcurrentHashMap<>();
    private final Set<Path> thumbLoading = ConcurrentHashMap.newKeySet();

    // Center toolbar & canvas components
    private final JToggleButton pencilBtn = new JToggleButton(I18n.pick("Карандаш", "Pencil"), true);
    private final JToggleButton eraserBtn = new JToggleButton(I18n.pick("Ластик", "Eraser"));
    private final JToggleButton eyedropperBtn = new JToggleButton(I18n.pick("Пипетка", "Eyedropper"));
    private final JToggleButton fillBtn = new JToggleButton(I18n.pick("Заливка", "Fill"));
    private final JSpinner brushSpinner = new JSpinner(new SpinnerNumberModel(BRUSH_DEFAULT, BRUSH_MIN, BRUSH_MAX, 1));
    private final JCheckBox gridCheck = new JCheckBox(I18n.pick("Сетка", "Grid"), true);
    private final JSlider zoomSlider = new JSlider(ZOOM_MIN, ZOOM_MAX, ZOOM_DEFAULT);
    private final JLabel zoomLabel = new JLabel(ZOOM_DEFAULT + "x");
    private final JButton undoBtn = new JButton(I18n.pick("Отмена", "Undo"));

    private final PixelCanvas pixelCanvas = new PixelCanvas();
    private final JPanel colorPreviewBox = new JPanel();
    private final JLabel colorHexLabel = new JLabel();
    private final JLabel statusLabel = new JLabel();

    // Right HSB & save components
    private final JSlider hueSlider = new JSlider(HUE_MIN, HUE_MAX, 0);
    private final JSlider satSlider = new JSlider(SAT_MIN, SAT_MAX, 0);
    private final JSlider briSlider = new JSlider(BRI_MIN, BRI_MAX, 0);
    private final JLabel hueValLabel = new JLabel("0°");
    private final JLabel satValLabel = new JLabel("0%");
    private final JLabel briValLabel = new JLabel("0%");
    private final JButton applyHsbBtn = new JButton(I18n.pick("Применить HSB", "Apply HSB"));
    private final JButton resetHsbBtn = new JButton(I18n.pick("Сбросить HSB", "Reset HSB"));
    private final JButton saveBtn = new JButton(I18n.pick("Сохранить PNG", "Save PNG"));
    private final JButton saveAsBtn = new JButton(I18n.pick("Сохранить как...", "Save As..."));

    // Spotlight tutorial targets
    private final JPanel textureListPanel;
    private JScrollPane pixelCanvasScroll;
    private final JPanel toolsAndRecolorPanel;

    public TextureStudioTab(Supplier<ModWorkspace> workspaceSupplier, Runnable onTextureSaved) {
        this.workspaceSupplier = workspaceSupplier;
        this.onTextureSaved = onTextureSaved;
        this.workingImage = createBlankImage(16, 16);

        setLayout(new BorderLayout(8, 8));
        setBorder(new EmptyBorder(8, 8, 8, 8));
        setBackground(VsTheme.BG_WINDOW);

        textureListPanel = buildLeftSidebar();
        JPanel centerPanel = buildCenterWorkspace();
        toolsAndRecolorPanel = buildRightPanel();

        JSplitPane innerSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, centerPanel, toolsAndRecolorPanel);
        innerSplit.setResizeWeight(1.0);
        innerSplit.setContinuousLayout(true);

        JSplitPane outerSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, textureListPanel, innerSplit);
        outerSplit.setResizeWeight(0.0);
        outerSplit.setDividerLocation(230);
        outerSplit.setContinuousLayout(true);

        add(outerSplit, BorderLayout.CENTER);

        installKeyBindings();
        updateColorPreview();
        updateUndoButtonState();
        updateHsbControlsState();
        updateStatusBar(-1, -1);
        refreshTextureList();
    }

    /**
     * Loads the given PNG texture file into the pixel-art editor.
     */
    public void openTextureFile(Path pngPath) {
        if (pngPath == null) {
            return;
        }
        Path normalized = pngPath.toAbsolutePath().normalize();
        if (currentFile != null && !currentFile.equals(normalized) && (dirty || hasPendingHsb())) {
            if (!confirmDiscardOrSaveDirty()) {
                selectPathInList(currentFile);
                return;
            }
        }
        if (!Files.isRegularFile(normalized)) {
            statusLabel.setText(I18n.pick("Файл не найден: ", "File not found: ") + normalized.getFileName());
            return;
        }
        try {
            BufferedImage loaded = ImageIO.read(normalized.toFile());
            if (loaded == null) {
                JOptionPane.showMessageDialog(
                        this,
                        I18n.pick("Не удалось прочитать PNG-файл:\n", "Failed to read PNG image:\n") + normalized,
                        I18n.pick("Ошибка текстуры", "Texture Error"),
                        JOptionPane.ERROR_MESSAGE
                );
                return;
            }
            workingImage = toArgbImage(loaded);
            previewImage = null;
            currentFile = normalized;
            dirty = false;
            undoStack.clear();
            resetHsbSlidersSilent();

            // Choose a comfortable default zoom for large textures while keeping pixel art crisp
            int maxDim = Math.max(workingImage.getWidth(), workingImage.getHeight());
            int suggestedZoom = zoom;
            if (maxDim > 128) {
                suggestedZoom = 2;
            } else if (maxDim > 64) {
                suggestedZoom = 4;
            } else if (maxDim > 32 && zoom > 10) {
                suggestedZoom = 8;
            }
            setZoom(suggestedZoom);

            selectPathInList(normalized);
            updateUndoButtonState();
            updateHsbControlsState();
            updateStatusBar(-1, -1);
            pixelCanvas.revalidate();
            pixelCanvas.repaint();
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(
                    this,
                    I18n.pick("Ошибка открытия PNG: ", "Error opening PNG: ") + ex.getMessage(),
                    I18n.pick("Ошибка текстуры", "Texture Error"),
                    JOptionPane.ERROR_MESSAGE
            );
        }
    }

    /**
     * Reloads the list of .png textures from the active ModWorkspace.
     */
    public void refreshTextureList() {
        updatingList = true;
        try {
            textureListModel.clear();
            ModWorkspace ws = workspaceSupplier != null ? workspaceSupplier.get() : null;
            if (ws != null) {
                List<Path> textures = ws.listTextures();
                for (Path p : textures) {
                    textureListModel.addElement(p.toAbsolutePath().normalize());
                }
            }
            if (currentFile != null) {
                selectPathInList(currentFile);
            }
        } finally {
            updatingList = false;
        }
        textureList.repaint();
    }

    /**
     * Returns the current displayed texture image (including live HSB preview if active).
     */
    public BufferedImage getCurrentImage() {
        return previewImage != null ? previewImage : workingImage;
    }

    public JComponent getTextureListComponent() {
        return textureListPanel;
    }

    public JComponent getPixelCanvasComponent() {
        return pixelCanvasScroll;
    }

    public JComponent getToolsAndRecolorComponent() {
        return toolsAndRecolorPanel;
    }

    // -------------------------------------------------------------------------
    // UI Construction
    // -------------------------------------------------------------------------

    private JPanel buildLeftSidebar() {
        JPanel panel = new JPanel(new BorderLayout(6, 6));
        panel.setPreferredSize(new Dimension(230, 480));
        panel.setMinimumSize(new Dimension(180, 200));
        panel.setBackground(VsTheme.BG_PANEL);
        panel.setBorder(BorderFactory.createTitledBorder(
                I18n.pick("Текстуры мода (.png)", "Mod Textures (.png)")));

        textureList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        textureList.setBackground(VsTheme.BG_INPUT);
        textureList.setForeground(VsTheme.TEXT_PRIMARY);
        textureList.setFixedCellHeight(30);
        textureList.setCellRenderer(new TextureListCellRenderer());
        textureList.addListSelectionListener(e -> {
            if (e.getValueIsAdjusting() || updatingList) {
                return;
            }
            Path selected = textureList.getSelectedValue();
            if (selected != null && !selected.equals(currentFile)) {
                openTextureFile(selected);
            }
        });

        JScrollPane listScroll = new JScrollPane(textureList);
        panel.add(listScroll, BorderLayout.CENTER);

        JPanel btnPanel = new JPanel(new GridLayout(3, 1, 4, 4));
        btnPanel.setOpaque(false);

        JButton newBlankBtn = new JButton(I18n.pick("Новая PNG", "New Blank"));
        JButton importBtn = new JButton(I18n.pick("Импорт PNG", "Import PNG"));
        JButton refreshBtn = new JButton(I18n.pick("Обновить", "Refresh"));

        newBlankBtn.addActionListener(e -> showNewBlankDialog());
        importBtn.addActionListener(e -> importPngToWorkspace());
        refreshBtn.addActionListener(e -> {
            thumbCache.clear();
            thumbLoading.clear();
            refreshTextureList();
        });

        btnPanel.add(newBlankBtn);
        btnPanel.add(importBtn);
        btnPanel.add(refreshBtn);
        panel.add(btnPanel, BorderLayout.SOUTH);

        return panel;
    }

    private JPanel buildCenterWorkspace() {
        JPanel panel = new JPanel(new BorderLayout(6, 6));
        panel.setOpaque(false);

        // Top tool & zoom bar
        JPanel toolBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 4));
        toolBar.setBackground(VsTheme.BG_PANEL);
        toolBar.setBorder(new CompoundBorder(
                new LineBorder(VsTheme.BORDER, 1),
                new EmptyBorder(2, 4, 2, 4)
        ));

        ButtonGroup toolGroup = new ButtonGroup();
        toolGroup.add(pencilBtn);
        toolGroup.add(eraserBtn);
        toolGroup.add(eyedropperBtn);
        toolGroup.add(fillBtn);

        pencilBtn.setToolTipText(I18n.pick("Рисовать пиксели (ЛКМ)", "Draw pixels (LMB)"));
        eraserBtn.setToolTipText(I18n.pick("Стирать до прозрачности (0x00000000)", "Erase to transparent (0x00000000)"));
        eyedropperBtn.setToolTipText(I18n.pick("Взять цвет с холста (также ПКМ)", "Pick color from canvas (also RMB)"));
        fillBtn.setToolTipText(I18n.pick("Заливка смежной области (BFS)", "Contiguous flood fill (BFS)"));

        pencilBtn.addActionListener(e -> activeTool = Tool.PENCIL);
        eraserBtn.addActionListener(e -> activeTool = Tool.ERASER);
        eyedropperBtn.addActionListener(e -> activeTool = Tool.EYEDROPPER);
        fillBtn.addActionListener(e -> activeTool = Tool.FLOOD_FILL);

        toolBar.add(pencilBtn);
        toolBar.add(eraserBtn);
        toolBar.add(eyedropperBtn);
        toolBar.add(fillBtn);

        toolBar.add(createToolbarSeparator());
        toolBar.add(new JLabel(I18n.pick("Кисть:", "Brush:")));
        brushSpinner.setPreferredSize(new Dimension(54, 26));
        brushSpinner.addChangeListener(e -> {
            int raw = ((Number) brushSpinner.getValue()).intValue();
            int clamped = clamp(raw, BRUSH_MIN, BRUSH_MAX);
            brushSize = clamped;
            if (raw != clamped) {
                brushSpinner.setValue(clamped);
            }
            pixelCanvas.repaint();
        });
        toolBar.add(brushSpinner);

        gridCheck.setOpaque(false);
        gridCheck.addActionListener(e -> {
            showGrid = gridCheck.isSelected();
            pixelCanvas.repaint();
        });
        toolBar.add(gridCheck);

        toolBar.add(createToolbarSeparator());
        JButton zoomOutBtn = new JButton("-");
        zoomOutBtn.setMargin(new Insets(1, 6, 1, 6));
        zoomOutBtn.addActionListener(e -> setZoom(zoom - 1));

        zoomSlider.setPreferredSize(new Dimension(96, 24));
        zoomSlider.setOpaque(false);
        zoomSlider.addChangeListener(e -> {
            if (updatingZoom) return;
            setZoom(zoomSlider.getValue());
        });

        JButton zoomInBtn = new JButton("+");
        zoomInBtn.setMargin(new Insets(1, 6, 1, 6));
        zoomInBtn.addActionListener(e -> setZoom(zoom + 1));

        zoomLabel.setPreferredSize(new Dimension(32, 22));
        zoomLabel.setHorizontalAlignment(SwingConstants.RIGHT);
        zoomLabel.setForeground(VsTheme.ACCENT_BRIGHT);

        toolBar.add(new JLabel(I18n.pick("Масштаб:", "Zoom:")));
        toolBar.add(zoomOutBtn);
        toolBar.add(zoomSlider);
        toolBar.add(zoomInBtn);
        toolBar.add(zoomLabel);

        toolBar.add(createToolbarSeparator());
        undoBtn.setToolTipText("Ctrl+Z");
        undoBtn.addActionListener(e -> performUndo());
        toolBar.add(undoBtn);

        panel.add(toolBar, BorderLayout.NORTH);

        // Center scrollable pixel canvas
        pixelCanvasScroll = new JScrollPane(pixelCanvas);
        JScrollPane canvasScroll = pixelCanvasScroll;
        canvasScroll.getViewport().setBackground(VsTheme.BG_INPUT);
        canvasScroll.setBorder(new LineBorder(VsTheme.BORDER, 1));
        canvasScroll.getVerticalScrollBar().setUnitIncrement(16);
        canvasScroll.getHorizontalScrollBar().setUnitIncrement(16);
        panel.add(canvasScroll, BorderLayout.CENTER);

        // Bottom: color picker, VS Material Palette, and status line
        JPanel bottomPanel = new JPanel(new BorderLayout(6, 4));
        bottomPanel.setOpaque(false);
        bottomPanel.add(buildPalettePanel(), BorderLayout.CENTER);

        statusLabel.setForeground(VsTheme.TEXT_MUTED);
        statusLabel.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 11));
        statusLabel.setBorder(new EmptyBorder(2, 4, 0, 4));
        bottomPanel.add(statusLabel, BorderLayout.SOUTH);

        panel.add(bottomPanel, BorderLayout.SOUTH);

        return panel;
    }

    private JPanel buildPalettePanel() {
        JPanel panel = new JPanel(new BorderLayout(10, 4));
        panel.setBackground(VsTheme.BG_PANEL);
        panel.setBorder(new CompoundBorder(
                new LineBorder(VsTheme.BORDER, 1),
                new EmptyBorder(6, 8, 6, 8)
        ));

        // Left: current color swatch + hex + JColorChooser button
        JPanel currentColorPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        currentColorPanel.setOpaque(false);

        colorPreviewBox.setPreferredSize(new Dimension(34, 34));
        colorPreviewBox.setBorder(new CompoundBorder(
                new LineBorder(VsTheme.ACCENT_BRIGHT, 1),
                new LineBorder(VsTheme.BG_INPUT, 1)
        ));
        colorPreviewBox.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        colorPreviewBox.setToolTipText(I18n.pick("Нажмите для выбора цвета", "Click to choose color"));
        colorPreviewBox.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                chooseCustomColor();
            }
        });

        JPanel colorMeta = new JPanel(new GridLayout(2, 1, 2, 2));
        colorMeta.setOpaque(false);
        colorHexLabel.setFont(new Font(Font.MONOSPACED, Font.BOLD, 12));
        colorHexLabel.setForeground(VsTheme.TEXT_PRIMARY);
        JButton pickColorBtn = new JButton(I18n.pick("Цвет...", "Pick Color..."));
        pickColorBtn.setMargin(new Insets(1, 8, 1, 8));
        pickColorBtn.addActionListener(e -> chooseCustomColor());
        colorMeta.add(colorHexLabel);
        colorMeta.add(pickColorBtn);

        currentColorPanel.add(colorPreviewBox);
        currentColorPanel.add(colorMeta);
        panel.add(currentColorPanel, BorderLayout.WEST);

        // Right/Center: 16 Vintage Story Material Palette swatches in 2x8 grid
        JPanel paletteWrapper = new JPanel(new BorderLayout(4, 2));
        paletteWrapper.setOpaque(false);
        JLabel palTitle = new JLabel(I18n.pick("Палитра материалов Vintage Story:", "Vintage Story Material Palette:"));
        palTitle.setFont(palTitle.getFont().deriveFont(11f));
        palTitle.setForeground(VsTheme.TEXT_MUTED);
        paletteWrapper.add(palTitle, BorderLayout.NORTH);

        JPanel swatchGrid = new JPanel(new GridLayout(2, 8, 4, 4));
        swatchGrid.setOpaque(false);
        for (MaterialSwatch swatch : VS_PALETTE) {
            JButton btn = new JButton();
            btn.setPreferredSize(new Dimension(26, 20));
            btn.setBackground(swatch.color());
            btn.setOpaque(true);
            btn.setFocusPainted(false);
            btn.setBorder(new LineBorder(VsTheme.BORDER, 1));
            btn.setToolTipText(I18n.pick(swatch.nameRu(), swatch.nameEn()) + "  " + toHex(swatch.color()));
            btn.addActionListener(e -> setCurrentColor(swatch.color()));
            swatchGrid.add(btn);
        }
        paletteWrapper.add(swatchGrid, BorderLayout.CENTER);
        panel.add(paletteWrapper, BorderLayout.CENTER);

        return panel;
    }

    private JPanel buildRightPanel() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setPreferredSize(new Dimension(255, 480));
        panel.setMinimumSize(new Dimension(220, 240));
        panel.setBackground(VsTheme.BG_PANEL);

        // Top: HSB Recolor / Hue-Shift card
        JPanel hsbPanel = new JPanel();
        hsbPanel.setLayout(new BoxLayout(hsbPanel, BoxLayout.Y_AXIS));
        hsbPanel.setBackground(VsTheme.BG_PANEL);
        hsbPanel.setBorder(BorderFactory.createTitledBorder(
                I18n.pick("HSB перекраска / Сдвиг тона", "HSB Recolor / Hue-Shift")));

        configureHsbSlider(hueSlider, 90, 30);
        configureHsbSlider(satSlider, 50, 25);
        configureHsbSlider(briSlider, 50, 25);

        hueSlider.addChangeListener(e -> onHsbSliderChanged());
        satSlider.addChangeListener(e -> onHsbSliderChanged());
        briSlider.addChangeListener(e -> onHsbSliderChanged());

        hsbPanel.add(createSliderRow(I18n.pick("Тон (Hue):", "Hue:"), hueValLabel, hueSlider));
        hsbPanel.add(Box.createVerticalStrut(6));
        hsbPanel.add(createSliderRow(I18n.pick("Насыщенность (Sat):", "Saturation:"), satValLabel, satSlider));
        hsbPanel.add(Box.createVerticalStrut(6));
        hsbPanel.add(createSliderRow(I18n.pick("Яркость (Bri):", "Brightness:"), briValLabel, briSlider));
        hsbPanel.add(Box.createVerticalStrut(10));

        JPanel hsbBtns = new JPanel(new GridLayout(1, 2, 6, 0));
        hsbBtns.setOpaque(false);
        hsbBtns.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
        applyHsbBtn.addActionListener(e -> applyHsbChanges());
        resetHsbBtn.addActionListener(e -> resetHsbChanges());
        hsbBtns.add(applyHsbBtn);
        hsbBtns.add(resetHsbBtn);
        hsbPanel.add(hsbBtns);

        JLabel hsbHint = new JLabel("<html><span style='color:#B5A794;font-size:10px'>"
                + I18n.pick("Предпросмотр в реальном времени. Нажмите «Применить HSB», чтобы закрепить.",
                            "Live non-destructive preview. Click Apply HSB to commit.")
                + "</span></html>");
        hsbHint.setAlignmentX(Component.LEFT_ALIGNMENT);
        hsbHint.setBorder(new EmptyBorder(8, 2, 2, 2));
        hsbPanel.add(hsbHint);

        panel.add(hsbPanel, BorderLayout.NORTH);

        // Bottom: Save actions
        JPanel savePanel = new JPanel(new GridLayout(2, 1, 6, 6));
        savePanel.setBackground(VsTheme.BG_PANEL);
        savePanel.setBorder(BorderFactory.createTitledBorder(
                I18n.pick("Сохранение PNG", "Export / Save PNG")));

        VsTheme.styleAccentButton(saveBtn);
        saveBtn.addActionListener(e -> savePng());
        saveAsBtn.addActionListener(e -> saveAsPng());

        savePanel.add(saveBtn);
        savePanel.add(saveAsBtn);
        panel.add(savePanel, BorderLayout.SOUTH);

        return panel;
    }

    private void configureHsbSlider(JSlider slider, int majorTick, int minorTick) {
        slider.setOpaque(false);
        slider.setMajorTickSpacing(majorTick);
        slider.setMinorTickSpacing(minorTick);
        slider.setPaintTicks(true);
        slider.setAlignmentX(Component.LEFT_ALIGNMENT);
    }

    private JPanel createSliderRow(String title, JLabel valLabel, JSlider slider) {
        JPanel row = new JPanel(new BorderLayout(4, 2));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 64));

        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        JLabel titleLbl = new JLabel(title);
        titleLbl.setForeground(VsTheme.TEXT_PRIMARY);
        valLabel.setForeground(VsTheme.ACCENT_BRIGHT);
        valLabel.setFont(new Font(Font.MONOSPACED, Font.BOLD, 12));
        header.add(titleLbl, BorderLayout.WEST);
        header.add(valLabel, BorderLayout.EAST);

        row.add(header, BorderLayout.NORTH);
        row.add(slider, BorderLayout.CENTER);
        return row;
    }

    private JSeparator createToolbarSeparator() {
        JSeparator sep = new JSeparator(SwingConstants.VERTICAL);
        sep.setPreferredSize(new Dimension(2, 22));
        return sep;
    }

    private void installKeyBindings() {
        InputMap im = getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT);
        ActionMap am = getActionMap();
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_Z, InputEvent.CTRL_DOWN_MASK), "textureStudioUndo");
        am.put("textureStudioUndo", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                performUndo();
            }
        });
    }

    // -------------------------------------------------------------------------
    // Texture File Operations
    // -------------------------------------------------------------------------

    private void showNewBlankDialog() {
        if ((dirty || hasPendingHsb()) && !confirmDiscardOrSaveDirty()) {
            return;
        }
        JComboBox<String> sizeCombo = new JComboBox<>(new String[]{"16 × 16", "32 × 32", "64 × 64"});
        sizeCombo.setSelectedIndex(0);
        JComboBox<String> folderCombo = new JComboBox<>(new String[]{"item", "block"});
        folderCombo.setEditable(true);
        JTextField nameField = new JTextField("new_texture", 18);

        JPanel form = new JPanel(new GridBagLayout());
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(4, 4, 4, 4);
        g.anchor = GridBagConstraints.WEST;
        g.fill = GridBagConstraints.HORIZONTAL;

        g.gridx = 0; g.gridy = 0; g.weightx = 0;
        form.add(new JLabel(I18n.pick("Размер:", "Size:")), g);
        g.gridx = 1; g.weightx = 1;
        form.add(sizeCombo, g);

        g.gridx = 0; g.gridy = 1; g.weightx = 0;
        form.add(new JLabel(I18n.pick("Папка (textures/):", "Subfolder (textures/):")), g);
        g.gridx = 1; g.weightx = 1;
        form.add(folderCombo, g);

        g.gridx = 0; g.gridy = 2; g.weightx = 0;
        form.add(new JLabel(I18n.pick("Имя файла (.png):", "File name (.png):")), g);
        g.gridx = 1; g.weightx = 1;
        form.add(nameField, g);

        int res = JOptionPane.showConfirmDialog(
                this,
                form,
                I18n.pick("Новая пустая PNG-текстура", "New Blank PNG Texture"),
                JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.PLAIN_MESSAGE
        );
        if (res != JOptionPane.OK_OPTION) {
            return;
        }

        int size = switch (sizeCombo.getSelectedIndex()) {
            case 1 -> 32;
            case 2 -> 64;
            default -> 16;
        };

        String folder = folderCombo.getSelectedItem() == null ? "item" : folderCombo.getSelectedItem().toString().trim();
        folder = folder.replace('\\', '/').replace("..", "").replaceAll("/+", "/").replaceAll("^/+|/+$", "");
        if (folder.isEmpty()) {
            folder = "item";
        }

        String rawName = nameField.getText() == null ? "" : nameField.getText().trim();
        rawName = rawName.replaceAll("[^a-zA-Z0-9_\\-.]", "_");
        if (rawName.isEmpty()) {
            rawName = "new_texture";
        }
        if (!rawName.toLowerCase().endsWith(".png")) {
            rawName = rawName + ".png";
        }

        BufferedImage blank = createBlankImage(size, size);
        ModWorkspace ws = workspaceSupplier != null ? workspaceSupplier.get() : null;
        if (ws != null) {
            Path texturesRoot = ws.getTexturesDir().toAbsolutePath().normalize();
            Path target = texturesRoot.resolve(folder).resolve(rawName).toAbsolutePath().normalize();
            if (!target.startsWith(texturesRoot)) {
                JOptionPane.showMessageDialog(
                        this,
                        I18n.pick("Недопустимый путь подпапки — файл должен находиться внутри textures/.",
                                "Invalid subfolder path — file must stay inside textures/."),
                        I18n.pick("Ошибка пути", "Invalid Path"),
                        JOptionPane.ERROR_MESSAGE
                );
                return;
            }
            if (Files.exists(target)) {
                int overwrite = JOptionPane.showConfirmDialog(
                        this,
                        I18n.pick("Файл уже существует. Перезаписать?\n", "File already exists. Overwrite?\n") + target,
                        I18n.pick("Перезапись файла", "Overwrite File"),
                        JOptionPane.YES_NO_OPTION
                );
                if (overwrite != JOptionPane.YES_OPTION) {
                    return;
                }
            }
            try {
                Files.createDirectories(target.getParent());
                ImageIO.write(blank, "png", target.toFile());
                thumbCache.remove(target);
                thumbLoading.remove(target);
                workingImage = blank;
                previewImage = null;
                currentFile = target;
                dirty = false;
                undoStack.clear();
                resetHsbSlidersSilent();
                setZoom(size <= 16 ? 16 : (size <= 32 ? 12 : 8));
                refreshTextureList();
                selectPathInList(target);
                updateUndoButtonState();
                updateHsbControlsState();
                updateStatusBar(-1, -1);
                pixelCanvas.revalidate();
                pixelCanvas.repaint();
                notifyTextureSaved();
            } catch (IOException ex) {
                JOptionPane.showMessageDialog(
                        this,
                        I18n.pick("Не удалось создать PNG: ", "Failed to create PNG: ") + ex.getMessage(),
                        I18n.pick("Ошибка", "Error"),
                        JOptionPane.ERROR_MESSAGE
                );
            }
        } else {
            // No active workspace: create in-memory canvas so user can paint and Save As
            workingImage = blank;
            previewImage = null;
            currentFile = null;
            dirty = true;
            undoStack.clear();
            resetHsbSlidersSilent();
            setZoom(size <= 16 ? 16 : (size <= 32 ? 12 : 8));
            updateUndoButtonState();
            updateHsbControlsState();
            updateStatusBar(-1, -1);
            pixelCanvas.revalidate();
            pixelCanvas.repaint();
        }
    }

    private void importPngToWorkspace() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle(I18n.pick("Импортировать PNG-текстуру", "Import PNG Texture"));
        chooser.setFileFilter(new FileNameExtensionFilter(I18n.pick("Изображения PNG (*.png)", "PNG Images (*.png)"), "png"));
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        Path source = chooser.getSelectedFile().toPath().toAbsolutePath().normalize();
        if (!Files.isRegularFile(source)) {
            return;
        }

        ModWorkspace ws = workspaceSupplier != null ? workspaceSupplier.get() : null;
        if (ws == null) {
            openTextureFile(source);
            return;
        }

        String[] folders = {"item", "block"};
        Object choice = JOptionPane.showInputDialog(
                this,
                I18n.pick("Выберите папку в textures/ мода:", "Select target subfolder under textures/:"),
                I18n.pick("Импорт PNG", "Import PNG"),
                JOptionPane.QUESTION_MESSAGE,
                null,
                folders,
                folders[0]
        );
        if (choice == null) {
            return;
        }
        String subFolder = choice.toString().trim();
        Path destDir = ws.getTexturesDir().resolve(subFolder);
        Path dest = destDir.resolve(source.getFileName().toString()).toAbsolutePath().normalize();

        try {
            Files.createDirectories(destDir);
            if (!source.equals(dest)) {
                Files.copy(source, dest, StandardCopyOption.REPLACE_EXISTING);
            }
            thumbCache.remove(dest);
            thumbLoading.remove(dest);
            refreshTextureList();
            openTextureFile(dest);
            notifyTextureSaved();
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(
                    this,
                    I18n.pick("Ошибка импорта PNG: ", "Failed to import PNG: ") + ex.getMessage(),
                    I18n.pick("Ошибка импорта", "Import Error"),
                    JOptionPane.ERROR_MESSAGE
            );
        }
    }

    private void savePng() {
        if (currentFile == null) {
            saveAsPng();
            return;
        }
        commitPendingHsbIfActive();
        writePngToPath(currentFile);
    }

    private void saveAsPng() {
        commitPendingHsbIfActive();

        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle(I18n.pick("Сохранить PNG как...", "Save PNG As..."));
        chooser.setFileFilter(new FileNameExtensionFilter(I18n.pick("Изображения PNG (*.png)", "PNG Images (*.png)"), "png"));

        ModWorkspace ws = workspaceSupplier != null ? workspaceSupplier.get() : null;
        if (currentFile != null && currentFile.getParent() != null && Files.isDirectory(currentFile.getParent())) {
            chooser.setCurrentDirectory(currentFile.getParent().toFile());
            chooser.setSelectedFile(currentFile.toFile());
        } else if (ws != null) {
            Path itemDir = ws.getTexturesDir().resolve("item");
            Path startDir = Files.isDirectory(itemDir) ? itemDir : ws.getTexturesDir();
            if (Files.isDirectory(startDir)) {
                chooser.setCurrentDirectory(startDir.toFile());
            }
        }

        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        Path chosen = chooser.getSelectedFile().toPath().toAbsolutePath().normalize();
        if (!chosen.getFileName().toString().toLowerCase().endsWith(".png")) {
            chosen = chosen.resolveSibling(chosen.getFileName().toString() + ".png");
        }
        writePngToPath(chosen);
    }

    private void writePngToPath(Path target) {
        try {
            if (target.getParent() != null) {
                Files.createDirectories(target.getParent());
            }
            ImageIO.write(workingImage, "png", target.toFile());
            currentFile = target.toAbsolutePath().normalize();
            dirty = false;
            thumbCache.remove(currentFile);
            thumbLoading.remove(currentFile);
            refreshTextureList();
            selectPathInList(currentFile);
            updateStatusBar(-1, -1);
            notifyTextureSaved();
            statusLabel.setText(I18n.pick("Сохранено: ", "Saved: ") + displayPath(currentFile));
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(
                    this,
                    I18n.pick("Не удалось сохранить PNG: ", "Failed to save PNG: ") + ex.getMessage(),
                    I18n.pick("Ошибка сохранения", "Save Error"),
                    JOptionPane.ERROR_MESSAGE
            );
        }
    }

    private void notifyTextureSaved() {
        if (onTextureSaved != null) {
            onTextureSaved.run();
        }
    }

    // -------------------------------------------------------------------------
    // Drawing, Undo, Flood Fill & HSB Logic
    // -------------------------------------------------------------------------

    private void pushUndoSnapshot() {
        if (workingImage == null) {
            return;
        }
        while (undoStack.size() >= MAX_UNDO) {
            undoStack.removeLast();
        }
        undoStack.addFirst(copyImage(workingImage));
        updateUndoButtonState();
    }

    private void performUndo() {
        if (undoStack.isEmpty()) {
            return;
        }
        resetHsbSlidersSilent();
        previewImage = null;
        workingImage = undoStack.removeFirst();
        dirty = true;
        updateUndoButtonState();
        updateHsbControlsState();
        updateStatusBar(-1, -1);
        pixelCanvas.revalidate();
        pixelCanvas.repaint();
    }

    private void updateUndoButtonState() {
        undoBtn.setEnabled(!undoStack.isEmpty());
        undoBtn.setText(I18n.pick("Отмена", "Undo") + (undoStack.isEmpty() ? "" : " (" + undoStack.size() + ")"));
    }

    private void setZoom(int newZoom) {
        int clamped = clamp(newZoom, ZOOM_MIN, ZOOM_MAX);
        zoom = clamped;
        updatingZoom = true;
        try {
            zoomSlider.setValue(clamped);
            zoomLabel.setText(clamped + "x");
        } finally {
            updatingZoom = false;
        }
        pixelCanvas.revalidate();
        pixelCanvas.repaint();
    }

    private void setCurrentColor(Color c) {
        if (c == null) {
            return;
        }
        currentColor = new Color(c.getRed(), c.getGreen(), c.getBlue(), 255);
        updateColorPreview();
    }

    private void updateColorPreview() {
        colorPreviewBox.setBackground(currentColor);
        colorHexLabel.setText(toHex(currentColor));
    }

    private void chooseCustomColor() {
        Color picked = JColorChooser.showDialog(
                this,
                I18n.pick("Выбор цвета", "Choose Color"),
                currentColor
        );
        if (picked != null) {
            setCurrentColor(picked);
        }
    }

    private boolean hasPendingHsb() {
        return getClampedHue() != 0 || getClampedSat() != 0 || getClampedBri() != 0;
    }

    private int getClampedHue() {
        return clamp(hueSlider.getValue(), HUE_MIN, HUE_MAX);
    }

    private int getClampedSat() {
        return clamp(satSlider.getValue(), SAT_MIN, SAT_MAX);
    }

    private int getClampedBri() {
        return clamp(briSlider.getValue(), BRI_MIN, BRI_MAX);
    }

    private void onHsbSliderChanged() {
        if (updatingHsb) {
            return;
        }
        int h = getClampedHue();
        int s = getClampedSat();
        int b = getClampedBri();
        hueValLabel.setText(h + "°");
        satValLabel.setText(s + "%");
        briValLabel.setText(b + "%");

        if (h == 0 && s == 0 && b == 0) {
            previewImage = null;
        } else {
            previewImage = applyHsbTransform(workingImage, h, s, b);
        }
        updateHsbControlsState();
        pixelCanvas.repaint();
    }

    private void applyHsbChanges() {
        if (!hasPendingHsb()) {
            return;
        }
        pushUndoSnapshot();
        workingImage = previewImage != null
                ? previewImage
                : applyHsbTransform(workingImage, getClampedHue(), getClampedSat(), getClampedBri());
        previewImage = null;
        dirty = true;
        resetHsbSlidersSilent();
        updateHsbControlsState();
        updateStatusBar(-1, -1);
        pixelCanvas.repaint();
    }

    private void resetHsbChanges() {
        resetHsbSlidersSilent();
        previewImage = null;
        updateHsbControlsState();
        pixelCanvas.repaint();
    }

    private void commitPendingHsbIfActive() {
        if (hasPendingHsb()) {
            applyHsbChanges();
        }
    }

    private void resetHsbSlidersSilent() {
        updatingHsb = true;
        try {
            hueSlider.setValue(clamp(0, HUE_MIN, HUE_MAX));
            satSlider.setValue(clamp(0, SAT_MIN, SAT_MAX));
            briSlider.setValue(clamp(0, BRI_MIN, BRI_MAX));
            hueValLabel.setText("0°");
            satValLabel.setText("0%");
            briValLabel.setText("0%");
        } finally {
            updatingHsb = false;
        }
    }

    private void updateHsbControlsState() {
        boolean active = hasPendingHsb();
        applyHsbBtn.setEnabled(active);
        resetHsbBtn.setEnabled(active);
    }

    private static BufferedImage applyHsbTransform(BufferedImage src, int hueDeg, int satDelta, int briDelta) {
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
                int r = (argb >>> 16) & 0xFF;
                int g = (argb >>> 8) & 0xFF;
                int b = argb & 0xFF;
                Color.RGBtoHSB(r, g, b, hsbBuf);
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
                    int r = (argb >>> 16) & 0xFF;
                    int g = (argb >>> 8) & 0xFF;
                    int b = argb & 0xFF;
                    Color.RGBtoHSB(r, g, b, hsbBuf);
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

    private void paintBrushAt(int px, int py, int argb) {
        int w = workingImage.getWidth();
        int h = workingImage.getHeight();
        int size = clamp(brushSize, BRUSH_MIN, BRUSH_MAX);
        int start = -(size - 1) / 2;
        for (int dy = 0; dy < size; dy++) {
            int yy = py + start + dy;
            if (yy < 0 || yy >= h) continue;
            for (int dx = 0; dx < size; dx++) {
                int xx = px + start + dx;
                if (xx < 0 || xx >= w) continue;
                workingImage.setRGB(xx, yy, argb);
            }
        }
        dirty = true;
    }

    private void paintStrokeLine(int x0, int y0, int x1, int y1, int argb) {
        int dx = Math.abs(x1 - x0);
        int dy = Math.abs(y1 - y0);
        int sx = x0 < x1 ? 1 : -1;
        int sy = y0 < y1 ? 1 : -1;
        int err = dx - dy;

        int cx = x0;
        int cy = y0;
        while (true) {
            paintBrushAt(cx, cy, argb);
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

    private void floodFill(int startX, int startY, int fillArgb) {
        int w = workingImage.getWidth();
        int h = workingImage.getHeight();
        if (startX < 0 || startX >= w || startY < 0 || startY >= h) {
            return;
        }
        int targetArgb = workingImage.getRGB(startX, startY);
        if (targetArgb == fillArgb) {
            return;
        }

        pushUndoSnapshot();

        boolean[] visited = new boolean[w * h];
        Deque<Integer> queue = new ArrayDeque<>();
        int startIdx = startY * w + startX;
        visited[startIdx] = true;
        queue.addLast(startIdx);

        while (!queue.isEmpty()) {
            int idx = queue.removeFirst();
            int x = idx % w;
            int y = idx / w;
            workingImage.setRGB(x, y, fillArgb);

            if (x > 0) {
                int n = idx - 1;
                if (!visited[n] && workingImage.getRGB(x - 1, y) == targetArgb) {
                    visited[n] = true;
                    queue.addLast(n);
                }
            }
            if (x + 1 < w) {
                int n = idx + 1;
                if (!visited[n] && workingImage.getRGB(x + 1, y) == targetArgb) {
                    visited[n] = true;
                    queue.addLast(n);
                }
            }
            if (y > 0) {
                int n = idx - w;
                if (!visited[n] && workingImage.getRGB(x, y - 1) == targetArgb) {
                    visited[n] = true;
                    queue.addLast(n);
                }
            }
            if (y + 1 < h) {
                int n = idx + w;
                if (!visited[n] && workingImage.getRGB(x, y + 1) == targetArgb) {
                    visited[n] = true;
                    queue.addLast(n);
                }
            }
        }

        dirty = true;
        updateStatusBar(startX, startY);
        pixelCanvas.repaint();
    }

    private void pickColorAt(int px, int py) {
        BufferedImage img = getCurrentImage();
        if (img == null || px < 0 || px >= img.getWidth() || py < 0 || py >= img.getHeight()) {
            return;
        }
        int argb = img.getRGB(px, py);
        int alpha = (argb >>> 24) & 0xFF;
        if (alpha > 0) {
            setCurrentColor(new Color((argb >>> 16) & 0xFF, (argb >>> 8) & 0xFF, argb & 0xFF));
        }
    }

    private void selectPathInList(Path target) {
        updatingList = true;
        try {
            for (int i = 0; i < textureListModel.size(); i++) {
                if (textureListModel.get(i).equals(target)) {
                    textureList.setSelectedIndex(i);
                    textureList.ensureIndexIsVisible(i);
                    return;
                }
            }
            textureList.clearSelection();
        } finally {
            updatingList = false;
        }
    }

    private void updateStatusBar(int hoverX, int hoverY) {
        String name = currentFile != null
                ? displayPath(currentFile)
                : I18n.pick("(не сохранён)", "(unsaved)");
        if (dirty) {
            name = name + " *";
        }
        String dims = workingImage != null
                ? workingImage.getWidth() + "×" + workingImage.getHeight() + " px"
                : "";
        String coords = "";
        if (workingImage != null
                && hoverX >= 0 && hoverX < workingImage.getWidth()
                && hoverY >= 0 && hoverY < workingImage.getHeight()) {
            int argb = getCurrentImage().getRGB(hoverX, hoverY);
            int a = (argb >>> 24) & 0xFF;
            String pixelHex = a == 0
                    ? I18n.pick("ПРОЗРАЧНЫЙ", "TRANSPARENT")
                    : String.format("#%06X (A:%d)", argb & 0xFFFFFF, a);
            coords = String.format("  |  X:%d Y:%d  %s", hoverX, hoverY, pixelHex);
        }
        statusLabel.setText(name + "  |  " + dims + coords);
    }

    private String displayPath(Path file) {
        ModWorkspace ws = workspaceSupplier != null ? workspaceSupplier.get() : null;
        if (ws != null) {
            return ws.toAssetPath(file, ws.getTexturesDir(), ".png") + ".png";
        }
        return file.getFileName().toString();
    }

    // -------------------------------------------------------------------------
    // Pixel-Art Canvas Component
    // -------------------------------------------------------------------------

    private final class PixelCanvas extends JPanel {
        private int hoverX = -1;
        private int hoverY = -1;
        private int lastDrawX = -1;
        private int lastDrawY = -1;
        private boolean strokeActive = false;

        PixelCanvas() {
            setOpaque(true);
            setBackground(VsTheme.BG_INPUT);
            setCursor(Cursor.getPredefinedCursor(Cursor.CROSSHAIR_CURSOR));

            MouseAdapter mouseHandler = new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    Point p = screenToPixel(e.getPoint());
                    if (p == null) return;

                    // Right-click always works as a quick eyedropper
                    if (SwingUtilities.isRightMouseButton(e)) {
                        pickColorAt(p.x, p.y);
                        updateStatusBar(p.x, p.y);
                        return;
                    }
                    if (!SwingUtilities.isLeftMouseButton(e)) {
                        return;
                    }

                    if (activeTool == Tool.EYEDROPPER) {
                        pickColorAt(p.x, p.y);
                        updateStatusBar(p.x, p.y);
                        return;
                    }

                    // Bake live HSB preview before mutating pixels so edits match what user sees
                    if (hasPendingHsb()) {
                        applyHsbChanges();
                    }

                    if (activeTool == Tool.FLOOD_FILL) {
                        int fillArgb = 0xFF000000 | (currentColor.getRGB() & 0x00FFFFFF);
                        floodFill(p.x, p.y, fillArgb);
                        return;
                    }

                    // Pencil or Eraser stroke start
                    pushUndoSnapshot();
                    strokeActive = true;
                    lastDrawX = p.x;
                    lastDrawY = p.y;
                    int argb = activeTool == Tool.ERASER
                            ? 0x00000000
                            : (0xFF000000 | (currentColor.getRGB() & 0x00FFFFFF));
                    paintBrushAt(p.x, p.y, argb);
                    updateStatusBar(p.x, p.y);
                    repaint();
                }

                @Override
                public void mouseDragged(MouseEvent e) {
                    Point p = screenToPixel(e.getPoint());
                    hoverX = p != null ? p.x : -1;
                    hoverY = p != null ? p.y : -1;

                    if (SwingUtilities.isRightMouseButton(e) && p != null) {
                        pickColorAt(p.x, p.y);
                        updateStatusBar(p.x, p.y);
                        repaint();
                        return;
                    }
                    if (!strokeActive || p == null) {
                        updateStatusBar(hoverX, hoverY);
                        repaint();
                        return;
                    }
                    int argb = activeTool == Tool.ERASER
                            ? 0x00000000
                            : (0xFF000000 | (currentColor.getRGB() & 0x00FFFFFF));
                    paintStrokeLine(lastDrawX, lastDrawY, p.x, p.y, argb);
                    lastDrawX = p.x;
                    lastDrawY = p.y;
                    updateStatusBar(p.x, p.y);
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
                        updateStatusBar(hoverX, hoverY);
                        repaint();
                    }
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    hoverX = -1;
                    hoverY = -1;
                    updateStatusBar(-1, -1);
                    repaint();
                }
            };

            addMouseListener(mouseHandler);
            addMouseMotionListener(mouseHandler);
            addMouseWheelListener(e -> {
                int step = e.getWheelRotation() < 0 ? 1 : -1;
                if (zoom >= 12) {
                    step *= 2;
                }
                setZoom(zoom + step);
                e.consume();
            });
        }

        @Override
        public Dimension getPreferredSize() {
            BufferedImage img = getCurrentImage();
            if (img == null) {
                return new Dimension(256, 256);
            }
            return new Dimension(
                    img.getWidth() * zoom + CANVAS_PADDING * 2,
                    img.getHeight() * zoom + CANVAS_PADDING * 2
            );
        }

        private Point getDrawOrigin(BufferedImage img) {
            int drawW = img.getWidth() * zoom;
            int drawH = img.getHeight() * zoom;
            int ox = Math.max(CANVAS_PADDING, (getWidth() - drawW) / 2);
            int oy = Math.max(CANVAS_PADDING, (getHeight() - drawH) / 2);
            return new Point(ox, oy);
        }

        private Point screenToPixel(Point pt) {
            BufferedImage img = getCurrentImage();
            if (img == null || pt == null) {
                return null;
            }
            Point origin = getDrawOrigin(img);
            int rx = pt.x - origin.x;
            int ry = pt.y - origin.y;
            if (rx < 0 || ry < 0) {
                return null;
            }
            int px = rx / zoom;
            int py = ry / zoom;
            if (px < 0 || px >= img.getWidth() || py < 0 || py >= img.getHeight()) {
                return null;
            }
            return new Point(px, py);
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            BufferedImage img = getCurrentImage();
            if (img == null) {
                return;
            }

            Graphics2D g2 = (Graphics2D) g.create();
            try {
                int imgW = img.getWidth();
                int imgH = img.getHeight();
                int drawW = imgW * zoom;
                int drawH = imgH * zoom;
                Point origin = getDrawOrigin(img);
                int ox = origin.x;
                int oy = origin.y;

                // Checkerboard transparency backdrop clipped cleanly to image bounds
                Shape prevClip = g2.getClip();
                g2.clipRect(ox, oy, drawW, drawH);
                int tile = Math.max(6, zoom >= 12 ? zoom / 2 : 8);
                for (int y = 0; y < drawH; y += tile) {
                    int row = y / tile;
                    for (int x = 0; x < drawW; x += tile) {
                        int col = x / tile;
                        g2.setColor(((row + col) & 1) == 0 ? CHECKER_LIGHT : CHECKER_DARK);
                        g2.fillRect(ox + x, oy + y, tile, tile);
                    }
                }

                // Crisp nearest-neighbor pixel rendering
                g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
                g2.drawImage(img, ox, oy, drawW, drawH, null);

                // Toggleable pixel grid overlay
                if (showGrid && zoom >= 4) {
                    g2.setColor(new Color(255, 255, 255, 36));
                    for (int x = 1; x < imgW; x++) {
                        int gx = ox + x * zoom;
                        g2.drawLine(gx, oy, gx, oy + drawH);
                    }
                    for (int y = 1; y < imgH; y++) {
                        int gy = oy + y * zoom;
                        g2.drawLine(ox, gy, ox + drawW, gy);
                    }
                }

                // Hover cursor footprint
                if (hoverX >= 0 && hoverX < imgW && hoverY >= 0 && hoverY < imgH) {
                    int size = (activeTool == Tool.PENCIL || activeTool == Tool.ERASER)
                            ? clamp(brushSize, BRUSH_MIN, BRUSH_MAX)
                            : 1;
                    int start = -(size - 1) / 2;
                    int hx = ox + (hoverX + start) * zoom;
                    int hy = oy + (hoverY + start) * zoom;
                    int hw = size * zoom;
                    int hh = size * zoom;
                    g2.setColor(VsTheme.ACCENT_BRIGHT);
                    g2.drawRect(hx, hy, hw - 1, hh - 1);
                }

                g2.setClip(prevClip);

                // Crisp outer border around texture frame
                g2.setColor(VsTheme.BORDER);
                g2.drawRect(ox - 1, oy - 1, drawW + 1, drawH + 1);
            } finally {
                g2.dispose();
            }
        }
    }

    private boolean confirmDiscardOrSaveDirty() {
        String fileName = currentFile != null ? currentFile.getFileName().toString() : I18n.pick("текстура", "texture");
        int choice = JOptionPane.showConfirmDialog(
                this,
                I18n.pick("Есть несохранённые изменения в «" + fileName + "». Сохранить перед переключением?",
                        "Unsaved changes in '" + fileName + "'. Save before switching?"),
                I18n.pick("Несохранённые изменения", "Unsaved Changes"),
                JOptionPane.YES_NO_CANCEL_OPTION,
                JOptionPane.WARNING_MESSAGE
        );
        if (choice == JOptionPane.CANCEL_OPTION || choice == JOptionPane.CLOSED_OPTION) {
            return false;
        }
        if (choice == JOptionPane.YES_OPTION) {
            savePng();
            return !dirty && !hasPendingHsb();
        }
        return true;
    }

    // -------------------------------------------------------------------------
    // Left Sidebar Texture List Cell Renderer (Async Thumbnail Loading)
    // -------------------------------------------------------------------------

    private final class TextureListCellRenderer extends DefaultListCellRenderer {
        @Override
        public Component getListCellRendererComponent(
                JList<?> list,
                Object value,
                int index,
                boolean isSelected,
                boolean cellHasFocus
        ) {
            JLabel lbl = (JLabel) super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
            if (value instanceof Path p) {
                lbl.setText(displayPath(p));
                lbl.setIcon(getThumbnailAsync(p));
                lbl.setIconTextGap(8);
                lbl.setBorder(new EmptyBorder(2, 6, 2, 6));
                lbl.setToolTipText(p.toString());
            }
            return lbl;
        }

        private ImageIcon getThumbnailAsync(Path path) {
            ImageIcon cached = thumbCache.get(path);
            if (cached != null) {
                return cached;
            }
            if (thumbLoading.add(path)) {
                THUMB_EXECUTOR.submit(() -> {
                    ImageIcon rendered = renderThumbnailOffEdt(path);
                    thumbCache.put(path, rendered != null ? rendered : PLACEHOLDER_THUMB);
                    thumbLoading.remove(path);
                    SwingUtilities.invokeLater(textureList::repaint);
                });
            }
            return PLACEHOLDER_THUMB;
        }
    }

    private static ImageIcon renderThumbnailOffEdt(Path path) {
        try {
            BufferedImage src = ImageIO.read(path.toFile());
            if (src == null) {
                return null;
            }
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

    private static ImageIcon createPlaceholderThumb() {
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

    private static void drawThumbChecker(Graphics2D g2) {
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

    // -------------------------------------------------------------------------
    // Utility Helpers
    // -------------------------------------------------------------------------

    private static BufferedImage createBlankImage(int width, int height) {
        return new BufferedImage(Math.max(1, width), Math.max(1, height), BufferedImage.TYPE_INT_ARGB);
    }

    private static BufferedImage toArgbImage(BufferedImage src) {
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

    private static BufferedImage copyImage(BufferedImage src) {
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

    private static int[] tryDirectIntBuffer(BufferedImage img, int w, int h) {
        if (img.getType() != BufferedImage.TYPE_INT_ARGB) {
            return null;
        }
        if (img.getRaster().getDataBuffer() instanceof DataBufferInt dbi
                && dbi.getOffset() == 0
                && dbi.getData().length >= w * h) {
            return dbi.getData();
        }
        return null;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static float clamp01(float value) {
        return Math.max(0.0f, Math.min(1.0f, value));
    }

    private static String toHex(Color c) {
        return String.format("#%02X%02X%02X", c.getRed(), c.getGreen(), c.getBlue());
    }
}
