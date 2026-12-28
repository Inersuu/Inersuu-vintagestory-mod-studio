package at.vintagestory.modelcreator.modstudio.gui;

import at.vintagestory.modelcreator.modstudio.I18n;
import at.vintagestory.modelcreator.modstudio.items.ItemDocument;
import at.vintagestory.modelcreator.modstudio.project.ModWorkspace;
import at.vintagestory.modelcreator.modstudio.recipes.GridRecipeDocument;

import javax.swing.*;
import java.awt.*;
import java.nio.file.Path;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Tab 8: Visual 3x3 Vintage Story grid recipe editor (recipes/grid/*.json).
 */
public class GridRecipeTab extends JPanel {

    private final Supplier<ModWorkspace> workspaceSupplier;
    private final Supplier<ItemDocument> activeItemSupplier;
    private final Runnable onWorkspaceChanged;

    private final JTextField fileNameField = new JTextField("custom_recipe", 18);
    private final JTextField[][] cells = new JTextField[3][3];
    private final JCheckBox shapelessCheck = new JCheckBox("shapeless");
    private final JComboBox<String> outputTypeCombo = new JComboBox<>(new String[]{"item", "block"});
    private final JTextField outputCodeField = new JTextField(20);
    private final JSpinner outputQtySpinner = new JSpinner(new SpinnerNumberModel(1, 1, 64, 1));
    private final JTextArea previewArea = new JTextArea(10, 36);
    private final JPanel gridWrapper;

    private GridRecipeDocument currentRecipe = new GridRecipeDocument();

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

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        top.add(new JLabel(I18n.pick("Файл рецепта:", "Recipe File:")));
        top.add(fileNameField);
        top.add(new JLabel(".json"));
        top.add(shapelessCheck);

        JButton useItemOutBtn = new JButton(I18n.pick("Текущий предмет на выход", "Use Active Item as Output"));
        JButton clearGridBtn = new JButton(I18n.pick("Очистить сетку", "Clear Grid"));
        JButton saveRecipeBtn = new JButton(I18n.pick("Сохранить рецепт", "Save Recipe"));
        top.add(useItemOutBtn);
        top.add(clearGridBtn);
        top.add(saveRecipeBtn);
        add(top, BorderLayout.NORTH);

        // 3x3 Crafting Grid
        gridWrapper = new JPanel(new BorderLayout(6, 6));
        gridWrapper.setBorder(BorderFactory.createTitledBorder(
                I18n.pick("Сетка крафта 3×3 (укажите код предмета, напр. game:stick или block:game:planks-*)",
                        "3×3 Crafting Grid (enter code, e.g. game:stick or block:game:planks-*)")));

        JPanel gridPanel = new JPanel(new GridLayout(3, 3, 6, 6));
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 3; c++) {
                JTextField tf = new JTextField(14);
                tf.setToolTipText(I18n.pick("Пусто = нет ингредиента; префикс block: для блока", "Empty = blank slot; prefix block: for blocks"));
                tf.getDocument().addDocumentListener(SimpleDocListener.of(this::rebuildPreview));
                cells[r][c] = tf;
                gridPanel.add(tf);
            }
        }
        gridWrapper.add(gridPanel, BorderLayout.CENTER);

        JPanel outputRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        outputRow.setBorder(BorderFactory.createTitledBorder(I18n.pick("Результат крафта (output)", "Output")));
        outputRow.add(new JLabel("Type:"));
        outputRow.add(outputTypeCombo);
        outputRow.add(new JLabel("Code:"));
        outputRow.add(outputCodeField);
        outputRow.add(new JLabel("Qty:"));
        outputRow.add(outputQtySpinner);
        gridWrapper.add(outputRow, BorderLayout.SOUTH);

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
            for (int r = 0; r < 3; r++) {
                for (int c = 0; c < 3; c++) {
                    cells[r][c].setText("");
                }
            }
            rebuildPreview();
        });

        saveRecipeBtn.addActionListener(e -> saveCurrentRecipe());
        rebuildPreview();
    }

    public JComponent getGridComponent() {
        return gridWrapper;
    }

    public void loadRecipeFile(Path file) {
        try {
            currentRecipe = GridRecipeDocument.load(file);
            String name = file.getFileName().toString();
            if (name.endsWith(".json")) name = name.substring(0, name.length() - 5);
            fileNameField.setText(name);
            shapelessCheck.setSelected(currentRecipe.isShapeless());
            outputTypeCombo.setSelectedItem(currentRecipe.getOutputType());
            outputCodeField.setText(currentRecipe.getOutputCode());
            outputQtySpinner.setValue(currentRecipe.getOutputQuantity());

            String[][] grid = currentRecipe.extractGrid3x3();
            for (int r = 0; r < 3; r++) {
                for (int c = 0; c < 3; c++) {
                    cells[r][c].setText(grid[r][c] != null ? grid[r][c] : "");
                }
            }
            rebuildPreview();
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Failed to open recipe: " + ex.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void rebuildPreview() {
        String[][] grid = new String[3][3];
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 3; c++) {
                grid[r][c] = cells[r][c].getText();
            }
        }
        currentRecipe.setShapeless(shapelessCheck.isSelected());
        currentRecipe.applyGrid(grid, Map.of());
        currentRecipe.setOutput(
                String.valueOf(outputTypeCombo.getSelectedItem()),
                outputCodeField.getText(),
                ((Number) outputQtySpinner.getValue()).intValue()
        );
        previewArea.setText(currentRecipe.toPrettyJson());
        previewArea.setCaretPosition(0);
    }

    private void saveCurrentRecipe() {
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
            currentRecipe.save(target);
            if (onWorkspaceChanged != null) onWorkspaceChanged.run();
            JOptionPane.showMessageDialog(this, I18n.pick("Рецепт сохранён: ", "Recipe saved: ") + target.getFileName());
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Failed to save recipe: " + ex.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
        }
    }
}
