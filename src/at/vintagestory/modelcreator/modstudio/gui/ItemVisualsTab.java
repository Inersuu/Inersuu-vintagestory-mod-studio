package at.vintagestory.modelcreator.modstudio.gui;

import at.vintagestory.modelcreator.ModelCreator;
import at.vintagestory.modelcreator.model.TextureEntry;
import at.vintagestory.modelcreator.modstudio.I18n;
import at.vintagestory.modelcreator.modstudio.items.ItemDocument;
import at.vintagestory.modelcreator.modstudio.project.ModWorkspace;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Tab 2: Shape reference (with direct 3D ModelCreator bridge) and Texture mapping table.
 */
public class ItemVisualsTab extends JPanel {

    private final Supplier<ModWorkspace> workspaceSupplier;
    private final Runnable onModified;
    private boolean loading;

    private final JComboBox<String> shapeCombo = new JComboBox<>();
    private final JPanel shapePanel;
    private final JPanel texPanel;
    private final JSpinner rotX = new JSpinner(new SpinnerNumberModel(0.0, -360.0, 360.0, 5.0));
    private final JSpinner rotY = new JSpinner(new SpinnerNumberModel(0.0, -360.0, 360.0, 5.0));
    private final JSpinner rotZ = new JSpinner(new SpinnerNumberModel(0.0, -360.0, 360.0, 5.0));

    private final DefaultTableModel texturesModel = new DefaultTableModel(
            new Object[]{I18n.pick("Код текстуры", "Texture Code"), I18n.pick("Путь (base)", "Asset Path (base)")}, 0
    );
    private final JTable texturesTable = new JTable(texturesModel);

    public ItemVisualsTab(Supplier<ModWorkspace> workspaceSupplier, Runnable onModified) {
        this.workspaceSupplier = workspaceSupplier;
        this.onModified = onModified;
        setLayout(new BorderLayout(8, 8));
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        shapeCombo.setEditable(true);

        shapePanel = new JPanel(new GridBagLayout());
        shapePanel.setBorder(BorderFactory.createTitledBorder(I18n.pick("3D-модель (shape)", "3D Shape")));
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(4, 4, 4, 4);
        g.fill = GridBagConstraints.HORIZONTAL;

        g.gridx = 0; g.gridy = 0; g.weightx = 0;
        shapePanel.add(new JLabel("shape.base:"), g);
        g.gridx = 1; g.weightx = 1.0;
        shapePanel.add(shapeCombo, g);

        JPanel shapeActions = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        JButton openIn3dBtn = new JButton(I18n.pick("Открыть в 3D-вьюпорте", "Open in 3D Viewport"));
        JButton useCurrent3dBtn = new JButton(I18n.pick("Взять открытую 3D-модель", "Use Current 3D Model"));
        JButton saveCurrent3dBtn = new JButton(I18n.pick("Сохранить 3D-модель сюда", "Save 3D Model Here"));
        shapeActions.add(openIn3dBtn);
        shapeActions.add(useCurrent3dBtn);
        shapeActions.add(saveCurrent3dBtn);

        g.gridx = 0; g.gridy = 1; g.gridwidth = 2;
        shapePanel.add(shapeActions, g);

        JPanel rotRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 2));
        rotRow.add(new JLabel("rotateX:")); rotRow.add(rotX);
        rotRow.add(new JLabel("rotateY:")); rotRow.add(rotY);
        rotRow.add(new JLabel("rotateZ:")); rotRow.add(rotZ);
        g.gridy = 2;
        shapePanel.add(rotRow, g);

        add(shapePanel, BorderLayout.NORTH);

        // Textures table
        texPanel = new JPanel(new BorderLayout(6, 6));
        texPanel.setBorder(BorderFactory.createTitledBorder(I18n.pick("Маппинг текстур (textures)", "Textures Mapping")));
        texturesTable.setRowHeight(24);
        texturesModel.addTableModelListener(e -> notifyChanged());
        texPanel.add(new JScrollPane(texturesTable), BorderLayout.CENTER);

        JPanel texBtns = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        JButton addTex = new JButton(I18n.pick("+ Текстура", "+ Add Texture"));
        JButton pickTex = new JButton(I18n.pick("Выбрать PNG из мода...", "Pick Mod PNG..."));
        JButton syncFrom3d = new JButton(I18n.pick("Подтянуть из 3D-модели", "Pull from 3D Model"));
        JButton delTex = new JButton(I18n.pick("Удалить", "Remove"));
        texBtns.add(addTex);
        texBtns.add(pickTex);
        texBtns.add(syncFrom3d);
        texBtns.add(delTex);
        texPanel.add(texBtns, BorderLayout.SOUTH);

        add(texPanel, BorderLayout.CENTER);

        // Actions
        openIn3dBtn.addActionListener(e -> openShapeIn3D());
        useCurrent3dBtn.addActionListener(e -> useCurrent3DShape());
        saveCurrent3dBtn.addActionListener(e -> saveCurrent3DShapeHere());

        addTex.addActionListener(e -> {
            texturesModel.addRow(new Object[]{"texture", "item/mytexture"});
            notifyChanged();
        });
        delTex.addActionListener(e -> {
            int row = texturesTable.getSelectedRow();
            if (row >= 0) {
                texturesModel.removeRow(row);
                notifyChanged();
            }
        });
        pickTex.addActionListener(e -> pickTextureFromWorkspace());
        syncFrom3d.addActionListener(e -> pullTexturesFrom3D());

        shapeCombo.addActionListener(e -> notifyChanged());
        rotX.addChangeListener(e -> notifyChanged());
        rotY.addChangeListener(e -> notifyChanged());
        rotZ.addChangeListener(e -> notifyChanged());
    }

    public void refreshWorkspaceChoices() {
        ModWorkspace ws = workspaceSupplier.get();
        Object prev = shapeCombo.getSelectedItem();
        loading = true;
        try {
            shapeCombo.removeAllItems();
            if (ws != null) {
                for (Path p : ws.listShapes()) {
                    shapeCombo.addItem(ws.toAssetPath(p, ws.getShapesDir(), ".json"));
                }
            }
            if (prev != null) {
                shapeCombo.setSelectedItem(prev);
            }
        } finally {
            loading = false;
        }
    }

    public void loadFrom(ItemDocument doc) {
        refreshWorkspaceChoices();
        loading = true;
        try {
            shapeCombo.setSelectedItem(doc.getShapeBase());
            rotX.setValue(doc.getShapeRotateX());
            rotY.setValue(doc.getShapeRotateY());
            rotZ.setValue(doc.getShapeRotateZ());

            texturesModel.setRowCount(0);
            for (Map.Entry<String, String> e : doc.getTextures().entrySet()) {
                texturesModel.addRow(new Object[]{e.getKey(), e.getValue()});
            }
        } finally {
            loading = false;
        }
    }

    public void applyTo(ItemDocument doc) {
        if (texturesTable.isEditing()) {
            texturesTable.getCellEditor().stopCellEditing();
        }
        Object s = shapeCombo.getSelectedItem();
        doc.setShapeBase(s != null ? s.toString() : "");
        doc.setShapeRotation(
                ((Number) rotX.getValue()).doubleValue(),
                ((Number) rotY.getValue()).doubleValue(),
                ((Number) rotZ.getValue()).doubleValue()
        );

        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i < texturesModel.getRowCount(); i++) {
            Object k = texturesModel.getValueAt(i, 0);
            Object v = texturesModel.getValueAt(i, 1);
            if (k != null && v != null && !k.toString().isBlank() && !v.toString().isBlank()) {
                map.put(k.toString().trim(), v.toString().trim());
            }
        }
        doc.setTextures(map);
    }

    private void openShapeIn3D() {
        ModWorkspace ws = workspaceSupplier.get();
        Object sel = shapeCombo.getSelectedItem();
        if (ws == null || sel == null || sel.toString().isBlank() || ModelCreator.Instance == null) {
            return;
        }
        Path resolved = ws.resolveAsset(sel.toString().trim(), "shapes", ".json");
        if (resolved == null || !Files.isRegularFile(resolved)) {
            JOptionPane.showMessageDialog(this, I18n.pick("Файл модели не найден: ", "Shape file not found: ") + sel);
            return;
        }
        ModelCreator.Instance.LoadFile(resolved.toString());
        ModelCreator.Instance.switchToModelCreator();
    }

    private void useCurrent3DShape() {
        ModWorkspace ws = workspaceSupplier.get();
        if (ws == null || ModelCreator.currentProject == null || ModelCreator.currentProject.filePath == null) {
            JOptionPane.showMessageDialog(this, I18n.pick("Сначала откройте или сохраните 3D-модель в основном окне.", "Open or save a 3D model in the main window first."));
            return;
        }
        Path p = Path.of(ModelCreator.currentProject.filePath);
        shapeCombo.setSelectedItem(ws.toAssetPath(p, ws.getShapesDir(), ".json"));
        notifyChanged();
    }

    private void saveCurrent3DShapeHere() {
        ModWorkspace ws = workspaceSupplier.get();
        Object sel = shapeCombo.getSelectedItem();
        if (ws == null || ModelCreator.Instance == null || sel == null || sel.toString().isBlank()) {
            return;
        }
        String rel = sel.toString().trim().replace('\\', '/');
        if (rel.contains(":")) {
            rel = rel.substring(rel.indexOf(':') + 1);
        }
        if (!rel.endsWith(".json")) rel += ".json";
        Path target = ws.getShapesDir().resolve(rel);
        try {
            Files.createDirectories(target.getParent());
            ModelCreator.Instance.SaveProject(target.toFile());
            refreshWorkspaceChoices();
            JOptionPane.showMessageDialog(this, I18n.pick("3D-модель сохранена: ", "3D model saved: ") + target);
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Error saving shape: " + ex.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void pickTextureFromWorkspace() {
        ModWorkspace ws = workspaceSupplier.get();
        if (ws == null) return;
        List<Path> textures = ws.listTextures();
        if (textures.isEmpty()) {
            JOptionPane.showMessageDialog(this, I18n.pick("В папке textures мода пока нет PNG-файлов.", "No PNG files found in mod textures folder yet."));
            return;
        }
        String[] choices = textures.stream()
                .map(p -> ws.toAssetPath(p, ws.getTexturesDir(), ".png"))
                .toArray(String[]::new);
        String chosen = (String) JOptionPane.showInputDialog(
                this,
                I18n.pick("Выберите текстуру мода:", "Select mod texture:"),
                "Textures",
                JOptionPane.PLAIN_MESSAGE,
                null,
                choices,
                choices[0]
        );
        if (chosen != null) {
            int row = texturesTable.getSelectedRow();
            if (row >= 0) {
                texturesModel.setValueAt(chosen, row, 1);
            } else {
                String code = chosen.contains("/") ? chosen.substring(chosen.lastIndexOf('/') + 1) : chosen;
                texturesModel.addRow(new Object[]{code, chosen});
            }
            notifyChanged();
        }
    }

    private void pullTexturesFrom3D() {
        ModWorkspace ws = workspaceSupplier.get();
        if (ModelCreator.currentProject == null) return;
        for (Map.Entry<String, TextureEntry> e : ModelCreator.currentProject.TexturesByCode.entrySet()) {
            String code = e.getKey();
            String pathStr = e.getValue().getFilePath();
            String assetPath = (ws != null && pathStr != null)
                    ? ws.toAssetPath(Path.of(pathStr), ws.getTexturesDir(), ".png")
                    : pathStr;
            if (assetPath != null) {
                texturesModel.addRow(new Object[]{code, assetPath});
            }
        }
        notifyChanged();
    }

    public JComponent getShapeComponent() { return shapePanel; }
    public JComponent getTexturesComponent() { return texPanel; }

    private void notifyChanged() {
        if (!loading && onModified != null) {
            onModified.run();
        }
    }
}
