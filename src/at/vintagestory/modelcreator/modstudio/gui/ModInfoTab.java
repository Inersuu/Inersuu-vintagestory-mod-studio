package at.vintagestory.modelcreator.modstudio.gui;

import at.vintagestory.modelcreator.ModelCreator;
import at.vintagestory.modelcreator.modstudio.I18n;
import at.vintagestory.modelcreator.modstudio.project.ModInfo;
import at.vintagestory.modelcreator.modstudio.project.ModWorkspace;

import javax.swing.*;
import java.awt.*;
import java.io.File;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Tab 10: modinfo.json editor and Vintage Story game directory configuration.
 */
public class ModInfoTab extends JPanel {

    private final Supplier<ModWorkspace> workspaceSupplier;
    private final Runnable onSaved;

    private final JTextField modIdField = new JTextField(20);
    private final JTextField nameField = new JTextField(24);
    private final JComboBox<String> typeCombo = new JComboBox<>(new String[]{"content", "code", "theme"});
    private final JTextField versionField = new JTextField(12);
    private final JTextField authorsField = new JTextField(24);
    private final JTextField gameDepField = new JTextField(12);
    private final JTextArea descArea = new JTextArea(4, 24);
    private final JTextField vsGamePathField = new JTextField(28);
    private final JPanel formPanel;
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
        addRow(formPanel, g, 5, I18n.pick("Зависимость game:", "Dependency 'game':"), gameDepField);
        addRow(formPanel, g, 6, I18n.pick("Описание:", "Description:"), new JScrollPane(descArea));

        JButton saveBtn = new JButton(I18n.pick("Сохранить modinfo.json", "Save modinfo.json"));
        saveBtn.addActionListener(e -> saveModInfo());
        g.gridx = 1; g.gridy = 7; g.fill = GridBagConstraints.NONE;
        formPanel.add(saveBtn, g);

        gamePanel = new JPanel(new BorderLayout(6, 6));
        gamePanel.setBorder(BorderFactory.createTitledBorder(
                I18n.pick("Путь к установленной Vintage Story (для ванильных текстур и моделей)",
                        "Vintage Story Install Folder (for vanilla textures & shapes)")));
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
        add(gamePanel, BorderLayout.SOUTH);
    }

    public JComponent getModInfoComponent() { return formPanel; }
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
        gameDepField.setText(info.getDependencies().getOrDefault("game", "1.20.0"));
        descArea.setText(info.getDescription());
    }

    private void saveModInfo() {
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
        Map<String, String> deps = new LinkedHashMap<>(info.getDependencies());
        if (!gameDepField.getText().isBlank()) {
            deps.put("game", gameDepField.getText().trim());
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
        }
    }

    private static void addRow(JPanel panel, GridBagConstraints g, int row, String label, Component comp) {
        g.gridx = 0; g.gridy = row; g.weightx = 0;
        panel.add(new JLabel(label), g);
        g.gridx = 1; g.weightx = 1.0;
        panel.add(comp, g);
    }
}
