package at.vintagestory.modelcreator.modstudio.gui;

import at.vintagestory.modelcreator.ModelCreator;
import at.vintagestory.modelcreator.modstudio.I18n;
import at.vintagestory.modelcreator.modstudio.catalog.ModAssetCatalog;
import at.vintagestory.modelcreator.modstudio.project.ModInfo;
import at.vintagestory.modelcreator.modstudio.project.ModWorkspace;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.io.File;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Tab 10: modinfo.json editor (including editable mod dependencies table) and Vintage Story game directory.
 */
public class ModInfoTab extends JPanel {

    private final Supplier<ModWorkspace> workspaceSupplier;
    private final Runnable onSaved;

    private final JTextField modIdField = new JTextField(20);
    private final JTextField nameField = new JTextField(24);
    private final JComboBox<String> typeCombo = new JComboBox<>(new String[]{"content", "code", "theme"});
    private final JTextField versionField = new JTextField(12);
    private final JTextField authorsField = new JTextField(24);
    private final JTextArea descArea = new JTextArea(3, 24);
    private final JTextField vsGamePathField = new JTextField(28);

    private final DefaultTableModel depsModel = new DefaultTableModel(
            new Object[]{I18n.pick("ID мода (modid)", "Mod ID"), I18n.pick("Мин. версия", "Min Version")}, 0
    );
    private final JTable depsTable = new JTable(depsModel);

    private final JPanel formPanel;
    private final JPanel depsPanel;
    private final JPanel gamePanel;

    public ModInfoTab(Supplier<ModWorkspace> workspaceSupplier, Runnable onSaved) {
        this.workspaceSupplier = workspaceSupplier;
        this.onSaved = onSaved;

        setLayout(new BorderLayout(8, 8));
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        formPanel = new JPanel(new GridBagLayout());
        formPanel.setBorder(BorderFactory.createTitledBorder("modinfo.json"));
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(4, 4, 4, 4);
        g.fill = GridBagConstraints.HORIZONTAL;
        g.anchor = GridBagConstraints.NORTHWEST;

        addRow(formPanel, g, 0, "modid:", modIdField);
        addRow(formPanel, g, 1, I18n.pick("Название:", "Name:"), nameField);
        addRow(formPanel, g, 2, I18n.pick("Тип (type):", "Type:"), typeCombo);
        addRow(formPanel, g, 3, I18n.pick("Версия:", "Version:"), versionField);
        addRow(formPanel, g, 4, I18n.pick("Авторы:", "Authors:"), authorsField);
        addRow(formPanel, g, 5, I18n.pick("Описание:", "Description:"), new JScrollPane(descArea));

        // Dependencies table panel
        depsPanel = new JPanel(new BorderLayout(4, 4));
        depsPanel.setBorder(BorderFactory.createTitledBorder(
                I18n.pick("Зависимости мода (dependencies в modinfo.json)", "Mod Dependencies (modinfo.json)")));
        depsTable.setRowHeight(24);
        depsTable.setPreferredScrollableViewportSize(new Dimension(420, 110));
        depsPanel.add(new JScrollPane(depsTable), BorderLayout.CENTER);

        JPanel depsBtns = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        JButton addDepBtn = new JButton(I18n.pick("+ Зависимость", "+ Add Dependency"));
        JButton pickInstalledBtn = new JButton(I18n.pick("+ Из установленных модов...", "+ From Installed Mods..."));
        JButton removeDepBtn = new JButton(I18n.pick("Удалить", "Remove"));
        JButton saveBtn = new JButton(I18n.pick("Сохранить modinfo.json", "Save modinfo.json"));
        VsTheme.styleAccentButton(saveBtn);

        addDepBtn.addActionListener(e -> depsModel.addRow(new Object[]{"othermod", "1.0.0"}));
        pickInstalledBtn.addActionListener(e -> pickFromInstalledMods());
        removeDepBtn.addActionListener(e -> {
            int row = depsTable.getSelectedRow();
            if (row >= 0) depsModel.removeRow(row);
        });
        saveBtn.addActionListener(e -> saveModInfo());

        depsBtns.add(addDepBtn);
        depsBtns.add(pickInstalledBtn);
        depsBtns.add(removeDepBtn);
        depsBtns.add(Box.createHorizontalStrut(12));
        depsBtns.add(saveBtn);
        depsPanel.add(depsBtns, BorderLayout.SOUTH);

        gamePanel = new JPanel(new BorderLayout(6, 6));
        gamePanel.setBorder(BorderFactory.createTitledBorder(
                I18n.pick("Путь к установленной Vintage Story (для ванильных текстур, моделей и автопоиска)",
                        "Vintage Story Install Folder (for vanilla textures, shapes & autocomplete)")));
        vsGamePathField.setText(ModelCreator.prefs != null ? ModelCreator.prefs.get("vsGamePath", "") : "");
        JButton browseGame = new JButton("...");
        JButton saveGamePath = new JButton(I18n.pick("Применить", "Apply"));
        browseGame.addActionListener(e -> {
            JFileChooser fc = new JFileChooser(vsGamePathField.getText().isBlank() ? new File(".") : new File(vsGamePathField.getText()));
            fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
            if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
                vsGamePathField.setText(fc.getSelectedFile().getAbsolutePath());
                applyGamePath();
            }
        });
        saveGamePath.addActionListener(e -> applyGamePath());

        JPanel gameBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        gameBtns.add(browseGame);
        gameBtns.add(saveGamePath);
        gamePanel.add(vsGamePathField, BorderLayout.CENTER);
        gamePanel.add(gameBtns, BorderLayout.EAST);

        add(formPanel, BorderLayout.NORTH);
        add(depsPanel, BorderLayout.CENTER);
        add(gamePanel, BorderLayout.SOUTH);
    }

    public JComponent getModInfoComponent() { return formPanel; }
    public JComponent getDependenciesComponent() { return depsPanel; }
    public JComponent getGamePathComponent() { return gamePanel; }

    public void loadFromWorkspace() {
        ModWorkspace ws = workspaceSupplier.get();
        if (ws == null) return;
        ModInfo info = ws.getModInfo();
        modIdField.setText(info.getModId());
        nameField.setText(info.getName());
        typeCombo.setSelectedItem(info.getType());
        versionField.setText(info.getVersion());
        authorsField.setText(String.join(", ", info.getAuthors()));
        descArea.setText(info.getDescription());

        depsModel.setRowCount(0);
        for (Map.Entry<String, String> e : info.getDependencies().entrySet()) {
            depsModel.addRow(new Object[]{e.getKey(), e.getValue()});
        }
        if (ModelCreator.prefs != null) {
            vsGamePathField.setText(ModelCreator.prefs.get("vsGamePath", ""));
        }
    }

    private void pickFromInstalledMods() {
        ModAssetCatalog.getInstance().ensureLoadedAsync();
        List<ModAssetCatalog.ModSummary> mods = ModAssetCatalog.getInstance().getInstalledMods();
        ModWorkspace ws = workspaceSupplier.get();
        String ownId = ws != null ? ws.getModId() : "";
        List<ModAssetCatalog.ModSummary> choices = mods.stream()
                .filter(m -> !m.modId().equalsIgnoreCase(ownId))
                .toList();

        if (choices.isEmpty()) {
            JOptionPane.showMessageDialog(this, I18n.pick(
                    "В папке VintagestoryData\\Mods не найдено других установленных модов.",
                    "No other installed mods found in VintagestoryData\\Mods."));
            return;
        }

        ModAssetCatalog.ModSummary picked = (ModAssetCatalog.ModSummary) JOptionPane.showInputDialog(
                this,
                I18n.pick("Выберите мод для добавления в зависимости:", "Select a mod to add as dependency:"),
                I18n.pick("Установленные моды", "Installed Mods"),
                JOptionPane.PLAIN_MESSAGE,
                null,
                choices.toArray(),
                choices.get(0)
        );
        if (picked != null) {
            for (int i = 0; i < depsModel.getRowCount(); i++) {
                Object existing = depsModel.getValueAt(i, 0);
                if (existing != null && picked.modId().equalsIgnoreCase(existing.toString().trim())) {
                    depsModel.setValueAt(picked.version(), i, 1);
                    return;
                }
            }
            depsModel.addRow(new Object[]{picked.modId(), picked.version()});
        }
    }

    private void saveModInfo() {
        if (depsTable.isEditing()) {
            depsTable.getCellEditor().stopCellEditing();
        }
        ModWorkspace ws = workspaceSupplier.get();
        if (ws == null) return;
        ModInfo info = ws.getModInfo();
        info.setModId(modIdField.getText());
        info.setName(nameField.getText());
        info.setType(String.valueOf(typeCombo.getSelectedItem()));
        info.setVersion(versionField.getText());
        List<String> authors = Arrays.stream(authorsField.getText().split(","))
                .map(String::trim).filter(s -> !s.isBlank()).toList();
        info.setAuthors(authors);

        Map<String, String> deps = new LinkedHashMap<>();
        for (int i = 0; i < depsModel.getRowCount(); i++) {
            Object idObj = depsModel.getValueAt(i, 0);
            Object verObj = depsModel.getValueAt(i, 1);
            if (idObj == null || idObj.toString().isBlank()) continue;
            deps.put(idObj.toString().trim().toLowerCase(), verObj == null ? "" : verObj.toString().trim());
        }
        info.setDependencies(deps);
        info.setDescription(descArea.getText());
        try {
            ws.saveModInfo();
            if (onSaved != null) onSaved.run();
            JOptionPane.showMessageDialog(this, "modinfo.json saved.");
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Error saving modinfo.json: " + ex.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void applyGamePath() {
        if (ModelCreator.prefs != null) {
            ModelCreator.prefs.put("vsGamePath", vsGamePathField.getText().trim());
            ModAssetCatalog.getInstance().refreshAsync();
        }
    }

    private static void addRow(JPanel panel, GridBagConstraints g, int row, String label, Component comp) {
        g.gridx = 0; g.gridy = row; g.weightx = 0;
        panel.add(new JLabel(label), g);
        g.gridx = 1; g.weightx = 1.0;
        panel.add(comp, g);
    }
}
