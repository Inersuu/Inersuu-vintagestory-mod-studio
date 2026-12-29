package at.vintagestory.modelcreator.modstudio.gui;

import at.vintagestory.modelcreator.modstudio.I18n;
import at.vintagestory.modelcreator.modstudio.catalog.ModAssetCatalog;
import at.vintagestory.modelcreator.modstudio.items.ItemDocument;
import at.vintagestory.modelcreator.modstudio.project.ModWorkspace;
import at.vintagestory.modelcreator.modstudio.recipes.VoxelRecipeDocument;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Interactive visual voxel recipe editor for:
 * - Knapping (stone on ground, 10x10)
 * - Smithing (anvil forging, up to 16x16 x 6 layers)
 * - Clayforming (clay molding, up to 16x16 x 16 layers)
 * Supports left-drag paint, right-drag erase, onion-skinning of previous layer, mirror X, and full autocomplete.
 */
public class VoxelRecipeTab extends JPanel {

    private final Supplier<ModWorkspace> workspaceSupplier;
    private final Supplier<ItemDocument> activeItemSupplier;
    private final Runnable onWorkspaceChanged;
    private Consumer<ModAssetCatalog.CatalogEntry> onExternalAssetPicked;

    private VoxelRecipeDocument.Kind currentKind = VoxelRecipeDocument.Kind.SMITHING;
    private List<VoxelRecipeDocument> variants = new ArrayList<>(List.of(new VoxelRecipeDocument(currentKind)));
    private VoxelRecipeDocument currentDoc = variants.get(0);
    private List<boolean[][]> layers = new ArrayList<>();
    private int activeLayer = 0;
    private boolean loading = false;

    private final JComboBox<VoxelRecipeDocument.Kind> kindCombo = new JComboBox<>(VoxelRecipeDocument.Kind.values());
    private final JTextField fileNameField = new JTextField("custom_smithing", 16);
    private final JComboBox<String> variantSelector = new JComboBox<>();

    private final JComboBox<String> ingTypeCombo = new JComboBox<>(new String[]{"item", "block"});
    private final JTextField ingCodeField = new JTextField(18);
    private final JTextField ingVariantNameField = new JTextField(8);
    private final JTextField ingAllowedField = new JTextField(18);

    private final JComboBox<String> outTypeCombo = new JComboBox<>(new String[]{"item", "block"});
    private final JTextField outCodeField = new JTextField(18);
    private final JSpinner outStackSpinner = new JSpinner(new SpinnerNumberModel(1, 1, 64, 1));
    private final JTextField recipeNameField = new JTextField(14);

    private final JLabel layerLabel = new JLabel();
    private final JButton prevLayerBtn = new JButton("◀");
    private final JButton nextLayerBtn = new JButton("▶");
    private final JButton addLayerBtn = new JButton(I18n.pick("+ Слой", "+ Layer"));
    private final JButton dupLayerBtn = new JButton(I18n.pick("Копия ↑", "Dup ↑"));
    private final JButton delLayerBtn = new JButton(I18n.pick("Удалить слой", "Del Layer"));
    private final JCheckBox onionSkinCheck = new JCheckBox(I18n.pick("Силуэт пред. слоя", "Onion-skin"), true);

    private final VoxelGridCanvas gridCanvas = new VoxelGridCanvas();
    private final JTextArea previewArea = new JTextArea(12, 34);
    private final JPanel modeControlsBar;
    private final JPanel ingredientOutputPanel;

    public VoxelRecipeTab(
            Supplier<ModWorkspace> workspaceSupplier,
            Supplier<ItemDocument> activeItemSupplier,
            Runnable onWorkspaceChanged
    ) {
        this.workspaceSupplier = workspaceSupplier;
        this.activeItemSupplier = activeItemSupplier;
        this.onWorkspaceChanged = onWorkspaceChanged;

        setLayout(new BorderLayout(8, 8));
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        // Top bar: Recipe type, file name, variant selector, actions
        modeControlsBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        JPanel topBar = modeControlsBar;
        kindCombo.setSelectedItem(currentKind);
        topBar.add(new JLabel(I18n.pick("Тип:", "Type:")));
        topBar.add(kindCombo);
        topBar.add(new JLabel(I18n.pick("Файл:", "File:")));
        topBar.add(fileNameField);
        topBar.add(new JLabel(".json"));
        variantSelector.setVisible(false);
        topBar.add(variantSelector);

        JButton useActiveOutBtn = new JButton(I18n.pick("Текущий предмет → выход", "Active Item → Output"));
        JButton saveBtn = new JButton(I18n.pick("Сохранить рецепт", "Save Recipe"));
        VsTheme.styleAccentButton(saveBtn);
        topBar.add(useActiveOutBtn);
        topBar.add(saveBtn);
        add(topBar, BorderLayout.NORTH);

        // Center split: Left = Interactive Voxel Canvas + Layer Tools, Right = Ingredient/Output + Live JSON
        JPanel leftPanel = new JPanel(new BorderLayout(6, 6));
        leftPanel.setBorder(BorderFactory.createTitledBorder(
                I18n.pick("Воксельная сетка (ЛКМ — поставить #, ПКМ — стереть _)", "Voxel Grid (LMB paint #, RMB erase _)")));

        JPanel layerBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 2));
        layerBar.add(prevLayerBtn);
        layerBar.add(layerLabel);
        layerBar.add(nextLayerBtn);
        layerBar.add(addLayerBtn);
        layerBar.add(dupLayerBtn);
        layerBar.add(delLayerBtn);
        layerBar.add(onionSkinCheck);
        leftPanel.add(layerBar, BorderLayout.NORTH);

        leftPanel.add(gridCanvas, BorderLayout.CENTER);

        JPanel gridTools = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        JButton fillBtn = new JButton(I18n.pick("Заполнить слой", "Fill Layer"));
        JButton clearBtn = new JButton(I18n.pick("Очистить слой", "Clear Layer"));
        JButton mirrorXBtn = new JButton(I18n.pick("Зеркало X", "Mirror X"));
        JButton presetSwordBtn = new JButton(I18n.pick("Пример: клинок", "Sample: Blade"));
        gridTools.add(fillBtn);
        gridTools.add(clearBtn);
        gridTools.add(mirrorXBtn);
        gridTools.add(presetSwordBtn);
        leftPanel.add(gridTools, BorderLayout.SOUTH);

        // Right panel: Ingredient + Output form + JSON preview
        JPanel rightPanel = new JPanel(new BorderLayout(6, 6));
        ingredientOutputPanel = new JPanel(new GridBagLayout());
        JPanel form = ingredientOutputPanel;
        form.setBorder(BorderFactory.createTitledBorder(I18n.pick("Ингредиент и результат", "Ingredient & Output")));
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(3, 4, 3, 4);
        g.fill = GridBagConstraints.HORIZONTAL;
        g.anchor = GridBagConstraints.WEST;

        addRow(form, g, 0, I18n.pick("Ингредиент:", "Ingredient:"), rowPair(ingTypeCombo, ingCodeField));
        addRow(form, g, 1, I18n.pick("Имя варианта (опц.):", "Variant Name (opt.):"), ingVariantNameField);
        addRow(form, g, 2, I18n.pick("allowedVariants (CSV):", "allowedVariants (CSV):"), ingAllowedField);
        addRow(form, g, 3, I18n.pick("Результат (output):", "Output:"), rowPair(outTypeCombo, outCodeField));
        addRow(form, g, 4, I18n.pick("Кол-во (stacksize):", "Stack Size:"), outStackSpinner);
        addRow(form, g, 5, I18n.pick("Название (name):", "Recipe Name:"), recipeNameField);

        rightPanel.add(form, BorderLayout.NORTH);

        previewArea.setEditable(false);
        previewArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        JScrollPane jsonScroll = new JScrollPane(previewArea);
        jsonScroll.setBorder(BorderFactory.createTitledBorder("Voxel Recipe JSON Preview"));
        rightPanel.add(jsonScroll, BorderLayout.CENTER);

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, leftPanel, rightPanel);
        split.setResizeWeight(0.55);
        add(split, BorderLayout.CENTER);

        // Attach autocomplete to ingredient & output code fields
        AssetAutoComplete.attach(ingCodeField, false, entry -> {
            ingTypeCombo.setSelectedItem(entry.type());
            syncToDocument();
            if (onExternalAssetPicked != null) onExternalAssetPicked.accept(entry);
        });
        AssetAutoComplete.attach(outCodeField, false, entry -> {
            outTypeCombo.setSelectedItem(entry.type());
            syncToDocument();
            if (onExternalAssetPicked != null) onExternalAssetPicked.accept(entry);
        });

        // Listeners
        kindCombo.addActionListener(e -> {
            if (loading) return;
            VoxelRecipeDocument.Kind selected = (VoxelRecipeDocument.Kind) kindCombo.getSelectedItem();
            if (selected != null && selected != currentKind) {
                switchKindFresh(selected);
            }
        });

        variantSelector.addActionListener(e -> {
            if (loading) return;
            int idx = variantSelector.getSelectedIndex();
            if (idx >= 0 && idx < variants.size()) {
                currentDoc = variants.get(idx);
                populateFromCurrentDoc();
            }
        });

        prevLayerBtn.addActionListener(e -> {
            if (activeLayer > 0) {
                activeLayer--;
                updateLayerControls();
                gridCanvas.repaint();
            }
        });
        nextLayerBtn.addActionListener(e -> {
            if (activeLayer < layers.size() - 1) {
                activeLayer++;
                updateLayerControls();
                gridCanvas.repaint();
            }
        });
        addLayerBtn.addActionListener(e -> {
            if (layers.size() < currentKind.maxLayers) {
                layers.add(new boolean[currentKind.maxRows][currentKind.maxCols]);
                activeLayer = layers.size() - 1;
                updateLayerControls();
                syncToDocument();
                gridCanvas.repaint();
            }
        });
        dupLayerBtn.addActionListener(e -> {
            if (layers.size() < currentKind.maxLayers && activeLayer < layers.size()) {
                boolean[][] src = layers.get(activeLayer);
                boolean[][] copy = new boolean[src.length][src[0].length];
                for (int r = 0; r < src.length; r++) {
                    System.arraycopy(src[r], 0, copy[r], 0, src[r].length);
                }
                layers.add(activeLayer + 1, copy);
                activeLayer++;
                updateLayerControls();
                syncToDocument();
                gridCanvas.repaint();
            }
        });
        delLayerBtn.addActionListener(e -> {
            if (layers.size() > 1) {
                layers.remove(activeLayer);
                activeLayer = Math.min(activeLayer, layers.size() - 1);
                updateLayerControls();
                syncToDocument();
                gridCanvas.repaint();
            }
        });
        onionSkinCheck.addActionListener(e -> gridCanvas.repaint());

        fillBtn.addActionListener(e -> {
            boolean[][] g0 = layers.get(activeLayer);
            for (boolean[] row : g0) Arrays.fill(row, true);
            syncToDocument();
            gridCanvas.repaint();
        });
        clearBtn.addActionListener(e -> {
            boolean[][] g0 = layers.get(activeLayer);
            for (boolean[] row : g0) Arrays.fill(row, false);
            syncToDocument();
            gridCanvas.repaint();
        });
        mirrorXBtn.addActionListener(e -> {
            boolean[][] g0 = layers.get(activeLayer);
            int cols = g0[0].length;
            for (int r = 0; r < g0.length; r++) {
                for (int c = 0; c < cols / 2; c++) {
                    boolean tmp = g0[r][c];
                    g0[r][c] = g0[r][cols - 1 - c];
                    g0[r][cols - 1 - c] = tmp;
                }
            }
            syncToDocument();
            gridCanvas.repaint();
        });
        presetSwordBtn.addActionListener(e -> applySampleBlade());

        useActiveOutBtn.addActionListener(e -> {
            ItemDocument item = activeItemSupplier.get();
            ModWorkspace ws = workspaceSupplier.get();
            if (item != null && !item.getCode().isBlank()) {
                String prefix = ws != null ? ws.getModId() + ":" : "";
                outTypeCombo.setSelectedItem("item");
                outCodeField.setText(prefix + item.getCode());
                recipeNameField.setText(item.getCode());
                fileNameField.setText(item.getCode());
                syncToDocument();
            }
        });
        saveBtn.addActionListener(e -> saveCurrentRecipe());

        SimpleDocListener syncDoc = SimpleDocListener.of(this::syncToDocument);
        ingCodeField.getDocument().addDocumentListener(syncDoc);
        ingVariantNameField.getDocument().addDocumentListener(syncDoc);
        ingAllowedField.getDocument().addDocumentListener(syncDoc);
        outCodeField.getDocument().addDocumentListener(syncDoc);
        recipeNameField.getDocument().addDocumentListener(syncDoc);
        ingTypeCombo.addActionListener(e -> syncToDocument());
        outTypeCombo.addActionListener(e -> syncToDocument());
        outStackSpinner.addChangeListener(e -> syncToDocument());

        // Initialize default state
        layers.add(new boolean[currentKind.maxRows][currentKind.maxCols]);
        populateFromCurrentDoc();
    }

    public void setOnExternalAssetPicked(Consumer<ModAssetCatalog.CatalogEntry> callback) {
        this.onExternalAssetPicked = callback;
    }

    public JComponent getModeControlsComponent() {
        return modeControlsBar;
    }

    public JComponent getCanvasComponent() {
        return gridCanvas;
    }

    public JComponent getIngredientOutputComponent() {
        return ingredientOutputPanel;
    }

    public void loadRecipeFile(Path file, VoxelRecipeDocument.Kind kind) {
        try {
            currentKind = kind;
            variants = VoxelRecipeDocument.loadAll(file);
            currentDoc = variants.get(0);

            ModWorkspace ws = workspaceSupplier.get();
            String relName;
            if (ws != null) {
                Path baseDir = switch (kind) {
                    case KNAPPING -> ws.getKnappingRecipesDir();
                    case SMITHING -> ws.getSmithingRecipesDir();
                    case CLAYFORMING -> ws.getClayformingRecipesDir();
                };
                relName = ws.toAssetPath(file, baseDir, ".json");
            } else {
                relName = file.getFileName().toString().replace(".json", "");
            }

            loading = true;
            try {
                kindCombo.setSelectedItem(kind);
                fileNameField.setText(relName);
                variantSelector.removeAllItems();
                if (variants.size() > 1) {
                    for (int i = 0; i < variants.size(); i++) {
                        variantSelector.addItem(I18n.pick("Вариант ", "Variant ") + (i + 1) + "/" + variants.size());
                    }
                    variantSelector.setSelectedIndex(0);
                    variantSelector.setVisible(true);
                } else {
                    variantSelector.setVisible(false);
                }
            } finally {
                loading = false;
            }
            populateFromCurrentDoc();
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Failed to open voxel recipe: " + ex.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void switchKindFresh(VoxelRecipeDocument.Kind nextKind) {
        currentKind = nextKind;
        variants = new ArrayList<>(List.of(new VoxelRecipeDocument(nextKind)));
        currentDoc = variants.get(0);
        variantSelector.setVisible(false);
        fileNameField.setText("custom_" + nextKind.folderName);
        populateFromCurrentDoc();
    }

    private void populateFromCurrentDoc() {
        loading = true;
        try {
            ingTypeCombo.setSelectedItem(currentDoc.getIngredientType());
            ingCodeField.setText(currentDoc.getIngredientCode());
            ingVariantNameField.setText(currentDoc.getIngredientName());
            ingAllowedField.setText(String.join(", ", currentDoc.getAllowedVariants()));

            outTypeCombo.setSelectedItem(currentDoc.getOutputType());
            outCodeField.setText(currentDoc.getOutputCode());
            outStackSpinner.setValue(Math.max(1, currentDoc.getOutputStackSize()));
            recipeNameField.setText(currentDoc.getName());

            layers = currentDoc.extractLayers(currentKind);
            activeLayer = 0;
            updateLayerControls();
            previewArea.setText(currentDoc.toPrettyJson());
            previewArea.setCaretPosition(0);
            gridCanvas.repaint();
        } finally {
            loading = false;
        }
    }

    private void syncToDocument() {
        if (loading) return;
        List<String> allowed = Arrays.stream(ingAllowedField.getText().split(","))
                .map(String::trim)
                .filter(s -> !s.isBlank())
                .toList();
        currentDoc.setIngredient(
                String.valueOf(ingTypeCombo.getSelectedItem()),
                ingCodeField.getText(),
                ingVariantNameField.getText(),
                allowed
        );
        currentDoc.setOutput(
                String.valueOf(outTypeCombo.getSelectedItem()),
                outCodeField.getText(),
                ((Number) outStackSpinner.getValue()).intValue()
        );
        currentDoc.setName(recipeNameField.getText());
        currentDoc.setLayers(layers, currentKind);
        previewArea.setText(currentDoc.toPrettyJson());
        previewArea.setCaretPosition(0);
    }

    private void saveCurrentRecipe() {
        ModWorkspace ws = workspaceSupplier.get();
        if (ws == null) {
            JOptionPane.showMessageDialog(this, I18n.pick("Сначала откройте или создайте мод.", "Open or create a mod workspace first."));
            return;
        }
        syncToDocument();
        String name = fileNameField.getText().trim().replaceAll("[^a-zA-Z0-9_/-]", "");
        if (name.isBlank()) name = "recipe";
        Path targetDir = switch (currentKind) {
            case KNAPPING -> ws.getKnappingRecipesDir();
            case SMITHING -> ws.getSmithingRecipesDir();
            case CLAYFORMING -> ws.getClayformingRecipesDir();
        };
        Path target = targetDir.resolve(name + ".json");
        try {
            VoxelRecipeDocument.saveAll(target, variants);
            if (onWorkspaceChanged != null) onWorkspaceChanged.run();
            JOptionPane.showMessageDialog(this, I18n.pick("Воксельный рецепт сохранён: ", "Voxel recipe saved: ") + target.getFileName());
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Failed to save voxel recipe: " + ex.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void updateLayerControls() {
        boolean multi = currentKind.maxLayers > 1;
        layerLabel.setText(I18n.pick("Слой ", "Layer ") + (activeLayer + 1) + " / " + layers.size());
        prevLayerBtn.setEnabled(multi && activeLayer > 0);
        nextLayerBtn.setEnabled(multi && activeLayer < layers.size() - 1);
        addLayerBtn.setEnabled(multi && layers.size() < currentKind.maxLayers);
        dupLayerBtn.setEnabled(multi && layers.size() < currentKind.maxLayers);
        delLayerBtn.setEnabled(multi && layers.size() > 1);
        onionSkinCheck.setEnabled(multi);
    }

    private void applySampleBlade() {
        boolean[][] g0 = layers.get(activeLayer);
        for (boolean[] row : g0) Arrays.fill(row, false);
        int midR = g0.length / 2;
        int cols = g0[0].length;
        for (int c = 1; c < cols - 2; c++) {
            g0[midR][c] = true;
            if (midR - 1 >= 0 && c >= 2 && c < cols - 3) g0[midR - 1][c] = true;
            if (midR + 1 < g0.length && c >= 2 && c < cols - 4) g0[midR + 1][c] = true;
        }
        syncToDocument();
        gridCanvas.repaint();
    }

    public int getVoxelCount() {
        return currentDoc.countSolidVoxels();
    }

    private static JPanel rowPair(Component a, Component b) {
        JPanel p = new JPanel(new BorderLayout(4, 0));
        p.add(a, BorderLayout.WEST);
        p.add(b, BorderLayout.CENTER);
        return p;
    }

    private static void addRow(JPanel panel, GridBagConstraints g, int row, String label, Component comp) {
        g.gridx = 0; g.gridy = row; g.weightx = 0;
        panel.add(new JLabel(label), g);
        g.gridx = 1; g.weightx = 1.0;
        panel.add(comp, g);
    }

    private final class VoxelGridCanvas extends JPanel {
        private boolean dragValue = true;
        private boolean dragging = false;

        VoxelGridCanvas() {
            setOpaque(true);
            setBackground(VsTheme.BG_INPUT);
            setPreferredSize(new Dimension(380, 380));
            setCursor(Cursor.getPredefinedCursor(Cursor.CROSSHAIR_CURSOR));

            MouseAdapter ma = new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    dragging = true;
                    dragValue = !SwingUtilities.isRightMouseButton(e);
                    paintAt(e.getX(), e.getY(), dragValue);
                }

                @Override
                public void mouseDragged(MouseEvent e) {
                    if (dragging) {
                        paintAt(e.getX(), e.getY(), dragValue);
                    }
                }

                @Override
                public void mouseReleased(MouseEvent e) {
                    dragging = false;
                }
            };
            addMouseListener(ma);
            addMouseMotionListener(ma);
        }

        private void paintAt(int mx, int my, boolean value) {
            if (layers.isEmpty()) return;
            boolean[][] g = layers.get(activeLayer);
            int rows = g.length;
            int cols = g[0].length;
            int cellSize = Math.max(10, Math.min((getWidth() - 20) / cols, (getHeight() - 20) / rows));
            int ox = (getWidth() - cols * cellSize) / 2;
            int oy = (getHeight() - rows * cellSize) / 2;
            int c = (mx - ox) / cellSize;
            int r = (my - oy) / cellSize;
            if (r >= 0 && r < rows && c >= 0 && c < cols && g[r][c] != value) {
                g[r][c] = value;
                syncToDocument();
                repaint();
            }
        }

        @Override
        protected void paintComponent(Graphics gRaw) {
            super.paintComponent(gRaw);
            if (layers.isEmpty()) return;

            Graphics2D g2 = (Graphics2D) gRaw.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            boolean[][] grid = layers.get(activeLayer);
            boolean[][] prevLayer = (onionSkinCheck.isSelected() && activeLayer > 0) ? layers.get(activeLayer - 1) : null;
            int rows = grid.length;
            int cols = grid[0].length;
            int cellSize = Math.max(10, Math.min((getWidth() - 20) / cols, (getHeight() - 20) / rows));
            int ox = (getWidth() - cols * cellSize) / 2;
            int oy = (getHeight() - rows * cellSize) / 2;

            Color voxelFill = switch (currentKind) {
                case KNAPPING -> new Color(0x8C, 0x86, 0x7E);     // flint/stone grey
                case SMITHING -> new Color(0xD9, 0x8C, 0x3A);     // hot forged metal amber
                case CLAYFORMING -> new Color(0xB8, 0x6A, 0x45);  // warm raw clay terracotta
            };
            Color voxelBorder = voxelFill.brighter();

            for (int r = 0; r < rows; r++) {
                for (int c = 0; c < cols; c++) {
                    int x = ox + c * cellSize;
                    int y = oy + r * cellSize;

                    g2.setColor((r + c) % 2 == 0 ? new Color(0x22, 0x1E, 0x1A) : new Color(0x26, 0x22, 0x1E));
                    g2.fillRect(x, y, cellSize, cellSize);

                    // Onion-skin ghost of layer below
                    if (prevLayer != null && prevLayer[r][c] && !grid[r][c]) {
                        g2.setColor(new Color(voxelFill.getRed(), voxelFill.getGreen(), voxelFill.getBlue(), 65));
                        g2.fillRect(x + 2, y + 2, cellSize - 4, cellSize - 4);
                    }

                    if (grid[r][c]) {
                        g2.setColor(voxelFill);
                        g2.fillRoundRect(x + 1, y + 1, cellSize - 2, cellSize - 2, 4, 4);
                        g2.setColor(voxelBorder);
                        g2.drawRoundRect(x + 1, y + 1, cellSize - 2, cellSize - 2, 4, 4);
                    }

                    g2.setColor(new Color(0x3B, 0x33, 0x2B));
                    g2.drawRect(x, y, cellSize, cellSize);
                }
            }

            // Outer frame
            g2.setColor(VsTheme.ACCENT);
            g2.setStroke(new BasicStroke(1.5f));
            g2.drawRect(ox, oy, cols * cellSize, rows * cellSize);

            g2.dispose();
        }
    }
}
