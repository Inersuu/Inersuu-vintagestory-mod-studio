package at.vintagestory.modelcreator.modstudio.gui;

import at.vintagestory.modelcreator.modstudio.I18n;
import at.vintagestory.modelcreator.modstudio.items.ItemDocument;
import at.vintagestory.modelcreator.modstudio.lang.LangManager;
import at.vintagestory.modelcreator.modstudio.project.ModWorkspace;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Tab 7: Side-by-side RU/EN localization table for the current item (including expanded variants)
 * saved straight into assets/<modid>/lang/en.json and lang/ru.json.
 */
public class ItemLangTab extends JPanel {

    private final Supplier<ModWorkspace> workspaceSupplier;
    private final DefaultTableModel model = new DefaultTableModel(
            new Object[]{I18n.pick("Ключ локализации", "Lang Key"), "English (en.json)", "Русский (ru.json)"}, 0
    );
    private final JTable table = new JTable(model);
    private final JLabel statusLabel = new JLabel(" ");

    public ItemLangTab(Supplier<ModWorkspace> workspaceSupplier) {
        this.workspaceSupplier = workspaceSupplier;
        setLayout(new BorderLayout(8, 8));
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        table.setRowHeight(24);
        add(new JScrollPane(table), BorderLayout.CENTER);

        JPanel btns = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        JButton addKeyBtn = new JButton(I18n.pick("+ Ключ", "+ Add Key"));
        JButton saveLangBtn = new JButton(I18n.pick("Сохранить en.json и ru.json", "Save en.json & ru.json"));
        btns.add(addKeyBtn);
        btns.add(saveLangBtn);
        btns.add(statusLabel);
        add(btns, BorderLayout.SOUTH);

        addKeyBtn.addActionListener(e -> model.addRow(new Object[]{"item-custom", "", ""}));
        saveLangBtn.addActionListener(e -> saveTranslations());
    }

    public JComponent getLangTableComponent() {
        return table;
    }

    public void loadForItem(ItemDocument doc) {
        model.setRowCount(0);
        ModWorkspace ws = workspaceSupplier.get();
        if (ws == null || doc == null) return;

        try {
            LangManager lm = new LangManager(ws);
            Map<String, String> en = lm.load("en");
            Map<String, String> ru = lm.load("ru");

            List<String> keys = lm.expectedItemKeys(doc);
            for (String key : keys) {
                model.addRow(new Object[]{key, en.getOrDefault(key, ""), ru.getOrDefault(key, "")});
            }
            statusLabel.setText(I18n.pick("Загружено ключей: ", "Loaded keys: ") + keys.size());
        } catch (Exception ex) {
            statusLabel.setText("Error loading lang: " + ex.getMessage());
        }
    }

    public void saveTranslations() {
        if (table.isEditing()) {
            table.getCellEditor().stopCellEditing();
        }
        ModWorkspace ws = workspaceSupplier.get();
        if (ws == null) return;

        Map<String, String> enUpdates = new LinkedHashMap<>();
        Map<String, String> ruUpdates = new LinkedHashMap<>();
        for (int i = 0; i < model.getRowCount(); i++) {
            Object kObj = model.getValueAt(i, 0);
            if (kObj == null || kObj.toString().isBlank()) continue;
            String key = kObj.toString().trim();
            String enVal = model.getValueAt(i, 1) == null ? "" : model.getValueAt(i, 1).toString();
            String ruVal = model.getValueAt(i, 2) == null ? "" : model.getValueAt(i, 2).toString();
            if (!enVal.isBlank()) enUpdates.put(key, enVal);
            if (!ruVal.isBlank()) ruUpdates.put(key, ruVal);
        }

        try {
            LangManager lm = new LangManager(ws);
            lm.putAndSave("en", enUpdates);
            lm.putAndSave("ru", ruUpdates);
            statusLabel.setText(I18n.pick("Переводы сохранены (en.json / ru.json).", "Translations saved (en.json / ru.json)."));
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Failed to save lang files: " + ex.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
        }
    }
}
