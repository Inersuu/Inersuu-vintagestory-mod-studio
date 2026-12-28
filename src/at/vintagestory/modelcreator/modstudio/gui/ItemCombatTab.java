package at.vintagestory.modelcreator.modstudio.gui;

import at.vintagestory.modelcreator.modstudio.I18n;
import at.vintagestory.modelcreator.modstudio.items.ItemDocument;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Tab 4: Tool properties, combat stats, durability damage sources, and material mining speeds.
 */
public class ItemCombatTab extends JPanel {

    private static final String[] TOOLS = {
            "", "pickaxe", "axe", "shovel", "knife", "hoe", "scythe", "shears",
            "hammer", "saw", "chisel", "sword", "spear", "bow", "sling",
            "wrench", "cleaver", "club", "crushing", "probe"
    };

    private static final String[] MATERIALS = {
            "wood", "stone", "soil", "metal", "ore", "plant", "leaves",
            "cloth", "ceramic", "glass", "ice", "snow", "sand", "gravel", "brick"
    };

    private final Runnable onModified;
    private boolean loading;

    private final JComboBox<String> toolCombo = new JComboBox<>(TOOLS);
    private final JSpinner toolTierSpinner = new JSpinner(new SpinnerNumberModel(-1, -1, 10, 1));
    private final JSpinner attackPowerSpinner = new JSpinner(new SpinnerNumberModel(0.0, 0.0, 100.0, 0.25));
    private final JSpinner attackRangeSpinner = new JSpinner(new SpinnerNumberModel(0.0, 0.0, 20.0, 0.1));
    private final JCheckBox dmgBlockBreaking = new JCheckBox("blockbreaking");
    private final JCheckBox dmgAttacking = new JCheckBox("attacking");
    private final JPanel speedPanel;

    private final DefaultTableModel speedModel = new DefaultTableModel(
            new Object[]{I18n.pick("Материал блока", "Block Material"), I18n.pick("Множитель скорости", "Speed Multiplier")}, 0
    );
    private final JTable speedTable = new JTable(speedModel);

    public ItemCombatTab(Runnable onModified) {
        this.onModified = onModified;
        setLayout(new BorderLayout(8, 8));
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        toolCombo.setEditable(true);

        JPanel form = new JPanel(new GridBagLayout());
        form.setBorder(BorderFactory.createTitledBorder(I18n.pick("Инструмент и оружие", "Tool & Weapon Stats")));
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(4, 4, 4, 4);
        g.fill = GridBagConstraints.HORIZONTAL;

        addRow(form, g, 0, I18n.pick("Тип инструмента (tool):", "Tool Type:"), toolCombo);
        addRow(form, g, 1, I18n.pick("Уровень (tooltier, -1 = нет):", "Tool Tier (-1 = none):"), toolTierSpinner);
        addRow(form, g, 2, I18n.pick("Урон (attackpower, 0 = нет):", "Attack Power (0 = none):"), attackPowerSpinner);
        addRow(form, g, 3, I18n.pick("Дальность (attackRange, 0 = авто):", "Attack Range (0 = default):"), attackRangeSpinner);

        JPanel dmgPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        dmgPanel.add(dmgBlockBreaking);
        dmgPanel.add(dmgAttacking);
        addRow(form, g, 4, I18n.pick("Тратит прочность (damagedby):", "Damaged By:"), dmgPanel);

        add(form, BorderLayout.NORTH);

        speedPanel = new JPanel(new BorderLayout(4, 4));
        speedPanel.setBorder(BorderFactory.createTitledBorder(I18n.pick("Скорость добычи по материалам (miningspeed)", "Mining Speed by Material")));
        speedTable.setRowHeight(24);
        speedModel.addTableModelListener(e -> notifyChanged());
        speedPanel.add(new JScrollPane(speedTable), BorderLayout.CENTER);

        JPanel btns = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        JComboBox<String> matQuick = new JComboBox<>(MATERIALS);
        matQuick.setEditable(true);
        JButton addSpeed = new JButton(I18n.pick("+ Добавить материал", "+ Add Material"));
        JButton delSpeed = new JButton(I18n.pick("Удалить", "Remove"));
        addSpeed.addActionListener(e -> {
            Object mat = matQuick.getSelectedItem();
            speedModel.addRow(new Object[]{mat != null ? mat.toString() : "stone", 3.0});
            notifyChanged();
        });
        delSpeed.addActionListener(e -> {
            int row = speedTable.getSelectedRow();
            if (row >= 0) {
                speedModel.removeRow(row);
                notifyChanged();
            }
        });
        btns.add(matQuick);
        btns.add(addSpeed);
        btns.add(delSpeed);
        speedPanel.add(btns, BorderLayout.SOUTH);

        add(speedPanel, BorderLayout.CENTER);

        toolCombo.addActionListener(e -> notifyChanged());
        toolTierSpinner.addChangeListener(e -> notifyChanged());
        attackPowerSpinner.addChangeListener(e -> notifyChanged());
        attackRangeSpinner.addChangeListener(e -> notifyChanged());
        dmgBlockBreaking.addActionListener(e -> notifyChanged());
        dmgAttacking.addActionListener(e -> notifyChanged());
    }

    public void loadFrom(ItemDocument doc) {
        loading = true;
        try {
            toolCombo.setSelectedItem(doc.getTool());
            toolTierSpinner.setValue(doc.getToolTier() != null ? doc.getToolTier() : -1);
            attackPowerSpinner.setValue(doc.getAttackPower() != null ? doc.getAttackPower() : 0.0);
            attackRangeSpinner.setValue(doc.getAttackRange() != null ? doc.getAttackRange() : 0.0);

            List<String> dmg = doc.getDamagedBy();
            dmgBlockBreaking.setSelected(dmg.contains("blockbreaking"));
            dmgAttacking.setSelected(dmg.contains("attacking"));

            speedModel.setRowCount(0);
            for (Map.Entry<String, Double> e : doc.getMiningSpeed().entrySet()) {
                speedModel.addRow(new Object[]{e.getKey(), e.getValue()});
            }
        } finally {
            loading = false;
        }
    }

    public void applyTo(ItemDocument doc) {
        if (speedTable.isEditing()) {
            speedTable.getCellEditor().stopCellEditing();
        }
        Object tool = toolCombo.getSelectedItem();
        doc.setTool(tool != null ? tool.toString() : "");

        int tier = ((Number) toolTierSpinner.getValue()).intValue();
        doc.setToolTier(tier >= 0 ? tier : null);

        double ap = ((Number) attackPowerSpinner.getValue()).doubleValue();
        doc.setAttackPower(ap > 0 ? ap : null);

        double ar = ((Number) attackRangeSpinner.getValue()).doubleValue();
        doc.setAttackRange(ar > 0 ? ar : null);

        List<String> dmg = new ArrayList<>();
        if (dmgBlockBreaking.isSelected()) dmg.add("blockbreaking");
        if (dmgAttacking.isSelected()) dmg.add("attacking");
        doc.setDamagedBy(dmg);

        Map<String, Double> speeds = new LinkedHashMap<>();
        for (int i = 0; i < speedModel.getRowCount(); i++) {
            Object k = speedModel.getValueAt(i, 0);
            Object v = speedModel.getValueAt(i, 1);
            if (k == null || k.toString().isBlank() || v == null) continue;
            try {
                double d = Double.parseDouble(v.toString().trim());
                if (d > 0) speeds.put(k.toString().trim(), d);
            } catch (NumberFormatException ignored) {
            }
        }
        doc.setMiningSpeed(speeds);
    }

    public JComponent getToolComponent() { return toolCombo; }
    public JComponent getAttackComponent() { return attackPowerSpinner; }
    public JComponent getSpeedComponent() { return speedPanel; }

    private void notifyChanged() {
        if (!loading && onModified != null) {
            onModified.run();
        }
    }

    private static void addRow(JPanel panel, GridBagConstraints g, int row, String label, Component comp) {
        g.gridx = 0; g.gridy = row; g.weightx = 0;
        panel.add(new JLabel(label), g);
        g.gridx = 1; g.weightx = 1.0;
        panel.add(comp, g);
    }
}
