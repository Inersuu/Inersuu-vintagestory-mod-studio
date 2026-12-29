package at.vintagestory.modelcreator.modstudio.gui;

import at.vintagestory.modelcreator.modstudio.I18n;
import at.vintagestory.modelcreator.modstudio.blocks.BlockDocument;
import at.vintagestory.modelcreator.modstudio.blocks.BlockPresets;
import at.vintagestory.modelcreator.modstudio.catalog.ModAssetCatalog;
import at.vintagestory.modelcreator.modstudio.json.VsJson;
import at.vintagestory.modelcreator.modstudio.project.ModWorkspace;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Full-featured Vintage Story 1.22 Block Editor tab (blocktypes/*.json) with
 * presets, core properties, shape/textures, drops with live autocomplete,
 * sounds, creative tabs, raw behaviors/variantgroups JSON, and live JSON preview.
 */
public class BlockEditorTab extends JPanel {

    private static final String[] COMMON_CLASSES = {
            "Block", "BlockContainer", "BlockCrop", "BlockPlant", "BlockFence",
            "BlockStairs", "BlockSlab", "BlockDoor", "BlockTorch", "BlockLantern",
            "BlockOre", "BlockLog", "BlockLeaves", "BlockGlass", "BlockWater",
            "BlockFirepit", "BlockAnvil", "BlockForge", "BlockChisel", "BlockWorkbench"
    };

    private static final String[] COMMON_DRAWTYPES = {
            "Cube", "Json", "Empty", "Cross", "Liquid", "TopSoil", "SurfaceLayer",
            "CrossAndSnowlayer", "JSONAndSnowLayer", "JSONAndWater", "CubeAndSnowlayer"
    };

    private static final String[] COMMON_MATERIALS = {
            "Stone", "Wood", "Soil", "Metal", "Ceramic", "Glass", "Plant",
            "Cloth", "Sand", "Gravel", "Snow", "Ice", "Leaves", "Ore", "Other"
    };

    private static final String[] CREATIVE_TABS = {
            "general", "construction", "decorative", "terrain", "flora", "mechanics", "items", "resources"
    };

    private static final double MIN_RESISTANCE = 0.0;
    private static final double MAX_RESISTANCE = 10000.0;
    private static final int MIN_LIGHT_ABS = 0;
    private static final int MAX_LIGHT_ABS = 32;
    private static final int MIN_MINING_TIER = 0;
    private static final int MAX_MINING_TIER = 6;
    private static final int MIN_HSV_H = 0;
    private static final int MAX_HSV_H = 63;
    private static final int MIN_HSV_S = 0;
    private static final int MAX_HSV_S = 7;
    private static final int MIN_HSV_V = 0;
    private static final int MAX_HSV_V = 31;
    private static final double MIN_DROP_QTY = 0.0;
    private static final double MAX_DROP_QTY = 999.0;

    private final Supplier<ModWorkspace> workspaceSupplier;
    private final Runnable onWorkspaceChanged;
    private Consumer<ModAssetCatalog.CatalogEntry> onExternalAssetPicked;

    private BlockDocument currentBlock;
    private final Set<String> extraCreativeTabs = new LinkedHashSet<>();
    private boolean loading = false;

    // Top bar
    private final JComboBox<BlockPresets.PresetType> presetCombo = new JComboBox<>(BlockPresets.PresetType.values());
    private final JLabel fileStatusLabel = new JLabel();

    // Core properties
    private final JTextField codeField = new JTextField(20);
    private final JComboBox<String> classCombo = new JComboBox<>(COMMON_CLASSES);
    private final JComboBox<String> drawtypeCombo = new JComboBox<>(COMMON_DRAWTYPES);
    private final JComboBox<String> materialCombo = new JComboBox<>(COMMON_MATERIALS);
    private final JSpinner resistanceSpinner = new JSpinner(new SpinnerNumberModel(2.0, MIN_RESISTANCE, MAX_RESISTANCE, 0.5));
    private final JSpinner lightAbsorptionSpinner = new JSpinner(new SpinnerNumberModel(32, MIN_LIGHT_ABS, MAX_LIGHT_ABS, 1));
    private final JSpinner miningTierSpinner = new JSpinner(new SpinnerNumberModel(0, MIN_MINING_TIER, MAX_MINING_TIER, 1));
    private final JCheckBox lightHsvCheck = new JCheckBox(I18n.pick("Излучать свет (lightHsv)", "Emit Light (lightHsv)"));
    private final JSpinner lightHSpinner = new JSpinner(new SpinnerNumberModel(7, MIN_HSV_H, MAX_HSV_H, 1));
    private final JSpinner lightSSpinner = new JSpinner(new SpinnerNumberModel(3, MIN_HSV_S, MAX_HSV_S, 1));
    private final JSpinner lightVSpinner = new JSpinner(new SpinnerNumberModel(18, MIN_HSV_V, MAX_HSV_V, 1));

    // Shape & Textures
    private final JComboBox<String> shapeCombo = new JComboBox<>();
    private final DefaultTableModel texturesModel = new DefaultTableModel(
            new Object[]{I18n.pick("Грань / ключ", "Face / Key"), I18n.pick("Путь текстуры (base)", "Texture Path (base)")}, 0
    );
    private final JTable texturesTable = new JTable(texturesModel);

    // Drops
    private final JComboBox<String> dropTypeCombo = new JComboBox<>(new String[]{"item", "block"});
    private final JTextField dropCodeField = new JTextField(18);
    private final JSpinner dropAvgSpinner = new JSpinner(new SpinnerNumberModel(1.0, MIN_DROP_QTY, MAX_DROP_QTY, 0.5));
    private final JSpinner dropVarSpinner = new JSpinner(new SpinnerNumberModel(0.0, MIN_DROP_QTY, MAX_DROP_QTY, 0.5));
    private final DefaultTableModel dropsModel = new DefaultTableModel(
            new Object[]{
                    I18n.pick("Тип", "Type"),
                    I18n.pick("Код (code)", "Code"),
                    "avg",
                    "var"
            }, 0
    );
    private final JTable dropsTable = new JTable(dropsModel);

    // Sounds
    private final JTextField soundPlaceField = new JTextField(16);
    private final JTextField soundWalkField = new JTextField(16);
    private final JTextField soundBreakField = new JTextField(16);
    private final JTextField soundHitField = new JTextField(16);

    // Creative inventory
    private final Map<String, JCheckBox> creativeTabBoxes = new LinkedHashMap<>();

    // Raw JSON sections
    private final JTextArea behaviorsArea = new JTextArea(4, 28);
    private final JLabel behaviorsStatusLabel = new JLabel(" ");
    private final JTextArea variantGroupsArea = new JTextArea(4, 28);
    private final JLabel variantGroupsStatusLabel = new JLabel(" ");

    // Live JSON preview (right side)
    private final JTextArea liveJsonArea = new JTextArea(24, 38);

    // Spotlight tutorial targets
    private final JPanel presetBarPanel;
    private JPanel corePropertiesPanel;
    private JPanel visualsAndDropsPanel;
    private final JPanel jsonPreviewPanel;

    public BlockEditorTab(Supplier<ModWorkspace> workspaceSupplier, Runnable onWorkspaceChanged) {
        this.workspaceSupplier = workspaceSupplier;
        this.onWorkspaceChanged = onWorkspaceChanged;

        ModWorkspace initialWs = workspaceSupplier != null ? workspaceSupplier.get() : null;
        String initialModId = initialWs != null ? initialWs.getModId() : "mymod";
        this.currentBlock = BlockPresets.create(BlockPresets.PresetType.SOLID_STONE, "customblock", initialModId);

        setLayout(new BorderLayout(8, 8));
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        setBackground(VsTheme.BG_WINDOW);

        presetBarPanel = buildTopBar();
        add(presetBarPanel, BorderLayout.NORTH);

        JScrollPane leftScroll = new JScrollPane(buildFormPanel());
        leftScroll.setBorder(BorderFactory.createEmptyBorder());
        leftScroll.getVerticalScrollBar().setUnitIncrement(16);
        leftScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_AS_NEEDED);

        jsonPreviewPanel = buildLiveJsonPanel();

        JSplitPane splitPane = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, leftScroll, jsonPreviewPanel);
        splitPane.setResizeWeight(0.60);
        splitPane.setDividerLocation(640);
        add(splitPane, BorderLayout.CENTER);

        wireListeners();
        loadUiFromBlock();
    }

    private JPanel buildTopBar() {
        JPanel top = new JPanel(new BorderLayout(8, 0));
        top.setBackground(VsTheme.BG_PANEL);
        top.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(VsTheme.BORDER),
                BorderFactory.createEmptyBorder(6, 8, 6, 8)
        ));

        JPanel leftControls = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        leftControls.setOpaque(false);
        leftControls.add(new JLabel(I18n.pick("Пресет:", "Preset:")));
        leftControls.add(presetCombo);

        JButton newBtn = new JButton(I18n.pick("+ Новый блок", "+ New Block"));
        newBtn.addActionListener(e -> createNewFromPreset());
        leftControls.add(newBtn);

        JButton saveBtn = new JButton(I18n.pick("Сохранить блок", "Save Block"));
        VsTheme.styleAccentButton(saveBtn);
        saveBtn.addActionListener(e -> saveCurrentBlock());
        leftControls.add(saveBtn);

        fileStatusLabel.setForeground(VsTheme.TEXT_MUTED);
        fileStatusLabel.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));

        top.add(leftControls, BorderLayout.WEST);
        top.add(fileStatusLabel, BorderLayout.EAST);
        return top;
    }

    private JPanel buildFormPanel() {
        JPanel container = new JPanel();
        container.setLayout(new BoxLayout(container, BoxLayout.Y_AXIS));
        container.setBackground(VsTheme.BG_WINDOW);
        container.setBorder(BorderFactory.createEmptyBorder(2, 2, 12, 8));

        corePropertiesPanel = buildCorePanel();
        container.add(corePropertiesPanel);
        container.add(Box.createVerticalStrut(8));

        visualsAndDropsPanel = new JPanel();
        visualsAndDropsPanel.setLayout(new BoxLayout(visualsAndDropsPanel, BoxLayout.Y_AXIS));
        visualsAndDropsPanel.setOpaque(false);
        visualsAndDropsPanel.setAlignmentX(Component.LEFT_ALIGNMENT);
        visualsAndDropsPanel.add(buildShapeTexturesPanel());
        visualsAndDropsPanel.add(Box.createVerticalStrut(8));
        visualsAndDropsPanel.add(buildDropsPanel());
        visualsAndDropsPanel.add(Box.createVerticalStrut(8));
        visualsAndDropsPanel.add(buildSoundsPanel());
        container.add(visualsAndDropsPanel);
        container.add(Box.createVerticalStrut(8));
        container.add(buildCreativePanel());
        container.add(Box.createVerticalStrut(8));
        container.add(buildRawJsonSectionsPanel());
        container.add(Box.createVerticalGlue());

        return container;
    }

    private JPanel buildCorePanel() {
        classCombo.setEditable(true);
        drawtypeCombo.setEditable(true);
        materialCombo.setEditable(true);

        JPanel panel = new JPanel(new GridBagLayout());
        panel.setBorder(BorderFactory.createTitledBorder(I18n.pick("Основные свойства блока", "Core Block Properties")));
        panel.setAlignmentX(Component.LEFT_ALIGNMENT);

        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(4, 4, 4, 4);
        g.fill = GridBagConstraints.HORIZONTAL;
        g.anchor = GridBagConstraints.WEST;

        addRow(panel, g, 0, I18n.pick("Код блока (code):", "Block Code:"), codeField);
        addRow(panel, g, 1, I18n.pick("Класс (class):", "Block Class:"), classCombo);
        addRow(panel, g, 2, I18n.pick("Тип отрисовки (drawtype):", "Drawtype:"), drawtypeCombo);
        addRow(panel, g, 3, I18n.pick("Материал (blockmaterial):", "Block Material:"), materialCombo);
        addRow(panel, g, 4, I18n.pick("Прочность (resistance):", "Resistance:"), resistanceSpinner);
        addRow(panel, g, 5, I18n.pick("Поглощение света (0..32):", "Light Absorption (0..32):"), lightAbsorptionSpinner);
        addRow(panel, g, 6, I18n.pick("Мин. уровень кирки (0..6):", "Required Mining Tier (0..6):"), miningTierSpinner);

        JPanel hsvRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        hsvRow.setOpaque(false);
        hsvRow.add(lightHsvCheck);
        hsvRow.add(new JLabel("H (0..63):"));
        hsvRow.add(lightHSpinner);
        hsvRow.add(new JLabel("S (0..7):"));
        hsvRow.add(lightSSpinner);
        hsvRow.add(new JLabel("V (0..31):"));
        hsvRow.add(lightVSpinner);

        g.gridx = 0;
        g.gridy = 7;
        g.gridwidth = 2;
        g.weightx = 1.0;
        panel.add(hsvRow, g);

        return panel;
    }

    private JPanel buildShapeTexturesPanel() {
        shapeCombo.setEditable(true);

        JPanel panel = new JPanel(new BorderLayout(6, 6));
        panel.setBorder(BorderFactory.createTitledBorder(I18n.pick("Форма (shape) и текстуры (textures)", "Shape & Textures")));
        panel.setAlignmentX(Component.LEFT_ALIGNMENT);

        JPanel shapeRow = new JPanel(new BorderLayout(6, 0));
        shapeRow.setOpaque(false);
        shapeRow.add(new JLabel("shape.base:"), BorderLayout.WEST);
        shapeRow.add(shapeCombo, BorderLayout.CENTER);
        JButton refreshShapesBtn = new JButton(I18n.pick("Обновить", "Refresh"));
        refreshShapesBtn.addActionListener(e -> refreshWorkspaceShapeChoices());
        shapeRow.add(refreshShapesBtn, BorderLayout.EAST);
        panel.add(shapeRow, BorderLayout.NORTH);

        texturesTable.setRowHeight(24);
        JScrollPane texScroll = new JScrollPane(texturesTable);
        texScroll.setPreferredSize(new Dimension(420, 125));
        panel.add(texScroll, BorderLayout.CENTER);

        JPanel texBtns = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        texBtns.setOpaque(false);
        JButton addTexBtn = new JButton(I18n.pick("+ Текстура", "+ Add Row"));
        JButton pickPngBtn = new JButton(I18n.pick("Выбрать PNG из мода...", "Pick Mod PNG..."));
        JButton removeTexBtn = new JButton(I18n.pick("Удалить", "Remove"));

        addTexBtn.addActionListener(e -> {
            String nextFace = texturesModel.getRowCount() == 0 ? "all" : "sides";
            String code = codeField.getText().trim();
            texturesModel.addRow(new Object[]{nextFace, "block/" + (code.isBlank() ? "texture" : code)});
            syncFromFormToBlock();
        });
        pickPngBtn.addActionListener(e -> pickTextureFromWorkspace());
        removeTexBtn.addActionListener(e -> {
            stopTableEdits();
            int row = texturesTable.getSelectedRow();
            if (row >= 0) {
                texturesModel.removeRow(row);
                syncFromFormToBlock();
            }
        });

        texBtns.add(addTexBtn);
        texBtns.add(pickPngBtn);
        texBtns.add(removeTexBtn);
        panel.add(texBtns, BorderLayout.SOUTH);

        return panel;
    }

    private JPanel buildDropsPanel() {
        JPanel panel = new JPanel(new BorderLayout(6, 6));
        panel.setBorder(BorderFactory.createTitledBorder(I18n.pick("Выпадение при разрушении (drops)", "Block Drops")));
        panel.setAlignmentX(Component.LEFT_ALIGNMENT);

        dropCodeField.setToolTipText(I18n.pick(
                "Начните ввод для автодополнения предметов и блоков (ваниль + моды)",
                "Type to autocomplete vanilla and mod items/blocks"
        ));
        AssetAutoComplete.attach(dropCodeField, true, entry -> {
            dropTypeCombo.setSelectedItem(entry.type());
            if (onExternalAssetPicked != null) {
                onExternalAssetPicked.accept(entry);
            }
        });

        JPanel addRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        addRow.setOpaque(false);
        addRow.add(dropTypeCombo);
        addRow.add(dropCodeField);
        addRow.add(new JLabel("avg:"));
        addRow.add(dropAvgSpinner);
        addRow.add(new JLabel("var:"));
        addRow.add(dropVarSpinner);

        JButton addDropBtn = new JButton(I18n.pick("+ Добавить", "+ Add"));
        addDropBtn.addActionListener(e -> addDropFromInputs());
        addRow.add(addDropBtn);
        panel.add(addRow, BorderLayout.NORTH);

        dropsTable.setRowHeight(24);
        JScrollPane dropsScroll = new JScrollPane(dropsTable);
        dropsScroll.setPreferredSize(new Dimension(420, 110));
        panel.add(dropsScroll, BorderLayout.CENTER);

        JPanel dropBtns = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        dropBtns.setOpaque(false);
        JButton removeDropBtn = new JButton(I18n.pick("Удалить выбранный дроп", "Remove Selected Drop"));
        removeDropBtn.addActionListener(e -> {
            stopTableEdits();
            int row = dropsTable.getSelectedRow();
            if (row >= 0) {
                dropsModel.removeRow(row);
                syncFromFormToBlock();
            }
        });
        dropBtns.add(removeDropBtn);
        panel.add(dropBtns, BorderLayout.SOUTH);

        return panel;
    }

    private JPanel buildSoundsPanel() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setBorder(BorderFactory.createTitledBorder(I18n.pick("Звуки (sounds)", "Sounds")));
        panel.setAlignmentX(Component.LEFT_ALIGNMENT);

        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(4, 4, 4, 4);
        g.fill = GridBagConstraints.HORIZONTAL;
        g.anchor = GridBagConstraints.WEST;

        addRow(panel, g, 0, I18n.pick("Установка (place):", "Place:"), soundPlaceField);
        addRow(panel, g, 1, I18n.pick("Ходьба (walk):", "Walk:"), soundWalkField);
        addRow(panel, g, 2, I18n.pick("Разрушение (break):", "Break:"), soundBreakField);
        addRow(panel, g, 3, I18n.pick("Удар (hit):", "Hit:"), soundHitField);

        return panel;
    }

    private JPanel buildCreativePanel() {
        JPanel panel = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        panel.setBorder(BorderFactory.createTitledBorder(I18n.pick("Вкладки креатива (creativeinventory)", "Creative Inventory Tabs")));
        panel.setAlignmentX(Component.LEFT_ALIGNMENT);

        for (String tab : CREATIVE_TABS) {
            JCheckBox cb = new JCheckBox(tab);
            cb.addActionListener(e -> syncFromFormToBlock());
            creativeTabBoxes.put(tab, cb);
            panel.add(cb);
        }
        return panel;
    }

    private JPanel buildRawJsonSectionsPanel() {
        JPanel wrapper = new JPanel(new GridLayout(2, 1, 6, 8));
        wrapper.setOpaque(false);
        wrapper.setAlignmentX(Component.LEFT_ALIGNMENT);

        Font mono = new Font(Font.MONOSPACED, Font.PLAIN, 12);

        behaviorsArea.setFont(mono);
        behaviorsArea.setBackground(VsTheme.BG_INPUT);
        behaviorsArea.setForeground(VsTheme.TEXT_PRIMARY);
        behaviorsStatusLabel.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
        behaviorsStatusLabel.setForeground(VsTheme.TEXT_MUTED);

        JPanel behPanel = new JPanel(new BorderLayout(4, 4));
        behPanel.setBorder(BorderFactory.createTitledBorder(I18n.pick("Поведения (behaviors JSON array)", "Behaviors (JSON array)")));
        JScrollPane behScroll = new JScrollPane(behaviorsArea);
        behScroll.setPreferredSize(new Dimension(420, 95));
        behPanel.add(behScroll, BorderLayout.CENTER);
        behPanel.add(behaviorsStatusLabel, BorderLayout.SOUTH);

        variantGroupsArea.setFont(mono);
        variantGroupsArea.setBackground(VsTheme.BG_INPUT);
        variantGroupsArea.setForeground(VsTheme.TEXT_PRIMARY);
        variantGroupsStatusLabel.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
        variantGroupsStatusLabel.setForeground(VsTheme.TEXT_MUTED);

        JPanel vgPanel = new JPanel(new BorderLayout(4, 4));
        vgPanel.setBorder(BorderFactory.createTitledBorder(I18n.pick("Группы вариантов (variantgroups JSON array)", "Variant Groups (JSON array)")));
        JScrollPane vgScroll = new JScrollPane(variantGroupsArea);
        vgScroll.setPreferredSize(new Dimension(420, 95));
        vgPanel.add(vgScroll, BorderLayout.CENTER);
        vgPanel.add(variantGroupsStatusLabel, BorderLayout.SOUTH);

        wrapper.add(behPanel);
        wrapper.add(vgPanel);
        return wrapper;
    }

    private JPanel buildLiveJsonPanel() {
        JPanel panel = new JPanel(new BorderLayout(6, 6));
        panel.setBorder(BorderFactory.createTitledBorder(I18n.pick("Живой JSON (blocktype)", "Live JSON (blocktype)")));
        panel.setBackground(VsTheme.BG_WINDOW);

        liveJsonArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        liveJsonArea.setBackground(VsTheme.BG_INPUT);
        liveJsonArea.setForeground(VsTheme.TEXT_PRIMARY);
        liveJsonArea.setCaretColor(VsTheme.ACCENT_BRIGHT);

        JScrollPane scroll = new JScrollPane(liveJsonArea);
        panel.add(scroll, BorderLayout.CENTER);

        JPanel btnBar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 2));
        btnBar.setOpaque(false);

        JButton formatBtn = new JButton(I18n.pick("Форматировать", "Format"));
        formatBtn.addActionListener(e -> formatLiveJson());

        JButton applyBtn = new JButton(I18n.pick("Применить JSON", "Apply JSON"));
        VsTheme.styleAccentButton(applyBtn);
        applyBtn.addActionListener(e -> applyLiveJsonToBlock());

        btnBar.add(formatBtn);
        btnBar.add(applyBtn);
        panel.add(btnBar, BorderLayout.SOUTH);

        return panel;
    }

    private void wireListeners() {
        SimpleDocListener syncDoc = SimpleDocListener.of(this::syncFromFormToBlock);

        codeField.getDocument().addDocumentListener(syncDoc);
        attachEditableComboListener(classCombo, syncDoc);
        attachEditableComboListener(drawtypeCombo, syncDoc);
        attachEditableComboListener(materialCombo, syncDoc);
        attachEditableComboListener(shapeCombo, syncDoc);

        resistanceSpinner.addChangeListener(e -> syncFromFormToBlock());
        lightAbsorptionSpinner.addChangeListener(e -> syncFromFormToBlock());
        miningTierSpinner.addChangeListener(e -> syncFromFormToBlock());

        lightHsvCheck.addActionListener(e -> {
            updateLightHsvEnabled();
            syncFromFormToBlock();
        });
        lightHSpinner.addChangeListener(e -> syncFromFormToBlock());
        lightSSpinner.addChangeListener(e -> syncFromFormToBlock());
        lightVSpinner.addChangeListener(e -> syncFromFormToBlock());

        texturesModel.addTableModelListener(e -> syncFromFormToBlock());
        dropsModel.addTableModelListener(e -> syncFromFormToBlock());

        soundPlaceField.getDocument().addDocumentListener(syncDoc);
        soundWalkField.getDocument().addDocumentListener(syncDoc);
        soundBreakField.getDocument().addDocumentListener(syncDoc);
        soundHitField.getDocument().addDocumentListener(syncDoc);

        behaviorsArea.getDocument().addDocumentListener(SimpleDocListener.of(this::syncBehaviorsFromTextArea));
        variantGroupsArea.getDocument().addDocumentListener(SimpleDocListener.of(this::syncVariantGroupsFromTextArea));
    }

    private void attachEditableComboListener(JComboBox<String> combo, SimpleDocListener docListener) {
        combo.addActionListener(e -> syncFromFormToBlock());
        Component editorComp = combo.getEditor().getEditorComponent();
        if (editorComp instanceof JTextField tf) {
            tf.getDocument().addDocumentListener(docListener);
        }
    }

    // ===== Public API =====

    public void openBlockFile(Path path) {
        if (path == null) {
            return;
        }
        try {
            this.currentBlock = BlockDocument.load(path);
            loadUiFromBlock();
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(
                    this,
                    I18n.pick("Не удалось открыть файл блока: ", "Failed to open block file: ") + ex.getMessage(),
                    I18n.pick("Ошибка", "Error"),
                    JOptionPane.ERROR_MESSAGE
            );
        }
    }

    public void createNewFromPreset() {
        JTextField newCodeField = new JTextField("customblock", 20);
        JComboBox<BlockPresets.PresetType> dialogPresetBox = new JComboBox<>(BlockPresets.PresetType.values());
        dialogPresetBox.setSelectedItem(presetCombo.getSelectedItem());
        JTextField subFolderField = new JTextField("", 20);

        JPanel form = new JPanel(new GridBagLayout());
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(4, 4, 4, 4);
        g.fill = GridBagConstraints.HORIZONTAL;
        g.anchor = GridBagConstraints.WEST;

        addRow(form, g, 0, I18n.pick("Код блока (code):", "Block Code:"), newCodeField);
        addRow(form, g, 1, I18n.pick("Шаблон (пресет):", "Preset Template:"), dialogPresetBox);
        addRow(form, g, 2, I18n.pick("Подпапка в blocktypes (опц.):", "Subfolder in blocktypes (opt.):"), subFolderField);

        int res = JOptionPane.showConfirmDialog(
                this,
                form,
                I18n.pick("Создать новый блок", "Create New Block"),
                JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.PLAIN_MESSAGE
        );
        if (res != JOptionPane.OK_OPTION) {
            return;
        }

        String code = newCodeField.getText().trim().toLowerCase().replaceAll("[^a-z0-9_-]", "");
        if (code.isBlank()) {
            JOptionPane.showMessageDialog(
                    this,
                    I18n.pick("Код блока не может быть пустым.", "Block code cannot be empty."),
                    I18n.pick("Ошибка", "Error"),
                    JOptionPane.WARNING_MESSAGE
            );
            return;
        }

        BlockPresets.PresetType chosenPreset = (BlockPresets.PresetType) dialogPresetBox.getSelectedItem();
        if (chosenPreset == null) {
            chosenPreset = BlockPresets.PresetType.SOLID_STONE;
        }
        presetCombo.setSelectedItem(chosenPreset);

        ModWorkspace ws = workspaceSupplier != null ? workspaceSupplier.get() : null;
        String modId = ws != null ? ws.getModId() : "mymod";
        BlockDocument doc = BlockPresets.create(chosenPreset, code, modId);

        if (ws != null) {
            Path targetDir = ws.getBlockTypesDir();
            String sub = subFolderField.getText().trim().replace('\\', '/');
            if (!sub.isBlank()) {
                targetDir = targetDir.resolve(sub);
            }
            Path targetFile = targetDir.resolve(code + ".json");
            try {
                doc.save(targetFile);
                if (onWorkspaceChanged != null) {
                    onWorkspaceChanged.run();
                }
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(
                        this,
                        I18n.pick("Не удалось сохранить новый блок: ", "Failed to save new block: ") + ex.getMessage(),
                        I18n.pick("Ошибка", "Error"),
                        JOptionPane.ERROR_MESSAGE
                );
                return;
            }
        }

        this.currentBlock = doc;
        loadUiFromBlock();
    }

    public void setOnExternalAssetPicked(Consumer<ModAssetCatalog.CatalogEntry> listener) {
        this.onExternalAssetPicked = listener;
    }

    public BlockDocument getCurrentBlock() {
        return currentBlock;
    }

    public JComponent getPresetBarComponent() {
        return presetBarPanel;
    }

    public JComponent getCorePropertiesComponent() {
        return corePropertiesPanel;
    }

    public JComponent getVisualsAndDropsComponent() {
        return visualsAndDropsPanel;
    }

    public JComponent getJsonPreviewComponent() {
        return jsonPreviewPanel;
    }

    // ===== Data Sync =====

    private void refreshWorkspaceShapeChoices() {
        ModWorkspace ws = workspaceSupplier != null ? workspaceSupplier.get() : null;
        String currentText = getComboText(shapeCombo);
        boolean prevLoading = loading;
        loading = true;
        try {
            shapeCombo.removeAllItems();
            if (ws != null) {
                for (Path p : ws.listShapes()) {
                    shapeCombo.addItem(ws.toAssetPath(p, ws.getShapesDir(), ".json"));
                }
            }
            shapeCombo.setSelectedItem(currentText);
        } finally {
            loading = prevLoading;
        }
    }

    private void loadUiFromBlock() {
        if (currentBlock == null) {
            return;
        }
        refreshWorkspaceShapeChoices();
        loading = true;
        try {
            codeField.setText(currentBlock.getCode());
            classCombo.setSelectedItem(currentBlock.getBlockClass());
            drawtypeCombo.setSelectedItem(currentBlock.getDrawtype());
            materialCombo.setSelectedItem(currentBlock.getBlockMaterial());

            resistanceSpinner.setValue(clampDouble(currentBlock.getResistance(), MIN_RESISTANCE, MAX_RESISTANCE));
            lightAbsorptionSpinner.setValue(clampInt(currentBlock.getLightAbsorption(), MIN_LIGHT_ABS, MAX_LIGHT_ABS));
            miningTierSpinner.setValue(clampInt(currentBlock.getRequiredMiningTier(), MIN_MINING_TIER, MAX_MINING_TIER));

            int[] hsv = currentBlock.getLightHsv();
            if (hsv != null && hsv.length >= 3) {
                lightHsvCheck.setSelected(true);
                lightHSpinner.setValue(clampInt(hsv[0], MIN_HSV_H, MAX_HSV_H));
                lightSSpinner.setValue(clampInt(hsv[1], MIN_HSV_S, MAX_HSV_S));
                lightVSpinner.setValue(clampInt(hsv[2], MIN_HSV_V, MAX_HSV_V));
            } else {
                lightHsvCheck.setSelected(false);
                lightHSpinner.setValue(7);
                lightSSpinner.setValue(3);
                lightVSpinner.setValue(18);
            }
            updateLightHsvEnabled();

            shapeCombo.setSelectedItem(currentBlock.getShapeBase());

            texturesModel.setRowCount(0);
            for (Map.Entry<String, String> e : currentBlock.getTextures().entrySet()) {
                texturesModel.addRow(new Object[]{e.getKey(), e.getValue()});
            }

            dropsModel.setRowCount(0);
            for (BlockDocument.DropEntry d : currentBlock.getDrops()) {
                dropsModel.addRow(new Object[]{d.type(), d.code(), d.avg(), d.var()});
            }

            soundPlaceField.setText(currentBlock.getSoundPlace());
            soundWalkField.setText(currentBlock.getSoundWalk());
            soundBreakField.setText(currentBlock.getSoundBreak());
            soundHitField.setText(currentBlock.getSoundHit());

            List<String> activeTabs = currentBlock.getCreativeInventoryTabs();
            extraCreativeTabs.clear();
            for (String t : activeTabs) {
                if (!creativeTabBoxes.containsKey(t)) {
                    extraCreativeTabs.add(t);
                }
            }
            for (Map.Entry<String, JCheckBox> e : creativeTabBoxes.entrySet()) {
                e.getValue().setSelected(activeTabs.contains(e.getKey()));
            }

            behaviorsArea.setText(currentBlock.getBehaviorsJson());
            behaviorsArea.setCaretPosition(0);
            behaviorsStatusLabel.setText(" ");
            behaviorsStatusLabel.setForeground(VsTheme.TEXT_MUTED);

            variantGroupsArea.setText(currentBlock.getVariantGroupsJson());
            variantGroupsArea.setCaretPosition(0);
            variantGroupsStatusLabel.setText(" ");
            variantGroupsStatusLabel.setForeground(VsTheme.TEXT_MUTED);

            updateFileStatusLabel();
            refreshLiveJsonPreview(true);
        } finally {
            loading = false;
        }
    }

    private void syncFromFormToBlock() {
        if (loading || currentBlock == null) {
            return;
        }
        applyCoreFieldsToBlock();
        refreshLiveJsonPreview(false);
    }

    private void applyCoreFieldsToBlock() {
        currentBlock.setCode(codeField.getText());
        currentBlock.setBlockClass(getComboText(classCombo));
        currentBlock.setDrawtype(getComboText(drawtypeCombo));
        currentBlock.setBlockMaterial(getComboText(materialCombo));
        currentBlock.setResistance(((Number) resistanceSpinner.getValue()).doubleValue());
        currentBlock.setLightAbsorption(((Number) lightAbsorptionSpinner.getValue()).intValue());
        currentBlock.setRequiredMiningTier(((Number) miningTierSpinner.getValue()).intValue());

        if (lightHsvCheck.isSelected()) {
            currentBlock.setLightHsv(new int[]{
                    ((Number) lightHSpinner.getValue()).intValue(),
                    ((Number) lightSSpinner.getValue()).intValue(),
                    ((Number) lightVSpinner.getValue()).intValue()
            });
        } else {
            currentBlock.setLightHsv(null);
        }

        currentBlock.setShapeBase(getComboText(shapeCombo));

        Map<String, String> texMap = new LinkedHashMap<>();
        for (int i = 0; i < texturesModel.getRowCount(); i++) {
            String k = cellString(texturesModel.getValueAt(i, 0));
            String v = cellString(texturesModel.getValueAt(i, 1));
            if (!k.isBlank() && !v.isBlank()) {
                texMap.put(k, v);
            }
        }
        currentBlock.setTextures(texMap);

        List<BlockDocument.DropEntry> drops = new ArrayList<>();
        for (int i = 0; i < dropsModel.getRowCount(); i++) {
            String type = cellString(dropsModel.getValueAt(i, 0));
            String code = cellString(dropsModel.getValueAt(i, 1));
            if (code.isBlank()) continue;
            if (type.isBlank()) type = "item";
            double avg = parseDoubleSafe(dropsModel.getValueAt(i, 2), 1.0);
            double var = parseDoubleSafe(dropsModel.getValueAt(i, 3), 0.0);
            drops.add(new BlockDocument.DropEntry(type, code, avg, var));
        }
        currentBlock.setDrops(drops);

        currentBlock.setSoundPlace(soundPlaceField.getText());
        currentBlock.setSoundWalk(soundWalkField.getText());
        currentBlock.setSoundBreak(soundBreakField.getText());
        currentBlock.setSoundHit(soundHitField.getText());

        List<String> tabs = new ArrayList<>();
        for (Map.Entry<String, JCheckBox> e : creativeTabBoxes.entrySet()) {
            if (e.getValue().isSelected()) {
                tabs.add(e.getKey());
            }
        }
        tabs.addAll(extraCreativeTabs);
        currentBlock.setCreativeInventoryTabs(tabs);
    }

    private void syncBehaviorsFromTextArea() {
        if (loading || currentBlock == null) {
            return;
        }
        String text = behaviorsArea.getText();
        try {
            currentBlock.setBehaviorsJson(text);
            behaviorsStatusLabel.setText(text.isBlank() ? " " : I18n.pick("OK (валидный JSON-массив)", "OK (valid JSON array)"));
            behaviorsStatusLabel.setForeground(VsTheme.TEXT_MUTED);
            refreshLiveJsonPreview(false);
        } catch (Exception ex) {
            behaviorsStatusLabel.setText(I18n.pick("Ожидается JSON-массив: ", "Expected JSON array: ") + ex.getMessage());
            behaviorsStatusLabel.setForeground(VsTheme.ACCENT_BRIGHT);
        }
    }

    private void syncVariantGroupsFromTextArea() {
        if (loading || currentBlock == null) {
            return;
        }
        String text = variantGroupsArea.getText();
        try {
            currentBlock.setVariantGroupsJson(text);
            variantGroupsStatusLabel.setText(text.isBlank() ? " " : I18n.pick("OK (валидный JSON-массив)", "OK (valid JSON array)"));
            variantGroupsStatusLabel.setForeground(VsTheme.TEXT_MUTED);
            refreshLiveJsonPreview(false);
        } catch (Exception ex) {
            variantGroupsStatusLabel.setText(I18n.pick("Ожидается JSON-массив: ", "Expected JSON array: ") + ex.getMessage());
            variantGroupsStatusLabel.setForeground(VsTheme.ACCENT_BRIGHT);
        }
    }

    private void refreshLiveJsonPreview(boolean resetCaret) {
        if (currentBlock == null) {
            return;
        }
        liveJsonArea.setText(currentBlock.toPrettyJson());
        if (resetCaret) {
            liveJsonArea.setCaretPosition(0);
        }
    }

    private void applyLiveJsonToBlock() {
        if (currentBlock == null) {
            return;
        }
        try {
            JsonObject parsed = VsJson.parseObject(liveJsonArea.getText());
            currentBlock.replaceRoot(parsed);
            loadUiFromBlock();
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(
                    this,
                    I18n.pick("Ошибка синтаксиса JSON: ", "JSON syntax error: ") + ex.getMessage(),
                    I18n.pick("Ошибка JSON", "JSON Error"),
                    JOptionPane.ERROR_MESSAGE
            );
        }
    }

    private void formatLiveJson() {
        try {
            JsonElement parsed = VsJson.parse(liveJsonArea.getText());
            liveJsonArea.setText(VsJson.formatPretty(parsed));
            liveJsonArea.setCaretPosition(0);
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(
                    this,
                    I18n.pick("Невозможно отформатировать некорректный JSON: ", "Cannot format invalid JSON: ") + ex.getMessage(),
                    I18n.pick("Ошибка JSON", "JSON Error"),
                    JOptionPane.ERROR_MESSAGE
            );
        }
    }

    private void saveCurrentBlock() {
        if (currentBlock == null) {
            return;
        }
        stopTableEdits();
        applyCoreFieldsToBlock();

        // Validate behaviors & variantgroups raw JSON before saving
        try {
            currentBlock.setBehaviorsJson(behaviorsArea.getText());
            currentBlock.setVariantGroupsJson(variantGroupsArea.getText());
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(
                    this,
                    I18n.pick("Исправьте JSON в behaviors/variantgroups перед сохранением: ",
                            "Fix JSON in behaviors/variantgroups before saving: ") + ex.getMessage(),
                    I18n.pick("Ошибка JSON", "JSON Error"),
                    JOptionPane.ERROR_MESSAGE
            );
            return;
        }

        Path target = currentBlock.getFilePath();
        if (target == null) {
            ModWorkspace ws = workspaceSupplier != null ? workspaceSupplier.get() : null;
            if (ws == null) {
                JOptionPane.showMessageDialog(
                        this,
                        I18n.pick("Сначала откройте или создайте мод.", "Open or create a mod workspace first.")
                );
                return;
            }
            String cleanCode = currentBlock.getCode().trim().toLowerCase().replaceAll("[^a-z0-9_-]", "");
            if (cleanCode.isBlank()) {
                cleanCode = "customblock";
                currentBlock.setCode(cleanCode);
                codeField.setText(cleanCode);
            }
            target = ws.getBlockTypesDir().resolve(cleanCode + ".json");
        }

        try {
            currentBlock.save(target);
            updateFileStatusLabel();
            refreshLiveJsonPreview(false);
            if (onWorkspaceChanged != null) {
                onWorkspaceChanged.run();
            }
            JOptionPane.showMessageDialog(
                    this,
                    I18n.pick("Блок сохранён: ", "Block saved: ") + target.getFileName()
            );
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(
                    this,
                    I18n.pick("Не удалось сохранить блок: ", "Failed to save block: ") + ex.getMessage(),
                    I18n.pick("Ошибка", "Error"),
                    JOptionPane.ERROR_MESSAGE
            );
        }
    }

    private void addDropFromInputs() {
        String rawCode = dropCodeField.getText().trim();
        if (rawCode.isBlank()) {
            return;
        }
        String type = String.valueOf(dropTypeCombo.getSelectedItem());
        String code = rawCode;
        if (code.startsWith("block:")) {
            type = "block";
            code = code.substring("block:".length()).trim();
        } else if (code.startsWith("item:")) {
            type = "item";
            code = code.substring("item:".length()).trim();
        }
        if (code.isBlank()) {
            return;
        }
        double avg = ((Number) dropAvgSpinner.getValue()).doubleValue();
        double var = ((Number) dropVarSpinner.getValue()).doubleValue();

        dropsModel.addRow(new Object[]{type, code, VsJson.round3(avg), VsJson.round3(var)});
        dropCodeField.setText("");
        syncFromFormToBlock();
    }

    private void pickTextureFromWorkspace() {
        ModWorkspace ws = workspaceSupplier != null ? workspaceSupplier.get() : null;
        if (ws == null) {
            JOptionPane.showMessageDialog(
                    this,
                    I18n.pick("Сначала откройте или создайте мод.", "Open or create a mod workspace first.")
            );
            return;
        }
        List<Path> textures = ws.listTextures();
        if (textures.isEmpty()) {
            JOptionPane.showMessageDialog(
                    this,
                    I18n.pick("В папке textures мода пока нет PNG-файлов.", "No PNG files found in mod textures folder yet.")
            );
            return;
        }
        String[] choices = textures.stream()
                .map(p -> ws.toAssetPath(p, ws.getTexturesDir(), ".png"))
                .toArray(String[]::new);
        String chosen = (String) JOptionPane.showInputDialog(
                this,
                I18n.pick("Выберите текстуру мода:", "Select mod texture:"),
                I18n.pick("Текстуры", "Textures"),
                JOptionPane.PLAIN_MESSAGE,
                null,
                choices,
                choices[0]
        );
        if (chosen != null) {
            stopTableEdits();
            int row = texturesTable.getSelectedRow();
            if (row >= 0) {
                texturesModel.setValueAt(chosen, row, 1);
            } else {
                String face = texturesModel.getRowCount() == 0 ? "all" : "sides";
                texturesModel.addRow(new Object[]{face, chosen});
            }
            syncFromFormToBlock();
        }
    }

    private void updateLightHsvEnabled() {
        boolean enabled = lightHsvCheck.isSelected();
        lightHSpinner.setEnabled(enabled);
        lightSSpinner.setEnabled(enabled);
        lightVSpinner.setEnabled(enabled);
    }

    private void updateFileStatusLabel() {
        Path p = currentBlock != null ? currentBlock.getFilePath() : null;
        if (p == null) {
            fileStatusLabel.setText(I18n.pick("Файл: (не сохранён)", "File: (unsaved)"));
        } else {
            ModWorkspace ws = workspaceSupplier != null ? workspaceSupplier.get() : null;
            String display = (ws != null)
                    ? ws.toAssetPath(p, ws.getBlockTypesDir(), ".json") + ".json"
                    : p.getFileName().toString();
            fileStatusLabel.setText(I18n.pick("Файл: ", "File: ") + display);
        }
    }

    private void stopTableEdits() {
        if (texturesTable.isEditing() && texturesTable.getCellEditor() != null) {
            texturesTable.getCellEditor().stopCellEditing();
        }
        if (dropsTable.isEditing() && dropsTable.getCellEditor() != null) {
            dropsTable.getCellEditor().stopCellEditing();
        }
    }

    // ===== Helpers =====

    private static String getComboText(JComboBox<String> combo) {
        if (combo.isEditable()) {
            Object item = combo.getEditor().getItem();
            if (item != null) {
                return item.toString().trim();
            }
        }
        Object sel = combo.getSelectedItem();
        return sel != null ? sel.toString().trim() : "";
    }

    private static String cellString(Object value) {
        return value == null ? "" : value.toString().trim();
    }

    private static double parseDoubleSafe(Object value, double fallback) {
        if (value == null) return fallback;
        if (value instanceof Number n) {
            double d = n.doubleValue();
            return Double.isFinite(d) ? d : fallback;
        }
        try {
            double d = Double.parseDouble(value.toString().trim().replace(',', '.'));
            return Double.isFinite(d) ? d : fallback;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static int clampInt(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static double clampDouble(double value, double min, double max) {
        if (!Double.isFinite(value)) return min;
        return Math.max(min, Math.min(max, value));
    }

    private static void addRow(JPanel panel, GridBagConstraints g, int row, String label, Component comp) {
        g.gridx = 0;
        g.gridy = row;
        g.gridwidth = 1;
        g.weightx = 0.0;
        panel.add(new JLabel(label), g);
        g.gridx = 1;
        g.weightx = 1.0;
        panel.add(comp, g);
    }
}
