package at.vintagestory.modelcreator.modstudio.gui;

import at.vintagestory.modelcreator.modstudio.I18n;
import at.vintagestory.modelcreator.modstudio.items.VariantMatrixHelper;
import at.vintagestory.modelcreator.modstudio.json.VsJson;
import at.vintagestory.modelcreator.modstudio.world.EntityAiTaskHelper;
import at.vintagestory.modelcreator.modstudio.world.EntityAiTaskHelper.AiTaskEntry;
import at.vintagestory.modelcreator.modstudio.world.EntityDocument;
import com.google.gson.JsonObject;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;

/**
 * Embeddable Swing editor panel for Vintage Story entity AI tasks (server.behaviors[code="taskai"]).
 * Designed to integrate seamlessly into EntitiesWorldgenTab with lossless round-trip editing.
 */
public class EntityAiTasksPanel extends JPanel {

    private Runnable onChanged;
    private boolean loading;
    private boolean loadingTaskForm;

    private final List<AiTaskEntry> tasks = new ArrayList<>();
    private int selectedIndex = -1;

    // Top bar controls
    private final JComboBox<String> creatureTypeCombo = new JComboBox<>(
            EntityAiTaskHelper.getKnownCreatureTypes().toArray(new String[0])
    );
    private final JComboBox<String> templateCombo = new JComboBox<>(
            EntityAiTaskHelper.getKnownTaskCodes().toArray(new String[0])
    );

    // Task table
    private final JPanel taskTablePanel;
    private final DefaultTableModel taskTableModel = new DefaultTableModel(
            new Object[]{
                    "#",
                    "Code",
                    I18n.pick("Приоритет", "Priority"),
                    I18n.pick("Цели / Параметры", "Targets / Params"),
                    I18n.pick("Эмоция", "Emotion"),
                    I18n.pick("Анимация", "Animation")
            }, 0
    ) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final JTable taskTable = new JTable(taskTableModel);

    // Task detail editor
    private final JPanel taskEditorPanel;
    private final JComboBox<String> codeCombo = new JComboBox<>(
            EntityAiTaskHelper.getKnownTaskCodes().toArray(new String[0])
    );
    private final JSpinner prioritySpinner = createDoubleSpinner(1.0, 0.0, 100.0, 0.1);
    private final JSpinner priorityCancelSpinner = createDoubleSpinner(0.0, 0.0, 100.0, 0.1);
    private final JSpinner slotSpinner = createIntSpinner(-1, -1, 16, 1);

    private final JTextField entityCodesField = new JTextField(22);

    private final JSpinner movespeedSpinner = createDoubleSpinner(0.0, 0.0, 2.0, 0.002);
    private final JSpinner seekingRangeSpinner = createDoubleSpinner(0.0, 0.0, 200.0, 1.0);
    private final JSpinner executionChanceSpinner = createDoubleSpinner(0.0, 0.0, 1.0, 0.01);

    private final JSpinner damageSpinner = createDoubleSpinner(0.0, 0.0, 500.0, 0.5);
    private final JSpinner damageTierSpinner = createIntSpinner(-1, -1, 10, 1);
    private final JComboBox<String> damageTypeCombo = new JComboBox<>(
            EntityAiTaskHelper.getKnownDamageTypes().toArray(new String[0])
    );

    private final JSpinner minCooldownSpinner = createIntSpinner(-1, -1, 10_000_000, 100);
    private final JSpinner maxCooldownSpinner = createIntSpinner(-1, -1, 10_000_000, 100);
    private final JSpinner minDurationSpinner = createIntSpinner(-1, -1, 10_000_000, 100);
    private final JSpinner maxDurationSpinner = createIntSpinner(-1, -1, 10_000_000, 100);
    private final JSpinner prefLightSpinner = createIntSpinner(-1, -1, 32, 1);

    private final JTextField animationField = new JTextField(14);
    private final JSpinner animationSpeedSpinner = createDoubleSpinner(0.0, 0.0, 10.0, 0.1);
    private final JTextField soundField = new JTextField(18);

    private final JComboBox<String> inEmotionCombo = new JComboBox<>(
            EntityAiTaskHelper.getKnownEmotionStates().toArray(new String[0])
    );
    private final JComboBox<String> notInEmotionCombo = new JComboBox<>(
            EntityAiTaskHelper.getKnownEmotionStates().toArray(new String[0])
    );

    private final JTextArea taskJsonArea = new JTextArea(7, 36);
    private final JButton applyTaskJsonBtn = new JButton(I18n.pick("Применить JSON задачи", "Apply Task JSON"));
    private final JLabel jsonStatusLabel = new JLabel(" ");

    private final List<JComponent> editorInputs = new ArrayList<>();

    public EntityAiTasksPanel() {
        this(null);
    }

    public EntityAiTasksPanel(Runnable onChanged) {
        this.onChanged = onChanged;
        setLayout(new BorderLayout(6, 6));
        setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));

        // Top toolbar
        JPanel topBar = new JPanel(new BorderLayout(4, 4));

        JPanel row1 = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        creatureTypeCombo.setEditable(true);
        row1.add(new JLabel("aiCreatureType:"));
        row1.add(creatureTypeCombo);
        row1.add(Box.createHorizontalStrut(8));
        row1.add(new JLabel(I18n.pick("Шаблон:", "Template:")));
        row1.add(templateCombo);
        JButton addTaskBtn = new JButton(I18n.pick("+ Добавить задачу", "+ Add Task"));
        VsTheme.styleAccentButton(addTaskBtn);
        row1.add(addTaskBtn);

        JPanel row2 = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        JButton dupBtn = new JButton(I18n.pick("Дублировать", "Duplicate"));
        JButton delBtn = new JButton(I18n.pick("Удалить", "Remove"));
        JButton upBtn = new JButton(I18n.pick("↑ Вверх", "↑ Up"));
        JButton downBtn = new JButton(I18n.pick("↓ Вниз", "↓ Down"));
        row2.add(dupBtn);
        row2.add(delBtn);
        row2.add(upBtn);
        row2.add(downBtn);

        topBar.add(row1, BorderLayout.NORTH);
        topBar.add(row2, BorderLayout.SOUTH);
        add(topBar, BorderLayout.NORTH);

        // Task Table section
        taskTablePanel = new JPanel(new BorderLayout(4, 4));
        taskTablePanel.setBorder(BorderFactory.createTitledBorder(
                I18n.pick("Список AI-задач (taskai.aitasks)", "AI Tasks List (taskai.aitasks)")
        ));
        taskTable.setRowHeight(23);
        taskTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        taskTable.getColumnModel().getColumn(0).setPreferredWidth(30);
        taskTable.getColumnModel().getColumn(0).setMaxWidth(45);
        taskTable.getColumnModel().getColumn(1).setPreferredWidth(115);
        taskTable.getColumnModel().getColumn(2).setPreferredWidth(65);
        taskTable.getColumnModel().getColumn(3).setPreferredWidth(210);
        taskTable.getColumnModel().getColumn(4).setPreferredWidth(120);
        taskTable.getColumnModel().getColumn(5).setPreferredWidth(95);

        JScrollPane tableScroll = new JScrollPane(taskTable);
        tableScroll.setPreferredSize(new Dimension(560, 150));
        taskTablePanel.add(tableScroll, BorderLayout.CENTER);

        // Detail Editor section
        taskEditorPanel = buildTaskEditorPanel();

        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, taskTablePanel, taskEditorPanel);
        split.setResizeWeight(0.35);
        add(split, BorderLayout.CENTER);

        // Wire toolbar actions
        creatureTypeCombo.addActionListener(e -> notifyChanged());
        attachEditableComboListener(creatureTypeCombo, this::notifyChanged);

        addTaskBtn.addActionListener(e -> {
            String tpl = comboText(templateCombo);
            AiTaskEntry created = EntityAiTaskHelper.createTemplate(tpl);
            tasks.add(created);
            rebuildTableModel();
            selectRow(tasks.size() - 1);
            notifyChanged();
        });

        dupBtn.addActionListener(e -> {
            if (selectedIndex >= 0 && selectedIndex < tasks.size()) {
                AiTaskEntry copy = tasks.get(selectedIndex).copy();
                tasks.add(selectedIndex + 1, copy);
                rebuildTableModel();
                selectRow(selectedIndex + 1);
                notifyChanged();
            }
        });

        delBtn.addActionListener(e -> {
            if (selectedIndex >= 0 && selectedIndex < tasks.size()) {
                int removed = selectedIndex;
                tasks.remove(removed);
                rebuildTableModel();
                if (!tasks.isEmpty()) {
                    selectRow(Math.min(removed, tasks.size() - 1));
                } else {
                    selectedIndex = -1;
                    populateTaskForm(null);
                }
                notifyChanged();
            }
        });

        upBtn.addActionListener(e -> moveSelectedTask(-1));
        downBtn.addActionListener(e -> moveSelectedTask(1));

        taskTable.getSelectionModel().addListSelectionListener(e -> {
            if (e.getValueIsAdjusting() || loading) return;
            int row = taskTable.getSelectedRow();
            selectedIndex = (row >= 0 && row < tasks.size()) ? row : -1;
            populateTaskForm(selectedIndex >= 0 ? tasks.get(selectedIndex) : null);
        });

        populateTaskForm(null);
    }

    // =========================================================================
    // Public Integration API
    // =========================================================================

    public void setOnChanged(Runnable onChanged) {
        this.onChanged = onChanged;
    }

    public List<AiTaskEntry> getTasks() {
        List<AiTaskEntry> copy = new ArrayList<>(tasks.size());
        for (AiTaskEntry t : tasks) {
            copy.add(t.copy());
        }
        return copy;
    }

    public JComponent getTaskTableComponent() {
        return taskTablePanel;
    }

    public JComponent getTaskEditorComponent() {
        return taskEditorPanel;
    }

    public void loadFrom(EntityDocument doc) {
        loading = true;
        try {
            creatureTypeCombo.setSelectedItem(EntityAiTaskHelper.getAiCreatureType(doc));
            tasks.clear();
            tasks.addAll(EntityAiTaskHelper.readTasks(doc));
            rebuildTableModel();

            if (!tasks.isEmpty()) {
                selectedIndex = 0;
                taskTable.setRowSelectionInterval(0, 0);
                populateTaskForm(tasks.get(0));
            } else {
                selectedIndex = -1;
                populateTaskForm(null);
            }
        } finally {
            loading = false;
        }
    }

    public void applyTo(EntityDocument doc) {
        if (doc == null) {
            return;
        }
        commitAllSpinners();
        if (selectedIndex >= 0 && selectedIndex < tasks.size()) {
            syncSelectedTaskFromForm(false);
        }
        EntityAiTaskHelper.setAiCreatureType(doc, comboText(creatureTypeCombo));
        EntityAiTaskHelper.writeTasks(doc, tasks);
    }

    // =========================================================================
    // Task Detail Editor Builder
    // =========================================================================

    private JPanel buildTaskEditorPanel() {
        JPanel panel = new JPanel(new BorderLayout(6, 6));
        panel.setBorder(BorderFactory.createTitledBorder(
                I18n.pick("Параметры выбранной AI-задачи", "Selected AI Task Parameters")
        ));

        codeCombo.setEditable(true);
        damageTypeCombo.setEditable(true);
        inEmotionCombo.setEditable(true);
        notInEmotionCombo.setEditable(true);

        JPanel form = new JPanel(new GridBagLayout());
        GridBagConstraints g = gbc();

        addFourColRow(form, g, 0, "code:", codeCombo, "priority:", prioritySpinner);
        addFourColRow(form, g, 1,
                I18n.pick("priorityForCancel (0 = нет):", "priorityForCancel (0 = off):"), priorityCancelSpinner,
                I18n.pick("slot (-1 = авто):", "slot (-1 = auto):"), slotSpinner);
        addFullRow(form, g, 2,
                I18n.pick("entityCodes (через запятую):", "entityCodes (comma-separated):"), entityCodesField);
        addFourColRow(form, g, 3,
                I18n.pick("movespeed (0 = нет):", "movespeed (0 = off):"), movespeedSpinner,
                I18n.pick("seekingRange (0 = нет):", "seekingRange (0 = off):"), seekingRangeSpinner);
        addFourColRow(form, g, 4,
                I18n.pick("executionChance (0 = нет):", "executionChance (0 = off):"), executionChanceSpinner,
                I18n.pick("preferredLightLevel (-1 = нет):", "preferredLightLevel (-1 = off):"), prefLightSpinner);
        addFourColRow(form, g, 5,
                I18n.pick("damage (0 = нет):", "damage (0 = off):"), damageSpinner,
                I18n.pick("damageTier (-1 = нет):", "damageTier (-1 = off):"), damageTierSpinner);
        addFourColRow(form, g, 6,
                "damageType:", damageTypeCombo,
                "sound:", soundField);
        addFourColRow(form, g, 7,
                I18n.pick("mincooldown (-1 = нет):", "mincooldown (-1 = off):"), minCooldownSpinner,
                I18n.pick("maxcooldown (-1 = нет):", "maxcooldown (-1 = off):"), maxCooldownSpinner);
        addFourColRow(form, g, 8,
                I18n.pick("minduration (-1 = нет):", "minduration (-1 = off):"), minDurationSpinner,
                I18n.pick("maxduration (-1 = нет):", "maxduration (-1 = off):"), maxDurationSpinner);
        addFourColRow(form, g, 9,
                "animation:", animationField,
                I18n.pick("animationSpeed (0 = нет):", "animationSpeed (0 = off):"), animationSpeedSpinner);
        addFourColRow(form, g, 10,
                "whenInEmotionState:", inEmotionCombo,
                "whenNotInEmotionState:", notInEmotionCombo);

        JScrollPane formScroll = new JScrollPane(form);
        formScroll.getVerticalScrollBar().setUnitIncrement(16);
        formScroll.setBorder(BorderFactory.createEmptyBorder());

        // Advanced JSON editor for rare & *ByType task properties
        JPanel jsonPanel = new JPanel(new BorderLayout(4, 4));
        jsonPanel.setBorder(BorderFactory.createTitledBorder(
                I18n.pick("Расширенный JSON задачи (поддержка damageByType, movespeedByType и редких полей)",
                        "Advanced Task JSON (supports damageByType, movespeedByType & rare fields)")
        ));
        taskJsonArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        jsonPanel.add(new JScrollPane(taskJsonArea), BorderLayout.CENTER);

        JPanel jsonBottom = new JPanel(new BorderLayout(6, 2));
        jsonStatusLabel.setForeground(VsTheme.TEXT_MUTED);
        jsonBottom.add(jsonStatusLabel, BorderLayout.CENTER);
        jsonBottom.add(applyTaskJsonBtn, BorderLayout.EAST);
        jsonPanel.add(jsonBottom, BorderLayout.SOUTH);

        JSplitPane innerSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, formScroll, jsonPanel);
        innerSplit.setResizeWeight(0.68);
        panel.add(innerSplit, BorderLayout.CENTER);

        // Register editable inputs for enable/disable toggling
        editorInputs.addAll(List.of(
                codeCombo, prioritySpinner, priorityCancelSpinner, slotSpinner,
                entityCodesField, movespeedSpinner, seekingRangeSpinner, executionChanceSpinner,
                damageSpinner, damageTierSpinner, damageTypeCombo,
                minCooldownSpinner, maxCooldownSpinner, minDurationSpinner, maxDurationSpinner, prefLightSpinner,
                animationField, animationSpeedSpinner, soundField,
                inEmotionCombo, notInEmotionCombo, taskJsonArea, applyTaskJsonBtn
        ));

        // Wire form field listeners -> sync selected task
        Runnable syncSelected = this::syncSelectedTaskFromForm;
        codeCombo.addActionListener(e -> syncSelected.run());
        attachEditableComboListener(codeCombo, syncSelected);
        prioritySpinner.addChangeListener(e -> syncSelected.run());
        priorityCancelSpinner.addChangeListener(e -> syncSelected.run());
        slotSpinner.addChangeListener(e -> syncSelected.run());
        entityCodesField.getDocument().addDocumentListener(SimpleDocListener.of(syncSelected));
        movespeedSpinner.addChangeListener(e -> syncSelected.run());
        seekingRangeSpinner.addChangeListener(e -> syncSelected.run());
        executionChanceSpinner.addChangeListener(e -> syncSelected.run());
        damageSpinner.addChangeListener(e -> syncSelected.run());
        damageTierSpinner.addChangeListener(e -> syncSelected.run());
        damageTypeCombo.addActionListener(e -> syncSelected.run());
        attachEditableComboListener(damageTypeCombo, syncSelected);
        minCooldownSpinner.addChangeListener(e -> syncSelected.run());
        maxCooldownSpinner.addChangeListener(e -> syncSelected.run());
        minDurationSpinner.addChangeListener(e -> syncSelected.run());
        maxDurationSpinner.addChangeListener(e -> syncSelected.run());
        prefLightSpinner.addChangeListener(e -> syncSelected.run());
        animationField.getDocument().addDocumentListener(SimpleDocListener.of(syncSelected));
        animationSpeedSpinner.addChangeListener(e -> syncSelected.run());
        soundField.getDocument().addDocumentListener(SimpleDocListener.of(syncSelected));
        inEmotionCombo.addActionListener(e -> syncSelected.run());
        attachEditableComboListener(inEmotionCombo, syncSelected);
        notInEmotionCombo.addActionListener(e -> syncSelected.run());
        attachEditableComboListener(notInEmotionCombo, syncSelected);

        // Live syntax feedback for task JSON area
        taskJsonArea.getDocument().addDocumentListener(SimpleDocListener.of(() -> {
            if (loading || loadingTaskForm || selectedIndex < 0) return;
            try {
                VsJson.parseObject(taskJsonArea.getText());
                jsonStatusLabel.setText(I18n.pick("JSON корректен — нажмите «Применить JSON задачи».",
                        "Valid JSON — click 'Apply Task JSON' to apply."));
            } catch (Exception ex) {
                jsonStatusLabel.setText("JSON error: " + ex.getMessage());
            }
        }));

        applyTaskJsonBtn.addActionListener(e -> applyTaskJsonToSelected());

        return panel;
    }

    // =========================================================================
    // Model <-> UI Synchronization
    // =========================================================================

    private void populateTaskForm(AiTaskEntry task) {
        loadingTaskForm = true;
        try {
            boolean enabled = task != null;
            for (JComponent comp : editorInputs) {
                comp.setEnabled(enabled);
            }
            if (task == null) {
                codeCombo.setSelectedItem("");
                setDoubleSpinner(prioritySpinner, 1.0);
                setDoubleSpinner(priorityCancelSpinner, 0.0);
                setIntSpinner(slotSpinner, -1);
                entityCodesField.setText("");
                setDoubleSpinner(movespeedSpinner, 0.0);
                setDoubleSpinner(seekingRangeSpinner, 0.0);
                setDoubleSpinner(executionChanceSpinner, 0.0);
                setDoubleSpinner(damageSpinner, 0.0);
                setIntSpinner(damageTierSpinner, -1);
                damageTypeCombo.setSelectedItem("");
                setIntSpinner(minCooldownSpinner, -1);
                setIntSpinner(maxCooldownSpinner, -1);
                setIntSpinner(minDurationSpinner, -1);
                setIntSpinner(maxDurationSpinner, -1);
                setIntSpinner(prefLightSpinner, -1);
                animationField.setText("");
                setDoubleSpinner(animationSpeedSpinner, 0.0);
                soundField.setText("");
                inEmotionCombo.setSelectedItem("");
                notInEmotionCombo.setSelectedItem("");
                taskJsonArea.setText("");
                jsonStatusLabel.setText(I18n.pick("Выберите задачу в таблице выше или добавьте новую.",
                        "Select a task above or add a new task."));
                return;
            }

            codeCombo.setSelectedItem(task.getCode());
            setDoubleSpinner(prioritySpinner, task.getPriority());
            setDoubleSpinner(priorityCancelSpinner, task.getPriorityForCancel() != null ? task.getPriorityForCancel() : 0.0);
            setIntSpinner(slotSpinner, task.getSlot() != null ? task.getSlot() : -1);
            entityCodesField.setText(VariantMatrixHelper.formatCommaList(task.getEntityCodes()));
            setDoubleSpinner(movespeedSpinner, task.getMovespeed() != null ? task.getMovespeed() : 0.0);
            setDoubleSpinner(seekingRangeSpinner, task.getSeekingRange() != null ? task.getSeekingRange() : 0.0);
            setDoubleSpinner(executionChanceSpinner, task.getExecutionChance() != null ? task.getExecutionChance() : 0.0);
            setDoubleSpinner(damageSpinner, task.getDamage() != null ? task.getDamage() : 0.0);
            setIntSpinner(damageTierSpinner, task.getDamageTier() != null ? task.getDamageTier() : -1);
            damageTypeCombo.setSelectedItem(task.getDamageType());
            setIntSpinner(minCooldownSpinner, task.getMincooldown() != null ? task.getMincooldown() : -1);
            setIntSpinner(maxCooldownSpinner, task.getMaxcooldown() != null ? task.getMaxcooldown() : -1);
            setIntSpinner(minDurationSpinner, task.getMinduration() != null ? task.getMinduration() : -1);
            setIntSpinner(maxDurationSpinner, task.getMaxduration() != null ? task.getMaxduration() : -1);
            setIntSpinner(prefLightSpinner, task.getPreferredLightLevel() != null ? task.getPreferredLightLevel() : -1);
            animationField.setText(task.getAnimation());
            setDoubleSpinner(animationSpeedSpinner, task.getAnimationSpeed() != null ? task.getAnimationSpeed() : 0.0);
            soundField.setText(task.getSound());
            inEmotionCombo.setSelectedItem(task.getWhenInEmotionState());
            notInEmotionCombo.setSelectedItem(task.getWhenNotInEmotionState());

            taskJsonArea.setText(VsJson.formatPretty(EntityAiTaskHelper.toJson(task)));
            taskJsonArea.setCaretPosition(0);
            jsonStatusLabel.setText(" ");
        } finally {
            loadingTaskForm = false;
        }
    }

    private void syncSelectedTaskFromForm() {
        syncSelectedTaskFromForm(true);
    }

    private void syncSelectedTaskFromForm(boolean fireNotify) {
        if (loading || loadingTaskForm || selectedIndex < 0 || selectedIndex >= tasks.size()) {
            return;
        }
        AiTaskEntry task = tasks.get(selectedIndex);
        task.setCode(comboText(codeCombo));
        task.setPriority(((Number) prioritySpinner.getValue()).doubleValue());
        task.setPriorityForCancel(positiveOrNull(((Number) priorityCancelSpinner.getValue()).doubleValue()));
        task.setSlot(nonNegativeOrNull(((Number) slotSpinner.getValue()).intValue()));
        task.setEntityCodes(VariantMatrixHelper.parseCommaList(entityCodesField.getText()));
        task.setMovespeed(positiveOrNull(((Number) movespeedSpinner.getValue()).doubleValue()));
        task.setSeekingRange(positiveOrNull(((Number) seekingRangeSpinner.getValue()).doubleValue()));
        task.setExecutionChance(positiveOrNull(((Number) executionChanceSpinner.getValue()).doubleValue()));
        task.setDamage(positiveOrNull(((Number) damageSpinner.getValue()).doubleValue()));
        task.setDamageTier(nonNegativeOrNull(((Number) damageTierSpinner.getValue()).intValue()));
        task.setDamageType(comboText(damageTypeCombo));
        task.setMincooldown(nonNegativeOrNull(((Number) minCooldownSpinner.getValue()).intValue()));
        task.setMaxcooldown(nonNegativeOrNull(((Number) maxCooldownSpinner.getValue()).intValue()));
        task.setMinduration(nonNegativeOrNull(((Number) minDurationSpinner.getValue()).intValue()));
        task.setMaxduration(nonNegativeOrNull(((Number) maxDurationSpinner.getValue()).intValue()));
        task.setPreferredLightLevel(nonNegativeOrNull(((Number) prefLightSpinner.getValue()).intValue()));
        task.setAnimation(animationField.getText().trim());
        task.setAnimationSpeed(positiveOrNull(((Number) animationSpeedSpinner.getValue()).doubleValue()));
        task.setSound(soundField.getText().trim());
        task.setWhenInEmotionState(comboText(inEmotionCombo));
        task.setWhenNotInEmotionState(comboText(notInEmotionCombo));

        updateTableRow(selectedIndex, task);

        loadingTaskForm = true;
        try {
            taskJsonArea.setText(VsJson.formatPretty(EntityAiTaskHelper.toJson(task)));
            jsonStatusLabel.setText(" ");
        } finally {
            loadingTaskForm = false;
        }
        if (fireNotify) {
            notifyChanged();
        }
    }

    private void applyTaskJsonToSelected() {
        if (selectedIndex < 0 || selectedIndex >= tasks.size()) {
            return;
        }
        try {
            JsonObject parsed = VsJson.parseObject(taskJsonArea.getText());
            AiTaskEntry updated = EntityAiTaskHelper.fromJson(parsed);
            tasks.set(selectedIndex, updated);
            updateTableRow(selectedIndex, updated);
            populateTaskForm(updated);
            jsonStatusLabel.setText(I18n.pick("JSON задачи применён.", "Task JSON applied."));
            notifyChanged();
        } catch (Exception ex) {
            jsonStatusLabel.setText("JSON error: " + ex.getMessage());
        }
    }

    private void moveSelectedTask(int delta) {
        int target = selectedIndex + delta;
        if (selectedIndex < 0 || target < 0 || target >= tasks.size()) {
            return;
        }
        AiTaskEntry moved = tasks.remove(selectedIndex);
        tasks.add(target, moved);
        rebuildTableModel();
        selectRow(target);
        notifyChanged();
    }

    private void selectRow(int row) {
        if (row < 0 || row >= tasks.size()) {
            selectedIndex = -1;
            populateTaskForm(null);
            return;
        }
        selectedIndex = row;
        loading = true;
        try {
            taskTable.setRowSelectionInterval(row, row);
        } finally {
            loading = false;
        }
        populateTaskForm(tasks.get(row));
    }

    private void rebuildTableModel() {
        taskTableModel.setRowCount(0);
        for (int i = 0; i < tasks.size(); i++) {
            AiTaskEntry t = tasks.get(i);
            taskTableModel.addRow(buildRowValues(i, t));
        }
    }

    private void updateTableRow(int index, AiTaskEntry t) {
        if (index < 0 || index >= taskTableModel.getRowCount()) return;
        Object[] vals = buildRowValues(index, t);
        for (int c = 0; c < vals.length; c++) {
            taskTableModel.setValueAt(vals[c], index, c);
        }
    }

    private static Object[] buildRowValues(int index, AiTaskEntry t) {
        return new Object[]{
                index + 1,
                t.getCode(),
                VsJson.round3(t.getPriority()),
                summarizeTargetsAndParams(t),
                summarizeEmotion(t),
                t.getAnimation()
        };
    }

    private static String summarizeTargetsAndParams(AiTaskEntry t) {
        List<String> parts = new ArrayList<>();
        if (!t.getEntityCodes().isEmpty()) {
            parts.add("targets=" + String.join(",", t.getEntityCodes()));
        }
        if (t.getDamage() != null && t.getDamage() > 0) {
            parts.add("dmg=" + VsJson.round3(t.getDamage()));
        }
        if (t.getMovespeed() != null && t.getMovespeed() > 0) {
            parts.add("spd=" + VsJson.round3(t.getMovespeed()));
        }
        if (t.getSeekingRange() != null && t.getSeekingRange() > 0) {
            parts.add("rng=" + VsJson.round3(t.getSeekingRange()));
        }
        JsonObject extras = EntityAiTaskHelper.extractExtraProperties(t);
        if (!extras.isEmpty()) {
            parts.add("+" + extras.size() + " extra");
        }
        return String.join("; ", parts);
    }

    private static String summarizeEmotion(AiTaskEntry t) {
        String in = t.getWhenInEmotionState();
        String notIn = t.getWhenNotInEmotionState();
        if (!in.isEmpty() && !notIn.isEmpty()) {
            return in + " / !" + notIn;
        }
        if (!in.isEmpty()) return in;
        if (!notIn.isEmpty()) return "!" + notIn;
        return "";
    }

    // =========================================================================
    // Helpers
    // =========================================================================

    private void notifyChanged() {
        if (!loading && onChanged != null) {
            onChanged.run();
        }
    }

    private static Double positiveOrNull(double val) {
        return val > 1e-9 ? val : null;
    }

    private static Integer nonNegativeOrNull(int val) {
        return val >= 0 ? val : null;
    }

    private static void attachEditableComboListener(JComboBox<String> combo, Runnable onChange) {
        Component editorComp = combo.getEditor().getEditorComponent();
        if (editorComp instanceof JTextField tf) {
            tf.getDocument().addDocumentListener(SimpleDocListener.of(onChange));
        }
    }

    private static String comboText(JComboBox<String> combo) {
        Object val = combo.isEditable() ? combo.getEditor().getItem() : combo.getSelectedItem();
        return val != null ? val.toString().trim() : "";
    }

    private void commitAllSpinners() {
        commitSpinner(prioritySpinner);
        commitSpinner(priorityCancelSpinner);
        commitSpinner(slotSpinner);
        commitSpinner(movespeedSpinner);
        commitSpinner(seekingRangeSpinner);
        commitSpinner(executionChanceSpinner);
        commitSpinner(damageSpinner);
        commitSpinner(damageTierSpinner);
        commitSpinner(minCooldownSpinner);
        commitSpinner(maxCooldownSpinner);
        commitSpinner(minDurationSpinner);
        commitSpinner(maxDurationSpinner);
        commitSpinner(prefLightSpinner);
        commitSpinner(animationSpeedSpinner);
    }

    private static void commitSpinner(JSpinner sp) {
        try {
            sp.commitEdit();
        } catch (java.text.ParseException ignored) {
        }
    }

    private static JSpinner createDoubleSpinner(double val, double min, double max, double step) {
        JSpinner sp = new JSpinner(new SpinnerNumberModel(val, min, max, step));
        sp.setPreferredSize(new Dimension(90, sp.getPreferredSize().height));
        return sp;
    }

    private static JSpinner createIntSpinner(int val, int min, int max, int step) {
        JSpinner sp = new JSpinner(new SpinnerNumberModel(val, min, max, step));
        sp.setPreferredSize(new Dimension(90, sp.getPreferredSize().height));
        return sp;
    }

    private static void setDoubleSpinner(JSpinner spinner, double value) {
        SpinnerNumberModel model = (SpinnerNumberModel) spinner.getModel();
        double min = ((Number) model.getMinimum()).doubleValue();
        double max = ((Number) model.getMaximum()).doubleValue();
        spinner.setValue(Math.max(min, Math.min(max, value)));
    }

    private static void setIntSpinner(JSpinner spinner, int value) {
        SpinnerNumberModel model = (SpinnerNumberModel) spinner.getModel();
        int min = ((Number) model.getMinimum()).intValue();
        int max = ((Number) model.getMaximum()).intValue();
        spinner.setValue(Math.max(min, Math.min(max, value)));
    }

    private static GridBagConstraints gbc() {
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(3, 5, 3, 5);
        g.fill = GridBagConstraints.HORIZONTAL;
        g.anchor = GridBagConstraints.WEST;
        return g;
    }

    private static void addFourColRow(JPanel panel, GridBagConstraints g, int row,
                                      String l1, Component c1, String l2, Component c2) {
        g.gridy = row;
        g.gridwidth = 1;
        g.gridx = 0;
        g.weightx = 0;
        panel.add(new JLabel(l1), g);
        g.gridx = 1;
        g.weightx = 1.0;
        panel.add(c1, g);
        g.gridx = 2;
        g.weightx = 0;
        panel.add(new JLabel(l2), g);
        g.gridx = 3;
        g.weightx = 1.0;
        panel.add(c2, g);
    }

    private static void addFullRow(JPanel panel, GridBagConstraints g, int row, String label, Component comp) {
        g.gridy = row;
        g.gridx = 0;
        g.gridwidth = 1;
        g.weightx = 0;
        panel.add(new JLabel(label), g);
        g.gridx = 1;
        g.gridwidth = 3;
        g.weightx = 1.0;
        panel.add(comp, g);
        g.gridwidth = 1;
    }
}
