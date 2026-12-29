package at.vintagestory.modelcreator.modstudio.gui;

import at.vintagestory.modelcreator.modstudio.I18n;
import at.vintagestory.modelcreator.modstudio.catalog.ModAssetCatalog;
import at.vintagestory.modelcreator.modstudio.project.ModWorkspace;
import at.vintagestory.modelcreator.modstudio.recipes.AlloyRecipeDocument;
import at.vintagestory.modelcreator.modstudio.recipes.BarrelRecipeDocument;
import at.vintagestory.modelcreator.modstudio.recipes.CookingRecipeDocument;

import javax.swing.*;
import javax.swing.table.AbstractTableModel;
import java.awt.*;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Special Recipes Editor tab containing three sub-tabs:
 * - Alloy (recipes/alloy/*.json)
 * - Barrel (recipes/barrel/*.json)
 * - Cooking Pot (recipes/cooking/*.json)
 */
public class SpecialRecipesTab extends JPanel {

    private final Supplier<ModWorkspace> workspaceSupplier;
    private final Runnable onWorkspaceChanged;
    private Consumer<ModAssetCatalog.CatalogEntry> onExternalAssetPicked;

    private final JTabbedPane innerTabs = new JTabbedPane();
    private final AlloyPanel alloyPanel;
    private final BarrelPanel barrelPanel;
    private final CookingPanel cookingPanel;

    public SpecialRecipesTab(
            Supplier<ModWorkspace> workspaceSupplier,
            Runnable onWorkspaceChanged
    ) {
        this.workspaceSupplier = workspaceSupplier;
        this.onWorkspaceChanged = onWorkspaceChanged;

        setLayout(new BorderLayout());
        setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));

        this.alloyPanel = new AlloyPanel();
        this.barrelPanel = new BarrelPanel();
        this.cookingPanel = new CookingPanel();

        innerTabs.addTab(I18n.pick("Сплавы (Alloy)", "Alloy"), alloyPanel);
        innerTabs.addTab(I18n.pick("Бочка (Barrel)", "Barrel"), barrelPanel);
        innerTabs.addTab(I18n.pick("Котелок (Cooking)", "Cooking Pot"), cookingPanel);

        add(innerTabs, BorderLayout.CENTER);
    }

    public void openAlloyFile(Path path) {
        if (path == null) return;
        innerTabs.setSelectedIndex(0);
        alloyPanel.openFile(path);
    }

    public void openBarrelFile(Path path) {
        if (path == null) return;
        innerTabs.setSelectedIndex(1);
        barrelPanel.openFile(path);
    }

    public void openCookingFile(Path path) {
        if (path == null) return;
        innerTabs.setSelectedIndex(2);
        cookingPanel.openFile(path);
    }

    public void selectAlloySubTab() {
        innerTabs.setSelectedIndex(0);
    }

    public void selectBarrelSubTab() {
        innerTabs.setSelectedIndex(1);
    }

    public void selectCookingSubTab() {
        innerTabs.setSelectedIndex(2);
    }

    public JComponent getAlloyIngredientsComponent() {
        return alloyPanel.ingredientsBox;
    }

    public JComponent getAlloyOutputComponent() {
        return alloyPanel.outputForm;
    }

    public JComponent getBarrelControlsComponent() {
        return barrelPanel.controlsPanel;
    }

    public JComponent getCookingControlsComponent() {
        return cookingPanel.controlsScroll;
    }

    public void setOnExternalAssetPicked(Consumer<ModAssetCatalog.CatalogEntry> listener) {
        this.onExternalAssetPicked = listener;
    }

    private void notifyExternalAssetPicked(ModAssetCatalog.CatalogEntry entry) {
        if (entry != null && onExternalAssetPicked != null) {
            onExternalAssetPicked.accept(entry);
        }
    }

    // ===== Safe Spinner Clamping & Layout Helpers =====

    private static void setSpinnerInt(JSpinner spinner, int value) {
        SpinnerNumberModel model = (SpinnerNumberModel) spinner.getModel();
        int min = model.getMinimum() instanceof Number n ? n.intValue() : Integer.MIN_VALUE;
        int max = model.getMaximum() instanceof Number n ? n.intValue() : Integer.MAX_VALUE;
        spinner.setValue(Math.max(min, Math.min(max, value)));
    }

    private static void setSpinnerDouble(JSpinner spinner, double value) {
        SpinnerNumberModel model = (SpinnerNumberModel) spinner.getModel();
        double min = model.getMinimum() instanceof Number n ? n.doubleValue() : -Double.MAX_VALUE;
        double max = model.getMaximum() instanceof Number n ? n.doubleValue() : Double.MAX_VALUE;
        double safe = Double.isFinite(value) ? value : min;
        spinner.setValue(Math.max(min, Math.min(max, safe)));
    }

    private static String sanitizeFileName(String raw, String fallback) {
        if (raw == null) return fallback;
        String clean = raw.trim().replace('\\', '/');
        clean = clean.replace("..", "");
        clean = clean.replaceAll("[^a-zA-Z0-9_/-]", "");
        clean = clean.replaceAll("/+", "/");
        clean = clean.replaceAll("^/+|/+$", "");
        return clean.isBlank() ? fallback : clean;
    }

    private static JPanel pair(Component west, Component center) {
        JPanel p = new JPanel(new BorderLayout(4, 0));
        p.add(west, BorderLayout.WEST);
        p.add(center, BorderLayout.CENTER);
        return p;
    }

    private static void addFormRow(JPanel panel, GridBagConstraints g, int row, String label, Component comp) {
        g.gridx = 0;
        g.gridy = row;
        g.weightx = 0;
        panel.add(new JLabel(label), g);
        g.gridx = 1;
        g.weightx = 1.0;
        panel.add(comp, g);
    }

    private static JTextArea createJsonPreviewArea() {
        JTextArea area = new JTextArea(12, 34);
        area.setEditable(false);
        area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        return area;
    }

    // =========================================================================
    // SUB-TAB 1: ALLOY RECIPES (recipes/alloy/*.json)
    // =========================================================================

    private final class AlloyPanel extends JPanel {

        private List<AlloyRecipeDocument> variants = new ArrayList<>(List.of(new AlloyRecipeDocument()));
        private AlloyRecipeDocument currentDoc = variants.get(0);
        private final List<AlloyRecipeDocument.AlloyIngredient> ingredients = new ArrayList<>();
        private boolean loading = false;
        private boolean updatingRow = false;

        private final JTextField fileNameField = new JTextField("tinbronze", 16);
        private final JComboBox<String> variantSelector = new JComboBox<>();

        private final AlloyTableModel tableModel = new AlloyTableModel();
        private final JTable ingTable = new JTable(tableModel);

        private final JComboBox<String> ingTypeCombo = new JComboBox<>(new String[]{"item", "block"});
        private final JTextField ingCodeField = new JTextField(18);
        private final JSpinner minRatioSpinner = new JSpinner(new SpinnerNumberModel(0.50, 0.00, 1.00, 0.01));
        private final JSpinner maxRatioSpinner = new JSpinner(new SpinnerNumberModel(0.50, 0.00, 1.00, 0.01));
        private final JLabel ratioSumLabel = new JLabel(" ");

        private final JComboBox<String> outTypeCombo = new JComboBox<>(new String[]{"item", "block"});
        private final JTextField outCodeField = new JTextField(18);
        private final JSpinner outStackSpinner = new JSpinner(new SpinnerNumberModel(1, 1, 9999, 1));

        private final JTextArea previewArea = createJsonPreviewArea();
        private final JPanel ingredientsBox;
        private final JPanel outputForm;

        AlloyPanel() {
            setLayout(new BorderLayout(8, 8));
            setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));

            // Top bar
            JPanel topBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
            topBar.add(new JLabel(I18n.pick("Файл:", "File:")));
            topBar.add(fileNameField);
            topBar.add(new JLabel(".json"));
            variantSelector.setVisible(false);
            topBar.add(variantSelector);

            topBar.add(new JLabel(I18n.pick("Пресеты:", "Presets:")));
            JButton tinBronzeBtn = new JButton(I18n.pick("Оловянная бронза", "Tin Bronze"));
            JButton bismuthBronzeBtn = new JButton(I18n.pick("Висмутовая бронза", "Bismuth Bronze"));
            JButton electrumBtn = new JButton(I18n.pick("Электрум", "Electrum"));
            JButton saveBtn = new JButton(I18n.pick("Сохранить", "Save"));
            VsTheme.styleAccentButton(saveBtn);

            topBar.add(tinBronzeBtn);
            topBar.add(bismuthBronzeBtn);
            topBar.add(electrumBtn);
            topBar.add(saveBtn);
            add(topBar, BorderLayout.NORTH);

            // Left editor panel
            JPanel leftPanel = new JPanel(new BorderLayout(6, 6));

            ingTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
            ingTable.setRowHeight(24);
            JScrollPane tableScroll = new JScrollPane(ingTable);
            tableScroll.setPreferredSize(new Dimension(420, 150));

            ingredientsBox = new JPanel(new BorderLayout(4, 4));
            JPanel tableBox = ingredientsBox;
            tableBox.setBorder(BorderFactory.createTitledBorder(I18n.pick("Металлы / Ингредиенты сплава", "Alloy Ingredients")));
            tableBox.add(tableScroll, BorderLayout.CENTER);

            JPanel tableActions = new JPanel(new BorderLayout(6, 4));
            JPanel btnRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
            JButton addIngBtn = new JButton(I18n.pick("+ Добавить", "+ Add"));
            JButton removeIngBtn = new JButton(I18n.pick("Удалить", "Remove"));
            btnRow.add(addIngBtn);
            btnRow.add(removeIngBtn);
            tableActions.add(btnRow, BorderLayout.WEST);

            ratioSumLabel.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
            ratioSumLabel.setBorder(BorderFactory.createEmptyBorder(0, 6, 0, 6));
            tableActions.add(ratioSumLabel, BorderLayout.CENTER);
            tableBox.add(tableActions, BorderLayout.SOUTH);

            // Selected ingredient + output forms
            JPanel formsPanel = new JPanel();
            formsPanel.setLayout(new BoxLayout(formsPanel, BoxLayout.Y_AXIS));

            JPanel ingForm = new JPanel(new GridBagLayout());
            ingForm.setBorder(BorderFactory.createTitledBorder(I18n.pick("Редактор выбранного ингредиента", "Selected Ingredient Editor")));
            GridBagConstraints g = new GridBagConstraints();
            g.insets = new Insets(3, 4, 3, 4);
            g.fill = GridBagConstraints.HORIZONTAL;
            g.anchor = GridBagConstraints.WEST;

            addFormRow(ingForm, g, 0, I18n.pick("Ингредиент:", "Ingredient:"), pair(ingTypeCombo, ingCodeField));
            JPanel ratioPair = new JPanel(new GridLayout(1, 2, 8, 0));
            ratioPair.add(pair(new JLabel("minRatio: "), minRatioSpinner));
            ratioPair.add(pair(new JLabel("maxRatio: "), maxRatioSpinner));
            addFormRow(ingForm, g, 1, I18n.pick("Доли (0..1):", "Ratios (0..1):"), ratioPair);

            outputForm = new JPanel(new GridBagLayout());
            JPanel outForm = outputForm;
            outForm.setBorder(BorderFactory.createTitledBorder(I18n.pick("Результат сплава (output)", "Alloy Output")));
            GridBagConstraints og = new GridBagConstraints();
            og.insets = new Insets(3, 4, 3, 4);
            og.fill = GridBagConstraints.HORIZONTAL;
            og.anchor = GridBagConstraints.WEST;

            addFormRow(outForm, og, 0, I18n.pick("Результат:", "Output:"), pair(outTypeCombo, outCodeField));
            addFormRow(outForm, og, 1, I18n.pick("Количество (stackSize):", "Stack Size:"), outStackSpinner);

            formsPanel.add(ingForm);
            formsPanel.add(Box.createVerticalStrut(6));
            formsPanel.add(outForm);

            leftPanel.add(tableBox, BorderLayout.CENTER);
            leftPanel.add(formsPanel, BorderLayout.SOUTH);

            // Right JSON preview
            JScrollPane jsonScroll = new JScrollPane(previewArea);
            jsonScroll.setBorder(BorderFactory.createTitledBorder(
                    I18n.pick("JSON рецепта сплава (живой)", "Alloy Recipe JSON Preview")));

            JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, leftPanel, jsonScroll);
            split.setResizeWeight(0.56);
            add(split, BorderLayout.CENTER);

            // Autocomplete
            AssetAutoComplete.attach(ingCodeField, false, entry -> {
                ingTypeCombo.setSelectedItem(entry.type());
                commitSelectedIngredientEdit();
                notifyExternalAssetPicked(entry);
            });
            AssetAutoComplete.attach(outCodeField, false, entry -> {
                outTypeCombo.setSelectedItem(entry.type());
                syncToDocument();
                notifyExternalAssetPicked(entry);
            });

            // Listeners
            variantSelector.addActionListener(e -> {
                if (loading) return;
                int idx = variantSelector.getSelectedIndex();
                if (idx >= 0 && idx < variants.size()) {
                    currentDoc = variants.get(idx);
                    populateFromCurrentDoc();
                }
            });

            ingTable.getSelectionModel().addListSelectionListener(e -> {
                if (!e.getValueIsAdjusting()) {
                    loadSelectedIngredientToForm();
                }
            });

            ingTypeCombo.addActionListener(e -> commitSelectedIngredientEdit());
            ingCodeField.getDocument().addDocumentListener(SimpleDocListener.of(this::commitSelectedIngredientEdit));
            minRatioSpinner.addChangeListener(e -> commitSelectedIngredientEdit());
            maxRatioSpinner.addChangeListener(e -> commitSelectedIngredientEdit());

            outTypeCombo.addActionListener(e -> syncToDocument());
            outCodeField.getDocument().addDocumentListener(SimpleDocListener.of(this::syncToDocument));
            outStackSpinner.addChangeListener(e -> syncToDocument());

            addIngBtn.addActionListener(e -> {
                ingredients.add(new AlloyRecipeDocument.AlloyIngredient("item", "game:ingot-copper", 0.10, 0.20));
                int newRow = ingredients.size() - 1;
                tableModel.fireTableRowsInserted(newRow, newRow);
                ingTable.setRowSelectionInterval(newRow, newRow);
                syncToDocument();
            });

            removeIngBtn.addActionListener(e -> {
                int row = ingTable.getSelectedRow();
                if (row >= 0 && row < ingredients.size()) {
                    ingredients.remove(row);
                    tableModel.fireTableRowsDeleted(row, row);
                    if (!ingredients.isEmpty()) {
                        int next = Math.min(row, ingredients.size() - 1);
                        ingTable.setRowSelectionInterval(next, next);
                    } else {
                        loadSelectedIngredientToForm();
                    }
                    syncToDocument();
                }
            });

            tinBronzeBtn.addActionListener(e -> applyPresetTinBronze());
            bismuthBronzeBtn.addActionListener(e -> applyPresetBismuthBronze());
            electrumBtn.addActionListener(e -> applyPresetElectrum());
            saveBtn.addActionListener(e -> saveCurrentRecipe());

            applyPresetTinBronze();
        }

        void openFile(Path path) {
            try {
                variants = AlloyRecipeDocument.loadAll(path);
                currentDoc = variants.get(0);

                ModWorkspace ws = workspaceSupplier.get();
                String relName = ws != null
                        ? ws.toAssetPath(path, ws.getAlloyRecipesDir(), ".json")
                        : path.getFileName().toString().replaceFirst("\\.json$", "");

                loading = true;
                try {
                    fileNameField.setText(relName);
                    refreshVariantSelector();
                } finally {
                    loading = false;
                }
                populateFromCurrentDoc();
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(
                        this,
                        I18n.pick("Не удалось открыть рецепт сплава: ", "Failed to open alloy recipe: ") + ex.getMessage(),
                        I18n.pick("Ошибка", "Error"),
                        JOptionPane.ERROR_MESSAGE
                );
            }
        }

        private void refreshVariantSelector() {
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
        }

        private void applyPreset(String fileName, List<AlloyRecipeDocument.AlloyIngredient> presetIngs, String outCode, int stackSize) {
            AlloyRecipeDocument doc = new AlloyRecipeDocument();
            doc.setIngredients(presetIngs);
            doc.setOutput("item", outCode, stackSize);
            variants = new ArrayList<>(List.of(doc));
            currentDoc = doc;

            loading = true;
            try {
                fileNameField.setText(fileName);
                refreshVariantSelector();
            } finally {
                loading = false;
            }
            populateFromCurrentDoc();
        }

        private void applyPresetTinBronze() {
            applyPreset("tinbronze", List.of(
                    new AlloyRecipeDocument.AlloyIngredient("item", "game:ingot-copper", 0.88, 0.92),
                    new AlloyRecipeDocument.AlloyIngredient("item", "game:ingot-tin", 0.08, 0.12)
            ), "game:ingot-tinbronze", 1);
        }

        private void applyPresetBismuthBronze() {
            applyPreset("bismuthbronze", List.of(
                    new AlloyRecipeDocument.AlloyIngredient("item", "game:ingot-copper", 0.50, 0.70),
                    new AlloyRecipeDocument.AlloyIngredient("item", "game:ingot-zinc", 0.20, 0.30),
                    new AlloyRecipeDocument.AlloyIngredient("item", "game:ingot-bismuth", 0.10, 0.20)
            ), "game:ingot-bismuthbronze", 1);
        }

        private void applyPresetElectrum() {
            applyPreset("electrum", List.of(
                    new AlloyRecipeDocument.AlloyIngredient("item", "game:ingot-gold", 0.40, 0.60),
                    new AlloyRecipeDocument.AlloyIngredient("item", "game:ingot-silver", 0.40, 0.60)
            ), "game:ingot-electrum", 1);
        }

        private void populateFromCurrentDoc() {
            loading = true;
            try {
                ingredients.clear();
                ingredients.addAll(currentDoc.getIngredients());
                tableModel.fireTableDataChanged();

                outTypeCombo.setSelectedItem(currentDoc.getOutputType());
                outCodeField.setText(currentDoc.getOutputCode());
                setSpinnerInt(outStackSpinner, currentDoc.getOutputStackSize());

                if (!ingredients.isEmpty()) {
                    ingTable.setRowSelectionInterval(0, 0);
                }
                loadSelectedIngredientToForm();
                updateRatioIndicator();
                previewArea.setText(currentDoc.toPrettyJson());
                previewArea.setCaretPosition(0);
            } finally {
                loading = false;
            }
        }

        private void loadSelectedIngredientToForm() {
            updatingRow = true;
            try {
                int row = ingTable.getSelectedRow();
                boolean hasRow = row >= 0 && row < ingredients.size();
                ingTypeCombo.setEnabled(hasRow);
                ingCodeField.setEnabled(hasRow);
                minRatioSpinner.setEnabled(hasRow);
                maxRatioSpinner.setEnabled(hasRow);
                if (hasRow) {
                    AlloyRecipeDocument.AlloyIngredient ing = ingredients.get(row);
                    ingTypeCombo.setSelectedItem(ing.type());
                    ingCodeField.setText(ing.code());
                    setSpinnerDouble(minRatioSpinner, ing.minRatio());
                    setSpinnerDouble(maxRatioSpinner, ing.maxRatio());
                } else {
                    ingTypeCombo.setSelectedItem("item");
                    ingCodeField.setText("");
                    setSpinnerDouble(minRatioSpinner, 0.0);
                    setSpinnerDouble(maxRatioSpinner, 0.0);
                }
            } finally {
                updatingRow = false;
            }
        }

        private void commitSelectedIngredientEdit() {
            if (loading || updatingRow) return;
            int row = ingTable.getSelectedRow();
            if (row < 0 || row >= ingredients.size()) return;
            AlloyRecipeDocument.AlloyIngredient updated = new AlloyRecipeDocument.AlloyIngredient(
                    String.valueOf(ingTypeCombo.getSelectedItem()),
                    ingCodeField.getText(),
                    ((Number) minRatioSpinner.getValue()).doubleValue(),
                    ((Number) maxRatioSpinner.getValue()).doubleValue()
            );
            ingredients.set(row, updated);
            tableModel.fireTableRowsUpdated(row, row);
            syncToDocument();
        }

        private void syncToDocument() {
            if (loading) return;
            currentDoc.setIngredients(ingredients);
            currentDoc.setOutput(
                    String.valueOf(outTypeCombo.getSelectedItem()),
                    outCodeField.getText(),
                    ((Number) outStackSpinner.getValue()).intValue()
            );
            updateRatioIndicator();
            previewArea.setText(currentDoc.toPrettyJson());
            previewArea.setCaretPosition(0);
        }

        private void updateRatioIndicator() {
            if (ingredients.isEmpty()) {
                ratioSumLabel.setForeground(VsTheme.TEXT_MUTED);
                ratioSumLabel.setText(I18n.pick("Добавьте ингредиенты сплава", "Add alloy ingredients"));
                return;
            }
            double sumMin = 0.0;
            double sumMax = 0.0;
            boolean badBounds = false;
            for (AlloyRecipeDocument.AlloyIngredient ing : ingredients) {
                sumMin += ing.minRatio();
                sumMax += ing.maxRatio();
                if (ing.minRatio() > ing.maxRatio() + 1e-6) {
                    badBounds = true;
                }
            }
            String range = String.format(Locale.ROOT, "%.2f .. %.2f", sumMin, sumMax);
            if (badBounds) {
                ratioSumLabel.setForeground(new Color(0xE0, 0x7A, 0x5F));
                ratioSumLabel.setText(I18n.pick("⚠ minRatio > maxRatio (сумма: ", "⚠ minRatio > maxRatio (sum: ") + range + ")");
            } else if (sumMin <= 1.0001 && sumMax >= 0.9999) {
                ratioSumLabel.setForeground(new Color(0x7B, 0xC9, 0x6F));
                ratioSumLabel.setText(I18n.pick("✓ Сумма долей: ", "✓ Ratio sum: ") + range + I18n.pick(" (1.00 OK)", " (1.00 OK)"));
            } else {
                ratioSumLabel.setForeground(new Color(0xE6, 0xA2, 0x3C));
                ratioSumLabel.setText(I18n.pick("⚠ Сумма долей: ", "⚠ Ratio sum: ") + range + I18n.pick(" (1.00 вне диапазона)", " (1.00 out of range)"));
            }
        }

        private void saveCurrentRecipe() {
            ModWorkspace ws = workspaceSupplier.get();
            if (ws == null) {
                JOptionPane.showMessageDialog(this, I18n.pick("Сначала откройте или создайте мод.", "Open or create a mod workspace first."));
                return;
            }
            syncToDocument();
            String name = sanitizeFileName(fileNameField.getText(), "alloy_recipe");
            Path target = ws.getAlloyRecipesDir().resolve(name + ".json");
            try {
                AlloyRecipeDocument.saveAll(target, variants);
                if (onWorkspaceChanged != null) onWorkspaceChanged.run();
                JOptionPane.showMessageDialog(this, I18n.pick("Рецепт сплава сохранён: ", "Alloy recipe saved: ") + target.getFileName());
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(
                        this,
                        I18n.pick("Не удалось сохранить рецепт сплава: ", "Failed to save alloy recipe: ") + ex.getMessage(),
                        I18n.pick("Ошибка", "Error"),
                        JOptionPane.ERROR_MESSAGE
                );
            }
        }

        private final class AlloyTableModel extends AbstractTableModel {
            private final String[] cols = {
                    I18n.pick("Тип", "Type"),
                    I18n.pick("Код предмета/блока", "Item / Block Code"),
                    "minRatio",
                    "maxRatio"
            };

            @Override
            public int getRowCount() {
                return ingredients.size();
            }

            @Override
            public int getColumnCount() {
                return cols.length;
            }

            @Override
            public String getColumnName(int column) {
                return cols[column];
            }

            @Override
            public Object getValueAt(int rowIndex, int columnIndex) {
                AlloyRecipeDocument.AlloyIngredient ing = ingredients.get(rowIndex);
                return switch (columnIndex) {
                    case 0 -> ing.type();
                    case 1 -> ing.code();
                    case 2 -> String.format(Locale.ROOT, "%.2f", ing.minRatio());
                    case 3 -> String.format(Locale.ROOT, "%.2f", ing.maxRatio());
                    default -> "";
                };
            }
        }
    }

    // =========================================================================
    // SUB-TAB 2: BARREL RECIPES (recipes/barrel/*.json)
    // =========================================================================

    private final class BarrelPanel extends JPanel {

        private static final String CARD_QTY = "qty";
        private static final String CARD_LITRES = "litres";

        private List<BarrelRecipeDocument> variants = new ArrayList<>(List.of(new BarrelRecipeDocument()));
        private BarrelRecipeDocument currentDoc = variants.get(0);
        private final List<BarrelRecipeDocument.BarrelIngredient> ingredients = new ArrayList<>();
        private boolean loading = false;
        private boolean updatingRow = false;

        private final JTextField fileNameField = new JTextField("soaked_hide", 16);
        private final JComboBox<String> variantSelector = new JComboBox<>();

        private final JTextField codeField = new JTextField(18);
        private final JSpinner sealHoursSpinner = new JSpinner(new SpinnerNumberModel(20.0, 0.0, 100000.0, 1.0));

        private final BarrelTableModel tableModel = new BarrelTableModel();
        private final JTable ingTable = new JTable(tableModel);

        private final JComboBox<String> ingTypeCombo = new JComboBox<>(new String[]{"item", "block"});
        private final JTextField ingCodeField = new JTextField(18);
        private final JCheckBox ingLiquidCheck = new JCheckBox(I18n.pick("Жидкость (litres)", "Liquid (litres)"));
        private final CardLayout ingAmountCards = new CardLayout();
        private final JPanel ingAmountHolder = new JPanel(ingAmountCards);
        private final JSpinner ingQtySpinner = new JSpinner(new SpinnerNumberModel(1, 1, 9999, 1));
        private final JSpinner ingLitresSpinner = new JSpinner(new SpinnerNumberModel(1.0, 0.01, 10000.0, 0.25));

        private final JComboBox<String> outTypeCombo = new JComboBox<>(new String[]{"item", "block"});
        private final JTextField outCodeField = new JTextField(18);
        private final JCheckBox outLiquidCheck = new JCheckBox(I18n.pick("Жидкость (litres)", "Liquid (litres)"));
        private final CardLayout outAmountCards = new CardLayout();
        private final JPanel outAmountHolder = new JPanel(outAmountCards);
        private final JSpinner outQtySpinner = new JSpinner(new SpinnerNumberModel(1, 1, 9999, 1));
        private final JSpinner outLitresSpinner = new JSpinner(new SpinnerNumberModel(1.0, 0.01, 10000.0, 0.25));

        private final JTextArea previewArea = createJsonPreviewArea();
        private final JPanel controlsPanel;

        BarrelPanel() {
            setLayout(new BorderLayout(8, 8));
            setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));

            // Top bar
            JPanel topBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
            topBar.add(new JLabel(I18n.pick("Файл:", "File:")));
            topBar.add(fileNameField);
            topBar.add(new JLabel(".json"));
            variantSelector.setVisible(false);
            topBar.add(variantSelector);

            topBar.add(new JLabel(I18n.pick("Пресеты:", "Presets:")));
            JButton soakedHideBtn = new JButton(I18n.pick("Вымоченная шкура", "Soaked Hide"));
            JButton pickledVegBtn = new JButton(I18n.pick("Квашеные овощи", "Pickled Vegetable"));
            JButton limewaterBtn = new JButton(I18n.pick("Известковая вода", "Limewater"));
            JButton saveBtn = new JButton(I18n.pick("Сохранить", "Save"));
            VsTheme.styleAccentButton(saveBtn);

            topBar.add(soakedHideBtn);
            topBar.add(pickledVegBtn);
            topBar.add(limewaterBtn);
            topBar.add(saveBtn);
            add(topBar, BorderLayout.NORTH);

            // Amount card holders
            ingAmountHolder.add(ingQtySpinner, CARD_QTY);
            ingAmountHolder.add(ingLitresSpinner, CARD_LITRES);
            outAmountHolder.add(outQtySpinner, CARD_QTY);
            outAmountHolder.add(outLitresSpinner, CARD_LITRES);

            // Left panel
            controlsPanel = new JPanel(new BorderLayout(6, 6));
            JPanel leftPanel = controlsPanel;

            JPanel headerForm = new JPanel(new GridBagLayout());
            headerForm.setBorder(BorderFactory.createTitledBorder(I18n.pick("Основные параметры бочки", "Barrel Settings")));
            GridBagConstraints hg = new GridBagConstraints();
            hg.insets = new Insets(3, 4, 3, 4);
            hg.fill = GridBagConstraints.HORIZONTAL;
            hg.anchor = GridBagConstraints.WEST;

            sealHoursSpinner.setToolTipText(I18n.pick("0 = мгновенный рецепт без запечатывания", "0 = instant recipe without sealing"));
            addFormRow(headerForm, hg, 0, I18n.pick("Код рецепта (code):", "Recipe Code:"), codeField);
            addFormRow(headerForm, hg, 1, I18n.pick("Часы запечатывания (sealHours):", "Seal Hours (0 = instant):"), sealHoursSpinner);
            leftPanel.add(headerForm, BorderLayout.NORTH);

            // Ingredients table
            ingTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
            ingTable.setRowHeight(24);
            JScrollPane tableScroll = new JScrollPane(ingTable);
            tableScroll.setPreferredSize(new Dimension(420, 130));

            JPanel tableBox = new JPanel(new BorderLayout(4, 4));
            tableBox.setBorder(BorderFactory.createTitledBorder(I18n.pick("Ингредиенты бочки", "Barrel Ingredients")));
            tableBox.add(tableScroll, BorderLayout.CENTER);

            JPanel ingBtnRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
            JButton addIngBtn = new JButton(I18n.pick("+ Добавить", "+ Add"));
            JButton removeIngBtn = new JButton(I18n.pick("Удалить", "Remove"));
            ingBtnRow.add(addIngBtn);
            ingBtnRow.add(removeIngBtn);
            tableBox.add(ingBtnRow, BorderLayout.SOUTH);
            leftPanel.add(tableBox, BorderLayout.CENTER);

            // Selected ingredient + output editors
            JPanel bottomForms = new JPanel();
            bottomForms.setLayout(new BoxLayout(bottomForms, BoxLayout.Y_AXIS));

            JPanel ingForm = new JPanel(new GridBagLayout());
            ingForm.setBorder(BorderFactory.createTitledBorder(I18n.pick("Редактор выбранного ингредиента", "Selected Ingredient Editor")));
            GridBagConstraints ig = new GridBagConstraints();
            ig.insets = new Insets(3, 4, 3, 4);
            ig.fill = GridBagConstraints.HORIZONTAL;
            ig.anchor = GridBagConstraints.WEST;

            addFormRow(ingForm, ig, 0, I18n.pick("Ингредиент:", "Ingredient:"), pair(ingTypeCombo, ingCodeField));
            addFormRow(ingForm, ig, 1, I18n.pick("Количество / Литры:", "Quantity / Litres:"), pair(ingLiquidCheck, ingAmountHolder));

            JPanel outForm = new JPanel(new GridBagLayout());
            outForm.setBorder(BorderFactory.createTitledBorder(I18n.pick("Результат бочки (output)", "Barrel Output")));
            GridBagConstraints og = new GridBagConstraints();
            og.insets = new Insets(3, 4, 3, 4);
            og.fill = GridBagConstraints.HORIZONTAL;
            og.anchor = GridBagConstraints.WEST;

            addFormRow(outForm, og, 0, I18n.pick("Результат:", "Output:"), pair(outTypeCombo, outCodeField));
            addFormRow(outForm, og, 1, I18n.pick("Количество / Литры:", "Quantity / Litres:"), pair(outLiquidCheck, outAmountHolder));

            bottomForms.add(ingForm);
            bottomForms.add(Box.createVerticalStrut(6));
            bottomForms.add(outForm);
            leftPanel.add(bottomForms, BorderLayout.SOUTH);

            // Right JSON preview
            JScrollPane jsonScroll = new JScrollPane(previewArea);
            jsonScroll.setBorder(BorderFactory.createTitledBorder(
                    I18n.pick("JSON рецепта бочки (живой)", "Barrel Recipe JSON Preview")));

            JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, leftPanel, jsonScroll);
            split.setResizeWeight(0.56);
            add(split, BorderLayout.CENTER);

            // Autocomplete
            AssetAutoComplete.attach(ingCodeField, false, entry -> {
                ingTypeCombo.setSelectedItem(entry.type());
                commitSelectedIngredientEdit();
                notifyExternalAssetPicked(entry);
            });
            AssetAutoComplete.attach(outCodeField, false, entry -> {
                outTypeCombo.setSelectedItem(entry.type());
                syncToDocument();
                notifyExternalAssetPicked(entry);
            });

            // Listeners
            variantSelector.addActionListener(e -> {
                if (loading) return;
                int idx = variantSelector.getSelectedIndex();
                if (idx >= 0 && idx < variants.size()) {
                    currentDoc = variants.get(idx);
                    populateFromCurrentDoc();
                }
            });

            codeField.getDocument().addDocumentListener(SimpleDocListener.of(this::syncToDocument));
            sealHoursSpinner.addChangeListener(e -> syncToDocument());

            ingTable.getSelectionModel().addListSelectionListener(e -> {
                if (!e.getValueIsAdjusting()) {
                    loadSelectedIngredientToForm();
                }
            });

            ingTypeCombo.addActionListener(e -> commitSelectedIngredientEdit());
            ingCodeField.getDocument().addDocumentListener(SimpleDocListener.of(this::commitSelectedIngredientEdit));
            ingLiquidCheck.addActionListener(e -> {
                ingAmountCards.show(ingAmountHolder, ingLiquidCheck.isSelected() ? CARD_LITRES : CARD_QTY);
                commitSelectedIngredientEdit();
            });
            ingQtySpinner.addChangeListener(e -> commitSelectedIngredientEdit());
            ingLitresSpinner.addChangeListener(e -> commitSelectedIngredientEdit());

            outTypeCombo.addActionListener(e -> syncToDocument());
            outCodeField.getDocument().addDocumentListener(SimpleDocListener.of(this::syncToDocument));
            outLiquidCheck.addActionListener(e -> {
                outAmountCards.show(outAmountHolder, outLiquidCheck.isSelected() ? CARD_LITRES : CARD_QTY);
                syncToDocument();
            });
            outQtySpinner.addChangeListener(e -> syncToDocument());
            outLitresSpinner.addChangeListener(e -> syncToDocument());

            addIngBtn.addActionListener(e -> {
                ingredients.add(new BarrelRecipeDocument.BarrelIngredient("item", "game:waterportion", true, 1.0));
                int newRow = ingredients.size() - 1;
                tableModel.fireTableRowsInserted(newRow, newRow);
                ingTable.setRowSelectionInterval(newRow, newRow);
                syncToDocument();
            });

            removeIngBtn.addActionListener(e -> {
                int row = ingTable.getSelectedRow();
                if (row >= 0 && row < ingredients.size()) {
                    ingredients.remove(row);
                    tableModel.fireTableRowsDeleted(row, row);
                    if (!ingredients.isEmpty()) {
                        int next = Math.min(row, ingredients.size() - 1);
                        ingTable.setRowSelectionInterval(next, next);
                    } else {
                        loadSelectedIngredientToForm();
                    }
                    syncToDocument();
                }
            });

            soakedHideBtn.addActionListener(e -> applyPresetSoakedHide());
            pickledVegBtn.addActionListener(e -> applyPresetPickledVegetable());
            limewaterBtn.addActionListener(e -> applyPresetLimewater());
            saveBtn.addActionListener(e -> saveCurrentRecipe());

            applyPresetSoakedHide();
        }

        void openFile(Path path) {
            try {
                variants = BarrelRecipeDocument.loadAll(path);
                currentDoc = variants.get(0);

                ModWorkspace ws = workspaceSupplier.get();
                String relName = ws != null
                        ? ws.toAssetPath(path, ws.getBarrelRecipesDir(), ".json")
                        : path.getFileName().toString().replaceFirst("\\.json$", "");

                loading = true;
                try {
                    fileNameField.setText(relName);
                    refreshVariantSelector();
                } finally {
                    loading = false;
                }
                populateFromCurrentDoc();
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(
                        this,
                        I18n.pick("Не удалось открыть рецепт бочки: ", "Failed to open barrel recipe: ") + ex.getMessage(),
                        I18n.pick("Ошибка", "Error"),
                        JOptionPane.ERROR_MESSAGE
                );
            }
        }

        private void refreshVariantSelector() {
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
        }

        private void applyPreset(
                String fileName,
                String code,
                double sealHours,
                List<BarrelRecipeDocument.BarrelIngredient> presetIngs,
                String outCode,
                boolean outLiquid,
                double outAmount
        ) {
            BarrelRecipeDocument doc = new BarrelRecipeDocument();
            doc.setCode(code);
            doc.setSealHours(sealHours);
            doc.setIngredients(presetIngs);
            doc.setOutput("item", outCode, outLiquid, outAmount);
            variants = new ArrayList<>(List.of(doc));
            currentDoc = doc;

            loading = true;
            try {
                fileNameField.setText(fileName);
                refreshVariantSelector();
            } finally {
                loading = false;
            }
            populateFromCurrentDoc();
        }

        private void applyPresetSoakedHide() {
            applyPreset(
                    "soaked_hide",
                    "soakedhide-small",
                    20,
                    List.of(
                            new BarrelRecipeDocument.BarrelIngredient("item", "game:limewaterportion", true, 2.0),
                            new BarrelRecipeDocument.BarrelIngredient("item", "game:hide-raw-small", false, 1)
                    ),
                    "game:hide-soaked-small",
                    false,
                    1
            );
        }

        private void applyPresetPickledVegetable() {
            applyPreset(
                    "pickled_vegetable",
                    "pickledvegetable",
                    336,
                    List.of(
                            new BarrelRecipeDocument.BarrelIngredient("item", "game:brineportion", true, 1.0),
                            new BarrelRecipeDocument.BarrelIngredient("item", "game:vegetable-cabbage", false, 1)
                    ),
                    "game:pickledvegetable-cabbage",
                    false,
                    1
            );
        }

        private void applyPresetLimewater() {
            applyPreset(
                    "limewater",
                    "limewater",
                    0,
                    List.of(
                            new BarrelRecipeDocument.BarrelIngredient("item", "game:waterportion", true, 1.0),
                            new BarrelRecipeDocument.BarrelIngredient("item", "game:lime", false, 1)
                    ),
                    "game:limewaterportion",
                    true,
                    1.0
            );
        }

        private void populateFromCurrentDoc() {
            loading = true;
            try {
                codeField.setText(currentDoc.getCode());
                setSpinnerDouble(sealHoursSpinner, currentDoc.getSealHours());

                ingredients.clear();
                ingredients.addAll(currentDoc.getIngredients());
                tableModel.fireTableDataChanged();

                outTypeCombo.setSelectedItem(currentDoc.getOutputType());
                outCodeField.setText(currentDoc.getOutputCode());
                boolean outLiquid = currentDoc.isOutputLiquid();
                outLiquidCheck.setSelected(outLiquid);
                outAmountCards.show(outAmountHolder, outLiquid ? CARD_LITRES : CARD_QTY);
                if (outLiquid) {
                    setSpinnerDouble(outLitresSpinner, currentDoc.getOutputAmount());
                } else {
                    setSpinnerInt(outQtySpinner, (int) Math.round(currentDoc.getOutputAmount()));
                }

                if (!ingredients.isEmpty()) {
                    ingTable.setRowSelectionInterval(0, 0);
                }
                loadSelectedIngredientToForm();
                previewArea.setText(currentDoc.toPrettyJson());
                previewArea.setCaretPosition(0);
            } finally {
                loading = false;
            }
        }

        private void loadSelectedIngredientToForm() {
            updatingRow = true;
            try {
                int row = ingTable.getSelectedRow();
                boolean hasRow = row >= 0 && row < ingredients.size();
                ingTypeCombo.setEnabled(hasRow);
                ingCodeField.setEnabled(hasRow);
                ingLiquidCheck.setEnabled(hasRow);
                ingQtySpinner.setEnabled(hasRow);
                ingLitresSpinner.setEnabled(hasRow);
                if (hasRow) {
                    BarrelRecipeDocument.BarrelIngredient ing = ingredients.get(row);
                    ingTypeCombo.setSelectedItem(ing.type());
                    ingCodeField.setText(ing.code());
                    ingLiquidCheck.setSelected(ing.isLiquid());
                    ingAmountCards.show(ingAmountHolder, ing.isLiquid() ? CARD_LITRES : CARD_QTY);
                    if (ing.isLiquid()) {
                        setSpinnerDouble(ingLitresSpinner, ing.amount());
                    } else {
                        setSpinnerInt(ingQtySpinner, (int) Math.round(ing.amount()));
                    }
                } else {
                    ingTypeCombo.setSelectedItem("item");
                    ingCodeField.setText("");
                    ingLiquidCheck.setSelected(false);
                    ingAmountCards.show(ingAmountHolder, CARD_QTY);
                    setSpinnerInt(ingQtySpinner, 1);
                }
            } finally {
                updatingRow = false;
            }
        }

        private void commitSelectedIngredientEdit() {
            if (loading || updatingRow) return;
            int row = ingTable.getSelectedRow();
            if (row < 0 || row >= ingredients.size()) return;
            boolean liquid = ingLiquidCheck.isSelected();
            double amount = liquid
                    ? ((Number) ingLitresSpinner.getValue()).doubleValue()
                    : ((Number) ingQtySpinner.getValue()).intValue();
            BarrelRecipeDocument.BarrelIngredient updated = new BarrelRecipeDocument.BarrelIngredient(
                    String.valueOf(ingTypeCombo.getSelectedItem()),
                    ingCodeField.getText(),
                    liquid,
                    amount
            );
            ingredients.set(row, updated);
            tableModel.fireTableRowsUpdated(row, row);
            syncToDocument();
        }

        private void syncToDocument() {
            if (loading) return;
            currentDoc.setCode(codeField.getText());
            currentDoc.setSealHours(((Number) sealHoursSpinner.getValue()).doubleValue());
            currentDoc.setIngredients(ingredients);

            boolean outLiquid = outLiquidCheck.isSelected();
            double outAmount = outLiquid
                    ? ((Number) outLitresSpinner.getValue()).doubleValue()
                    : ((Number) outQtySpinner.getValue()).intValue();
            currentDoc.setOutput(
                    String.valueOf(outTypeCombo.getSelectedItem()),
                    outCodeField.getText(),
                    outLiquid,
                    outAmount
            );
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
            String name = sanitizeFileName(fileNameField.getText(), "barrel_recipe");
            Path target = ws.getBarrelRecipesDir().resolve(name + ".json");
            try {
                BarrelRecipeDocument.saveAll(target, variants);
                if (onWorkspaceChanged != null) onWorkspaceChanged.run();
                JOptionPane.showMessageDialog(this, I18n.pick("Рецепт бочки сохранён: ", "Barrel recipe saved: ") + target.getFileName());
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(
                        this,
                        I18n.pick("Не удалось сохранить рецепт бочки: ", "Failed to save barrel recipe: ") + ex.getMessage(),
                        I18n.pick("Ошибка", "Error"),
                        JOptionPane.ERROR_MESSAGE
                );
            }
        }

        private final class BarrelTableModel extends AbstractTableModel {
            private final String[] cols = {
                    I18n.pick("Тип", "Type"),
                    I18n.pick("Код предмета/блока", "Item / Block Code"),
                    I18n.pick("Ед. изм.", "Unit"),
                    I18n.pick("Кол-во", "Amount")
            };

            @Override
            public int getRowCount() {
                return ingredients.size();
            }

            @Override
            public int getColumnCount() {
                return cols.length;
            }

            @Override
            public String getColumnName(int column) {
                return cols[column];
            }

            @Override
            public Object getValueAt(int rowIndex, int columnIndex) {
                BarrelRecipeDocument.BarrelIngredient ing = ingredients.get(rowIndex);
                return switch (columnIndex) {
                    case 0 -> ing.type();
                    case 1 -> ing.code();
                    case 2 -> ing.isLiquid() ? "litres" : "quantity";
                    case 3 -> ing.isLiquid()
                            ? String.format(Locale.ROOT, "%.2f L", ing.amount())
                            : String.valueOf((int) Math.round(ing.amount()));
                    default -> "";
                };
            }
        }
    }

    // =========================================================================
    // SUB-TAB 3: COOKING POT RECIPES (recipes/cooking/*.json)
    // =========================================================================

    private final class CookingPanel extends JPanel {

        private static final class MutableSlot {
            String code;
            final List<CookingRecipeDocument.StackRef> validStacks = new ArrayList<>();
            int minQuantity;
            int maxQuantity;
            double portionSizeLitres;

            MutableSlot(String code, List<CookingRecipeDocument.StackRef> stacks, int minQty, int maxQty, double litres) {
                this.code = code == null ? "" : code;
                if (stacks != null) this.validStacks.addAll(stacks);
                this.minQuantity = minQty;
                this.maxQuantity = maxQty;
                this.portionSizeLitres = litres;
            }

            CookingRecipeDocument.CookingIngredientSlot toRecord() {
                return new CookingRecipeDocument.CookingIngredientSlot(
                        code, List.copyOf(validStacks), minQuantity, maxQuantity, portionSizeLitres
                );
            }
        }

        private List<CookingRecipeDocument> variants = new ArrayList<>(List.of(new CookingRecipeDocument()));
        private CookingRecipeDocument currentDoc = variants.get(0);
        private final List<MutableSlot> slots = new ArrayList<>();
        private boolean loading = false;
        private boolean updatingSlot = false;

        private final JTextField fileNameField = new JTextField("meat_stew", 16);
        private final JComboBox<String> variantSelector = new JComboBox<>();

        private final JTextField codeField = new JTextField(16);
        private final JTextField shapeBaseField = new JTextField(20);

        private final JCheckBox perishableCheck = new JCheckBox(I18n.pick("Портится (perishableProps)", "Perishable (perishableProps)"), true);
        private final JSpinner freshHoursSpinner = new JSpinner(new SpinnerNumberModel(144.0, 0.0, 100000.0, 12.0));
        private final JSpinner transitionHoursSpinner = new JSpinner(new SpinnerNumberModel(36.0, 0.0, 100000.0, 6.0));
        private final JSpinner transitionRatioSpinner = new JSpinner(new SpinnerNumberModel(1.0, 0.0, 100.0, 0.1));
        private final JComboBox<String> transTypeCombo = new JComboBox<>(new String[]{"item", "block"});
        private final JTextField transCodeField = new JTextField(16);

        private final JComboBox<String> cooksIntoTypeCombo = new JComboBox<>(new String[]{"item", "block"});
        private final JTextField cooksIntoCodeField = new JTextField(16);
        private final JSpinner cooksIntoQtySpinner = new JSpinner(new SpinnerNumberModel(1, 1, 9999, 1));

        private final CookingSlotTableModel slotTableModel = new CookingSlotTableModel();
        private final JTable slotTable = new JTable(slotTableModel);

        private final JTextField slotCodeField = new JTextField(14);
        private final JSpinner slotMinSpinner = new JSpinner(new SpinnerNumberModel(1, 0, 64, 1));
        private final JSpinner slotMaxSpinner = new JSpinner(new SpinnerNumberModel(2, 0, 64, 1));
        private final JSpinner slotLitresSpinner = new JSpinner(new SpinnerNumberModel(0.0, 0.0, 100.0, 0.1));

        private final DefaultListModel<String> validStacksModel = new DefaultListModel<>();
        private final JList<String> validStacksList = new JList<>(validStacksModel);
        private final JComboBox<String> stackTypeCombo = new JComboBox<>(new String[]{"item", "block"});
        private final JTextField stackCodeField = new JTextField(16);
        private final JButton addStackBtn = new JButton(I18n.pick("+ Стек", "+ Stack"));
        private final JButton removeStackBtn = new JButton(I18n.pick("Удалить стек", "Remove Stack"));

        private final JTextArea previewArea = createJsonPreviewArea();
        private final JScrollPane controlsScroll;

        CookingPanel() {
            setLayout(new BorderLayout(8, 8));
            setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));

            // Top bar
            JPanel topBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
            topBar.add(new JLabel(I18n.pick("Файл:", "File:")));
            topBar.add(fileNameField);
            topBar.add(new JLabel(".json"));
            variantSelector.setVisible(false);
            topBar.add(variantSelector);

            topBar.add(new JLabel(I18n.pick("Пресеты:", "Presets:")));
            JButton meatStewBtn = new JButton(I18n.pick("Мясное рагу", "Meat Stew"));
            JButton vegSoupBtn = new JButton(I18n.pick("Овощной суп", "Vegetable Soup"));
            JButton jamBtn = new JButton(I18n.pick("Варенье", "Jam"));
            JButton saveBtn = new JButton(I18n.pick("Сохранить", "Save"));
            VsTheme.styleAccentButton(saveBtn);

            topBar.add(meatStewBtn);
            topBar.add(vegSoupBtn);
            topBar.add(jamBtn);
            topBar.add(saveBtn);
            add(topBar, BorderLayout.NORTH);

            // Left scrollable stack of sections
            JPanel leftContent = new JPanel();
            leftContent.setLayout(new BoxLayout(leftContent, BoxLayout.Y_AXIS));

            // 1. General & Perishable & CooksInto
            JPanel propsForm = new JPanel(new GridBagLayout());
            propsForm.setBorder(BorderFactory.createTitledBorder(I18n.pick("Параметры блюда, свежести и cooksInto", "Meal, Perishable & CooksInto")));
            GridBagConstraints g = new GridBagConstraints();
            g.insets = new Insets(3, 4, 3, 4);
            g.fill = GridBagConstraints.HORIZONTAL;
            g.anchor = GridBagConstraints.WEST;

            shapeBaseField.setToolTipText(I18n.pick("Напр. game:block/food/meal/liquid", "e.g. game:block/food/meal/liquid"));
            cooksIntoCodeField.setToolTipText(I18n.pick("Оставьте пустым для обычного блюда в котелке; заполните для превращения в предмет", "Leave blank for standard meal; fill to cook into a specific item"));

            addFormRow(propsForm, g, 0, I18n.pick("Код блюда (code):", "Recipe Code:"), codeField);
            addFormRow(propsForm, g, 1, I18n.pick("Форма (shape.base):", "Shape (shape.base):"), shapeBaseField);

            g.gridx = 0;
            g.gridy = 2;
            g.gridwidth = 2;
            g.weightx = 1.0;
            propsForm.add(perishableCheck, g);
            g.gridwidth = 1;

            JPanel hoursRow = new JPanel(new GridLayout(1, 3, 6, 0));
            hoursRow.add(pair(new JLabel(I18n.pick("Свежесть(ч): ", "Fresh(h): ")), freshHoursSpinner));
            hoursRow.add(pair(new JLabel(I18n.pick("Порча(ч): ", "Perish(h): ")), transitionHoursSpinner));
            hoursRow.add(pair(new JLabel(I18n.pick("Коэфф.: ", "Ratio: ")), transitionRatioSpinner));
            addFormRow(propsForm, g, 3, I18n.pick("Срок годности:", "Shelf Life:"), hoursRow);
            addFormRow(propsForm, g, 4, I18n.pick("Портится в:", "Transitions Into:"), pair(transTypeCombo, transCodeField));

            JPanel cooksIntoRow = new JPanel(new BorderLayout(4, 0));
            cooksIntoRow.add(pair(cooksIntoTypeCombo, cooksIntoCodeField), BorderLayout.CENTER);
            cooksIntoRow.add(pair(new JLabel(I18n.pick(" Кол-во: ", " Qty: ")), cooksIntoQtySpinner), BorderLayout.EAST);
            addFormRow(propsForm, g, 5, I18n.pick("cooksInto (опц.):", "cooksInto (opt.):"), cooksIntoRow);

            leftContent.add(propsForm);
            leftContent.add(Box.createVerticalStrut(6));

            // 2. Ingredient slots table
            slotTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
            slotTable.setRowHeight(24);
            JScrollPane slotScroll = new JScrollPane(slotTable);
            slotScroll.setPreferredSize(new Dimension(440, 110));

            JPanel slotsBox = new JPanel(new BorderLayout(4, 4));
            slotsBox.setBorder(BorderFactory.createTitledBorder(I18n.pick("Слоты ингредиентов (ingredients)", "Ingredient Slots")));
            slotsBox.add(slotScroll, BorderLayout.CENTER);

            JPanel slotBtnRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
            JButton addSlotBtn = new JButton(I18n.pick("+ Добавить слот", "+ Add Slot"));
            JButton removeSlotBtn = new JButton(I18n.pick("Удалить слот", "Remove Slot"));
            slotBtnRow.add(addSlotBtn);
            slotBtnRow.add(removeSlotBtn);
            slotsBox.add(slotBtnRow, BorderLayout.SOUTH);

            leftContent.add(slotsBox);
            leftContent.add(Box.createVerticalStrut(6));

            // 3. Selected Slot + ValidStacks editor
            JPanel slotEditor = new JPanel(new BorderLayout(6, 6));
            slotEditor.setBorder(BorderFactory.createTitledBorder(I18n.pick("Редактор выбранного слота и допустимых стеков (validStacks)", "Selected Slot & Valid Stacks")));

            JPanel slotFields = new JPanel(new GridBagLayout());
            GridBagConstraints sg = new GridBagConstraints();
            sg.insets = new Insets(3, 4, 3, 4);
            sg.fill = GridBagConstraints.HORIZONTAL;
            sg.anchor = GridBagConstraints.WEST;

            addFormRow(slotFields, sg, 0, I18n.pick("Код слота (code):", "Slot Code:"), slotCodeField);
            JPanel qtyRow = new JPanel(new GridLayout(1, 3, 6, 0));
            qtyRow.add(pair(new JLabel("Min: "), slotMinSpinner));
            qtyRow.add(pair(new JLabel("Max: "), slotMaxSpinner));
            qtyRow.add(pair(new JLabel(I18n.pick("Литры/порц.: ", "Litres/port.: ")), slotLitresSpinner));
            addFormRow(slotFields, sg, 1, I18n.pick("Количество:", "Quantities:"), qtyRow);
            slotEditor.add(slotFields, BorderLayout.NORTH);

            validStacksList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
            validStacksList.setVisibleRowCount(4);
            JScrollPane stacksScroll = new JScrollPane(validStacksList);
            stacksScroll.setPreferredSize(new Dimension(420, 90));
            slotEditor.add(stacksScroll, BorderLayout.CENTER);

            JPanel stackEditRow = new JPanel(new BorderLayout(4, 4));
            stackEditRow.add(pair(stackTypeCombo, stackCodeField), BorderLayout.CENTER);
            JPanel stackBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
            stackBtns.add(addStackBtn);
            stackBtns.add(removeStackBtn);
            stackEditRow.add(stackBtns, BorderLayout.EAST);
            slotEditor.add(stackEditRow, BorderLayout.SOUTH);

            leftContent.add(slotEditor);

            controlsScroll = new JScrollPane(leftContent);
            JScrollPane leftScroll = controlsScroll;
            leftScroll.setBorder(BorderFactory.createEmptyBorder());
            leftScroll.getVerticalScrollBar().setUnitIncrement(16);

            // Right JSON preview
            JScrollPane jsonScroll = new JScrollPane(previewArea);
            jsonScroll.setBorder(BorderFactory.createTitledBorder(
                    I18n.pick("JSON рецепта котелка (живой)", "Cooking Recipe JSON Preview")));

            JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, leftScroll, jsonScroll);
            split.setResizeWeight(0.58);
            add(split, BorderLayout.CENTER);

            // Autocomplete
            AssetAutoComplete.attach(transCodeField, false, entry -> {
                transTypeCombo.setSelectedItem(entry.type());
                syncToDocument();
                notifyExternalAssetPicked(entry);
            });
            AssetAutoComplete.attach(cooksIntoCodeField, false, entry -> {
                cooksIntoTypeCombo.setSelectedItem(entry.type());
                syncToDocument();
                notifyExternalAssetPicked(entry);
            });
            AssetAutoComplete.attach(stackCodeField, false, entry -> {
                stackTypeCombo.setSelectedItem(entry.type());
                notifyExternalAssetPicked(entry);
            });

            // Listeners
            variantSelector.addActionListener(e -> {
                if (loading) return;
                int idx = variantSelector.getSelectedIndex();
                if (idx >= 0 && idx < variants.size()) {
                    currentDoc = variants.get(idx);
                    populateFromCurrentDoc();
                }
            });

            SimpleDocListener syncDoc = SimpleDocListener.of(this::syncToDocument);
            codeField.getDocument().addDocumentListener(syncDoc);
            shapeBaseField.getDocument().addDocumentListener(syncDoc);
            transCodeField.getDocument().addDocumentListener(syncDoc);
            cooksIntoCodeField.getDocument().addDocumentListener(syncDoc);

            perishableCheck.addActionListener(e -> {
                updatePerishableEnabled();
                syncToDocument();
            });
            freshHoursSpinner.addChangeListener(e -> syncToDocument());
            transitionHoursSpinner.addChangeListener(e -> syncToDocument());
            transitionRatioSpinner.addChangeListener(e -> syncToDocument());
            transTypeCombo.addActionListener(e -> syncToDocument());
            cooksIntoTypeCombo.addActionListener(e -> syncToDocument());
            cooksIntoQtySpinner.addChangeListener(e -> syncToDocument());

            slotTable.getSelectionModel().addListSelectionListener(e -> {
                if (!e.getValueIsAdjusting()) {
                    loadSelectedSlotToForm();
                }
            });

            slotCodeField.getDocument().addDocumentListener(SimpleDocListener.of(this::commitSelectedSlotEdit));
            slotMinSpinner.addChangeListener(e -> commitSelectedSlotEdit());
            slotMaxSpinner.addChangeListener(e -> commitSelectedSlotEdit());
            slotLitresSpinner.addChangeListener(e -> commitSelectedSlotEdit());

            addSlotBtn.addActionListener(e -> {
                slots.add(new MutableSlot("ingredient", List.of(new CookingRecipeDocument.StackRef("item", "game:vegetable-carrot")), 1, 2, 0.0));
                int newRow = slots.size() - 1;
                slotTableModel.fireTableRowsInserted(newRow, newRow);
                slotTable.setRowSelectionInterval(newRow, newRow);
                syncToDocument();
            });

            removeSlotBtn.addActionListener(e -> {
                int row = slotTable.getSelectedRow();
                if (row >= 0 && row < slots.size()) {
                    slots.remove(row);
                    slotTableModel.fireTableRowsDeleted(row, row);
                    if (!slots.isEmpty()) {
                        int next = Math.min(row, slots.size() - 1);
                        slotTable.setRowSelectionInterval(next, next);
                    } else {
                        loadSelectedSlotToForm();
                    }
                    syncToDocument();
                }
            });

            addStackBtn.addActionListener(e -> {
                int row = slotTable.getSelectedRow();
                if (row < 0 || row >= slots.size()) return;
                String code = stackCodeField.getText().trim();
                if (code.isBlank()) return;
                String type = String.valueOf(stackTypeCombo.getSelectedItem());
                MutableSlot slot = slots.get(row);
                slot.validStacks.add(new CookingRecipeDocument.StackRef(type, code));
                refreshValidStacksList(slot);
                stackCodeField.setText("");
                slotTableModel.fireTableRowsUpdated(row, row);
                syncToDocument();
            });

            removeStackBtn.addActionListener(e -> {
                int row = slotTable.getSelectedRow();
                int sIdx = validStacksList.getSelectedIndex();
                if (row >= 0 && row < slots.size() && sIdx >= 0) {
                    MutableSlot slot = slots.get(row);
                    if (sIdx < slot.validStacks.size()) {
                        slot.validStacks.remove(sIdx);
                        refreshValidStacksList(slot);
                        slotTableModel.fireTableRowsUpdated(row, row);
                        syncToDocument();
                    }
                }
            });

            meatStewBtn.addActionListener(e -> applyPresetMeatStew());
            vegSoupBtn.addActionListener(e -> applyPresetVegetableSoup());
            jamBtn.addActionListener(e -> applyPresetJam());
            saveBtn.addActionListener(e -> saveCurrentRecipe());

            applyPresetMeatStew();
        }

        void openFile(Path path) {
            try {
                variants = CookingRecipeDocument.loadAll(path);
                currentDoc = variants.get(0);

                ModWorkspace ws = workspaceSupplier.get();
                String relName = ws != null
                        ? ws.toAssetPath(path, ws.getCookingRecipesDir(), ".json")
                        : path.getFileName().toString().replaceFirst("\\.json$", "");

                loading = true;
                try {
                    fileNameField.setText(relName);
                    refreshVariantSelector();
                } finally {
                    loading = false;
                }
                populateFromCurrentDoc();
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(
                        this,
                        I18n.pick("Не удалось открыть рецепт котелка: ", "Failed to open cooking recipe: ") + ex.getMessage(),
                        I18n.pick("Ошибка", "Error"),
                        JOptionPane.ERROR_MESSAGE
                );
            }
        }

        private void refreshVariantSelector() {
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
        }

        private void applyPreset(
                String fileName,
                String code,
                String shapeBase,
                double freshHours,
                double transitionHours,
                List<CookingRecipeDocument.CookingIngredientSlot> presetSlots
        ) {
            CookingRecipeDocument doc = new CookingRecipeDocument();
            doc.setCode(code);
            doc.setShapeBase(shapeBase);
            doc.setFreshHoursAvg(freshHours);
            doc.setTransitionHoursAvg(transitionHours);
            doc.setTransitionRatio(1.0);
            doc.setTransitionedStack("item", "game:rot");
            doc.setCooksInto("item", "", 1);
            doc.setIngredients(presetSlots);

            variants = new ArrayList<>(List.of(doc));
            currentDoc = doc;

            loading = true;
            try {
                fileNameField.setText(fileName);
                refreshVariantSelector();
            } finally {
                loading = false;
            }
            populateFromCurrentDoc();
        }

        private void applyPresetMeatStew() {
            applyPreset(
                    "meat_stew",
                    "meatystew",
                    "game:block/food/meal/liquid",
                    144,
                    36,
                    List.of(
                            new CookingRecipeDocument.CookingIngredientSlot(
                                    "protein",
                                    List.of(
                                            new CookingRecipeDocument.StackRef("item", "game:redmeat-raw"),
                                            new CookingRecipeDocument.StackRef("item", "game:poultry-raw"),
                                            new CookingRecipeDocument.StackRef("item", "game:bushmeat-raw")
                                    ),
                                    2, 2, 0.0
                            ),
                            new CookingRecipeDocument.CookingIngredientSlot(
                                    "vegetable",
                                    List.of(
                                            new CookingRecipeDocument.StackRef("item", "game:vegetable-carrot"),
                                            new CookingRecipeDocument.StackRef("item", "game:vegetable-turnip"),
                                            new CookingRecipeDocument.StackRef("item", "game:vegetable-onion")
                                    ),
                                    0, 2, 0.0
                            )
                    )
            );
        }

        private void applyPresetVegetableSoup() {
            applyPreset(
                    "vegetable_soup",
                    "soup",
                    "game:block/food/meal/liquid",
                    144,
                    36,
                    List.of(
                            new CookingRecipeDocument.CookingIngredientSlot(
                                    "water",
                                    List.of(new CookingRecipeDocument.StackRef("item", "game:waterportion")),
                                    1, 1, 1.0
                            ),
                            new CookingRecipeDocument.CookingIngredientSlot(
                                    "vegetable-base",
                                    List.of(
                                            new CookingRecipeDocument.StackRef("item", "game:vegetable-carrot"),
                                            new CookingRecipeDocument.StackRef("item", "game:vegetable-turnip"),
                                            new CookingRecipeDocument.StackRef("item", "game:vegetable-cabbage"),
                                            new CookingRecipeDocument.StackRef("item", "game:vegetable-onion")
                                    ),
                                    2, 3, 0.0
                            )
                    )
            );
        }

        private void applyPresetJam() {
            applyPreset(
                    "jam",
                    "jam",
                    "game:block/food/meal/liquid",
                    336,
                    72,
                    List.of(
                            new CookingRecipeDocument.CookingIngredientSlot(
                                    "fruit",
                                    List.of(
                                            new CookingRecipeDocument.StackRef("item", "game:fruit-blueberry"),
                                            new CookingRecipeDocument.StackRef("item", "game:fruit-cranberry"),
                                            new CookingRecipeDocument.StackRef("item", "game:fruit-blackcurrant"),
                                            new CookingRecipeDocument.StackRef("item", "game:fruit-redcurrant")
                                    ),
                                    2, 2, 0.0
                            ),
                            new CookingRecipeDocument.CookingIngredientSlot(
                                    "honey",
                                    List.of(new CookingRecipeDocument.StackRef("item", "game:honeyportion")),
                                    2, 2, 0.2
                            )
                    )
            );
        }

        private void populateFromCurrentDoc() {
            loading = true;
            try {
                codeField.setText(currentDoc.getCode());
                shapeBaseField.setText(currentDoc.getShapeBase());

                boolean hasPerishable = currentDoc.hasPerishableProps();
                perishableCheck.setSelected(hasPerishable);
                setSpinnerDouble(freshHoursSpinner, hasPerishable ? currentDoc.getFreshHoursAvg() : 144.0);
                setSpinnerDouble(transitionHoursSpinner, hasPerishable ? currentDoc.getTransitionHoursAvg() : 36.0);
                setSpinnerDouble(transitionRatioSpinner, currentDoc.getTransitionRatio());
                transTypeCombo.setSelectedItem(currentDoc.getTransitionedType());
                transCodeField.setText(hasPerishable ? currentDoc.getTransitionedCode() : "game:rot");
                updatePerishableEnabled();

                cooksIntoTypeCombo.setSelectedItem(currentDoc.getCooksIntoType());
                cooksIntoCodeField.setText(currentDoc.getCooksIntoCode());
                setSpinnerInt(cooksIntoQtySpinner, currentDoc.getCooksIntoQty());

                slots.clear();
                for (CookingRecipeDocument.CookingIngredientSlot slot : currentDoc.getIngredients()) {
                    slots.add(new MutableSlot(slot.code(), slot.validStacks(), slot.minQuantity(), slot.maxQuantity(), slot.portionSizeLitres()));
                }
                slotTableModel.fireTableDataChanged();

                if (!slots.isEmpty()) {
                    slotTable.setRowSelectionInterval(0, 0);
                }
                loadSelectedSlotToForm();
                previewArea.setText(currentDoc.toPrettyJson());
                previewArea.setCaretPosition(0);
            } finally {
                loading = false;
            }
        }

        private void updatePerishableEnabled() {
            boolean on = perishableCheck.isSelected();
            freshHoursSpinner.setEnabled(on);
            transitionHoursSpinner.setEnabled(on);
            transitionRatioSpinner.setEnabled(on);
            transTypeCombo.setEnabled(on);
            transCodeField.setEnabled(on);
        }

        private void loadSelectedSlotToForm() {
            updatingSlot = true;
            try {
                int row = slotTable.getSelectedRow();
                boolean hasRow = row >= 0 && row < slots.size();
                slotCodeField.setEnabled(hasRow);
                slotMinSpinner.setEnabled(hasRow);
                slotMaxSpinner.setEnabled(hasRow);
                slotLitresSpinner.setEnabled(hasRow);
                validStacksList.setEnabled(hasRow);
                stackTypeCombo.setEnabled(hasRow);
                stackCodeField.setEnabled(hasRow);
                addStackBtn.setEnabled(hasRow);
                removeStackBtn.setEnabled(hasRow);

                if (hasRow) {
                    MutableSlot slot = slots.get(row);
                    slotCodeField.setText(slot.code);
                    setSpinnerInt(slotMinSpinner, slot.minQuantity);
                    setSpinnerInt(slotMaxSpinner, slot.maxQuantity);
                    setSpinnerDouble(slotLitresSpinner, slot.portionSizeLitres);
                    refreshValidStacksList(slot);
                } else {
                    slotCodeField.setText("");
                    setSpinnerInt(slotMinSpinner, 0);
                    setSpinnerInt(slotMaxSpinner, 1);
                    setSpinnerDouble(slotLitresSpinner, 0.0);
                    validStacksModel.clear();
                }
            } finally {
                updatingSlot = false;
            }
        }

        private void refreshValidStacksList(MutableSlot slot) {
            validStacksModel.clear();
            for (CookingRecipeDocument.StackRef ref : slot.validStacks) {
                validStacksModel.addElement(ref.type() + " · " + ref.code());
            }
        }

        private void commitSelectedSlotEdit() {
            if (loading || updatingSlot) return;
            int row = slotTable.getSelectedRow();
            if (row < 0 || row >= slots.size()) return;
            MutableSlot slot = slots.get(row);
            slot.code = slotCodeField.getText().trim();
            slot.minQuantity = ((Number) slotMinSpinner.getValue()).intValue();
            int rawMax = ((Number) slotMaxSpinner.getValue()).intValue();
            slot.maxQuantity = Math.max(slot.minQuantity, rawMax);
            if (slot.maxQuantity != rawMax) {
                updatingSlot = true;
                try {
                    setSpinnerInt(slotMaxSpinner, slot.maxQuantity);
                } finally {
                    updatingSlot = false;
                }
            }
            slot.portionSizeLitres = ((Number) slotLitresSpinner.getValue()).doubleValue();
            slotTableModel.fireTableRowsUpdated(row, row);
            syncToDocument();
        }

        private void syncToDocument() {
            if (loading) return;
            currentDoc.setCode(codeField.getText());
            currentDoc.setShapeBase(shapeBaseField.getText());

            if (perishableCheck.isSelected()) {
                currentDoc.setFreshHoursAvg(((Number) freshHoursSpinner.getValue()).doubleValue());
                currentDoc.setTransitionHoursAvg(((Number) transitionHoursSpinner.getValue()).doubleValue());
                currentDoc.setTransitionRatio(((Number) transitionRatioSpinner.getValue()).doubleValue());
                currentDoc.setTransitionedStack(
                        String.valueOf(transTypeCombo.getSelectedItem()),
                        transCodeField.getText()
                );
            } else {
                currentDoc.clearPerishableProps();
            }

            currentDoc.setCooksInto(
                    String.valueOf(cooksIntoTypeCombo.getSelectedItem()),
                    cooksIntoCodeField.getText(),
                    ((Number) cooksIntoQtySpinner.getValue()).intValue()
            );

            List<CookingRecipeDocument.CookingIngredientSlot> records = new ArrayList<>(slots.size());
            for (MutableSlot s : slots) {
                records.add(s.toRecord());
            }
            currentDoc.setIngredients(records);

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
            String name = sanitizeFileName(fileNameField.getText(), "cooking_recipe");
            Path target = ws.getCookingRecipesDir().resolve(name + ".json");
            try {
                CookingRecipeDocument.saveAll(target, variants);
                if (onWorkspaceChanged != null) onWorkspaceChanged.run();
                JOptionPane.showMessageDialog(this, I18n.pick("Рецепт котелка сохранён: ", "Cooking recipe saved: ") + target.getFileName());
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(
                        this,
                        I18n.pick("Не удалось сохранить рецепт котелка: ", "Failed to save cooking recipe: ") + ex.getMessage(),
                        I18n.pick("Ошибка", "Error"),
                        JOptionPane.ERROR_MESSAGE
                );
            }
        }

        private final class CookingSlotTableModel extends AbstractTableModel {
            private final String[] cols = {
                    I18n.pick("Слот", "Slot"),
                    I18n.pick("Допустимые предметы", "Valid Stacks"),
                    "Min",
                    "Max",
                    I18n.pick("Литры", "Litres")
            };

            @Override
            public int getRowCount() {
                return slots.size();
            }

            @Override
            public int getColumnCount() {
                return cols.length;
            }

            @Override
            public String getColumnName(int column) {
                return cols[column];
            }

            @Override
            public Object getValueAt(int rowIndex, int columnIndex) {
                MutableSlot s = slots.get(rowIndex);
                return switch (columnIndex) {
                    case 0 -> s.code;
                    case 1 -> formatStackSummary(s.validStacks);
                    case 2 -> s.minQuantity;
                    case 3 -> s.maxQuantity;
                    case 4 -> s.portionSizeLitres > 0 ? String.format(Locale.ROOT, "%.2f", s.portionSizeLitres) : "-";
                    default -> "";
                };
            }

            private String formatStackSummary(List<CookingRecipeDocument.StackRef> refs) {
                if (refs.isEmpty()) return I18n.pick("(пусто)", "(empty)");
                if (refs.size() == 1) return refs.get(0).code();
                return refs.get(0).code() + " (+" + (refs.size() - 1) + ")";
            }
        }
    }
}
