package at.vintagestory.modelcreator.modstudio.gui;

import at.vintagestory.modelcreator.modstudio.I18n;
import at.vintagestory.modelcreator.modstudio.items.ItemDocument;
import at.vintagestory.modelcreator.modstudio.json.VsJson;
import com.google.gson.JsonObject;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;

/**
 * Tab 6: Collectible Behaviors and Item Attributes (quick toggles + arbitrary JSON editor).
 */
public class ItemBehaviorsTab extends JPanel {

    private final Runnable onModified;
    private boolean loading;

    private final DefaultTableModel behaviorsModel = new DefaultTableModel(
            new Object[]{I18n.pick("Имя поведения (name)", "Behavior Name"), I18n.pick("Свойства (JSON)", "Properties (JSON)")}, 0
    );
    private final JTable behaviorsTable = new JTable(behaviorsModel);

    private final JCheckBox shelvableBox = new JCheckBox("shelvable");
    private final JCheckBox displayCaseBox = new JCheckBox("displaycaseable");
    private final JCheckBox toolRackBox = new JCheckBox("toolrackable");
    private final JCheckBox groundStorableQuick = new JCheckBox("moldrackable");

    private final JTextArea attributesJsonArea = new JTextArea(10, 40);
    private final JLabel statusLabel = new JLabel(" ");
    private final JPanel behPanel;
    private final JPanel attrPanel;

    public ItemBehaviorsTab(Runnable onModified) {
        this.onModified = onModified;
        setLayout(new BorderLayout(8, 8));
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        // Behaviors section
        behPanel = new JPanel(new BorderLayout(4, 4));
        behPanel.setBorder(BorderFactory.createTitledBorder(I18n.pick("Поведения (behaviors)", "Behaviors")));
        behaviorsTable.setRowHeight(24);
        behaviorsTable.setPreferredScrollableViewportSize(new Dimension(500, 100));
        behaviorsModel.addTableModelListener(e -> notifyChanged());
        behPanel.add(new JScrollPane(behaviorsTable), BorderLayout.CENTER);

        JPanel behBtns = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        JButton addGround = new JButton("+ GroundStorable");
        JButton addCustomBeh = new JButton(I18n.pick("+ Поведение", "+ Custom Behavior"));
        JButton delBeh = new JButton(I18n.pick("Удалить", "Remove"));
        addGround.addActionListener(e -> {
            behaviorsModel.addRow(new Object[]{"GroundStorable", "{\"layout\": \"Quadrants\", \"collisionBox\": \"full\"}"});
            notifyChanged();
        });
        addCustomBeh.addActionListener(e -> {
            behaviorsModel.addRow(new Object[]{"CollectibleBehavior", "{}"});
            notifyChanged();
        });
        delBeh.addActionListener(e -> {
            int row = behaviorsTable.getSelectedRow();
            if (row >= 0) {
                behaviorsModel.removeRow(row);
                notifyChanged();
            }
        });
        behBtns.add(addGround);
        behBtns.add(addCustomBeh);
        behBtns.add(delBeh);
        behPanel.add(behBtns, BorderLayout.SOUTH);

        add(behPanel, BorderLayout.NORTH);

        // Attributes section
        attrPanel = new JPanel(new BorderLayout(6, 6));
        attrPanel.setBorder(BorderFactory.createTitledBorder(I18n.pick("Атрибуты (attributes) — быстрые флаги и произвольный JSON", "Attributes — Quick Flags & Raw JSON")));

        JPanel quickFlags = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 2));
        quickFlags.add(shelvableBox);
        quickFlags.add(displayCaseBox);
        quickFlags.add(toolRackBox);
        quickFlags.add(groundStorableQuick);

        JButton addLiquidBtn = new JButton("+ liquidContainerProps");
        JButton addHandbookBtn = new JButton("+ handbook");
        JButton applyAttrJson = new JButton(I18n.pick("Применить JSON атрибутов", "Apply Attributes JSON"));
        quickFlags.add(addLiquidBtn);
        quickFlags.add(addHandbookBtn);
        quickFlags.add(applyAttrJson);
        attrPanel.add(quickFlags, BorderLayout.NORTH);

        attributesJsonArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        attrPanel.add(new JScrollPane(attributesJsonArea), BorderLayout.CENTER);
        attrPanel.add(statusLabel, BorderLayout.SOUTH);

        add(attrPanel, BorderLayout.CENTER);

        shelvableBox.addActionListener(e -> toggleQuickAttr("shelvable", shelvableBox.isSelected()));
        displayCaseBox.addActionListener(e -> toggleQuickAttr("displaycaseable", displayCaseBox.isSelected()));
        toolRackBox.addActionListener(e -> toggleQuickAttr("toolrackable", toolRackBox.isSelected()));
        groundStorableQuick.addActionListener(e -> toggleQuickAttr("moldrackable", groundStorableQuick.isSelected()));

        addLiquidBtn.addActionListener(e -> insertAttrTemplate("liquidContainerProps", "{\"capacityLitres\": 2.0, \"transferSizeLitres\": 0.25}"));
        addHandbookBtn.addActionListener(e -> insertAttrTemplate("handbook", "{\"groupBy\": [\"customitem-*\"]}"));
        applyAttrJson.addActionListener(e -> {
            try {
                JsonObject parsed = VsJson.parseObject(attributesJsonArea.getText());
                attributesJsonArea.setText(VsJson.formatPretty(parsed));
                syncCheckboxesFromJson(parsed);
                statusLabel.setText(I18n.pick("Атрибуты применены.", "Attributes applied."));
                notifyChanged();
            } catch (Exception ex) {
                statusLabel.setText("JSON error: " + ex.getMessage());
            }
        });
    }

    public void loadFrom(ItemDocument doc) {
        loading = true;
        try {
            behaviorsModel.setRowCount(0);
            for (ItemDocument.BehaviorEntry b : doc.getBehaviors()) {
                behaviorsModel.addRow(new Object[]{b.name(), VsJson.formatPretty(b.properties())});
            }
            JsonObject attrs = doc.getAttributes();
            attributesJsonArea.setText(VsJson.formatPretty(attrs));
            syncCheckboxesFromJson(attrs);
            statusLabel.setText(" ");
        } finally {
            loading = false;
        }
    }

    public void applyTo(ItemDocument doc) {
        if (behaviorsTable.isEditing()) {
            behaviorsTable.getCellEditor().stopCellEditing();
        }
        List<ItemDocument.BehaviorEntry> list = new ArrayList<>();
        for (int i = 0; i < behaviorsModel.getRowCount(); i++) {
            Object nameObj = behaviorsModel.getValueAt(i, 0);
            Object propsObj = behaviorsModel.getValueAt(i, 1);
            if (nameObj == null || nameObj.toString().isBlank()) continue;
            JsonObject props = new JsonObject();
            if (propsObj != null && !propsObj.toString().isBlank()) {
                try {
                    props = VsJson.parseObject(propsObj.toString());
                } catch (Exception ignored) {
                }
            }
            list.add(new ItemDocument.BehaviorEntry(nameObj.toString().trim(), props));
        }
        doc.setBehaviors(list);

        try {
            JsonObject attrs = VsJson.parseObject(attributesJsonArea.getText());
            doc.setAttributes(attrs);
            statusLabel.setText(" ");
        } catch (Exception ex) {
            statusLabel.setText("Attributes JSON invalid (kept previous): " + ex.getMessage());
        }
    }

    private void toggleQuickAttr(String key, boolean enabled) {
        if (loading) return;
        try {
            JsonObject attrs = VsJson.parseObject(attributesJsonArea.getText());
            if (enabled) attrs.addProperty(key, true);
            else attrs.remove(key);
            attributesJsonArea.setText(VsJson.formatPretty(attrs));
            notifyChanged();
        } catch (Exception ex) {
            statusLabel.setText("JSON error: " + ex.getMessage());
        }
    }

    private void insertAttrTemplate(String key, String valueJson) {
        try {
            JsonObject attrs = VsJson.parseObject(attributesJsonArea.getText());
            attrs.add(key, VsJson.parse(valueJson));
            attributesJsonArea.setText(VsJson.formatPretty(attrs));
            notifyChanged();
        } catch (Exception ex) {
            statusLabel.setText("JSON error: " + ex.getMessage());
        }
    }

    private void syncCheckboxesFromJson(JsonObject attrs) {
        loading = true;
        try {
            shelvableBox.setSelected(VsJson.getBoolean(attrs, "shelvable", false));
            displayCaseBox.setSelected(VsJson.getBoolean(attrs, "displaycaseable", false));
            toolRackBox.setSelected(VsJson.getBoolean(attrs, "toolrackable", false));
            groundStorableQuick.setSelected(VsJson.getBoolean(attrs, "moldrackable", false));
        } finally {
            loading = false;
        }
    }

    public JComponent getBehaviorsComponent() { return behPanel; }
    public JComponent getAttributesComponent() { return attrPanel; }

    private void notifyChanged() {
        if (!loading && onModified != null) {
            onModified.run();
        }
    }
}
