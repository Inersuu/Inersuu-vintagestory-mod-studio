package at.vintagestory.modelcreator.modstudio.gui;

import at.vintagestory.modelcreator.modstudio.I18n;
import at.vintagestory.modelcreator.modstudio.media.GlobalLangDocument;
import at.vintagestory.modelcreator.modstudio.project.ModWorkspace;

import javax.swing.*;
import javax.swing.event.TableModelEvent;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.TableColumnModel;
import java.awt.*;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/**
 * Global localization tab covering all {@code assets/<modid>/lang/*.json} files across the entire mod.
 * <p>
 * Scans items, blocks, entities, recipes, handbook, lore, character classes, traits, dialogs, and configs
 * asynchronously off-EDT via {@link SwingWorker}, supports instant search/filtering, inline cell editing,
 * a multiline detail editor for long handbook/lore entries, and lossless saving with optional key sorting.
 */
public class GlobalLangTab extends JPanel {

    private static final Color ROW_MISSING_EN = new Color(0x3B, 0x24, 0x20);
    private static final Color ROW_MISSING_SECOND = new Color(0x36, 0x2D, 0x1E);
    private static final Color ROW_EVEN = VsTheme.BG_INPUT;
    private static final Color ROW_ODD = new Color(0x21, 0x1D, 0x1A);

    private enum FilterMode {
        ALL,
        MISSING_SECOND,
        MISSING_EN,
        INCOMPLETE
    }

    private record FilterItem(FilterMode mode, String label) {
        @Override
        public String toString() {
            return label;
        }
    }

    private record CategoryItem(String code, String label) {
        @Override
        public String toString() {
            return label;
        }
    }

    private final Supplier<ModWorkspace> workspaceSupplier;
    private final Runnable onWorkspaceChanged;
    private ModWorkspace workspaceOverride;

    private GlobalLangDocument document = new GlobalLangDocument();
    private String secondLangCode = "ru";
    private SwingWorker<GlobalLangDocument, Void> activeScanWorker;

    private final JPanel toolbarPanel = new JPanel();
    private final JTextField searchField = new JTextField(18);
    private final JComboBox<FilterItem> filterCombo = new JComboBox<>();
    private final JComboBox<CategoryItem> categoryCombo = new JComboBox<>();
    private final JComboBox<String> secondLangCombo = new JComboBox<>();
    private final JButton addLangButton = new JButton(I18n.pick("+ Язык", "+ Lang"));

    private final JButton scanButton = new JButton(I18n.pick("Сканировать мод", "Scan Mod"));
    private final JButton syncButton = new JButton(I18n.pick("Синхронизировать ключи", "Sync Missing Keys"));
    private final JButton addKeyButton = new JButton(I18n.pick("+ Ключ", "+ Key"));
    private final JButton removeKeyButton = new JButton(I18n.pick("- Удалить", "- Remove"));
    private final JCheckBox sortOnSaveCheck = new JCheckBox(I18n.pick("Сортировать ключи", "Sort keys"), false);
    private final JButton saveButton = new JButton(I18n.pick("Сохранить lang/*.json", "Save lang/*.json"));

    private final LangTableModel tableModel = new LangTableModel();
    private final JTable langTable = new JTable(tableModel);

    private final JLabel selectedKeyLabel = new JLabel(I18n.pick("Выберите ключ для редактирования", "Select a key to edit"));
    private final JLabel enEditorLabel = new JLabel("English (en.json)");
    private final JLabel secondEditorLabel = new JLabel("Русский (ru.json)");
    private final JTextArea enDetailArea = createDetailArea();
    private final JTextArea secondDetailArea = createDetailArea();

    private final JLabel statsLabel = new JLabel(" ");
    private final JLabel statusLabel = new JLabel(" ");

    private boolean updatingCombos = false;
    private boolean updatingDetailEditor = false;
    private String editingKey = null;

    public GlobalLangTab(Supplier<ModWorkspace> workspaceSupplier) {
        this(workspaceSupplier, null);
    }

    public GlobalLangTab(Supplier<ModWorkspace> workspaceSupplier, Runnable onWorkspaceChanged) {
        this.workspaceSupplier = workspaceSupplier;
        this.onWorkspaceChanged = onWorkspaceChanged;

        setLayout(new BorderLayout(8, 8));
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        initFilterCombos();
        buildToolbar();
        buildCenterSplit();
        buildStatusBar();
        wireEvents();

        updateStatsBar();
    }

    // ===== Public Integration API =====

    public void setWorkspace(ModWorkspace workspace) {
        this.workspaceOverride = workspace;
        refreshFromWorkspace();
    }

    /**
     * Scans the active workspace off-EDT via {@link SwingWorker} and refreshes the table on the EDT.
     * Any previous in-flight scan is cancelled cleanly.
     */
    public void refreshFromWorkspace() {
        if (activeScanWorker != null && !activeScanWorker.isDone()) {
            activeScanWorker.cancel(true);
        }

        ModWorkspace ws = resolveWorkspace();
        if (ws == null) {
            document = new GlobalLangDocument();
            rebuildSecondLangCombo("ru");
            rebuildFilteredRows();
            updateStatsBar();
            statusLabel.setText(I18n.pick("Откройте мод для сканирования локализации.", "Open a mod workspace to scan localization."));
            return;
        }

        statusLabel.setText(I18n.pick("Сканирование файлов мода...", "Scanning mod files..."));
        scanButton.setEnabled(false);

        final ModWorkspace targetWs = ws;
        SwingWorker<GlobalLangDocument, Void> worker = new SwingWorker<>() {
            @Override
            protected GlobalLangDocument doInBackground() {
                if (isCancelled()) {
                    return null;
                }
                return GlobalLangDocument.loadAndScan(targetWs);
            }

            @Override
            protected void done() {
                scanButton.setEnabled(true);
                if (isCancelled() || activeScanWorker != this) {
                    return;
                }
                try {
                    GlobalLangDocument scanned = get();
                    if (scanned != null) {
                        document = scanned;
                        rebuildSecondLangCombo(secondLangCode);
                        rebuildFilteredRows();
                        updateStatsBar();
                        statusLabel.setText(I18n.pick(
                                "Сканирование завершено. Ключей: " + document.getTotalKeyCount(),
                                "Scan complete. Keys: " + document.getTotalKeyCount()
                        ));
                    }
                } catch (Exception ex) {
                    statusLabel.setText(I18n.pick("Ошибка сканирования: ", "Scan error: ") + ex.getMessage());
                }
            }
        };
        activeScanWorker = worker;
        worker.execute();
    }

    /**
     * Opens a specific {@code lang/*.json} file in this tab, switching the secondary language column
     * to that language code if it is not {@code en}.
     */
    public boolean openFile(Path file) {
        if (file == null) {
            return false;
        }
        String fileName = file.getFileName() != null ? file.getFileName().toString() : "";
        String lowerName = fileName.toLowerCase(Locale.ROOT);
        if (!lowerName.endsWith(".json")) {
            return false;
        }
        Path parent = file.getParent();
        boolean inLangDir = parent != null && parent.getFileName() != null
                && "lang".equalsIgnoreCase(parent.getFileName().toString());
        if (!inLangDir) {
            return false;
        }

        String langCode = lowerName.substring(0, lowerName.length() - 5).trim();
        if (langCode.isEmpty()) {
            return false;
        }
        if (!"en".equals(langCode)) {
            secondLangCode = langCode;
            document.ensureLanguage(langCode);
            rebuildSecondLangCombo(langCode);
            updateSecondLangColumnTitle();
        }
        refreshFromWorkspace();
        langTable.requestFocusInWindow();
        statusLabel.setText(I18n.pick("Открыт файл локализации: ", "Opened localization file: ") + fileName);
        return true;
    }

    public GlobalLangDocument getDocument() {
        return document;
    }

    // ===== Tutorial Component Getters =====

    public JComponent getToolbarComponent() {
        return toolbarPanel;
    }

    public JComponent getSearchFieldComponent() {
        return searchField;
    }

    public JComponent getFilterComboComponent() {
        return filterCombo;
    }

    public JComponent getLangTableComponent() {
        return langTable;
    }

    public JComponent getSaveButtonComponent() {
        return saveButton;
    }

    public JComponent getScanButtonComponent() {
        return scanButton;
    }

    // ===== UI Construction =====

    private void initFilterCombos() {
        filterCombo.addItem(new FilterItem(FilterMode.ALL, I18n.pick("Все ключи", "All keys")));
        filterCombo.addItem(new FilterItem(FilterMode.MISSING_SECOND, I18n.pick("Без RU / 2-го языка", "Missing RU / 2nd lang")));
        filterCombo.addItem(new FilterItem(FilterMode.MISSING_EN, I18n.pick("Без EN", "Missing EN")));
        filterCombo.addItem(new FilterItem(FilterMode.INCOMPLETE, I18n.pick("Неполные (без EN или RU)", "Incomplete (missing any)")));

        categoryCombo.addItem(new CategoryItem("", I18n.pick("Все категории", "All categories")));
        for (String cat : GlobalLangDocument.ALL_CATEGORIES) {
            categoryCombo.addItem(new CategoryItem(cat, formatCategoryLabel(cat)));
        }
        rebuildSecondLangCombo("ru");
    }

    private void buildToolbar() {
        toolbarPanel.setLayout(new BoxLayout(toolbarPanel, BoxLayout.Y_AXIS));
        toolbarPanel.setBackground(VsTheme.BG_PANEL);
        toolbarPanel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(VsTheme.BORDER),
                BorderFactory.createEmptyBorder(6, 8, 6, 8)
        ));

        JPanel row1 = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 3));
        row1.setOpaque(false);
        row1.add(new JLabel(I18n.pick("Поиск:", "Search:")));
        searchField.setToolTipText(I18n.pick("Фильтр по ключу, EN или переводу", "Filter by key, EN, or translation"));
        row1.add(searchField);
        row1.add(new JLabel(I18n.pick("Фильтр:", "Filter:")));
        row1.add(filterCombo);
        row1.add(new JLabel(I18n.pick("Категория:", "Category:")));
        row1.add(categoryCombo);
        row1.add(new JLabel(I18n.pick("2-й язык:", "2nd Lang:")));
        secondLangCombo.setPreferredSize(new Dimension(78, 26));
        row1.add(secondLangCombo);
        row1.add(addLangButton);

        JPanel row2 = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 3));
        row2.setOpaque(false);
        row2.add(scanButton);
        row2.add(syncButton);
        row2.add(addKeyButton);
        row2.add(removeKeyButton);
        row2.add(Box.createHorizontalStrut(8));
        sortOnSaveCheck.setOpaque(false);
        row2.add(sortOnSaveCheck);
        VsTheme.styleAccentButton(saveButton);
        row2.add(saveButton);

        toolbarPanel.add(row1);
        toolbarPanel.add(row2);
        add(toolbarPanel, BorderLayout.NORTH);
    }

    private void buildCenterSplit() {
        langTable.setRowHeight(25);
        langTable.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        langTable.setAutoResizeMode(JTable.AUTO_RESIZE_SUBSEQUENT_COLUMNS);
        langTable.putClientProperty("terminateEditOnFocusLost", Boolean.TRUE);

        TableColumnModel cols = langTable.getColumnModel();
        cols.getColumn(0).setPreferredWidth(95);
        cols.getColumn(0).setMaxWidth(140);
        cols.getColumn(1).setPreferredWidth(250);
        cols.getColumn(2).setPreferredWidth(280);
        cols.getColumn(3).setPreferredWidth(280);

        LangCellRenderer renderer = new LangCellRenderer();
        for (int i = 0; i < cols.getColumnCount(); i++) {
            cols.getColumn(i).setCellRenderer(renderer);
        }

        JScrollPane tableScroll = new JScrollPane(langTable);
        tableScroll.setBorder(BorderFactory.createLineBorder(VsTheme.BORDER));

        // Multiline detail editor below table for long handbook/lore texts
        JPanel detailPanel = new JPanel(new BorderLayout(6, 4));
        detailPanel.setBackground(VsTheme.BG_PANEL);
        detailPanel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(VsTheme.BORDER),
                BorderFactory.createEmptyBorder(6, 8, 6, 8)
        ));

        selectedKeyLabel.setForeground(VsTheme.ACCENT_BRIGHT);
        selectedKeyLabel.setFont(selectedKeyLabel.getFont().deriveFont(Font.BOLD));
        detailPanel.add(selectedKeyLabel, BorderLayout.NORTH);

        JPanel editorsGrid = new JPanel(new GridLayout(1, 2, 8, 4));
        editorsGrid.setOpaque(false);

        JPanel enBox = new JPanel(new BorderLayout(4, 3));
        enBox.setOpaque(false);
        enEditorLabel.setForeground(VsTheme.TEXT_MUTED);
        enBox.add(enEditorLabel, BorderLayout.NORTH);
        enBox.add(new JScrollPane(enDetailArea), BorderLayout.CENTER);

        JPanel secondBox = new JPanel(new BorderLayout(4, 3));
        secondBox.setOpaque(false);
        secondEditorLabel.setForeground(VsTheme.TEXT_MUTED);
        secondBox.add(secondEditorLabel, BorderLayout.NORTH);
        secondBox.add(new JScrollPane(secondDetailArea), BorderLayout.CENTER);

        editorsGrid.add(enBox);
        editorsGrid.add(secondBox);
        detailPanel.add(editorsGrid, BorderLayout.CENTER);
        detailPanel.setPreferredSize(new Dimension(600, 140));

        enDetailArea.setEnabled(false);
        secondDetailArea.setEnabled(false);

        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, tableScroll, detailPanel);
        split.setResizeWeight(0.76);
        split.setOneTouchExpandable(true);
        add(split, BorderLayout.CENTER);
    }

    private void buildStatusBar() {
        JPanel bar = new JPanel(new BorderLayout(8, 4));
        bar.setBackground(VsTheme.BG_PANEL);
        bar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(VsTheme.BORDER),
                BorderFactory.createEmptyBorder(4, 8, 4, 8)
        ));
        statsLabel.setForeground(VsTheme.ACCENT_BRIGHT);
        statusLabel.setForeground(VsTheme.TEXT_MUTED);
        bar.add(statsLabel, BorderLayout.WEST);
        bar.add(statusLabel, BorderLayout.EAST);
        add(bar, BorderLayout.SOUTH);
    }

    private void wireEvents() {
        searchField.getDocument().addDocumentListener(SimpleDocListener.of(this::rebuildFilteredRows));
        filterCombo.addActionListener(e -> rebuildFilteredRows());
        categoryCombo.addActionListener(e -> rebuildFilteredRows());

        secondLangCombo.addActionListener(e -> {
            if (updatingCombos) return;
            Object sel = secondLangCombo.getSelectedItem();
            if (sel != null && !sel.toString().isBlank()) {
                secondLangCode = sel.toString().trim().toLowerCase(Locale.ROOT);
                updateSecondLangColumnTitle();
                rebuildFilteredRows();
                updateStatsBar();
                loadDetailEditorFromSelection();
            }
        });

        addLangButton.addActionListener(e -> onAddLanguage());
        scanButton.addActionListener(e -> refreshFromWorkspace());
        syncButton.addActionListener(e -> onSyncMissingKeys());
        addKeyButton.addActionListener(e -> onAddKey());
        removeKeyButton.addActionListener(e -> onRemoveSelectedKeys());
        saveButton.addActionListener(e -> onSaveAll());

        langTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                loadDetailEditorFromSelection();
            }
        });

        tableModel.addTableModelListener(e -> {
            if (e.getType() == TableModelEvent.UPDATE) {
                updateStatsBar();
                if (!updatingDetailEditor) {
                    loadDetailEditorFromSelection();
                }
            }
        });

        enDetailArea.getDocument().addDocumentListener(SimpleDocListener.of(() -> {
            if (updatingDetailEditor || editingKey == null) return;
            applyDetailEdit("en", enDetailArea.getText());
        }));
        secondDetailArea.getDocument().addDocumentListener(SimpleDocListener.of(() -> {
            if (updatingDetailEditor || editingKey == null) return;
            applyDetailEdit(secondLangCode, secondDetailArea.getText());
        }));
    }

    // ===== Actions =====

    private void onAddLanguage() {
        String code = JOptionPane.showInputDialog(
                this,
                I18n.pick("Введите код языка (например: de, fr, uk, es, pl):", "Enter language code (e.g. de, fr, uk, es, pl):"),
                I18n.pick("Добавить язык", "Add Language"),
                JOptionPane.PLAIN_MESSAGE
        );
        if (code == null || code.isBlank()) {
            return;
        }
        String clean = code.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]", "");
        if (clean.isEmpty() || "en".equals(clean)) {
            return;
        }
        document.ensureLanguage(clean);
        secondLangCode = clean;
        rebuildSecondLangCombo(clean);
        updateSecondLangColumnTitle();
        rebuildFilteredRows();
        updateStatsBar();
        statusLabel.setText(I18n.pick("Добавлен язык: ", "Added language: ") + clean + ".json");
    }

    private void onSyncMissingKeys() {
        stopTableEditing();
        int added = document.syncMissingKeys(false);
        rebuildFilteredRows();
        updateStatsBar();
        statusLabel.setText(I18n.pick(
                "Синхронизировано недостающих записей: " + added,
                "Synced missing translation entries: " + added
        ));
    }

    private void onAddKey() {
        stopTableEditing();
        JTextField keyField = new JTextField(24);
        JTextField enField = new JTextField(24);
        JTextField secondField = new JTextField(24);

        JPanel panel = new JPanel(new GridBagLayout());
        GridBagConstraints gc = new GridBagConstraints();
        gc.insets = new Insets(4, 4, 4, 4);
        gc.anchor = GridBagConstraints.WEST;
        gc.fill = GridBagConstraints.HORIZONTAL;

        gc.gridx = 0; gc.gridy = 0; gc.weightx = 0;
        panel.add(new JLabel(I18n.pick("Ключ:", "Key:")), gc);
        gc.gridx = 1; gc.weightx = 1;
        panel.add(keyField, gc);

        gc.gridx = 0; gc.gridy = 1; gc.weightx = 0;
        panel.add(new JLabel("English (en.json):"), gc);
        gc.gridx = 1; gc.weightx = 1;
        panel.add(enField, gc);

        gc.gridx = 0; gc.gridy = 2; gc.weightx = 0;
        panel.add(new JLabel(formatLangHeader(secondLangCode) + ":"), gc);
        gc.gridx = 1; gc.weightx = 1;
        panel.add(secondField, gc);

        int res = JOptionPane.showConfirmDialog(
                this,
                panel,
                I18n.pick("Добавить ключ локализации", "Add Localization Key"),
                JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.PLAIN_MESSAGE
        );
        if (res != JOptionPane.OK_OPTION) {
            return;
        }
        String key = keyField.getText().trim();
        if (key.isEmpty()) {
            return;
        }
        document.setValue("en", key, enField.getText());
        document.setValue(secondLangCode, key, secondField.getText());
        rebuildFilteredRows();
        updateStatsBar();
        selectKeyInTable(key);
        statusLabel.setText(I18n.pick("Добавлен ключ: ", "Added key: ") + key);
    }

    private void onRemoveSelectedKeys() {
        stopTableEditing();
        int[] selectedRows = langTable.getSelectedRows();
        if (selectedRows.length == 0) {
            return;
        }
        List<String> keysToRemove = new ArrayList<>();
        for (int row : selectedRows) {
            String k = tableModel.getKeyAt(row);
            if (k != null) {
                keysToRemove.add(k);
            }
        }
        if (keysToRemove.isEmpty()) {
            return;
        }
        int confirm = JOptionPane.showConfirmDialog(
                this,
                I18n.pick(
                        "Удалить выбранные ключи (" + keysToRemove.size() + ") из всех языков?",
                        "Remove selected keys (" + keysToRemove.size() + ") from all languages?"
                ),
                I18n.pick("Удаление ключей", "Remove Keys"),
                JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE
        );
        if (confirm != JOptionPane.YES_OPTION) {
            return;
        }
        for (String k : keysToRemove) {
            document.removeKey(k);
        }
        rebuildFilteredRows();
        updateStatsBar();
        loadDetailEditorFromSelection();
        statusLabel.setText(I18n.pick("Удалено ключей: ", "Removed keys: ") + keysToRemove.size());
    }

    private void onSaveAll() {
        stopTableEditing();
        ModWorkspace ws = resolveWorkspace();
        if (ws == null) {
            JOptionPane.showMessageDialog(
                    this,
                    I18n.pick("Сначала откройте или создайте мод.", "Open or create a mod workspace first."),
                    I18n.pick("Нет активного мода", "No Active Mod"),
                    JOptionPane.WARNING_MESSAGE
            );
            return;
        }
        try {
            boolean sort = sortOnSaveCheck.isSelected();
            document.save(ws, sort);
            statusLabel.setText(I18n.pick(
                    "Сохранены файлы lang/*.json (" + String.join(", ", document.getLanguages()) + ").",
                    "Saved lang/*.json (" + String.join(", ", document.getLanguages()) + ")."
            ));
            if (onWorkspaceChanged != null) {
                onWorkspaceChanged.run();
            }
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(
                    this,
                    I18n.pick("Ошибка сохранения lang/*.json: ", "Failed to save lang/*.json: ") + ex.getMessage(),
                    I18n.pick("Ошибка", "Error"),
                    JOptionPane.ERROR_MESSAGE
            );
        }
    }

    // ===== Filtering & Detail Sync =====

    private void rebuildSecondLangCombo(String desired) {
        updatingCombos = true;
        try {
            secondLangCombo.removeAllItems();
            List<String> langs = document.getLanguages();
            boolean hasDesired = false;
            for (String lang : langs) {
                if ("en".equals(lang)) continue;
                secondLangCombo.addItem(lang);
                if (lang.equalsIgnoreCase(desired)) {
                    hasDesired = true;
                }
            }
            if (secondLangCombo.getItemCount() == 0) {
                secondLangCombo.addItem("ru");
                secondLangCode = "ru";
            } else if (hasDesired) {
                secondLangCombo.setSelectedItem(desired);
                secondLangCode = desired;
            } else {
                secondLangCombo.setSelectedIndex(0);
                secondLangCode = String.valueOf(secondLangCombo.getSelectedItem());
            }
            updateSecondLangColumnTitle();
        } finally {
            updatingCombos = false;
        }
    }

    private void updateSecondLangColumnTitle() {
        String header = formatLangHeader(secondLangCode);
        if (langTable.getColumnModel().getColumnCount() >= 4) {
            langTable.getColumnModel().getColumn(3).setHeaderValue(header);
            langTable.getTableHeader().repaint();
        }
        secondEditorLabel.setText(header);
    }

    private void rebuildFilteredRows() {
        String prevSelectedKey = getSelectedKey();

        String query = searchField.getText() == null ? "" : searchField.getText().trim().toLowerCase(Locale.ROOT);
        FilterItem fi = (FilterItem) filterCombo.getSelectedItem();
        FilterMode mode = fi != null ? fi.mode() : FilterMode.ALL;
        CategoryItem ci = (CategoryItem) categoryCombo.getSelectedItem();
        String catFilter = ci != null ? ci.code() : "";

        List<String> filtered = new ArrayList<>();
        for (String key : document.getAllKeys()) {
            String cat = document.getSourceCategory(key);
            if (!catFilter.isEmpty() && !catFilter.equalsIgnoreCase(cat)) {
                continue;
            }
            String enVal = document.getValue("en", key);
            String secondVal = document.getValue(secondLangCode, key);
            boolean missingEn = enVal.isBlank();
            boolean missingSecond = secondVal.isBlank();

            if (mode == FilterMode.MISSING_SECOND && !missingSecond) continue;
            if (mode == FilterMode.MISSING_EN && !missingEn) continue;
            if (mode == FilterMode.INCOMPLETE && !(missingEn || missingSecond)) continue;

            if (!query.isEmpty()) {
                boolean match = key.toLowerCase(Locale.ROOT).contains(query)
                        || enVal.toLowerCase(Locale.ROOT).contains(query)
                        || secondVal.toLowerCase(Locale.ROOT).contains(query)
                        || cat.toLowerCase(Locale.ROOT).contains(query);
                if (!match) continue;
            }
            filtered.add(key);
        }

        tableModel.setVisibleKeys(filtered);
        if (prevSelectedKey != null) {
            selectKeyInTable(prevSelectedKey);
        } else {
            loadDetailEditorFromSelection();
        }
    }

    private void loadDetailEditorFromSelection() {
        updatingDetailEditor = true;
        try {
            String key = getSelectedKey();
            editingKey = key;
            if (key == null) {
                selectedKeyLabel.setText(I18n.pick("Выберите ключ для редактирования", "Select a key to edit"));
                enDetailArea.setText("");
                secondDetailArea.setText("");
                enDetailArea.setEnabled(false);
                secondDetailArea.setEnabled(false);
                return;
            }
            String cat = document.getSourceCategory(key);
            selectedKeyLabel.setText("[" + cat + "]  " + key);
            enDetailArea.setEnabled(true);
            secondDetailArea.setEnabled(true);
            String enText = document.getValue("en", key);
            String secondText = document.getValue(secondLangCode, key);
            if (!enDetailArea.getText().equals(enText)) {
                enDetailArea.setText(enText);
                enDetailArea.setCaretPosition(0);
            }
            if (!secondDetailArea.getText().equals(secondText)) {
                secondDetailArea.setText(secondText);
                secondDetailArea.setCaretPosition(0);
            }
        } finally {
            updatingDetailEditor = false;
        }
    }

    private void applyDetailEdit(String langCode, String value) {
        if (editingKey == null) return;
        document.setValue(langCode, editingKey, value);
        int row = tableModel.indexOfKey(editingKey);
        if (row >= 0) {
            updatingDetailEditor = true;
            try {
                int col = "en".equals(langCode) ? 2 : 3;
                tableModel.fireTableCellUpdated(row, col);
            } finally {
                updatingDetailEditor = false;
            }
        }
        updateStatsBar();
    }

    private void updateStatsBar() {
        int total = document.getTotalKeyCount();
        int missingEn = document.getMissingEnCount();
        int missingSecond = document.getMissingCount(secondLangCode);
        int translatedEn = total - missingEn;
        int translatedSecond = total - missingSecond;
        String langUpper = secondLangCode.toUpperCase(Locale.ROOT);
        statsLabel.setText(I18n.pick(
                String.format("Всего ключей: %d  |  EN: %d/%d (нет: %d)  |  %s: %d/%d (нет: %d)",
                        total, translatedEn, total, missingEn, langUpper, translatedSecond, total, missingSecond),
                String.format("Total keys: %d  |  EN: %d/%d (missing: %d)  |  %s: %d/%d (missing: %d)",
                        total, translatedEn, total, missingEn, langUpper, translatedSecond, total, missingSecond)
        ));
    }

    private String getSelectedKey() {
        int row = langTable.getSelectedRow();
        return row >= 0 ? tableModel.getKeyAt(row) : null;
    }

    private void selectKeyInTable(String key) {
        int idx = tableModel.indexOfKey(key);
        if (idx >= 0) {
            langTable.setRowSelectionInterval(idx, idx);
            langTable.scrollRectToVisible(langTable.getCellRect(idx, 0, true));
        }
    }

    private void stopTableEditing() {
        if (langTable.isEditing() && langTable.getCellEditor() != null) {
            langTable.getCellEditor().stopCellEditing();
        }
    }

    private ModWorkspace resolveWorkspace() {
        if (workspaceOverride != null) {
            return workspaceOverride;
        }
        return workspaceSupplier != null ? workspaceSupplier.get() : null;
    }

    private static JTextArea createDetailArea() {
        JTextArea area = new JTextArea(4, 30);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setBackground(VsTheme.BG_INPUT);
        area.setForeground(VsTheme.TEXT_PRIMARY);
        area.setCaretColor(VsTheme.ACCENT_BRIGHT);
        area.setBorder(BorderFactory.createEmptyBorder(4, 6, 4, 6));
        return area;
    }

    private static String formatLangHeader(String code) {
        if ("ru".equalsIgnoreCase(code)) {
            return "Русский (ru.json)";
        }
        if ("en".equalsIgnoreCase(code)) {
            return "English (en.json)";
        }
        return code.toUpperCase(Locale.ROOT) + " (" + code + ".json)";
    }

    private static String formatCategoryLabel(String cat) {
        return switch (cat) {
            case GlobalLangDocument.CAT_ITEM -> I18n.pick("Предметы (item)", "Items (item)");
            case GlobalLangDocument.CAT_BLOCK -> I18n.pick("Блоки (block)", "Blocks (block)");
            case GlobalLangDocument.CAT_ENTITY -> I18n.pick("Сущности (entity)", "Entities (entity)");
            case GlobalLangDocument.CAT_RECIPE -> I18n.pick("Рецепты (recipe)", "Recipes (recipe)");
            case GlobalLangDocument.CAT_HANDBOOK -> I18n.pick("Справочник (handbook)", "Handbook (handbook)");
            case GlobalLangDocument.CAT_LORE -> I18n.pick("Лор (lore)", "Lore (lore)");
            case GlobalLangDocument.CAT_CLASS -> I18n.pick("Классы (class)", "Classes (class)");
            case GlobalLangDocument.CAT_TRAIT -> I18n.pick("Черты (trait)", "Traits (trait)");
            case GlobalLangDocument.CAT_DIALOG -> I18n.pick("Диалоги (dialog)", "Dialogs (dialog)");
            case GlobalLangDocument.CAT_CONFIG -> I18n.pick("Конфиги (config)", "Configs (config)");
            default -> I18n.pick("Прочие (existing)", "Existing / Custom");
        };
    }

    // ===== Table Model & Renderer =====

    private final class LangTableModel extends AbstractTableModel {

        private List<String> visibleKeys = new ArrayList<>();

        void setVisibleKeys(List<String> keys) {
            this.visibleKeys = new ArrayList<>(keys);
            fireTableDataChanged();
        }

        String getKeyAt(int row) {
            if (row < 0 || row >= visibleKeys.size()) return null;
            return visibleKeys.get(row);
        }

        int indexOfKey(String key) {
            if (key == null) return -1;
            return visibleKeys.indexOf(key);
        }

        @Override
        public int getRowCount() {
            return visibleKeys.size();
        }

        @Override
        public int getColumnCount() {
            return 4;
        }

        @Override
        public String getColumnName(int column) {
            return switch (column) {
                case 0 -> I18n.pick("Категория", "Category");
                case 1 -> I18n.pick("Ключ", "Key");
                case 2 -> "English (en.json)";
                case 3 -> formatLangHeader(secondLangCode);
                default -> "";
            };
        }

        @Override
        public boolean isCellEditable(int rowIndex, int columnIndex) {
            return columnIndex == 2 || columnIndex == 3;
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            String key = getKeyAt(rowIndex);
            if (key == null) return "";
            return switch (columnIndex) {
                case 0 -> document.getSourceCategory(key);
                case 1 -> key;
                case 2 -> document.getValue("en", key);
                case 3 -> document.getValue(secondLangCode, key);
                default -> "";
            };
        }

        @Override
        public void setValueAt(Object aValue, int rowIndex, int columnIndex) {
            String key = getKeyAt(rowIndex);
            if (key == null) return;
            String text = aValue == null ? "" : aValue.toString();
            if (columnIndex == 2) {
                document.setValue("en", key, text);
                fireTableCellUpdated(rowIndex, columnIndex);
            } else if (columnIndex == 3) {
                document.setValue(secondLangCode, key, text);
                fireTableCellUpdated(rowIndex, columnIndex);
            }
        }
    }

    private final class LangCellRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(
                JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column
        ) {
            Component c = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            String key = tableModel.getKeyAt(row);
            if (!isSelected && key != null) {
                boolean missingEn = document.getValue("en", key).isBlank();
                boolean missingSecond = document.getValue(secondLangCode, key).isBlank();
                if (missingEn) {
                    c.setBackground(ROW_MISSING_EN);
                } else if (missingSecond) {
                    c.setBackground(ROW_MISSING_SECOND);
                } else {
                    c.setBackground((row % 2 == 0) ? ROW_EVEN : ROW_ODD);
                }
                if (column == 0) {
                    c.setForeground(VsTheme.ACCENT_BRIGHT);
                } else {
                    c.setForeground(VsTheme.TEXT_PRIMARY);
                }
            } else if (isSelected) {
                c.setBackground(VsTheme.BG_SELECTION);
                c.setForeground(VsTheme.TEXT_PRIMARY);
            }
            return c;
        }
    }
}
