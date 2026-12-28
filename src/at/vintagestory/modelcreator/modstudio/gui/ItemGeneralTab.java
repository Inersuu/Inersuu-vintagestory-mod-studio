package at.vintagestory.modelcreator.modstudio.gui;

import at.vintagestory.modelcreator.modstudio.I18n;
import at.vintagestory.modelcreator.modstudio.items.ItemDocument;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Tab 1: General item properties, creative inventory tabs, and variant groups.
 */
public class ItemGeneralTab extends JPanel {

    private static final String[] COMMON_CLASSES = {
            "Item", "ItemFood", "ItemWearable", "ItemAxe", "ItemPickaxe", "ItemShovel",
            "ItemKnife", "ItemHoe", "ItemScythe", "ItemHammer", "ItemChisel", "ItemSword",
            "ItemSpear", "ItemBow", "ItemSling", "ItemLiquidContainer", "ItemNugget",
            "ItemIngot", "ItemOre", "ItemPlantableSeed", "ItemTreeSeed", "ItemPotion",
            "ItemPoultice", "ItemBook", "ItemCattailRoot", "ItemFirestarter", "ItemDryGrass"
    };

    private static final String[] CREATIVE_TABS = {
            "general", "items", "tools", "resources", "clothing", "deco", "mechanics", "construction"
    };

    private final Runnable onModified;
    private boolean loading;

    private final JTextField codeField = new JTextField(20);
    private final JComboBox<String> classCombo = new JComboBox<>(COMMON_CLASSES);
    private final JSpinner stackSpinner = new JSpinner(new SpinnerNumberModel(64, 1, 9999, 1));
    private final JSpinner durabilitySpinner = new JSpinner(new SpinnerNumberModel(0, 0, 100000, 10));
    private final JSpinner densitySpinner = new JSpinner(new SpinnerNumberModel(0, 0, 50000, 50));
    private final JSpinner storageFlagsSpinner = new JSpinner(new SpinnerNumberModel(0, 0, 65535, 1));
    private final Map<String, JCheckBox> creativeTabBoxes = new LinkedHashMap<>();
    private final JPanel creativePanel;
    private final JPanel variantsPanel;

    private final DefaultTableModel variantsModel = new DefaultTableModel(
            new Object[]{"Code (e.g. metal)", "States (comma-separated)", "loadFromProperties"}, 0
    );
    private final JTable variantsTable = new JTable(variantsModel);

    public ItemGeneralTab(Runnable onModified) {
        this.onModified = onModified;
        setLayout(new BorderLayout(8, 8));
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        classCombo.setEditable(true);

        JPanel form = new JPanel(new GridBagLayout());
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(4, 4, 4, 4);
        g.fill = GridBagConstraints.HORIZONTAL;
        g.anchor = GridBagConstraints.WEST;

        addRow(form, g, 0, I18n.pick("Код предмета (code):", "Item Code:"), codeField);
        addRow(form, g, 1, I18n.pick("Класс (class):", "Item Class:"), classCombo);
        addRow(form, g, 2, I18n.pick("Макс. стак (maxstacksize):", "Max Stack Size:"), stackSpinner);
        addRow(form, g, 3, I18n.pick("Прочность (0 = нет):", "Durability (0 = none):"), durabilitySpinner);
        addRow(form, g, 4, I18n.pick("Плотность (materialDensity, 0 = авто):", "Material Density (0 = auto):"), densitySpinner);
        addRow(form, g, 5, I18n.pick("StorageFlags (0 = авто):", "StorageFlags (0 = auto):"), storageFlagsSpinner);

        creativePanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 2));
        creativePanel.setBorder(BorderFactory.createTitledBorder(I18n.pick("Вкладки креатива (creativeinventory)", "Creative Inventory Tabs")));
        for (String tab : CREATIVE_TABS) {
            JCheckBox cb = new JCheckBox(tab);
            cb.addActionListener(e -> notifyChanged());
            creativeTabBoxes.put(tab, cb);
            creativePanel.add(cb);
        }

        JPanel top = new JPanel(new BorderLayout(6, 6));
        top.add(form, BorderLayout.NORTH);
        top.add(creativePanel, BorderLayout.CENTER);
        add(top, BorderLayout.NORTH);

        // Variants table
        variantsPanel = new JPanel(new BorderLayout(4, 4));
        variantsPanel.setBorder(BorderFactory.createTitledBorder(I18n.pick("Варианты предмета (variantgroups)", "Variant Groups")));
        variantsTable.setRowHeight(24);
        variantsModel.addTableModelListener(e -> notifyChanged());
        variantsPanel.add(new JScrollPane(variantsTable), BorderLayout.CENTER);

        JPanel varButtons = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        JButton addVar = new JButton(I18n.pick("+ Добавить группу", "+ Add Group"));
        JButton delVar = new JButton(I18n.pick("Удалить", "Remove"));
        addVar.addActionListener(e -> {
            variantsModel.addRow(new Object[]{"type", "a, b", ""});
            notifyChanged();
        });
        delVar.addActionListener(e -> {
            int row = variantsTable.getSelectedRow();
            if (row >= 0) {
                variantsModel.removeRow(row);
                notifyChanged();
            }
        });
        varButtons.add(addVar);
        varButtons.add(delVar);
        variantsPanel.add(varButtons, BorderLayout.SOUTH);

        add(variantsPanel, BorderLayout.CENTER);

        codeField.addActionListener(e -> notifyChanged());
        codeField.getDocument().addDocumentListener(SimpleDocListener.of(this::notifyChanged));
        classCombo.addActionListener(e -> notifyChanged());
        stackSpinner.addChangeListener(e -> notifyChanged());
        durabilitySpinner.addChangeListener(e -> notifyChanged());
        densitySpinner.addChangeListener(e -> notifyChanged());
        storageFlagsSpinner.addChangeListener(e -> notifyChanged());
    }

    public void loadFrom(ItemDocument doc) {
        loading = true;
        try {
            codeField.setText(doc.getCode());
            classCombo.setSelectedItem(doc.getItemClass());
            stackSpinner.setValue(doc.getMaxStackSize());
            durabilitySpinner.setValue(doc.getDurability() != null ? doc.getDurability() : 0);
            densitySpinner.setValue(doc.getMaterialDensity() != null ? doc.getMaterialDensity() : 0);
            storageFlagsSpinner.setValue(doc.getStorageFlags() != null ? doc.getStorageFlags() : 0);

            List<String> activeTabs = doc.getCreativeInventoryTabs();
            for (Map.Entry<String, JCheckBox> e : creativeTabBoxes.entrySet()) {
                e.getValue().setSelected(activeTabs.contains(e.getKey()));
            }

            variantsModel.setRowCount(0);
            for (ItemDocument.VariantGroup g : doc.getVariantGroups()) {
                variantsModel.addRow(new Object[]{
                        g.code(),
                        String.join(", ", g.states()),
                        g.loadFromProperties()
                });
            }
        } finally {
            loading = false;
        }
    }

    public void applyTo(ItemDocument doc) {
        if (variantsTable.isEditing()) {
            variantsTable.getCellEditor().stopCellEditing();
        }
        doc.setCode(codeField.getText());
        Object cls = classCombo.getSelectedItem();
        doc.setItemClass(cls != null ? cls.toString() : "Item");
        doc.setMaxStackSize(((Number) stackSpinner.getValue()).intValue());
        int dur = ((Number) durabilitySpinner.getValue()).intValue();
        doc.setDurability(dur > 0 ? dur : null);
        int dens = ((Number) densitySpinner.getValue()).intValue();
        doc.setMaterialDensity(dens > 0 ? dens : null);
        int sf = ((Number) storageFlagsSpinner.getValue()).intValue();
        doc.setStorageFlags(sf > 0 ? sf : null);

        List<String> tabs = new ArrayList<>();
        for (Map.Entry<String, JCheckBox> e : creativeTabBoxes.entrySet()) {
            if (e.getValue().isSelected()) tabs.add(e.getKey());
        }
        doc.setCreativeInventoryTabs(tabs);

        List<ItemDocument.VariantGroup> groups = new ArrayList<>();
        for (int i = 0; i < variantsModel.getRowCount(); i++) {
            String vCode = str(variantsModel.getValueAt(i, 0));
            String statesRaw = str(variantsModel.getValueAt(i, 1));
            String loadFrom = str(variantsModel.getValueAt(i, 2));
            if (vCode.isBlank()) continue;
            List<String> states = Arrays.stream(statesRaw.split(","))
                    .map(String::trim)
                    .filter(s -> !s.isBlank())
                    .toList();
            groups.add(new ItemDocument.VariantGroup(vCode, states, loadFrom));
        }
        doc.setVariantGroups(groups);
    }

    public JComponent getCodeComponent() { return codeField; }
    public JComponent getClassComponent() { return classCombo; }
    public JComponent getStackComponent() { return stackSpinner; }
    public JComponent getDurabilityComponent() { return durabilitySpinner; }
    public JComponent getCreativeComponent() { return creativePanel; }
    public JComponent getVariantsComponent() { return variantsPanel; }

    private void notifyChanged() {
        if (!loading && onModified != null) {
            onModified.run();
        }
    }

    private static String str(Object o) {
        return o == null ? "" : o.toString().trim();
    }

    private static void addRow(JPanel panel, GridBagConstraints g, int row, String label, Component comp) {
        g.gridx = 0;
        g.gridy = row;
        g.weightx = 0;
        panel.add(new JLabel(label), g);
        g.gridx = 1;
        g.weightx = 1.0;
        panel.add(comp, g);
    }
}
