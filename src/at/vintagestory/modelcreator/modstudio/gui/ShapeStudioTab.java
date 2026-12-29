package at.vintagestory.modelcreator.modstudio.gui;

import at.vintagestory.modelcreator.modstudio.I18n;
import at.vintagestory.modelcreator.modstudio.project.ModWorkspace;
import at.vintagestory.modelcreator.modstudio.shapes.ShapeAnimationDocument;
import at.vintagestory.modelcreator.modstudio.shapes.ShapeAnimationDocument.AnimationDef;
import at.vintagestory.modelcreator.modstudio.shapes.ShapeAnimationDocument.KeyframeDef;
import at.vintagestory.modelcreator.modstudio.shapes.ShapeAnimationDocument.KeyframeElementTransform;
import at.vintagestory.modelcreator.modstudio.shapes.SpriteToShapeExtruder;
import at.vintagestory.modelcreator.modstudio.shapes.SpriteToShapeExtruder.ExtrudeResult;
import at.vintagestory.modelcreator.modstudio.shapes.SpriteToShapeExtruder.VoxelRect;

import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Combined 3D Shape Studio tab for VS Mod Studio with two sub-tabs:
 * <ol>
 *   <li>2D -&gt; 3D Sprite Extruder (PNG -&gt; Vintage Story shape.json with 2D greedy meshing)</li>
 *   <li>3D Keyframe Animation Editor (lossless animations &amp; keyframes editor for shape.json)</li>
 * </ol>
 */
public class ShapeStudioTab extends JPanel {

    private Supplier<ModWorkspace> workspaceSupplier;
    private Runnable onWorkspaceChanged;
    private Consumer<Path> onOpenIn3D;

    private final JTabbedPane subTabs = new JTabbedPane();

    // Spotlight tutorial targets
    private JComponent extruderPreviewComponent;
    private JComponent extruderControlsComponent;
    private JComponent animationsListComponent;
    private JComponent keyframeEditorComponent;

    // ===== Sub-tab 0: 2D -> 3D Sprite Extruder =====
    private boolean updatingExtruder = false;
    private Path currentPngPath;
    private BufferedImage currentPngImage;
    private ExtrudeResult lastExtrudeResult;
    private Path lastSavedExtrudedShape;

    private final DefaultComboBoxModel<PathItem> textureComboModel = new DefaultComboBoxModel<>();
    private final JComboBox<PathItem> textureCombo = new JComboBox<>(textureComboModel);
    private final SpritePreviewPanel spritePreviewPanel = new SpritePreviewPanel();
    private final JLabel extruderStatsLabel = new JLabel(" ");
    private final JSlider alphaSlider = new JSlider(1, 255, 128);
    private final JSpinner alphaSpinner = new JSpinner(new SpinnerNumberModel(128, 1, 255, 1));
    private final JSpinner thicknessSpinner = createDoubleSpinner(1.0, 0.25, 8.0, 0.25);
    private final JSpinner targetSizeSpinner = createDoubleSpinner(16.0, 4.0, 32.0, 1.0);
    private final JCheckBox greedyCheck = new JCheckBox(
            I18n.pick("Greedy Meshing (объединять пиксели)", "Greedy Meshing (merge pixels)"), true);
    private final JCheckBox centerCheck = new JCheckBox(
            I18n.pick("Центрировать (8, 0, 8)", "Center on origin (8, 0, 8)"), true);
    private final JCheckBox showOverlayCheck = new JCheckBox(
            I18n.pick("Показать сетку кубов", "Show mesh overlay"), true);
    private final JTextField textureCodeField = new JTextField("sprite", 14);
    private final JTextField texturePathField = new JTextField("item/sprite", 22);
    private final JTextField outputShapeField = new JTextField("item/extruded_sprite", 22);
    private final JTextArea extruderJsonArea = createJsonArea();

    // ===== Sub-tab 1: 3D Animations & Keyframes =====
    private boolean updatingAnimUi = false;
    private ShapeAnimationDocument animDoc = ShapeAnimationDocument.createEmpty();

    private final DefaultComboBoxModel<PathItem> shapeComboModel = new DefaultComboBoxModel<>();
    private final JComboBox<PathItem> shapeCombo = new JComboBox<>(shapeComboModel);
    private final JLabel animFileLabel = new JLabel();
    private final JLabel missingElemWarnLabel = new JLabel();

    private final DefaultListModel<AnimationDef> animListModel = new DefaultListModel<>();
    private final JList<AnimationDef> animList = new JList<>(animListModel);
    private final JTextField animNameField = new JTextField(16);
    private final JTextField animCodeField = new JTextField(16);
    private final JSpinner animFramesSpinner = new JSpinner(new SpinnerNumberModel(30, 1, 9999, 1));
    private final JComboBox<String> animStoppedCombo = new JComboBox<>(ShapeAnimationDocument.ACTIVITY_STOPPED_MODES);
    private final JComboBox<String> animEndCombo = new JComboBox<>(ShapeAnimationDocument.ANIMATION_END_MODES);

    private final DefaultListModel<KeyframeDef> keyframeListModel = new DefaultListModel<>();
    private final JList<KeyframeDef> keyframeList = new JList<>(keyframeListModel);
    private final JSpinner newFrameSpinner = new JSpinner(new SpinnerNumberModel(0, 0, 9999, 1));

    private final DefaultTableModel kfElementsTableModel = new DefaultTableModel(
            new Object[]{
                    I18n.pick("Элемент", "Element"),
                    I18n.pick("Смещение (X,Y,Z)", "Offset (X,Y,Z)"),
                    I18n.pick("Поворот (X,Y,Z)", "Rotation (X,Y,Z)"),
                    I18n.pick("Масштаб (X,Y,Z)", "Stretch (X,Y,Z)")
            }, 0
    ) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final JTable kfElementsTable = new JTable(kfElementsTableModel);

    private final DefaultComboBoxModel<String> elementPickerModel = new DefaultComboBoxModel<>();
    private final JComboBox<String> elementPickerCombo = new JComboBox<>(elementPickerModel);
    private final JCheckBox posEnabledCheck = new JCheckBox("Position", false);
    private final JSpinner offXSpinner = createDoubleSpinner(0.0, -512.0, 512.0, 0.25);
    private final JSpinner offYSpinner = createDoubleSpinner(0.0, -512.0, 512.0, 0.25);
    private final JSpinner offZSpinner = createDoubleSpinner(0.0, -512.0, 512.0, 0.25);

    private final JCheckBox rotEnabledCheck = new JCheckBox("Rotation", true);
    private final JSpinner rotXSpinner = createDoubleSpinner(0.0, -3600.0, 3600.0, 5.0);
    private final JSpinner rotYSpinner = createDoubleSpinner(0.0, -3600.0, 3600.0, 5.0);
    private final JSpinner rotZSpinner = createDoubleSpinner(0.0, -3600.0, 3600.0, 5.0);

    private final JCheckBox stretchEnabledCheck = new JCheckBox("Stretch", false);
    private final JSpinner strXSpinner = createDoubleSpinner(1.0, 0.01, 64.0, 0.1);
    private final JSpinner strYSpinner = createDoubleSpinner(1.0, 0.01, 64.0, 0.1);
    private final JSpinner strZSpinner = createDoubleSpinner(1.0, 0.01, 64.0, 0.1);

    private final JCheckBox shortXCheck = new JCheckBox("ShortestRot X", false);
    private final JCheckBox shortYCheck = new JCheckBox("ShortestRot Y", false);
    private final JCheckBox shortZCheck = new JCheckBox("ShortestRot Z", false);

    private final JTextArea animJsonArea = createJsonArea();

    public ShapeStudioTab() {
        this(null, null);
    }

    public ShapeStudioTab(Supplier<ModWorkspace> workspaceSupplier, Runnable onWorkspaceChanged) {
        this.workspaceSupplier = workspaceSupplier;
        this.onWorkspaceChanged = onWorkspaceChanged;

        setLayout(new BorderLayout(6, 6));
        setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));

        subTabs.addTab(
                I18n.pick("2D → 3D Экструдер (PNG → Shape)", "2D → 3D Extruder (PNG → Shape)"),
                buildExtruderSubTab()
        );
        subTabs.addTab(
                I18n.pick("3D Анимации (Keyframes)", "3D Animations (Keyframes)"),
                buildAnimationsSubTab()
        );

        add(subTabs, BorderLayout.CENTER);

        wireExtruderEvents();
        wireAnimationEvents();

        refreshFromWorkspace();
        syncAnimationDocumentToUi();
    }

    // ===== Public API =====

    public void setWorkspace(ModWorkspace workspace) {
        this.workspaceSupplier = () -> workspace;
        refreshFromWorkspace();
    }

    public void refreshFromWorkspace() {
        ModWorkspace ws = getWorkspace();

        updatingExtruder = true;
        try {
            Path prevTex = currentPngPath;
            textureComboModel.removeAllElements();
            if (ws != null) {
                for (Path p : ws.listTextures()) {
                    String label = ws.toAssetPath(p, ws.getTexturesDir(), ".png");
                    textureComboModel.addElement(new PathItem(p, label));
                }
            }
            if (prevTex != null) {
                selectPathItem(textureComboModel, textureCombo, prevTex);
            } else if (textureComboModel.getSize() > 0) {
                textureCombo.setSelectedIndex(0);
            }
        } finally {
            updatingExtruder = false;
        }

        if (currentPngImage == null && textureCombo.getSelectedItem() instanceof PathItem item) {
            loadPngIntoExtruder(item.path());
        }

        updatingAnimUi = true;
        try {
            Path prevShape = animDoc != null ? animDoc.getSourcePath() : null;
            shapeComboModel.removeAllElements();
            if (ws != null) {
                for (Path p : ws.listShapes()) {
                    String label = ws.toAssetPath(p, ws.getShapesDir(), ".json");
                    shapeComboModel.addElement(new PathItem(p, label));
                }
            }
            if (prevShape != null) {
                selectPathItem(shapeComboModel, shapeCombo, prevShape);
            }
        } finally {
            updatingAnimUi = false;
        }
    }

    public void openFile(Path file) {
        if (file == null) {
            return;
        }
        String lower = file.getFileName().toString().toLowerCase(Locale.ROOT);
        if (lower.endsWith(".png")) {
            loadPngIntoExtruder(file);
            selectSubTab(0);
            return;
        }
        loadShapeIntoAnimator(file);
        selectSubTab(1);
    }

    public void setOnOpenIn3D(Consumer<Path> onOpenIn3D) {
        this.onOpenIn3D = onOpenIn3D;
    }

    public void setOnWorkspaceChanged(Runnable onWorkspaceChanged) {
        this.onWorkspaceChanged = onWorkspaceChanged;
    }

    public void selectSubTab(int index) {
        if (index >= 0 && index < subTabs.getTabCount()) {
            subTabs.setSelectedIndex(index);
        }
    }

    public JTabbedPane getSubTabs() {
        return subTabs;
    }

    public JComponent getExtruderPreviewComponent() {
        return extruderPreviewComponent;
    }

    public JComponent getExtruderControlsComponent() {
        return extruderControlsComponent;
    }

    public JComponent getAnimationsListComponent() {
        return animationsListComponent;
    }

    public JComponent getKeyframeEditorComponent() {
        return keyframeEditorComponent;
    }

    // ===== Sub-tab 0: 2D -> 3D Extruder UI =====

    private JPanel buildExtruderSubTab() {
        JPanel root = new JPanel(new BorderLayout(8, 8));
        root.setBorder(new EmptyBorder(6, 6, 6, 6));

        // Top source selector bar
        JPanel topBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        topBar.add(new JLabel(I18n.pick("Текстура мода (PNG):", "Mod Texture (PNG):")));
        textureCombo.setPreferredSize(new Dimension(260, 28));
        topBar.add(textureCombo);

        JButton refreshTexBtn = new JButton(I18n.pick("Обновить", "Refresh"));
        refreshTexBtn.addActionListener(e -> refreshFromWorkspace());
        topBar.add(refreshTexBtn);

        JButton browsePngBtn = new JButton(I18n.pick("Выбрать PNG с диска...", "Browse PNG..."));
        browsePngBtn.addActionListener(e -> chooseExternalPng());
        topBar.add(browsePngBtn);

        JButton saveShapeBtn = new JButton(I18n.pick("Сохранить Shape (.json)", "Save Shape (.json)"));
        VsTheme.styleAccentButton(saveShapeBtn);
        saveShapeBtn.addActionListener(e -> saveExtrudedShape(true));
        topBar.add(saveShapeBtn);

        JButton open3DBtn = new JButton(I18n.pick("Открыть в 3D редакторе", "Open in 3D Editor"));
        open3DBtn.addActionListener(e -> openExtrudedIn3D());
        topBar.add(open3DBtn);

        JButton toAnimBtn = new JButton(I18n.pick("Перейти к анимациям →", "Send to Animations →"));
        toAnimBtn.addActionListener(e -> sendExtrudedToAnimations());
        topBar.add(toAnimBtn);

        root.add(topBar, BorderLayout.NORTH);

        // Left: Preview + Stats
        JPanel previewWrapper = new JPanel(new BorderLayout(6, 6));
        previewWrapper.setBorder(BorderFactory.createTitledBorder(
                I18n.pick("Предпросмотр PNG и сетки Greedy Meshing", "PNG & Greedy Meshing Preview")
        ));
        spritePreviewPanel.setPreferredSize(new Dimension(340, 340));
        previewWrapper.add(spritePreviewPanel, BorderLayout.CENTER);

        extruderStatsLabel.setForeground(VsTheme.ACCENT_BRIGHT);
        extruderStatsLabel.setBorder(new EmptyBorder(4, 6, 4, 6));
        previewWrapper.add(extruderStatsLabel, BorderLayout.SOUTH);
        this.extruderPreviewComponent = previewWrapper;

        // Center: Settings Form
        JPanel controlsPanel = new JPanel(new GridBagLayout());
        controlsPanel.setBorder(BorderFactory.createTitledBorder(
                I18n.pick("Настройки 3D экструзии", "3D Extrusion Settings")
        ));
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(4, 6, 4, 6);
        g.fill = GridBagConstraints.HORIZONTAL;
        g.anchor = GridBagConstraints.WEST;

        JPanel alphaRow = new JPanel(new BorderLayout(6, 0));
        alphaRow.setOpaque(false);
        alphaSlider.setPreferredSize(new Dimension(140, 24));
        alphaRow.add(alphaSlider, BorderLayout.CENTER);
        alphaRow.add(alphaSpinner, BorderLayout.EAST);

        int row = 0;
        addFormRow(controlsPanel, g, row++, I18n.pick("Порог альфы (1..255):", "Alpha threshold (1..255):"), alphaRow);
        addFormRow(controlsPanel, g, row++, I18n.pick("Толщина Z (воксели):", "Z thickness (voxels):"), thicknessSpinner);
        addFormRow(controlsPanel, g, row++, I18n.pick("Целевой размер (воксели):", "Target size (voxels):"), targetSizeSpinner);

        g.gridx = 0;
        g.gridy = row++;
        g.gridwidth = 2;
        controlsPanel.add(greedyCheck, g);

        g.gridy = row++;
        controlsPanel.add(centerCheck, g);

        g.gridy = row++;
        controlsPanel.add(showOverlayCheck, g);
        g.gridwidth = 1;

        addFormRow(controlsPanel, g, row++, I18n.pick("Код текстуры:", "Texture code:"), textureCodeField);
        addFormRow(controlsPanel, g, row++, I18n.pick("Путь текстуры (VS):", "Texture path (VS):"), texturePathField);
        addFormRow(controlsPanel, g, row++, I18n.pick("Выходной shape:", "Output shape path:"), outputShapeField);

        g.gridx = 0;
        g.gridy = row;
        g.gridwidth = 2;
        g.weighty = 1.0;
        g.fill = GridBagConstraints.BOTH;
        JLabel hintLabel = new JLabel("<html><span style='color:#B5A794'>"
                + I18n.pick(
                "Путь сохраняется в assets/&lt;modid&gt;/shapes/&lt;выходной shape&gt;.json. "
                        + "Greedy meshing объединяет смежные непрозрачные пиксели в минимальное число кубов.",
                "Saved under assets/&lt;modid&gt;/shapes/&lt;output shape&gt;.json. "
                        + "Greedy meshing merges adjacent opaque pixels into minimal cuboids.")
                + "</span></html>");
        controlsPanel.add(hintLabel, g);

        JScrollPane controlsScroll = new JScrollPane(controlsPanel);
        controlsScroll.setBorder(null);
        this.extruderControlsComponent = controlsPanel;

        // Right: Live JSON
        JPanel jsonPanel = new JPanel(new BorderLayout());
        jsonPanel.setBorder(BorderFactory.createTitledBorder(
                I18n.pick("Генерируемый shape.json (живой)", "Generated shape.json (live)")
        ));
        jsonPanel.add(new JScrollPane(extruderJsonArea), BorderLayout.CENTER);

        JSplitPane leftCenter = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, previewWrapper, controlsScroll);
        leftCenter.setResizeWeight(0.5);
        leftCenter.setContinuousLayout(true);

        JSplitPane mainSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, leftCenter, jsonPanel);
        mainSplit.setResizeWeight(0.65);
        mainSplit.setContinuousLayout(true);

        root.add(mainSplit, BorderLayout.CENTER);
        return root;
    }

    private void wireExtruderEvents() {
        textureCombo.addActionListener(e -> {
            if (updatingExtruder) return;
            if (textureCombo.getSelectedItem() instanceof PathItem item) {
                loadPngIntoExtruder(item.path());
            }
        });

        alphaSlider.addChangeListener(e -> {
            if (updatingExtruder) return;
            updatingExtruder = true;
            try {
                alphaSpinner.setValue(alphaSlider.getValue());
            } finally {
                updatingExtruder = false;
            }
            recomputeExtrusion();
        });

        alphaSpinner.addChangeListener(e -> {
            if (updatingExtruder) return;
            updatingExtruder = true;
            try {
                alphaSlider.setValue(((Number) alphaSpinner.getValue()).intValue());
            } finally {
                updatingExtruder = false;
            }
            recomputeExtrusion();
        });

        thicknessSpinner.addChangeListener(e -> {
            if (!updatingExtruder) recomputeExtrusion();
        });
        targetSizeSpinner.addChangeListener(e -> {
            if (!updatingExtruder) recomputeExtrusion();
        });
        greedyCheck.addActionListener(e -> {
            if (!updatingExtruder) recomputeExtrusion();
        });
        centerCheck.addActionListener(e -> {
            if (!updatingExtruder) recomputeExtrusion();
        });
        showOverlayCheck.addActionListener(e -> {
            spritePreviewPanel.setShowMeshOverlay(showOverlayCheck.isSelected());
        });

        textureCodeField.getDocument().addDocumentListener(SimpleDocListener.of(() -> {
            if (!updatingExtruder) recomputeExtrusion();
        }));
        texturePathField.getDocument().addDocumentListener(SimpleDocListener.of(() -> {
            if (!updatingExtruder) recomputeExtrusion();
        }));
    }

    private void chooseExternalPng() {
        ModWorkspace ws = getWorkspace();
        File startDir = (ws != null && Files.isDirectory(ws.getTexturesDir()))
                ? ws.getTexturesDir().toFile()
                : new File(".");
        JFileChooser fc = new JFileChooser(startDir);
        fc.setDialogTitle(I18n.pick("Выберите PNG спрайт", "Select PNG Sprite"));
        fc.setFileFilter(new FileNameExtensionFilter("PNG Images (*.png)", "png"));
        if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            loadPngIntoExtruder(fc.getSelectedFile().toPath());
        }
    }

    private void loadPngIntoExtruder(Path pngPath) {
        if (pngPath == null || !Files.isRegularFile(pngPath)) {
            return;
        }
        try {
            BufferedImage img = ImageIO.read(pngPath.toFile());
            if (img == null) {
                JOptionPane.showMessageDialog(this,
                        I18n.pick("Не удалось прочитать PNG файл.", "Failed to decode PNG image."),
                        "Error", JOptionPane.ERROR_MESSAGE);
                return;
            }
            currentPngPath = pngPath;
            currentPngImage = img;
            lastSavedExtrudedShape = null;

            updatingExtruder = true;
            try {
                ModWorkspace ws = getWorkspace();
                String texAssetPath;
                if (ws != null && pngPath.toAbsolutePath().normalize().startsWith(ws.getTexturesDir().toAbsolutePath().normalize())) {
                    texAssetPath = ws.toAssetPath(pngPath, ws.getTexturesDir(), ".png");
                } else {
                    String stem = stripExtension(pngPath.getFileName().toString(), ".png");
                    texAssetPath = "item/" + stem;
                }
                texturePathField.setText(texAssetPath);
                outputShapeField.setText(texAssetPath);
                selectPathItem(textureComboModel, textureCombo, pngPath);
            } finally {
                updatingExtruder = false;
            }

            recomputeExtrusion();
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(this,
                    I18n.pick("Ошибка чтения PNG: ", "Error reading PNG: ") + ex.getMessage(),
                    "Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void recomputeExtrusion() {
        if (currentPngImage == null) {
            lastExtrudeResult = null;
            spritePreviewPanel.setData(null, List.of());
            extruderStatsLabel.setText(I18n.pick("Выберите PNG спрайт для экструзии.", "Select a PNG sprite to extrude."));
            extruderJsonArea.setText("");
            return;
        }
        SpriteToShapeExtruder.Options opt = new SpriteToShapeExtruder.Options()
                .setAlphaThreshold(((Number) alphaSpinner.getValue()).intValue())
                .setThickness(((Number) thicknessSpinner.getValue()).doubleValue())
                .setTargetSize(((Number) targetSizeSpinner.getValue()).doubleValue())
                .setGreedyMeshing(greedyCheck.isSelected())
                .setCenterOnOrigin(centerCheck.isSelected())
                .setTextureCode(textureCodeField.getText())
                .setTexturePath(texturePathField.getText());

        lastExtrudeResult = SpriteToShapeExtruder.extrude(currentPngImage, opt);
        spritePreviewPanel.setShowMeshOverlay(showOverlayCheck.isSelected());
        spritePreviewPanel.setData(currentPngImage, lastExtrudeResult.getRects());

        String stats = String.format(Locale.ROOT,
                I18n.pick("Размер: %dx%d | Непрозрачных пикселей: %d | Элементов (кубов): %d | Сжатие: %.1f%%",
                        "Size: %dx%d | Opaque pixels: %d | Elements (cubes): %d | Compression: %.1f%%"),
                lastExtrudeResult.getImageWidth(),
                lastExtrudeResult.getImageHeight(),
                lastExtrudeResult.getSolidPixelCount(),
                lastExtrudeResult.getElementCount(),
                lastExtrudeResult.getCompressionPercent());
        extruderStatsLabel.setText(stats);

        extruderJsonArea.setText(lastExtrudeResult.toJsonString());
        extruderJsonArea.setCaretPosition(0);
    }

    private Path saveExtrudedShape(boolean showConfirmation) {
        if (lastExtrudeResult == null) {
            JOptionPane.showMessageDialog(this,
                    I18n.pick("Сначала выберите PNG спрайт.", "Please select a PNG sprite first."),
                    I18n.pick("Экструдер", "Extruder"),
                    JOptionPane.INFORMATION_MESSAGE);
            return null;
        }
        Path target = resolveExtruderSaveTarget();
        if (target == null) {
            return null;
        }
        try {
            lastExtrudeResult.saveTo(target);
            lastSavedExtrudedShape = target;
            if (onWorkspaceChanged != null) {
                onWorkspaceChanged.run();
            }
            refreshFromWorkspace();
            if (showConfirmation) {
                JOptionPane.showMessageDialog(this,
                        I18n.pick("Shape сохранён:\n", "Shape saved:\n") + target,
                        I18n.pick("Готово", "Saved"),
                        JOptionPane.INFORMATION_MESSAGE);
            }
            return target;
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(this,
                    I18n.pick("Ошибка сохранения shape.json: ", "Failed to save shape.json: ") + ex.getMessage(),
                    "Error", JOptionPane.ERROR_MESSAGE);
            return null;
        }
    }

    private Path resolveExtruderSaveTarget() {
        ModWorkspace ws = getWorkspace();
        if (ws != null) {
            String rel = outputShapeField.getText().trim().replace('\\', '/');
            if (rel.isBlank()) {
                rel = "item/extruded_sprite";
            }
            while (rel.startsWith("/")) {
                rel = rel.substring(1);
            }
            if (!rel.toLowerCase(Locale.ROOT).endsWith(".json")) {
                rel = rel + ".json";
            }
            Path base = ws.getShapesDir().toAbsolutePath().normalize();
            Path resolved = base.resolve(rel).toAbsolutePath().normalize();
            if (rel.contains("..") || !resolved.startsWith(base)) {
                JOptionPane.showMessageDialog(this,
                        I18n.pick("Путь выходит за пределы папки shapes/.", "Output path escapes the shapes/ directory."),
                        I18n.pick("Ошибка", "Error"),
                        JOptionPane.ERROR_MESSAGE);
                return null;
            }
            return resolved;
        }

        JFileChooser fc = new JFileChooser();
        fc.setDialogTitle(I18n.pick("Сохранить shape.json", "Save shape.json"));
        fc.setFileFilter(new FileNameExtensionFilter("Vintage Story Shape (*.json)", "json"));
        String defaultName = stripExtension(outputShapeField.getText().trim(), ".json");
        if (defaultName.contains("/")) {
            defaultName = defaultName.substring(defaultName.lastIndexOf('/') + 1);
        }
        if (defaultName.isBlank()) {
            defaultName = "extruded_sprite";
        }
        fc.setSelectedFile(new File(defaultName + ".json"));
        if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) {
            return null;
        }
        File f = fc.getSelectedFile();
        if (!f.getName().toLowerCase(Locale.ROOT).endsWith(".json")) {
            f = new File(f.getParentFile(), f.getName() + ".json");
        }
        return f.toPath();
    }

    private void openExtrudedIn3D() {
        if (lastExtrudeResult == null) {
            JOptionPane.showMessageDialog(this,
                    I18n.pick("Сначала выберите PNG спрайт.", "Please select a PNG sprite first."),
                    I18n.pick("Экструдер", "Extruder"),
                    JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        Path saved = saveExtrudedShape(false);
        if (saved != null && onOpenIn3D != null) {
            onOpenIn3D.accept(saved);
        }
    }

    private void sendExtrudedToAnimations() {
        if (lastExtrudeResult == null) {
            JOptionPane.showMessageDialog(this,
                    I18n.pick("Сначала выберите PNG спрайт.", "Please select a PNG sprite first."),
                    I18n.pick("Экструдер", "Extruder"),
                    JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        animDoc = ShapeAnimationDocument.fromJsonObject(lastExtrudeResult.getShapeJson());
        if (lastSavedExtrudedShape != null) {
            animDoc.setSourcePath(lastSavedExtrudedShape);
        }
        syncAnimationDocumentToUi();
        selectSubTab(1);
    }

    // ===== Sub-tab 1: 3D Animations & Keyframes UI =====

    private JPanel buildAnimationsSubTab() {
        JPanel root = new JPanel(new BorderLayout(8, 8));
        root.setBorder(new EmptyBorder(6, 6, 6, 6));

        // Top toolbar
        JPanel topBar = new JPanel(new BorderLayout(6, 4));
        JPanel topLeft = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        topLeft.add(new JLabel(I18n.pick("Модель (shape.json):", "Shape (shape.json):")));
        shapeCombo.setPreferredSize(new Dimension(250, 28));
        topLeft.add(shapeCombo);

        JButton openFileBtn = new JButton(I18n.pick("Открыть файл...", "Open File..."));
        openFileBtn.addActionListener(e -> chooseShapeFileToOpen());
        topLeft.add(openFileBtn);

        JButton newEmptyBtn = new JButton(I18n.pick("Новый пустой", "New Empty"));
        newEmptyBtn.addActionListener(e -> {
            animDoc = ShapeAnimationDocument.createEmpty();
            syncAnimationDocumentToUi();
        });
        topLeft.add(newEmptyBtn);

        JButton saveAnimBtn = new JButton(I18n.pick("Сохранить Shape", "Save Shape"));
        VsTheme.styleAccentButton(saveAnimBtn);
        saveAnimBtn.addActionListener(e -> saveAnimationShape(true));
        topLeft.add(saveAnimBtn);

        JButton open3DBtn = new JButton(I18n.pick("Открыть в 3D редакторе", "Open in 3D Editor"));
        open3DBtn.addActionListener(e -> openAnimatedShapeIn3D());
        topLeft.add(open3DBtn);

        topBar.add(topLeft, BorderLayout.CENTER);

        JPanel statusStrip = new JPanel(new BorderLayout(8, 2));
        animFileLabel.setForeground(VsTheme.TEXT_MUTED);
        animFileLabel.setBorder(new EmptyBorder(0, 6, 2, 6));
        missingElemWarnLabel.setForeground(new Color(0xFF, 0xA8, 0x4C));
        missingElemWarnLabel.setBorder(new EmptyBorder(0, 6, 2, 6));
        statusStrip.add(animFileLabel, BorderLayout.WEST);
        statusStrip.add(missingElemWarnLabel, BorderLayout.EAST);
        topBar.add(statusStrip, BorderLayout.SOUTH);

        root.add(topBar, BorderLayout.NORTH);

        // Left: Animations list + presets + properties
        JPanel leftPanel = new JPanel(new BorderLayout(6, 6));
        leftPanel.setBorder(BorderFactory.createTitledBorder(
                I18n.pick("Анимации модели", "Model Animations")
        ));
        leftPanel.setPreferredSize(new Dimension(290, 460));

        JPanel animBtnBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        JButton addAnimBtn = new JButton(I18n.pick("+ Анимация", "+ Animation"));
        addAnimBtn.addActionListener(e -> addNewAnimation());
        JButton delAnimBtn = new JButton(I18n.pick("- Удалить", "- Remove"));
        delAnimBtn.addActionListener(e -> removeSelectedAnimation());
        animBtnBar.add(addAnimBtn);
        animBtnBar.add(delAnimBtn);

        JPanel presetBar = new JPanel(new GridLayout(2, 2, 4, 4));
        presetBar.setBorder(BorderFactory.createTitledBorder(
                I18n.pick("Пресеты анимаций", "Animation Presets")
        ));
        JButton idlePresetBtn = new JButton("Idle");
        idlePresetBtn.addActionListener(e -> applyAnimationPreset("idle"));
        JButton swingPresetBtn = new JButton("Swing");
        swingPresetBtn.addActionListener(e -> applyAnimationPreset("swing"));
        JButton spinPresetBtn = new JButton("Spin");
        spinPresetBtn.addActionListener(e -> applyAnimationPreset("spin"));
        JButton doorPresetBtn = new JButton("Door Open");
        doorPresetBtn.addActionListener(e -> applyAnimationPreset("door"));
        presetBar.add(idlePresetBtn);
        presetBar.add(swingPresetBtn);
        presetBar.add(spinPresetBtn);
        presetBar.add(doorPresetBtn);

        JPanel leftTop = new JPanel(new BorderLayout(4, 4));
        leftTop.add(animBtnBar, BorderLayout.NORTH);
        leftTop.add(presetBar, BorderLayout.SOUTH);
        leftPanel.add(leftTop, BorderLayout.NORTH);

        animList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        leftPanel.add(new JScrollPane(animList), BorderLayout.CENTER);

        JPanel animPropsPanel = new JPanel(new GridBagLayout());
        animPropsPanel.setBorder(BorderFactory.createTitledBorder(
                I18n.pick("Свойства анимации", "Animation Properties")
        ));
        GridBagConstraints ag = new GridBagConstraints();
        ag.insets = new Insets(3, 4, 3, 4);
        ag.fill = GridBagConstraints.HORIZONTAL;
        ag.anchor = GridBagConstraints.WEST;
        addFormRow(animPropsPanel, ag, 0, I18n.pick("Имя (name):", "Name:"), animNameField);
        addFormRow(animPropsPanel, ag, 1, I18n.pick("Код (code):", "Code:"), animCodeField);
        addFormRow(animPropsPanel, ag, 2, I18n.pick("Кадров:", "Quantity frames:"), animFramesSpinner);
        addFormRow(animPropsPanel, ag, 3, "onActivityStopped:", animStoppedCombo);
        addFormRow(animPropsPanel, ag, 4, "onAnimationEnd:", animEndCombo);
        leftPanel.add(animPropsPanel, BorderLayout.SOUTH);
        this.animationsListComponent = leftPanel;

        // Center: Keyframes timeline + element table + transform editor
        JPanel centerPanel = new JPanel(new BorderLayout(6, 6));
        centerPanel.setBorder(BorderFactory.createTitledBorder(
                I18n.pick("Ключевые кадры (Keyframes) и трансформы элементов", "Keyframes & Element Transforms")
        ));

        // Top of center: keyframe list + add/remove
        JPanel kfListPanel = new JPanel(new BorderLayout(4, 4));
        kfListPanel.setPreferredSize(new Dimension(170, 180));
        JPanel kfControls = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        kfControls.add(new JLabel(I18n.pick("Кадр:", "Frame:")));
        newFrameSpinner.setPreferredSize(new Dimension(64, 26));
        kfControls.add(newFrameSpinner);
        JButton addKfBtn = new JButton(I18n.pick("+ Кадр", "+ Frame"));
        addKfBtn.addActionListener(e -> addOrSelectKeyframe());
        JButton delKfBtn = new JButton(I18n.pick("- Удалить", "- Del"));
        delKfBtn.addActionListener(e -> removeSelectedKeyframe());
        kfControls.add(addKfBtn);
        kfControls.add(delKfBtn);
        kfListPanel.add(kfControls, BorderLayout.NORTH);

        keyframeList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        kfListPanel.add(new JScrollPane(keyframeList), BorderLayout.CENTER);

        // Table of elements in selected keyframe
        kfElementsTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        kfElementsTable.setRowHeight(22);
        JScrollPane tableScroll = new JScrollPane(kfElementsTable);
        tableScroll.setBorder(BorderFactory.createTitledBorder(
                I18n.pick("Элементы в выбранном кадре", "Animated Elements in Frame")
        ));

        JSplitPane kfTopSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, kfListPanel, tableScroll);
        kfTopSplit.setResizeWeight(0.32);
        kfTopSplit.setContinuousLayout(true);

        // Bottom of center: element transform editor
        JPanel transformPanel = new JPanel(new GridBagLayout());
        transformPanel.setBorder(BorderFactory.createTitledBorder(
                I18n.pick("Редактор трансформа элемента", "Element Transform Editor")
        ));
        GridBagConstraints tg = new GridBagConstraints();
        tg.insets = new Insets(3, 5, 3, 5);
        tg.fill = GridBagConstraints.HORIZONTAL;
        tg.anchor = GridBagConstraints.WEST;

        elementPickerCombo.setEditable(true);

        int tr = 0;
        tg.gridx = 0;
        tg.gridy = tr;
        tg.weightx = 0;
        transformPanel.add(new JLabel(I18n.pick("Элемент модели:", "Model element:")), tg);
        tg.gridx = 1;
        tg.gridwidth = 3;
        tg.weightx = 1.0;
        transformPanel.add(elementPickerCombo, tg);
        tg.gridwidth = 1;
        tr++;

        // Position row
        tg.gridy = tr++;
        tg.gridx = 0;
        tg.weightx = 0;
        transformPanel.add(posEnabledCheck, tg);
        tg.gridx = 1;
        tg.weightx = 0.33;
        transformPanel.add(labeledField("X:", offXSpinner), tg);
        tg.gridx = 2;
        transformPanel.add(labeledField("Y:", offYSpinner), tg);
        tg.gridx = 3;
        transformPanel.add(labeledField("Z:", offZSpinner), tg);

        // Rotation row
        tg.gridy = tr++;
        tg.gridx = 0;
        tg.weightx = 0;
        transformPanel.add(rotEnabledCheck, tg);
        tg.gridx = 1;
        tg.weightx = 0.33;
        transformPanel.add(labeledField("X°:", rotXSpinner), tg);
        tg.gridx = 2;
        transformPanel.add(labeledField("Y°:", rotYSpinner), tg);
        tg.gridx = 3;
        transformPanel.add(labeledField("Z°:", rotZSpinner), tg);

        // Stretch row
        tg.gridy = tr++;
        tg.gridx = 0;
        tg.weightx = 0;
        transformPanel.add(stretchEnabledCheck, tg);
        tg.gridx = 1;
        tg.weightx = 0.33;
        transformPanel.add(labeledField("X:", strXSpinner), tg);
        tg.gridx = 2;
        transformPanel.add(labeledField("Y:", strYSpinner), tg);
        tg.gridx = 3;
        transformPanel.add(labeledField("Z:", strZSpinner), tg);

        // Shortest rotation row
        JPanel shortRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        shortRow.setOpaque(false);
        shortRow.add(shortXCheck);
        shortRow.add(shortYCheck);
        shortRow.add(shortZCheck);
        tg.gridy = tr++;
        tg.gridx = 0;
        tg.gridwidth = 4;
        transformPanel.add(shortRow, tg);

        // Apply / Remove transform buttons
        JPanel trBtnRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        trBtnRow.setOpaque(false);
        JButton applyTransformBtn = new JButton(I18n.pick("Применить к кадру", "Apply to Keyframe"));
        VsTheme.styleAccentButton(applyTransformBtn);
        applyTransformBtn.addActionListener(e -> applyTransformToSelectedKeyframe());
        JButton removeElemBtn = new JButton(I18n.pick("Убрать элемент из кадра", "Remove Element from Frame"));
        removeElemBtn.addActionListener(e -> removeSelectedElementFromKeyframe());
        trBtnRow.add(applyTransformBtn);
        trBtnRow.add(removeElemBtn);
        tg.gridy = tr;
        transformPanel.add(trBtnRow, tg);

        JSplitPane centerVertSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, kfTopSplit, transformPanel);
        centerVertSplit.setResizeWeight(0.55);
        centerVertSplit.setContinuousLayout(true);
        centerPanel.add(centerVertSplit, BorderLayout.CENTER);
        this.keyframeEditorComponent = centerPanel;

        // Right: Live JSON preview
        JPanel jsonPanel = new JPanel(new BorderLayout());
        jsonPanel.setBorder(BorderFactory.createTitledBorder(
                I18n.pick("Живой JSON (shape.json)", "Live JSON (shape.json)")
        ));
        jsonPanel.add(new JScrollPane(animJsonArea), BorderLayout.CENTER);

        JSplitPane leftCenter = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, leftPanel, centerPanel);
        leftCenter.setResizeWeight(0.32);
        leftCenter.setContinuousLayout(true);

        JSplitPane mainSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, leftCenter, jsonPanel);
        mainSplit.setResizeWeight(0.72);
        mainSplit.setContinuousLayout(true);

        root.add(mainSplit, BorderLayout.CENTER);
        return root;
    }

    private void wireAnimationEvents() {
        shapeCombo.addActionListener(e -> {
            if (updatingAnimUi) return;
            if (shapeCombo.getSelectedItem() instanceof PathItem item) {
                loadShapeIntoAnimator(item.path());
            }
        });

        animList.addListSelectionListener(e -> {
            if (e.getValueIsAdjusting() || updatingAnimUi) return;
            populateSelectedAnimationFields();
        });

        keyframeList.addListSelectionListener(e -> {
            if (e.getValueIsAdjusting() || updatingAnimUi) return;
            populateSelectedKeyframeTable();
        });

        kfElementsTable.getSelectionModel().addListSelectionListener(e -> {
            if (e.getValueIsAdjusting() || updatingAnimUi) return;
            populateTransformEditorFromTableSelection();
        });

        animNameField.getDocument().addDocumentListener(SimpleDocListener.of(this::commitAnimationProperties));
        animCodeField.getDocument().addDocumentListener(SimpleDocListener.of(this::commitAnimationProperties));
        animFramesSpinner.addChangeListener(e -> commitAnimationProperties());
        animStoppedCombo.addActionListener(e -> commitAnimationProperties());
        animEndCombo.addActionListener(e -> commitAnimationProperties());

        posEnabledCheck.addActionListener(e -> updateTransformSpinnerEnabledStates());
        rotEnabledCheck.addActionListener(e -> updateTransformSpinnerEnabledStates());
        stretchEnabledCheck.addActionListener(e -> updateTransformSpinnerEnabledStates());
        updateTransformSpinnerEnabledStates();
    }

    private void chooseShapeFileToOpen() {
        ModWorkspace ws = getWorkspace();
        File startDir = (ws != null && Files.isDirectory(ws.getShapesDir()))
                ? ws.getShapesDir().toFile()
                : new File(".");
        JFileChooser fc = new JFileChooser(startDir);
        fc.setDialogTitle(I18n.pick("Открыть Vintage Story shape.json", "Open Vintage Story shape.json"));
        fc.setFileFilter(new FileNameExtensionFilter("Vintage Story Shape (*.json)", "json"));
        if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            loadShapeIntoAnimator(fc.getSelectedFile().toPath());
        }
    }

    private void loadShapeIntoAnimator(Path shapePath) {
        if (shapePath == null || !Files.isRegularFile(shapePath)) {
            return;
        }
        try {
            animDoc = ShapeAnimationDocument.load(shapePath);
            syncAnimationDocumentToUi();
            updatingAnimUi = true;
            try {
                selectPathItem(shapeComboModel, shapeCombo, shapePath);
            } finally {
                updatingAnimUi = false;
            }
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this,
                    I18n.pick("Ошибка загрузки shape.json: ", "Failed to load shape.json: ") + ex.getMessage(),
                    "Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void syncAnimationDocumentToUi() {
        updatingAnimUi = true;
        try {
            Path src = animDoc.getSourcePath();
            String pathText = src != null
                    ? src.toString()
                    : I18n.pick("(не сохранён — новая модель)", "(unsaved — new shape)");
            animFileLabel.setText(I18n.pick("Файл: ", "File: ") + pathText
                    + "  |  " + I18n.pick("Элементов: ", "Elements: ") + animDoc.getElementCount());

            elementPickerModel.removeAllElements();
            for (String elemName : animDoc.getElementNames()) {
                elementPickerModel.addElement(elemName);
            }
            if (elementPickerModel.getSize() > 0) {
                elementPickerCombo.setSelectedIndex(0);
            }

            animListModel.clear();
            for (AnimationDef anim : animDoc.getAnimations()) {
                animListModel.addElement(anim);
            }
            if (!animListModel.isEmpty()) {
                animList.setSelectedIndex(0);
            }
        } finally {
            updatingAnimUi = false;
        }

        populateSelectedAnimationFields();
        refreshAnimationJsonAndWarnings();
    }

    private void populateSelectedAnimationFields() {
        updatingAnimUi = true;
        try {
            AnimationDef anim = animList.getSelectedValue();
            boolean hasAnim = anim != null;
            animNameField.setEnabled(hasAnim);
            animCodeField.setEnabled(hasAnim);
            animFramesSpinner.setEnabled(hasAnim);
            animStoppedCombo.setEnabled(hasAnim);
            animEndCombo.setEnabled(hasAnim);

            keyframeListModel.clear();
            if (hasAnim) {
                animNameField.setText(anim.getName());
                animCodeField.setText(anim.getCode());
                animFramesSpinner.setValue(anim.getQuantityFrames());
                animStoppedCombo.setSelectedItem(anim.getOnActivityStopped());
                animEndCombo.setSelectedItem(anim.getOnAnimationEnd());

                anim.sortKeyframes();
                for (KeyframeDef kf : anim.getKeyframes()) {
                    keyframeListModel.addElement(kf);
                }
                if (!keyframeListModel.isEmpty()) {
                    keyframeList.setSelectedIndex(0);
                }
            } else {
                animNameField.setText("");
                animCodeField.setText("");
                animFramesSpinner.setValue(30);
            }
        } finally {
            updatingAnimUi = false;
        }

        populateSelectedKeyframeTable();
    }

    private void populateSelectedKeyframeTable() {
        populateSelectedKeyframeTable(null);
    }

    private void populateSelectedKeyframeTable(String selectElementName) {
        updatingAnimUi = true;
        try {
            kfElementsTableModel.setRowCount(0);
            KeyframeDef kf = keyframeList.getSelectedValue();
            if (kf != null) {
                newFrameSpinner.setValue(kf.getFrame());
                int targetRow = -1;
                int rowIdx = 0;
                for (Map.Entry<String, KeyframeElementTransform> entry : kf.getElements().entrySet()) {
                    KeyframeElementTransform t = entry.getValue();
                    String posStr = t.positionSet
                            ? String.format(Locale.ROOT, "%.2f, %.2f, %.2f", t.offsetX, t.offsetY, t.offsetZ)
                            : "—";
                    String rotStr = t.rotationSet
                            ? String.format(Locale.ROOT, "%.1f°, %.1f°, %.1f°", t.rotationX, t.rotationY, t.rotationZ)
                            : "—";
                    String strStr = t.stretchSet
                            ? String.format(Locale.ROOT, "%.2f, %.2f, %.2f", t.stretchX, t.stretchY, t.stretchZ)
                            : "—";
                    kfElementsTableModel.addRow(new Object[]{entry.getKey(), posStr, rotStr, strStr});
                    if (selectElementName != null && selectElementName.equals(entry.getKey())) {
                        targetRow = rowIdx;
                    }
                    rowIdx++;
                }
                if (kfElementsTableModel.getRowCount() > 0) {
                    int selRow = targetRow >= 0 ? targetRow : 0;
                    kfElementsTable.setRowSelectionInterval(selRow, selRow);
                }
            }
        } finally {
            updatingAnimUi = false;
        }
        populateTransformEditorFromTableSelection();
    }

    private void populateTransformEditorFromTableSelection() {
        KeyframeDef kf = keyframeList.getSelectedValue();
        int row = kfElementsTable.getSelectedRow();
        if (kf == null || row < 0 || row >= kfElementsTableModel.getRowCount()) {
            return;
        }
        String elemName = String.valueOf(kfElementsTableModel.getValueAt(row, 0));
        KeyframeElementTransform t = kf.getElements().get(elemName);
        if (t == null) {
            return;
        }
        updatingAnimUi = true;
        try {
            elementPickerCombo.setSelectedItem(elemName);
            posEnabledCheck.setSelected(t.positionSet);
            offXSpinner.setValue(t.offsetX);
            offYSpinner.setValue(t.offsetY);
            offZSpinner.setValue(t.offsetZ);

            rotEnabledCheck.setSelected(t.rotationSet);
            rotXSpinner.setValue(t.rotationX);
            rotYSpinner.setValue(t.rotationY);
            rotZSpinner.setValue(t.rotationZ);

            stretchEnabledCheck.setSelected(t.stretchSet);
            strXSpinner.setValue(t.stretchX);
            strYSpinner.setValue(t.stretchY);
            strZSpinner.setValue(t.stretchZ);

            shortXCheck.setSelected(t.rotShortestDistanceX);
            shortYCheck.setSelected(t.rotShortestDistanceY);
            shortZCheck.setSelected(t.rotShortestDistanceZ);
            updateTransformSpinnerEnabledStates();
        } finally {
            updatingAnimUi = false;
        }
    }

    private void updateTransformSpinnerEnabledStates() {
        boolean pos = posEnabledCheck.isSelected();
        offXSpinner.setEnabled(pos);
        offYSpinner.setEnabled(pos);
        offZSpinner.setEnabled(pos);

        boolean rot = rotEnabledCheck.isSelected();
        rotXSpinner.setEnabled(rot);
        rotYSpinner.setEnabled(rot);
        rotZSpinner.setEnabled(rot);
        shortXCheck.setEnabled(rot);
        shortYCheck.setEnabled(rot);
        shortZCheck.setEnabled(rot);

        boolean str = stretchEnabledCheck.isSelected();
        strXSpinner.setEnabled(str);
        strYSpinner.setEnabled(str);
        strZSpinner.setEnabled(str);
    }

    private void commitAnimationProperties() {
        if (updatingAnimUi) return;
        AnimationDef anim = animList.getSelectedValue();
        if (anim == null) return;
        anim.setName(animNameField.getText());
        anim.setCode(animCodeField.getText());
        anim.setQuantityFrames(((Number) animFramesSpinner.getValue()).intValue());
        if (animStoppedCombo.getSelectedItem() instanceof String s) {
            anim.setOnActivityStopped(s);
        }
        if (animEndCombo.getSelectedItem() instanceof String s) {
            anim.setOnAnimationEnd(s);
        }
        animList.repaint();
        refreshAnimationJsonAndWarnings();
    }

    private void addNewAnimation() {
        int nextNum = animDoc.getAnimations().size() + 1;
        AnimationDef created = animDoc.addAnimation(
                "Anim " + nextNum,
                "anim" + nextNum,
                30,
                "PlayTillEnd",
                "Repeat"
        );
        animDoc.addOrGetKeyframe(created, 0);
        animListModel.addElement(created);
        animList.setSelectedValue(created, true);
        refreshAnimationJsonAndWarnings();
    }

    private void removeSelectedAnimation() {
        int idx = animList.getSelectedIndex();
        if (idx < 0) return;
        animDoc.removeAnimation(idx);
        animListModel.remove(idx);
        if (!animListModel.isEmpty()) {
            animList.setSelectedIndex(Math.min(idx, animListModel.size() - 1));
        } else {
            populateSelectedAnimationFields();
        }
        refreshAnimationJsonAndWarnings();
    }

    private void applyAnimationPreset(String presetKey) {
        String targetElem = getPickedElementName();
        AnimationDef created = switch (presetKey) {
            case "idle" -> animDoc.addPresetIdle(targetElem);
            case "swing" -> animDoc.addPresetSwing(targetElem);
            case "spin" -> animDoc.addPresetSpin(targetElem);
            case "door" -> animDoc.addPresetDoorOpen(targetElem);
            default -> animDoc.addPresetIdle(targetElem);
        };
        animListModel.addElement(created);
        animList.setSelectedValue(created, true);
        refreshAnimationJsonAndWarnings();
    }

    private void addOrSelectKeyframe() {
        AnimationDef anim = animList.getSelectedValue();
        if (anim == null) {
            addNewAnimation();
            anim = animList.getSelectedValue();
            if (anim == null) return;
        }
        int frame = ((Number) newFrameSpinner.getValue()).intValue();
        KeyframeDef kf = animDoc.addOrGetKeyframe(anim, frame);
        populateSelectedAnimationFields();
        keyframeList.setSelectedValue(kf, true);
        refreshAnimationJsonAndWarnings();
    }

    private void removeSelectedKeyframe() {
        AnimationDef anim = animList.getSelectedValue();
        KeyframeDef kf = keyframeList.getSelectedValue();
        if (anim == null || kf == null) return;
        animDoc.removeKeyframe(anim, kf.getFrame());
        populateSelectedAnimationFields();
        refreshAnimationJsonAndWarnings();
    }

    private void applyTransformToSelectedKeyframe() {
        AnimationDef anim = animList.getSelectedValue();
        if (anim == null) {
            addNewAnimation();
            anim = animList.getSelectedValue();
            if (anim == null) return;
        }
        KeyframeDef kf = keyframeList.getSelectedValue();
        if (kf == null) {
            kf = animDoc.addOrGetKeyframe(anim, ((Number) newFrameSpinner.getValue()).intValue());
            populateSelectedAnimationFields();
            keyframeList.setSelectedValue(kf, true);
        }

        String elemName = getPickedElementName();
        if (elemName.isBlank()) {
            JOptionPane.showMessageDialog(this,
                    I18n.pick("Укажите имя элемента модели.", "Please specify a model element name."),
                    I18n.pick("Анимация", "Animation"),
                    JOptionPane.WARNING_MESSAGE);
            return;
        }

        KeyframeElementTransform existing = kf.getElements().get(elemName);
        KeyframeElementTransform tr = existing != null ? existing.copy() : new KeyframeElementTransform();

        tr.positionSet = posEnabledCheck.isSelected();
        tr.offsetX = ((Number) offXSpinner.getValue()).doubleValue();
        tr.offsetY = ((Number) offYSpinner.getValue()).doubleValue();
        tr.offsetZ = ((Number) offZSpinner.getValue()).doubleValue();

        tr.rotationSet = rotEnabledCheck.isSelected();
        tr.rotationX = ((Number) rotXSpinner.getValue()).doubleValue();
        tr.rotationY = ((Number) rotYSpinner.getValue()).doubleValue();
        tr.rotationZ = ((Number) rotZSpinner.getValue()).doubleValue();

        tr.stretchSet = stretchEnabledCheck.isSelected();
        tr.stretchX = ((Number) strXSpinner.getValue()).doubleValue();
        tr.stretchY = ((Number) strYSpinner.getValue()).doubleValue();
        tr.stretchZ = ((Number) strZSpinner.getValue()).doubleValue();

        tr.rotShortestDistanceX = tr.rotationSet && shortXCheck.isSelected();
        tr.rotShortestDistanceY = tr.rotationSet && shortYCheck.isSelected();
        tr.rotShortestDistanceZ = tr.rotationSet && shortZCheck.isSelected();

        animDoc.setKeyframeElementTransform(kf, elemName, tr);
        keyframeList.repaint();
        populateSelectedKeyframeTable(elemName);
        refreshAnimationJsonAndWarnings();
    }

    private void removeSelectedElementFromKeyframe() {
        KeyframeDef kf = keyframeList.getSelectedValue();
        if (kf == null) return;
        int row = kfElementsTable.getSelectedRow();
        String elemName = (row >= 0 && row < kfElementsTableModel.getRowCount())
                ? String.valueOf(kfElementsTableModel.getValueAt(row, 0))
                : getPickedElementName();
        if (elemName == null || elemName.isBlank()) return;
        animDoc.removeKeyframeElementTransform(kf, elemName);
        keyframeList.repaint();
        populateSelectedKeyframeTable();
        refreshAnimationJsonAndWarnings();
    }

    private String getPickedElementName() {
        Object sel = elementPickerCombo.isEditable()
                ? elementPickerCombo.getEditor().getItem()
                : elementPickerCombo.getSelectedItem();
        if (sel != null && !sel.toString().isBlank()) {
            return sel.toString().trim();
        }
        List<String> names = animDoc.getElementNames();
        return names.isEmpty() ? "Root" : names.get(0);
    }

    private void refreshAnimationJsonAndWarnings() {
        animJsonArea.setText(animDoc.toJsonString());
        animJsonArea.setCaretPosition(0);

        List<String> missing = animDoc.findMissingAnimatedElements();
        if (missing.isEmpty()) {
            missingElemWarnLabel.setText("");
        } else {
            missingElemWarnLabel.setText(I18n.pick(
                    "⚠ Отсутствуют элементы в модели: ",
                    "⚠ Missing animated elements: ") + String.join(", ", missing));
        }
    }

    private Path saveAnimationShape(boolean showConfirmation) {
        Path target = animDoc.getSourcePath();
        if (target == null) {
            ModWorkspace ws = getWorkspace();
            File startDir = (ws != null && Files.isDirectory(ws.getShapesDir()))
                    ? ws.getShapesDir().toFile()
                    : new File(".");
            JFileChooser fc = new JFileChooser(startDir);
            fc.setDialogTitle(I18n.pick("Сохранить анимированный shape.json", "Save Animated shape.json"));
            fc.setFileFilter(new FileNameExtensionFilter("Vintage Story Shape (*.json)", "json"));
            fc.setSelectedFile(new File(startDir, "animated_shape.json"));
            if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) {
                return null;
            }
            File f = fc.getSelectedFile();
            if (!f.getName().toLowerCase(Locale.ROOT).endsWith(".json")) {
                f = new File(f.getParentFile(), f.getName() + ".json");
            }
            target = f.toPath();
        }
        try {
            animDoc.save(target);
            animFileLabel.setText(I18n.pick("Файл: ", "File: ") + target
                    + "  |  " + I18n.pick("Элементов: ", "Elements: ") + animDoc.getElementCount());
            if (onWorkspaceChanged != null) {
                onWorkspaceChanged.run();
            }
            refreshFromWorkspace();
            if (showConfirmation) {
                JOptionPane.showMessageDialog(this,
                        I18n.pick("Модель с анимациями сохранена:\n", "Animated shape saved:\n") + target,
                        I18n.pick("Готово", "Saved"),
                        JOptionPane.INFORMATION_MESSAGE);
            }
            return target;
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(this,
                    I18n.pick("Ошибка сохранения shape.json: ", "Failed to save shape.json: ") + ex.getMessage(),
                    "Error", JOptionPane.ERROR_MESSAGE);
            return null;
        }
    }

    private void openAnimatedShapeIn3D() {
        Path saved = saveAnimationShape(false);
        if (saved != null && onOpenIn3D != null) {
            onOpenIn3D.accept(saved);
        }
    }

    // ===== Helpers =====

    private ModWorkspace getWorkspace() {
        return workspaceSupplier != null ? workspaceSupplier.get() : null;
    }

    private static void addFormRow(JPanel panel, GridBagConstraints g, int row, String label, JComponent field) {
        g.gridx = 0;
        g.gridy = row;
        g.weightx = 0.0;
        panel.add(new JLabel(label), g);
        g.gridx = 1;
        g.weightx = 1.0;
        panel.add(field, g);
    }

    private static JPanel labeledField(String caption, JComponent comp) {
        JPanel p = new JPanel(new BorderLayout(4, 0));
        p.setOpaque(false);
        JLabel lbl = new JLabel(caption);
        lbl.setForeground(VsTheme.TEXT_MUTED);
        p.add(lbl, BorderLayout.WEST);
        p.add(comp, BorderLayout.CENTER);
        return p;
    }

    private static JSpinner createDoubleSpinner(double initial, double min, double max, double step) {
        JSpinner sp = new JSpinner(new SpinnerNumberModel(initial, min, max, step));
        JSpinner.NumberEditor ed = new JSpinner.NumberEditor(sp, "0.###");
        sp.setEditor(ed);
        return sp;
    }

    private static JTextArea createJsonArea() {
        JTextArea area = new JTextArea();
        area.setEditable(false);
        area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        area.setBackground(VsTheme.BG_INPUT);
        area.setForeground(VsTheme.TEXT_PRIMARY);
        area.setTabSize(2);
        return area;
    }

    private static String stripExtension(String name, String ext) {
        if (name == null) return "";
        if (name.toLowerCase(Locale.ROOT).endsWith(ext.toLowerCase(Locale.ROOT))) {
            return name.substring(0, name.length() - ext.length());
        }
        return name;
    }

    private static void selectPathItem(DefaultComboBoxModel<PathItem> model, JComboBox<PathItem> combo, Path target) {
        if (target == null) return;
        Path normTarget = target.toAbsolutePath().normalize();
        for (int i = 0; i < model.getSize(); i++) {
            PathItem item = model.getElementAt(i);
            if (item != null && item.path().toAbsolutePath().normalize().equals(normTarget)) {
                combo.setSelectedIndex(i);
                return;
            }
        }
    }

    private record PathItem(Path path, String display) {
        @Override
        public String toString() {
            return display;
        }
    }

    /**
     * Nearest-neighbor sprite preview panel with checkerboard transparency background
     * and overlaid greedy-meshing cuboid rectangles.
     */
    private static final class SpritePreviewPanel extends JPanel {
        private static final Color CHECK_LIGHT = new Color(0x36, 0x31, 0x2B);
        private static final Color CHECK_DARK = new Color(0x28, 0x24, 0x1F);
        private static final Color[] RECT_PALETTE = {
                new Color(0xE6, 0xB5, 0x67, 210),
                new Color(0x70, 0xC8, 0xFF, 210),
                new Color(0x88, 0xE0, 0x88, 210),
                new Color(0xFF, 0x8C, 0x7A, 210),
                new Color(0xD6, 0x9B, 0xFF, 210)
        };

        private BufferedImage image;
        private List<VoxelRect> rects = new ArrayList<>();
        private boolean showMeshOverlay = true;

        SpritePreviewPanel() {
            setBackground(VsTheme.BG_INPUT);
            setBorder(new CompoundBorder(new LineBorder(VsTheme.BORDER), new EmptyBorder(8, 8, 8, 8)));
        }

        void setData(BufferedImage image, List<VoxelRect> rects) {
            this.image = image;
            this.rects = rects == null ? List.of() : rects;
            repaint();
        }

        void setShowMeshOverlay(boolean show) {
            this.showMeshOverlay = show;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                Insets in = getInsets();
                int availW = getWidth() - in.left - in.right;
                int availH = getHeight() - in.top - in.bottom;
                if (availW <= 4 || availH <= 4) {
                    return;
                }

                if (image == null) {
                    g2.setColor(VsTheme.TEXT_MUTED);
                    String msg = I18n.pick("Выберите PNG текстуру", "Select a PNG texture");
                    FontMetrics fm = g2.getFontMetrics();
                    g2.drawString(msg,
                            in.left + (availW - fm.stringWidth(msg)) / 2,
                            in.top + (availH + fm.getAscent()) / 2);
                    return;
                }

                int imgW = Math.max(1, image.getWidth());
                int imgH = Math.max(1, image.getHeight());
                double scale = Math.min((double) availW / imgW, (double) availH / imgH);
                int drawW = Math.max(1, (int) Math.round(imgW * scale));
                int drawH = Math.max(1, (int) Math.round(imgH * scale));
                int ox = in.left + (availW - drawW) / 2;
                int oy = in.top + (availH - drawH) / 2;

                // Checkerboard background
                int cell = Math.max(6, Math.min(16, (int) Math.round(scale)));
                for (int y = 0; y < drawH; y += cell) {
                    for (int x = 0; x < drawW; x += cell) {
                        boolean light = (((x / cell) + (y / cell)) & 1) == 0;
                        g2.setColor(light ? CHECK_LIGHT : CHECK_DARK);
                        int cw = Math.min(cell, drawW - x);
                        int ch = Math.min(cell, drawH - y);
                        g2.fillRect(ox + x, oy + y, cw, ch);
                    }
                }

                // Crisp nearest-neighbor sprite
                g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
                g2.drawImage(image, ox, oy, drawW, drawH, null);

                // Greedy meshing cuboid overlay
                if (showMeshOverlay && !rects.isEmpty()) {
                    g2.setStroke(new BasicStroke(1.5f));
                    for (int i = 0; i < rects.size(); i++) {
                        VoxelRect r = rects.get(i);
                        int rx = ox + (int) Math.round(r.x() * scale);
                        int ry = oy + (int) Math.round(r.y() * scale);
                        int rw = Math.max(1, (int) Math.round((r.x() + r.width()) * scale) - (rx - ox));
                        int rh = Math.max(1, (int) Math.round((r.y() + r.height()) * scale) - (ry - oy));
                        Color stroke = RECT_PALETTE[i % RECT_PALETTE.length];
                        g2.setColor(new Color(stroke.getRed(), stroke.getGreen(), stroke.getBlue(), 38));
                        g2.fillRect(rx, ry, rw, rh);
                        g2.setColor(stroke);
                        g2.drawRect(rx, ry, Math.max(1, rw - 1), Math.max(1, rh - 1));
                    }
                }

                g2.setColor(VsTheme.BORDER);
                g2.drawRect(ox, oy, drawW, drawH);
            } finally {
                g2.dispose();
            }
        }
    }
}
