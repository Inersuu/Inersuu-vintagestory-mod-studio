package at.vintagestory.modelcreator.modstudio.gui;

import at.vintagestory.modelcreator.modstudio.I18n;
import at.vintagestory.modelcreator.modstudio.items.ItemDocument;
import at.vintagestory.modelcreator.modstudio.items.ItemPresets;
import at.vintagestory.modelcreator.modstudio.project.ModWorkspace;

import javax.swing.*;
import java.awt.*;
import java.io.File;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

/**
 * Dialogs for creating a new Vintage Story mod workspace or a new custom item from presets.
 */
public final class ModDialogs {

    private ModDialogs() {
    }

    public static ModWorkspace showNewModDialog(Component parent) {
        JTextField modIdField = new JTextField("mymod", 24);
        JTextField nameField = new JTextField("My Vintage Story Mod", 24);
        JTextField versionField = new JTextField("1.0.0", 12);
        JTextField authorsField = new JTextField(System.getProperty("user.name", "Author"), 24);
        JTextField gameVerField = new JTextField("1.20.0", 12);
        JTextField descField = new JTextField("Custom items and models", 24);
        JTextField dirField = new JTextField(
                Path.of(System.getProperty("user.home"), "Documents", "VSMods", "mymod").toString(), 28
        );
        JButton browseBtn = new JButton("...");
        browseBtn.addActionListener(e -> {
            JFileChooser fc = new JFileChooser(dirField.getText());
            fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
            if (fc.showSaveDialog(parent) == JFileChooser.APPROVE_OPTION) {
                dirField.setText(fc.getSelectedFile().getAbsolutePath());
            }
        });

        JPanel dirRow = new JPanel(new BorderLayout(4, 0));
        dirRow.add(dirField, BorderLayout.CENTER);
        dirRow.add(browseBtn, BorderLayout.EAST);

        JPanel form = new JPanel(new GridBagLayout());
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(4, 4, 4, 4);
        g.fill = GridBagConstraints.HORIZONTAL;
        g.anchor = GridBagConstraints.WEST;

        addRow(form, g, 0, "Mod ID (a-z0-9_):", modIdField);
        addRow(form, g, 1, I18n.pick("Название мода:", "Mod Name:"), nameField);
        addRow(form, g, 2, I18n.pick("Версия:", "Version:"), versionField);
        addRow(form, g, 3, I18n.pick("Авторы (через запятую):", "Authors (comma-separated):"), authorsField);
        addRow(form, g, 4, I18n.pick("Версия игры:", "Game Version:"), gameVerField);
        addRow(form, g, 5, I18n.pick("Описание:", "Description:"), descField);
        addRow(form, g, 6, I18n.pick("Папка мода:", "Mod Folder:"), dirRow);

        int res = JOptionPane.showConfirmDialog(
                parent,
                form,
                I18n.pick("Создать новый мод Vintage Story", "Create New Vintage Story Mod"),
                JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.PLAIN_MESSAGE
        );
        if (res != JOptionPane.OK_OPTION) {
            return null;
        }

        String modId = modIdField.getText().trim().toLowerCase().replaceAll("[^a-z0-9_]", "");
        if (modId.isBlank()) {
            JOptionPane.showMessageDialog(parent, I18n.pick("Mod ID не может быть пустым.", "Mod ID cannot be empty."), "Error", JOptionPane.ERROR_MESSAGE);
            return null;
        }

        List<String> authors = Arrays.stream(authorsField.getText().split(","))
                .map(String::trim)
                .filter(s -> !s.isBlank())
                .toList();

        try {
            return ModWorkspace.createNew(
                    Path.of(dirField.getText().trim()),
                    modId,
                    nameField.getText().trim(),
                    versionField.getText().trim(),
                    descField.getText().trim(),
                    authors,
                    gameVerField.getText().trim()
            );
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(parent, "Failed to create mod: " + ex.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
            return null;
        }
    }

    public static ModWorkspace showOpenModDialog(Component parent, Path initialDir) {
        JFileChooser chooser = new JFileChooser(initialDir != null ? initialDir.toFile() : new File("."));
        chooser.setDialogTitle(I18n.pick("Выберите папку мода (где лежит modinfo.json)", "Select Mod Folder (containing modinfo.json)"));
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        if (chooser.showOpenDialog(parent) != JFileChooser.APPROVE_OPTION) {
            return null;
        }
        try {
            return ModWorkspace.open(chooser.getSelectedFile().toPath());
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(parent, "Failed to open mod: " + ex.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
            return null;
        }
    }

    public static ItemDocument showNewItemDialog(Component parent, ModWorkspace ws) {
        JTextField codeField = new JTextField("customitem", 20);
        JComboBox<ItemPresets.PresetType> presetBox = new JComboBox<>(ItemPresets.PresetType.values());
        JTextField subFolderField = new JTextField("", 20);

        JPanel form = new JPanel(new GridBagLayout());
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(4, 4, 4, 4);
        g.fill = GridBagConstraints.HORIZONTAL;
        g.anchor = GridBagConstraints.WEST;

        addRow(form, g, 0, I18n.pick("Код предмета (code):", "Item Code:"), codeField);
        addRow(form, g, 1, I18n.pick("Шаблон (пресет):", "Preset Template:"), presetBox);
        addRow(form, g, 2, I18n.pick("Подпапка в itemtypes (опц.):", "Subfolder in itemtypes (opt.):"), subFolderField);

        int res = JOptionPane.showConfirmDialog(
                parent,
                form,
                I18n.pick("Создать кастомный предмет", "Create Custom Item"),
                JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.PLAIN_MESSAGE
        );
        if (res != JOptionPane.OK_OPTION) {
            return null;
        }

        String code = codeField.getText().trim().toLowerCase().replaceAll("[^a-z0-9_-]", "");
        if (code.isBlank()) {
            return null;
        }

        ItemPresets.PresetType preset = (ItemPresets.PresetType) presetBox.getSelectedItem();
        ItemDocument doc = ItemPresets.create(preset != null ? preset : ItemPresets.PresetType.BLANK, code, ws.getModId());

        Path targetDir = ws.getItemTypesDir();
        String sub = subFolderField.getText().trim().replace('\\', '/');
        if (!sub.isBlank()) {
            targetDir = targetDir.resolve(sub);
        }
        Path targetFile = targetDir.resolve(code + ".json");
        try {
            doc.save(targetFile);
            return doc;
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(parent, "Failed to save item: " + ex.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
            return null;
        }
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
