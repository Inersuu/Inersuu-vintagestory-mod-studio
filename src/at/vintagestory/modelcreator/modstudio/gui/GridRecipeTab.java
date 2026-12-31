package at.vintagestory.modelcreator.modstudio.gui;

import at.vintagestory.modelcreator.modstudio.I18n;
import at.vintagestory.modelcreator.modstudio.catalog.ModAssetCatalog;
import at.vintagestory.modelcreator.modstudio.items.ItemDocument;
import at.vintagestory.modelcreator.modstudio.project.ModWorkspace;
import at.vintagestory.modelcreator.modstudio.recipes.GridRecipeDocument;

import javax.swing.*;
import java.awt.*;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.nio.file.Path;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Tab 8: Visual 3x3 Vintage Story grid recipe editor (recipes/grid/*.json).
 */
public class GridRecipeTab extends JPanel {

    private final Supplier<ModWorkspace> workspaceSupplier;
    private final Supplier<ItemDocument> activeItemSupplier;
    private final Runnable onWorkspaceChanged;
    private Consumer<ModAssetCatalog.CatalogEntry> onExternalAssetPicked;

    private final JTextField fileNameField = new JTextField("custom_recipe", 18);
    private final JComboBox<String> variantSelector = new JComboBox<>();
    private final JTextField[][] cells = new JTextField[3][3];
    private final boolean[][] cellIsTool = new boolean[3][3];
    private final int[][] cellToolCost = {{1, 1, 1}, {1, 1, 1}, {1, 1, 1}};
    private final int[][] cellQty = {{1, 1, 1}, {1, 1, 1}, {1, 1, 1}};
    private int selectedRow = 0;
    private int selectedCol = 0;

    private final JLabel selectedCellLabel = new JLabel();
    private final JCheckBox cellIsToolCheck = new JCheckBox(I18n.pick("Инструмент (isTool)", "Tool (isTool)"));
    private final JSpinner cellToolCostSpinner = new JSpinner(new SpinnerNumberModel(1, 1, 100, 1));
    private final JSpinner cellQtySpinner = new JSpinner(new SpinnerNumberModel(1, 1, 64, 1));

    private final JCheckBox shapelessCheck = new JCheckBox("shapeless");
    private final JComboBox<String> outputTypeCombo = new JComboBox<>(new String[]{"item", "block"});
    private final JTextField outputCodeField = new JTextField(20);
    private final JSpinner outputQtySpinner = new JSpinner(new SpinnerNumberModel(1, 1, 64, 1));
    private final JTextArea previewArea = new JTextArea(10, 36);
    private final JPanel gridWrapper;

    private java.util.List<GridRecipeDocument> recipeVariants = new java.util.ArrayList<>(java.util.List.of(new GridRecipeDocument()));
    private int activeVariantIndex = 0;
    private GridRecipeDocument currentRecipe = recipeVariants.get(0);
    private boolean loading = false;

    public GridRecipeTab(
            Supplier<ModWorkspace> workspaceSupplier,
            Supplier<ItemDocument> activeItemSupplier,
            Runnable onWorkspaceChanged
    ) {
        this.workspaceSupplier = workspaceSupplier;
        this.activeItemSupplier = activeItemSupplier;
        this.onWorkspaceChanged = onWorkspaceChanged;

        setLayout(new BorderLayout(8, 8));
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        JPanel top = new JPanel();
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));

        JPanel row1 = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        row1.add(new JLabel(I18n.pick("Файл рецепта:", "Recipe File:")));
        row1.add(fileNameField);
        row1.add(new JLabel(".json"));
        variantSelector.setVisible(false);
        variantSelector.addActionListener(e -> {
            if (!loading) {
                int idx = variantSelector.getSelectedIndex();
                if (idx >= 0 && idx < recipeVariants.size()) {
                    activeVariantIndex = idx;
                    currentRecipe = recipeVariants.get(idx);
                    populateUiFromCurrentRecipe();
                }
            }
        });
        row1.add(variantSelector);

        JButton newRecipeBtn = new JButton(I18n.pick("+ Новый рецепт", "+ New Recipe"));
        JButton saveRecipeBtn = new JButton(I18n.pick("Сохранить рецепт", "Save Recipe"));
        VsTheme.styleAccentButton(saveRecipeBtn);
        row1.add(newRecipeBtn);
        row1.add(saveRecipeBtn);

        JPanel row2 = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        row2.add(shapelessCheck);
        JButton useItemOutBtn = new JButton(I18n.pick("Текущий предмет на выход", "Use Active Item as Output"));
        JButton clearGridBtn = new JButton(I18n.pick("Очистить сетку", "Clear Grid"));
        row2.add(useItemOutBtn);
        row2.add(clearGridBtn);

        top.add(row1);
        top.add(row2);
        add(top, BorderLayout.NORTH);

        // 3x3 Crafting Grid
        gridWrapper = new JPanel(new BorderLayout(6, 6));
        gridWrapper.setBorder(BorderFactory.createTitledBorder(
                I18n.pick("Сетка крафта 3×3 (укажите код предмета, напр. game:stick или block:game:planks-*)",
                        "3×3 Crafting Grid (enter code, e.g. game:stick or block:game:planks-*)")));

        JPanel gridPanel = new JPanel(new GridLayout(3, 3, 6, 6));
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 3; c++) {
                final int row = r;
                final int col = c;
                JTextField tf = new JTextField(14);
                tf.setToolTipText(I18n.pick("Начните ввод для автопоиска (ваниль + моды); префикс block: для блока", "Type to search vanilla & mod items/blocks; block: prefix for blocks"));
                tf.getDocument().addDocumentListener(SimpleDocListener.of(() -> {
                    if (row == selectedRow && col == selectedCol) {
                        syncCellOptionsUi();
                    }
                    rebuildPreview();
                }));
                tf.addFocusListener(new FocusAdapter() {
                    @Override
                    public void focusGained(FocusEvent e) {
                        selectedRow = row;
                        selectedCol = col;
                        syncCellOptionsUi();
                    }
                });
                AssetAutoComplete.attach(tf, true, entry -> {
                    selectedRow = row;
                    selectedCol = col;
                    syncCellOptionsUi();
                    rebuildPreview();
                    if (onExternalAssetPicked != null) onExternalAssetPicked.accept(entry);
                });
                cells[r][c] = tf;
                gridPanel.add(tf);
            }
        }
        gridWrapper.add(gridPanel, BorderLayout.CENTER);

        AssetAutoComplete.attach(outputCodeField, false, entry -> {
            outputTypeCombo.setSelectedItem(entry.type());
            rebuildPreview();
            if (onExternalAssetPicked != null) onExternalAssetPicked.accept(entry);
        });

        JPanel cellOptionsRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        cellOptionsRow.setBorder(BorderFactory.createTitledBorder(I18n.pick("Параметры выбранной ячейки", "Selected Cell Options")));
        cellOptionsRow.add(selectedCellLabel);
        cellOptionsRow.add(cellIsToolCheck);
        cellOptionsRow.add(new JLabel(I18n.pick("Трата прочности:", "Durability Cost:")));
        cellOptionsRow.add(cellToolCostSpinner);
        cellOptionsRow.add(new JLabel(I18n.pick("Кол-во:", "Qty:")));
        cellOptionsRow.add(cellQtySpinner);

        JPanel outputRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        outputRow.setBorder(BorderFactory.createTitledBorder(I18n.pick("Результат крафта (output)", "Output")));
        outputRow.add(new JLabel("Type:"));
        outputRow.add(outputTypeCombo);
        outputRow.add(new JLabel("Code:"));
        outputRow.add(outputCodeField);
        outputRow.add(new JLabel("Qty:"));
        outputRow.add(outputQtySpinner);

        JPanel southPanel = new JPanel();
        southPanel.setLayout(new BoxLayout(southPanel, BoxLayout.Y_AXIS));
        southPanel.add(cellOptionsRow);
        southPanel.add(outputRow);
        gridWrapper.add(southPanel, BorderLayout.SOUTH);

        cellIsToolCheck.addActionListener(e -> {
            if (loading) return;
            cellIsTool[selectedRow][selectedCol] = cellIsToolCheck.isSelected();
            syncCellOptionsUi();
            rebuildPreview();
        });
        cellToolCostSpinner.addChangeListener(e -> {
            if (loading) return;
            cellToolCost[selectedRow][selectedCol] = ((Number) cellToolCostSpinner.getValue()).intValue();
            rebuildPreview();
        });
        cellQtySpinner.addChangeListener(e -> {
            if (loading) return;
            cellQty[selectedRow][selectedCol] = ((Number) cellQtySpinner.getValue()).intValue();
            rebuildPreview();
        });

        previewArea.setEditable(false);
        previewArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        JScrollPane previewScroll = new JScrollPane(previewArea);
        previewScroll.setBorder(BorderFactory.createTitledBorder("Recipe JSON Preview"));

        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, gridWrapper, previewScroll);
        split.setResizeWeight(0.5);
        add(split, BorderLayout.CENTER);

        shapelessCheck.addActionListener(e -> rebuildPreview());
        outputTypeCombo.addActionListener(e -> rebuildPreview());
        outputCodeField.getDocument().addDocumentListener(SimpleDocListener.of(this::rebuildPreview));
        outputQtySpinner.addChangeListener(e -> rebuildPreview());

        useItemOutBtn.addActionListener(e -> {
            ItemDocument item = activeItemSupplier.get();
            ModWorkspace ws = workspaceSupplier.get();
            if (item != null && !item.getCode().isBlank()) {
                String prefix = ws != null ? ws.getModId() + ":" : "";
                outputTypeCombo.setSelectedItem("item");
                outputCodeField.setText(prefix + item.getCode());
                fileNameField.setText(item.getCode());
                rebuildPreview();
            }
        });

        clearGridBtn.addActionListener(e -> {
            loading = true;
            try {
                resetCellStates();
                for (int r = 0; r < 3; r++) {
                    for (int c = 0; c < 3; c++) {
                        cells[r][c].setText("");
                    }
                }
                syncCellOptionsUi();
            } finally {
                loading = false;
            }
            rebuildPreview();
        });

        newRecipeBtn.addActionListener(e -> createNewRecipe());
        saveRecipeBtn.addActionListener(e -> saveCurrentRecipe());
        syncCellOptionsUi();
        rebuildPreview();
    }

    public void setOnExternalAssetPicked(Consumer<ModAssetCatalog.CatalogEntry> callback) {
        this.onExternalAssetPicked = callback;
    }

    public JComponent getGridComponent() {
        return gridWrapper;
    }

    public void loadRecipeFile(Path file) {
        try {
            recipeVariants = GridRecipeDocument.loadAll(file);
            activeVariantIndex = 0;
            currentRecipe = recipeVariants.get(0);

            ModWorkspace ws = workspaceSupplier.get();
            String relName;
            if (ws != null) {
                relName = ws.toAssetPath(file, ws.getGridRecipesDir(), ".json");
            } else {
                relName = file.getFileName().toString();
                if (relName.endsWith(".json")) relName = relName.substring(0, relName.length() - 5);
            }

            loading = true;
            try {
                fileNameField.setText(relName);
                variantSelector.removeAllItems();
                if (recipeVariants.size() > 1) {
                    for (int i = 0; i < recipeVariants.size(); i++) {
                        variantSelector.addItem(I18n.pick("Вариант ", "Variant ") + (i + 1) + "/" + recipeVariants.size());
                    }
                    variantSelector.setSelectedIndex(0);
                    variantSelector.setVisible(true);
                } else {
                    variantSelector.setVisible(false);
                }
            } finally {
                loading = false;
            }

            populateUiFromCurrentRecipe();
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Failed to open recipe: " + ex.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void populateUiFromCurrentRecipe() {
        loading = true;
        try {
            shapelessCheck.setSelected(currentRecipe.isShapeless());
            outputTypeCombo.setSelectedItem(currentRecipe.getOutputType());
            outputCodeField.setText(currentRecipe.getOutputCode());
            outputQtySpinner.setValue(currentRecipe.getOutputQuantity());

            String[][] grid = currentRecipe.extractGrid3x3();
            GridRecipeDocument.IngredientSpec[][] specs = currentRecipe.extractGridSpecs3x3();
            resetCellStates();
            for (int r = 0; r < 3; r++) {
                for (int c = 0; c < 3; c++) {
                    cells[r][c].setText(grid[r][c] != null ? grid[r][c] : "");
                    GridRecipeDocument.IngredientSpec spec = specs[r][c];
                    if (spec != null) {
                        cellIsTool[r][c] = spec.isTool();
                        cellToolCost[r][c] = Math.max(1, spec.toolDurabilityCost());
                        cellQty[r][c] = Math.max(1, spec.quantity());
                    }
                }
            }
            syncCellOptionsUi();
            previewArea.setText(currentRecipe.toPrettyJson());
            previewArea.setCaretPosition(0);
        } finally {
            loading = false;
        }
    }

    private void resetCellStates() {
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 3; c++) {
                cellIsTool[r][c] = false;
                cellToolCost[r][c] = 1;
                cellQty[r][c] = 1;
            }
        }
    }

    private void syncCellOptionsUi() {
        boolean prevLoading = loading;
        loading = true;
        try {
            String text = cells[selectedRow][selectedCol].getText().trim();
            String labelText = I18n.pick("Ячейка [", "Cell [") + (selectedRow + 1) + "," + (selectedCol + 1) + "]: "
                    + (text.isEmpty() ? "—" : text);
            selectedCellLabel.setText(labelText);

            boolean isTool = cellIsTool[selectedRow][selectedCol];
            cellIsToolCheck.setSelected(isTool);
            cellToolCostSpinner.setValue(Math.max(1, cellToolCost[selectedRow][selectedCol]));
            cellQtySpinner.setValue(Math.max(1, cellQty[selectedRow][selectedCol]));
            cellToolCostSpinner.setEnabled(isTool);
            cellQtySpinner.setEnabled(!isTool);
        } finally {
            loading = prevLoading;
        }
    }

    public void setCellTool(int r, int c, boolean isTool, int durabilityCost) {
        selectedRow = r;
        selectedCol = c;
        cellIsTool[r][c] = isTool;
        cellToolCost[r][c] = Math.max(1, durabilityCost);
        syncCellOptionsUi();
        rebuildPreview();
    }

    public boolean isCellTool(int r, int c) {
        return cellIsTool[r][c];
    }

    public int getCellToolCost(int r, int c) {
        return cellToolCost[r][c];
    }

    public String getCellText(int r, int c) {
        return cells[r][c].getText();
    }

    public String getOutputCodeText() {
        return outputCodeField.getText();
    }

    public String getFileNameText() {
        return fileNameField.getText();
    }

    public boolean isVariantSelectorVisible() {
        return variantSelector.isVisible();
    }

    public void createNewRecipe() {
        recipeVariants = new java.util.ArrayList<>(java.util.List.of(new GridRecipeDocument()));
        activeVariantIndex = 0;
        currentRecipe = recipeVariants.get(0);

        loading = true;
        try {
            variantSelector.removeAllItems();
            variantSelector.setVisible(false);
            fileNameField.setText("new_recipe");
            shapelessCheck.setSelected(false);
            outputTypeCombo.setSelectedItem("item");
            outputCodeField.setText("");
            outputQtySpinner.setValue(1);
            resetCellStates();
            selectedRow = 0;
            selectedCol = 0;
            for (int r = 0; r < 3; r++) {
                for (int c = 0; c < 3; c++) {
                    cells[r][c].setText("");
                }
            }
            syncCellOptionsUi();
        } finally {
            loading = false;
        }

        rebuildPreview();
        fileNameField.requestFocusInWindow();
        fileNameField.selectAll();
    }

    private void rebuildPreview() {
        if (loading) return;
        String[][] grid = new String[3][3];
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 3; c++) {
                grid[r][c] = cells[r][c].getText();
            }
        }
        currentRecipe.setShapeless(shapelessCheck.isSelected());
        currentRecipe.applyGridSpecs(grid, cellIsTool, cellToolCost, cellQty);
        currentRecipe.setOutput(
                String.valueOf(outputTypeCombo.getSelectedItem()),
                outputCodeField.getText(),
                ((Number) outputQtySpinner.getValue()).intValue()
        );
        previewArea.setText(currentRecipe.toPrettyJson());
        previewArea.setCaretPosition(0);
    }

    public void saveCurrentRecipe() {
        ModWorkspace ws = workspaceSupplier.get();
        if (ws == null) {
            JOptionPane.showMessageDialog(this, I18n.pick("Сначала откройте или создайте мод.", "Open or create a mod workspace first."));
            return;
        }
        rebuildPreview();
        String name = fileNameField.getText().trim().replaceAll("[^a-zA-Z0-9_/-]", "");
        if (name.isBlank()) name = "recipe";
        Path target = ws.getGridRecipesDir().resolve(name + ".json");
        try {
            GridRecipeDocument.saveAll(target, recipeVariants);
            if (onWorkspaceChanged != null) onWorkspaceChanged.run();
            JOptionPane.showMessageDialog(this, I18n.pick("Рецепт сохранён: ", "Recipe saved: ") + target.getFileName());
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Failed to save recipe: " + ex.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
        }
    }
}
