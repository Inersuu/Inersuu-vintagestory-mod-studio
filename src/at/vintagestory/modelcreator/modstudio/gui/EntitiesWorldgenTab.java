package at.vintagestory.modelcreator.modstudio.gui;

import at.vintagestory.modelcreator.modstudio.I18n;
import at.vintagestory.modelcreator.modstudio.catalog.ModAssetCatalog;
import at.vintagestory.modelcreator.modstudio.json.VsJson;
import at.vintagestory.modelcreator.modstudio.project.ModWorkspace;
import at.vintagestory.modelcreator.modstudio.world.EntityDocument;
import at.vintagestory.modelcreator.modstudio.world.WorldgenDocument;

import javax.swing.*;
import javax.swing.event.TableModelEvent;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Combined Entities & Worldgen (Ore Deposits + Block Patches) editor tab for VS Mod Studio.
 * Contains three sub-tabs targeting Vintage Story 1.22.7 schemas:
 *  - assets/<modid>/entities/*.json
 *  - assets/<modid>/worldgen/deposits/*.json
 *  - assets/<modid>/worldgen/blockpatches/*.json
 */
public class EntitiesWorldgenTab extends JPanel {

    private static final String[] ENTITY_CLASSES = {
            "EntityAgent", "EntityHumanoid", "EntityBoat", "EntityItem", "EntityProjectile", "EntityPlayer"
    };
    private static final String[] RENDERERS = {
            "Shape", "Item", "Block"
    };
    private static final String[] DEPOSIT_GENERATORS = {
            "disc-followsealevel", "disc-anywhere", "disc-followsurface", "childdeposit-pointcloud"
    };
    private static final String[] NATFLOAT_DISTS = {
            "gaussian", "uniform", "invexp", "stronginvexp", "strongerinvexp", "verystronginvexp", "triangle", "dirac"
    };
    private static final String[] PATCH_PLACEMENTS = {
            "OnSurface", "UnderWater", "NearWater", "UnderTrees", "UnderSeaWater"
    };

    private final Supplier<ModWorkspace> workspaceSupplier;
    private final Runnable onWorkspaceChanged;
    private Consumer<ModAssetCatalog.CatalogEntry> onExternalAssetPicked;

    private final JTabbedPane subTabs = new JTabbedPane();

    // ===== Entity Sub-Tab State & Controls =====
    private EntityDocument entityDoc = EntityDocument.createPassiveAnimal("custom-creature");
    private boolean loadingEntity = false;

    private final JTextField entityFileField = new JTextField("custom-creature", 18);
    private final JTextField entityCodeField = new JTextField(18);
    private final JComboBox<String> entityClassCombo = new JComboBox<>(ENTITY_CLASSES);
    private final JSpinner entityWeightSpinner = createDoubleSpinner(45.0, 0.1, 10000.0, 1.0);
    private final JSpinner entityHitboxXSpinner = createDoubleSpinner(0.9, 0.05, 32.0, 0.05);
    private final JSpinner entityHitboxYSpinner = createDoubleSpinner(0.9, 0.05, 32.0, 0.05);
    private final JSpinner entityEyeHeightSpinner = createDoubleSpinner(0.75, 0.05, 32.0, 0.05);
    private final JSpinner entityHealthSpinner = createDoubleSpinner(10.0, 1.0, 100000.0, 1.0);
    private final JComboBox<String> entityRendererCombo = new JComboBox<>(RENDERERS);
    private final JTextField entityShapeField = new JTextField(24);
    private final DefaultTableModel entityTexturesModel = new DefaultTableModel(
            new Object[]{I18n.pick("Ключ (slot)", "Key"), I18n.pick("Путь к текстуре (base)", "Texture Path (base)")}, 0
    );
    private final JTable entityTexturesTable = new JTable(entityTexturesModel);
    private final DefaultTableModel entityDropsModel = new DefaultTableModel(
            new Object[]{I18n.pick("Тип", "Type"), I18n.pick("Код предмета/блока", "Code"), "Avg", "Var"}, 0
    );
    private final JTable entityDropsTable = new JTable(entityDropsModel);
    private final JComboBox<String> dropAddTypeCombo = new JComboBox<>(new String[]{"item", "block"});
    private final JTextField dropAddCodeField = new JTextField(18);
    private final JSpinner dropAddAvgSpinner = createDoubleSpinner(1.0, 0.0, 1000.0, 0.25);
    private final JSpinner dropAddVarSpinner = createDoubleSpinner(0.5, 0.0, 1000.0, 0.25);
    private final JTextField entityHurtSoundField = new JTextField(22);
    private final JTextField entityDeathSoundField = new JTextField(22);
    private final JTextField entityIdleSoundField = new JTextField(22);
    private final EntityAiTasksPanel entityAiTasksPanel = new EntityAiTasksPanel();
    private final JTextArea entityJsonArea = createJsonArea();

    // ===== Deposit Sub-Tab State & Controls =====
    private WorldgenDocument depositDoc = WorldgenDocument.createCopperLikeDeposit();
    private boolean loadingDeposit = false;

    private final JTextField depositFileField = new JTextField("surfacecopper", 16);
    private final JComboBox<String> depositEntryCombo = new JComboBox<>();
    private final JTextField depositCodeField = new JTextField(18);
    private final JComboBox<String> depositGeneratorCombo = new JComboBox<>(DEPOSIT_GENERATORS);
    private final JSpinner depositTriesSpinner = createDoubleSpinner(14.0, 0.0, 500.0, 0.5);
    private final JCheckBox depositOreMapCheck = new JCheckBox("withOreMap", true);
    private final JTextField depositHandbookField = new JTextField(20);
    private final JTextField depositInblockCodeField = new JTextField(20);
    private final JTextField depositInblockNameField = new JTextField(12);
    private final JTextField depositPlaceblockField = new JTextField(22);
    private final JTextField depositSurfaceBlockField = new JTextField(22);
    private final JSpinner depositSurfaceChanceSpinner = createDoubleSpinner(0.33, 0.0, 1.0, 0.05);
    private final JComboBox<String> depositRadiusDistCombo = new JComboBox<>(NATFLOAT_DISTS);
    private final JSpinner depositRadiusAvgSpinner = createDoubleSpinner(6.0, 0.0, 256.0, 0.5);
    private final JSpinner depositRadiusVarSpinner = createDoubleSpinner(3.0, 0.0, 256.0, 0.5);
    private final JComboBox<String> depositYPosDistCombo = new JComboBox<>(NATFLOAT_DISTS);
    private final JSpinner depositYPosAvgSpinner = createDoubleSpinner(0.9, 0.0, 2.0, 0.05);
    private final JSpinner depositYPosVarSpinner = createDoubleSpinner(0.1, 0.0, 2.0, 0.05);
    private final JComboBox<String> depositThicknessDistCombo = new JComboBox<>(NATFLOAT_DISTS);
    private final JSpinner depositThicknessAvgSpinner = createDoubleSpinner(1.0, 0.0, 64.0, 0.5);
    private final JSpinner depositThicknessVarSpinner = createDoubleSpinner(0.0, 0.0, 64.0, 0.5);
    private final JTextArea depositJsonArea = createJsonArea();

    // ===== BlockPatch Sub-Tab State & Controls =====
    private WorldgenDocument patchDoc = WorldgenDocument.createFlowerPatch();
    private boolean loadingPatch = false;

    private final JTextField patchFileField = new JTextField("wildflower", 16);
    private final JComboBox<String> patchEntryCombo = new JComboBox<>();
    private final JTextField patchCommentField = new JTextField(22);
    private final JComboBox<String> patchPlacementCombo = new JComboBox<>(PATCH_PLACEMENTS);
    private final JSpinner patchChanceSpinner = createDoubleSpinner(0.06, 0.0, 100.0, 0.01);
    private final JSpinner patchQtyAvgSpinner = createDoubleSpinner(10.0, 0.0, 5000.0, 1.0);
    private final JSpinner patchQtyVarSpinner = createDoubleSpinner(5.0, 0.0, 5000.0, 1.0);
    private final JSpinner patchMinTempSpinner = createDoubleSpinner(5.0, -50.0, 50.0, 1.0);
    private final JSpinner patchMaxTempSpinner = createDoubleSpinner(28.0, -50.0, 50.0, 1.0);
    private final JSpinner patchMinRainSpinner = createDoubleSpinner(0.35, 0.0, 1.0, 0.05);
    private final JSpinner patchMaxRainSpinner = createDoubleSpinner(0.95, 0.0, 1.0, 0.05);
    private final JSpinner patchMinForestSpinner = createDoubleSpinner(0.0, 0.0, 1.0, 0.05);
    private final JSpinner patchMaxForestSpinner = createDoubleSpinner(0.5, 0.0, 1.0, 0.05);
    private final DefaultListModel<String> patchBlockCodesModel = new DefaultListModel<>();
    private final JList<String> patchBlockCodesList = new JList<>(patchBlockCodesModel);
    private final JTextField patchAddBlockCodeField = new JTextField(22);
    private final JTextArea patchJsonArea = createJsonArea();

    // Spotlight tutorial targets
    private JPanel entityCorePanel;
    private JPanel entityDropsSoundsPanel;
    private JScrollPane depositEditorPanel;
    private JScrollPane blockPatchEditorPanel;

    public EntitiesWorldgenTab(Supplier<ModWorkspace> workspaceSupplier, Runnable onWorkspaceChanged) {
        this.workspaceSupplier = workspaceSupplier;
        this.onWorkspaceChanged = onWorkspaceChanged;

        setLayout(new BorderLayout(6, 6));
        setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));

        subTabs.addTab(I18n.pick("Сущности (Entities)", "Entities"), buildEntitiesPanel());
        subTabs.addTab(I18n.pick("Руды (Deposits)", "Deposits"), buildDepositsPanel());
        subTabs.addTab(I18n.pick("Патчи блоков (BlockPatches)", "BlockPatches"), buildBlockPatchesPanel());

        add(subTabs, BorderLayout.CENTER);

        populateEntityUi();
        populateDepositUi();
        populatePatchUi();
    }

    public void setOnExternalAssetPicked(Consumer<ModAssetCatalog.CatalogEntry> listener) {
        this.onExternalAssetPicked = listener;
    }

    public void selectEntitiesSubTab() {
        subTabs.setSelectedIndex(0);
    }

    public void selectWorldgenDepositMode() {
        subTabs.setSelectedIndex(1);
    }

    public void selectWorldgenBlockPatchMode() {
        subTabs.setSelectedIndex(2);
    }

    public JComponent getEntityCoreComponent() {
        return entityCorePanel;
    }

    public JComponent getEntityDropsSoundsComponent() {
        return entityDropsSoundsPanel;
    }

    public JComponent getEntityAiTasksComponent() {
        return entityAiTasksPanel;
    }

    public JComponent getDepositEditorComponent() {
        return depositEditorPanel;
    }

    public JComponent getBlockPatchEditorComponent() {
        return blockPatchEditorPanel;
    }

    private static void attachEditableComboListener(JComboBox<String> combo, Runnable onChange) {
        Component editorComp = combo.getEditor().getEditorComponent();
        if (editorComp instanceof JTextField tf) {
            tf.getDocument().addDocumentListener(SimpleDocListener.of(onChange));
        }
    }

    public void openEntityFile(Path path) {
        if (path == null) return;
        try {
            entityDoc = EntityDocument.load(path);
            entityFileField.setText(extractRelativeStem(path, ws -> ws.getEntitiesDir()));
            subTabs.setSelectedIndex(0);
            populateEntityUi();
        } catch (IOException ex) {
            showError(I18n.pick("Не удалось открыть сущность: ", "Failed to open entity: ") + ex.getMessage());
        }
    }

    public void openDepositFile(Path path) {
        if (path == null) return;
        try {
            depositDoc = WorldgenDocument.loadDeposit(path);
            depositFileField.setText(extractRelativeStem(path, ws -> ws.getDepositsDir()));
            subTabs.setSelectedIndex(1);
            populateDepositUi();
        } catch (IOException ex) {
            showError(I18n.pick("Не удалось открыть рудную жилу: ", "Failed to open deposit: ") + ex.getMessage());
        }
    }

    public void openBlockPatchFile(Path path) {
        if (path == null) return;
        try {
            patchDoc = WorldgenDocument.loadBlockPatch(path);
            patchFileField.setText(extractRelativeStem(path, ws -> ws.getBlockPatchesDir()));
            subTabs.setSelectedIndex(2);
            populatePatchUi();
        } catch (IOException ex) {
            showError(I18n.pick("Не удалось открыть патч блоков: ", "Failed to open blockpatch: ") + ex.getMessage());
        }
    }

    // =========================================================================
    // Sub-Tab 1: Entities
    // =========================================================================

    private JPanel buildEntitiesPanel() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));

        // Top toolbar: presets + filename + save
        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        top.add(new JLabel(I18n.pick("Пресет:", "Preset:")));
        JButton passiveBtn = new JButton(I18n.pick("Мирное животное", "Passive Creature"));
        JButton hostileBtn = new JButton(I18n.pick("Враждебный моб", "Hostile Mob"));
        JButton npcBtn = new JButton(I18n.pick("Торговец / NPC", "NPC"));
        top.add(passiveBtn);
        top.add(hostileBtn);
        top.add(npcBtn);

        top.add(Box.createHorizontalStrut(8));
        top.add(new JLabel(I18n.pick("Файл:", "File:")));
        top.add(entityFileField);
        top.add(new JLabel(".json"));

        JButton saveBtn = new JButton(I18n.pick("Сохранить в entities/", "Save to entities/"));
        VsTheme.styleAccentButton(saveBtn);
        top.add(saveBtn);
        panel.add(top, BorderLayout.NORTH);

        // Main left form
        JPanel form = new JPanel();
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
        form.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 8));

        // Section 1: Core & Physics
        entityCorePanel = new JPanel(new GridBagLayout());
        JPanel coreSection = entityCorePanel;
        coreSection.setBorder(BorderFactory.createTitledBorder(I18n.pick("Основные параметры и физика", "Core & Physics")));
        entityClassCombo.setEditable(true);
        entityRendererCombo.setEditable(true);

        GridBagConstraints g = gbc();
        addFormRow(coreSection, g, 0, "code:", entityCodeField, "class:", entityClassCombo);
        addFormRow(coreSection, g, 1, "weight:", entityWeightSpinner, "maxHealth:", entityHealthSpinner);
        addFormRow(coreSection, g, 2, "hitboxSize.x:", entityHitboxXSpinner, "hitboxSize.y:", entityHitboxYSpinner);
        addFormRow(coreSection, g, 3, "eyeHeight:", entityEyeHeightSpinner, "client.renderer:", entityRendererCombo);
        addFormRowSingle(coreSection, g, 4, "client.shape.base:", entityShapeField);
        form.add(coreSection);
        form.add(Box.createVerticalStrut(6));

        // Sections 2-4 wrapped for clean spotlight target: Textures, Drops & Sounds
        entityDropsSoundsPanel = new JPanel();
        entityDropsSoundsPanel.setLayout(new BoxLayout(entityDropsSoundsPanel, BoxLayout.Y_AXIS));
        entityDropsSoundsPanel.setOpaque(false);

        // Section 2: Client Textures
        JPanel texSection = new JPanel(new BorderLayout(4, 4));
        texSection.setBorder(BorderFactory.createTitledBorder(I18n.pick("Текстуры (client.textures)", "Textures (client.textures)")));
        entityTexturesTable.setRowHeight(22);
        JScrollPane texScroll = new JScrollPane(entityTexturesTable);
        texScroll.setPreferredSize(new Dimension(380, 95));
        texSection.add(texScroll, BorderLayout.CENTER);

        JPanel texButtons = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        JButton addTexBtn = new JButton(I18n.pick("+ Текстура", "+ Add Texture"));
        JButton remTexBtn = new JButton(I18n.pick("- Удалить", "- Remove"));
        texButtons.add(addTexBtn);
        texButtons.add(remTexBtn);
        texSection.add(texButtons, BorderLayout.SOUTH);
        entityDropsSoundsPanel.add(texSection);
        entityDropsSoundsPanel.add(Box.createVerticalStrut(6));

        // Section 3: Harvestable Drops
        JPanel dropsSection = new JPanel(new BorderLayout(4, 4));
        dropsSection.setBorder(BorderFactory.createTitledBorder(I18n.pick("Добыча при разделке (harvestable.drops)", "Harvestable Drops")));
        entityDropsTable.setRowHeight(22);
        JScrollPane dropsScroll = new JScrollPane(entityDropsTable);
        dropsScroll.setPreferredSize(new Dimension(380, 110));
        dropsSection.add(dropsScroll, BorderLayout.CENTER);

        JPanel dropsAddBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        dropAddCodeField.setToolTipText(I18n.pick("Начните ввод для поиска (ваниль + моды)", "Type to search vanilla & mod items/blocks"));
        AssetAutoComplete.attach(dropAddCodeField, false, entry -> {
            dropAddTypeCombo.setSelectedItem(entry.type());
            notifyExternalAsset(entry);
        });
        JButton addDropBtn = new JButton(I18n.pick("+ Добавить", "+ Add"));
        JButton remDropBtn = new JButton(I18n.pick("- Удалить", "- Remove"));
        dropsAddBar.add(dropAddTypeCombo);
        dropsAddBar.add(dropAddCodeField);
        dropsAddBar.add(new JLabel("avg:"));
        dropsAddBar.add(dropAddAvgSpinner);
        dropsAddBar.add(new JLabel("var:"));
        dropsAddBar.add(dropAddVarSpinner);
        dropsAddBar.add(addDropBtn);
        dropsAddBar.add(remDropBtn);
        dropsSection.add(dropsAddBar, BorderLayout.SOUTH);
        entityDropsSoundsPanel.add(dropsSection);
        entityDropsSoundsPanel.add(Box.createVerticalStrut(6));

        // Section 4: Sounds
        JPanel soundsSection = new JPanel(new GridBagLayout());
        soundsSection.setBorder(BorderFactory.createTitledBorder(I18n.pick("Звуки (sounds)", "Sounds")));
        GridBagConstraints sg = gbc();
        addFormRowSingle(soundsSection, sg, 0, "hurt:", entityHurtSoundField);
        addFormRowSingle(soundsSection, sg, 1, "death:", entityDeathSoundField);
        addFormRowSingle(soundsSection, sg, 2, "idle:", entityIdleSoundField);
        entityDropsSoundsPanel.add(soundsSection);

        form.add(entityDropsSoundsPanel);
        form.add(Box.createVerticalStrut(6));

        // Section 5: AI Tasks (server.behaviors[code="taskai"].aitasks)
        entityAiTasksPanel.setBorder(BorderFactory.createTitledBorder(
                I18n.pick("AI-задачи существа (taskai.aitasks)", "Entity AI Tasks (taskai.aitasks)")));
        entityAiTasksPanel.setPreferredSize(new Dimension(520, 340));
        form.add(entityAiTasksPanel);

        JScrollPane formScroll = new JScrollPane(form);
        formScroll.getVerticalScrollBar().setUnitIncrement(16);
        formScroll.setBorder(BorderFactory.createEmptyBorder());

        // Right Live JSON Panel
        JPanel jsonPanel = buildLiveJsonPanel(
                I18n.pick("Entity JSON (живой)", "Live Entity JSON"),
                entityJsonArea,
                this::applyEntityJsonFromEditor
        );

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, formScroll, jsonPanel);
        split.setResizeWeight(0.6);
        panel.add(split, BorderLayout.CENTER);

        // Wire listeners
        passiveBtn.addActionListener(e -> applyEntityPreset(EntityDocument.PRESET_PASSIVE, "custom-creature"));
        hostileBtn.addActionListener(e -> applyEntityPreset(EntityDocument.PRESET_HOSTILE, "custom-mob"));
        npcBtn.addActionListener(e -> applyEntityPreset(EntityDocument.PRESET_NPC, "custom-npc"));
        saveBtn.addActionListener(e -> saveEntity());

        Runnable syncEntity = this::syncEntityFromUi;
        entityCodeField.getDocument().addDocumentListener(SimpleDocListener.of(syncEntity));
        entityClassCombo.addActionListener(e -> syncEntity.run());
        attachEditableComboListener(entityClassCombo, syncEntity);
        entityWeightSpinner.addChangeListener(e -> syncEntity.run());
        entityHitboxXSpinner.addChangeListener(e -> syncEntity.run());
        entityHitboxYSpinner.addChangeListener(e -> syncEntity.run());
        entityEyeHeightSpinner.addChangeListener(e -> syncEntity.run());
        entityHealthSpinner.addChangeListener(e -> syncEntity.run());
        entityRendererCombo.addActionListener(e -> syncEntity.run());
        attachEditableComboListener(entityRendererCombo, syncEntity);
        entityShapeField.getDocument().addDocumentListener(SimpleDocListener.of(syncEntity));
        entityHurtSoundField.getDocument().addDocumentListener(SimpleDocListener.of(syncEntity));
        entityDeathSoundField.getDocument().addDocumentListener(SimpleDocListener.of(syncEntity));
        entityIdleSoundField.getDocument().addDocumentListener(SimpleDocListener.of(syncEntity));
        entityAiTasksPanel.setOnChanged(syncEntity);

        entityTexturesModel.addTableModelListener(e -> {
            if (!loadingEntity && e.getType() != TableModelEvent.HEADER_ROW) {
                syncEntityFromUi();
            }
        });
        entityDropsModel.addTableModelListener(e -> {
            if (!loadingEntity && e.getType() != TableModelEvent.HEADER_ROW) {
                syncEntityFromUi();
            }
        });

        addTexBtn.addActionListener(e -> {
            stopEditing(entityTexturesTable);
            entityTexturesModel.addRow(new Object[]{"skin", "entity/creature/skin"});
            syncEntityFromUi();
        });
        remTexBtn.addActionListener(e -> {
            stopEditing(entityTexturesTable);
            int row = entityTexturesTable.getSelectedRow();
            if (row >= 0) {
                entityTexturesModel.removeRow(row);
                syncEntityFromUi();
            }
        });

        addDropBtn.addActionListener(e -> {
            String code = dropAddCodeField.getText().trim();
            if (code.isEmpty()) {
                return;
            }
            stopEditing(entityDropsTable);
            String type = String.valueOf(dropAddTypeCombo.getSelectedItem());
            double avg = ((Number) dropAddAvgSpinner.getValue()).doubleValue();
            double var = ((Number) dropAddVarSpinner.getValue()).doubleValue();
            entityDropsModel.addRow(new Object[]{type, code, avg, var});
            dropAddCodeField.setText("");
            syncEntityFromUi();
        });
        remDropBtn.addActionListener(e -> {
            stopEditing(entityDropsTable);
            int row = entityDropsTable.getSelectedRow();
            if (row >= 0) {
                entityDropsModel.removeRow(row);
                syncEntityFromUi();
            }
        });

        return panel;
    }

    private void applyEntityPreset(String presetName, String defaultCode) {
        String existingCode = entityCodeField.getText().trim();
        entityDoc = new EntityDocument(new com.google.gson.JsonObject(), entityDoc.getFilePath());
        entityDoc.setCode(existingCode.isEmpty() ? defaultCode : existingCode);
        entityDoc.applyBehaviorPreset(presetName);
        if (entityFileField.getText().trim().isEmpty()) {
            entityFileField.setText(entityDoc.getCode());
        }
        populateEntityUi();
    }

    private void populateEntityUi() {
        loadingEntity = true;
        try {
            entityCodeField.setText(entityDoc.getCode());
            entityClassCombo.setSelectedItem(entityDoc.getEntityClass());
            setSpinnerValueClamped(entityWeightSpinner, entityDoc.getWeight());
            setSpinnerValueClamped(entityHitboxXSpinner, entityDoc.getHitboxX());
            setSpinnerValueClamped(entityHitboxYSpinner, entityDoc.getHitboxY());
            setSpinnerValueClamped(entityEyeHeightSpinner, entityDoc.getEyeHeight());
            setSpinnerValueClamped(entityHealthSpinner, entityDoc.getMaxHealth());
            entityRendererCombo.setSelectedItem(entityDoc.getClientRenderer());
            entityShapeField.setText(entityDoc.getShapeBase());

            entityTexturesModel.setRowCount(0);
            for (Map.Entry<String, String> entry : entityDoc.getTextures().entrySet()) {
                entityTexturesModel.addRow(new Object[]{entry.getKey(), entry.getValue()});
            }

            entityDropsModel.setRowCount(0);
            for (EntityDocument.DropEntry drop : entityDoc.getDrops()) {
                entityDropsModel.addRow(new Object[]{drop.type(), drop.code(), drop.avg(), drop.var()});
            }

            entityHurtSoundField.setText(entityDoc.getHurtSound());
            entityDeathSoundField.setText(entityDoc.getDeathSound());
            entityIdleSoundField.setText(entityDoc.getIdleSound());
            entityAiTasksPanel.loadFrom(entityDoc);

            entityJsonArea.setText(entityDoc.toPrettyJson());
            entityJsonArea.setCaretPosition(0);
        } finally {
            loadingEntity = false;
        }
    }

    private void syncEntityFromUi() {
        if (loadingEntity) return;
        entityDoc.setCode(entityCodeField.getText().trim());
        entityDoc.setEntityClass(comboText(entityClassCombo, "EntityAgent"));
        entityDoc.setWeight(((Number) entityWeightSpinner.getValue()).doubleValue());
        entityDoc.setHitboxSize(
                ((Number) entityHitboxXSpinner.getValue()).doubleValue(),
                ((Number) entityHitboxYSpinner.getValue()).doubleValue()
        );
        entityDoc.setEyeHeight(((Number) entityEyeHeightSpinner.getValue()).doubleValue());
        entityDoc.setMaxHealth(((Number) entityHealthSpinner.getValue()).doubleValue());
        entityDoc.setClientRenderer(comboText(entityRendererCombo, "Shape"));
        entityDoc.setShapeBase(entityShapeField.getText().trim());

        Map<String, String> textures = new LinkedHashMap<>();
        for (int r = 0; r < entityTexturesModel.getRowCount(); r++) {
            String k = cellString(entityTexturesModel, r, 0);
            String v = cellString(entityTexturesModel, r, 1);
            if (!k.isEmpty() && !v.isEmpty()) {
                textures.put(k, v);
            }
        }
        entityDoc.setTextures(textures);

        List<EntityDocument.DropEntry> drops = new ArrayList<>();
        for (int r = 0; r < entityDropsModel.getRowCount(); r++) {
            String type = cellString(entityDropsModel, r, 0);
            String code = cellString(entityDropsModel, r, 1);
            double avg = cellDouble(entityDropsModel, r, 2, 1.0);
            double var = cellDouble(entityDropsModel, r, 3, 0.0);
            if (!code.isEmpty()) {
                drops.add(new EntityDocument.DropEntry(type.isEmpty() ? "item" : type, code, avg, var));
            }
        }
        entityDoc.setDrops(drops);

        entityDoc.setHurtSound(entityHurtSoundField.getText().trim());
        entityDoc.setDeathSound(entityDeathSoundField.getText().trim());
        entityDoc.setIdleSound(entityIdleSoundField.getText().trim());
        entityAiTasksPanel.applyTo(entityDoc);

        entityJsonArea.setText(entityDoc.toPrettyJson());
    }

    private void applyEntityJsonFromEditor() {
        try {
            entityDoc.replaceRoot(VsJson.parseObject(entityJsonArea.getText()));
            populateEntityUi();
        } catch (Exception ex) {
            showError(I18n.pick("Ошибка разбора Entity JSON: ", "Invalid Entity JSON: ") + ex.getMessage());
        }
    }

    private void saveEntity() {
        ModWorkspace ws = workspaceSupplier.get();
        if (ws == null) {
            showError(I18n.pick("Сначала откройте или создайте мод.", "Open or create a mod workspace first."));
            return;
        }
        stopEditing(entityTexturesTable);
        stopEditing(entityDropsTable);
        syncEntityFromUi();

        String rawName = entityFileField.getText().trim();
        if (rawName.isEmpty()) {
            rawName = entityDoc.getCode().isBlank() ? "custom-entity" : entityDoc.getCode();
            entityFileField.setText(rawName);
        }
        try {
            Path target = resolveJsonTarget(ws.getEntitiesDir(), rawName);
            entityDoc.save(target);
            if (onWorkspaceChanged != null) {
                onWorkspaceChanged.run();
            }
            JOptionPane.showMessageDialog(
                    this,
                    I18n.pick("Сущность сохранена:\n", "Entity saved:\n") + target,
                    I18n.pick("Сохранено", "Saved"),
                    JOptionPane.INFORMATION_MESSAGE
            );
        } catch (Exception ex) {
            showError(I18n.pick("Ошибка сохранения сущности: ", "Failed to save entity: ") + ex.getMessage());
        }
    }

    // =========================================================================
    // Sub-Tab 2: Ore Deposits
    // =========================================================================

    private JPanel buildDepositsPanel() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));

        // Top toolbar
        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        top.add(new JLabel(I18n.pick("Пресет:", "Preset:")));
        JButton copperBtn = new JButton(I18n.pick("Поверхностная медь", "Surface Copper Ore"));
        JButton coalBtn = new JButton(I18n.pick("Глубокий уголь", "Deep Coal Seam"));
        top.add(copperBtn);
        top.add(coalBtn);

        top.add(Box.createHorizontalStrut(6));
        top.add(new JLabel(I18n.pick("Запись:", "Entry:")));
        depositEntryCombo.setPrototypeDisplayValue("#1 — surfacecopper");
        top.add(depositEntryCombo);
        JButton addEntryBtn = new JButton("+");
        addEntryBtn.setToolTipText(I18n.pick("Добавить запись в массив жил", "Add entry to deposits array"));
        JButton remEntryBtn = new JButton("-");
        remEntryBtn.setToolTipText(I18n.pick("Удалить выбранную запись", "Remove selected entry"));
        top.add(addEntryBtn);
        top.add(remEntryBtn);

        top.add(Box.createHorizontalStrut(6));
        top.add(new JLabel(I18n.pick("Файл:", "File:")));
        top.add(depositFileField);
        top.add(new JLabel(".json"));

        JButton saveBtn = new JButton(I18n.pick("Сохранить в worldgen/deposits/", "Save to worldgen/deposits/"));
        VsTheme.styleAccentButton(saveBtn);
        top.add(saveBtn);
        panel.add(top, BorderLayout.NORTH);

        // Main left form
        JPanel form = new JPanel();
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
        form.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 8));

        // Section 1: Deposit General
        JPanel generalSec = new JPanel(new GridBagLayout());
        generalSec.setBorder(BorderFactory.createTitledBorder(I18n.pick("Параметры генератора жилы", "Deposit Generator")));
        depositGeneratorCombo.setEditable(true);
        GridBagConstraints g = gbc();
        addFormRow(generalSec, g, 0, "code:", depositCodeField, "generator:", depositGeneratorCombo);
        addFormRow(generalSec, g, 1, "triesPerChunk:", depositTriesSpinner, "", depositOreMapCheck);
        addFormRowSingle(generalSec, g, 2, "handbookPageCode:", depositHandbookField);
        form.add(generalSec);
        form.add(Box.createVerticalStrut(6));

        // Section 2: Host & Placed Blocks
        JPanel blocksSec = new JPanel(new GridBagLayout());
        blocksSec.setBorder(BorderFactory.createTitledBorder(I18n.pick("Блоки породы и руды (attributes)", "Host & Ore Blocks (attributes)")));
        AssetAutoComplete.attach(depositInblockCodeField, false, this::notifyExternalAsset);
        AssetAutoComplete.attach(depositPlaceblockField, false, this::notifyExternalAsset);
        AssetAutoComplete.attach(depositSurfaceBlockField, false, this::notifyExternalAsset);

        GridBagConstraints bg = gbc();
        addFormRow(blocksSec, bg, 0, "inblock.code:", depositInblockCodeField, "inblock.name:", depositInblockNameField);
        addFormRowSingle(blocksSec, bg, 1, "placeblock.code:", depositPlaceblockField);
        addFormRow(blocksSec, bg, 2, "surfaceBlock.code:", depositSurfaceBlockField, "surfaceBlockChance:", depositSurfaceChanceSpinner);
        form.add(blocksSec);
        form.add(Box.createVerticalStrut(6));

        // Section 3: Distribution (NatFloat)
        JPanel distSec = new JPanel(new GridBagLayout());
        distSec.setBorder(BorderFactory.createTitledBorder(I18n.pick("Размеры и глубина (radius / yPosRel / thickness)", "Size & Depth (radius / yPosRel / thickness)")));
        depositRadiusDistCombo.setEditable(true);
        depositYPosDistCombo.setEditable(true);
        depositThicknessDistCombo.setEditable(true);
        GridBagConstraints dg = gbc();
        addNatFloatRow(distSec, dg, 0, "radius:", depositRadiusDistCombo, depositRadiusAvgSpinner, depositRadiusVarSpinner);
        addNatFloatRow(distSec, dg, 1, "yPosRel:", depositYPosDistCombo, depositYPosAvgSpinner, depositYPosVarSpinner);
        addNatFloatRow(distSec, dg, 2, "thickness:", depositThicknessDistCombo, depositThicknessAvgSpinner, depositThicknessVarSpinner);
        form.add(distSec);

        depositEditorPanel = new JScrollPane(form);
        JScrollPane formScroll = depositEditorPanel;
        formScroll.getVerticalScrollBar().setUnitIncrement(16);
        formScroll.setBorder(BorderFactory.createEmptyBorder());

        JPanel jsonPanel = buildLiveJsonPanel(
                I18n.pick("Deposit JSON (живой)", "Live Deposit JSON"),
                depositJsonArea,
                this::applyDepositJsonFromEditor
        );

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, formScroll, jsonPanel);
        split.setResizeWeight(0.6);
        panel.add(split, BorderLayout.CENTER);

        // Wire listeners
        copperBtn.addActionListener(e -> {
            depositDoc = WorldgenDocument.createCopperLikeDeposit();
            depositFileField.setText("surfacecopper");
            populateDepositUi();
        });
        coalBtn.addActionListener(e -> {
            depositDoc = WorldgenDocument.createCoalLikeDeposit();
            depositFileField.setText("deepcoal");
            populateDepositUi();
        });
        depositEntryCombo.addActionListener(e -> {
            if (!loadingDeposit) {
                int idx = depositEntryCombo.getSelectedIndex();
                if (idx >= 0) {
                    depositDoc.setSelectedIndex(idx);
                    populateDepositUi();
                }
            }
        });
        addEntryBtn.addActionListener(e -> {
            depositDoc.addEntry();
            populateDepositUi();
        });
        remEntryBtn.addActionListener(e -> {
            if (depositDoc.removeSelectedEntry()) {
                populateDepositUi();
            }
        });
        saveBtn.addActionListener(e -> saveDeposit());

        Runnable syncDeposit = this::syncDepositFromUi;
        depositCodeField.getDocument().addDocumentListener(SimpleDocListener.of(syncDeposit));
        depositGeneratorCombo.addActionListener(e -> syncDeposit.run());
        attachEditableComboListener(depositGeneratorCombo, syncDeposit);
        attachEditableComboListener(depositRadiusDistCombo, syncDeposit);
        attachEditableComboListener(depositYPosDistCombo, syncDeposit);
        attachEditableComboListener(depositThicknessDistCombo, syncDeposit);
        depositTriesSpinner.addChangeListener(e -> syncDeposit.run());
        depositOreMapCheck.addActionListener(e -> syncDeposit.run());
        depositHandbookField.getDocument().addDocumentListener(SimpleDocListener.of(syncDeposit));
        depositInblockCodeField.getDocument().addDocumentListener(SimpleDocListener.of(syncDeposit));
        depositInblockNameField.getDocument().addDocumentListener(SimpleDocListener.of(syncDeposit));
        depositPlaceblockField.getDocument().addDocumentListener(SimpleDocListener.of(syncDeposit));
        depositSurfaceBlockField.getDocument().addDocumentListener(SimpleDocListener.of(syncDeposit));
        depositSurfaceChanceSpinner.addChangeListener(e -> syncDeposit.run());
        depositRadiusDistCombo.addActionListener(e -> syncDeposit.run());
        depositRadiusAvgSpinner.addChangeListener(e -> syncDeposit.run());
        depositRadiusVarSpinner.addChangeListener(e -> syncDeposit.run());
        depositYPosDistCombo.addActionListener(e -> syncDeposit.run());
        depositYPosAvgSpinner.addChangeListener(e -> syncDeposit.run());
        depositYPosVarSpinner.addChangeListener(e -> syncDeposit.run());
        depositThicknessDistCombo.addActionListener(e -> syncDeposit.run());
        depositThicknessAvgSpinner.addChangeListener(e -> syncDeposit.run());
        depositThicknessVarSpinner.addChangeListener(e -> syncDeposit.run());

        return panel;
    }

    private void populateDepositUi() {
        loadingDeposit = true;
        try {
            refreshEntrySelector(depositEntryCombo, depositDoc);
            depositCodeField.setText(depositDoc.getCode());
            depositGeneratorCombo.setSelectedItem(depositDoc.getGenerator());
            setSpinnerValueClamped(depositTriesSpinner, depositDoc.getTriesPerChunk());
            depositOreMapCheck.setSelected(depositDoc.isWithOreMap());
            depositHandbookField.setText(depositDoc.getHandbookPageCode());

            depositInblockCodeField.setText(depositDoc.getInblockCode());
            depositInblockNameField.setText(depositDoc.getInblockName());
            depositPlaceblockField.setText(depositDoc.getPlaceblockCode());
            depositSurfaceBlockField.setText(depositDoc.getSurfaceBlockCode());
            setSpinnerValueClamped(depositSurfaceChanceSpinner, depositDoc.getSurfaceBlockChance());

            depositRadiusDistCombo.setSelectedItem(depositDoc.getRadiusDist());
            setSpinnerValueClamped(depositRadiusAvgSpinner, depositDoc.getRadiusAvg());
            setSpinnerValueClamped(depositRadiusVarSpinner, depositDoc.getRadiusVar());

            depositYPosDistCombo.setSelectedItem(depositDoc.getYPosRelDist());
            setSpinnerValueClamped(depositYPosAvgSpinner, depositDoc.getYPosRelAvg());
            setSpinnerValueClamped(depositYPosVarSpinner, depositDoc.getYPosRelVar());

            depositThicknessDistCombo.setSelectedItem(depositDoc.getThicknessDist());
            setSpinnerValueClamped(depositThicknessAvgSpinner, depositDoc.getThicknessAvg());
            setSpinnerValueClamped(depositThicknessVarSpinner, depositDoc.getThicknessVar());

            depositJsonArea.setText(depositDoc.toPrettyJson());
            depositJsonArea.setCaretPosition(0);
        } finally {
            loadingDeposit = false;
        }
    }

    private void syncDepositFromUi() {
        if (loadingDeposit) return;
        depositDoc.setCode(depositCodeField.getText().trim());
        depositDoc.setGenerator(comboText(depositGeneratorCombo, "disc-followsealevel"));
        depositDoc.setTriesPerChunk(((Number) depositTriesSpinner.getValue()).doubleValue());
        depositDoc.setWithOreMap(depositOreMapCheck.isSelected());
        depositDoc.setHandbookPageCode(depositHandbookField.getText().trim());

        depositDoc.setInblockCode(depositInblockCodeField.getText().trim());
        depositDoc.setInblockName(depositInblockNameField.getText().trim());
        depositDoc.setPlaceblockCode(depositPlaceblockField.getText().trim());
        depositDoc.setSurfaceBlockCode(depositSurfaceBlockField.getText().trim());
        depositDoc.setSurfaceBlockChance(((Number) depositSurfaceChanceSpinner.getValue()).doubleValue());

        depositDoc.setRadius(
                comboText(depositRadiusDistCombo, "gaussian"),
                ((Number) depositRadiusAvgSpinner.getValue()).doubleValue(),
                ((Number) depositRadiusVarSpinner.getValue()).doubleValue()
        );
        depositDoc.setYPosRel(
                comboText(depositYPosDistCombo, "uniform"),
                ((Number) depositYPosAvgSpinner.getValue()).doubleValue(),
                ((Number) depositYPosVarSpinner.getValue()).doubleValue()
        );
        depositDoc.setThickness(
                comboText(depositThicknessDistCombo, "uniform"),
                ((Number) depositThicknessAvgSpinner.getValue()).doubleValue(),
                ((Number) depositThicknessVarSpinner.getValue()).doubleValue()
        );

        loadingDeposit = true;
        try {
            refreshEntrySelector(depositEntryCombo, depositDoc);
        } finally {
            loadingDeposit = false;
        }
        depositJsonArea.setText(depositDoc.toPrettyJson());
    }

    private void applyDepositJsonFromEditor() {
        try {
            depositDoc.replaceFromJson(depositJsonArea.getText());
            populateDepositUi();
        } catch (Exception ex) {
            showError(I18n.pick("Ошибка разбора Deposit JSON: ", "Invalid Deposit JSON: ") + ex.getMessage());
        }
    }

    private void saveDeposit() {
        ModWorkspace ws = workspaceSupplier.get();
        if (ws == null) {
            showError(I18n.pick("Сначала откройте или создайте мод.", "Open or create a mod workspace first."));
            return;
        }
        syncDepositFromUi();

        String rawName = depositFileField.getText().trim();
        if (rawName.isEmpty()) {
            rawName = depositDoc.getCode().isBlank() ? "custom_deposit" : depositDoc.getCode();
            depositFileField.setText(rawName);
        }
        try {
            Path target = resolveJsonTarget(ws.getDepositsDir(), rawName);
            depositDoc.save(target);
            if (onWorkspaceChanged != null) {
                onWorkspaceChanged.run();
            }
            JOptionPane.showMessageDialog(
                    this,
                    I18n.pick("Жила сохранена:\n", "Deposit saved:\n") + target,
                    I18n.pick("Сохранено", "Saved"),
                    JOptionPane.INFORMATION_MESSAGE
            );
        } catch (Exception ex) {
            showError(I18n.pick("Ошибка сохранения жилы: ", "Failed to save deposit: ") + ex.getMessage());
        }
    }

    // =========================================================================
    // Sub-Tab 3: BlockPatches
    // =========================================================================

    private JPanel buildBlockPatchesPanel() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));

        // Top toolbar
        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        top.add(new JLabel(I18n.pick("Пресет:", "Preset:")));
        JButton flowersBtn = new JButton(I18n.pick("Дикие цветы", "Wild Flowers"));
        JButton berriesBtn = new JButton(I18n.pick("Ягодные кусты", "Berry Bushes"));
        top.add(flowersBtn);
        top.add(berriesBtn);

        top.add(Box.createHorizontalStrut(6));
        top.add(new JLabel(I18n.pick("Запись:", "Entry:")));
        patchEntryCombo.setPrototypeDisplayValue("#1 — Wild flower patch");
        top.add(patchEntryCombo);
        JButton addEntryBtn = new JButton("+");
        addEntryBtn.setToolTipText(I18n.pick("Добавить патч в массив", "Add patch entry"));
        JButton remEntryBtn = new JButton("-");
        remEntryBtn.setToolTipText(I18n.pick("Удалить выбранный патч", "Remove selected patch"));
        top.add(addEntryBtn);
        top.add(remEntryBtn);

        top.add(Box.createHorizontalStrut(6));
        top.add(new JLabel(I18n.pick("Файл:", "File:")));
        top.add(patchFileField);
        top.add(new JLabel(".json"));

        JButton saveBtn = new JButton(I18n.pick("Сохранить в worldgen/blockpatches/", "Save to worldgen/blockpatches/"));
        VsTheme.styleAccentButton(saveBtn);
        top.add(saveBtn);
        panel.add(top, BorderLayout.NORTH);

        // Main left form
        JPanel form = new JPanel();
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
        form.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 8));

        // Section 1: Placement & Quantity
        JPanel generalSec = new JPanel(new GridBagLayout());
        generalSec.setBorder(BorderFactory.createTitledBorder(I18n.pick("Размещение и количество", "Placement & Quantity")));
        patchPlacementCombo.setEditable(true);
        GridBagConstraints g = gbc();
        addFormRowSingle(generalSec, g, 0, "comment:", patchCommentField);
        addFormRow(generalSec, g, 1, "placement:", patchPlacementCombo, "chance:", patchChanceSpinner);
        addFormRow(generalSec, g, 2, "quantity.avg:", patchQtyAvgSpinner, "quantity.var:", patchQtyVarSpinner);
        form.add(generalSec);
        form.add(Box.createVerticalStrut(6));

        // Section 2: Climate Conditions
        JPanel climateSec = new JPanel(new GridBagLayout());
        climateSec.setBorder(BorderFactory.createTitledBorder(I18n.pick("Климатические условия", "Climate Conditions")));
        GridBagConstraints cg = gbc();
        addFormRow(climateSec, cg, 0, "minTemp (°C):", patchMinTempSpinner, "maxTemp (°C):", patchMaxTempSpinner);
        addFormRow(climateSec, cg, 1, "minRain (0..1):", patchMinRainSpinner, "maxRain (0..1):", patchMaxRainSpinner);
        addFormRow(climateSec, cg, 2, "minForest (0..1):", patchMinForestSpinner, "maxForest (0..1):", patchMaxForestSpinner);
        form.add(climateSec);
        form.add(Box.createVerticalStrut(6));

        // Section 3: blockCodes list
        JPanel codesSec = new JPanel(new BorderLayout(4, 4));
        codesSec.setBorder(BorderFactory.createTitledBorder(I18n.pick("Коды блоков (blockCodes)", "Block Codes (blockCodes)")));
        patchBlockCodesList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        JScrollPane listScroll = new JScrollPane(patchBlockCodesList);
        listScroll.setPreferredSize(new Dimension(380, 120));
        codesSec.add(listScroll, BorderLayout.CENTER);

        JPanel addCodeBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        patchAddBlockCodeField.setToolTipText(I18n.pick("Начните ввод для поиска блока (ваниль + моды)", "Type to search blocks (vanilla + mods)"));
        AssetAutoComplete.attach(patchAddBlockCodeField, false, this::notifyExternalAsset);
        JButton addCodeBtn = new JButton(I18n.pick("+ Добавить блок", "+ Add Block"));
        JButton remCodeBtn = new JButton(I18n.pick("- Удалить", "- Remove"));
        addCodeBar.add(patchAddBlockCodeField);
        addCodeBar.add(addCodeBtn);
        addCodeBar.add(remCodeBtn);
        codesSec.add(addCodeBar, BorderLayout.SOUTH);
        form.add(codesSec);

        blockPatchEditorPanel = new JScrollPane(form);
        JScrollPane formScroll = blockPatchEditorPanel;
        formScroll.getVerticalScrollBar().setUnitIncrement(16);
        formScroll.setBorder(BorderFactory.createEmptyBorder());

        JPanel jsonPanel = buildLiveJsonPanel(
                I18n.pick("BlockPatch JSON (живой)", "Live BlockPatch JSON"),
                patchJsonArea,
                this::applyPatchJsonFromEditor
        );

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, formScroll, jsonPanel);
        split.setResizeWeight(0.6);
        panel.add(split, BorderLayout.CENTER);

        // Wire listeners
        flowersBtn.addActionListener(e -> {
            patchDoc = WorldgenDocument.createFlowerPatch();
            patchFileField.setText("wildflower");
            populatePatchUi();
        });
        berriesBtn.addActionListener(e -> {
            patchDoc = WorldgenDocument.createBerryBushPatch();
            patchFileField.setText("berrybush");
            populatePatchUi();
        });
        patchEntryCombo.addActionListener(e -> {
            if (!loadingPatch) {
                int idx = patchEntryCombo.getSelectedIndex();
                if (idx >= 0) {
                    patchDoc.setSelectedIndex(idx);
                    populatePatchUi();
                }
            }
        });
        addEntryBtn.addActionListener(e -> {
            patchDoc.addEntry();
            populatePatchUi();
        });
        remEntryBtn.addActionListener(e -> {
            if (patchDoc.removeSelectedEntry()) {
                populatePatchUi();
            }
        });
        saveBtn.addActionListener(e -> saveBlockPatch());

        Runnable syncPatch = this::syncPatchFromUi;
        patchCommentField.getDocument().addDocumentListener(SimpleDocListener.of(syncPatch));
        patchPlacementCombo.addActionListener(e -> syncPatch.run());
        attachEditableComboListener(patchPlacementCombo, syncPatch);
        patchChanceSpinner.addChangeListener(e -> syncPatch.run());
        patchQtyAvgSpinner.addChangeListener(e -> syncPatch.run());
        patchQtyVarSpinner.addChangeListener(e -> syncPatch.run());
        patchMinTempSpinner.addChangeListener(e -> syncPatch.run());
        patchMaxTempSpinner.addChangeListener(e -> syncPatch.run());
        patchMinRainSpinner.addChangeListener(e -> syncPatch.run());
        patchMaxRainSpinner.addChangeListener(e -> syncPatch.run());
        patchMinForestSpinner.addChangeListener(e -> syncPatch.run());
        patchMaxForestSpinner.addChangeListener(e -> syncPatch.run());

        addCodeBtn.addActionListener(e -> {
            String code = patchAddBlockCodeField.getText().trim();
            if (!code.isEmpty()) {
                patchBlockCodesModel.addElement(code);
                patchAddBlockCodeField.setText("");
                syncPatchFromUi();
            }
        });
        remCodeBtn.addActionListener(e -> {
            int idx = patchBlockCodesList.getSelectedIndex();
            if (idx >= 0) {
                patchBlockCodesModel.remove(idx);
                syncPatchFromUi();
            }
        });

        return panel;
    }

    private void populatePatchUi() {
        loadingPatch = true;
        try {
            refreshEntrySelector(patchEntryCombo, patchDoc);
            patchCommentField.setText(patchDoc.getComment());
            patchPlacementCombo.setSelectedItem(patchDoc.getPlacement());
            setSpinnerValueClamped(patchChanceSpinner, patchDoc.getChance());
            setSpinnerValueClamped(patchQtyAvgSpinner, patchDoc.getQuantityAvg());
            setSpinnerValueClamped(patchQtyVarSpinner, patchDoc.getQuantityVar());
            setSpinnerValueClamped(patchMinTempSpinner, patchDoc.getMinTemp());
            setSpinnerValueClamped(patchMaxTempSpinner, patchDoc.getMaxTemp());
            setSpinnerValueClamped(patchMinRainSpinner, patchDoc.getMinRain());
            setSpinnerValueClamped(patchMaxRainSpinner, patchDoc.getMaxRain());
            setSpinnerValueClamped(patchMinForestSpinner, patchDoc.getMinForest());
            setSpinnerValueClamped(patchMaxForestSpinner, patchDoc.getMaxForest());

            patchBlockCodesModel.clear();
            for (String code : patchDoc.getBlockCodes()) {
                patchBlockCodesModel.addElement(code);
            }

            patchJsonArea.setText(patchDoc.toPrettyJson());
            patchJsonArea.setCaretPosition(0);
        } finally {
            loadingPatch = false;
        }
    }

    private void syncPatchFromUi() {
        if (loadingPatch) return;
        patchDoc.setComment(patchCommentField.getText().trim());
        patchDoc.setPlacement(comboText(patchPlacementCombo, "OnSurface"));
        patchDoc.setChance(((Number) patchChanceSpinner.getValue()).doubleValue());
        patchDoc.setQuantity(
                ((Number) patchQtyAvgSpinner.getValue()).doubleValue(),
                ((Number) patchQtyVarSpinner.getValue()).doubleValue()
        );
        patchDoc.setMinTemp(((Number) patchMinTempSpinner.getValue()).doubleValue());
        patchDoc.setMaxTemp(((Number) patchMaxTempSpinner.getValue()).doubleValue());
        patchDoc.setMinRain(((Number) patchMinRainSpinner.getValue()).doubleValue());
        patchDoc.setMaxRain(((Number) patchMaxRainSpinner.getValue()).doubleValue());
        patchDoc.setMinForest(((Number) patchMinForestSpinner.getValue()).doubleValue());
        patchDoc.setMaxForest(((Number) patchMaxForestSpinner.getValue()).doubleValue());

        List<String> codes = new ArrayList<>();
        for (int i = 0; i < patchBlockCodesModel.size(); i++) {
            String c = patchBlockCodesModel.get(i);
            if (c != null && !c.isBlank()) {
                codes.add(c.trim());
            }
        }
        patchDoc.setBlockCodes(codes);

        loadingPatch = true;
        try {
            refreshEntrySelector(patchEntryCombo, patchDoc);
        } finally {
            loadingPatch = false;
        }
        patchJsonArea.setText(patchDoc.toPrettyJson());
    }

    private void applyPatchJsonFromEditor() {
        try {
            patchDoc.replaceFromJson(patchJsonArea.getText());
            populatePatchUi();
        } catch (Exception ex) {
            showError(I18n.pick("Ошибка разбора BlockPatch JSON: ", "Invalid BlockPatch JSON: ") + ex.getMessage());
        }
    }

    private void saveBlockPatch() {
        ModWorkspace ws = workspaceSupplier.get();
        if (ws == null) {
            showError(I18n.pick("Сначала откройте или создайте мод.", "Open or create a mod workspace first."));
            return;
        }
        syncPatchFromUi();

        String rawName = patchFileField.getText().trim();
        if (rawName.isEmpty()) {
            rawName = "custom_patch";
            patchFileField.setText(rawName);
        }
        try {
            Path target = resolveJsonTarget(ws.getBlockPatchesDir(), rawName);
            patchDoc.save(target);
            if (onWorkspaceChanged != null) {
                onWorkspaceChanged.run();
            }
            JOptionPane.showMessageDialog(
                    this,
                    I18n.pick("Патч блоков сохранён:\n", "BlockPatch saved:\n") + target,
                    I18n.pick("Сохранено", "Saved"),
                    JOptionPane.INFORMATION_MESSAGE
            );
        } catch (Exception ex) {
            showError(I18n.pick("Ошибка сохранения патча: ", "Failed to save blockpatch: ") + ex.getMessage());
        }
    }

    // =========================================================================
    // Shared UI & Safe Spinner Helpers
    // =========================================================================

    private static JSpinner createDoubleSpinner(double initial, double min, double max, double step) {
        double safeInit = Math.max(min, Math.min(max, initial));
        JSpinner spinner = new JSpinner(new SpinnerNumberModel(safeInit, min, max, step));
        spinner.setPreferredSize(new Dimension(92, spinner.getPreferredSize().height));
        return spinner;
    }

    /**
     * Strictly clamps value into SpinnerNumberModel's [min, max] bounds before calling setValue,
     * preventing IllegalArgumentException on out-of-range vanilla/mod JSON numbers.
     */
    private static void setSpinnerValueClamped(JSpinner spinner, double rawValue) {
        double val = (Double.isNaN(rawValue) || Double.isInfinite(rawValue)) ? 0.0 : rawValue;
        SpinnerModel model = spinner.getModel();
        if (model instanceof SpinnerNumberModel numModel) {
            if (numModel.getMinimum() instanceof Number minNum) {
                val = Math.max(minNum.doubleValue(), val);
            }
            if (numModel.getMaximum() instanceof Number maxNum) {
                val = Math.min(maxNum.doubleValue(), val);
            }
        }
        spinner.setValue(val);
    }

    private static JTextArea createJsonArea() {
        JTextArea area = new JTextArea(18, 36);
        area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        area.setTabSize(2);
        return area;
    }

    private JPanel buildLiveJsonPanel(String title, JTextArea area, Runnable onApply) {
        JPanel p = new JPanel(new BorderLayout(4, 4));
        p.setBorder(BorderFactory.createTitledBorder(title));
        p.add(new JScrollPane(area), BorderLayout.CENTER);
        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 2));
        JButton applyBtn = new JButton(I18n.pick("Применить JSON к форме", "Apply JSON to Form"));
        applyBtn.addActionListener(e -> onApply.run());
        footer.add(applyBtn);
        p.add(footer, BorderLayout.SOUTH);
        return p;
    }

    private static void refreshEntrySelector(JComboBox<String> combo, WorldgenDocument doc) {
        int count = doc.getEntryCount();
        int selected = doc.getSelectedIndex();
        combo.removeAllItems();
        for (int i = 0; i < count; i++) {
            combo.addItem(doc.getEntryLabel(i));
        }
        if (selected >= 0 && selected < combo.getItemCount()) {
            combo.setSelectedIndex(selected);
        }
    }

    private static GridBagConstraints gbc() {
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(3, 5, 3, 5);
        g.fill = GridBagConstraints.HORIZONTAL;
        g.anchor = GridBagConstraints.WEST;
        return g;
    }

    private static void addFormRow(
            JPanel parent,
            GridBagConstraints g,
            int row,
            String label1,
            JComponent comp1,
            String label2,
            JComponent comp2
    ) {
        g.gridy = row;
        g.gridwidth = 1;

        g.gridx = 0;
        g.weightx = 0.0;
        parent.add(new JLabel(label1), g);

        g.gridx = 1;
        g.weightx = 0.5;
        parent.add(comp1, g);

        g.gridx = 2;
        g.weightx = 0.0;
        parent.add(new JLabel(label2), g);

        g.gridx = 3;
        g.weightx = 0.5;
        parent.add(comp2, g);
    }

    private static void addFormRowSingle(
            JPanel parent,
            GridBagConstraints g,
            int row,
            String label,
            JComponent comp
    ) {
        g.gridy = row;
        g.gridx = 0;
        g.gridwidth = 1;
        g.weightx = 0.0;
        parent.add(new JLabel(label), g);

        g.gridx = 1;
        g.gridwidth = 3;
        g.weightx = 1.0;
        parent.add(comp, g);
        g.gridwidth = 1;
    }

    private static void addNatFloatRow(
            JPanel parent,
            GridBagConstraints g,
            int row,
            String label,
            JComboBox<String> distCombo,
            JSpinner avgSpinner,
            JSpinner varSpinner
    ) {
        g.gridy = row;
        g.gridwidth = 1;

        g.gridx = 0;
        g.weightx = 0.0;
        parent.add(new JLabel(label), g);

        g.gridx = 1;
        g.weightx = 0.4;
        parent.add(distCombo, g);

        g.gridx = 2;
        g.weightx = 0.0;
        parent.add(new JLabel("avg:"), g);

        g.gridx = 3;
        g.weightx = 0.3;
        parent.add(avgSpinner, g);

        g.gridx = 4;
        g.weightx = 0.0;
        parent.add(new JLabel("var:"), g);

        g.gridx = 5;
        g.weightx = 0.3;
        parent.add(varSpinner, g);
    }

    private static String comboText(JComboBox<String> combo, String fallback) {
        Object val = combo.isEditable() ? combo.getEditor().getItem() : combo.getSelectedItem();
        if (val == null) return fallback;
        String s = val.toString().trim();
        return s.isEmpty() ? fallback : s;
    }

    private static void stopEditing(JTable table) {
        if (table.isEditing() && table.getCellEditor() != null) {
            table.getCellEditor().stopCellEditing();
        }
    }

    private static String cellString(DefaultTableModel model, int row, int col) {
        Object v = model.getValueAt(row, col);
        return v == null ? "" : v.toString().trim();
    }

    private static double cellDouble(DefaultTableModel model, int row, int col, double fallback) {
        Object v = model.getValueAt(row, col);
        if (v instanceof Number n) return n.doubleValue();
        if (v == null) return fallback;
        try {
            return Double.parseDouble(v.toString().trim().replace(',', '.'));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private void notifyExternalAsset(ModAssetCatalog.CatalogEntry entry) {
        if (onExternalAssetPicked != null && entry != null) {
            onExternalAssetPicked.accept(entry);
        }
    }

    private String extractRelativeStem(Path file, java.util.function.Function<ModWorkspace, Path> dirFn) {
        ModWorkspace ws = workspaceSupplier.get();
        String rel;
        if (ws != null) {
            Path base = dirFn.apply(ws).toAbsolutePath().normalize();
            Path norm = file.toAbsolutePath().normalize();
            if (norm.startsWith(base)) {
                rel = base.relativize(norm).toString().replace('\\', '/');
            } else {
                rel = norm.getFileName().toString();
            }
        } else {
            rel = file.getFileName().toString();
        }
        if (rel.toLowerCase().endsWith(".json")) {
            rel = rel.substring(0, rel.length() - 5);
        }
        return rel;
    }

    private static Path resolveJsonTarget(Path baseDir, String rawName) {
        String clean = rawName.trim().replace('\\', '/');
        while (clean.startsWith("/")) {
            clean = clean.substring(1);
        }
        if (clean.endsWith(".json")) {
            clean = clean.substring(0, clean.length() - 5);
        }
        if (clean.isEmpty() || clean.contains("..")) {
            throw new IllegalArgumentException(I18n.pick("Некорректное имя файла: ", "Invalid file name: ") + rawName);
        }
        Path normBase = baseDir.toAbsolutePath().normalize();
        Path target = normBase.resolve(clean + ".json").normalize();
        if (!target.startsWith(normBase)) {
            throw new IllegalArgumentException(I18n.pick("Некорректный путь файла: ", "Invalid file path: ") + rawName);
        }
        return target;
    }

    private void showError(String message) {
        JOptionPane.showMessageDialog(
                this,
                message,
                I18n.pick("Ошибка", "Error"),
                JOptionPane.ERROR_MESSAGE
        );
    }
}
