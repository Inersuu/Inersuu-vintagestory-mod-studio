package at.vintagestory.modelcreator.modstudio.gui;

import at.vintagestory.modelcreator.modstudio.I18n;
import at.vintagestory.modelcreator.modstudio.catalog.ModAssetCatalog;
import at.vintagestory.modelcreator.modstudio.configs.CharacterClassTraitDocument;
import at.vintagestory.modelcreator.modstudio.configs.ModConfigsDocument;
import at.vintagestory.modelcreator.modstudio.configs.TraitClassCatalog;
import at.vintagestory.modelcreator.modstudio.configs.ModConfigsDocument.AccessorySlot;
import at.vintagestory.modelcreator.modstudio.configs.ModConfigsDocument.AccessoryVariant;
import at.vintagestory.modelcreator.modstudio.configs.ModConfigsDocument.ConfigType;
import at.vintagestory.modelcreator.modstudio.configs.ModConfigsDocument.CreativeTabConfig;
import at.vintagestory.modelcreator.modstudio.configs.ModConfigsDocument.PieTopCrustType;
import at.vintagestory.modelcreator.modstudio.configs.ModConfigsDocument.RareSpawnVariant;
import at.vintagestory.modelcreator.modstudio.configs.ModConfigsDocument.SkinnablePart;
import at.vintagestory.modelcreator.modstudio.configs.ModConfigsDocument.SkinnablePartVariant;
import at.vintagestory.modelcreator.modstudio.configs.ModConfigsDocument.SpawnPattern;
import at.vintagestory.modelcreator.modstudio.configs.ModConfigsDocument.StartStack;
import at.vintagestory.modelcreator.modstudio.configs.ModConfigsDocument.WeedBlockCode;
import at.vintagestory.modelcreator.modstudio.project.ModWorkspace;

import javax.swing.*;
import javax.swing.event.TableModelEvent;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Stream;

/**
 * Game Configs editor tab for VS Mod Studio covering assets/<modid>/config/*.json:
 *  0) Character Classes & Traits (characterclasses.json, traits.json)
 *  1) Creative Tabs, Preloaded Tags & Remaps (creativetabs.json, preloaded-tags.json, remaps.json, remapentities.json)
 *  2) General Balance, Farming & Pie Crusts (general.json, farming.json, pietopcrusttypes.json)
 *  3) Temporal Storm & Devastation Mob Spawns (mobextraspawns.json)
 *  4) Seraph Appearance & NPC Accessories (seraphskinnableparts.json, traderaccessories-*.json, villageraccessories-*.json)
 */
public class GameConfigsTab extends JPanel {

    private static final String[] TRAIT_TYPES = {"positive", "negative", "mixed"};
    private static final String[] STACK_TYPES = {"item", "block"};
    private static final String[] SKINNABLE_TYPES = {"texture", "shape"};

    private final Supplier<ModWorkspace> workspaceSupplier;
    private final Runnable onWorkspaceChanged;
    private ModWorkspace workspaceOverride;
    private Consumer<ModAssetCatalog.CatalogEntry> onExternalAssetPicked;

    private final JTabbedPane subTabs = new JTabbedPane();

    // Workspace config quick-open bar
    private final DefaultComboBoxModel<String> workspaceConfigsModel = new DefaultComboBoxModel<>();
    private final JComboBox<String> workspaceConfigsCombo = new JComboBox<>(workspaceConfigsModel);
    private final JLabel workspaceConfigsStatusLabel = new JLabel();

    // =========================================================================
    // Sub-tab 0: Character Classes & Traits
    // =========================================================================
    private CharacterClassTraitDocument classesDoc = CharacterClassTraitDocument.createDefaultCharacterClasses();
    private CharacterClassTraitDocument traitsDoc = CharacterClassTraitDocument.createDefaultTraits();
    private boolean loadingSub0 = false;

    private final JComboBox<String> sub0ModeCombo = new JComboBox<>(new String[]{
            "characterclasses.json", "traits.json"
    });
    private final CardLayout sub0CardLayout = new CardLayout();
    private final JPanel sub0CardPanel = new JPanel(sub0CardLayout);

    // Character class controls
    private final JComboBox<String> classEntryCombo = new JComboBox<>();
    private final JCheckBox classEnabledCheck = new JCheckBox("enabled", true);
    private final JTextField classCodeField = new JTextField(18);
    private final DefaultListModel<String> classTraitsModel = new DefaultListModel<>();
    private final JList<String> classTraitsList = new JList<>(classTraitsModel);
    private final JTextField classAddTraitField = new JTextField(16);
    private final DefaultTableModel classGearModel = new DefaultTableModel(
            new Object[]{I18n.pick("Тип", "Type"), I18n.pick("Код предмета/блока", "Code"), I18n.pick("Кол-во (опц.)", "Qty (opt)")}, 0
    );
    private final JTable classGearTable = new JTable(classGearModel);
    private final JComboBox<String> gearAddTypeCombo = new JComboBox<>(STACK_TYPES);
    private final JTextField gearAddCodeField = new JTextField(18);
    private final JTextField gearAddQtyField = new JTextField(4);

    // Trait controls
    private final JComboBox<String> traitEntryCombo = new JComboBox<>();
    private final JTextField traitCodeField = new JTextField(18);
    private final JComboBox<String> traitTypeCombo = new JComboBox<>(TRAIT_TYPES);
    private final DefaultTableModel traitAttrsModel = new DefaultTableModel(
            new Object[]{I18n.pick("Атрибут", "Attribute"), I18n.pick("Значение", "Value")}, 0
    );
    private final JTable traitAttrsTable = new JTable(traitAttrsModel);
    private final JTextField traitAttrNameField = new JTextField(18);
    private final JSpinner traitAttrValSpinner = createDoubleSpinner(0.1, -1000.0, 1000.0, 0.05);
    private final JTextArea sub0JsonArea = createJsonArea();

    // =========================================================================
    // Sub-tab 1: Creative Tabs, Preloaded Tags & Remaps
    // =========================================================================
    private ModConfigsDocument creativeTabsDoc = ModConfigsDocument.createDefault(ConfigType.CREATIVE_TABS);
    private ModConfigsDocument preloadedTagsDoc = ModConfigsDocument.createDefault(ConfigType.PRELOADED_TAGS);
    private ModConfigsDocument remapsDoc = ModConfigsDocument.createDefault(ConfigType.REMAPS);
    private ModConfigsDocument remapEntitiesDoc = ModConfigsDocument.createDefault(ConfigType.REMAP_ENTITIES);
    private boolean loadingSub1 = false;

    private final JComboBox<String> sub1ModeCombo = new JComboBox<>(new String[]{
            "creativetabs.json", "preloaded-tags.json", "remaps.json", "remapentities.json"
    });
    private final CardLayout sub1CardLayout = new CardLayout();
    private final JPanel sub1CardPanel = new JPanel(sub1CardLayout);

    // Creative tabs controls
    private final DefaultTableModel creativeTabsModel = new DefaultTableModel(
            new Object[]{I18n.pick("Код вкладки", "Tab Code"), "listOrder", "paddingTop (opt)"}, 0
    );
    private final JTable creativeTabsTable = new JTable(creativeTabsModel);

    // Preloaded tags controls
    private final JComboBox<String> tagGroupCombo = new JComboBox<>();
    private final DefaultListModel<String> tagListModel = new DefaultListModel<>();
    private final JList<String> tagList = new JList<>(tagListModel);
    private final JTextField tagAddField = new JTextField(18);

    // Remaps controls
    private final JComboBox<String> remapGroupCombo = new JComboBox<>();
    private final DefaultListModel<String> remapCmdsModel = new DefaultListModel<>();
    private final JList<String> remapCmdsList = new JList<>(remapCmdsModel);
    private final JTextField remapCmdAddField = new JTextField(26);

    // Remap entities controls
    private final DefaultListModel<String> remapEntitiesModel = new DefaultListModel<>();
    private final JList<String> remapEntitiesList = new JList<>(remapEntitiesModel);
    private final JTextField remapEntityAddField = new JTextField(26);
    private final JTextArea sub1JsonArea = createJsonArea();

    // =========================================================================
    // Sub-tab 2: General Balance, Farming & Pie Top Crust Types
    // =========================================================================
    private ModConfigsDocument generalDoc = ModConfigsDocument.createDefault(ConfigType.GENERAL);
    private ModConfigsDocument farmingDoc = ModConfigsDocument.createDefault(ConfigType.FARMING);
    private ModConfigsDocument pieCrustDoc = ModConfigsDocument.createDefault(ConfigType.PIE_TOP_CRUST_TYPES);
    private boolean loadingSub2 = false;

    private final JComboBox<String> sub2ModeCombo = new JComboBox<>(new String[]{
            "general.json", "farming.json", "pietopcrusttypes.json"
    });
    private final CardLayout sub2CardLayout = new CardLayout();
    private final JPanel sub2CardPanel = new JPanel(sub2CardLayout);

    // General controls
    private final JSpinner perishSpeedSpinner = createDoubleSpinner(1.0, 0.0, 100.0, 0.05);
    private final JSpinner creatureDamageSpinner = createDoubleSpinner(1.0, 0.0, 100.0, 0.05);
    private final JSpinner toolDurabilitySpinner = createDoubleSpinner(1.0, 0.0, 100.0, 0.05);
    private final JSpinner toolMiningSpeedSpinner = createDoubleSpinner(1.0, 0.0, 100.0, 0.05);
    private final JSpinner hungerSpeedSpinner = createDoubleSpinner(1.0, 0.0, 100.0, 0.05);
    private final JSpinner baseMoveSpeedSpinner = createDoubleSpinner(1.5, 0.0, 50.0, 0.05);
    private final JSpinner sunBrightnessSpinner = new JSpinner(new SpinnerNumberModel(22, 0, 31, 1));
    private final DefaultTableModel startStacksModel = new DefaultTableModel(
            new Object[]{I18n.pick("Тип", "Type"), I18n.pick("Код предмета/блока", "Code"), I18n.pick("Кол-во", "Qty")}, 0
    );
    private final JTable startStacksTable = new JTable(startStacksModel);
    private final JComboBox<String> startStackTypeCombo = new JComboBox<>(STACK_TYPES);
    private final JTextField startStackCodeField = new JTextField(18);
    private final JSpinner startStackQtySpinner = new JSpinner(new SpinnerNumberModel(1, 1, 999, 1));
    private final DefaultTableModel lightLevelsModel = new DefaultTableModel(
            new Object[]{I18n.pick("Уровень", "Level"), "sunLightLevels", "blockLightLevels"}, 0
    ) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return column != 0;
        }
    };
    private final JTable lightLevelsTable = new JTable(lightLevelsModel);

    // Farming controls
    private final JSpinner delaySunLightSpinner = new JSpinner(new SpinnerNumberModel(19, 0, 32, 1));
    private final JSpinner lossPerLevelSpinner = createDoubleSpinner(0.1, 0.0, 10.0, 0.05);
    private final JSpinner delayTempSpinner = createDoubleSpinner(10.0, -50.0, 60.0, 0.5);
    private final JSpinner lossPerDegreeSpinner = createDoubleSpinner(0.1, 0.0, 10.0, 0.05);
    private final DefaultTableModel weedBlocksModel = new DefaultTableModel(
            new Object[]{I18n.pick("Код блока сорняка", "Weed Block Code"), I18n.pick("Шанс", "Chance")}, 0
    );
    private final JTable weedBlocksTable = new JTable(weedBlocksModel);
    private final JTextField weedAddCodeField = new JTextField(20);
    private final JSpinner weedAddChanceSpinner = createDoubleSpinner(1.0, 0.0, 10.0, 0.1);

    // Pie crust controls
    private final DefaultTableModel pieCrustModel = new DefaultTableModel(
            new Object[]{I18n.pick("Код", "Code"), "shapeElement"}, 0
    );
    private final JTable pieCrustTable = new JTable(pieCrustModel);
    private final JTextArea sub2JsonArea = createJsonArea();

    // =========================================================================
    // Sub-tab 3: Mob Extra Spawns (mobextraspawns.json)
    // =========================================================================
    private ModConfigsDocument mobSpawnsDoc = ModConfigsDocument.createDefault(ConfigType.MOB_EXTRA_SPAWNS);
    private boolean loadingSub3 = false;

    private final JSpinner stormQuantityMulSpinner = createDoubleSpinner(1.0, 0.0, 100.0, 0.1);
    private final DefaultTableModel stormVariantGroupsModel = new DefaultTableModel(
            new Object[]{I18n.pick("Группа", "Group"), I18n.pick("Варианты (через запятую)", "Variants (comma-separated)")}, 0
    );
    private final JTable stormVariantGroupsTable = new JTable(stormVariantGroupsModel);
    private final DefaultTableModel stormQtyMulsModel = new DefaultTableModel(
            new Object[]{I18n.pick("Группа", "Group"), I18n.pick("Множитель", "Multiplier")}, 0
    );
    private final JTable stormQtyMulsTable = new JTable(stormQtyMulsModel);
    private final DefaultTableModel stormPatternsModel = new DefaultTableModel(
            new Object[]{I18n.pick("Паттерн", "Pattern"), I18n.pick("Вес", "Weight"), I18n.pick("Веса групп (k=v, ...)", "Group Weights (k=v, ...)")}, 0
    );
    private final JTable stormPatternsTable = new JTable(stormPatternsModel);
    private final DefaultTableModel rareSpawnsModel = new DefaultTableModel(
            new Object[]{I18n.pick("Код моба", "Mob Code"), "groupCode", "chancePerStorm"}, 0
    );
    private final JTable rareSpawnsTable = new JTable(rareSpawnsModel);
    private final JTextField rareSpawnCodeField = new JTextField(16);
    private final JTextField rareSpawnGroupField = new JTextField("boss", 8);
    private final JSpinner rareSpawnChanceSpinner = createDoubleSpinner(1.0, 0.0, 100.0, 0.1);
    private final DefaultTableModel devQuantitiesModel = new DefaultTableModel(
            new Object[]{I18n.pick("Группа", "Group"), I18n.pick("Кол-во", "Quantity")}, 0
    );
    private final JTable devQuantitiesTable = new JTable(devQuantitiesModel);
    private final DefaultTableModel devVariantGroupsModel = new DefaultTableModel(
            new Object[]{I18n.pick("Группа", "Group"), I18n.pick("Варианты (через запятую)", "Variants (comma-separated)")}, 0
    );
    private final JTable devVariantGroupsTable = new JTable(devVariantGroupsModel);
    private final JTextArea sub3JsonArea = createJsonArea();

    // =========================================================================
    // Sub-tab 4: Appearance & Accessories
    // =========================================================================
    private ModConfigsDocument skinnableDoc = ModConfigsDocument.createDefault(ConfigType.SERAPH_SKINNABLE_PARTS);
    private ModConfigsDocument accessoriesDoc = ModConfigsDocument.createDefault(ConfigType.ACCESSORIES);
    private boolean loadingSub4 = false;

    private final JComboBox<String> sub4ModeCombo = new JComboBox<>(new String[]{
            "seraphskinnableparts.json", "accessories (trader / villager)"
    });
    private final CardLayout sub4CardLayout = new CardLayout();
    private final JPanel sub4CardPanel = new JPanel(sub4CardLayout);

    // Seraph skinnable parts controls
    private List<SkinnablePart> skinnablePartsCache = new ArrayList<>();
    private final JComboBox<String> skinnablePartCombo = new JComboBox<>();
    private final JTextField skinnableCodeField = new JTextField(16);
    private final JComboBox<String> skinnableTypeCombo = new JComboBox<>(SKINNABLE_TYPES);
    private final JTextField skinnableShapeTplField = new JTextField(26);
    private final DefaultTableModel skinnableVariantsModel = new DefaultTableModel(
            new Object[]{I18n.pick("Категория", "Category"), I18n.pick("Код", "Code"), I18n.pick("Текстура (опц.)", "Texture (opt)")}, 0
    );
    private final JTable skinnableVariantsTable = new JTable(skinnableVariantsModel);

    // Accessories controls
    private final JTextField accessoriesFileField = new JTextField("traderaccessories-female", 22);
    private final DefaultTableModel accVariantsModel = new DefaultTableModel(
            new Object[]{
                    I18n.pick("Ключ", "Key"),
                    "base",
                    I18n.pick("Вес", "Weight"),
                    "overrideTextures (k=v; ...)",
                    "disableElements (a, b)"
            }, 0
    );
    private final JTable accVariantsTable = new JTable(accVariantsModel);
    private final DefaultTableModel accSlotsModel = new DefaultTableModel(
            new Object[]{I18n.pick("Слот (code)", "Slot Code"), I18n.pick("Варианты (через запятую)", "Variants (comma-separated)")}, 0
    );
    private final JTable accSlotsTable = new JTable(accSlotsModel);
    private final JTextArea sub4JsonArea = createJsonArea();

    // Spotlight tutorial targets
    private JComponent classesTraitsEditorPanel;
    private JComponent tabsTagsRemapsEditorPanel;
    private JComponent generalFarmingEditorPanel;
    private JComponent mobExtraSpawnsEditorPanel;
    private JComponent appearanceAccessoriesEditorPanel;

    // ===== Constructors =====

    public GameConfigsTab() {
        this(() -> null, () -> {});
    }

    public GameConfigsTab(Supplier<ModWorkspace> workspaceSupplier, Runnable onWorkspaceChanged) {
        this.workspaceSupplier = workspaceSupplier != null ? workspaceSupplier : () -> null;
        this.onWorkspaceChanged = onWorkspaceChanged != null ? onWorkspaceChanged : () -> {};

        setLayout(new BorderLayout(6, 6));
        setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));

        add(buildWorkspaceQuickBar(), BorderLayout.NORTH);

        classesTraitsEditorPanel = buildSubTab0ClassesTraits();
        tabsTagsRemapsEditorPanel = buildSubTab1TabsTagsRemaps();
        generalFarmingEditorPanel = buildSubTab2GeneralFarming();
        mobExtraSpawnsEditorPanel = buildSubTab3MobExtraSpawns();
        appearanceAccessoriesEditorPanel = buildSubTab4AppearanceAccessories();

        subTabs.addTab(I18n.pick("Классы и трейты", "Classes & Traits"), classesTraitsEditorPanel);
        subTabs.addTab(I18n.pick("Вкладки, теги и ремапы", "Tabs, Tags & Remaps"), tabsTagsRemapsEditorPanel);
        subTabs.addTab(I18n.pick("Баланс и фермерство", "Balance & Farming"), generalFarmingEditorPanel);
        subTabs.addTab(I18n.pick("Спавн штормов", "Storm Spawns"), mobExtraSpawnsEditorPanel);
        subTabs.addTab(I18n.pick("Внешность и аксессуары", "Appearance & Accessories"), appearanceAccessoriesEditorPanel);

        add(subTabs, BorderLayout.CENTER);

        // Attach live asset autocomplete to item/block/entity code inputs
        AssetAutoComplete.attach(gearAddCodeField, false, this::notifyExternalAsset);
        AssetAutoComplete.attach(startStackCodeField, false, this::notifyExternalAsset);
        AssetAutoComplete.attach(weedAddCodeField, false, this::notifyExternalAsset);
        AssetAutoComplete.attach(rareSpawnCodeField, false, this::notifyExternalAsset);

        // Attach live RU/EN autocomplete for trait attribute keys, trait codes, and character class codes
        SuggestionAutoComplete.attach(traitAttrNameField,
                () -> TraitClassCatalog.getTraitAttributeKeySuggestions(resolveWorkspace(), traitsDoc));
        SuggestionAutoComplete.attach(classAddTraitField,
                () -> TraitClassCatalog.getTraitCodeSuggestions(resolveWorkspace(), traitsDoc));
        SuggestionAutoComplete.attach(classCodeField,
                () -> TraitClassCatalog.getCharacterClassSuggestions(resolveWorkspace(), classesDoc));

        traitAttrNameField.setToolTipText(I18n.pick(
                "Нажмите или начните вводить ключ модификатора (автопоиск по VS 1.22 + вашим трейтам)",
                "Click or type a modifier key (live autocomplete for VS 1.22 + custom traits)"));
        classAddTraitField.setToolTipText(I18n.pick(
                "Нажмите или начните вводить код трейта (сначала трейты мода, затем ванильные)",
                "Click or type a trait code (mod traits first, then vanilla)"));
        classCodeField.setToolTipText(I18n.pick(
                "Нажмите или начните вводить код класса персонажа (ванильные и ваши)",
                "Click or type a character class code (vanilla & custom)"));

        populateSub0Ui();
        populateSub1Ui();
        populateSub2Ui();
        populateSub3Ui();
        populateSub4Ui();
    }

    // ===== Public API =====

    public void setWorkspace(ModWorkspace workspace) {
        this.workspaceOverride = workspace;
        refreshFromWorkspace();
    }

    public void setOnExternalAssetPicked(Consumer<ModAssetCatalog.CatalogEntry> listener) {
        this.onExternalAssetPicked = listener;
    }

    public void selectSubTab(int index) {
        if (index >= 0 && index < subTabs.getTabCount()) {
            subTabs.setSelectedIndex(index);
        }
    }

    public int getSubTabCount() {
        return subTabs.getTabCount();
    }

    public JComponent getClassesTraitsEditorComponent() {
        return classesTraitsEditorPanel;
    }

    public JComponent getTabsTagsRemapsEditorComponent() {
        return tabsTagsRemapsEditorPanel;
    }

    public JComponent getGeneralFarmingEditorComponent() {
        return generalFarmingEditorPanel;
    }

    public JComponent getMobExtraSpawnsEditorComponent() {
        return mobExtraSpawnsEditorPanel;
    }

    public JComponent getAppearanceAccessoriesEditorComponent() {
        return appearanceAccessoriesEditorPanel;
    }

    public void refreshFromWorkspace() {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(this::refreshFromWorkspace);
            return;
        }
        ModWorkspace ws = resolveWorkspace();
        if (ws == null) {
            workspaceConfigsModel.removeAllElements();
            workspaceConfigsStatusLabel.setText(I18n.pick("Проект не открыт", "No workspace open"));
            return;
        }
        Path configDir = ws.getAssetsDomainDir().resolve("config");
        workspaceConfigsStatusLabel.setText(I18n.pick("Сканирование config/…", "Scanning config/…"));

        new SwingWorker<List<String>, Void>() {
            @Override
            protected List<String> doInBackground() {
                List<String> files = new ArrayList<>();
                if (Files.isDirectory(configDir)) {
                    try (Stream<Path> stream = Files.list(configDir)) {
                        stream.filter(Files::isRegularFile)
                                .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".json"))
                                .sorted(Comparator.comparing(p -> p.getFileName().toString().toLowerCase(Locale.ROOT)))
                                .forEach(p -> files.add(p.getFileName().toString()));
                    } catch (IOException ignored) {
                    }
                }
                return files;
            }

            @Override
            protected void done() {
                try {
                    List<String> files = get();
                    Object previous = workspaceConfigsCombo.getSelectedItem();
                    workspaceConfigsModel.removeAllElements();
                    for (String f : files) {
                        workspaceConfigsModel.addElement(f);
                    }
                    if (previous != null && files.contains(previous.toString())) {
                        workspaceConfigsCombo.setSelectedItem(previous);
                    }
                    workspaceConfigsStatusLabel.setText(
                            files.isEmpty()
                                    ? I18n.pick("config/: нет файлов", "config/: no files yet")
                                    : I18n.pick("config/: ", "config/: ") + files.size() + " JSON"
                    );
                } catch (Exception ignored) {
                    workspaceConfigsStatusLabel.setText("");
                }
            }
        }.execute();
    }

    public void openFile(Path path) {
        if (path == null) return;
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(() -> openFile(path));
            return;
        }
        String fileName = path.getFileName() != null
                ? path.getFileName().toString().toLowerCase(Locale.ROOT)
                : "";
        try {
            if ("characterclasses.json".equals(fileName)) {
                classesDoc = CharacterClassTraitDocument.loadCharacterClasses(path);
                subTabs.setSelectedIndex(0);
                sub0ModeCombo.setSelectedIndex(0);
                populateSub0Ui();
                return;
            }
            if ("traits.json".equals(fileName)) {
                traitsDoc = CharacterClassTraitDocument.loadTraits(path);
                subTabs.setSelectedIndex(0);
                sub0ModeCombo.setSelectedIndex(1);
                populateSub0Ui();
                return;
            }
            ConfigType detected = ModConfigsDocument.detectType(path);
            ModConfigsDocument loaded = ModConfigsDocument.load(path, detected);
            switch (detected) {
                case CREATIVE_TABS -> {
                    creativeTabsDoc = loaded;
                    subTabs.setSelectedIndex(1);
                    sub1ModeCombo.setSelectedIndex(0);
                    populateSub1Ui();
                }
                case PRELOADED_TAGS -> {
                    preloadedTagsDoc = loaded;
                    subTabs.setSelectedIndex(1);
                    sub1ModeCombo.setSelectedIndex(1);
                    populateSub1Ui();
                }
                case REMAPS -> {
                    remapsDoc = loaded;
                    subTabs.setSelectedIndex(1);
                    sub1ModeCombo.setSelectedIndex(2);
                    populateSub1Ui();
                }
                case REMAP_ENTITIES -> {
                    remapEntitiesDoc = loaded;
                    subTabs.setSelectedIndex(1);
                    sub1ModeCombo.setSelectedIndex(3);
                    populateSub1Ui();
                }
                case GENERAL -> {
                    generalDoc = loaded;
                    subTabs.setSelectedIndex(2);
                    sub2ModeCombo.setSelectedIndex(0);
                    populateSub2Ui();
                }
                case FARMING -> {
                    farmingDoc = loaded;
                    subTabs.setSelectedIndex(2);
                    sub2ModeCombo.setSelectedIndex(1);
                    populateSub2Ui();
                }
                case PIE_TOP_CRUST_TYPES -> {
                    pieCrustDoc = loaded;
                    subTabs.setSelectedIndex(2);
                    sub2ModeCombo.setSelectedIndex(2);
                    populateSub2Ui();
                }
                case MOB_EXTRA_SPAWNS -> {
                    mobSpawnsDoc = loaded;
                    subTabs.setSelectedIndex(3);
                    populateSub3Ui();
                }
                case SERAPH_SKINNABLE_PARTS -> {
                    skinnableDoc = loaded;
                    subTabs.setSelectedIndex(4);
                    sub4ModeCombo.setSelectedIndex(0);
                    populateSub4Ui();
                }
                case ACCESSORIES -> {
                    accessoriesDoc = loaded;
                    accessoriesFileField.setText(stripJsonSuffix(path.getFileName().toString()));
                    subTabs.setSelectedIndex(4);
                    sub4ModeCombo.setSelectedIndex(1);
                    populateSub4Ui();
                }
            }
        } catch (IOException ex) {
            showError(I18n.pick("Не удалось открыть конфиг: ", "Failed to open config: ") + ex.getMessage());
        }
    }

    // =========================================================================
    // Top Quick-Open Bar
    // =========================================================================

    private JPanel buildWorkspaceQuickBar() {
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        bar.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, VsTheme.BORDER));

        bar.add(new JLabel(I18n.pick("Конфиги мода (assets/<modid>/config/):", "Mod Configs (assets/<modid>/config/):")));
        workspaceConfigsCombo.setPreferredSize(new Dimension(240, 26));
        bar.add(workspaceConfigsCombo);

        JButton openBtn = new JButton(I18n.pick("Открыть", "Open"));
        openBtn.addActionListener(e -> {
            ModWorkspace ws = resolveWorkspace();
            Object sel = workspaceConfigsCombo.getSelectedItem();
            if (ws == null || sel == null) return;
            Path target = ws.getAssetsDomainDir().resolve("config").resolve(sel.toString());
            if (Files.isRegularFile(target)) {
                openFile(target);
            }
        });
        bar.add(openBtn);

        JButton refreshBtn = new JButton(I18n.pick("Обновить", "Refresh"));
        refreshBtn.addActionListener(e -> refreshFromWorkspace());
        bar.add(refreshBtn);

        workspaceConfigsStatusLabel.setForeground(VsTheme.TEXT_MUTED);
        bar.add(workspaceConfigsStatusLabel);
        return bar;
    }

    // =========================================================================
    // Sub-tab 0: Character Classes & Traits
    // =========================================================================

    private JPanel buildSubTab0ClassesTraits() {
        JPanel root = new JPanel(new BorderLayout(8, 8));
        root.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        top.add(new JLabel(I18n.pick("Файл:", "File:")));
        top.add(sub0ModeCombo);

        JButton newBtn = new JButton(I18n.pick("Новый пресет", "New Preset"));
        JButton loadBtn = new JButton(I18n.pick("Загрузить из мода", "Load from Mod"));
        JButton saveBtn = new JButton(I18n.pick("Сохранить", "Save"));
        VsTheme.styleAccentButton(saveBtn);
        top.add(newBtn);
        top.add(loadBtn);
        top.add(saveBtn);
        root.add(top, BorderLayout.NORTH);

        sub0CardPanel.add(buildCharacterClassesForm(), "classes");
        sub0CardPanel.add(buildTraitsForm(), "traits");

        JScrollPane sub0Scroll = wrapScroll(sub0CardPanel);
        JSplitPane split = new JSplitPane(
                JSplitPane.HORIZONTAL_SPLIT,
                sub0Scroll,
                buildLiveJsonPanel(sub0JsonArea, () -> applySub0Json())
        );
        split.setResizeWeight(0.62);
        root.add(split, BorderLayout.CENTER);

        sub0ModeCombo.addActionListener(e -> {
            boolean isClasses = sub0ModeCombo.getSelectedIndex() == 0;
            sub0CardLayout.show(sub0CardPanel, isClasses ? "classes" : "traits");
            SwingUtilities.invokeLater(() -> sub0Scroll.getViewport().setViewPosition(new Point(0, 0)));
            refreshSub0Json();
        });

        newBtn.addActionListener(e -> {
            if (sub0ModeCombo.getSelectedIndex() == 0) {
                classesDoc = CharacterClassTraitDocument.createDefaultCharacterClasses();
            } else {
                traitsDoc = CharacterClassTraitDocument.createDefaultTraits();
            }
            populateSub0Ui();
        });

        loadBtn.addActionListener(e -> {
            ModWorkspace ws = requireWorkspace();
            if (ws == null) return;
            boolean isClasses = sub0ModeCombo.getSelectedIndex() == 0;
            Path target = ws.getAssetsDomainDir().resolve("config")
                    .resolve(isClasses ? "characterclasses.json" : "traits.json");
            if (!Files.isRegularFile(target)) {
                showInfo(I18n.pick("Файл ещё не создан: ", "File does not exist yet: ") + target.getFileName());
                return;
            }
            openFile(target);
        });

        saveBtn.addActionListener(e -> saveSub0());
        return root;
    }

    private JPanel buildCharacterClassesForm() {
        JPanel panel = new JPanel(new BorderLayout(6, 6));
        panel.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));

        // Entry selector bar
        JPanel entryBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        entryBar.setBorder(BorderFactory.createTitledBorder(I18n.pick("Класс персонажа", "Character Class Entry")));
        classEntryCombo.setPreferredSize(new Dimension(220, 26));
        JButton addClassBtn = new JButton(I18n.pick("+ Класс", "+ Class"));
        JButton remClassBtn = new JButton(I18n.pick("Удалить", "Remove"));
        entryBar.add(new JLabel(I18n.pick("Запись:", "Entry:")));
        entryBar.add(classEntryCombo);
        entryBar.add(addClassBtn);
        entryBar.add(remClassBtn);

        // Basic properties
        JPanel props = new JPanel(new GridBagLayout());
        GridBagConstraints g = baseGbc();
        addFormRow(props, g, 0,
                I18n.pick("Код класса (code):", "Class Code:"), classCodeField,
                I18n.pick("Активен:", "Enabled:"), classEnabledCheck);

        JPanel northWrap = new JPanel(new BorderLayout(4, 4));
        northWrap.add(entryBar, BorderLayout.NORTH);
        northWrap.add(props, BorderLayout.CENTER);
        panel.add(northWrap, BorderLayout.NORTH);

        // Middle: Traits list + Gear table
        JPanel center = new JPanel(new GridLayout(2, 1, 6, 8));

        // Class traits panel
        JPanel traitsPanel = new JPanel(new BorderLayout(4, 4));
        traitsPanel.setBorder(BorderFactory.createTitledBorder(I18n.pick("Трейты класса (traits)", "Class Traits")));
        classTraitsList.setVisibleRowCount(4);
        traitsPanel.add(new JScrollPane(classTraitsList), BorderLayout.CENTER);
        JPanel traitBtns = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        traitBtns.add(new JLabel(I18n.pick("Код трейта:", "Trait Code:")));
        traitBtns.add(classAddTraitField);
        JButton addClassTraitBtn = new JButton(I18n.pick("Добавить", "Add"));
        JButton remClassTraitBtn = new JButton(I18n.pick("Удалить", "Remove"));
        traitBtns.add(addClassTraitBtn);
        traitBtns.add(remClassTraitBtn);
        traitsPanel.add(traitBtns, BorderLayout.SOUTH);

        // Class gear panel
        JPanel gearPanel = new JPanel(new BorderLayout(4, 4));
        gearPanel.setBorder(BorderFactory.createTitledBorder(I18n.pick("Стартовая экипировка (gear)", "Starting Gear")));
        classGearTable.setRowHeight(22);
        classGearTable.setPreferredScrollableViewportSize(new Dimension(380, 140));
        gearPanel.add(new JScrollPane(classGearTable), BorderLayout.CENTER);
        JPanel gearBtns = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        gearBtns.add(gearAddTypeCombo);
        gearAddCodeField.setToolTipText(I18n.pick("Автодополнение по каталогу предметов/блоков", "Autocomplete from item/block catalog"));
        gearBtns.add(gearAddCodeField);
        gearBtns.add(new JLabel("Qty:"));
        gearBtns.add(gearAddQtyField);
        JButton addGearBtn = new JButton(I18n.pick("Добавить", "Add"));
        JButton remGearBtn = new JButton(I18n.pick("Удалить", "Remove"));
        gearBtns.add(addGearBtn);
        gearBtns.add(remGearBtn);
        gearPanel.add(gearBtns, BorderLayout.SOUTH);

        center.add(traitsPanel);
        center.add(gearPanel);
        panel.add(center, BorderLayout.CENTER);

        // Listeners
        classEntryCombo.addActionListener(e -> {
            if (loadingSub0) return;
            int idx = classEntryCombo.getSelectedIndex();
            if (idx >= 0) {
                classesDoc.setSelectedIndex(idx);
                populateClassFieldsOnly();
            }
        });
        addClassBtn.addActionListener(e -> {
            String code = JOptionPane.showInputDialog(this, I18n.pick("Код нового класса:", "New class code:"), "customclass");
            if (code != null && !code.isBlank()) {
                classesDoc.addClassEntry(code.trim());
                populateSub0Ui();
            }
        });
        remClassBtn.addActionListener(e -> {
            if (classesDoc.removeSelectedEntry()) {
                populateSub0Ui();
            }
        });
        classCodeField.getDocument().addDocumentListener(SimpleDocListener.of(() -> {
            if (loadingSub0) return;
            classesDoc.setCode(classCodeField.getText());
            refreshClassComboLabels();
            refreshSub0Json();
        }));
        classEnabledCheck.addActionListener(e -> {
            if (loadingSub0) return;
            classesDoc.setEnabled(classEnabledCheck.isSelected());
            refreshClassComboLabels();
            refreshSub0Json();
        });
        addClassTraitBtn.addActionListener(e -> {
            String code = classAddTraitField.getText().trim();
            if (!code.isEmpty()) {
                classTraitsModel.addElement(code);
                classAddTraitField.setText("");
                syncClassTraitsToDoc();
            }
        });
        remClassTraitBtn.addActionListener(e -> {
            int idx = classTraitsList.getSelectedIndex();
            if (idx >= 0) {
                classTraitsModel.remove(idx);
                syncClassTraitsToDoc();
            }
        });
        addGearBtn.addActionListener(e -> {
            String code = gearAddCodeField.getText().trim();
            if (code.isEmpty()) return;
            String type = comboText(gearAddTypeCombo, "item");
            String qtyStr = gearAddQtyField.getText().trim();
            classGearModel.addRow(new Object[]{type, code, qtyStr});
            gearAddCodeField.setText("");
            gearAddQtyField.setText("");
            syncClassGearToDoc();
        });
        remGearBtn.addActionListener(e -> {
            stopEditing(classGearTable);
            int row = classGearTable.getSelectedRow();
            if (row >= 0) {
                classGearModel.removeRow(row);
                syncClassGearToDoc();
            }
        });
        classGearModel.addTableModelListener(e -> {
            if (!loadingSub0 && e.getType() == TableModelEvent.UPDATE) {
                syncClassGearToDoc();
            }
        });

        return panel;
    }

    private JPanel buildTraitsForm() {
        JPanel panel = new JPanel(new BorderLayout(6, 6));
        panel.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));

        JPanel entryBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        entryBar.setBorder(BorderFactory.createTitledBorder(I18n.pick("Трейт персонажа", "Character Trait Entry")));
        traitEntryCombo.setPreferredSize(new Dimension(220, 26));
        JButton addTraitBtn = new JButton(I18n.pick("+ Трейт", "+ Trait"));
        JButton remTraitBtn = new JButton(I18n.pick("Удалить", "Remove"));
        entryBar.add(new JLabel(I18n.pick("Запись:", "Entry:")));
        entryBar.add(traitEntryCombo);
        entryBar.add(addTraitBtn);
        entryBar.add(remTraitBtn);

        traitTypeCombo.setEditable(true);
        JPanel props = new JPanel(new GridBagLayout());
        GridBagConstraints g = baseGbc();
        addFormRow(props, g, 0,
                I18n.pick("Код трейта (code):", "Trait Code:"), traitCodeField,
                I18n.pick("Тип (type):", "Type:"), traitTypeCombo);

        JPanel northWrap = new JPanel(new BorderLayout(4, 4));
        northWrap.add(entryBar, BorderLayout.NORTH);
        northWrap.add(props, BorderLayout.CENTER);
        panel.add(northWrap, BorderLayout.NORTH);

        JPanel attrsPanel = new JPanel(new BorderLayout(4, 4));
        attrsPanel.setBorder(BorderFactory.createTitledBorder(I18n.pick("Атрибуты модификаторов (attributes)", "Trait Attributes")));
        traitAttrsTable.setRowHeight(22);
        traitAttrsTable.setPreferredScrollableViewportSize(new Dimension(380, 200));
        attrsPanel.add(new JScrollPane(traitAttrsTable), BorderLayout.CENTER);

        JPanel attrBtns = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        attrBtns.add(new JLabel(I18n.pick("Ключ:", "Key:")));
        attrBtns.add(traitAttrNameField);
        attrBtns.add(new JLabel(I18n.pick("Знач.:", "Val:")));
        attrBtns.add(traitAttrValSpinner);
        JButton addAttrBtn = new JButton(I18n.pick("Добавить", "Add"));
        JButton remAttrBtn = new JButton(I18n.pick("Удалить", "Remove"));
        attrBtns.add(addAttrBtn);
        attrBtns.add(remAttrBtn);
        attrsPanel.add(attrBtns, BorderLayout.SOUTH);
        panel.add(attrsPanel, BorderLayout.CENTER);

        // Listeners
        traitEntryCombo.addActionListener(e -> {
            if (loadingSub0) return;
            int idx = traitEntryCombo.getSelectedIndex();
            if (idx >= 0) {
                traitsDoc.setSelectedIndex(idx);
                populateTraitFieldsOnly();
            }
        });
        addTraitBtn.addActionListener(e -> {
            String code = JOptionPane.showInputDialog(this, I18n.pick("Код нового трейта:", "New trait code:"), "customtrait");
            if (code != null && !code.isBlank()) {
                traitsDoc.addTraitEntry(code.trim(), "positive");
                populateSub0Ui();
            }
        });
        remTraitBtn.addActionListener(e -> {
            if (traitsDoc.removeSelectedEntry()) {
                populateSub0Ui();
            }
        });
        traitCodeField.getDocument().addDocumentListener(SimpleDocListener.of(() -> {
            if (loadingSub0) return;
            traitsDoc.setCode(traitCodeField.getText());
            refreshTraitComboLabels();
            refreshSub0Json();
        }));
        traitTypeCombo.addActionListener(e -> {
            if (loadingSub0) return;
            traitsDoc.setTraitType(comboText(traitTypeCombo, "positive"));
            refreshTraitComboLabels();
            refreshSub0Json();
        });
        attachEditableComboListener(traitTypeCombo, () -> {
            if (loadingSub0) return;
            traitsDoc.setTraitType(comboText(traitTypeCombo, "positive"));
            refreshTraitComboLabels();
            refreshSub0Json();
        });
        addAttrBtn.addActionListener(e -> {
            String key = traitAttrNameField.getText().trim();
            if (key.isEmpty()) return;
            double val = ((Number) traitAttrValSpinner.getValue()).doubleValue();
            traitAttrsModel.addRow(new Object[]{key, val});
            traitAttrNameField.setText("");
            syncTraitAttrsToDoc();
        });
        remAttrBtn.addActionListener(e -> {
            stopEditing(traitAttrsTable);
            int row = traitAttrsTable.getSelectedRow();
            if (row >= 0) {
                traitAttrsModel.removeRow(row);
                syncTraitAttrsToDoc();
            }
        });
        traitAttrsModel.addTableModelListener(e -> {
            if (!loadingSub0 && e.getType() == TableModelEvent.UPDATE) {
                syncTraitAttrsToDoc();
            }
        });

        return panel;
    }

    private void populateSub0Ui() {
        loadingSub0 = true;
        try {
            refreshClassComboLabels();
            populateClassFieldsOnly();
            refreshTraitComboLabels();
            populateTraitFieldsOnly();
            boolean isClasses = sub0ModeCombo.getSelectedIndex() == 0;
            sub0CardLayout.show(sub0CardPanel, isClasses ? "classes" : "traits");
            refreshSub0Json();
        } finally {
            loadingSub0 = false;
        }
    }

    private void refreshClassComboLabels() {
        boolean prev = loadingSub0;
        loadingSub0 = true;
        try {
            classEntryCombo.removeAllItems();
            int count = classesDoc.getEntryCount();
            for (int i = 0; i < count; i++) {
                classEntryCombo.addItem(classesDoc.getEntryLabel(i));
            }
            int sel = classesDoc.getSelectedIndex();
            if (sel >= 0 && sel < classEntryCombo.getItemCount()) {
                classEntryCombo.setSelectedIndex(sel);
            }
        } finally {
            loadingSub0 = prev;
        }
    }

    private void populateClassFieldsOnly() {
        boolean prev = loadingSub0;
        loadingSub0 = true;
        try {
            boolean hasEntry = classesDoc.getSelectedIndex() >= 0;
            classEnabledCheck.setEnabled(hasEntry);
            classCodeField.setEnabled(hasEntry);
            classEnabledCheck.setSelected(classesDoc.isEnabled());
            classCodeField.setText(classesDoc.getCode());

            classTraitsModel.clear();
            for (String t : classesDoc.getTraits()) {
                classTraitsModel.addElement(t);
            }
            classGearModel.setRowCount(0);
            for (CharacterClassTraitDocument.GearEntry g : classesDoc.getGear()) {
                classGearModel.addRow(new Object[]{
                        g.type(),
                        g.code(),
                        g.quantity() != null ? g.quantity().toString() : ""
                });
            }
        } finally {
            loadingSub0 = prev;
        }
    }

    private void refreshTraitComboLabels() {
        boolean prev = loadingSub0;
        loadingSub0 = true;
        try {
            traitEntryCombo.removeAllItems();
            int count = traitsDoc.getEntryCount();
            for (int i = 0; i < count; i++) {
                traitEntryCombo.addItem(traitsDoc.getEntryLabel(i));
            }
            int sel = traitsDoc.getSelectedIndex();
            if (sel >= 0 && sel < traitEntryCombo.getItemCount()) {
                traitEntryCombo.setSelectedIndex(sel);
            }
        } finally {
            loadingSub0 = prev;
        }
    }

    private void populateTraitFieldsOnly() {
        boolean prev = loadingSub0;
        loadingSub0 = true;
        try {
            boolean hasEntry = traitsDoc.getSelectedIndex() >= 0;
            traitCodeField.setEnabled(hasEntry);
            traitTypeCombo.setEnabled(hasEntry);
            traitCodeField.setText(traitsDoc.getCode());
            traitTypeCombo.setSelectedItem(traitsDoc.getTraitType());

            traitAttrsModel.setRowCount(0);
            for (Map.Entry<String, Double> e : traitsDoc.getAttributes().entrySet()) {
                traitAttrsModel.addRow(new Object[]{e.getKey(), e.getValue()});
            }
        } finally {
            loadingSub0 = prev;
        }
    }

    private void syncClassTraitsToDoc() {
        List<String> list = new ArrayList<>();
        for (int i = 0; i < classTraitsModel.size(); i++) {
            list.add(classTraitsModel.get(i));
        }
        classesDoc.setTraits(list);
        refreshSub0Json();
    }

    private void syncClassGearToDoc() {
        List<CharacterClassTraitDocument.GearEntry> gear = new ArrayList<>();
        for (int r = 0; r < classGearModel.getRowCount(); r++) {
            String type = cellString(classGearModel, r, 0);
            String code = cellString(classGearModel, r, 1);
            Integer qty = cellNullableInt(classGearModel, r, 2);
            if (!code.isEmpty()) {
                gear.add(new CharacterClassTraitDocument.GearEntry(type.isEmpty() ? "item" : type, code, qty));
            }
        }
        classesDoc.setGear(gear);
        refreshSub0Json();
    }

    private void syncTraitAttrsToDoc() {
        Map<String, Double> attrs = new LinkedHashMap<>();
        for (int r = 0; r < traitAttrsModel.getRowCount(); r++) {
            String key = cellString(traitAttrsModel, r, 0);
            if (!key.isEmpty()) {
                attrs.put(key, cellDouble(traitAttrsModel, r, 1, 0.0));
            }
        }
        traitsDoc.setAttributes(attrs);
        refreshSub0Json();
    }

    private void refreshSub0Json() {
        CharacterClassTraitDocument active = sub0ModeCombo.getSelectedIndex() == 0 ? classesDoc : traitsDoc;
        sub0JsonArea.setText(active.toPrettyJson());
        sub0JsonArea.setCaretPosition(0);
    }

    private void applySub0Json() {
        try {
            CharacterClassTraitDocument active = sub0ModeCombo.getSelectedIndex() == 0 ? classesDoc : traitsDoc;
            active.replaceFromJson(sub0JsonArea.getText());
            populateSub0Ui();
        } catch (Exception ex) {
            showError(I18n.pick("Ошибка разбора JSON: ", "JSON parse error: ") + ex.getMessage());
        }
    }

    private void saveSub0() {
        ModWorkspace ws = requireWorkspace();
        if (ws == null) return;
        stopEditing(classGearTable);
        stopEditing(traitAttrsTable);
        boolean isClasses = sub0ModeCombo.getSelectedIndex() == 0;
        CharacterClassTraitDocument active = isClasses ? classesDoc : traitsDoc;
        Path target = ws.getAssetsDomainDir().resolve("config").resolve(active.getKind().getDefaultFileName());
        try {
            active.save(target);
            onWorkspaceChanged.run();
            refreshFromWorkspace();
            showInfo(I18n.pick("Сохранено: ", "Saved: ") + target.getFileName());
        } catch (IOException ex) {
            showError(I18n.pick("Не удалось сохранить файл: ", "Failed to save file: ") + ex.getMessage());
        }
    }

    // =========================================================================
    // Sub-tab 1: Creative Tabs, Preloaded Tags & Remaps
    // =========================================================================

    private JPanel buildSubTab1TabsTagsRemaps() {
        JPanel root = new JPanel(new BorderLayout(8, 8));
        root.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        top.add(new JLabel(I18n.pick("Конфиг:", "Config:")));
        top.add(sub1ModeCombo);

        JButton newBtn = new JButton(I18n.pick("По умолчанию", "New Default"));
        JButton loadBtn = new JButton(I18n.pick("Загрузить из мода", "Load from Mod"));
        JButton saveBtn = new JButton(I18n.pick("Сохранить", "Save"));
        VsTheme.styleAccentButton(saveBtn);
        top.add(newBtn);
        top.add(loadBtn);
        top.add(saveBtn);
        root.add(top, BorderLayout.NORTH);

        sub1CardPanel.add(buildCreativeTabsForm(), "creative");
        sub1CardPanel.add(buildPreloadedTagsForm(), "tags");
        sub1CardPanel.add(buildRemapsForm(), "remaps");
        sub1CardPanel.add(buildRemapEntitiesForm(), "remapentities");

        JSplitPane split = new JSplitPane(
                JSplitPane.HORIZONTAL_SPLIT,
                wrapScroll(sub1CardPanel),
                buildLiveJsonPanel(sub1JsonArea, () -> applySub1Json())
        );
        split.setResizeWeight(0.62);
        root.add(split, BorderLayout.CENTER);

        sub1ModeCombo.addActionListener(e -> {
            showSub1Card();
            refreshSub1Json();
        });

        newBtn.addActionListener(e -> {
            switch (sub1ModeCombo.getSelectedIndex()) {
                case 0 -> creativeTabsDoc = ModConfigsDocument.createDefault(ConfigType.CREATIVE_TABS);
                case 1 -> preloadedTagsDoc = ModConfigsDocument.createDefault(ConfigType.PRELOADED_TAGS);
                case 2 -> remapsDoc = ModConfigsDocument.createDefault(ConfigType.REMAPS);
                case 3 -> remapEntitiesDoc = ModConfigsDocument.createDefault(ConfigType.REMAP_ENTITIES);
            }
            populateSub1Ui();
        });

        loadBtn.addActionListener(e -> loadConfigFromWorkspace(getActiveSub1Doc().getType()));
        saveBtn.addActionListener(e -> saveSub1());
        return root;
    }

    private JPanel buildCreativeTabsForm() {
        JPanel p = new JPanel(new BorderLayout(6, 6));
        p.setBorder(BorderFactory.createTitledBorder(I18n.pick("Вкладки креативного инвентаря (tabConfigs)", "Creative Tabs (tabConfigs)")));
        creativeTabsTable.setRowHeight(22);
        p.add(new JScrollPane(creativeTabsTable), BorderLayout.CENTER);

        JPanel btns = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        JButton addBtn = new JButton(I18n.pick("+ Вкладка", "+ Tab"));
        JButton remBtn = new JButton(I18n.pick("Удалить", "Remove"));
        btns.add(addBtn);
        btns.add(remBtn);
        p.add(btns, BorderLayout.SOUTH);

        addBtn.addActionListener(e -> {
            creativeTabsModel.addRow(new Object[]{"custom-tab", 0.95, ""});
            syncCreativeTabsToDoc();
        });
        remBtn.addActionListener(e -> {
            stopEditing(creativeTabsTable);
            int row = creativeTabsTable.getSelectedRow();
            if (row >= 0) {
                creativeTabsModel.removeRow(row);
                syncCreativeTabsToDoc();
            }
        });
        creativeTabsModel.addTableModelListener(e -> {
            if (!loadingSub1 && e.getType() == TableModelEvent.UPDATE) {
                syncCreativeTabsToDoc();
            }
        });
        return p;
    }

    private JPanel buildPreloadedTagsForm() {
        JPanel p = new JPanel(new BorderLayout(6, 6));
        p.setBorder(BorderFactory.createTitledBorder(I18n.pick("Предзагруженные теги (preloaded-tags.json)", "Preloaded Tags (preloaded-tags.json)")));

        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        bar.add(new JLabel(I18n.pick("Группа тегов:", "Tag Group:")));
        tagGroupCombo.setPreferredSize(new Dimension(180, 26));
        JButton addGroupBtn = new JButton(I18n.pick("+ Группа", "+ Group"));
        JButton remGroupBtn = new JButton(I18n.pick("Удалить группу", "Remove Group"));
        bar.add(tagGroupCombo);
        bar.add(addGroupBtn);
        bar.add(remGroupBtn);
        p.add(bar, BorderLayout.NORTH);

        p.add(new JScrollPane(tagList), BorderLayout.CENTER);

        JPanel bottom = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        bottom.add(new JLabel(I18n.pick("Тег:", "Tag:")));
        bottom.add(tagAddField);
        JButton addTagBtn = new JButton(I18n.pick("Добавить", "Add"));
        JButton remTagBtn = new JButton(I18n.pick("Удалить", "Remove"));
        bottom.add(addTagBtn);
        bottom.add(remTagBtn);
        p.add(bottom, BorderLayout.SOUTH);

        tagGroupCombo.addActionListener(e -> {
            if (!loadingSub1) populateSelectedTagGroupList();
        });
        addGroupBtn.addActionListener(e -> {
            String name = JOptionPane.showInputDialog(this, I18n.pick("Имя группы тегов:", "Tag group name:"), "blocks");
            if (name != null && !name.isBlank()) {
                preloadedTagsDoc.setPreloadedTagGroup(name.trim(), List.of());
                populateSub1Ui();
                tagGroupCombo.setSelectedItem(name.trim());
            }
        });
        remGroupBtn.addActionListener(e -> {
            Object g = tagGroupCombo.getSelectedItem();
            if (g != null) {
                preloadedTagsDoc.removePreloadedTagGroup(g.toString());
                populateSub1Ui();
            }
        });
        addTagBtn.addActionListener(e -> {
            String tag = tagAddField.getText().trim();
            Object g = tagGroupCombo.getSelectedItem();
            if (!tag.isEmpty() && g != null) {
                tagListModel.addElement(tag);
                tagAddField.setText("");
                syncSelectedTagGroupToDoc();
            }
        });
        remTagBtn.addActionListener(e -> {
            int idx = tagList.getSelectedIndex();
            if (idx >= 0) {
                tagListModel.remove(idx);
                syncSelectedTagGroupToDoc();
            }
        });
        return p;
    }

    private JPanel buildRemapsForm() {
        JPanel p = new JPanel(new BorderLayout(6, 6));
        p.setBorder(BorderFactory.createTitledBorder(I18n.pick("Ремапы блоков и предметов (remaps.json)", "Block/Item Remaps (remaps.json)")));

        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        bar.add(new JLabel(I18n.pick("Ключ миграции:", "Migration Key:")));
        remapGroupCombo.setPreferredSize(new Dimension(200, 26));
        JButton addGroupBtn = new JButton(I18n.pick("+ Группа", "+ Group"));
        JButton remGroupBtn = new JButton(I18n.pick("Удалить группу", "Remove Group"));
        bar.add(remapGroupCombo);
        bar.add(addGroupBtn);
        bar.add(remGroupBtn);
        p.add(bar, BorderLayout.NORTH);

        p.add(new JScrollPane(remapCmdsList), BorderLayout.CENTER);

        JPanel bottom = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        bottom.add(new JLabel(I18n.pick("Команда:", "Command:")));
        remapCmdAddField.setText("/bir remapq old-block new-block force");
        bottom.add(remapCmdAddField);
        JButton addCmdBtn = new JButton(I18n.pick("Добавить", "Add"));
        JButton remCmdBtn = new JButton(I18n.pick("Удалить", "Remove"));
        bottom.add(addCmdBtn);
        bottom.add(remCmdBtn);
        p.add(bottom, BorderLayout.SOUTH);

        remapGroupCombo.addActionListener(e -> {
            if (!loadingSub1) populateSelectedRemapGroupList();
        });
        addGroupBtn.addActionListener(e -> {
            String key = JOptionPane.showInputDialog(this, I18n.pick("Ключ группы миграции (например mymod:v1.1):", "Migration key (e.g. mymod:v1.1):"), "mymod:v1.1");
            if (key != null && !key.isBlank()) {
                remapsDoc.setRemapGroup(key.trim(), List.of());
                populateSub1Ui();
                remapGroupCombo.setSelectedItem(key.trim());
            }
        });
        remGroupBtn.addActionListener(e -> {
            Object g = remapGroupCombo.getSelectedItem();
            if (g != null) {
                remapsDoc.removeRemapGroup(g.toString());
                populateSub1Ui();
            }
        });
        addCmdBtn.addActionListener(e -> {
            String cmd = remapCmdAddField.getText().trim();
            Object g = remapGroupCombo.getSelectedItem();
            if (!cmd.isEmpty() && g != null) {
                remapCmdsModel.addElement(cmd);
                syncSelectedRemapGroupToDoc();
            }
        });
        remCmdBtn.addActionListener(e -> {
            int idx = remapCmdsList.getSelectedIndex();
            if (idx >= 0) {
                remapCmdsModel.remove(idx);
                syncSelectedRemapGroupToDoc();
            }
        });
        return p;
    }

    private JPanel buildRemapEntitiesForm() {
        JPanel p = new JPanel(new BorderLayout(6, 6));
        p.setBorder(BorderFactory.createTitledBorder(I18n.pick("Ремапы сущностей (remapentities.json — JSON Array)", "Entity Remaps (remapentities.json — JSON Array)")));
        p.add(new JScrollPane(remapEntitiesList), BorderLayout.CENTER);

        JPanel bottom = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        bottom.add(new JLabel(I18n.pick("Команда /eir:", "Command /eir:")));
        remapEntityAddField.setText("/eir remapq new-entity old-entity");
        bottom.add(remapEntityAddField);
        JButton addBtn = new JButton(I18n.pick("Добавить", "Add"));
        JButton remBtn = new JButton(I18n.pick("Удалить", "Remove"));
        bottom.add(addBtn);
        bottom.add(remBtn);
        p.add(bottom, BorderLayout.SOUTH);

        addBtn.addActionListener(e -> {
            String cmd = remapEntityAddField.getText().trim();
            if (!cmd.isEmpty()) {
                remapEntitiesModel.addElement(cmd);
                syncRemapEntitiesToDoc();
            }
        });
        remBtn.addActionListener(e -> {
            int idx = remapEntitiesList.getSelectedIndex();
            if (idx >= 0) {
                remapEntitiesModel.remove(idx);
                syncRemapEntitiesToDoc();
            }
        });
        return p;
    }

    private ModConfigsDocument getActiveSub1Doc() {
        return switch (sub1ModeCombo.getSelectedIndex()) {
            case 1 -> preloadedTagsDoc;
            case 2 -> remapsDoc;
            case 3 -> remapEntitiesDoc;
            default -> creativeTabsDoc;
        };
    }

    private void showSub1Card() {
        String key = switch (sub1ModeCombo.getSelectedIndex()) {
            case 1 -> "tags";
            case 2 -> "remaps";
            case 3 -> "remapentities";
            default -> "creative";
        };
        sub1CardLayout.show(sub1CardPanel, key);
    }

    private void populateSub1Ui() {
        loadingSub1 = true;
        try {
            // Creative tabs
            creativeTabsModel.setRowCount(0);
            for (CreativeTabConfig t : creativeTabsDoc.getCreativeTabs()) {
                creativeTabsModel.addRow(new Object[]{
                        t.code(),
                        t.listOrder(),
                        t.paddingTop() != null ? t.paddingTop().toString() : ""
                });
            }
            // Preloaded tags
            Object prevTagGroup = tagGroupCombo.getSelectedItem();
            tagGroupCombo.removeAllItems();
            for (String g : preloadedTagsDoc.getAllPreloadedTagGroups().keySet()) {
                tagGroupCombo.addItem(g);
            }
            if (prevTagGroup != null) tagGroupCombo.setSelectedItem(prevTagGroup);
            populateSelectedTagGroupList();

            // Remaps
            Object prevRemapGroup = remapGroupCombo.getSelectedItem();
            remapGroupCombo.removeAllItems();
            for (String g : remapsDoc.getRemapGroups().keySet()) {
                remapGroupCombo.addItem(g);
            }
            if (prevRemapGroup != null) remapGroupCombo.setSelectedItem(prevRemapGroup);
            populateSelectedRemapGroupList();

            // Remap entities
            remapEntitiesModel.clear();
            for (String cmd : remapEntitiesDoc.getRemapEntities()) {
                remapEntitiesModel.addElement(cmd);
            }

            showSub1Card();
            refreshSub1Json();
        } finally {
            loadingSub1 = false;
        }
    }

    private void populateSelectedTagGroupList() {
        tagListModel.clear();
        Object sel = tagGroupCombo.getSelectedItem();
        if (sel != null) {
            for (String t : preloadedTagsDoc.getPreloadedTagGroup(sel.toString())) {
                tagListModel.addElement(t);
            }
        }
    }

    private void populateSelectedRemapGroupList() {
        remapCmdsModel.clear();
        Object sel = remapGroupCombo.getSelectedItem();
        if (sel != null) {
            List<String> cmds = remapsDoc.getRemapGroups().get(sel.toString());
            if (cmds != null) {
                for (String c : cmds) {
                    remapCmdsModel.addElement(c);
                }
            }
        }
    }

    private void syncCreativeTabsToDoc() {
        List<CreativeTabConfig> tabs = new ArrayList<>();
        for (int r = 0; r < creativeTabsModel.getRowCount(); r++) {
            String code = cellString(creativeTabsModel, r, 0);
            if (!code.isEmpty()) {
                double order = cellDouble(creativeTabsModel, r, 1, 0.0);
                Integer pad = cellNullableInt(creativeTabsModel, r, 2);
                tabs.add(new CreativeTabConfig(code, order, pad));
            }
        }
        creativeTabsDoc.setCreativeTabs(tabs);
        refreshSub1Json();
    }

    private void syncSelectedTagGroupToDoc() {
        Object sel = tagGroupCombo.getSelectedItem();
        if (sel == null) return;
        List<String> tags = new ArrayList<>();
        for (int i = 0; i < tagListModel.size(); i++) {
            tags.add(tagListModel.get(i));
        }
        preloadedTagsDoc.setPreloadedTagGroup(sel.toString(), tags);
        refreshSub1Json();
    }

    private void syncSelectedRemapGroupToDoc() {
        Object sel = remapGroupCombo.getSelectedItem();
        if (sel == null) return;
        List<String> cmds = new ArrayList<>();
        for (int i = 0; i < remapCmdsModel.size(); i++) {
            cmds.add(remapCmdsModel.get(i));
        }
        remapsDoc.setRemapGroup(sel.toString(), cmds);
        refreshSub1Json();
    }

    private void syncRemapEntitiesToDoc() {
        List<String> cmds = new ArrayList<>();
        for (int i = 0; i < remapEntitiesModel.size(); i++) {
            cmds.add(remapEntitiesModel.get(i));
        }
        remapEntitiesDoc.setRemapEntities(cmds);
        refreshSub1Json();
    }

    private void refreshSub1Json() {
        sub1JsonArea.setText(getActiveSub1Doc().toPrettyJson());
        sub1JsonArea.setCaretPosition(0);
    }

    private void applySub1Json() {
        try {
            getActiveSub1Doc().replaceFromJson(sub1JsonArea.getText());
            populateSub1Ui();
        } catch (Exception ex) {
            showError(I18n.pick("Ошибка разбора JSON: ", "JSON parse error: ") + ex.getMessage());
        }
    }

    private void saveSub1() {
        stopEditing(creativeTabsTable);
        saveModConfigDoc(getActiveSub1Doc(), getActiveSub1Doc().getType().getDefaultFileName());
    }

    // =========================================================================
    // Sub-tab 2: General Balance, Farming & Pie Top Crust Types
    // =========================================================================

    private JPanel buildSubTab2GeneralFarming() {
        JPanel root = new JPanel(new BorderLayout(8, 8));
        root.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        top.add(new JLabel(I18n.pick("Конфиг:", "Config:")));
        top.add(sub2ModeCombo);

        JButton newBtn = new JButton(I18n.pick("По умолчанию", "New Default"));
        JButton loadBtn = new JButton(I18n.pick("Загрузить из мода", "Load from Mod"));
        JButton saveBtn = new JButton(I18n.pick("Сохранить", "Save"));
        VsTheme.styleAccentButton(saveBtn);
        top.add(newBtn);
        top.add(loadBtn);
        top.add(saveBtn);
        root.add(top, BorderLayout.NORTH);

        sub2CardPanel.add(buildGeneralForm(), "general");
        sub2CardPanel.add(buildFarmingForm(), "farming");
        sub2CardPanel.add(buildPieCrustForm(), "pie");

        JSplitPane split = new JSplitPane(
                JSplitPane.HORIZONTAL_SPLIT,
                wrapScroll(sub2CardPanel),
                buildLiveJsonPanel(sub2JsonArea, () -> applySub2Json())
        );
        split.setResizeWeight(0.62);
        root.add(split, BorderLayout.CENTER);

        sub2ModeCombo.addActionListener(e -> {
            showSub2Card();
            refreshSub2Json();
        });

        newBtn.addActionListener(e -> {
            switch (sub2ModeCombo.getSelectedIndex()) {
                case 0 -> generalDoc = ModConfigsDocument.createDefault(ConfigType.GENERAL);
                case 1 -> farmingDoc = ModConfigsDocument.createDefault(ConfigType.FARMING);
                case 2 -> pieCrustDoc = ModConfigsDocument.createDefault(ConfigType.PIE_TOP_CRUST_TYPES);
            }
            populateSub2Ui();
        });

        loadBtn.addActionListener(e -> loadConfigFromWorkspace(getActiveSub2Doc().getType()));
        saveBtn.addActionListener(e -> saveSub2());
        return root;
    }

    private JPanel buildGeneralForm() {
        JPanel panel = new JPanel();
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));

        // Modifiers
        JPanel mods = new JPanel(new GridBagLayout());
        mods.setBorder(BorderFactory.createTitledBorder(I18n.pick("Модификаторы баланса (general.json)", "Balance Modifiers (general.json)")));
        GridBagConstraints g = baseGbc();
        addFormRow(mods, g, 0, "perishSpeedModifier:", perishSpeedSpinner, "creatureDamageModifier:", creatureDamageSpinner);
        addFormRow(mods, g, 1, "toolDurabilityModifier:", toolDurabilitySpinner, "toolMiningSpeedModifier:", toolMiningSpeedSpinner);
        addFormRow(mods, g, 2, "hungerSpeedModifier:", hungerSpeedSpinner, "baseMoveSpeed:", baseMoveSpeedSpinner);
        addFormRowSingle(mods, g, 3, "sunBrightness (0..31):", sunBrightnessSpinner);
        panel.add(mods);

        // Start stacks
        JPanel stacksPanel = new JPanel(new BorderLayout(4, 4));
        stacksPanel.setBorder(BorderFactory.createTitledBorder(I18n.pick("Стартовые предметы (startStacks)", "Starting Stacks (startStacks)")));
        startStacksTable.setRowHeight(22);
        JScrollPane stacksScroll = new JScrollPane(startStacksTable);
        stacksScroll.setPreferredSize(new Dimension(420, 120));
        stacksPanel.add(stacksScroll, BorderLayout.CENTER);

        JPanel stackBtns = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        stackBtns.add(startStackTypeCombo);
        stackBtns.add(startStackCodeField);
        stackBtns.add(new JLabel("Qty:"));
        stackBtns.add(startStackQtySpinner);
        JButton addStackBtn = new JButton(I18n.pick("Добавить", "Add"));
        JButton remStackBtn = new JButton(I18n.pick("Удалить", "Remove"));
        stackBtns.add(addStackBtn);
        stackBtns.add(remStackBtn);
        stacksPanel.add(stackBtns, BorderLayout.SOUTH);
        panel.add(stacksPanel);

        // Light curves (32 levels)
        JPanel lightPanel = new JPanel(new BorderLayout(4, 4));
        lightPanel.setBorder(BorderFactory.createTitledBorder(I18n.pick("Кривые освещения (0..31): sunLightLevels & blockLightLevels", "Light Curves (0..31): sunLightLevels & blockLightLevels")));
        lightLevelsTable.setRowHeight(20);
        JScrollPane lightScroll = new JScrollPane(lightLevelsTable);
        lightScroll.setPreferredSize(new Dimension(420, 180));
        lightPanel.add(lightScroll, BorderLayout.CENTER);
        panel.add(lightPanel);

        // Listeners
        Runnable syncMods = () -> {
            if (loadingSub2) return;
            generalDoc.setPerishSpeedModifier(((Number) perishSpeedSpinner.getValue()).doubleValue());
            generalDoc.setCreatureDamageModifier(((Number) creatureDamageSpinner.getValue()).doubleValue());
            generalDoc.setToolDurabilityModifier(((Number) toolDurabilitySpinner.getValue()).doubleValue());
            generalDoc.setToolMiningSpeedModifier(((Number) toolMiningSpeedSpinner.getValue()).doubleValue());
            generalDoc.setHungerSpeedModifier(((Number) hungerSpeedSpinner.getValue()).doubleValue());
            generalDoc.setBaseMoveSpeed(((Number) baseMoveSpeedSpinner.getValue()).doubleValue());
            generalDoc.setSunBrightness(((Number) sunBrightnessSpinner.getValue()).intValue());
            refreshSub2Json();
        };
        perishSpeedSpinner.addChangeListener(e -> syncMods.run());
        creatureDamageSpinner.addChangeListener(e -> syncMods.run());
        toolDurabilitySpinner.addChangeListener(e -> syncMods.run());
        toolMiningSpeedSpinner.addChangeListener(e -> syncMods.run());
        hungerSpeedSpinner.addChangeListener(e -> syncMods.run());
        baseMoveSpeedSpinner.addChangeListener(e -> syncMods.run());
        sunBrightnessSpinner.addChangeListener(e -> syncMods.run());

        addStackBtn.addActionListener(e -> {
            String code = startStackCodeField.getText().trim();
            if (code.isEmpty()) return;
            startStacksModel.addRow(new Object[]{
                    comboText(startStackTypeCombo, "item"),
                    code,
                    ((Number) startStackQtySpinner.getValue()).intValue()
            });
            startStackCodeField.setText("");
            syncStartStacksToDoc();
        });
        remStackBtn.addActionListener(e -> {
            stopEditing(startStacksTable);
            int row = startStacksTable.getSelectedRow();
            if (row >= 0) {
                startStacksModel.removeRow(row);
                syncStartStacksToDoc();
            }
        });
        startStacksModel.addTableModelListener(e -> {
            if (!loadingSub2 && e.getType() == TableModelEvent.UPDATE) {
                syncStartStacksToDoc();
            }
        });
        lightLevelsModel.addTableModelListener(e -> {
            if (!loadingSub2 && e.getType() == TableModelEvent.UPDATE) {
                syncLightLevelsToDoc();
            }
        });

        return panel;
    }

    private JPanel buildFarmingForm() {
        JPanel panel = new JPanel(new BorderLayout(6, 6));
        panel.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));

        JPanel props = new JPanel(new GridBagLayout());
        props.setBorder(BorderFactory.createTitledBorder(I18n.pick("Параметры роста культур (farming.json)", "Crop Growth Parameters (farming.json)")));
        GridBagConstraints g = baseGbc();
        addFormRow(props, g, 0, "delayGrowthBelowSunLight:", delaySunLightSpinner, "lossPerLevel:", lossPerLevelSpinner);
        addFormRow(props, g, 1, "delayGrowthBelowTemperature:", delayTempSpinner, "lossPerDegree:", lossPerDegreeSpinner);
        panel.add(props, BorderLayout.NORTH);

        JPanel weedsPanel = new JPanel(new BorderLayout(4, 4));
        weedsPanel.setBorder(BorderFactory.createTitledBorder(I18n.pick("Сорняки на грядках (weedBlockCodes)", "Weed Blocks (weedBlockCodes)")));
        weedBlocksTable.setRowHeight(22);
        weedsPanel.add(new JScrollPane(weedBlocksTable), BorderLayout.CENTER);

        JPanel btns = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        btns.add(new JLabel(I18n.pick("Блок:", "Block:")));
        btns.add(weedAddCodeField);
        btns.add(new JLabel(I18n.pick("Шанс:", "Chance:")));
        btns.add(weedAddChanceSpinner);
        JButton addWeedBtn = new JButton(I18n.pick("Добавить", "Add"));
        JButton remWeedBtn = new JButton(I18n.pick("Удалить", "Remove"));
        btns.add(addWeedBtn);
        btns.add(remWeedBtn);
        weedsPanel.add(btns, BorderLayout.SOUTH);
        panel.add(weedsPanel, BorderLayout.CENTER);

        Runnable syncFarmingProps = () -> {
            if (loadingSub2) return;
            farmingDoc.setDelayGrowthBelowSunLight(((Number) delaySunLightSpinner.getValue()).intValue());
            farmingDoc.setLossPerLevel(((Number) lossPerLevelSpinner.getValue()).doubleValue());
            farmingDoc.setDelayGrowthBelowTemperature(((Number) delayTempSpinner.getValue()).doubleValue());
            farmingDoc.setLossPerDegree(((Number) lossPerDegreeSpinner.getValue()).doubleValue());
            refreshSub2Json();
        };
        delaySunLightSpinner.addChangeListener(e -> syncFarmingProps.run());
        lossPerLevelSpinner.addChangeListener(e -> syncFarmingProps.run());
        delayTempSpinner.addChangeListener(e -> syncFarmingProps.run());
        lossPerDegreeSpinner.addChangeListener(e -> syncFarmingProps.run());

        addWeedBtn.addActionListener(e -> {
            String code = weedAddCodeField.getText().trim();
            if (code.isEmpty()) return;
            weedBlocksModel.addRow(new Object[]{code, ((Number) weedAddChanceSpinner.getValue()).doubleValue()});
            weedAddCodeField.setText("");
            syncWeedsToDoc();
        });
        remWeedBtn.addActionListener(e -> {
            stopEditing(weedBlocksTable);
            int row = weedBlocksTable.getSelectedRow();
            if (row >= 0) {
                weedBlocksModel.removeRow(row);
                syncWeedsToDoc();
            }
        });
        weedBlocksModel.addTableModelListener(e -> {
            if (!loadingSub2 && e.getType() == TableModelEvent.UPDATE) {
                syncWeedsToDoc();
            }
        });
        return panel;
    }

    private JPanel buildPieCrustForm() {
        JPanel p = new JPanel(new BorderLayout(6, 6));
        p.setBorder(BorderFactory.createTitledBorder(I18n.pick("Типы верхней корочки пирогов (pietopcrusttypes.json — JSON Array)", "Pie Top Crust Types (pietopcrusttypes.json — JSON Array)")));
        pieCrustTable.setRowHeight(22);
        p.add(new JScrollPane(pieCrustTable), BorderLayout.CENTER);

        JPanel btns = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        JButton addBtn = new JButton(I18n.pick("+ Тип корочки", "+ Crust Type"));
        JButton remBtn = new JButton(I18n.pick("Удалить", "Remove"));
        btns.add(addBtn);
        btns.add(remBtn);
        p.add(btns, BorderLayout.SOUTH);

        addBtn.addActionListener(e -> {
            pieCrustModel.addRow(new Object[]{"custom", "origin/base/top crust custom/*"});
            syncPieCrustsToDoc();
        });
        remBtn.addActionListener(e -> {
            stopEditing(pieCrustTable);
            int row = pieCrustTable.getSelectedRow();
            if (row >= 0) {
                pieCrustModel.removeRow(row);
                syncPieCrustsToDoc();
            }
        });
        pieCrustModel.addTableModelListener(e -> {
            if (!loadingSub2 && e.getType() == TableModelEvent.UPDATE) {
                syncPieCrustsToDoc();
            }
        });
        return p;
    }

    private ModConfigsDocument getActiveSub2Doc() {
        return switch (sub2ModeCombo.getSelectedIndex()) {
            case 1 -> farmingDoc;
            case 2 -> pieCrustDoc;
            default -> generalDoc;
        };
    }

    private void showSub2Card() {
        String key = switch (sub2ModeCombo.getSelectedIndex()) {
            case 1 -> "farming";
            case 2 -> "pie";
            default -> "general";
        };
        sub2CardLayout.show(sub2CardPanel, key);
    }

    private void populateSub2Ui() {
        loadingSub2 = true;
        try {
            // General
            perishSpeedSpinner.setValue(generalDoc.getPerishSpeedModifier());
            creatureDamageSpinner.setValue(generalDoc.getCreatureDamageModifier());
            toolDurabilitySpinner.setValue(generalDoc.getToolDurabilityModifier());
            toolMiningSpeedSpinner.setValue(generalDoc.getToolMiningSpeedModifier());
            hungerSpeedSpinner.setValue(generalDoc.getHungerSpeedModifier());
            baseMoveSpeedSpinner.setValue(generalDoc.getBaseMoveSpeed());
            sunBrightnessSpinner.setValue(generalDoc.getSunBrightness());

            startStacksModel.setRowCount(0);
            for (StartStack s : generalDoc.getStartStacks()) {
                startStacksModel.addRow(new Object[]{s.type(), s.code(), s.quantity()});
            }

            lightLevelsModel.setRowCount(0);
            List<Double> sunLevels = generalDoc.getSunLightLevels();
            List<Double> blockLevels = generalDoc.getBlockLightLevels();
            int len = Math.max(32, Math.max(sunLevels.size(), blockLevels.size()));
            for (int i = 0; i < len; i++) {
                double sv = i < sunLevels.size() ? sunLevels.get(i) : 1.0;
                double bv = i < blockLevels.size() ? blockLevels.get(i) : 1.0;
                lightLevelsModel.addRow(new Object[]{i, sv, bv});
            }

            // Farming
            delaySunLightSpinner.setValue(farmingDoc.getDelayGrowthBelowSunLight());
            lossPerLevelSpinner.setValue(farmingDoc.getLossPerLevel());
            delayTempSpinner.setValue(farmingDoc.getDelayGrowthBelowTemperature());
            lossPerDegreeSpinner.setValue(farmingDoc.getLossPerDegree());
            weedBlocksModel.setRowCount(0);
            for (WeedBlockCode w : farmingDoc.getWeedBlockCodes()) {
                weedBlocksModel.addRow(new Object[]{w.code(), w.chance()});
            }

            // Pie crusts
            pieCrustModel.setRowCount(0);
            for (PieTopCrustType c : pieCrustDoc.getPieTopCrustTypes()) {
                pieCrustModel.addRow(new Object[]{c.code(), c.shapeElement()});
            }

            showSub2Card();
            refreshSub2Json();
        } finally {
            loadingSub2 = false;
        }
    }

    private void syncStartStacksToDoc() {
        List<StartStack> list = new ArrayList<>();
        for (int r = 0; r < startStacksModel.getRowCount(); r++) {
            String type = cellString(startStacksModel, r, 0);
            String code = cellString(startStacksModel, r, 1);
            int qty = Math.max(1, cellInt(startStacksModel, r, 2, 1));
            if (!code.isEmpty()) {
                list.add(new StartStack(type.isEmpty() ? "item" : type, code, qty));
            }
        }
        generalDoc.setStartStacks(list);
        refreshSub2Json();
    }

    private void syncLightLevelsToDoc() {
        List<Double> sun = new ArrayList<>();
        List<Double> block = new ArrayList<>();
        for (int r = 0; r < lightLevelsModel.getRowCount(); r++) {
            sun.add(cellDouble(lightLevelsModel, r, 1, 1.0));
            block.add(cellDouble(lightLevelsModel, r, 2, 1.0));
        }
        generalDoc.setSunLightLevels(sun);
        generalDoc.setBlockLightLevels(block);
        refreshSub2Json();
    }

    private void syncWeedsToDoc() {
        List<WeedBlockCode> list = new ArrayList<>();
        for (int r = 0; r < weedBlocksModel.getRowCount(); r++) {
            String code = cellString(weedBlocksModel, r, 0);
            if (!code.isEmpty()) {
                list.add(new WeedBlockCode(code, cellDouble(weedBlocksModel, r, 1, 1.0)));
            }
        }
        farmingDoc.setWeedBlockCodes(list);
        refreshSub2Json();
    }

    private void syncPieCrustsToDoc() {
        List<PieTopCrustType> list = new ArrayList<>();
        for (int r = 0; r < pieCrustModel.getRowCount(); r++) {
            String code = cellString(pieCrustModel, r, 0);
            if (!code.isEmpty()) {
                list.add(new PieTopCrustType(code, cellString(pieCrustModel, r, 1)));
            }
        }
        pieCrustDoc.setPieTopCrustTypes(list);
        refreshSub2Json();
    }

    private void refreshSub2Json() {
        sub2JsonArea.setText(getActiveSub2Doc().toPrettyJson());
        sub2JsonArea.setCaretPosition(0);
    }

    private void applySub2Json() {
        try {
            getActiveSub2Doc().replaceFromJson(sub2JsonArea.getText());
            populateSub2Ui();
        } catch (Exception ex) {
            showError(I18n.pick("Ошибка разбора JSON: ", "JSON parse error: ") + ex.getMessage());
        }
    }

    private void saveSub2() {
        stopEditing(startStacksTable);
        stopEditing(lightLevelsTable);
        stopEditing(weedBlocksTable);
        stopEditing(pieCrustTable);
        saveModConfigDoc(getActiveSub2Doc(), getActiveSub2Doc().getType().getDefaultFileName());
    }

    // =========================================================================
    // Sub-tab 3: Mob Extra Spawns (mobextraspawns.json)
    // =========================================================================

    private JPanel buildSubTab3MobExtraSpawns() {
        JPanel root = new JPanel(new BorderLayout(8, 8));
        root.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        top.add(new JLabel("mobextraspawns.json"));
        JButton newBtn = new JButton(I18n.pick("По умолчанию", "New Default"));
        JButton loadBtn = new JButton(I18n.pick("Загрузить из мода", "Load from Mod"));
        JButton saveBtn = new JButton(I18n.pick("Сохранить", "Save"));
        VsTheme.styleAccentButton(saveBtn);
        top.add(newBtn);
        top.add(loadBtn);
        top.add(saveBtn);
        root.add(top, BorderLayout.NORTH);

        JPanel form = new JPanel();
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
        form.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));

        // 1. Storm quantityMul
        JPanel qtyBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        qtyBar.setBorder(BorderFactory.createTitledBorder("temporalStormSpawns.spawnsByStormStrength"));
        qtyBar.add(new JLabel("quantityMul:"));
        qtyBar.add(stormQuantityMulSpinner);
        form.add(qtyBar);

        // 2. Variant Groups
        form.add(buildTableSection(
                I18n.pick("Группы вариантов шторма (variantGroups)", "Storm Variant Groups (variantGroups)"),
                stormVariantGroupsTable, 100,
                () -> {
                    stormVariantGroupsModel.addRow(new Object[]{"custommob", "custommob-surface, custommob-deep"});
                    syncStormVariantGroupsToDoc();
                },
                () -> {
                    stopEditing(stormVariantGroupsTable);
                    int r = stormVariantGroupsTable.getSelectedRow();
                    if (r >= 0) {
                        stormVariantGroupsModel.removeRow(r);
                        syncStormVariantGroupsToDoc();
                    }
                }
        ));

        // 3. Variant Quantity Muls
        form.add(buildTableSection(
                I18n.pick("Множители групп (variantQuantityMuls)", "Variant Quantity Multipliers (variantQuantityMuls)"),
                stormQtyMulsTable, 90,
                () -> {
                    stormQtyMulsModel.addRow(new Object[]{"custommob", 1.0});
                    syncStormQtyMulsToDoc();
                },
                () -> {
                    stopEditing(stormQtyMulsTable);
                    int r = stormQtyMulsTable.getSelectedRow();
                    if (r >= 0) {
                        stormQtyMulsModel.removeRow(r);
                        syncStormQtyMulsToDoc();
                    }
                }
        ));

        // 4. Spawn Patterns
        form.add(buildTableSection(
                I18n.pick("Паттерны штормов (spawnPatterns)", "Storm Spawn Patterns (spawnPatterns)"),
                stormPatternsTable, 110,
                () -> {
                    stormPatternsModel.addRow(new Object[]{"customstorm", 1.0, "drifter=0.5, shiver=0.5"});
                    syncStormPatternsToDoc();
                },
                () -> {
                    stopEditing(stormPatternsTable);
                    int r = stormPatternsTable.getSelectedRow();
                    if (r >= 0) {
                        stormPatternsModel.removeRow(r);
                        syncStormPatternsToDoc();
                    }
                }
        ));

        // 5. Rare Spawns
        JPanel rarePanel = new JPanel(new BorderLayout(4, 4));
        rarePanel.setBorder(BorderFactory.createTitledBorder("temporalStormSpawns.rareSpawns.variants"));
        rareSpawnsTable.setRowHeight(22);
        JScrollPane rareScroll = new JScrollPane(rareSpawnsTable);
        rareScroll.setPreferredSize(new Dimension(420, 95));
        rarePanel.add(rareScroll, BorderLayout.CENTER);
        JPanel rareBtns = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        rareBtns.add(new JLabel("code:"));
        rareBtns.add(rareSpawnCodeField);
        rareBtns.add(new JLabel("group:"));
        rareBtns.add(rareSpawnGroupField);
        rareBtns.add(new JLabel("chance:"));
        rareBtns.add(rareSpawnChanceSpinner);
        JButton addRareBtn = new JButton(I18n.pick("Добавить", "Add"));
        JButton remRareBtn = new JButton(I18n.pick("Удалить", "Remove"));
        rareBtns.add(addRareBtn);
        rareBtns.add(remRareBtn);
        rarePanel.add(rareBtns, BorderLayout.SOUTH);
        form.add(rarePanel);

        // 6. Devastation Area Spawns
        form.add(buildTableSection(
                "devastationAreaSpawns.quantities",
                devQuantitiesTable, 85,
                () -> {
                    devQuantitiesModel.addRow(new Object[]{"drifter", 1.0});
                    syncDevQuantitiesToDoc();
                },
                () -> {
                    stopEditing(devQuantitiesTable);
                    int r = devQuantitiesTable.getSelectedRow();
                    if (r >= 0) {
                        devQuantitiesModel.removeRow(r);
                        syncDevQuantitiesToDoc();
                    }
                }
        ));

        form.add(buildTableSection(
                "devastationAreaSpawns.variantGroups",
                devVariantGroupsTable, 90,
                () -> {
                    devVariantGroupsModel.addRow(new Object[]{"drifter", "drifter-tainted, drifter-corrupt"});
                    syncDevVariantGroupsToDoc();
                },
                () -> {
                    stopEditing(devVariantGroupsTable);
                    int r = devVariantGroupsTable.getSelectedRow();
                    if (r >= 0) {
                        devVariantGroupsModel.removeRow(r);
                        syncDevVariantGroupsToDoc();
                    }
                }
        ));

        JSplitPane split = new JSplitPane(
                JSplitPane.HORIZONTAL_SPLIT,
                wrapScroll(form),
                buildLiveJsonPanel(sub3JsonArea, () -> applySub3Json())
        );
        split.setResizeWeight(0.62);
        root.add(split, BorderLayout.CENTER);

        // Listeners
        newBtn.addActionListener(e -> {
            mobSpawnsDoc = ModConfigsDocument.createDefault(ConfigType.MOB_EXTRA_SPAWNS);
            populateSub3Ui();
        });
        loadBtn.addActionListener(e -> loadConfigFromWorkspace(ConfigType.MOB_EXTRA_SPAWNS));
        saveBtn.addActionListener(e -> saveSub3());

        stormQuantityMulSpinner.addChangeListener(e -> {
            if (loadingSub3) return;
            mobSpawnsDoc.setStormQuantityMul(((Number) stormQuantityMulSpinner.getValue()).doubleValue());
            refreshSub3Json();
        });
        stormVariantGroupsModel.addTableModelListener(e -> {
            if (!loadingSub3 && e.getType() == TableModelEvent.UPDATE) syncStormVariantGroupsToDoc();
        });
        stormQtyMulsModel.addTableModelListener(e -> {
            if (!loadingSub3 && e.getType() == TableModelEvent.UPDATE) syncStormQtyMulsToDoc();
        });
        stormPatternsModel.addTableModelListener(e -> {
            if (!loadingSub3 && e.getType() == TableModelEvent.UPDATE) syncStormPatternsToDoc();
        });
        addRareBtn.addActionListener(e -> {
            String code = rareSpawnCodeField.getText().trim();
            if (code.isEmpty()) return;
            rareSpawnsModel.addRow(new Object[]{
                    code,
                    rareSpawnGroupField.getText().trim(),
                    ((Number) rareSpawnChanceSpinner.getValue()).doubleValue()
            });
            rareSpawnCodeField.setText("");
            syncRareSpawnsToDoc();
        });
        remRareBtn.addActionListener(e -> {
            stopEditing(rareSpawnsTable);
            int r = rareSpawnsTable.getSelectedRow();
            if (r >= 0) {
                rareSpawnsModel.removeRow(r);
                syncRareSpawnsToDoc();
            }
        });
        rareSpawnsModel.addTableModelListener(e -> {
            if (!loadingSub3 && e.getType() == TableModelEvent.UPDATE) syncRareSpawnsToDoc();
        });
        devQuantitiesModel.addTableModelListener(e -> {
            if (!loadingSub3 && e.getType() == TableModelEvent.UPDATE) syncDevQuantitiesToDoc();
        });
        devVariantGroupsModel.addTableModelListener(e -> {
            if (!loadingSub3 && e.getType() == TableModelEvent.UPDATE) syncDevVariantGroupsToDoc();
        });

        return root;
    }

    private void populateSub3Ui() {
        loadingSub3 = true;
        try {
            stormQuantityMulSpinner.setValue(mobSpawnsDoc.getStormQuantityMul());

            stormVariantGroupsModel.setRowCount(0);
            for (Map.Entry<String, List<String>> e : mobSpawnsDoc.getStormVariantGroups().entrySet()) {
                stormVariantGroupsModel.addRow(new Object[]{e.getKey(), String.join(", ", e.getValue())});
            }

            stormQtyMulsModel.setRowCount(0);
            for (Map.Entry<String, Double> e : mobSpawnsDoc.getStormVariantQuantityMuls().entrySet()) {
                stormQtyMulsModel.addRow(new Object[]{e.getKey(), e.getValue()});
            }

            stormPatternsModel.setRowCount(0);
            for (SpawnPattern p : mobSpawnsDoc.getStormSpawnPatterns()) {
                stormPatternsModel.addRow(new Object[]{p.name(), p.weight(), formatDoubleMap(p.groupWeights())});
            }

            rareSpawnsModel.setRowCount(0);
            for (RareSpawnVariant v : mobSpawnsDoc.getRareSpawnVariants()) {
                rareSpawnsModel.addRow(new Object[]{v.code(), v.groupCode(), v.chancePerStorm()});
            }

            devQuantitiesModel.setRowCount(0);
            for (Map.Entry<String, Double> e : mobSpawnsDoc.getDevastationQuantities().entrySet()) {
                devQuantitiesModel.addRow(new Object[]{e.getKey(), e.getValue()});
            }

            devVariantGroupsModel.setRowCount(0);
            for (Map.Entry<String, List<String>> e : mobSpawnsDoc.getDevastationVariantGroups().entrySet()) {
                devVariantGroupsModel.addRow(new Object[]{e.getKey(), String.join(", ", e.getValue())});
            }

            refreshSub3Json();
        } finally {
            loadingSub3 = false;
        }
    }

    private void syncStormVariantGroupsToDoc() {
        mobSpawnsDoc.setStormVariantGroups(readStringListMapFromTable(stormVariantGroupsModel));
        refreshSub3Json();
    }

    private void syncStormQtyMulsToDoc() {
        mobSpawnsDoc.setStormVariantQuantityMuls(readDoubleMapFromTable(stormQtyMulsModel));
        refreshSub3Json();
    }

    private void syncStormPatternsToDoc() {
        List<SpawnPattern> patterns = new ArrayList<>();
        for (int r = 0; r < stormPatternsModel.getRowCount(); r++) {
            String name = cellString(stormPatternsModel, r, 0);
            if (!name.isEmpty()) {
                double weight = cellDouble(stormPatternsModel, r, 1, 1.0);
                Map<String, Double> gw = parseDoubleMap(cellString(stormPatternsModel, r, 2));
                patterns.add(new SpawnPattern(name, weight, gw));
            }
        }
        mobSpawnsDoc.setStormSpawnPatterns(patterns);
        refreshSub3Json();
    }

    private void syncRareSpawnsToDoc() {
        List<RareSpawnVariant> list = new ArrayList<>();
        for (int r = 0; r < rareSpawnsModel.getRowCount(); r++) {
            String code = cellString(rareSpawnsModel, r, 0);
            if (!code.isEmpty()) {
                list.add(new RareSpawnVariant(
                        code,
                        cellString(rareSpawnsModel, r, 1),
                        cellDouble(rareSpawnsModel, r, 2, 1.0)
                ));
            }
        }
        mobSpawnsDoc.setRareSpawnVariants(list);
        refreshSub3Json();
    }

    private void syncDevQuantitiesToDoc() {
        mobSpawnsDoc.setDevastationQuantities(readDoubleMapFromTable(devQuantitiesModel));
        refreshSub3Json();
    }

    private void syncDevVariantGroupsToDoc() {
        mobSpawnsDoc.setDevastationVariantGroups(readStringListMapFromTable(devVariantGroupsModel));
        refreshSub3Json();
    }

    private void refreshSub3Json() {
        sub3JsonArea.setText(mobSpawnsDoc.toPrettyJson());
        sub3JsonArea.setCaretPosition(0);
    }

    private void applySub3Json() {
        try {
            mobSpawnsDoc.replaceFromJson(sub3JsonArea.getText());
            populateSub3Ui();
        } catch (Exception ex) {
            showError(I18n.pick("Ошибка разбора JSON: ", "JSON parse error: ") + ex.getMessage());
        }
    }

    private void saveSub3() {
        stopEditing(stormVariantGroupsTable);
        stopEditing(stormQtyMulsTable);
        stopEditing(stormPatternsTable);
        stopEditing(rareSpawnsTable);
        stopEditing(devQuantitiesTable);
        stopEditing(devVariantGroupsTable);
        saveModConfigDoc(mobSpawnsDoc, ConfigType.MOB_EXTRA_SPAWNS.getDefaultFileName());
    }

    // =========================================================================
    // Sub-tab 4: Seraph Appearance & NPC Accessories
    // =========================================================================

    private JPanel buildSubTab4AppearanceAccessories() {
        JPanel root = new JPanel(new BorderLayout(8, 8));
        root.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        top.add(new JLabel(I18n.pick("Режим:", "Mode:")));
        top.add(sub4ModeCombo);

        JButton newBtn = new JButton(I18n.pick("По умолчанию", "New Default"));
        JButton loadBtn = new JButton(I18n.pick("Загрузить из мода", "Load from Mod"));
        JButton saveBtn = new JButton(I18n.pick("Сохранить", "Save"));
        VsTheme.styleAccentButton(saveBtn);
        top.add(newBtn);
        top.add(loadBtn);
        top.add(saveBtn);
        root.add(top, BorderLayout.NORTH);

        sub4CardPanel.add(buildSkinnablePartsForm(), "skinnable");
        sub4CardPanel.add(buildAccessoriesForm(), "accessories");

        JSplitPane split = new JSplitPane(
                JSplitPane.HORIZONTAL_SPLIT,
                wrapScroll(sub4CardPanel),
                buildLiveJsonPanel(sub4JsonArea, () -> applySub4Json())
        );
        split.setResizeWeight(0.62);
        root.add(split, BorderLayout.CENTER);

        sub4ModeCombo.addActionListener(e -> {
            boolean isSkinnable = sub4ModeCombo.getSelectedIndex() == 0;
            sub4CardLayout.show(sub4CardPanel, isSkinnable ? "skinnable" : "accessories");
            refreshSub4Json();
        });

        newBtn.addActionListener(e -> {
            if (sub4ModeCombo.getSelectedIndex() == 0) {
                skinnableDoc = ModConfigsDocument.createDefault(ConfigType.SERAPH_SKINNABLE_PARTS);
            } else {
                accessoriesDoc = ModConfigsDocument.createDefault(ConfigType.ACCESSORIES);
            }
            populateSub4Ui();
        });

        loadBtn.addActionListener(e -> {
            ModWorkspace ws = requireWorkspace();
            if (ws == null) return;
            String fileName = sub4ModeCombo.getSelectedIndex() == 0
                    ? ConfigType.SERAPH_SKINNABLE_PARTS.getDefaultFileName()
                    : ensureJsonSuffix(accessoriesFileField.getText(), "traderaccessories-female.json");
            Path target = ws.getAssetsDomainDir().resolve("config").resolve(fileName);
            if (!Files.isRegularFile(target)) {
                showInfo(I18n.pick("Файл ещё не создан: ", "File does not exist yet: ") + fileName);
                return;
            }
            openFile(target);
        });

        saveBtn.addActionListener(e -> saveSub4());
        return root;
    }

    private JPanel buildSkinnablePartsForm() {
        JPanel p = new JPanel(new BorderLayout(6, 6));
        p.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));

        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        bar.setBorder(BorderFactory.createTitledBorder(I18n.pick("Часть внешности серафима (seraphskinnableparts.json)", "Seraph Skinnable Part (seraphskinnableparts.json)")));
        skinnablePartCombo.setPreferredSize(new Dimension(200, 26));
        JButton addPartBtn = new JButton(I18n.pick("+ Часть", "+ Part"));
        JButton remPartBtn = new JButton(I18n.pick("Удалить", "Remove"));
        bar.add(new JLabel(I18n.pick("Часть:", "Part:")));
        bar.add(skinnablePartCombo);
        bar.add(addPartBtn);
        bar.add(remPartBtn);

        JPanel props = new JPanel(new GridBagLayout());
        GridBagConstraints g = baseGbc();
        skinnableTypeCombo.setEditable(true);
        addFormRow(props, g, 0, "code:", skinnableCodeField, "type:", skinnableTypeCombo);
        addFormRowSingle(props, g, 1, "shapeTemplate.base:", skinnableShapeTplField);

        JPanel north = new JPanel(new BorderLayout(4, 4));
        north.add(bar, BorderLayout.NORTH);
        north.add(props, BorderLayout.CENTER);
        p.add(north, BorderLayout.NORTH);

        JPanel varPanel = buildTableSection(
                I18n.pick("Варианты части (variants)", "Part Variants (variants)"),
                skinnableVariantsTable, 220,
                () -> {
                    skinnableVariantsModel.addRow(new Object[]{"custom", "variant1", ""});
                    syncActiveSkinnablePartToDoc();
                },
                () -> {
                    stopEditing(skinnableVariantsTable);
                    int r = skinnableVariantsTable.getSelectedRow();
                    if (r >= 0) {
                        skinnableVariantsModel.removeRow(r);
                        syncActiveSkinnablePartToDoc();
                    }
                }
        );
        p.add(varPanel, BorderLayout.CENTER);

        skinnablePartCombo.addActionListener(e -> {
            if (!loadingSub4) populateSelectedSkinnablePartFields();
        });
        addPartBtn.addActionListener(e -> {
            String code = JOptionPane.showInputDialog(this, I18n.pick("Код новой части (например hairbase):", "New part code (e.g. hairbase):"), "custompart");
            if (code != null && !code.isBlank()) {
                skinnablePartsCache.add(new SkinnablePart(code.trim(), "texture", null, new ArrayList<>()));
                skinnableDoc.setSkinnableParts(skinnablePartsCache);
                populateSub4Ui();
                skinnablePartCombo.setSelectedIndex(skinnablePartsCache.size() - 1);
            }
        });
        remPartBtn.addActionListener(e -> {
            int idx = skinnablePartCombo.getSelectedIndex();
            if (idx >= 0 && idx < skinnablePartsCache.size()) {
                skinnablePartsCache.remove(idx);
                skinnableDoc.setSkinnableParts(skinnablePartsCache);
                populateSub4Ui();
            }
        });
        skinnableCodeField.getDocument().addDocumentListener(SimpleDocListener.of(() -> {
            if (!loadingSub4) syncActiveSkinnablePartToDoc();
        }));
        skinnableShapeTplField.getDocument().addDocumentListener(SimpleDocListener.of(() -> {
            if (!loadingSub4) syncActiveSkinnablePartToDoc();
        }));
        skinnableTypeCombo.addActionListener(e -> {
            if (!loadingSub4) syncActiveSkinnablePartToDoc();
        });
        attachEditableComboListener(skinnableTypeCombo, () -> {
            if (!loadingSub4) syncActiveSkinnablePartToDoc();
        });
        skinnableVariantsModel.addTableModelListener(e -> {
            if (!loadingSub4 && e.getType() == TableModelEvent.UPDATE) {
                syncActiveSkinnablePartToDoc();
            }
        });
        return p;
    }

    private JPanel buildAccessoriesForm() {
        JPanel p = new JPanel();
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));

        JPanel fileBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        fileBar.setBorder(BorderFactory.createTitledBorder(I18n.pick("Имя файла аксессуаров", "Accessories File Name")));
        fileBar.add(new JLabel("config/"));
        fileBar.add(accessoriesFileField);
        fileBar.add(new JLabel(".json"));
        JButton presetTraderF = new JButton("trader-female");
        JButton presetTraderM = new JButton("trader-male");
        JButton presetVillagerF = new JButton("villager-female");
        presetTraderF.addActionListener(e -> accessoriesFileField.setText("traderaccessories-female"));
        presetTraderM.addActionListener(e -> accessoriesFileField.setText("traderaccessories-male"));
        presetVillagerF.addActionListener(e -> accessoriesFileField.setText("villageraccessories-female"));
        fileBar.add(presetTraderF);
        fileBar.add(presetTraderM);
        fileBar.add(presetVillagerF);
        p.add(fileBar);

        p.add(buildTableSection(
                I18n.pick("Варианты аксессуаров (variants)", "Accessory Variants (variants)"),
                accVariantsTable, 190,
                () -> {
                    accVariantsModel.addRow(new Object[]{"head-custom", "entity/humanoid/traderaccessories/head/beret", 1.0, "", ""});
                    syncAccVariantsToDoc();
                },
                () -> {
                    stopEditing(accVariantsTable);
                    int r = accVariantsTable.getSelectedRow();
                    if (r >= 0) {
                        accVariantsModel.removeRow(r);
                        syncAccVariantsToDoc();
                    }
                }
        ));

        p.add(buildTableSection(
                I18n.pick("Слоты экипировки (byslot)", "Equipment Slots (byslot)"),
                accSlotsTable, 150,
                () -> {
                    accSlotsModel.addRow(new Object[]{"head", "nothing-w10, head-custom"});
                    syncAccSlotsToDoc();
                },
                () -> {
                    stopEditing(accSlotsTable);
                    int r = accSlotsTable.getSelectedRow();
                    if (r >= 0) {
                        accSlotsModel.removeRow(r);
                        syncAccSlotsToDoc();
                    }
                }
        ));

        accVariantsModel.addTableModelListener(e -> {
            if (!loadingSub4 && e.getType() == TableModelEvent.UPDATE) syncAccVariantsToDoc();
        });
        accSlotsModel.addTableModelListener(e -> {
            if (!loadingSub4 && e.getType() == TableModelEvent.UPDATE) syncAccSlotsToDoc();
        });
        return p;
    }

    private void populateSub4Ui() {
        loadingSub4 = true;
        try {
            // Skinnable parts
            int prevIdx = skinnablePartCombo.getSelectedIndex();
            skinnablePartsCache = new ArrayList<>(skinnableDoc.getSkinnableParts());
            skinnablePartCombo.removeAllItems();
            for (int i = 0; i < skinnablePartsCache.size(); i++) {
                SkinnablePart sp = skinnablePartsCache.get(i);
                skinnablePartCombo.addItem("#" + (i + 1) + " — " + sp.code() + " [" + sp.type() + "]");
            }
            if (!skinnablePartsCache.isEmpty()) {
                int targetIdx = (prevIdx >= 0 && prevIdx < skinnablePartsCache.size()) ? prevIdx : 0;
                skinnablePartCombo.setSelectedIndex(targetIdx);
            }
            populateSelectedSkinnablePartFields();

            // Accessories
            accVariantsModel.setRowCount(0);
            for (AccessoryVariant v : accessoriesDoc.getAccessoryVariants()) {
                accVariantsModel.addRow(new Object[]{
                        v.key(),
                        v.base() != null ? v.base() : "",
                        v.weight() != null ? v.weight().toString() : "",
                        formatStringMap(v.overrideTextures()),
                        String.join(", ", v.disableElements())
                });
            }
            accSlotsModel.setRowCount(0);
            for (AccessorySlot s : accessoriesDoc.getAccessorySlots()) {
                accSlotsModel.addRow(new Object[]{s.code(), String.join(", ", s.variants())});
            }

            boolean isSkinnable = sub4ModeCombo.getSelectedIndex() == 0;
            sub4CardLayout.show(sub4CardPanel, isSkinnable ? "skinnable" : "accessories");
            refreshSub4Json();
        } finally {
            loadingSub4 = false;
        }
    }

    private void populateSelectedSkinnablePartFields() {
        boolean prev = loadingSub4;
        loadingSub4 = true;
        try {
            int idx = skinnablePartCombo.getSelectedIndex();
            skinnableVariantsModel.setRowCount(0);
            if (idx < 0 || idx >= skinnablePartsCache.size()) {
                skinnableCodeField.setText("");
                skinnableTypeCombo.setSelectedItem("texture");
                skinnableShapeTplField.setText("");
                return;
            }
            SkinnablePart sp = skinnablePartsCache.get(idx);
            skinnableCodeField.setText(sp.code());
            skinnableTypeCombo.setSelectedItem(sp.type());
            skinnableShapeTplField.setText(sp.shapeTemplateBase() != null ? sp.shapeTemplateBase() : "");
            for (SkinnablePartVariant v : sp.variants()) {
                skinnableVariantsModel.addRow(new Object[]{
                        v.category(),
                        v.code(),
                        v.texture() != null ? v.texture() : ""
                });
            }
        } finally {
            loadingSub4 = prev;
        }
    }

    private void syncActiveSkinnablePartToDoc() {
        int idx = skinnablePartCombo.getSelectedIndex();
        if (idx < 0 || idx >= skinnablePartsCache.size()) return;
        String code = skinnableCodeField.getText().trim();
        String type = comboText(skinnableTypeCombo, "texture");
        String tpl = skinnableShapeTplField.getText().trim();
        List<SkinnablePartVariant> vars = new ArrayList<>();
        for (int r = 0; r < skinnableVariantsModel.getRowCount(); r++) {
            String cat = cellString(skinnableVariantsModel, r, 0);
            String vc = cellString(skinnableVariantsModel, r, 1);
            String tex = cellString(skinnableVariantsModel, r, 2);
            if (!vc.isEmpty()) {
                vars.add(new SkinnablePartVariant(cat, vc, tex.isEmpty() ? null : tex));
            }
        }
        skinnablePartsCache.set(idx, new SkinnablePart(code.isEmpty() ? "part" : code, type, tpl.isEmpty() ? null : tpl, vars));
        skinnableDoc.setSkinnableParts(skinnablePartsCache);
        refreshSub4Json();
    }

    private void syncAccVariantsToDoc() {
        List<AccessoryVariant> list = new ArrayList<>();
        for (int r = 0; r < accVariantsModel.getRowCount(); r++) {
            String key = cellString(accVariantsModel, r, 0);
            if (key.isEmpty()) continue;
            String base = cellString(accVariantsModel, r, 1);
            Double weight = cellNullableDouble(accVariantsModel, r, 2);
            Map<String, String> overrides = parseStringMap(cellString(accVariantsModel, r, 3));
            List<String> disabled = splitCommaList(cellString(accVariantsModel, r, 4));
            list.add(new AccessoryVariant(key, base.isEmpty() ? null : base, weight, overrides, disabled));
        }
        accessoriesDoc.setAccessoryVariants(list);
        refreshSub4Json();
    }

    private void syncAccSlotsToDoc() {
        List<AccessorySlot> list = new ArrayList<>();
        for (int r = 0; r < accSlotsModel.getRowCount(); r++) {
            String code = cellString(accSlotsModel, r, 0);
            if (!code.isEmpty()) {
                list.add(new AccessorySlot(code, splitCommaList(cellString(accSlotsModel, r, 1))));
            }
        }
        accessoriesDoc.setAccessorySlots(list);
        refreshSub4Json();
    }

    private void refreshSub4Json() {
        ModConfigsDocument active = sub4ModeCombo.getSelectedIndex() == 0 ? skinnableDoc : accessoriesDoc;
        sub4JsonArea.setText(active.toPrettyJson());
        sub4JsonArea.setCaretPosition(0);
    }

    private void applySub4Json() {
        try {
            ModConfigsDocument active = sub4ModeCombo.getSelectedIndex() == 0 ? skinnableDoc : accessoriesDoc;
            active.replaceFromJson(sub4JsonArea.getText());
            populateSub4Ui();
        } catch (Exception ex) {
            showError(I18n.pick("Ошибка разбора JSON: ", "JSON parse error: ") + ex.getMessage());
        }
    }

    private void saveSub4() {
        stopEditing(skinnableVariantsTable);
        stopEditing(accVariantsTable);
        stopEditing(accSlotsTable);
        if (sub4ModeCombo.getSelectedIndex() == 0) {
            saveModConfigDoc(skinnableDoc, ConfigType.SERAPH_SKINNABLE_PARTS.getDefaultFileName());
        } else {
            String fileName = ensureJsonSuffix(accessoriesFileField.getText(), "traderaccessories-female.json");
            saveModConfigDoc(accessoriesDoc, fileName);
        }
    }

    // =========================================================================
    // Shared Helpers
    // =========================================================================

    private ModWorkspace resolveWorkspace() {
        if (workspaceOverride != null) {
            return workspaceOverride;
        }
        return workspaceSupplier.get();
    }

    private ModWorkspace requireWorkspace() {
        ModWorkspace ws = resolveWorkspace();
        if (ws == null) {
            showError(I18n.pick("Сначала откройте или создайте проект мода.", "Please open or create a mod workspace first."));
        }
        return ws;
    }

    private void loadConfigFromWorkspace(ConfigType type) {
        ModWorkspace ws = requireWorkspace();
        if (ws == null) return;
        Path target = ws.getAssetsDomainDir().resolve("config").resolve(type.getDefaultFileName());
        if (!Files.isRegularFile(target)) {
            showInfo(I18n.pick("Файл ещё не создан: ", "File does not exist yet: ") + target.getFileName());
            return;
        }
        openFile(target);
    }

    private void saveModConfigDoc(ModConfigsDocument doc, String fileName) {
        ModWorkspace ws = requireWorkspace();
        if (ws == null) return;
        String cleanName = fileName.trim().replace('\\', '/');
        if (cleanName.contains("..") || cleanName.contains("/")) {
            showError(I18n.pick("Некорректное имя файла: ", "Invalid file name: ") + fileName);
            return;
        }
        Path target = ws.getAssetsDomainDir().resolve("config").resolve(cleanName);
        try {
            doc.save(target);
            onWorkspaceChanged.run();
            refreshFromWorkspace();
            showInfo(I18n.pick("Сохранено: ", "Saved: ") + target.getFileName());
        } catch (IOException ex) {
            showError(I18n.pick("Не удалось сохранить файл: ", "Failed to save file: ") + ex.getMessage());
        }
    }

    private void notifyExternalAsset(ModAssetCatalog.CatalogEntry entry) {
        if (onExternalAssetPicked != null && entry != null) {
            onExternalAssetPicked.accept(entry);
        }
    }

    private static JPanel buildLiveJsonPanel(JTextArea area, Runnable onApply) {
        JPanel p = new JPanel(new BorderLayout(4, 4));
        p.setBorder(BorderFactory.createTitledBorder("Live JSON"));
        p.add(new JScrollPane(area), BorderLayout.CENTER);
        JPanel bottom = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 2));
        JButton applyBtn = new JButton(I18n.pick("Применить JSON", "Apply JSON"));
        applyBtn.addActionListener(e -> onApply.run());
        bottom.add(applyBtn);
        p.add(bottom, BorderLayout.SOUTH);
        return p;
    }

    private static JPanel buildTableSection(String title, JTable table, int prefHeight, Runnable onAdd, Runnable onRemove) {
        JPanel p = new JPanel(new BorderLayout(4, 4));
        p.setBorder(BorderFactory.createTitledBorder(title));
        table.setRowHeight(22);
        JScrollPane scroll = new JScrollPane(table);
        scroll.setPreferredSize(new Dimension(420, prefHeight));
        p.add(scroll, BorderLayout.CENTER);
        JPanel btns = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        JButton addBtn = new JButton(I18n.pick("Добавить", "Add"));
        JButton remBtn = new JButton(I18n.pick("Удалить", "Remove"));
        addBtn.addActionListener(e -> onAdd.run());
        remBtn.addActionListener(e -> onRemove.run());
        btns.add(addBtn);
        btns.add(remBtn);
        p.add(btns, BorderLayout.SOUTH);
        return p;
    }

    private static JScrollPane wrapScroll(JComponent comp) {
        JScrollPane scroll = new JScrollPane(comp);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getVerticalScrollBar().setUnitIncrement(14);
        return scroll;
    }

    private static JTextArea createJsonArea() {
        JTextArea area = new JTextArea();
        area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        area.setTabSize(2);
        return area;
    }

    private static JSpinner createDoubleSpinner(double val, double min, double max, double step) {
        JSpinner sp = new JSpinner(new SpinnerNumberModel(val, min, max, step));
        sp.setEditor(new JSpinner.NumberEditor(sp, "0.###"));
        return sp;
    }

    private static GridBagConstraints baseGbc() {
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(3, 4, 3, 4);
        g.fill = GridBagConstraints.HORIZONTAL;
        g.anchor = GridBagConstraints.WEST;
        return g;
    }

    private static void addFormRow(
            JPanel parent, GridBagConstraints g, int row,
            String label1, JComponent comp1,
            String label2, JComponent comp2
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

    private static void addFormRowSingle(JPanel parent, GridBagConstraints g, int row, String label, JComponent comp) {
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

    private static void attachEditableComboListener(JComboBox<String> combo, Runnable onChange) {
        Component editorComp = combo.getEditor().getEditorComponent();
        if (editorComp instanceof JTextField tf) {
            tf.getDocument().addDocumentListener(SimpleDocListener.of(onChange));
        }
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

    private static int cellInt(DefaultTableModel model, int row, int col, int fallback) {
        Integer v = cellNullableInt(model, row, col);
        return v != null ? v : fallback;
    }

    private static Integer cellNullableInt(DefaultTableModel model, int row, int col) {
        Object v = model.getValueAt(row, col);
        if (v instanceof Number n) return n.intValue();
        if (v == null) return null;
        String s = v.toString().trim();
        if (s.isEmpty()) return null;
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static double cellDouble(DefaultTableModel model, int row, int col, double fallback) {
        Double v = cellNullableDouble(model, row, col);
        return v != null ? v : fallback;
    }

    private static Double cellNullableDouble(DefaultTableModel model, int row, int col) {
        Object v = model.getValueAt(row, col);
        if (v instanceof Number n) return n.doubleValue();
        if (v == null) return null;
        String s = v.toString().trim().replace(',', '.');
        if (s.isEmpty()) return null;
        try {
            return Double.parseDouble(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static List<String> splitCommaList(String raw) {
        List<String> out = new ArrayList<>();
        if (raw == null || raw.isBlank()) return out;
        for (String part : raw.split(",")) {
            String clean = part.trim();
            if (!clean.isEmpty()) out.add(clean);
        }
        return out;
    }

    private static Map<String, List<String>> readStringListMapFromTable(DefaultTableModel model) {
        Map<String, List<String>> map = new LinkedHashMap<>();
        for (int r = 0; r < model.getRowCount(); r++) {
            String key = cellString(model, r, 0);
            if (!key.isEmpty()) {
                map.put(key, splitCommaList(cellString(model, r, 1)));
            }
        }
        return map;
    }

    private static Map<String, Double> readDoubleMapFromTable(DefaultTableModel model) {
        Map<String, Double> map = new LinkedHashMap<>();
        for (int r = 0; r < model.getRowCount(); r++) {
            String key = cellString(model, r, 0);
            if (!key.isEmpty()) {
                map.put(key, cellDouble(model, r, 1, 1.0));
            }
        }
        return map;
    }

    private static String formatDoubleMap(Map<String, Double> map) {
        if (map == null || map.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Double> e : map.entrySet()) {
            if (!sb.isEmpty()) sb.append(", ");
            sb.append(e.getKey()).append("=").append(e.getValue());
        }
        return sb.toString();
    }

    private static Map<String, Double> parseDoubleMap(String raw) {
        Map<String, Double> out = new LinkedHashMap<>();
        if (raw == null || raw.isBlank()) return out;
        for (String pair : raw.split("[,;]")) {
            int eq = pair.indexOf('=');
            if (eq > 0) {
                String k = pair.substring(0, eq).trim();
                String v = pair.substring(eq + 1).trim();
                if (!k.isEmpty()) {
                    try {
                        out.put(k, Double.parseDouble(v));
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
        }
        return out;
    }

    private static String formatStringMap(Map<String, String> map) {
        if (map == null || map.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : map.entrySet()) {
            if (!sb.isEmpty()) sb.append("; ");
            sb.append(e.getKey()).append("=").append(e.getValue());
        }
        return sb.toString();
    }

    private static Map<String, String> parseStringMap(String raw) {
        Map<String, String> out = new LinkedHashMap<>();
        if (raw == null || raw.isBlank()) return out;
        for (String pair : raw.split(";")) {
            int eq = pair.indexOf('=');
            if (eq > 0) {
                String k = pair.substring(0, eq).trim();
                String v = pair.substring(eq + 1).trim();
                if (!k.isEmpty() && !v.isEmpty()) {
                    out.put(k, v);
                }
            }
        }
        return out;
    }

    private static String stripJsonSuffix(String name) {
        if (name == null) return "";
        return name.toLowerCase(Locale.ROOT).endsWith(".json")
                ? name.substring(0, name.length() - 5)
                : name;
    }

    private static String ensureJsonSuffix(String raw, String fallback) {
        String clean = raw == null ? "" : raw.trim();
        if (clean.isEmpty()) return fallback;
        return clean.toLowerCase(Locale.ROOT).endsWith(".json") ? clean : clean + ".json";
    }

    private void showError(String message) {
        JOptionPane.showMessageDialog(this, message, I18n.pick("Ошибка", "Error"), JOptionPane.ERROR_MESSAGE);
    }

    private void showInfo(String message) {
        JOptionPane.showMessageDialog(this, message, I18n.pick("Готово", "Done"), JOptionPane.INFORMATION_MESSAGE);
    }
}
