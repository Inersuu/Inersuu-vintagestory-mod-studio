package at.vintagestory.modelcreator.modstudio.gui;

import at.vintagestory.modelcreator.modstudio.I18n;
import at.vintagestory.modelcreator.modstudio.catalog.ModAssetCatalog;
import at.vintagestory.modelcreator.modstudio.json.VsJson;
import at.vintagestory.modelcreator.modstudio.patches.PatchDocument;
import at.vintagestory.modelcreator.modstudio.project.ModWorkspace;
import com.google.gson.JsonElement;

import javax.swing.*;
import javax.swing.table.AbstractTableModel;
import java.awt.*;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Visual Vintage Story JSON Patch editor (assets/<modid>/patches/*.json).
 * Supports multi-operation patch tables, common modding templates, lossless entry editing,
 * asset code autocomplete insertion, and a live editable JSON preview pane.
 */
public class PatchEditorTab extends JPanel {

    private static String[] buildTemplateItems() {
        return new String[]{
                I18n.pick("Изменить maxstacksize", "Change MaxStackSize"),
                I18n.pick("Добавить дроп блоку", "Add Drop to Block"),
                I18n.pick("Изменить сытость (nutritionProps)", "Modify Nutrition/Satiety"),
                I18n.pick("Отключить рецепт (enabled=false)", "Disable Recipe (enabled=false)"),
                I18n.pick("Добавить поведение (behaviors)", "Add Behavior")
        };
    }

    private final Supplier<ModWorkspace> workspaceSupplier;
    private final Runnable onWorkspaceChanged;
    private Consumer<ModAssetCatalog.CatalogEntry> onExternalAssetPicked;

    private PatchDocument currentPatch = new PatchDocument();
    private boolean updatingUi = false;
    private boolean valueJsonError = false;
    private boolean conditionJsonError = false;

    // Top bar
    private final JTextField fileNameField = new JTextField("custom_patch", 20);
    private final JComboBox<String> templateCombo = new JComboBox<>(buildTemplateItems());

    // Table
    private final PatchTableModel tableModel = new PatchTableModel();
    private final JTable operationsTable = new JTable(tableModel);

    // Selected operation editor controls
    private final JComboBox<String> opCombo = new JComboBox<>(PatchDocument.SUPPORTED_OPS);
    private final JComboBox<String> sideCombo = new JComboBox<>(PatchDocument.SUPPORTED_SIDES);
    private final JTextField fileField = new JTextField(32);
    private final JTextField pathField = new JTextField(24);
    private final JTextField assetInsertField = new JTextField(22);
    private final JTextArea valueArea = new JTextArea(6, 36);
    private final JTextField conditionField = new JTextField(32);
    private final JLabel editorStatusLabel = new JLabel(" ");

    // Live JSON preview
    private final JTextArea jsonPreviewArea = new JTextArea(12, 40);
    private final JLabel previewStatusLabel = new JLabel(" ");

    // Spotlight tutorial targets
    private final JComponent templatesBarPanel;
    private JPanel operationsTablePanel;
    private JPanel operationEditorPanel;

    public PatchEditorTab(Supplier<ModWorkspace> workspaceSupplier, Runnable onWorkspaceChanged) {
        this.workspaceSupplier = workspaceSupplier;
        this.onWorkspaceChanged = onWorkspaceChanged;

        setLayout(new BorderLayout(8, 8));
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        templatesBarPanel = buildTopToolbar();
        add(templatesBarPanel, BorderLayout.NORTH);
        add(buildMainContent(), BorderLayout.CENTER);

        wireEditorListeners();
        setEditorEnabled(false);
        refreshAllFromDocument(-1);
    }

    private JComponent buildTopToolbar() {
        JPanel top = new JPanel(new BorderLayout(8, 4));

        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        left.add(new JLabel(I18n.pick("Файл патча:", "Patch File:")));
        left.add(fileNameField);
        left.add(new JLabel(".json"));

        JButton newBtn = new JButton(I18n.pick("Новый", "New"));
        newBtn.addActionListener(e -> resetToNewPatch());
        left.add(newBtn);

        JButton saveBtn = new JButton(I18n.pick("Сохранить патч", "Save Patch"));
        VsTheme.styleAccentButton(saveBtn);
        saveBtn.addActionListener(e -> saveCurrentPatch());
        left.add(saveBtn);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 4));
        right.add(new JLabel(I18n.pick("Шаблон:", "Template:")));
        templateCombo.setToolTipText(I18n.pick(
                "Быстрые шаблоны типичных Vintage Story JSON-патчей",
                "Quick templates for common Vintage Story JSON patches"
        ));
        right.add(templateCombo);
        JButton addTemplateBtn = new JButton(I18n.pick("+ Шаблон", "+ Add Template"));
        addTemplateBtn.addActionListener(e -> addSelectedTemplate());
        right.add(addTemplateBtn);

        top.add(left, BorderLayout.WEST);
        top.add(right, BorderLayout.EAST);
        return top;
    }

    private JComponent buildMainContent() {
        // Upper section: Operations Table (left) + Selected Operation Editor (right)
        operationsTablePanel = buildTablePanel();
        operationEditorPanel = buildOperationEditorPanel();

        JSplitPane upperSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, operationsTablePanel, operationEditorPanel);
        upperSplit.setResizeWeight(0.46);
        upperSplit.setContinuousLayout(true);

        // Lower section: Live JSON Preview
        JPanel previewPanel = buildJsonPreviewPanel();

        JSplitPane verticalSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, upperSplit, previewPanel);
        verticalSplit.setResizeWeight(0.62);
        verticalSplit.setContinuousLayout(true);
        return verticalSplit;
    }

    private JPanel buildTablePanel() {
        JPanel panel = new JPanel(new BorderLayout(4, 6));
        panel.setBorder(BorderFactory.createTitledBorder(
                I18n.pick("Операции патча", "Patch Operations")));

        operationsTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        operationsTable.setRowHeight(24);
        operationsTable.setAutoResizeMode(JTable.AUTO_RESIZE_LAST_COLUMN);
        operationsTable.getColumnModel().getColumn(0).setPreferredWidth(34);
        operationsTable.getColumnModel().getColumn(0).setMaxWidth(45);
        operationsTable.getColumnModel().getColumn(1).setPreferredWidth(76);
        operationsTable.getColumnModel().getColumn(1).setMaxWidth(95);
        operationsTable.getColumnModel().getColumn(2).setPreferredWidth(190);
        operationsTable.getColumnModel().getColumn(3).setPreferredWidth(130);
        operationsTable.getColumnModel().getColumn(4).setPreferredWidth(64);
        operationsTable.getColumnModel().getColumn(4).setMaxWidth(80);

        operationsTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && !updatingUi) {
                populateEditorForSelectedRow();
            }
        });

        JPanel btnBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        JButton addBtn = new JButton(I18n.pick("+ Добавить", "+ Add"));
        JButton dupBtn = new JButton(I18n.pick("Дублировать", "Duplicate"));
        JButton removeBtn = new JButton(I18n.pick("Удалить", "Remove"));
        JButton upBtn = new JButton("▲");
        JButton downBtn = new JButton("▼");
        upBtn.setToolTipText(I18n.pick("Переместить выше", "Move Up"));
        downBtn.setToolTipText(I18n.pick("Переместить ниже", "Move Down"));

        addBtn.addActionListener(e -> addNewOperation());
        dupBtn.addActionListener(e -> duplicateSelectedOperation());
        removeBtn.addActionListener(e -> removeSelectedOperation());
        upBtn.addActionListener(e -> moveSelectedOperation(-1));
        downBtn.addActionListener(e -> moveSelectedOperation(1));

        btnBar.add(addBtn);
        btnBar.add(dupBtn);
        btnBar.add(removeBtn);
        btnBar.add(upBtn);
        btnBar.add(downBtn);

        panel.add(btnBar, BorderLayout.NORTH);
        panel.add(new JScrollPane(operationsTable), BorderLayout.CENTER);
        return panel;
    }

    private JPanel buildOperationEditorPanel() {
        JPanel panel = new JPanel(new BorderLayout(6, 6));
        panel.setBorder(BorderFactory.createTitledBorder(
                I18n.pick("Выбранная операция", "Selected Operation")));

        JPanel form = new JPanel(new GridBagLayout());
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(4, 5, 4, 5);
        g.anchor = GridBagConstraints.WEST;
        g.fill = GridBagConstraints.HORIZONTAL;

        // Row 0: op + side
        JPanel opSideRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        opCombo.setEditable(false);
        sideCombo.setEditable(false);
        sideCombo.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                String s = value == null ? "" : value.toString();
                setText(s.isBlank() ? I18n.pick("(Любая / Both)", "(Any / Both)") : s);
                return this;
            }
        });
        opSideRow.add(opCombo);
        opSideRow.add(Box.createHorizontalStrut(12));
        opSideRow.add(new JLabel("side:"));
        opSideRow.add(sideCombo);

        addFormRow(form, g, 0, "op:", opSideRow);

        // Row 1: file
        fileField.setToolTipText(I18n.pick(
                "Путь к целевому JSON-файлу (например: game:itemtypes/resource/ingot.json)",
                "Target asset JSON file path (e.g. game:itemtypes/resource/ingot.json)"
        ));
        addFormRow(form, g, 1, "file:", fileField);

        // Row 2: path
        pathField.setToolTipText(I18n.pick(
                "JSON Pointer путь (например: /maxstacksize, /behaviors/-, /drops/0/quantity/avg)",
                "JSON Pointer path (e.g. /maxstacksize, /behaviors/-, /drops/0/quantity/avg)"
        ));
        addFormRow(form, g, 2, "path:", pathField);

        // Row 3: condition (optional JSON)
        conditionField.setToolTipText(I18n.pick(
                "Опциональный JSON для condition, например: {\"when\": \"enabled\", \"isValue\": \"true\"}",
                "Optional condition JSON, e.g. {\"when\": \"enabled\", \"isValue\": \"true\"}"
        ));
        addFormRow(form, g, 3, "condition:", conditionField);

        // Row 4: helper asset code picker for value
        JPanel assetHelperRow = new JPanel(new BorderLayout(4, 0));
        assetInsertField.setToolTipText(I18n.pick(
                "Поиск кода предмета/блока (ваниль + моды) для вставки в value",
                "Search vanilla & mod item/block codes to insert into value"
        ));
        JButton insertCodeBtn = new JButton(I18n.pick("Вставить в value", "Insert into value"));
        insertCodeBtn.addActionListener(e -> {
            String code = assetInsertField.getText().trim();
            if (!code.isBlank() && valueArea.isEnabled()) {
                int pos = valueArea.getCaretPosition();
                valueArea.insert("\"" + code + "\"", pos);
                valueArea.requestFocusInWindow();
            }
        });
        AssetAutoComplete.attach(assetInsertField, false, entry -> {
            if (onExternalAssetPicked != null) {
                onExternalAssetPicked.accept(entry);
            }
        });
        assetHelperRow.add(assetInsertField, BorderLayout.CENTER);
        assetHelperRow.add(insertCodeBtn, BorderLayout.EAST);
        addFormRow(form, g, 4, I18n.pick("Код актива:", "Asset Code:"), assetHelperRow);

        // Row 5: value (JSON text area)
        valueArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        valueArea.setTabSize(2);
        valueArea.setToolTipText(I18n.pick(
                "JSON-значение для op (число, строка в кавычках, true/false, объект {} или массив [])",
                "JSON value for the operation (number, quoted string, boolean, object {}, or array [])"
        ));
        JScrollPane valueScroll = new JScrollPane(valueArea);
        valueScroll.setPreferredSize(new Dimension(320, 120));

        g.gridx = 0;
        g.gridy = 5;
        g.weightx = 0.0;
        g.weighty = 1.0;
        g.anchor = GridBagConstraints.NORTHWEST;
        g.fill = GridBagConstraints.NONE;
        form.add(new JLabel("value (JSON):"), g);

        g.gridx = 1;
        g.weightx = 1.0;
        g.weighty = 1.0;
        g.fill = GridBagConstraints.BOTH;
        form.add(valueScroll, g);

        editorStatusLabel.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
        editorStatusLabel.setForeground(VsTheme.TEXT_MUTED);
        editorStatusLabel.setBorder(BorderFactory.createEmptyBorder(2, 6, 2, 6));

        panel.add(form, BorderLayout.CENTER);
        panel.add(editorStatusLabel, BorderLayout.SOUTH);
        return panel;
    }

    private JPanel buildJsonPreviewPanel() {
        JPanel panel = new JPanel(new BorderLayout(4, 4));
        panel.setBorder(BorderFactory.createTitledBorder(
                I18n.pick("Живой JSON-предпросмотр патча", "Live Patch JSON Preview")));

        JPanel bar = new JPanel(new BorderLayout(6, 0));
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));

        JButton applyJsonBtn = new JButton(I18n.pick("Применить JSON", "Apply JSON"));
        JButton formatJsonBtn = new JButton(I18n.pick("Форматировать", "Format"));

        applyJsonBtn.addActionListener(e -> applyRawJsonFromPreview());
        formatJsonBtn.addActionListener(e -> formatRawJsonInPreview());

        buttons.add(applyJsonBtn);
        buttons.add(formatJsonBtn);

        previewStatusLabel.setForeground(VsTheme.TEXT_MUTED);
        previewStatusLabel.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
        previewStatusLabel.setBorder(BorderFactory.createEmptyBorder(0, 6, 0, 6));

        bar.add(buttons, BorderLayout.WEST);
        bar.add(previewStatusLabel, BorderLayout.EAST);

        jsonPreviewArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        jsonPreviewArea.setTabSize(2);

        panel.add(bar, BorderLayout.NORTH);
        panel.add(new JScrollPane(jsonPreviewArea), BorderLayout.CENTER);
        return panel;
    }

    private static void addFormRow(JPanel form, GridBagConstraints g, int row, String label, Component comp) {
        g.gridx = 0;
        g.gridy = row;
        g.weightx = 0.0;
        g.weighty = 0.0;
        g.anchor = GridBagConstraints.WEST;
        g.fill = GridBagConstraints.NONE;
        form.add(new JLabel(label), g);

        g.gridx = 1;
        g.weightx = 1.0;
        g.fill = GridBagConstraints.HORIZONTAL;
        form.add(comp, g);
    }

    private void wireEditorListeners() {
        opCombo.addActionListener(e -> commitSelectedEditorToModel());
        sideCombo.addActionListener(e -> commitSelectedEditorToModel());
        fileField.getDocument().addDocumentListener(SimpleDocListener.of(this::commitSelectedEditorToModel));
        pathField.getDocument().addDocumentListener(SimpleDocListener.of(this::commitSelectedEditorToModel));
        valueArea.getDocument().addDocumentListener(SimpleDocListener.of(this::commitSelectedEditorToModel));
        conditionField.getDocument().addDocumentListener(SimpleDocListener.of(this::commitSelectedEditorToModel));
    }

    public JComponent getTemplatesBarComponent() {
        return templatesBarPanel;
    }

    public JComponent getOperationsTableComponent() {
        return operationsTablePanel;
    }

    public JComponent getOperationEditorComponent() {
        return operationEditorPanel;
    }

    public void openPatchFile(Path path) {
        if (path == null) return;
        try {
            PatchDocument loaded = PatchDocument.load(path);
            this.currentPatch = loaded;

            ModWorkspace ws = workspaceSupplier != null ? workspaceSupplier.get() : null;
            String relName;
            if (ws != null) {
                relName = ws.toAssetPath(path, ws.getPatchesDir(), ".json");
            } else {
                relName = path.getFileName().toString();
                if (relName.toLowerCase().endsWith(".json")) {
                    relName = relName.substring(0, relName.length() - 5);
                }
            }
            updatingUi = true;
            try {
                fileNameField.setText(relName);
            } finally {
                updatingUi = false;
            }
            refreshAllFromDocument(currentPatch.getEntries().isEmpty() ? -1 : 0);
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(
                    SwingUtilities.getWindowAncestor(this),
                    I18n.pick("Не удалось открыть патч: ", "Failed to open patch: ") + ex.getMessage(),
                    I18n.pick("Ошибка", "Error"),
                    JOptionPane.ERROR_MESSAGE
            );
        }
    }

    public void createPatchForVanillaFile(String targetAssetPath) {
        String cleanTarget = targetAssetPath == null ? "" : targetAssetPath.trim();
        PatchDocument.PatchEntry entry = new PatchDocument.PatchEntry();
        entry.setFile(cleanTarget);
        entry.setOp("replace");
        entry.setPath("/");

        boolean wasEmpty = currentPatch.getEntries().isEmpty();
        currentPatch.addEntry(entry);

        if (wasEmpty && currentPatch.getFilePath() == null && !cleanTarget.isBlank()) {
            String suggested = suggestPatchFileName(cleanTarget);
            if (!suggested.isBlank()) {
                updatingUi = true;
                try {
                    fileNameField.setText(suggested);
                } finally {
                    updatingUi = false;
                }
            }
        }

        int newIdx = currentPatch.getEntries().size() - 1;
        refreshAllFromDocument(newIdx);
        pathField.requestFocusInWindow();
        pathField.selectAll();
    }

    public void setOnExternalAssetPicked(Consumer<ModAssetCatalog.CatalogEntry> listener) {
        this.onExternalAssetPicked = listener;
    }

    public PatchDocument getCurrentPatch() {
        return currentPatch;
    }

    private void resetToNewPatch() {
        currentPatch = new PatchDocument();
        updatingUi = true;
        try {
            fileNameField.setText("custom_patch");
        } finally {
            updatingUi = false;
        }
        refreshAllFromDocument(-1);
    }

    private void addNewOperation() {
        PatchDocument.PatchEntry entry = new PatchDocument.PatchEntry();
        entry.setOp("replace");
        entry.setPath("/");
        entry.setFile("game:itemtypes/");
        currentPatch.addEntry(entry);
        refreshAllFromDocument(currentPatch.getEntries().size() - 1);
        fileField.requestFocusInWindow();
    }

    private void duplicateSelectedOperation() {
        int idx = operationsTable.getSelectedRow();
        if (idx < 0 || idx >= currentPatch.getEntries().size()) return;
        PatchDocument.PatchEntry copy = currentPatch.getEntries().get(idx).copy();
        currentPatch.getEntries().add(idx + 1, copy);
        refreshAllFromDocument(idx + 1);
    }

    private void removeSelectedOperation() {
        int idx = operationsTable.getSelectedRow();
        if (idx < 0 || idx >= currentPatch.getEntries().size()) return;
        currentPatch.removeEntry(idx);
        int nextIdx = Math.min(idx, currentPatch.getEntries().size() - 1);
        refreshAllFromDocument(nextIdx);
    }

    private void moveSelectedOperation(int delta) {
        int idx = operationsTable.getSelectedRow();
        int target = idx + delta;
        List<PatchDocument.PatchEntry> list = currentPatch.getEntries();
        if (idx < 0 || target < 0 || target >= list.size()) return;
        PatchDocument.PatchEntry item = list.remove(idx);
        list.add(target, item);
        refreshAllFromDocument(target);
    }

    private void addSelectedTemplate() {
        int selected = templateCombo.getSelectedIndex();
        PatchDocument.PatchEntry entry = new PatchDocument.PatchEntry();
        switch (selected) {
            case 0 -> { // Change MaxStackSize
                entry.setOp("replace");
                entry.setPath("/maxstacksize");
                entry.setValueFromJsonString("128");
                entry.setFile("game:itemtypes/resource/ingot.json");
                entry.setSide("Server");
            }
            case 1 -> { // Add Drop to Block
                entry.setOp("add");
                entry.setPath("/dropsByType/*/-");
                entry.setValueFromJsonString("""
                        {
                          "type": "item",
                          "code": "game:stone-granite",
                          "quantity": { "avg": 1 }
                        }""");
                entry.setFile("game:blocktypes/stone/rock.json");
                entry.setSide("Server");
            }
            case 2 -> { // Modify Nutrition/Satiety
                entry.setOp("replace");
                entry.setPath("/nutritionPropsByType/*-perfect/satiety");
                entry.setValueFromJsonString("300");
                entry.setFile("game:itemtypes/food/bread.json");
                entry.setSide("Server");
            }
            case 3 -> { // Disable Recipe (enabled=false)
                entry.setOp("add");
                entry.setPath("/0/enabled");
                entry.setValueFromJsonString("false");
                entry.setFile("game:recipes/grid/torch.json");
                entry.setSide("Server");
            }
            case 4 -> { // Add Behavior
                entry.setOp("add");
                entry.setPath("/behaviors/-");
                entry.setValueFromJsonString("""
                        {
                          "name": "GroundStorable",
                          "properties": {
                            "layout": "Quadrants",
                            "collisionBox": { "x1": 0, "y1": 0, "z1": 0, "x2": 1, "y2": 0.25, "z2": 1 }
                          }
                        }""");
                entry.setFile("game:itemtypes/resource/ingot.json");
                entry.setSide("Server");
            }
            default -> {
                entry.setOp("replace");
                entry.setPath("/");
            }
        }
        currentPatch.addEntry(entry);
        refreshAllFromDocument(currentPatch.getEntries().size() - 1);
    }

    private void refreshAllFromDocument(int selectRow) {
        updatingUi = true;
        try {
            tableModel.fireTableDataChanged();
            if (selectRow >= 0 && selectRow < currentPatch.getEntries().size()) {
                operationsTable.setRowSelectionInterval(selectRow, selectRow);
            } else {
                operationsTable.clearSelection();
            }
            populateEditorForSelectedRowInternal();
            updateJsonPreviewInternal();
        } finally {
            updatingUi = false;
        }
    }

    private void populateEditorForSelectedRow() {
        updatingUi = true;
        try {
            populateEditorForSelectedRowInternal();
        } finally {
            updatingUi = false;
        }
    }

    private void populateEditorForSelectedRowInternal() {
        int idx = operationsTable.getSelectedRow();
        valueJsonError = false;
        conditionJsonError = false;

        if (idx < 0 || idx >= currentPatch.getEntries().size()) {
            setEditorEnabled(false);
            opCombo.setSelectedItem("replace");
            sideCombo.setSelectedItem("");
            fileField.setText("");
            pathField.setText("");
            valueArea.setText("");
            conditionField.setText("");
            editorStatusLabel.setForeground(VsTheme.TEXT_MUTED);
            editorStatusLabel.setText(I18n.pick(
                    "Выберите или добавьте операцию патча.",
                    "Select or add a patch operation."
            ));
            return;
        }

        PatchDocument.PatchEntry entry = currentPatch.getEntries().get(idx);
        setEditorEnabled(true);
        opCombo.setSelectedItem(entry.getOp());
        sideCombo.setSelectedItem(entry.getSide());
        fileField.setText(entry.getFile());
        pathField.setText(entry.getPath());
        valueArea.setText(entry.getValueJson());
        valueArea.setCaretPosition(0);
        conditionField.setText(entry.getConditionJson().replace('\n', ' ').replaceAll("\\s+", " ").trim());
        editorStatusLabel.setForeground(VsTheme.TEXT_MUTED);
        editorStatusLabel.setText(I18n.pick("Операция #", "Operation #") + (idx + 1) + " — JSON OK");
    }

    private void setEditorEnabled(boolean enabled) {
        opCombo.setEnabled(enabled);
        sideCombo.setEnabled(enabled);
        fileField.setEnabled(enabled);
        pathField.setEnabled(enabled);
        assetInsertField.setEnabled(enabled);
        valueArea.setEnabled(enabled);
        conditionField.setEnabled(enabled);
    }

    private void commitSelectedEditorToModel() {
        if (updatingUi) return;
        int idx = operationsTable.getSelectedRow();
        if (idx < 0 || idx >= currentPatch.getEntries().size()) return;

        PatchDocument.PatchEntry entry = currentPatch.getEntries().get(idx);
        String op = String.valueOf(opCombo.getSelectedItem());
        String side = String.valueOf(sideCombo.getSelectedItem());

        entry.setOp(op);
        entry.setSide(side);
        entry.setFile(fileField.getText());
        entry.setPath(pathField.getText());

        StringBuilder errorMsg = new StringBuilder();

        valueJsonError = false;
        String valText = valueArea.getText();
        try {
            entry.setValueFromJsonString(valText);
        } catch (Exception ex) {
            valueJsonError = true;
            errorMsg.append("value JSON: ").append(ex.getMessage());
        }

        conditionJsonError = false;
        String condText = conditionField.getText();
        try {
            entry.setConditionFromJsonString(condText);
        } catch (Exception ex) {
            conditionJsonError = true;
            if (!errorMsg.isEmpty()) errorMsg.append(" | ");
            errorMsg.append("condition JSON: ").append(ex.getMessage());
        }

        if (valueJsonError || conditionJsonError) {
            editorStatusLabel.setForeground(new Color(0xE8, 0x7A, 0x5D));
            editorStatusLabel.setText(errorMsg.toString());
        } else {
            editorStatusLabel.setForeground(VsTheme.TEXT_MUTED);
            editorStatusLabel.setText(I18n.pick("Операция #", "Operation #") + (idx + 1) + " — JSON OK");
        }

        updatingUi = true;
        try {
            tableModel.fireTableRowsUpdated(idx, idx);
            updateJsonPreviewInternal();
        } finally {
            updatingUi = false;
        }
    }

    private void updateJsonPreviewInternal() {
        String pretty = currentPatch.toPrettyJson();
        jsonPreviewArea.setText(pretty);
        jsonPreviewArea.setCaretPosition(0);
        int count = currentPatch.getEntries().size();
        previewStatusLabel.setText(I18n.pick("Операций: ", "Operations: ") + count);
    }

    private void applyRawJsonFromPreview() {
        try {
            currentPatch.replaceFromJson(jsonPreviewArea.getText());
            int selectIdx = currentPatch.getEntries().isEmpty() ? -1 : 0;
            refreshAllFromDocument(selectIdx);
            previewStatusLabel.setText(I18n.pick("JSON применён (", "JSON applied (")
                    + currentPatch.getEntries().size() + ")");
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(
                    SwingUtilities.getWindowAncestor(this),
                    I18n.pick("Ошибка разбора JSON: ", "JSON parse error: ") + ex.getMessage(),
                    I18n.pick("Ошибка JSON", "JSON Error"),
                    JOptionPane.ERROR_MESSAGE
            );
        }
    }

    private void formatRawJsonInPreview() {
        try {
            JsonElement parsed = VsJson.parse(jsonPreviewArea.getText());
            jsonPreviewArea.setText(VsJson.formatPretty(parsed));
            jsonPreviewArea.setCaretPosition(0);
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(
                    SwingUtilities.getWindowAncestor(this),
                    I18n.pick("Некорректный JSON: ", "Invalid JSON: ") + ex.getMessage(),
                    I18n.pick("Ошибка JSON", "JSON Error"),
                    JOptionPane.ERROR_MESSAGE
            );
        }
    }

    private void saveCurrentPatch() {
        ModWorkspace ws = workspaceSupplier != null ? workspaceSupplier.get() : null;
        if (ws == null) {
            JOptionPane.showMessageDialog(
                    SwingUtilities.getWindowAncestor(this),
                    I18n.pick("Сначала откройте или создайте мод.", "Open or create a mod workspace first."),
                    I18n.pick("Нет активного мода", "No Active Mod"),
                    JOptionPane.WARNING_MESSAGE
            );
            return;
        }

        if (valueJsonError || conditionJsonError) {
            JOptionPane.showMessageDialog(
                    SwingUtilities.getWindowAncestor(this),
                    I18n.pick("Исправьте синтаксис JSON в полях value/condition перед сохранением.",
                            "Fix the JSON syntax in value/condition fields before saving."),
                    I18n.pick("Ошибка JSON", "JSON Error"),
                    JOptionPane.ERROR_MESSAGE
            );
            return;
        }

        String rawName = fileNameField.getText().trim();
        if (rawName.toLowerCase().endsWith(".json")) {
            rawName = rawName.substring(0, rawName.length() - 5);
        }
        String cleanName = rawName.replace('\\', '/').replaceAll("[^a-zA-Z0-9_/-]", "");
        while (cleanName.startsWith("/")) {
            cleanName = cleanName.substring(1);
        }
        if (cleanName.isBlank()) {
            cleanName = "custom_patch";
        }

        Path target = ws.getPatchesDir().resolve(cleanName + ".json");
        try {
            currentPatch.save(target);
            if (onWorkspaceChanged != null) {
                onWorkspaceChanged.run();
            }
            JOptionPane.showMessageDialog(
                    SwingUtilities.getWindowAncestor(this),
                    I18n.pick("Патч сохранён: ", "Patch saved: ") + target.getFileName(),
                    I18n.pick("Сохранено", "Saved"),
                    JOptionPane.INFORMATION_MESSAGE
            );
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(
                    SwingUtilities.getWindowAncestor(this),
                    I18n.pick("Не удалось сохранить патч: ", "Failed to save patch: ") + ex.getMessage(),
                    I18n.pick("Ошибка", "Error"),
                    JOptionPane.ERROR_MESSAGE
            );
        }
    }

    private static String suggestPatchFileName(String targetAssetPath) {
        String s = targetAssetPath.replace('\\', '/');
        int slash = s.lastIndexOf('/');
        String base = slash >= 0 ? s.substring(slash + 1) : s;
        if (base.toLowerCase().endsWith(".json")) {
            base = base.substring(0, base.length() - 5);
        }
        base = base.replaceAll("[^a-zA-Z0-9_-]", "");
        return base.isBlank() ? "custom_patch" : "patch_" + base;
    }

    private final class PatchTableModel extends AbstractTableModel {
        private final String[] columns = {"#", "op", "file", "path", "side"};

        @Override
        public int getRowCount() {
            return currentPatch.getEntries().size();
        }

        @Override
        public int getColumnCount() {
            return columns.length;
        }

        @Override
        public String getColumnName(int column) {
            return columns[column];
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            PatchDocument.PatchEntry e = currentPatch.getEntries().get(rowIndex);
            return switch (columnIndex) {
                case 0 -> rowIndex + 1;
                case 1 -> e.getOp();
                case 2 -> e.getFile();
                case 3 -> e.getPath();
                case 4 -> e.getSide();
                default -> "";
            };
        }
    }
}
