package at.vintagestory.modelcreator.modstudio.gui;

import at.vintagestory.modelcreator.modstudio.I18n;
import at.vintagestory.modelcreator.modstudio.catalog.ModAssetCatalog;
import at.vintagestory.modelcreator.modstudio.json.VsJson;
import at.vintagestory.modelcreator.modstudio.project.ModWorkspace;
import at.vintagestory.modelcreator.modstudio.world.TreeStructureWorldDocument;
import at.vintagestory.modelcreator.modstudio.world.TreeStructureWorldDocument.Kind;
import at.vintagestory.modelcreator.modstudio.world.TreeStructureWorldDocument.NatFloatSpec;
import at.vintagestory.modelcreator.modstudio.world.TreeStructureWorldDocument.VillageSchematicRef;
import at.vintagestory.modelcreator.modstudio.world.WorldPropertyDocument;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import javax.swing.*;
import javax.swing.event.TableModelEvent;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.awt.event.MouseEvent;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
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
 * Advanced Worldgen &amp; WorldProperties editor tab for VS Mod Studio.
 * Contains five sub-tabs matching real Vintage Story 1.22 schemas:
 * <ol>
 *     <li>WorldProperties ({@code assets/<modid>/worldproperties/**&#47;*.json})</li>
 *     <li>TreeGen ({@code assets/<modid>/worldgen/treegen/*.json})</li>
 *     <li>Schematics ({@code assets/<modid>/worldgen/schematics/**&#47;*.json}) with 2D Y-slice viewer &amp; palette editor</li>
 *     <li>Structures ({@code structures.json}, {@code storystructures.json}, {@code villages.json}, {@code tileddungeons.json})</li>
 *     <li>Terrain &amp; Layers ({@code landforms.json}, {@code geologicprovinces.json}, {@code rockstrata.json},
 *         {@code blocklayers.json}, {@code global.json}, {@code treengenproperties.json})</li>
 * </ol>
 */
public class AdvancedWorldgenTab extends JPanel {

    private static final int LARGE_JSON_THRESHOLD = 200_000;
    private static final int LARGE_JSON_PREVIEW_CHARS = 40_000;

    private static final String[] NATFLOAT_DISTS = {
            "", "uniform", "gaussian", "inversegaussian", "invexp", "InvExp",
            "stronginvexp", "strongerinvexp", "verystronginvexp", "triangle", "dirac"
    };
    private static final String[] PLACEMENTS = {
            "surface", "underground", "SurfaceRuin", "shallowwater", "underwater", "Anywhere"
    };
    private static final String[] BUILD_MODES = {
            "", "ReplaceAll", "ReplaceMetaBlocks", "ReplaceAllNoAir", "ReplaceOnlyAir"
    };
    private static final String[] REMAP_GROUPS = {
            "", "standard", "underground"
    };
    private static final String[] GEN_DIRS = {
            "TopDown", "BottomUp"
    };
    private static final String[] ROCK_GROUPS = {
            "Sedimentary", "Metamorphic", "Igneous", "Volcanic"
    };
    private static final Kind[] STRUCTURE_KINDS = {
            Kind.STRUCTURES, Kind.STORY_STRUCTURES, Kind.VILLAGES, Kind.TILED_DUNGEONS
    };
    private static final Kind[] TERRAIN_KINDS = {
            Kind.LANDFORMS, Kind.GEOLOGIC_PROVINCES, Kind.ROCK_STRATA,
            Kind.BLOCK_LAYERS, Kind.GLOBAL, Kind.TREEGEN_PROPERTIES
    };

    private final Supplier<ModWorkspace> workspaceSupplier;
    private final Runnable onWorkspaceChanged;
    private ModWorkspace explicitWorkspace;
    private Consumer<ModAssetCatalog.CatalogEntry> onExternalAssetPicked;

    private final JTabbedPane subTabs = new JTabbedPane();

    // Top-level sub-tab panels & tutorial spotlight components
    private JPanel worldPropertiesPanel;
    private JPanel treeGenPanel;
    private JPanel schematicsPanel;
    private JPanel structuresPanel;
    private JPanel terrainConfigPanel;

    private JComponent worldPropVariantsComponent;
    private JComponent treeBlocksComponent;
    private JComponent schematicInspectorComponent;
    private JComponent structuresEditorComponent;
    private JComponent terrainEditorComponent;

    // =========================================================================
    // Sub-Tab 0: WorldProperties State & Controls
    // =========================================================================
    private WorldPropertyDocument wpDoc = WorldPropertyDocument.createWoodPreset();
    private boolean loadingWp = false;
    private boolean refreshingWpFiles = false;
    private int wpSelectedVariant = 0;

    private final JComboBox<String> wpFileCombo = new JComboBox<>();
    private final JTextField wpPathField = new JTextField("block/wood", 18);
    private final JTextField wpCodeField = new JTextField(18);
    private final DefaultTableModel wpVariantsModel = new DefaultTableModel(
            new Object[]{I18n.pick("Код варианта (code)", "Variant Code"), I18n.pick("Доп. свойства", "Extra Properties")}, 0
    ) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return column == 0;
        }
    };
    private final JTable wpVariantsTable = new JTable(wpVariantsModel);
    private final JTextField wpNewVariantField = new JTextField(14);
    private final JTextField wpPropKeyField = new JTextField(12);
    private final JTextField wpPropValField = new JTextField(14);
    private final JTextArea wpVariantExtraArea = createJsonArea(6, 32);
    private final LiveJsonPane wpJsonPane = new LiveJsonPane(
            I18n.pick("WorldProperty JSON (живой)", "Live WorldProperty JSON"),
            this::applyWpJson
    );

    // =========================================================================
    // Sub-Tab 1: TreeGen State & Controls
    // =========================================================================
    private TreeStructureWorldDocument treeDoc = TreeStructureWorldDocument.createTreePreset();
    private boolean loadingTree = false;
    private boolean refreshingTreeFiles = false;
    private int selectedTrunkIndex = 0;
    private int selectedBranchIndex = 0;

    private final JComboBox<String> treeFileCombo = new JComboBox<>();
    private final JTextField treeFileField = new JTextField("customoak", 16);
    private final JTextField treePropCodeField = new JTextField(16);
    private final JSpinner treeSizeMulSpinner = createDoubleSpinner(1.2, 0.05, 20.0, 0.05);
    private final JTextField treeSizeVarField = new JTextField(8);
    private final JSpinner treeYOffsetSpinner = createIntSpinner(0, -32, 32, 1);
    private final JCheckBox treeTropicalCheck = new JCheckBox("isTropical");

    private final JTextField treeLogField = new JTextField(20);
    private final JTextField treeOtherLogField = new JTextField(20);
    private final JSpinner treeOtherLogChanceSpinner = createDoubleSpinner(0.0, 0.0, 1.0, 0.005);
    private final JTextField treeLeavesField = new JTextField(20);
    private final JTextField treeLeavesBranchyField = new JTextField(20);
    private final JTextField treeVinesField = new JTextField(20);
    private final JTextField treeVinesEndField = new JTextField(20);
    private final JTextField treeMossField = new JTextField(20);
    private final JTextField treeSegmentBaseField = new JTextField(20);
    private final JTextField treeSegmentVariantsField = new JTextField(20);

    private final JComboBox<String> trunkSelectorCombo = new JComboBox<>();
    private final JSpinner trunkWidthLossSpinner = createDoubleSpinner(0.1, 0.0, 5.0, 0.01);
    private final JSpinner trunkDxSpinner = createDoubleSpinner(0.0, -16.0, 16.0, 0.25);
    private final JSpinner trunkDzSpinner = createDoubleSpinner(0.0, -16.0, 16.0, 0.25);
    private final JTextField trunkSegmentField = new JTextField(6);
    private final JTextField trunkWidthLossMulField = new JTextField(6);
    private final NatFloatControls trunkBranchStart = new NatFloatControls(0.3, 0.05, 0.0, 20.0, 0.05);
    private final NatFloatControls trunkBranchSpacing = new NatFloatControls(0.0, 0.0, 0.0, 20.0, 0.05);
    private final NatFloatControls trunkBranchVertAngle = new NatFloatControls(1.32, 0.0, -6.3, 6.3, 0.05);
    private final NatFloatControls trunkBranchHoriAngle = new NatFloatControls(0.0, 3.1415, -6.3, 6.3, 0.05);
    private final NatFloatControls trunkBranchQty = new NatFloatControls(10.0, 0.0, 0.0, 100.0, 0.5);
    private final NatFloatControls trunkBranchWidthMul = new NatFloatControls(0.1, 0.0, 0.0, 10.0, 0.05);
    private final NatFloatControls trunkDieAt = new NatFloatControls(0.002, 0.0, 0.0, 5.0, 0.005);

    private final JComboBox<String> branchSelectorCombo = new JComboBox<>();
    private final JSpinner branchWidthLossSpinner = createDoubleSpinner(0.08, 0.0, 5.0, 0.01);
    private final JSpinner branchGravityDragSpinner = createDoubleSpinner(0.0, -5.0, 5.0, 0.01);
    private final NatFloatControls branchStart = new NatFloatControls(0.0, 0.0, 0.0, 20.0, 0.05);
    private final NatFloatControls branchSpacing = new NatFloatControls(0.01, 0.0, 0.0, 20.0, 0.05);
    private final NatFloatControls branchVertAngle = new NatFloatControls(1.1, 0.2, -6.3, 6.3, 0.05);
    private final NatFloatControls branchHoriAngle = new NatFloatControls(0.0, 3.1415, -6.3, 6.3, 0.05);
    private final NatFloatControls branchQty = new NatFloatControls(1.0, 0.0, 0.0, 100.0, 0.5);
    private final NatFloatControls branchWidthMul = new NatFloatControls(0.5, 0.0, 0.0, 10.0, 0.05);

    private final LiveJsonPane treeJsonPane = new LiveJsonPane(
            I18n.pick("TreeGen JSON (живой)", "Live TreeGen JSON"),
            this::applyTreeJson
    );

    // =========================================================================
    // Sub-Tab 2: Schematics State & Controls
    // =========================================================================
    private TreeStructureWorldDocument schematicDoc = TreeStructureWorldDocument.createSchematicStub();
    private boolean loadingSchematic = false;
    private boolean refreshingSchematicFiles = false;

    private final JComboBox<String> schematicFileCombo = new JComboBox<>();
    private final JTextField schematicPathField = new JTextField("custom/stub", 18);
    private final JLabel schemDimsLabel = new JLabel("0 × 0 × 0");
    private final JTextField schemGameVersionField = new JTextField(12);
    private final JSpinner schemReplaceModeSpinner = createIntSpinner(2, 0, 10, 1);
    private final JSpinner schemEntranceRotSpinner = createIntSpinner(-1, -1, 360, 90);
    private final JLabel schemCountsLabel = new JLabel();
    private final JSlider schemSliceSlider = new JSlider(0, 0, 0);
    private final JLabel schemSliceYLabel = new JLabel("Y = 0");
    private final SchematicSliceCanvas schemSliceCanvas = new SchematicSliceCanvas();
    private final DefaultTableModel schemBlocksModel = new DefaultTableModel(
            new Object[]{"ID", I18n.pick("Код блока (BlockCode)", "Block Code"), I18n.pick("Кол-во", "Count")}, 0
    ) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final JTable schemBlocksTable = new JTable(schemBlocksModel);
    private final JTextField schemReplaceBlockField = new JTextField(22);
    private final DefaultTableModel schemItemsModel = new DefaultTableModel(
            new Object[]{"ID", I18n.pick("Код предмета (ItemCode)", "Item Code")}, 0
    ) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final JTable schemItemsTable = new JTable(schemItemsModel);
    private final JTextField schemReplaceItemField = new JTextField(22);
    private final LiveJsonPane schemJsonPane = new LiveJsonPane(
            I18n.pick("Schematic JSON (живой)", "Live Schematic JSON"),
            this::applySchematicJson
    );

    // =========================================================================
    // Sub-Tab 3: Structures State & Controls
    // =========================================================================
    private TreeStructureWorldDocument structDoc = TreeStructureWorldDocument.createStructurePreset();
    private boolean loadingStruct = false;
    private boolean refreshingStructFiles = false;

    private final JComboBox<Kind> structKindCombo = new JComboBox<>(STRUCTURE_KINDS);
    private final JComboBox<String> structFileCombo = new JComboBox<>();
    private final JComboBox<String> structEntryCombo = new JComboBox<>();
    private final JTextField structPathField = new JTextField("structures", 16);

    // File-level fields
    private final JPanel structRootPropsPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 2));
    private final JSpinner structChanceMulSpinner = createDoubleSpinner(0.46, 0.0, 100.0, 0.05);
    private final JSpinner dungeonMinDistSpinner = createIntSpinner(1500, 0, 100000, 50);
    private final JSpinner dungeonStoryMinDistSpinner = createIntSpinner(1000, 0, 100000, 50);

    // Common entry fields
    private final JTextField structCodeField = new JTextField(16);
    private final JTextField structNameField = new JTextField(18);
    private final JTextField structGroupField = new JTextField(14);
    private final JSpinner structChanceSpinner = createDoubleSpinner(1.0, 0.0, 1000.0, 0.1);
    private final JComboBox<String> structPlacementCombo = new JComboBox<>(PLACEMENTS);
    private final JSpinner structOffsetYSpinner = createIntSpinner(0, -128, 128, 1);
    private final JSpinner structMinGroupDistSpinner = createIntSpinner(0, 0, 50000, 50);
    private final JComboBox<String> structBuildModeCombo = new JComboBox<>(BUILD_MODES);
    private final JComboBox<String> structRockRemapCombo = new JComboBox<>(REMAP_GROUPS);
    private final JComboBox<String> structWoodRemapCombo = new JComboBox<>(REMAP_GROUPS);
    private final JCheckBox structSuppressTreesCheck = new JCheckBox("suppressTrees");
    private final JCheckBox structSuppressRivuletsCheck = new JCheckBox("suppressRivulets");
    private final JCheckBox structBuildProtectedCheck = new JCheckBox("buildProtected");
    private final JCheckBox structPostPassCheck = new JCheckBox("postPass");

    // Climate fields (blank = omitted in JSON)
    private final JTextField structMinTempField = new JTextField(6);
    private final JTextField structMaxTempField = new JTextField(6);
    private final JTextField structMinRainField = new JTextField(6);
    private final JTextField structMaxRainField = new JTextField(6);
    private final JTextField structMinForestField = new JTextField(6);
    private final JTextField structMaxForestField = new JTextField(6);

    // Simple schematics list (structures / storystructures)
    private final JPanel structSimpleSchemsSec = new JPanel(new BorderLayout(4, 4));
    private final DefaultListModel<String> structSchemsListModel = new DefaultListModel<>();
    private final JList<String> structSchemsList = new JList<>(structSchemsListModel);
    private final JTextField structAddSchemField = new JTextField(22);

    // Story-specific panel
    private final JPanel storySpecificPanel = new JPanel(new GridBagLayout());
    private final JTextField storyDependsField = new JTextField(14);
    private final JSpinner storyMinXSpinner = createIntSpinner(-1000, -100000, 100000, 100);
    private final JSpinner storyMaxXSpinner = createIntSpinner(1000, -100000, 100000, 100);
    private final JSpinner storyMinZSpinner = createIntSpinner(1000, -100000, 100000, 100);
    private final JSpinner storyMaxZSpinner = createIntSpinner(2000, -100000, 100000, 100);
    private final JTextField storyLandformField = new JTextField(14);
    private final JSpinner storyLandformRadiusSpinner = createIntSpinner(200, 0, 5000, 25);
    private final JTextField storyProtNameField = new JTextField(16);
    private final JTextField storyProtDescField = new JTextField(16);

    // Village-specific panel
    private final JPanel villageSpecificPanel = new JPanel(new BorderLayout(6, 6));
    private final JTextField villageGeneratorField = new JTextField(16);
    private final NatFloatControls villageQtyControls = new NatFloatControls(4.0, 3.0, 0.0, 100.0, 0.5);
    private final DefaultTableModel villageSchemsModel = new DefaultTableModel(
            new Object[]{I18n.pick("Путь схематики", "Schematic Path"), "weight", "minQuantity", "maxQuantity"}, 0
    );
    private final JTable villageSchemsTable = new JTable(villageSchemsModel);
    private final JTextField villageAddPathField = new JTextField(20);
    private final JSpinner villageAddWeightSpinner = createDoubleSpinner(30.0, 0.0, 1000.0, 5.0);

    // TiledDungeon-specific panel
    private final JPanel dungeonSpecificPanel = new JPanel(new GridBagLayout());
    private final JCheckBox dungeonWorldgenCheck = new JCheckBox("worldgen", true);
    private final JTextField dungeonStartField = new JTextField(22);
    private final JTextField dungeonSurfaceField = new JTextField(22);
    private final JTextField dungeonConnectorField = new JTextField(14);
    private final JSpinner dungeonMinSpawnDistSpinner = createIntSpinner(1000, 0, 100000, 50);
    private final JSpinner dungeonSurfaceYOffsetSpinner = createIntSpinner(-3, -64, 64, 1);
    private final JSpinner dungeonMinDepthSpinner = createIntSpinner(20, 0, 256, 2);
    private final JSpinner dungeonMaxDepthSpinner = createIntSpinner(40, 0, 256, 2);
    private final JSpinner dungeonMinTilesSpinner = createIntSpinner(7, 1, 500, 1);
    private final JSpinner dungeonMaxTilesSpinner = createIntSpinner(12, 1, 500, 1);
    private final JLabel dungeonTilesCountLabel = new JLabel();

    private final LiveJsonPane structJsonPane = new LiveJsonPane(
            I18n.pick("Structures JSON (живой)", "Live Structures JSON"),
            this::applyStructJson
    );

    // =========================================================================
    // Sub-Tab 4: Terrain & Layers State & Controls
    // =========================================================================
    private TreeStructureWorldDocument terrainDoc = TreeStructureWorldDocument.createLandformPreset();
    private boolean loadingTerrain = false;
    private boolean refreshingTerrainFiles = false;

    private final JComboBox<Kind> terrainKindCombo = new JComboBox<>(TERRAIN_KINDS);
    private final JComboBox<String> terrainFileCombo = new JComboBox<>();
    private final JComboBox<String> terrainEntryCombo = new JComboBox<>();
    private final JButton terrainAddEntryBtn = new JButton("+");
    private final JButton terrainDupEntryBtn = new JButton(I18n.pick("Дубл.", "Dup"));
    private final JButton terrainRemEntryBtn = new JButton("-");
    private final JComboBox<String> terrainTreePropListCombo = new JComboBox<>(new String[]{"treegens", "shrubgens"});
    private final JTextField terrainPathField = new JTextField("landforms", 16);
    private final CardLayout terrainCardLayout = new CardLayout();
    private final JPanel terrainCardsPanel = new JPanel(terrainCardLayout);

    // Landforms card
    private final JTextField lfRootCodeField = new JTextField(14);
    private final JTextField lfCodeField = new JTextField(18);
    private final JTextField lfColorField = new JTextField(10);
    private final JPanel lfColorSwatch = new JPanel();
    private final JSpinner lfWeightSpinner = createDoubleSpinner(5.0, 0.0, 1000.0, 1.0);
    private final JCheckBox lfUseClimateCheck = new JCheckBox("useClimateMap");
    private final JTextField lfMinTempField = new JTextField(6);
    private final JTextField lfMinRainField = new JTextField(6);
    private final JTextField lfOctavesField = new JTextField(32);
    private final JTextField lfOctaveThresholdsField = new JTextField(32);
    private final JTextField lfYKeyPosField = new JTextField(32);
    private final JTextField lfYKeyThreshField = new JTextField(32);

    // GeologicProvinces card
    private final JTextField gpRootCodeField = new JTextField(14);
    private final JTextField gpCodeField = new JTextField(18);
    private final JTextField gpColorField = new JTextField(10);
    private final JPanel gpColorSwatch = new JPanel();
    private final JSpinner gpWeightSpinner = createDoubleSpinner(50.0, 0.0, 1000.0, 5.0);
    private final JTextField gpSedMaxField = new JTextField(8);
    private final JTextField gpMetMaxField = new JTextField(8);
    private final JTextField gpIgnMaxField = new JTextField(8);
    private final JTextField gpVolMaxField = new JTextField(8);

    // RockStrata card
    private final JTextField rsRootCodeField = new JTextField(14);
    private final JTextField rsBlockCodeField = new JTextField(22);
    private final JComboBox<String> rsGenDirCombo = new JComboBox<>(GEN_DIRS);
    private final JComboBox<String> rsRockGroupCombo = new JComboBox<>(ROCK_GROUPS);
    private final JTextField rsAmplitudesField = new JTextField(28);
    private final JTextField rsThresholdsField = new JTextField(28);
    private final JTextField rsFrequenciesField = new JTextField(28);

    // BlockLayers card
    private final JSpinner blTransitionSpinner = createDoubleSpinner(0.0, 0.0, 1.0, 0.005);
    private final JTextField blSnowBlockField = new JTextField(18);
    private final JTextField blBeachBlockField = new JTextField(18);
    private final JTextField blNameField = new JTextField(18);
    private final JTextField blIdField = new JTextField(16);
    private final JTextField blBlockCodeField = new JTextField(22);
    private final JTextField blMinTempField = new JTextField(6);
    private final JTextField blMaxTempField = new JTextField(6);
    private final JTextField blMinRainField = new JTextField(6);
    private final JTextField blMaxRainField = new JTextField(6);
    private final JTextField blMinFertField = new JTextField(6);
    private final JTextField blMaxFertField = new JTextField(6);
    private final JTextField blMinYField = new JTextField(6);
    private final JTextField blMaxYField = new JTextField(6);
    private final JLabel blSubRulesInfoLabel = new JLabel();

    // Global card
    private final Map<String, JTextField> globalStringFields = new LinkedHashMap<>();
    private final JSpinner globalWaterRapidsChanceSpinner = createDoubleSpinner(0.025, 0.0, 1.0, 0.005);
    private final JSpinner globalNeutralSpawnSpinner = createDoubleSpinner(1.0, 0.0, 100.0, 0.1);

    // TreeGenProperties card
    private final NatFloatControls tgpTreesPerChunk = new NatFloatControls(70.0, 40.0, 0.0, 1000.0, 5.0);
    private final NatFloatControls tgpShrubsPerChunk = new NatFloatControls(90.0, 40.0, 0.0, 1000.0, 5.0);
    private final JTextField tgpVinesGenField = new JTextField(18);
    private final JTextField tgpVinesEndField = new JTextField(18);
    private final JSpinner tgpVinesMinRainSpinner = createDoubleSpinner(0.5, 0.0, 1.0, 0.05);
    private final JSpinner tgpVinesMinTempSpinner = createDoubleSpinner(15.0, -50.0, 50.0, 1.0);
    private final JTextField tgpGeneratorField = new JTextField(18);
    private final JSpinner tgpWeightSpinner = createDoubleSpinner(50.0, 0.0, 1000.0, 5.0);
    private final JTextField tgpMinTempField = new JTextField(6);
    private final JTextField tgpMaxTempField = new JTextField(6);
    private final JTextField tgpMinRainField = new JTextField(6);
    private final JTextField tgpMaxRainField = new JTextField(6);
    private final JTextField tgpMinFertField = new JTextField(6);
    private final JTextField tgpMaxFertField = new JTextField(6);
    private final JTextField tgpMinForestField = new JTextField(6);
    private final JTextField tgpMaxForestField = new JTextField(6);
    private final JTextField tgpMinHeightField = new JTextField(6);
    private final JTextField tgpMaxHeightField = new JTextField(6);
    private final JTextField tgpMinSizeField = new JTextField(6);
    private final JTextField tgpMaxSizeField = new JTextField(6);
    private final JTextField tgpSuitBonusField = new JTextField(6);

    private final LiveJsonPane terrainJsonPane = new LiveJsonPane(
            I18n.pick("Terrain/Config JSON (живой)", "Live Terrain/Config JSON"),
            this::applyTerrainJson
    );

    // =========================================================================
    // Constructors & Public API
    // =========================================================================

    public AdvancedWorldgenTab() {
        this(() -> null, null);
    }

    public AdvancedWorldgenTab(Supplier<ModWorkspace> workspaceSupplier, Runnable onWorkspaceChanged) {
        this.workspaceSupplier = workspaceSupplier != null ? workspaceSupplier : () -> null;
        this.onWorkspaceChanged = onWorkspaceChanged;

        setLayout(new BorderLayout(6, 6));
        setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));

        worldPropertiesPanel = buildWorldPropertiesPanel();
        treeGenPanel = buildTreeGenPanel();
        schematicsPanel = buildSchematicsPanel();
        structuresPanel = buildStructuresPanel();
        terrainConfigPanel = buildTerrainConfigPanel();

        subTabs.addTab(I18n.pick("WorldProperties", "WorldProperties"), worldPropertiesPanel);
        subTabs.addTab(I18n.pick("Деревья (TreeGen)", "Trees (TreeGen)"), treeGenPanel);
        subTabs.addTab(I18n.pick("Схематики (Schematics)", "Schematics"), schematicsPanel);
        subTabs.addTab(I18n.pick("Структуры (Structures)", "Structures"), structuresPanel);
        subTabs.addTab(I18n.pick("Рельеф и слои (Terrain)", "Terrain & Layers"), terrainConfigPanel);

        add(subTabs, BorderLayout.CENTER);

        populateWpUi();
        populateTreeUi();
        populateSchematicUi();
        populateStructUi();
        populateTerrainUi();
        refreshFromWorkspace();
    }

    public void setWorkspace(ModWorkspace workspace) {
        this.explicitWorkspace = workspace;
        refreshFromWorkspace();
    }

    public void refreshFromWorkspace() {
        ModWorkspace ws = getWorkspace();
        refreshFileCombo(wpFileCombo, ws != null ? listJsonFiles(getWorldPropertiesDir(ws)) : List.of(),
                ws != null ? getWorldPropertiesDir(ws) : null, () -> refreshingWpFiles = true, () -> refreshingWpFiles = false);
        refreshFileCombo(treeFileCombo, ws != null ? listJsonFiles(getTreeGenDir(ws)) : List.of(),
                ws != null ? getTreeGenDir(ws) : null, () -> refreshingTreeFiles = true, () -> refreshingTreeFiles = false);
        refreshFileCombo(schematicFileCombo, ws != null ? listJsonFiles(getSchematicsDir(ws)) : List.of(),
                ws != null ? getSchematicsDir(ws) : null, () -> refreshingSchematicFiles = true, () -> refreshingSchematicFiles = false);

        List<Path> worldgenRootFiles = ws != null ? listTopLevelWorldgenJson(getWorldgenDir(ws)) : List.of();
        List<Path> structFiles = new ArrayList<>();
        List<Path> terrainFiles = new ArrayList<>();
        for (Path p : worldgenRootFiles) {
            Kind k = TreeStructureWorldDocument.detectKind(p);
            if (isStructureKind(k)) {
                structFiles.add(p);
            } else if (isTerrainKind(k)) {
                terrainFiles.add(p);
            }
        }
        refreshFileCombo(structFileCombo, structFiles, ws != null ? getWorldgenDir(ws) : null,
                () -> refreshingStructFiles = true, () -> refreshingStructFiles = false);
        refreshFileCombo(terrainFileCombo, terrainFiles, ws != null ? getWorldgenDir(ws) : null,
                () -> refreshingTerrainFiles = true, () -> refreshingTerrainFiles = false);
    }

    public void setOnExternalAssetPicked(Consumer<ModAssetCatalog.CatalogEntry> listener) {
        this.onExternalAssetPicked = listener;
    }

    public void selectSubTab(int index) {
        if (index >= 0 && index < subTabs.getTabCount()) {
            subTabs.setSelectedIndex(index);
        }
    }

    /**
     * Opens any WorldProperties or advanced Worldgen JSON file, switching automatically to the appropriate sub-tab.
     */
    public void openFile(Path path) {
        if (path == null) {
            return;
        }
        String norm = path.toAbsolutePath().normalize().toString().replace('\\', '/').toLowerCase(Locale.ROOT);
        if (norm.contains("/worldproperties/")) {
            try {
                wpDoc = WorldPropertyDocument.load(path);
                wpSelectedVariant = 0;
                wpPathField.setText(extractRelativeStem(path, this::getWorldPropertiesDir));
                selectSubTab(0);
                populateWpUi();
            } catch (IOException ex) {
                showError(I18n.pick("Не удалось открыть WorldProperty: ", "Failed to open WorldProperty: ") + ex.getMessage());
            }
            return;
        }

        try {
            TreeStructureWorldDocument doc = TreeStructureWorldDocument.load(path);
            Kind k = doc.getKind();
            if (k == Kind.TREEGEN) {
                treeDoc = doc;
                selectedTrunkIndex = 0;
                selectedBranchIndex = 0;
                treeFileField.setText(extractRelativeStem(path, this::getTreeGenDir));
                selectSubTab(1);
                populateTreeUi();
            } else if (k == Kind.SCHEMATIC) {
                schematicDoc = doc;
                schematicPathField.setText(extractRelativeStem(path, this::getSchematicsDir));
                selectSubTab(2);
                populateSchematicUi();
            } else if (isStructureKind(k)) {
                structDoc = doc;
                structPathField.setText(extractRelativeStem(path, this::getWorldgenDir));
                selectSubTab(3);
                populateStructUi();
            } else if (isTerrainKind(k)) {
                terrainDoc = doc;
                terrainPathField.setText(extractRelativeStem(path, this::getWorldgenDir));
                selectSubTab(4);
                populateTerrainUi();
            } else {
                // Fallback to Terrain & Config tab as generic worldgen JSON
                terrainDoc = doc;
                terrainPathField.setText(extractRelativeStem(path, this::getWorldgenDir));
                selectSubTab(4);
                populateTerrainUi();
            }
        } catch (IOException ex) {
            showError(I18n.pick("Не удалось открыть worldgen-файл: ", "Failed to open worldgen file: ") + ex.getMessage());
        }
    }

    // ===== Public Tutorial & Component Getters =====

    public JTabbedPane getSubTabs() {
        return subTabs;
    }

    public JComponent getWorldPropertiesPanel() {
        return worldPropertiesPanel;
    }

    public JComponent getTreeGenPanel() {
        return treeGenPanel;
    }

    public JComponent getSchematicsPanel() {
        return schematicsPanel;
    }

    public JComponent getStructuresPanel() {
        return structuresPanel;
    }

    public JComponent getTerrainConfigPanel() {
        return terrainConfigPanel;
    }

    public JComponent getWorldPropVariantsComponent() {
        return worldPropVariantsComponent;
    }

    public JComponent getTreeBlocksComponent() {
        return treeBlocksComponent;
    }

    public JComponent getSchematicInspectorComponent() {
        return schematicInspectorComponent;
    }

    public JComponent getStructuresEditorComponent() {
        return structuresEditorComponent;
    }

    public JComponent getTerrainEditorComponent() {
        return terrainEditorComponent;
    }

    // =========================================================================
    // Sub-Tab 0: WorldProperties
    // =========================================================================

    private JPanel buildWorldPropertiesPanel() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        top.add(new JLabel(I18n.pick("Файлы мода:", "Mod files:")));
        wpFileCombo.setPrototypeDisplayValue("block/ore-graded.json");
        top.add(wpFileCombo);

        top.add(Box.createHorizontalStrut(6));
        top.add(new JLabel(I18n.pick("Пресет:", "Preset:")));
        JButton woodBtn = new JButton(I18n.pick("Дерево", "Wood"));
        JButton metalBtn = new JButton(I18n.pick("Металл", "Metal"));
        JButton rockBtn = new JButton(I18n.pick("Породы", "Rock"));
        JButton listBtn = new JButton(I18n.pick("Простой список", "Simple List"));
        top.add(woodBtn);
        top.add(metalBtn);
        top.add(rockBtn);
        top.add(listBtn);

        top.add(Box.createHorizontalStrut(6));
        top.add(new JLabel(I18n.pick("Путь:", "Path:")));
        top.add(wpPathField);
        top.add(new JLabel(".json"));
        JButton saveBtn = new JButton(I18n.pick("Сохранить в worldproperties/", "Save to worldproperties/"));
        VsTheme.styleAccentButton(saveBtn);
        top.add(saveBtn);
        panel.add(top, BorderLayout.NORTH);

        JPanel left = new JPanel(new BorderLayout(6, 6));
        JPanel codeBar = new JPanel(new GridBagLayout());
        codeBar.setBorder(BorderFactory.createTitledBorder(I18n.pick("Свойство мира (WorldProperty)", "WorldProperty Header")));
        GridBagConstraints g = gbc();
        addFormRowSingle(codeBar, g, 0, "code:", wpCodeField);
        left.add(codeBar, BorderLayout.NORTH);

        JPanel variantsSec = new JPanel(new BorderLayout(4, 4));
        variantsSec.setBorder(BorderFactory.createTitledBorder(I18n.pick("Варианты (variants)", "Variants")));
        wpVariantsTable.setRowHeight(23);
        wpVariantsTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        JScrollPane tableScroll = new JScrollPane(wpVariantsTable);
        tableScroll.setPreferredSize(new Dimension(420, 220));
        variantsSec.add(tableScroll, BorderLayout.CENTER);

        JPanel varActions = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        wpNewVariantField.setToolTipText(I18n.pick("Код нового варианта", "New variant code"));
        JButton addVarBtn = new JButton(I18n.pick("+ Добавить", "+ Add"));
        JButton dupVarBtn = new JButton(I18n.pick("Дубл.", "Dup"));
        JButton remVarBtn = new JButton(I18n.pick("- Удалить", "- Remove"));
        JButton upVarBtn = new JButton("↑");
        JButton downVarBtn = new JButton("↓");
        varActions.add(wpNewVariantField);
        varActions.add(addVarBtn);
        varActions.add(dupVarBtn);
        varActions.add(remVarBtn);
        varActions.add(upVarBtn);
        varActions.add(downVarBtn);
        variantsSec.add(varActions, BorderLayout.SOUTH);
        worldPropVariantsComponent = variantsSec;

        // Extra properties panel for selected variant
        JPanel extraSec = new JPanel(new BorderLayout(4, 4));
        extraSec.setBorder(BorderFactory.createTitledBorder(
                I18n.pick("Дополнительные свойства выбранного варианта (JSON)", "Selected Variant Extra Properties (JSON)")));
        JPanel quickPropBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        quickPropBar.add(new JLabel(I18n.pick("Ключ:", "Key:")));
        quickPropBar.add(wpPropKeyField);
        quickPropBar.add(new JLabel(I18n.pick("Значение:", "Value:")));
        quickPropBar.add(wpPropValField);
        JButton setPropBtn = new JButton(I18n.pick("Задать", "Set"));
        JButton delPropBtn = new JButton(I18n.pick("Удалить ключ", "Remove Key"));
        quickPropBar.add(setPropBtn);
        quickPropBar.add(delPropBtn);
        extraSec.add(quickPropBar, BorderLayout.NORTH);

        extraSec.add(new JScrollPane(wpVariantExtraArea), BorderLayout.CENTER);
        JPanel extraFooter = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 2));
        JButton applyExtraBtn = new JButton(I18n.pick("Применить свойства к варианту", "Apply Properties to Variant"));
        extraFooter.add(applyExtraBtn);
        extraSec.add(extraFooter, BorderLayout.SOUTH);

        JSplitPane leftSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, variantsSec, extraSec);
        leftSplit.setResizeWeight(0.55);
        left.add(leftSplit, BorderLayout.CENTER);

        JSplitPane mainSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, left, wpJsonPane);
        mainSplit.setResizeWeight(0.6);
        panel.add(mainSplit, BorderLayout.CENTER);

        // Listeners
        wpFileCombo.addActionListener(e -> {
            if (refreshingWpFiles) return;
            ModWorkspace ws = getWorkspace();
            String rel = comboText(wpFileCombo, "");
            if (ws != null && !rel.isEmpty() && !rel.startsWith("(")) {
                Path target = getWorldPropertiesDir(ws).resolve(rel);
                if (Files.isRegularFile(target)) {
                    openFile(target);
                }
            }
        });
        woodBtn.addActionListener(e -> {
            wpDoc = WorldPropertyDocument.createWoodPreset();
            wpPathField.setText("block/wood");
            wpSelectedVariant = 0;
            populateWpUi();
        });
        metalBtn.addActionListener(e -> {
            wpDoc = WorldPropertyDocument.createMetalPreset();
            wpPathField.setText("block/metal");
            wpSelectedVariant = 0;
            populateWpUi();
        });
        rockBtn.addActionListener(e -> {
            wpDoc = WorldPropertyDocument.createRockPreset();
            wpPathField.setText("block/rock");
            wpSelectedVariant = 0;
            populateWpUi();
        });
        listBtn.addActionListener(e -> {
            wpDoc = WorldPropertyDocument.createSimpleListPreset("custom");
            wpPathField.setText("abstract/custom");
            wpSelectedVariant = 0;
            populateWpUi();
        });
        saveBtn.addActionListener(e -> saveWorldProperty());

        wpCodeField.getDocument().addDocumentListener(SimpleDocListener.of(() -> {
            if (!loadingWp) {
                wpDoc.setCode(wpCodeField.getText().trim());
                wpJsonPane.setJson(wpDoc.toPrettyJson());
            }
        }));

        wpVariantsTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && !loadingWp) {
                int row = wpVariantsTable.getSelectedRow();
                if (row >= 0 && row < wpDoc.getVariantCount()) {
                    wpSelectedVariant = row;
                    refreshWpExtraEditor();
                }
            }
        });

        wpVariantsModel.addTableModelListener(e -> {
            if (!loadingWp && e.getType() == TableModelEvent.UPDATE && e.getColumn() == 0) {
                int row = e.getFirstRow();
                if (row >= 0 && row < wpDoc.getVariantCount()) {
                    wpDoc.setVariantCode(row, cellString(wpVariantsModel, row, 0));
                    wpJsonPane.setJson(wpDoc.toPrettyJson());
                }
            }
        });

        addVarBtn.addActionListener(e -> {
            stopEditing(wpVariantsTable);
            String code = wpNewVariantField.getText().trim();
            if (code.isEmpty()) {
                code = "variant" + (wpDoc.getVariantCount() + 1);
            }
            wpSelectedVariant = wpDoc.addVariant(code);
            wpNewVariantField.setText("");
            populateWpUi();
        });
        dupVarBtn.addActionListener(e -> {
            stopEditing(wpVariantsTable);
            int row = wpVariantsTable.getSelectedRow();
            if (row >= 0) {
                int added = wpDoc.duplicateVariant(row);
                if (added >= 0) {
                    wpSelectedVariant = added;
                    populateWpUi();
                }
            }
        });
        remVarBtn.addActionListener(e -> {
            stopEditing(wpVariantsTable);
            int row = wpVariantsTable.getSelectedRow();
            if (row >= 0 && wpDoc.removeVariant(row)) {
                wpSelectedVariant = Math.max(0, Math.min(row, wpDoc.getVariantCount() - 1));
                populateWpUi();
            }
        });
        upVarBtn.addActionListener(e -> {
            stopEditing(wpVariantsTable);
            int row = wpVariantsTable.getSelectedRow();
            if (row > 0 && wpDoc.moveVariant(row, row - 1)) {
                wpSelectedVariant = row - 1;
                populateWpUi();
            }
        });
        downVarBtn.addActionListener(e -> {
            stopEditing(wpVariantsTable);
            int row = wpVariantsTable.getSelectedRow();
            if (row >= 0 && row + 1 < wpDoc.getVariantCount() && wpDoc.moveVariant(row, row + 1)) {
                wpSelectedVariant = row + 1;
                populateWpUi();
            }
        });

        setPropBtn.addActionListener(e -> {
            if (wpSelectedVariant < 0 || wpSelectedVariant >= wpDoc.getVariantCount()) return;
            String key = wpPropKeyField.getText().trim();
            if (key.isEmpty() || "code".equalsIgnoreCase(key)) return;
            wpDoc.setVariantPropertyFromString(wpSelectedVariant, key, wpPropValField.getText());
            wpPropValField.setText("");
            populateWpUi();
        });
        delPropBtn.addActionListener(e -> {
            if (wpSelectedVariant < 0 || wpSelectedVariant >= wpDoc.getVariantCount()) return;
            String key = wpPropKeyField.getText().trim();
            if (!key.isEmpty() && wpDoc.removeVariantProperty(wpSelectedVariant, key)) {
                populateWpUi();
            }
        });
        applyExtraBtn.addActionListener(e -> {
            if (wpSelectedVariant < 0 || wpSelectedVariant >= wpDoc.getVariantCount()) return;
            try {
                wpDoc.replaceVariantExtraPropertiesJson(wpSelectedVariant, wpVariantExtraArea.getText());
                populateWpUi();
            } catch (Exception ex) {
                showError(I18n.pick("Ошибка разбора JSON свойств варианта: ", "Invalid variant properties JSON: ") + ex.getMessage());
            }
        });

        return panel;
    }

    private void populateWpUi() {
        loadingWp = true;
        try {
            wpCodeField.setText(wpDoc.getCode());
            wpVariantsModel.setRowCount(0);
            int count = wpDoc.getVariantCount();
            for (int i = 0; i < count; i++) {
                wpVariantsModel.addRow(new Object[]{wpDoc.getVariantCode(i), wpDoc.getVariantExtraSummary(i)});
            }
            if (count > 0) {
                wpSelectedVariant = Math.max(0, Math.min(wpSelectedVariant, count - 1));
                wpVariantsTable.setRowSelectionInterval(wpSelectedVariant, wpSelectedVariant);
            } else {
                wpSelectedVariant = -1;
            }
            refreshWpExtraEditor();
            wpJsonPane.setJson(wpDoc.toPrettyJson());
        } finally {
            loadingWp = false;
        }
    }

    private void refreshWpExtraEditor() {
        if (wpSelectedVariant >= 0 && wpSelectedVariant < wpDoc.getVariantCount()) {
            wpVariantExtraArea.setEnabled(true);
            wpVariantExtraArea.setText(wpDoc.getVariantExtraPropertiesJson(wpSelectedVariant));
            wpVariantExtraArea.setCaretPosition(0);
        } else {
            wpVariantExtraArea.setText("{}");
            wpVariantExtraArea.setEnabled(false);
        }
    }

    private void applyWpJson() {
        try {
            wpDoc.replaceFromJson(wpJsonPane.getText());
            populateWpUi();
        } catch (Exception ex) {
            showError(I18n.pick("Ошибка разбора WorldProperty JSON: ", "Invalid WorldProperty JSON: ") + ex.getMessage());
        }
    }

    private void saveWorldProperty() {
        ModWorkspace ws = getWorkspace();
        if (ws == null) {
            showError(I18n.pick("Сначала откройте или создайте мод.", "Open or create a mod workspace first."));
            return;
        }
        stopEditing(wpVariantsTable);
        String rawPath = wpPathField.getText().trim();
        if (rawPath.isEmpty()) {
            rawPath = wpDoc.getCode().isBlank() ? "abstract/custom" : "abstract/" + wpDoc.getCode();
            wpPathField.setText(rawPath);
        }
        try {
            Path target = resolveJsonTarget(getWorldPropertiesDir(ws), rawPath);
            wpDoc.save(target);
            notifyWorkspaceChanged();
            refreshFromWorkspace();
            showSaved(I18n.pick("WorldProperty сохранён:\n", "WorldProperty saved:\n") + target);
        } catch (Exception ex) {
            showError(I18n.pick("Ошибка сохранения WorldProperty: ", "Failed to save WorldProperty: ") + ex.getMessage());
        }
    }

    // =========================================================================
    // Sub-Tab 1: TreeGen
    // =========================================================================

    private JPanel buildTreeGenPanel() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        top.add(new JLabel(I18n.pick("Файлы:", "Files:")));
        treeFileCombo.setPrototypeDisplayValue("englishoak.json");
        top.add(treeFileCombo);

        top.add(Box.createHorizontalStrut(6));
        top.add(new JLabel(I18n.pick("Пресет:", "Preset:")));
        JButton oakBtn = new JButton(I18n.pick("Дуб (Oak)", "Oak"));
        JButton pineBtn = new JButton(I18n.pick("Хвойное (Pine)", "Pine"));
        JButton tropBtn = new JButton(I18n.pick("Тропическое (Kapok)", "Tropical"));
        top.add(oakBtn);
        top.add(pineBtn);
        top.add(tropBtn);

        top.add(Box.createHorizontalStrut(6));
        top.add(new JLabel(I18n.pick("Файл:", "File:")));
        top.add(treeFileField);
        top.add(new JLabel(".json"));
        JButton saveBtn = new JButton(I18n.pick("Сохранить в worldgen/treegen/", "Save to worldgen/treegen/"));
        VsTheme.styleAccentButton(saveBtn);
        top.add(saveBtn);
        panel.add(top, BorderLayout.NORTH);

        JPanel form = new JPanel();
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
        form.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 8));

        // Core TreeGen
        JPanel coreSec = new JPanel(new GridBagLayout());
        coreSec.setBorder(BorderFactory.createTitledBorder(I18n.pick("Основные параметры дерева", "Tree Core Parameters")));
        GridBagConstraints g = gbc();
        addFormRow(coreSec, g, 0, "treeWorldPropertyCode:", treePropCodeField, "sizeMultiplier:", treeSizeMulSpinner);
        addFormRow(coreSec, g, 1, "sizeVar (опц.):", treeSizeVarField, "yOffset:", treeYOffsetSpinner);
        addFormRowSingle(coreSec, g, 2, "", treeTropicalCheck);
        form.add(coreSec);
        form.add(Box.createVerticalStrut(6));

        // treeBlocks section (with AssetAutoComplete)
        JPanel blocksSec = new JPanel(new GridBagLayout());
        blocksSec.setBorder(BorderFactory.createTitledBorder(I18n.pick("Блоки дерева (treeBlocks)", "Tree Blocks (treeBlocks)")));
        attachAssetAuto(treeLogField);
        attachAssetAuto(treeOtherLogField);
        attachAssetAuto(treeLeavesField);
        attachAssetAuto(treeLeavesBranchyField);
        attachAssetAuto(treeVinesField);
        attachAssetAuto(treeVinesEndField);
        attachAssetAuto(treeMossField);
        attachAssetAuto(treeSegmentBaseField);

        GridBagConstraints bg = gbc();
        addFormRow(blocksSec, bg, 0, "logBlockCode:", treeLogField, "leavesBlockCode:", treeLeavesField);
        addFormRow(blocksSec, bg, 1, "leavesBranchyBlockCode:", treeLeavesBranchyField, "mossDecorCode:", treeMossField);
        addFormRow(blocksSec, bg, 2, "otherLogBlockCode:", treeOtherLogField, "otherLogChance:", treeOtherLogChanceSpinner);
        addFormRow(blocksSec, bg, 3, "vinesBlockCode:", treeVinesField, "vinesEndBlockCode:", treeVinesEndField);
        addFormRow(blocksSec, bg, 4, "trunkSegmentBase:", treeSegmentBaseField, "trunkSegmentVariants:", treeSegmentVariantsField);
        treeBlocksComponent = blocksSec;
        form.add(blocksSec);
        form.add(Box.createVerticalStrut(6));

        // Trunks section
        JPanel trunksSec = new JPanel(new BorderLayout(4, 4));
        trunksSec.setBorder(BorderFactory.createTitledBorder(I18n.pick("Стволы (trunks[])", "Trunks (trunks[])")));
        JPanel trunkBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 2));
        trunkBar.add(new JLabel(I18n.pick("Ствол:", "Trunk:")));
        trunkSelectorCombo.setPrototypeDisplayValue("Trunk #1");
        trunkBar.add(trunkSelectorCombo);
        JButton addTrunkBtn = new JButton("+");
        JButton remTrunkBtn = new JButton("-");
        trunkBar.add(addTrunkBtn);
        trunkBar.add(remTrunkBtn);
        trunksSec.add(trunkBar, BorderLayout.NORTH);

        JPanel trunkGrid = new JPanel(new GridBagLayout());
        GridBagConstraints tg = gbc();
        addFormRow(trunkGrid, tg, 0, "widthloss:", trunkWidthLossSpinner, "branchWidthLossMul:", trunkWidthLossMulField);
        addFormRow(trunkGrid, tg, 1, "dx:", trunkDxSpinner, "dz:", trunkDzSpinner);
        addFormRowSingle(trunkGrid, tg, 2, "segment (int, опц.):", trunkSegmentField);
        addNatFloatRow(trunkGrid, tg, 3, "branchStart:", trunkBranchStart);
        addNatFloatRow(trunkGrid, tg, 4, "branchSpacing:", trunkBranchSpacing);
        addNatFloatRow(trunkGrid, tg, 5, "branchVerticalAngle:", trunkBranchVertAngle);
        addNatFloatRow(trunkGrid, tg, 6, "branchHorizontalAngle:", trunkBranchHoriAngle);
        addNatFloatRow(trunkGrid, tg, 7, "branchQuantity:", trunkBranchQty);
        addNatFloatRow(trunkGrid, tg, 8, "branchWidthMultiplier:", trunkBranchWidthMul);
        addNatFloatRow(trunkGrid, tg, 9, "dieAt:", trunkDieAt);
        trunksSec.add(trunkGrid, BorderLayout.CENTER);
        form.add(trunksSec);
        form.add(Box.createVerticalStrut(6));

        // Branches section
        JPanel branchesSec = new JPanel(new BorderLayout(4, 4));
        branchesSec.setBorder(BorderFactory.createTitledBorder(I18n.pick("Ветви (branches[])", "Branches (branches[])")));
        JPanel branchBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 2));
        branchBar.add(new JLabel(I18n.pick("Уровень ветвей:", "Branch level:")));
        branchSelectorCombo.setPrototypeDisplayValue("Branch #1");
        branchBar.add(branchSelectorCombo);
        JButton addBranchBtn = new JButton("+");
        JButton remBranchBtn = new JButton("-");
        branchBar.add(addBranchBtn);
        branchBar.add(remBranchBtn);
        branchesSec.add(branchBar, BorderLayout.NORTH);

        JPanel branchGrid = new JPanel(new GridBagLayout());
        GridBagConstraints brg = gbc();
        addFormRow(branchGrid, brg, 0, "widthLoss:", branchWidthLossSpinner, "gravityDrag:", branchGravityDragSpinner);
        addNatFloatRow(branchGrid, brg, 1, "branchStart:", branchStart);
        addNatFloatRow(branchGrid, brg, 2, "branchSpacing:", branchSpacing);
        addNatFloatRow(branchGrid, brg, 3, "branchVerticalAngle:", branchVertAngle);
        addNatFloatRow(branchGrid, brg, 4, "branchHorizontalAngle:", branchHoriAngle);
        addNatFloatRow(branchGrid, brg, 5, "branchQuantity:", branchQty);
        addNatFloatRow(branchGrid, brg, 6, "branchWidthMultiplier:", branchWidthMul);
        branchesSec.add(branchGrid, BorderLayout.CENTER);
        form.add(branchesSec);

        JScrollPane formScroll = new JScrollPane(form);
        formScroll.getVerticalScrollBar().setUnitIncrement(16);
        formScroll.setBorder(BorderFactory.createEmptyBorder());

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, formScroll, treeJsonPane);
        split.setResizeWeight(0.62);
        panel.add(split, BorderLayout.CENTER);

        // Listeners
        treeFileCombo.addActionListener(e -> {
            if (refreshingTreeFiles) return;
            ModWorkspace ws = getWorkspace();
            String rel = comboText(treeFileCombo, "");
            if (ws != null && !rel.isEmpty() && !rel.startsWith("(")) {
                Path target = getTreeGenDir(ws).resolve(rel);
                if (Files.isRegularFile(target)) {
                    openFile(target);
                }
            }
        });
        oakBtn.addActionListener(e -> {
            treeDoc = TreeStructureWorldDocument.createTreePreset();
            treeFileField.setText("customoak");
            selectedTrunkIndex = 0;
            selectedBranchIndex = 0;
            populateTreeUi();
        });
        pineBtn.addActionListener(e -> {
            treeDoc = TreeStructureWorldDocument.createPineTreePreset();
            treeFileField.setText("custompine");
            selectedTrunkIndex = 0;
            selectedBranchIndex = 0;
            populateTreeUi();
        });
        tropBtn.addActionListener(e -> {
            treeDoc = TreeStructureWorldDocument.createTropicalTreePreset();
            treeFileField.setText("customkapok");
            selectedTrunkIndex = 0;
            selectedBranchIndex = 0;
            populateTreeUi();
        });
        saveBtn.addActionListener(e -> saveTreeGen());

        trunkSelectorCombo.addActionListener(e -> {
            if (!loadingTree && trunkSelectorCombo.getSelectedIndex() >= 0) {
                selectedTrunkIndex = trunkSelectorCombo.getSelectedIndex();
                populateSelectedTrunk();
            }
        });
        addTrunkBtn.addActionListener(e -> {
            selectedTrunkIndex = treeDoc.addTrunk();
            populateTreeUi();
        });
        remTrunkBtn.addActionListener(e -> {
            if (treeDoc.getTrunkCount() > 1 && treeDoc.removeTrunk(selectedTrunkIndex)) {
                selectedTrunkIndex = Math.max(0, Math.min(selectedTrunkIndex, treeDoc.getTrunkCount() - 1));
                populateTreeUi();
            }
        });

        branchSelectorCombo.addActionListener(e -> {
            if (!loadingTree && branchSelectorCombo.getSelectedIndex() >= 0) {
                selectedBranchIndex = branchSelectorCombo.getSelectedIndex();
                populateSelectedBranch();
            }
        });
        addBranchBtn.addActionListener(e -> {
            selectedBranchIndex = treeDoc.addBranch();
            populateTreeUi();
        });
        remBranchBtn.addActionListener(e -> {
            if (treeDoc.getBranchCount() > 1 && treeDoc.removeBranch(selectedBranchIndex)) {
                selectedBranchIndex = Math.max(0, Math.min(selectedBranchIndex, treeDoc.getBranchCount() - 1));
                populateTreeUi();
            }
        });

        Runnable syncTree = this::syncTreeFromUi;
        addDocListeners(syncTree, treePropCodeField, treeSizeVarField, treeLogField, treeOtherLogField,
                treeLeavesField, treeLeavesBranchyField, treeVinesField, treeVinesEndField,
                treeMossField, treeSegmentBaseField, treeSegmentVariantsField,
                trunkSegmentField, trunkWidthLossMulField);
        treeSizeMulSpinner.addChangeListener(e -> syncTree.run());
        treeYOffsetSpinner.addChangeListener(e -> syncTree.run());
        treeTropicalCheck.addActionListener(e -> syncTree.run());
        treeOtherLogChanceSpinner.addChangeListener(e -> syncTree.run());
        trunkWidthLossSpinner.addChangeListener(e -> syncTree.run());
        trunkDxSpinner.addChangeListener(e -> syncTree.run());
        trunkDzSpinner.addChangeListener(e -> syncTree.run());
        branchWidthLossSpinner.addChangeListener(e -> syncTree.run());
        branchGravityDragSpinner.addChangeListener(e -> syncTree.run());

        trunkBranchStart.onChange(syncTree);
        trunkBranchSpacing.onChange(syncTree);
        trunkBranchVertAngle.onChange(syncTree);
        trunkBranchHoriAngle.onChange(syncTree);
        trunkBranchQty.onChange(syncTree);
        trunkBranchWidthMul.onChange(syncTree);
        trunkDieAt.onChange(syncTree);

        branchStart.onChange(syncTree);
        branchSpacing.onChange(syncTree);
        branchVertAngle.onChange(syncTree);
        branchHoriAngle.onChange(syncTree);
        branchQty.onChange(syncTree);
        branchWidthMul.onChange(syncTree);

        return panel;
    }

    private void populateTreeUi() {
        loadingTree = true;
        try {
            treePropCodeField.setText(treeDoc.getTreeWorldPropertyCode());
            setSpinnerDoubleClamped(treeSizeMulSpinner, treeDoc.getSizeMultiplier());
            Double sv = treeDoc.getSizeVar();
            treeSizeVarField.setText(sv != null ? formatNum(sv) : "");
            setSpinnerIntClamped(treeYOffsetSpinner, treeDoc.getYOffset());
            treeTropicalCheck.setSelected(treeDoc.isTropical());

            treeLogField.setText(treeDoc.getLogBlockCode());
            treeOtherLogField.setText(treeDoc.getOtherLogBlockCode());
            setSpinnerDoubleClamped(treeOtherLogChanceSpinner, treeDoc.getOtherLogChance());
            treeLeavesField.setText(treeDoc.getLeavesBlockCode());
            treeLeavesBranchyField.setText(treeDoc.getLeavesBranchyBlockCode());
            treeVinesField.setText(treeDoc.getVinesBlockCode());
            treeVinesEndField.setText(treeDoc.getVinesEndBlockCode());
            treeMossField.setText(treeDoc.getMossDecorCode());
            treeSegmentBaseField.setText(treeDoc.getTrunkSegmentBase());
            treeSegmentVariantsField.setText(String.join(", ", treeDoc.getTrunkSegmentVariants()));

            trunkSelectorCombo.removeAllItems();
            int trunkCount = treeDoc.getTrunkCount();
            for (int i = 0; i < trunkCount; i++) {
                trunkSelectorCombo.addItem("Trunk #" + (i + 1));
            }
            if (trunkCount > 0) {
                selectedTrunkIndex = Math.max(0, Math.min(selectedTrunkIndex, trunkCount - 1));
                trunkSelectorCombo.setSelectedIndex(selectedTrunkIndex);
            }
            populateSelectedTrunkInternal();

            branchSelectorCombo.removeAllItems();
            int branchCount = treeDoc.getBranchCount();
            for (int i = 0; i < branchCount; i++) {
                branchSelectorCombo.addItem("Branch #" + (i + 1));
            }
            if (branchCount > 0) {
                selectedBranchIndex = Math.max(0, Math.min(selectedBranchIndex, branchCount - 1));
                branchSelectorCombo.setSelectedIndex(selectedBranchIndex);
            }
            populateSelectedBranchInternal();

            treeJsonPane.setJson(treeDoc.toPrettyJson());
        } finally {
            loadingTree = false;
        }
    }

    private void populateSelectedTrunk() {
        loadingTree = true;
        try {
            populateSelectedTrunkInternal();
        } finally {
            loadingTree = false;
        }
    }

    private void populateSelectedTrunkInternal() {
        JsonObject trunk = treeDoc.getTrunk(selectedTrunkIndex);
        if (trunk == null) {
            return;
        }
        setSpinnerDoubleClamped(trunkWidthLossSpinner, TreeStructureWorldDocument.getDoubleCI(trunk, "widthloss", 0.08));
        setSpinnerDoubleClamped(trunkDxSpinner, TreeStructureWorldDocument.getDoubleCI(trunk, "dx", 0.0));
        setSpinnerDoubleClamped(trunkDzSpinner, TreeStructureWorldDocument.getDoubleCI(trunk, "dz", 0.0));
        Integer seg = TreeStructureWorldDocument.getIntNullableCI(trunk, "segment");
        trunkSegmentField.setText(seg != null ? String.valueOf(seg) : "");
        Double bwMul = TreeStructureWorldDocument.getDoubleNullableCI(trunk, "branchWidthLossMul");
        trunkWidthLossMulField.setText(bwMul != null ? formatNum(bwMul) : "");

        trunkBranchStart.load(TreeStructureWorldDocument.getNatFloat(trunk, "branchStart", "", 0.3, 0.05));
        trunkBranchSpacing.load(TreeStructureWorldDocument.getNatFloat(trunk, "branchSpacing", "", 0.0, 0.0));
        trunkBranchVertAngle.load(TreeStructureWorldDocument.getNatFloat(trunk, "branchVerticalAngle", "", 1.3, 0.0));
        trunkBranchHoriAngle.load(TreeStructureWorldDocument.getNatFloat(trunk, "branchHorizontalAngle", "", 0.0, 3.1415));
        trunkBranchQty.load(TreeStructureWorldDocument.getNatFloat(trunk, "branchQuantity", "", 4.0, 0.0));
        trunkBranchWidthMul.load(TreeStructureWorldDocument.getNatFloat(trunk, "branchWidthMultiplier", "", 0.2, 0.0));
        trunkDieAt.load(TreeStructureWorldDocument.getNatFloat(trunk, "dieAt", "", 0.002, 0.0));
    }

    private void populateSelectedBranch() {
        loadingTree = true;
        try {
            populateSelectedBranchInternal();
        } finally {
            loadingTree = false;
        }
    }

    private void populateSelectedBranchInternal() {
        JsonObject branch = treeDoc.getBranch(selectedBranchIndex);
        if (branch == null) {
            return;
        }
        setSpinnerDoubleClamped(branchWidthLossSpinner, TreeStructureWorldDocument.getDoubleCI(branch, "widthLoss", 0.06));
        setSpinnerDoubleClamped(branchGravityDragSpinner, TreeStructureWorldDocument.getDoubleCI(branch, "gravityDrag", 0.0));
        branchStart.load(TreeStructureWorldDocument.getNatFloat(branch, "branchStart", "", 0.0, 0.0));
        branchSpacing.load(TreeStructureWorldDocument.getNatFloat(branch, "branchSpacing", "", 0.05, 0.0));
        branchVertAngle.load(TreeStructureWorldDocument.getNatFloat(branch, "branchVerticalAngle", "", 1.2, 0.2));
        branchHoriAngle.load(TreeStructureWorldDocument.getNatFloat(branch, "branchHorizontalAngle", "", 0.0, 3.1415));
        branchQty.load(TreeStructureWorldDocument.getNatFloat(branch, "branchQuantity", "", 1.0, 0.0));
        branchWidthMul.load(TreeStructureWorldDocument.getNatFloat(branch, "branchWidthMultiplier", "", 0.5, 0.0));
    }

    private void syncTreeFromUi() {
        if (loadingTree) return;
        treeDoc.setTreeWorldPropertyCode(treePropCodeField.getText().trim());
        treeDoc.setSizeMultiplier(((Number) treeSizeMulSpinner.getValue()).doubleValue());
        treeDoc.setSizeVar(parseNullableDouble(treeSizeVarField.getText()));
        treeDoc.setYOffset(((Number) treeYOffsetSpinner.getValue()).intValue());
        treeDoc.setTropical(treeTropicalCheck.isSelected());

        treeDoc.setLogBlockCode(treeLogField.getText().trim());
        treeDoc.setOtherLogBlockCode(treeOtherLogField.getText().trim());
        treeDoc.setOtherLogChance(((Number) treeOtherLogChanceSpinner.getValue()).doubleValue());
        treeDoc.setLeavesBlockCode(treeLeavesField.getText().trim());
        treeDoc.setLeavesBranchyBlockCode(treeLeavesBranchyField.getText().trim());
        treeDoc.setVinesBlockCode(treeVinesField.getText().trim());
        treeDoc.setVinesEndBlockCode(treeVinesEndField.getText().trim());
        treeDoc.setMossDecorCode(treeMossField.getText().trim());
        treeDoc.setTrunkSegmentBase(treeSegmentBaseField.getText().trim());
        treeDoc.setTrunkSegmentVariants(parseCommaStrings(treeSegmentVariantsField.getText()));

        JsonObject trunk = treeDoc.getTrunk(selectedTrunkIndex);
        if (trunk != null) {
            TreeStructureWorldDocument.setDoubleCI(trunk, "widthloss", VsJson.round3(((Number) trunkWidthLossSpinner.getValue()).doubleValue()));
            double dx = ((Number) trunkDxSpinner.getValue()).doubleValue();
            double dz = ((Number) trunkDzSpinner.getValue()).doubleValue();
            if (dx != 0.0 || TreeStructureWorldDocument.hasKeyCI(trunk, "dx")) {
                TreeStructureWorldDocument.setDoubleCI(trunk, "dx", VsJson.round3(dx));
            }
            if (dz != 0.0 || TreeStructureWorldDocument.hasKeyCI(trunk, "dz")) {
                TreeStructureWorldDocument.setDoubleCI(trunk, "dz", VsJson.round3(dz));
            }
            Integer seg = parseNullableInt(trunkSegmentField.getText());
            if (seg == null) {
                TreeStructureWorldDocument.removeCI(trunk, "segment");
            } else {
                TreeStructureWorldDocument.setIntCI(trunk, "segment", seg);
            }
            TreeStructureWorldDocument.setOrRemoveDoubleCI(trunk, "branchWidthLossMul", parseNullableDouble(trunkWidthLossMulField.getText()));

            trunkBranchStart.saveTo(trunk, "branchStart");
            trunkBranchSpacing.saveTo(trunk, "branchSpacing");
            trunkBranchVertAngle.saveTo(trunk, "branchVerticalAngle");
            trunkBranchHoriAngle.saveTo(trunk, "branchHorizontalAngle");
            trunkBranchQty.saveTo(trunk, "branchQuantity");
            trunkBranchWidthMul.saveTo(trunk, "branchWidthMultiplier");
            if (TreeStructureWorldDocument.hasKeyCI(trunk, "dieAt") || trunkDieAt.getAvg() != 0.002 || trunkDieAt.getVar() != 0.0) {
                trunkDieAt.saveTo(trunk, "dieAt");
            }
        }

        JsonObject branch = treeDoc.getBranch(selectedBranchIndex);
        if (branch != null) {
            TreeStructureWorldDocument.setDoubleCI(branch, "widthLoss", VsJson.round3(((Number) branchWidthLossSpinner.getValue()).doubleValue()));
            double gravityDrag = ((Number) branchGravityDragSpinner.getValue()).doubleValue();
            if (gravityDrag != 0.0 || TreeStructureWorldDocument.hasKeyCI(branch, "gravityDrag")) {
                TreeStructureWorldDocument.setDoubleCI(branch, "gravityDrag", VsJson.round3(gravityDrag));
            }
            branchStart.saveTo(branch, "branchStart");
            branchSpacing.saveTo(branch, "branchSpacing");
            branchVertAngle.saveTo(branch, "branchVerticalAngle");
            branchHoriAngle.saveTo(branch, "branchHorizontalAngle");
            branchQty.saveTo(branch, "branchQuantity");
            branchWidthMul.saveTo(branch, "branchWidthMultiplier");
        }

        treeJsonPane.setJson(treeDoc.toPrettyJson());
    }

    private void applyTreeJson() {
        try {
            treeDoc.replaceFromJson(treeJsonPane.getText());
            populateTreeUi();
        } catch (Exception ex) {
            showError(I18n.pick("Ошибка разбора TreeGen JSON: ", "Invalid TreeGen JSON: ") + ex.getMessage());
        }
    }

    private void saveTreeGen() {
        ModWorkspace ws = getWorkspace();
        if (ws == null) {
            showError(I18n.pick("Сначала откройте или создайте мод.", "Open or create a mod workspace first."));
            return;
        }
        syncTreeFromUi();
        String raw = treeFileField.getText().trim();
        if (raw.isEmpty()) {
            raw = treeDoc.getTreeWorldPropertyCode().isBlank() ? "customtree" : treeDoc.getTreeWorldPropertyCode();
            treeFileField.setText(raw);
        }
        try {
            Path target = resolveJsonTarget(getTreeGenDir(ws), raw);
            treeDoc.save(target);
            notifyWorkspaceChanged();
            refreshFromWorkspace();
            showSaved(I18n.pick("Дерево сохранено:\n", "TreeGen saved:\n") + target);
        } catch (Exception ex) {
            showError(I18n.pick("Ошибка сохранения TreeGen: ", "Failed to save TreeGen: ") + ex.getMessage());
        }
    }

    // =========================================================================
    // Sub-Tab 2: Schematics
    // =========================================================================

    private JPanel buildSchematicsPanel() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        top.add(new JLabel(I18n.pick("Схематики мода:", "Mod schematics:")));
        schematicFileCombo.setPrototypeDisplayValue("surface/custom/ruin-1.json");
        top.add(schematicFileCombo);

        JButton importBtn = new JButton(I18n.pick("Импортировать .json схематику...", "Import .json Schematic..."));
        JButton stubBtn = new JButton(I18n.pick("Новая заглушка", "New Stub"));
        top.add(importBtn);
        top.add(stubBtn);

        top.add(Box.createHorizontalStrut(6));
        top.add(new JLabel(I18n.pick("Путь:", "Path:")));
        top.add(schematicPathField);
        top.add(new JLabel(".json"));
        JButton saveBtn = new JButton(I18n.pick("Сохранить в schematics/", "Save to schematics/"));
        VsTheme.styleAccentButton(saveBtn);
        top.add(saveBtn);
        panel.add(top, BorderLayout.NORTH);

        JPanel inspector = new JPanel();
        inspector.setLayout(new BoxLayout(inspector, BoxLayout.Y_AXIS));
        inspector.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 8));

        // Metadata section
        JPanel metaSec = new JPanel(new GridBagLayout());
        metaSec.setBorder(BorderFactory.createTitledBorder(I18n.pick("Метаданные схематики", "Schematic Metadata")));
        schemDimsLabel.setFont(schemDimsLabel.getFont().deriveFont(Font.BOLD));
        schemDimsLabel.setForeground(VsTheme.ACCENT_BRIGHT);
        schemCountsLabel.setForeground(VsTheme.TEXT_MUTED);
        GridBagConstraints g = gbc();
        addFormRow(metaSec, g, 0, I18n.pick("Габариты (X×Y×Z):", "Size (X×Y×Z):"), schemDimsLabel,
                "GameVersion:", schemGameVersionField);
        addFormRow(metaSec, g, 1, "ReplaceMode:", schemReplaceModeSpinner,
                "EntranceRotation:", schemEntranceRotSpinner);
        addFormRowSingle(metaSec, g, 2, I18n.pick("Состав:", "Contents:"), schemCountsLabel);
        inspector.add(metaSec);
        inspector.add(Box.createVerticalStrut(6));

        // 2D Y-Slice Viewer
        JPanel sliceSec = new JPanel(new BorderLayout(4, 4));
        sliceSec.setBorder(BorderFactory.createTitledBorder(I18n.pick("2D-срез схематики по высоте (Y)", "2D Y-Slice Preview")));
        JPanel sliderBar = new JPanel(new BorderLayout(6, 0));
        schemSliceYLabel.setPreferredSize(new Dimension(74, 22));
        sliderBar.add(schemSliceYLabel, BorderLayout.WEST);
        sliderBar.add(schemSliceSlider, BorderLayout.CENTER);
        sliceSec.add(sliderBar, BorderLayout.NORTH);
        schemSliceCanvas.setPreferredSize(new Dimension(340, 175));
        sliceSec.add(schemSliceCanvas, BorderLayout.CENTER);
        inspector.add(sliceSec);
        inspector.add(Box.createVerticalStrut(6));

        // BlockCodes palette
        JPanel blocksSec = new JPanel(new BorderLayout(4, 4));
        blocksSec.setBorder(BorderFactory.createTitledBorder(I18n.pick("Палитра блоков (BlockCodes)", "Block Palette (BlockCodes)")));
        schemBlocksTable.setRowHeight(22);
        schemBlocksTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        JScrollPane blocksScroll = new JScrollPane(schemBlocksTable);
        blocksScroll.setPreferredSize(new Dimension(400, 150));
        blocksSec.add(blocksScroll, BorderLayout.CENTER);

        JPanel replaceBlockBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        attachAssetAuto(schemReplaceBlockField);
        schemReplaceBlockField.setToolTipText(I18n.pick("Новый код блока (автодополнение)", "Replacement block code (autocomplete)"));
        JButton replaceBlockBtn = new JButton(I18n.pick("Заменить выбранный блок", "Replace Selected Block"));
        replaceBlockBar.add(schemReplaceBlockField);
        replaceBlockBar.add(replaceBlockBtn);
        blocksSec.add(replaceBlockBar, BorderLayout.SOUTH);
        inspector.add(blocksSec);
        inspector.add(Box.createVerticalStrut(6));

        // ItemCodes palette
        JPanel itemsSec = new JPanel(new BorderLayout(4, 4));
        itemsSec.setBorder(BorderFactory.createTitledBorder(I18n.pick("Палитра предметов (ItemCodes)", "Item Palette (ItemCodes)")));
        schemItemsTable.setRowHeight(22);
        schemItemsTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        JScrollPane itemsScroll = new JScrollPane(schemItemsTable);
        itemsScroll.setPreferredSize(new Dimension(400, 95));
        itemsSec.add(itemsScroll, BorderLayout.CENTER);

        JPanel replaceItemBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        attachAssetAuto(schemReplaceItemField);
        JButton replaceItemBtn = new JButton(I18n.pick("Заменить предмет", "Replace Selected Item"));
        replaceItemBar.add(schemReplaceItemField);
        replaceItemBar.add(replaceItemBtn);
        itemsSec.add(replaceItemBar, BorderLayout.SOUTH);
        inspector.add(itemsSec);

        JScrollPane inspectorScroll = new JScrollPane(inspector);
        inspectorScroll.getVerticalScrollBar().setUnitIncrement(16);
        inspectorScroll.setBorder(BorderFactory.createEmptyBorder());
        schematicInspectorComponent = inspectorScroll;

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, inspectorScroll, schemJsonPane);
        split.setResizeWeight(0.64);
        panel.add(split, BorderLayout.CENTER);

        // Listeners
        schematicFileCombo.addActionListener(e -> {
            if (refreshingSchematicFiles) return;
            ModWorkspace ws = getWorkspace();
            String rel = comboText(schematicFileCombo, "");
            if (ws != null && !rel.isEmpty() && !rel.startsWith("(")) {
                Path target = getSchematicsDir(ws).resolve(rel);
                if (Files.isRegularFile(target)) {
                    openFile(target);
                }
            }
        });
        importBtn.addActionListener(e -> importSchematicFile());
        stubBtn.addActionListener(e -> {
            schematicDoc = TreeStructureWorldDocument.createSchematicStub();
            schematicPathField.setText("custom/stub");
            populateSchematicUi();
        });
        saveBtn.addActionListener(e -> saveSchematic());

        schemGameVersionField.getDocument().addDocumentListener(SimpleDocListener.of(this::syncSchematicMeta));
        schemReplaceModeSpinner.addChangeListener(e -> syncSchematicMeta());
        schemEntranceRotSpinner.addChangeListener(e -> syncSchematicMeta());

        schemSliceSlider.addChangeListener(e -> {
            if (loadingSchematic) return;
            int y = schemSliceSlider.getValue();
            schemSliceYLabel.setText("Y = " + y);
            schemSliceCanvas.setSlice(schematicDoc.getSchematicSlice(y), schematicDoc.getSchematicBlockCodes(), y);
        });

        schemBlocksTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                int row = schemBlocksTable.getSelectedRow();
                if (row >= 0) {
                    schemReplaceBlockField.setText(cellString(schemBlocksModel, row, 1));
                }
            }
        });
        replaceBlockBtn.addActionListener(e -> {
            int row = schemBlocksTable.getSelectedRow();
            String nextCode = schemReplaceBlockField.getText().trim();
            if (row < 0 || nextCode.isEmpty()) return;
            int id = Integer.parseInt(String.valueOf(schemBlocksModel.getValueAt(row, 0)));
            if (schematicDoc.replaceSchematicBlockCode(id, nextCode)) {
                populateSchematicUi();
                if (row < schemBlocksTable.getRowCount()) {
                    schemBlocksTable.setRowSelectionInterval(row, row);
                }
            }
        });

        schemItemsTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                int row = schemItemsTable.getSelectedRow();
                if (row >= 0) {
                    schemReplaceItemField.setText(cellString(schemItemsModel, row, 1));
                }
            }
        });
        replaceItemBtn.addActionListener(e -> {
            int row = schemItemsTable.getSelectedRow();
            String nextCode = schemReplaceItemField.getText().trim();
            if (row < 0 || nextCode.isEmpty()) return;
            int id = Integer.parseInt(String.valueOf(schemItemsModel.getValueAt(row, 0)));
            if (schematicDoc.replaceSchematicItemCode(id, nextCode)) {
                populateSchematicUi();
            }
        });

        return panel;
    }

    private void populateSchematicUi() {
        loadingSchematic = true;
        try {
            int sx = schematicDoc.getSchematicSizeX();
            int sy = schematicDoc.getSchematicSizeY();
            int sz = schematicDoc.getSchematicSizeZ();
            schemDimsLabel.setText(sx + " × " + sy + " × " + sz);
            schemGameVersionField.setText(schematicDoc.getSchematicGameVersion());
            setSpinnerIntClamped(schemReplaceModeSpinner, schematicDoc.getSchematicReplaceMode());
            setSpinnerIntClamped(schemEntranceRotSpinner, schematicDoc.getSchematicEntranceRotation());

            schemCountsLabel.setText(String.format(
                    I18n.pick("Блоков: %d  |  BlockEntities: %d  |  Entities: %d  |  Decors: %d",
                            "Blocks: %d  |  BlockEntities: %d  |  Entities: %d  |  Decors: %d"),
                    schematicDoc.getSchematicBlockCount(),
                    schematicDoc.getSchematicBlockEntityCount(),
                    schematicDoc.getSchematicEntityCount(),
                    schematicDoc.getSchematicDecorCount()
            ));

            Map<Integer, String> blockCodes = schematicDoc.getSchematicBlockCodes();
            Map<Integer, Integer> usageCounts = schematicDoc.getSchematicBlockUsageCounts();
            schemBlocksModel.setRowCount(0);
            for (Map.Entry<Integer, String> entry : blockCodes.entrySet()) {
                schemBlocksModel.addRow(new Object[]{
                        entry.getKey(),
                        entry.getValue(),
                        usageCounts.getOrDefault(entry.getKey(), 0)
                });
            }

            schemItemsModel.setRowCount(0);
            for (Map.Entry<Integer, String> entry : schematicDoc.getSchematicItemCodes().entrySet()) {
                schemItemsModel.addRow(new Object[]{entry.getKey(), entry.getValue()});
            }

            int maxY = Math.max(0, sy - 1);
            int curY = Math.max(0, Math.min(schemSliceSlider.getValue(), maxY));
            schemSliceSlider.setMaximum(maxY);
            schemSliceSlider.setValue(curY);
            schemSliceSlider.setEnabled(sy > 1);
            schemSliceYLabel.setText("Y = " + curY);
            schemSliceCanvas.setSlice(schematicDoc.getSchematicSlice(curY), blockCodes, curY);

            schemJsonPane.setJson(schematicDoc.toPrettyJson());
        } finally {
            loadingSchematic = false;
        }
    }

    private void syncSchematicMeta() {
        if (loadingSchematic) return;
        schematicDoc.setSchematicGameVersion(schemGameVersionField.getText().trim());
        schematicDoc.setSchematicReplaceMode(((Number) schemReplaceModeSpinner.getValue()).intValue());
        schematicDoc.setSchematicEntranceRotation(((Number) schemEntranceRotSpinner.getValue()).intValue());
        schemJsonPane.setJson(schematicDoc.toPrettyJson());
    }

    private void applySchematicJson() {
        try {
            schematicDoc.replaceFromJson(schemJsonPane.getText());
            populateSchematicUi();
        } catch (Exception ex) {
            showError(I18n.pick("Ошибка разбора Schematic JSON: ", "Invalid Schematic JSON: ") + ex.getMessage());
        }
    }

    private void importSchematicFile() {
        ModWorkspace ws = getWorkspace();
        if (ws == null) {
            showError(I18n.pick("Сначала откройте или создайте мод.", "Open or create a mod workspace first."));
            return;
        }
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle(I18n.pick("Выберите .json схематику Vintage Story", "Select Vintage Story .json Schematic"));
        chooser.setFileFilter(new FileNameExtensionFilter("Vintage Story Schematic (*.json)", "json"));
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        Path source = chooser.getSelectedFile().toPath();
        String subdir = JOptionPane.showInputDialog(
                this,
                I18n.pick("Подпапка внутри worldgen/schematics/ (например surface/custom):",
                        "Subfolder inside worldgen/schematics/ (e.g. surface/custom):"),
                "custom"
        );
        if (subdir == null) {
            return;
        }
        String cleanSub = subdir.trim().replace('\\', '/');
        while (cleanSub.startsWith("/")) cleanSub = cleanSub.substring(1);
        while (cleanSub.endsWith("/")) cleanSub = cleanSub.substring(0, cleanSub.length() - 1);
        if (cleanSub.contains("..")) {
            showError(I18n.pick("Некорректное имя подпапки.", "Invalid subfolder name."));
            return;
        }
        try {
            Path destDir = cleanSub.isEmpty() ? getSchematicsDir(ws) : getSchematicsDir(ws).resolve(cleanSub);
            Files.createDirectories(destDir);
            Path target = destDir.resolve(source.getFileName().toString());
            Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
            notifyWorkspaceChanged();
            refreshFromWorkspace();
            openFile(target);
        } catch (Exception ex) {
            showError(I18n.pick("Ошибка импорта схематики: ", "Failed to import schematic: ") + ex.getMessage());
        }
    }

    private void saveSchematic() {
        ModWorkspace ws = getWorkspace();
        if (ws == null) {
            showError(I18n.pick("Сначала откройте или создайте мод.", "Open or create a mod workspace first."));
            return;
        }
        syncSchematicMeta();
        String raw = schematicPathField.getText().trim();
        if (raw.isEmpty()) {
            raw = "custom/schematic";
            schematicPathField.setText(raw);
        }
        try {
            Path target = resolveJsonTarget(getSchematicsDir(ws), raw);
            schematicDoc.save(target);
            notifyWorkspaceChanged();
            refreshFromWorkspace();
            showSaved(I18n.pick("Схематика сохранена:\n", "Schematic saved:\n") + target);
        } catch (Exception ex) {
            showError(I18n.pick("Ошибка сохранения схематики: ", "Failed to save schematic: ") + ex.getMessage());
        }
    }

    // =========================================================================
    // Sub-Tab 3: Structures (structures / storystructures / villages / tileddungeons)
    // =========================================================================

    private JPanel buildStructuresPanel() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 4));
        top.add(new JLabel(I18n.pick("Тип:", "Type:")));
        structKindCombo.setRenderer(kindRenderer());
        top.add(structKindCombo);
        top.add(new JLabel(I18n.pick("Файлы:", "Files:")));
        structFileCombo.setPrototypeDisplayValue("storystructures.json");
        top.add(structFileCombo);

        JButton presetBtn = new JButton(I18n.pick("Пресет", "Preset"));
        top.add(presetBtn);

        top.add(Box.createHorizontalStrut(4));
        top.add(new JLabel(I18n.pick("Запись:", "Entry:")));
        structEntryCombo.setPrototypeDisplayValue("#1 — custom-surface-ruin");
        top.add(structEntryCombo);
        JButton addEntryBtn = new JButton("+");
        JButton dupEntryBtn = new JButton(I18n.pick("Дубл.", "Dup"));
        JButton remEntryBtn = new JButton("-");
        top.add(addEntryBtn);
        top.add(dupEntryBtn);
        top.add(remEntryBtn);

        top.add(Box.createHorizontalStrut(4));
        top.add(new JLabel(I18n.pick("Файл:", "File:")));
        top.add(structPathField);
        top.add(new JLabel(".json"));
        JButton saveBtn = new JButton(I18n.pick("Сохранить в worldgen/", "Save to worldgen/"));
        VsTheme.styleAccentButton(saveBtn);
        top.add(saveBtn);
        panel.add(top, BorderLayout.NORTH);

        JPanel form = new JPanel();
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
        form.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 8));

        // File-level bar
        structRootPropsPanel.setBorder(BorderFactory.createTitledBorder(I18n.pick("Параметры файла", "File-Level Settings")));
        form.add(structRootPropsPanel);
        form.add(Box.createVerticalStrut(6));

        // Common core section
        JPanel coreSec = new JPanel(new GridBagLayout());
        coreSec.setBorder(BorderFactory.createTitledBorder(I18n.pick("Основные параметры записи", "Entry Core Properties")));
        structPlacementCombo.setEditable(true);
        structBuildModeCombo.setEditable(true);
        structRockRemapCombo.setEditable(true);
        structWoodRemapCombo.setEditable(true);
        GridBagConstraints g = gbc();
        addFormRow(coreSec, g, 0, "code:", structCodeField, "name:", structNameField);
        addFormRow(coreSec, g, 1, "group:", structGroupField, "chance:", structChanceSpinner);
        addFormRow(coreSec, g, 2, "placement:", structPlacementCombo, "offsetY:", structOffsetYSpinner);
        addFormRow(coreSec, g, 3, "minGroupDistance:", structMinGroupDistSpinner, "buildMode:", structBuildModeCombo);
        addFormRow(coreSec, g, 4, "rockTypeRemapGroup:", structRockRemapCombo, "woodTypeRemapGroup:", structWoodRemapCombo);

        JPanel checksRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        checksRow.add(structSuppressTreesCheck);
        checksRow.add(structSuppressRivuletsCheck);
        checksRow.add(structBuildProtectedCheck);
        checksRow.add(structPostPassCheck);
        addFormRowSingle(coreSec, g, 5, I18n.pick("Флаги:", "Flags:"), checksRow);
        form.add(coreSec);
        form.add(Box.createVerticalStrut(6));

        // Climate section
        JPanel climSec = new JPanel(new GridBagLayout());
        climSec.setBorder(BorderFactory.createTitledBorder(
                I18n.pick("Климатические ограничения (пусто = не задано)", "Climate Constraints (blank = unset)")));
        GridBagConstraints cg = gbc();
        addFormRow(climSec, cg, 0, "minTemp:", structMinTempField, "maxTemp:", structMaxTempField);
        addFormRow(climSec, cg, 1, "minRain:", structMinRainField, "maxRain:", structMaxRainField);
        addFormRow(climSec, cg, 2, "minForest:", structMinForestField, "maxForest:", structMaxForestField);
        form.add(climSec);
        form.add(Box.createVerticalStrut(6));

        // Simple Schematics List (for structures & storystructures)
        structSimpleSchemsSec.setBorder(BorderFactory.createTitledBorder(I18n.pick("Схематики (schematics[])", "Schematics (schematics[])")));
        structSchemsList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        JScrollPane schemListScroll = new JScrollPane(structSchemsList);
        schemListScroll.setPreferredSize(new Dimension(380, 95));
        structSimpleSchemsSec.add(schemListScroll, BorderLayout.CENTER);
        JPanel addSchemBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        structAddSchemField.setToolTipText(I18n.pick("Например: surface/custom/* или story/sanctuary", "e.g. surface/custom/* or story/sanctuary"));
        JButton addSchemBtn = new JButton(I18n.pick("+ Добавить", "+ Add"));
        JButton remSchemBtn = new JButton(I18n.pick("- Удалить", "- Remove"));
        addSchemBar.add(structAddSchemField);
        addSchemBar.add(addSchemBtn);
        addSchemBar.add(remSchemBtn);
        structSimpleSchemsSec.add(addSchemBar, BorderLayout.SOUTH);
        form.add(structSimpleSchemsSec);
        form.add(Box.createVerticalStrut(6));

        // StoryStructure-specific section
        storySpecificPanel.setBorder(BorderFactory.createTitledBorder(I18n.pick("Сюжетная структура (StoryStructure)", "Story Structure Settings")));
        GridBagConstraints stg = gbc();
        addFormRow(storySpecificPanel, stg, 0, "dependsOnStructure:", storyDependsField, "requireLandform:", storyLandformField);
        addFormRow(storySpecificPanel, stg, 1, "minSpawnDistX:", storyMinXSpinner, "maxSpawnDistX:", storyMaxXSpinner);
        addFormRow(storySpecificPanel, stg, 2, "minSpawnDistZ:", storyMinZSpinner, "maxSpawnDistZ:", storyMaxZSpinner);
        addFormRow(storySpecificPanel, stg, 3, "landformRadius:", storyLandformRadiusSpinner, "buildProtectionName:", storyProtNameField);
        addFormRowSingle(storySpecificPanel, stg, 4, "buildProtectionDesc:", storyProtDescField);
        form.add(storySpecificPanel);
        form.add(Box.createVerticalStrut(6));

        // Village-specific section
        villageSpecificPanel.setBorder(BorderFactory.createTitledBorder(I18n.pick("Поселение (Village)", "Village Settings")));
        JPanel vilTop = new JPanel(new GridBagLayout());
        GridBagConstraints vg = gbc();
        addFormRowSingle(vilTop, vg, 0, "generator:", villageGeneratorField);
        addNatFloatRow(vilTop, vg, 1, "quantityStructures:", villageQtyControls);
        villageSpecificPanel.add(vilTop, BorderLayout.NORTH);

        villageSchemsTable.setRowHeight(22);
        JScrollPane vilScroll = new JScrollPane(villageSchemsTable);
        vilScroll.setPreferredSize(new Dimension(380, 110));
        villageSpecificPanel.add(vilScroll, BorderLayout.CENTER);
        JPanel vilBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        vilBar.add(new JLabel("path:"));
        vilBar.add(villageAddPathField);
        vilBar.add(new JLabel("weight:"));
        vilBar.add(villageAddWeightSpinner);
        JButton addVilSchemBtn = new JButton("+");
        JButton remVilSchemBtn = new JButton("-");
        vilBar.add(addVilSchemBtn);
        vilBar.add(remVilSchemBtn);
        villageSpecificPanel.add(vilBar, BorderLayout.SOUTH);
        form.add(villageSpecificPanel);
        form.add(Box.createVerticalStrut(6));

        // TiledDungeon-specific section
        dungeonSpecificPanel.setBorder(BorderFactory.createTitledBorder(I18n.pick("Тайловое подземелье (TiledDungeon)", "Tiled Dungeon Settings")));
        GridBagConstraints dg = gbc();
        addFormRow(dungeonSpecificPanel, dg, 0, "", dungeonWorldgenCheck, "surfaceConnectorName:", dungeonConnectorField);
        addFormRowSingle(dungeonSpecificPanel, dg, 1, "start:", dungeonStartField);
        addFormRowSingle(dungeonSpecificPanel, dg, 2, "surface:", dungeonSurfaceField);
        addFormRow(dungeonSpecificPanel, dg, 3, "minSpawnDistance:", dungeonMinSpawnDistSpinner, "surfaceYOffset:", dungeonSurfaceYOffsetSpinner);
        addFormRow(dungeonSpecificPanel, dg, 4, "MinDepth:", dungeonMinDepthSpinner, "MaxDepth:", dungeonMaxDepthSpinner);
        addFormRow(dungeonSpecificPanel, dg, 5, "minTiles:", dungeonMinTilesSpinner, "maxTiles:", dungeonMaxTilesSpinner);
        dungeonTilesCountLabel.setForeground(VsTheme.TEXT_MUTED);
        addFormRowSingle(dungeonSpecificPanel, dg, 6, I18n.pick("Тайлы:", "Tiles:"), dungeonTilesCountLabel);
        form.add(dungeonSpecificPanel);

        JScrollPane formScroll = new JScrollPane(form);
        formScroll.getVerticalScrollBar().setUnitIncrement(16);
        formScroll.setBorder(BorderFactory.createEmptyBorder());
        structuresEditorComponent = formScroll;

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, formScroll, structJsonPane);
        split.setResizeWeight(0.62);
        panel.add(split, BorderLayout.CENTER);

        // Wire listeners
        structKindCombo.addActionListener(e -> {
            if (loadingStruct) return;
            Kind chosen = (Kind) structKindCombo.getSelectedItem();
            if (chosen != null && chosen != structDoc.getKind()) {
                loadStructPresetForKind(chosen);
            }
        });
        structFileCombo.addActionListener(e -> {
            if (refreshingStructFiles) return;
            ModWorkspace ws = getWorkspace();
            String rel = comboText(structFileCombo, "");
            if (ws != null && !rel.isEmpty() && !rel.startsWith("(")) {
                Path target = getWorldgenDir(ws).resolve(rel);
                if (Files.isRegularFile(target)) {
                    openFile(target);
                }
            }
        });
        presetBtn.addActionListener(e -> {
            Kind chosen = (Kind) structKindCombo.getSelectedItem();
            loadStructPresetForKind(chosen != null ? chosen : Kind.STRUCTURES);
        });
        structEntryCombo.addActionListener(e -> {
            if (!loadingStruct && structEntryCombo.getSelectedIndex() >= 0) {
                structDoc.setSelectedIndex(structEntryCombo.getSelectedIndex());
                populateStructUi();
            }
        });
        addEntryBtn.addActionListener(e -> {
            structDoc.addEntry();
            populateStructUi();
        });
        dupEntryBtn.addActionListener(e -> {
            if (structDoc.duplicateSelectedEntry() >= 0) {
                populateStructUi();
            }
        });
        remEntryBtn.addActionListener(e -> {
            if (structDoc.removeSelectedEntry()) {
                populateStructUi();
            }
        });
        saveBtn.addActionListener(e -> saveStruct());

        addSchemBtn.addActionListener(e -> {
            String path = structAddSchemField.getText().trim();
            if (!path.isEmpty()) {
                structSchemsListModel.addElement(path);
                structAddSchemField.setText("");
                syncStructFromUi();
            }
        });
        remSchemBtn.addActionListener(e -> {
            int idx = structSchemsList.getSelectedIndex();
            if (idx >= 0) {
                structSchemsListModel.remove(idx);
                syncStructFromUi();
            }
        });

        addVilSchemBtn.addActionListener(e -> {
            String path = villageAddPathField.getText().trim();
            if (!path.isEmpty()) {
                stopEditing(villageSchemsTable);
                double w = ((Number) villageAddWeightSpinner.getValue()).doubleValue();
                villageSchemsModel.addRow(new Object[]{path, w, "", ""});
                villageAddPathField.setText("");
                syncStructFromUi();
            }
        });
        remVilSchemBtn.addActionListener(e -> {
            stopEditing(villageSchemsTable);
            int row = villageSchemsTable.getSelectedRow();
            if (row >= 0) {
                villageSchemsModel.removeRow(row);
                syncStructFromUi();
            }
        });
        villageSchemsModel.addTableModelListener(e -> {
            if (!loadingStruct && e.getType() != TableModelEvent.HEADER_ROW) {
                syncStructFromUi();
            }
        });

        Runnable syncStruct = this::syncStructFromUi;
        addDocListeners(syncStruct, structCodeField, structNameField, structGroupField,
                structMinTempField, structMaxTempField, structMinRainField, structMaxRainField,
                structMinForestField, structMaxForestField,
                storyDependsField, storyLandformField, storyProtNameField, storyProtDescField,
                villageGeneratorField, dungeonStartField, dungeonSurfaceField, dungeonConnectorField);
        structChanceMulSpinner.addChangeListener(e -> syncStruct.run());
        dungeonMinDistSpinner.addChangeListener(e -> syncStruct.run());
        dungeonStoryMinDistSpinner.addChangeListener(e -> syncStruct.run());
        structChanceSpinner.addChangeListener(e -> syncStruct.run());
        structOffsetYSpinner.addChangeListener(e -> syncStruct.run());
        structMinGroupDistSpinner.addChangeListener(e -> syncStruct.run());
        structPlacementCombo.addActionListener(e -> syncStruct.run());
        attachEditableComboListener(structPlacementCombo, syncStruct);
        structBuildModeCombo.addActionListener(e -> syncStruct.run());
        attachEditableComboListener(structBuildModeCombo, syncStruct);
        structRockRemapCombo.addActionListener(e -> syncStruct.run());
        attachEditableComboListener(structRockRemapCombo, syncStruct);
        structWoodRemapCombo.addActionListener(e -> syncStruct.run());
        attachEditableComboListener(structWoodRemapCombo, syncStruct);
        structSuppressTreesCheck.addActionListener(e -> syncStruct.run());
        structSuppressRivuletsCheck.addActionListener(e -> syncStruct.run());
        structBuildProtectedCheck.addActionListener(e -> syncStruct.run());
        structPostPassCheck.addActionListener(e -> syncStruct.run());
        storyMinXSpinner.addChangeListener(e -> syncStruct.run());
        storyMaxXSpinner.addChangeListener(e -> syncStruct.run());
        storyMinZSpinner.addChangeListener(e -> syncStruct.run());
        storyMaxZSpinner.addChangeListener(e -> syncStruct.run());
        storyLandformRadiusSpinner.addChangeListener(e -> syncStruct.run());
        villageQtyControls.onChange(syncStruct);
        dungeonWorldgenCheck.addActionListener(e -> syncStruct.run());
        dungeonMinSpawnDistSpinner.addChangeListener(e -> syncStruct.run());
        dungeonSurfaceYOffsetSpinner.addChangeListener(e -> syncStruct.run());
        dungeonMinDepthSpinner.addChangeListener(e -> syncStruct.run());
        dungeonMaxDepthSpinner.addChangeListener(e -> syncStruct.run());
        dungeonMinTilesSpinner.addChangeListener(e -> syncStruct.run());
        dungeonMaxTilesSpinner.addChangeListener(e -> syncStruct.run());

        return panel;
    }

    private void loadStructPresetForKind(Kind kind) {
        switch (kind) {
            case STORY_STRUCTURES -> {
                structDoc = TreeStructureWorldDocument.createStoryStructurePreset();
                structPathField.setText("storystructures");
            }
            case VILLAGES -> {
                structDoc = TreeStructureWorldDocument.createVillagePreset();
                structPathField.setText("villages");
            }
            case TILED_DUNGEONS -> {
                structDoc = TreeStructureWorldDocument.createTiledDungeonPreset();
                structPathField.setText("tileddungeons");
            }
            default -> {
                structDoc = TreeStructureWorldDocument.createStructurePreset();
                structPathField.setText("structures");
            }
        }
        populateStructUi();
    }

    private void populateStructUi() {
        loadingStruct = true;
        try {
            Kind k = structDoc.getKind();
            structKindCombo.setSelectedItem(k);
            refreshEntryCombo(structEntryCombo, structDoc);

            // Rebuild root props bar per kind
            structRootPropsPanel.removeAll();
            if (k == Kind.STRUCTURES || k == Kind.VILLAGES) {
                structRootPropsPanel.add(new JLabel("chanceMultiplier:"));
                setSpinnerDoubleClamped(structChanceMulSpinner, structDoc.getChanceMultiplier());
                structRootPropsPanel.add(structChanceMulSpinner);
                structRootPropsPanel.setVisible(true);
            } else if (k == Kind.TILED_DUNGEONS) {
                structRootPropsPanel.add(new JLabel("minDistance:"));
                setSpinnerIntClamped(dungeonMinDistSpinner, structDoc.getMinDistance());
                structRootPropsPanel.add(dungeonMinDistSpinner);
                structRootPropsPanel.add(new JLabel("storyStructMinDistance:"));
                setSpinnerIntClamped(dungeonStoryMinDistSpinner, structDoc.getStoryStructMinDistance());
                structRootPropsPanel.add(dungeonStoryMinDistSpinner);
                structRootPropsPanel.setVisible(true);
            } else {
                structRootPropsPanel.setVisible(false);
            }
            structRootPropsPanel.revalidate();
            structRootPropsPanel.repaint();

            structCodeField.setText(structDoc.getEntryCode());
            structNameField.setText(structDoc.getEntryName());
            structGroupField.setText(structDoc.getEntryGroup());
            setSpinnerDoubleClamped(structChanceSpinner, structDoc.getEntryChance());
            structPlacementCombo.setSelectedItem(structDoc.getEntryPlacement());
            setSpinnerIntClamped(structOffsetYSpinner, structDoc.getEntryOffsetY());
            setSpinnerIntClamped(structMinGroupDistSpinner, structDoc.getEntryMinGroupDistance());
            structBuildModeCombo.setSelectedItem(structDoc.getEntryBuildMode());
            structRockRemapCombo.setSelectedItem(structDoc.getEntryRockTypeRemapGroup());
            structWoodRemapCombo.setSelectedItem(structDoc.getEntryWoodTypeRemapGroup());
            structSuppressTreesCheck.setSelected(structDoc.isEntrySuppressTrees());
            structSuppressRivuletsCheck.setSelected(structDoc.isEntrySuppressRivulets());
            structBuildProtectedCheck.setSelected(structDoc.isEntryBuildProtected());
            structPostPassCheck.setSelected(structDoc.isEntryPostPass());

            structMinTempField.setText(formatNullableNum(structDoc.getEntryMinTemp()));
            structMaxTempField.setText(formatNullableNum(structDoc.getEntryMaxTemp()));
            structMinRainField.setText(formatNullableNum(structDoc.getEntryMinRain()));
            structMaxRainField.setText(formatNullableNum(structDoc.getEntryMaxRain()));
            structMinForestField.setText(formatNullableNum(structDoc.getEntryMinForest()));
            structMaxForestField.setText(formatNullableNum(structDoc.getEntryMaxForest()));

            // Visibility per kind
            structSimpleSchemsSec.setVisible(k == Kind.STRUCTURES || k == Kind.STORY_STRUCTURES);
            storySpecificPanel.setVisible(k == Kind.STORY_STRUCTURES);
            villageSpecificPanel.setVisible(k == Kind.VILLAGES);
            dungeonSpecificPanel.setVisible(k == Kind.TILED_DUNGEONS);

            if (k == Kind.STRUCTURES || k == Kind.STORY_STRUCTURES) {
                structSchemsListModel.clear();
                for (String s : structDoc.getEntrySchematics()) {
                    structSchemsListModel.addElement(s);
                }
            }
            if (k == Kind.STORY_STRUCTURES) {
                storyDependsField.setText(structDoc.getStoryDependsOnStructure());
                setSpinnerIntClamped(storyMinXSpinner, structDoc.getStoryMinSpawnDistX());
                setSpinnerIntClamped(storyMaxXSpinner, structDoc.getStoryMaxSpawnDistX());
                setSpinnerIntClamped(storyMinZSpinner, structDoc.getStoryMinSpawnDistZ());
                setSpinnerIntClamped(storyMaxZSpinner, structDoc.getStoryMaxSpawnDistZ());
                storyLandformField.setText(structDoc.getStoryRequireLandform());
                setSpinnerIntClamped(storyLandformRadiusSpinner, structDoc.getStoryLandformRadius());
                storyProtNameField.setText(structDoc.getStoryBuildProtectionName());
                storyProtDescField.setText(structDoc.getStoryBuildProtectionDesc());
            } else if (k == Kind.VILLAGES) {
                villageGeneratorField.setText(structDoc.getVillageGenerator());
                villageQtyControls.load(structDoc.getVillageQuantityStructures());
                villageSchemsModel.setRowCount(0);
                for (VillageSchematicRef ref : structDoc.getVillageSchematics()) {
                    villageSchemsModel.addRow(new Object[]{
                            ref.path(),
                            ref.weight(),
                            ref.minQuantity() != null ? ref.minQuantity() : "",
                            ref.maxQuantity() != null ? ref.maxQuantity() : ""
                    });
                }
            } else if (k == Kind.TILED_DUNGEONS) {
                dungeonWorldgenCheck.setSelected(structDoc.isDungeonWorldgen());
                dungeonStartField.setText(structDoc.getDungeonStart());
                dungeonSurfaceField.setText(structDoc.getDungeonSurface());
                dungeonConnectorField.setText(structDoc.getDungeonSurfaceConnectorName());
                setSpinnerIntClamped(dungeonMinSpawnDistSpinner, structDoc.getDungeonMinSpawnDistance());
                setSpinnerIntClamped(dungeonSurfaceYOffsetSpinner, structDoc.getDungeonSurfaceYOffset());
                setSpinnerIntClamped(dungeonMinDepthSpinner, structDoc.getDungeonMinDepth());
                setSpinnerIntClamped(dungeonMaxDepthSpinner, structDoc.getDungeonMaxDepth());
                setSpinnerIntClamped(dungeonMinTilesSpinner, structDoc.getDungeonMinTiles());
                setSpinnerIntClamped(dungeonMaxTilesSpinner, structDoc.getDungeonMaxTiles());
                dungeonTilesCountLabel.setText(I18n.pick("Определений в tiles[]: ", "Definitions in tiles[]: ")
                        + structDoc.getDungeonTileCount());
            }

            structJsonPane.setJson(structDoc.toPrettyJson());
        } finally {
            loadingStruct = false;
        }
    }

    private void syncStructFromUi() {
        if (loadingStruct) return;
        Kind k = structDoc.getKind();
        if (k == Kind.STRUCTURES || k == Kind.VILLAGES) {
            structDoc.setChanceMultiplier(((Number) structChanceMulSpinner.getValue()).doubleValue());
        } else if (k == Kind.TILED_DUNGEONS) {
            structDoc.setMinDistance(((Number) dungeonMinDistSpinner.getValue()).intValue());
            structDoc.setStoryStructMinDistance(((Number) dungeonStoryMinDistSpinner.getValue()).intValue());
        }

        structDoc.setEntryCode(structCodeField.getText().trim());
        structDoc.setEntryName(structNameField.getText().trim());
        structDoc.setEntryGroup(structGroupField.getText().trim());
        if (k != Kind.STORY_STRUCTURES) {
            structDoc.setEntryChance(((Number) structChanceSpinner.getValue()).doubleValue());
        }
        if (k != Kind.VILLAGES && k != Kind.TILED_DUNGEONS) {
            structDoc.setEntryPlacement(comboText(structPlacementCombo, "surface"));
        }
        structDoc.setEntryOffsetY(((Number) structOffsetYSpinner.getValue()).intValue());
        structDoc.setEntryMinGroupDistance(((Number) structMinGroupDistSpinner.getValue()).intValue());
        structDoc.setEntryBuildMode(comboText(structBuildModeCombo, ""));
        structDoc.setEntryRockTypeRemapGroup(comboText(structRockRemapCombo, ""));
        structDoc.setEntryWoodTypeRemapGroup(comboText(structWoodRemapCombo, ""));
        structDoc.setEntrySuppressTrees(structSuppressTreesCheck.isSelected());
        structDoc.setEntrySuppressRivulets(structSuppressRivuletsCheck.isSelected());
        structDoc.setEntryBuildProtected(structBuildProtectedCheck.isSelected());
        structDoc.setEntryPostPass(structPostPassCheck.isSelected());

        structDoc.setEntryMinTemp(parseNullableDouble(structMinTempField.getText()));
        structDoc.setEntryMaxTemp(parseNullableDouble(structMaxTempField.getText()));
        structDoc.setEntryMinRain(parseNullableDouble(structMinRainField.getText()));
        structDoc.setEntryMaxRain(parseNullableDouble(structMaxRainField.getText()));
        structDoc.setEntryMinForest(parseNullableDouble(structMinForestField.getText()));
        structDoc.setEntryMaxForest(parseNullableDouble(structMaxForestField.getText()));

        if (k == Kind.STRUCTURES || k == Kind.STORY_STRUCTURES) {
            List<String> schems = new ArrayList<>();
            for (int i = 0; i < structSchemsListModel.size(); i++) {
                schems.add(structSchemsListModel.get(i));
            }
            structDoc.setEntrySchematics(schems);
        }
        if (k == Kind.STORY_STRUCTURES) {
            structDoc.setStoryDependsOnStructure(storyDependsField.getText().trim());
            structDoc.setStoryMinSpawnDistX(((Number) storyMinXSpinner.getValue()).intValue());
            structDoc.setStoryMaxSpawnDistX(((Number) storyMaxXSpinner.getValue()).intValue());
            structDoc.setStoryMinSpawnDistZ(((Number) storyMinZSpinner.getValue()).intValue());
            structDoc.setStoryMaxSpawnDistZ(((Number) storyMaxZSpinner.getValue()).intValue());
            structDoc.setStoryRequireLandform(storyLandformField.getText().trim());
            structDoc.setStoryLandformRadius(((Number) storyLandformRadiusSpinner.getValue()).intValue());
            structDoc.setStoryBuildProtectionName(storyProtNameField.getText().trim());
            structDoc.setStoryBuildProtectionDesc(storyProtDescField.getText().trim());
        } else if (k == Kind.VILLAGES) {
            structDoc.setVillageGenerator(villageGeneratorField.getText().trim());
            structDoc.setVillageQuantityStructures(
                    villageQtyControls.getDist(),
                    villageQtyControls.getAvg(),
                    villageQtyControls.getVar()
            );
            List<VillageSchematicRef> refs = new ArrayList<>();
            for (int r = 0; r < villageSchemsModel.getRowCount(); r++) {
                String path = cellString(villageSchemsModel, r, 0);
                if (path.isEmpty()) continue;
                double w = cellDouble(villageSchemsModel, r, 1, 10.0);
                Integer minQ = parseNullableInt(cellString(villageSchemsModel, r, 2));
                Integer maxQ = parseNullableInt(cellString(villageSchemsModel, r, 3));
                refs.add(new VillageSchematicRef(path, w, minQ, maxQ));
            }
            structDoc.setVillageSchematics(refs);
        } else if (k == Kind.TILED_DUNGEONS) {
            structDoc.setDungeonWorldgen(dungeonWorldgenCheck.isSelected());
            structDoc.setDungeonStart(dungeonStartField.getText().trim());
            structDoc.setDungeonSurface(dungeonSurfaceField.getText().trim());
            structDoc.setDungeonSurfaceConnectorName(dungeonConnectorField.getText().trim());
            structDoc.setDungeonMinSpawnDistance(((Number) dungeonMinSpawnDistSpinner.getValue()).intValue());
            structDoc.setDungeonSurfaceYOffset(((Number) dungeonSurfaceYOffsetSpinner.getValue()).intValue());
            structDoc.setDungeonMinDepth(((Number) dungeonMinDepthSpinner.getValue()).intValue());
            structDoc.setDungeonMaxDepth(((Number) dungeonMaxDepthSpinner.getValue()).intValue());
            structDoc.setDungeonMinTiles(((Number) dungeonMinTilesSpinner.getValue()).intValue());
            structDoc.setDungeonMaxTiles(((Number) dungeonMaxTilesSpinner.getValue()).intValue());
        }

        loadingStruct = true;
        try {
            refreshEntryCombo(structEntryCombo, structDoc);
        } finally {
            loadingStruct = false;
        }
        structJsonPane.setJson(structDoc.toPrettyJson());
    }

    private void applyStructJson() {
        try {
            structDoc.replaceFromJson(structJsonPane.getText());
            populateStructUi();
        } catch (Exception ex) {
            showError(I18n.pick("Ошибка разбора Structures JSON: ", "Invalid Structures JSON: ") + ex.getMessage());
        }
    }

    private void saveStruct() {
        ModWorkspace ws = getWorkspace();
        if (ws == null) {
            showError(I18n.pick("Сначала откройте или создайте мод.", "Open or create a mod workspace first."));
            return;
        }
        stopEditing(villageSchemsTable);
        syncStructFromUi();
        String raw = structPathField.getText().trim();
        if (raw.isEmpty()) {
            raw = defaultFileStemForKind(structDoc.getKind());
            structPathField.setText(raw);
        }
        try {
            Path target = resolveJsonTarget(getWorldgenDir(ws), raw);
            structDoc.save(target);
            notifyWorkspaceChanged();
            refreshFromWorkspace();
            showSaved(I18n.pick("Файл структур сохранён:\n", "Structures file saved:\n") + target);
        } catch (Exception ex) {
            showError(I18n.pick("Ошибка сохранения структур: ", "Failed to save structures file: ") + ex.getMessage());
        }
    }

    // =========================================================================
    // Sub-Tab 4: Terrain & Layers
    // =========================================================================

    private JPanel buildTerrainConfigPanel() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 4));
        top.add(new JLabel(I18n.pick("Конфиг:", "Config:")));
        terrainKindCombo.setRenderer(kindRenderer());
        top.add(terrainKindCombo);
        top.add(new JLabel(I18n.pick("Файлы:", "Files:")));
        terrainFileCombo.setPrototypeDisplayValue("geologicprovinces.json");
        top.add(terrainFileCombo);

        JButton presetBtn = new JButton(I18n.pick("Пресет", "Preset"));
        top.add(presetBtn);

        top.add(terrainTreePropListCombo);
        top.add(new JLabel(I18n.pick("Запись:", "Entry:")));
        terrainEntryCombo.setPrototypeDisplayValue("#1 — rolling-hills");
        top.add(terrainEntryCombo);
        top.add(terrainAddEntryBtn);
        top.add(terrainDupEntryBtn);
        top.add(terrainRemEntryBtn);

        top.add(Box.createHorizontalStrut(4));
        top.add(new JLabel(I18n.pick("Файл:", "File:")));
        top.add(terrainPathField);
        top.add(new JLabel(".json"));
        JButton saveBtn = new JButton(I18n.pick("Сохранить в worldgen/", "Save to worldgen/"));
        VsTheme.styleAccentButton(saveBtn);
        top.add(saveBtn);
        panel.add(top, BorderLayout.NORTH);

        terrainCardsPanel.add(buildLandformsCard(), Kind.LANDFORMS.name());
        terrainCardsPanel.add(buildGeologicProvincesCard(), Kind.GEOLOGIC_PROVINCES.name());
        terrainCardsPanel.add(buildRockStrataCard(), Kind.ROCK_STRATA.name());
        terrainCardsPanel.add(buildBlockLayersCard(), Kind.BLOCK_LAYERS.name());
        terrainCardsPanel.add(buildGlobalCard(), Kind.GLOBAL.name());
        terrainCardsPanel.add(buildTreeGenPropertiesCard(), Kind.TREEGEN_PROPERTIES.name());
        terrainCardsPanel.add(buildGenericWorldgenCard(), Kind.GENERIC_WORLDGEN.name());

        JScrollPane formScroll = new JScrollPane(terrainCardsPanel);
        formScroll.getVerticalScrollBar().setUnitIncrement(16);
        formScroll.setBorder(BorderFactory.createEmptyBorder());
        terrainEditorComponent = formScroll;

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, formScroll, terrainJsonPane);
        split.setResizeWeight(0.6);
        panel.add(split, BorderLayout.CENTER);

        // Listeners
        terrainKindCombo.addActionListener(e -> {
            if (loadingTerrain) return;
            Kind chosen = (Kind) terrainKindCombo.getSelectedItem();
            if (chosen != null && chosen != terrainDoc.getKind()) {
                loadTerrainPresetForKind(chosen);
            }
        });
        terrainFileCombo.addActionListener(e -> {
            if (refreshingTerrainFiles) return;
            ModWorkspace ws = getWorkspace();
            String rel = comboText(terrainFileCombo, "");
            if (ws != null && !rel.isEmpty() && !rel.startsWith("(")) {
                Path target = getWorldgenDir(ws).resolve(rel);
                if (Files.isRegularFile(target)) {
                    openFile(target);
                }
            }
        });
        presetBtn.addActionListener(e -> {
            Kind chosen = (Kind) terrainKindCombo.getSelectedItem();
            loadTerrainPresetForKind(chosen != null ? chosen : Kind.LANDFORMS);
        });
        terrainTreePropListCombo.addActionListener(e -> {
            if (!loadingTerrain && terrainDoc.getKind() == Kind.TREEGEN_PROPERTIES) {
                terrainDoc.setUseSecondaryArray(terrainTreePropListCombo.getSelectedIndex() == 1);
                populateTerrainUi();
            }
        });
        terrainEntryCombo.addActionListener(e -> {
            if (!loadingTerrain && terrainEntryCombo.getSelectedIndex() >= 0) {
                terrainDoc.setSelectedIndex(terrainEntryCombo.getSelectedIndex());
                populateTerrainUi();
            }
        });
        terrainAddEntryBtn.addActionListener(e -> {
            if (terrainDoc.addEntry() >= 0) {
                populateTerrainUi();
            }
        });
        terrainDupEntryBtn.addActionListener(e -> {
            if (terrainDoc.duplicateSelectedEntry() >= 0) {
                populateTerrainUi();
            }
        });
        terrainRemEntryBtn.addActionListener(e -> {
            if (terrainDoc.removeSelectedEntry()) {
                populateTerrainUi();
            }
        });
        saveBtn.addActionListener(e -> saveTerrain());

        return panel;
    }

    private JPanel buildLandformsCard() {
        JPanel p = new JPanel(new GridBagLayout());
        p.setBorder(BorderFactory.createTitledBorder(I18n.pick("Ландшафт (landforms.json)", "Landform Variant (landforms.json)")));
        lfColorSwatch.setPreferredSize(new Dimension(26, 22));
        lfColorSwatch.setBorder(BorderFactory.createLineBorder(VsTheme.BORDER));
        JPanel colorRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        colorRow.add(lfColorField);
        colorRow.add(lfColorSwatch);

        GridBagConstraints g = gbc();
        addFormRow(p, g, 0, "root code:", lfRootCodeField, "variant code:", lfCodeField);
        addFormRow(p, g, 1, "hexcolor:", colorRow, "weight:", lfWeightSpinner);
        addFormRow(p, g, 2, "minTemp:", lfMinTempField, "minRain:", lfMinRainField);
        addFormRowSingle(p, g, 3, "", lfUseClimateCheck);
        addFormRowSingle(p, g, 4, "terrainOctaves:", lfOctavesField);
        addFormRowSingle(p, g, 5, "terrainOctaveThresholds:", lfOctaveThresholdsField);
        addFormRowSingle(p, g, 6, "terrainYKeyPositions:", lfYKeyPosField);
        addFormRowSingle(p, g, 7, "terrainYKeyThresholds:", lfYKeyThreshField);

        Runnable sync = this::syncTerrainFromUi;
        addDocListeners(sync, lfRootCodeField, lfCodeField, lfColorField, lfMinTempField, lfMinRainField,
                lfOctavesField, lfOctaveThresholdsField, lfYKeyPosField, lfYKeyThreshField);
        lfWeightSpinner.addChangeListener(e -> sync.run());
        lfUseClimateCheck.addActionListener(e -> sync.run());
        return wrapTopAligned(p);
    }

    private JPanel buildGeologicProvincesCard() {
        JPanel p = new JPanel(new GridBagLayout());
        p.setBorder(BorderFactory.createTitledBorder(I18n.pick("Геологическая провинция (geologicprovinces.json)", "Geologic Province")));
        gpColorSwatch.setPreferredSize(new Dimension(26, 22));
        gpColorSwatch.setBorder(BorderFactory.createLineBorder(VsTheme.BORDER));
        JPanel colorRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        colorRow.add(gpColorField);
        colorRow.add(gpColorSwatch);

        GridBagConstraints g = gbc();
        addFormRow(p, g, 0, "root code:", gpRootCodeField, "variant code:", gpCodeField);
        addFormRow(p, g, 1, "hexcolor:", colorRow, "weight:", gpWeightSpinner);
        addFormRow(p, g, 2, "Sedimentary maxThickness:", gpSedMaxField, "Metamorphic maxThickness:", gpMetMaxField);
        addFormRow(p, g, 3, "Igneous maxThickness:", gpIgnMaxField, "Volcanic maxThickness:", gpVolMaxField);

        Runnable sync = this::syncTerrainFromUi;
        addDocListeners(sync, gpRootCodeField, gpCodeField, gpColorField,
                gpSedMaxField, gpMetMaxField, gpIgnMaxField, gpVolMaxField);
        gpWeightSpinner.addChangeListener(e -> sync.run());
        return wrapTopAligned(p);
    }

    private JPanel buildRockStrataCard() {
        JPanel p = new JPanel(new GridBagLayout());
        p.setBorder(BorderFactory.createTitledBorder(I18n.pick("Слой горных пород (rockstrata.json)", "Rock Stratum (rockstrata.json)")));
        attachAssetAuto(rsBlockCodeField);
        rsGenDirCombo.setEditable(true);
        rsRockGroupCombo.setEditable(true);

        GridBagConstraints g = gbc();
        addFormRow(p, g, 0, "root code:", rsRootCodeField, "blockcode:", rsBlockCodeField);
        addFormRow(p, g, 1, "genDir:", rsGenDirCombo, "rockGroup:", rsRockGroupCombo);
        addFormRowSingle(p, g, 2, "amplitudes:", rsAmplitudesField);
        addFormRowSingle(p, g, 3, "thresholds:", rsThresholdsField);
        addFormRowSingle(p, g, 4, "frequencies:", rsFrequenciesField);

        Runnable sync = this::syncTerrainFromUi;
        addDocListeners(sync, rsRootCodeField, rsBlockCodeField, rsAmplitudesField, rsThresholdsField, rsFrequenciesField);
        rsGenDirCombo.addActionListener(e -> sync.run());
        attachEditableComboListener(rsGenDirCombo, sync);
        rsRockGroupCombo.addActionListener(e -> sync.run());
        attachEditableComboListener(rsRockGroupCombo, sync);
        return wrapTopAligned(p);
    }

    private JPanel buildBlockLayersCard() {
        JPanel box = new JPanel();
        box.setLayout(new BoxLayout(box, BoxLayout.Y_AXIS));

        JPanel rootSec = new JPanel(new GridBagLayout());
        rootSec.setBorder(BorderFactory.createTitledBorder(I18n.pick("Общие слои (blocklayers.json)", "Global Layer Settings")));
        attachAssetAuto(blSnowBlockField);
        attachAssetAuto(blBeachBlockField);
        GridBagConstraints rg = gbc();
        addFormRow(rootSec, rg, 0, "blockLayerTransitionSize:", blTransitionSpinner, "snowlayer.blockCode:", blSnowBlockField);
        addFormRowSingle(rootSec, rg, 1, "beachlayer.blockCode:", blBeachBlockField);
        box.add(rootSec);
        box.add(Box.createVerticalStrut(6));

        JPanel entrySec = new JPanel(new GridBagLayout());
        entrySec.setBorder(BorderFactory.createTitledBorder(I18n.pick("Выбранный слой (blocklayers[])", "Active Layer (blocklayers[])")));
        attachAssetAuto(blBlockCodeField);
        GridBagConstraints g = gbc();
        addFormRow(entrySec, g, 0, "name:", blNameField, "id:", blIdField);
        addFormRowSingle(entrySec, g, 1, "blockCode:", blBlockCodeField);
        addFormRow(entrySec, g, 2, "minTemp:", blMinTempField, "maxTemp:", blMaxTempField);
        addFormRow(entrySec, g, 3, "minRain:", blMinRainField, "maxRain:", blMaxRainField);
        addFormRow(entrySec, g, 4, "minFertility:", blMinFertField, "maxFertility:", blMaxFertField);
        addFormRow(entrySec, g, 5, "minY:", blMinYField, "maxY:", blMaxYField);
        blSubRulesInfoLabel.setForeground(VsTheme.TEXT_MUTED);
        addFormRowSingle(entrySec, g, 6, "blockCodeByMin:", blSubRulesInfoLabel);
        box.add(entrySec);

        Runnable sync = this::syncTerrainFromUi;
        blTransitionSpinner.addChangeListener(e -> sync.run());
        addDocListeners(sync, blSnowBlockField, blBeachBlockField, blNameField, blIdField, blBlockCodeField,
                blMinTempField, blMaxTempField, blMinRainField, blMaxRainField,
                blMinFertField, blMaxFertField, blMinYField, blMaxYField);
        return wrapTopAligned(box);
    }

    private JPanel buildGlobalCard() {
        JPanel p = new JPanel(new GridBagLayout());
        p.setBorder(BorderFactory.createTitledBorder(I18n.pick("Глобальные блоки мира (global.json)", "Global Worldgen Blocks (global.json)")));

        String[] blockKeys = {
                "defaultRockCode", "waterBlockCode", "saltwaterBlockCode", "waterRapidsBlockCode",
                "lakeIceBlockCode", "basaltBlockCode", "lavaBlockCode", "mantleBlockCode",
                "metaFillerBlockCode", "metaPathwayBlockCode", "metaUndergroundBlockCode",
                "metaAbovegroundBlockCode", "spottyMossDecorCode"
        };
        GridBagConstraints g = gbc();
        int row = 0;
        for (int i = 0; i < blockKeys.length; i += 2) {
            String k1 = blockKeys[i];
            JTextField f1 = new JTextField(18);
            attachAssetAuto(f1);
            globalStringFields.put(k1, f1);
            if (i + 1 < blockKeys.length) {
                String k2 = blockKeys[i + 1];
                JTextField f2 = new JTextField(18);
                attachAssetAuto(f2);
                globalStringFields.put(k2, f2);
                addFormRow(p, g, row++, k1 + ":", f1, k2 + ":", f2);
            } else {
                addFormRowSingle(p, g, row++, k1 + ":", f1);
            }
        }
        addFormRow(p, g, row, "waterRapidsChance:", globalWaterRapidsChanceSpinner,
                "neutralCreatureSpawnMultiplier:", globalNeutralSpawnSpinner);

        Runnable sync = this::syncTerrainFromUi;
        for (JTextField f : globalStringFields.values()) {
            f.getDocument().addDocumentListener(SimpleDocListener.of(sync));
        }
        globalWaterRapidsChanceSpinner.addChangeListener(e -> sync.run());
        globalNeutralSpawnSpinner.addChangeListener(e -> sync.run());
        return wrapTopAligned(p);
    }

    private JPanel buildTreeGenPropertiesCard() {
        JPanel box = new JPanel();
        box.setLayout(new BoxLayout(box, BoxLayout.Y_AXIS));

        JPanel rootSec = new JPanel(new GridBagLayout());
        rootSec.setBorder(BorderFactory.createTitledBorder(I18n.pick("Общие параметры генерации деревьев", "Global Tree Generation")));
        attachAssetAuto(tgpVinesGenField);
        attachAssetAuto(tgpVinesEndField);
        GridBagConstraints rg = gbc();
        addNatFloatRow(rootSec, rg, 0, "treesPerChunk:", tgpTreesPerChunk);
        addNatFloatRow(rootSec, rg, 1, "shrubsPerChunk:", tgpShrubsPerChunk);
        addFormRow(rootSec, rg, 2, "vinesBlockGenerator:", tgpVinesGenField, "vinesBlockCodeEnd:", tgpVinesEndField);
        addFormRow(rootSec, rg, 3, "vinesMinRain:", tgpVinesMinRainSpinner, "vinesMinTemp:", tgpVinesMinTempSpinner);
        box.add(rootSec);
        box.add(Box.createVerticalStrut(6));

        JPanel entrySec = new JPanel(new GridBagLayout());
        entrySec.setBorder(BorderFactory.createTitledBorder(I18n.pick("Запись дерева / куста (treegens[] / shrubgens[])", "Tree/Shrub Entry")));
        GridBagConstraints g = gbc();
        addFormRow(entrySec, g, 0, "Generator:", tgpGeneratorField, "Weight:", tgpWeightSpinner);
        addFormRow(entrySec, g, 1, "MinTemp:", tgpMinTempField, "MaxTemp:", tgpMaxTempField);
        addFormRow(entrySec, g, 2, "MinRain (0..255):", tgpMinRainField, "MaxRain (0..255):", tgpMaxRainField);
        addFormRow(entrySec, g, 3, "MinFert (0..255):", tgpMinFertField, "MaxFert (0..255):", tgpMaxFertField);
        addFormRow(entrySec, g, 4, "MinForest (0..255):", tgpMinForestField, "MaxForest (0..255):", tgpMaxForestField);
        addFormRow(entrySec, g, 5, "MinHeight (0..1):", tgpMinHeightField, "MaxHeight (0..1):", tgpMaxHeightField);
        addFormRow(entrySec, g, 6, "MinSize:", tgpMinSizeField, "MaxSize:", tgpMaxSizeField);
        addFormRowSingle(entrySec, g, 7, "SuitabilitySizeBonus:", tgpSuitBonusField);
        box.add(entrySec);

        Runnable sync = this::syncTerrainFromUi;
        tgpTreesPerChunk.onChange(sync);
        tgpShrubsPerChunk.onChange(sync);
        tgpVinesMinRainSpinner.addChangeListener(e -> sync.run());
        tgpVinesMinTempSpinner.addChangeListener(e -> sync.run());
        tgpWeightSpinner.addChangeListener(e -> sync.run());
        addDocListeners(sync, tgpVinesGenField, tgpVinesEndField, tgpGeneratorField,
                tgpMinTempField, tgpMaxTempField, tgpMinRainField, tgpMaxRainField,
                tgpMinFertField, tgpMaxFertField, tgpMinForestField, tgpMaxForestField,
                tgpMinHeightField, tgpMaxHeightField, tgpMinSizeField, tgpMaxSizeField, tgpSuitBonusField);
        return wrapTopAligned(box);
    }

    private JPanel buildGenericWorldgenCard() {
        JPanel p = new JPanel(new BorderLayout());
        p.setBorder(BorderFactory.createTitledBorder(I18n.pick("Произвольный worldgen JSON", "Generic Worldgen JSON")));
        JLabel hint = new JLabel(I18n.pick(
                "<html>Этот файл редактируется напрямую через панель JSON справа.<br>Все поля сохраняются без потерь.</html>",
                "<html>Edit this worldgen file directly in the Live JSON panel on the right.<br>All fields are preserved losslessly.</html>"
        ));
        hint.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        p.add(hint, BorderLayout.NORTH);
        return p;
    }

    private void loadTerrainPresetForKind(Kind kind) {
        switch (kind) {
            case GEOLOGIC_PROVINCES -> {
                terrainDoc = TreeStructureWorldDocument.createGeologicProvincePreset();
                terrainPathField.setText("geologicprovinces");
            }
            case ROCK_STRATA -> {
                terrainDoc = TreeStructureWorldDocument.createRockStrataPreset();
                terrainPathField.setText("rockstrata");
            }
            case BLOCK_LAYERS -> {
                terrainDoc = TreeStructureWorldDocument.createBlockLayersPreset();
                terrainPathField.setText("blocklayers");
            }
            case GLOBAL -> {
                terrainDoc = TreeStructureWorldDocument.createGlobalPreset();
                terrainPathField.setText("global");
            }
            case TREEGEN_PROPERTIES -> {
                terrainDoc = TreeStructureWorldDocument.createTreeGenPropertiesPreset();
                terrainPathField.setText("treengenproperties");
            }
            default -> {
                terrainDoc = TreeStructureWorldDocument.createLandformPreset();
                terrainPathField.setText("landforms");
            }
        }
        populateTerrainUi();
    }

    private void populateTerrainUi() {
        loadingTerrain = true;
        try {
            Kind k = terrainDoc.getKind();
            if (isTerrainKind(k)) {
                terrainKindCombo.setSelectedItem(k);
            }
            boolean hasCollection = terrainDoc.getEntryArrayKey() != null;
            terrainEntryCombo.setVisible(hasCollection);
            terrainAddEntryBtn.setVisible(hasCollection);
            terrainDupEntryBtn.setVisible(hasCollection);
            terrainRemEntryBtn.setVisible(hasCollection);
            terrainTreePropListCombo.setVisible(k == Kind.TREEGEN_PROPERTIES);
            if (k == Kind.TREEGEN_PROPERTIES) {
                terrainTreePropListCombo.setSelectedIndex(terrainDoc.isUsingSecondaryArray() ? 1 : 0);
            }
            if (hasCollection) {
                refreshEntryCombo(terrainEntryCombo, terrainDoc);
            }

            String cardName = isTerrainKind(k) ? k.name() : Kind.GENERIC_WORLDGEN.name();
            terrainCardLayout.show(terrainCardsPanel, cardName);

            switch (k) {
                case LANDFORMS -> {
                    lfRootCodeField.setText(terrainDoc.getRootCode());
                    lfCodeField.setText(terrainDoc.getEntryCode());
                    String hex = terrainDoc.getEntryHexColor();
                    lfColorField.setText(hex);
                    updateSwatch(lfColorSwatch, hex);
                    setSpinnerDoubleClamped(lfWeightSpinner, terrainDoc.getEntryWeight());
                    lfUseClimateCheck.setSelected(terrainDoc.isLandformUseClimateMap());
                    lfMinTempField.setText(formatNullableNum(terrainDoc.getEntryMinTemp()));
                    lfMinRainField.setText(formatNullableNum(terrainDoc.getEntryMinRain()));
                    JsonObject entry = terrainDoc.getActiveEntry();
                    lfOctavesField.setText(formatDoubleList(TreeStructureWorldDocument.getDoubleArray(entry, "terrainOctaves")));
                    lfOctaveThresholdsField.setText(formatDoubleList(TreeStructureWorldDocument.getDoubleArray(entry, "terrainOctaveThresholds")));
                    lfYKeyPosField.setText(formatDoubleList(TreeStructureWorldDocument.getDoubleArray(entry, "terrainYKeyPositions")));
                    lfYKeyThreshField.setText(formatDoubleList(TreeStructureWorldDocument.getDoubleArray(entry, "terrainYKeyThresholds")));
                }
                case GEOLOGIC_PROVINCES -> {
                    gpRootCodeField.setText(terrainDoc.getRootCode());
                    gpCodeField.setText(terrainDoc.getEntryCode());
                    String hex = terrainDoc.getEntryHexColor();
                    gpColorField.setText(hex);
                    updateSwatch(gpColorSwatch, hex);
                    setSpinnerDoubleClamped(gpWeightSpinner, terrainDoc.getEntryWeight());
                    gpSedMaxField.setText(formatNullableInt(terrainDoc.getProvinceRockStrataMaxThickness("Sedimentary")));
                    gpMetMaxField.setText(formatNullableInt(terrainDoc.getProvinceRockStrataMaxThickness("Metamorphic")));
                    gpIgnMaxField.setText(formatNullableInt(terrainDoc.getProvinceRockStrataMaxThickness("Igneous")));
                    gpVolMaxField.setText(formatNullableInt(terrainDoc.getProvinceRockStrataMaxThickness("Volcanic")));
                }
                case ROCK_STRATA -> {
                    rsRootCodeField.setText(terrainDoc.getRootCode());
                    rsBlockCodeField.setText(terrainDoc.getStratumBlockCode());
                    rsGenDirCombo.setSelectedItem(terrainDoc.getStratumGenDir());
                    rsRockGroupCombo.setSelectedItem(terrainDoc.getStratumRockGroup());
                    JsonObject entry = terrainDoc.getActiveEntry();
                    rsAmplitudesField.setText(formatDoubleList(TreeStructureWorldDocument.getDoubleArray(entry, "amplitudes")));
                    rsThresholdsField.setText(formatDoubleList(TreeStructureWorldDocument.getDoubleArray(entry, "thresholds")));
                    rsFrequenciesField.setText(formatDoubleList(TreeStructureWorldDocument.getDoubleArray(entry, "frequencies")));
                }
                case BLOCK_LAYERS -> {
                    setSpinnerDoubleClamped(blTransitionSpinner, terrainDoc.getBlockLayerTransitionSize());
                    blSnowBlockField.setText(terrainDoc.getSnowLayerBlockCode());
                    blBeachBlockField.setText(terrainDoc.getBeachLayerBlockCode());
                    blNameField.setText(terrainDoc.getEntryName());
                    blIdField.setText(terrainDoc.getBlockLayerId());
                    blBlockCodeField.setText(terrainDoc.getBlockLayerBlockCode());
                    blMinTempField.setText(formatNullableNum(terrainDoc.getEntryMinTemp()));
                    blMaxTempField.setText(formatNullableNum(terrainDoc.getEntryMaxTemp()));
                    blMinRainField.setText(formatNullableNum(terrainDoc.getEntryMinRain()));
                    blMaxRainField.setText(formatNullableNum(terrainDoc.getEntryMaxRain()));
                    blMinFertField.setText(formatNullableNum(terrainDoc.getEntryMinFertility()));
                    blMaxFertField.setText(formatNullableNum(terrainDoc.getEntryMaxFertility()));
                    blMinYField.setText(formatNullableNum(terrainDoc.getEntryMinY()));
                    blMaxYField.setText(formatNullableNum(terrainDoc.getEntryMaxY()));
                    var subArr = TreeStructureWorldDocument.getArrayCI(terrainDoc.getActiveEntry(), "blockCodeByMin");
                    int ruleCount = subArr != null ? subArr.size() : 0;
                    blSubRulesInfoLabel.setText(ruleCount > 0
                            ? I18n.pick("Условных подправил: ", "Conditional sub-rules: ") + ruleCount
                            : I18n.pick("нет (используется blockCode)", "none (uses blockCode)"));
                }
                case GLOBAL -> {
                    for (Map.Entry<String, JTextField> e : globalStringFields.entrySet()) {
                        e.getValue().setText(terrainDoc.getGlobalString(e.getKey()));
                    }
                    setSpinnerDoubleClamped(globalWaterRapidsChanceSpinner, terrainDoc.getGlobalDouble("waterRapidsChance", 0.025));
                    setSpinnerDoubleClamped(globalNeutralSpawnSpinner, terrainDoc.getGlobalDouble("neutralCreatureSpawnMultiplier", 1.0));
                }
                case TREEGEN_PROPERTIES -> {
                    tgpTreesPerChunk.load(terrainDoc.getTreesPerChunk());
                    tgpShrubsPerChunk.load(terrainDoc.getShrubsPerChunk());
                    tgpVinesGenField.setText(terrainDoc.getGlobalString("vinesBlockGenerator"));
                    tgpVinesEndField.setText(terrainDoc.getGlobalString("vinesBlockCodeEnd"));
                    setSpinnerDoubleClamped(tgpVinesMinRainSpinner, terrainDoc.getGlobalDouble("vinesMinRain", 0.5));
                    setSpinnerDoubleClamped(tgpVinesMinTempSpinner, terrainDoc.getGlobalDouble("vinesMinTemp", 15.0));

                    JsonObject entry = terrainDoc.getActiveEntry();
                    tgpGeneratorField.setText(terrainDoc.getTreeGenPropGenerator());
                    setSpinnerDoubleClamped(tgpWeightSpinner, terrainDoc.getTreeGenPropWeight());
                    tgpMinTempField.setText(formatNullableNum(TreeStructureWorldDocument.getDoubleNullableCI(entry, "MinTemp")));
                    tgpMaxTempField.setText(formatNullableNum(TreeStructureWorldDocument.getDoubleNullableCI(entry, "MaxTemp")));
                    tgpMinRainField.setText(formatNullableNum(TreeStructureWorldDocument.getDoubleNullableCI(entry, "MinRain")));
                    tgpMaxRainField.setText(formatNullableNum(TreeStructureWorldDocument.getDoubleNullableCI(entry, "MaxRain")));
                    tgpMinFertField.setText(formatNullableNum(TreeStructureWorldDocument.getDoubleNullableCI(entry, "MinFert")));
                    tgpMaxFertField.setText(formatNullableNum(TreeStructureWorldDocument.getDoubleNullableCI(entry, "MaxFert")));
                    tgpMinForestField.setText(formatNullableNum(TreeStructureWorldDocument.getDoubleNullableCI(entry, "MinForest")));
                    tgpMaxForestField.setText(formatNullableNum(TreeStructureWorldDocument.getDoubleNullableCI(entry, "MaxForest")));
                    tgpMinHeightField.setText(formatNullableNum(TreeStructureWorldDocument.getDoubleNullableCI(entry, "MinHeight")));
                    tgpMaxHeightField.setText(formatNullableNum(TreeStructureWorldDocument.getDoubleNullableCI(entry, "MaxHeight")));
                    tgpMinSizeField.setText(formatNullableNum(TreeStructureWorldDocument.getDoubleNullableCI(entry, "MinSize")));
                    tgpMaxSizeField.setText(formatNullableNum(TreeStructureWorldDocument.getDoubleNullableCI(entry, "MaxSize")));
                    tgpSuitBonusField.setText(formatNullableNum(TreeStructureWorldDocument.getDoubleNullableCI(entry, "SuitabilitySizeBonus")));
                }
                default -> {
                }
            }

            terrainJsonPane.setJson(terrainDoc.toPrettyJson());
        } finally {
            loadingTerrain = false;
        }
    }

    private void syncTerrainFromUi() {
        if (loadingTerrain) return;
        Kind k = terrainDoc.getKind();
        switch (k) {
            case LANDFORMS -> {
                terrainDoc.setRootCode(lfRootCodeField.getText().trim());
                terrainDoc.setEntryCode(lfCodeField.getText().trim());
                String hex = lfColorField.getText().trim();
                terrainDoc.setEntryHexColor(hex);
                updateSwatch(lfColorSwatch, hex);
                terrainDoc.setEntryWeight(((Number) lfWeightSpinner.getValue()).doubleValue());
                terrainDoc.setLandformUseClimateMap(lfUseClimateCheck.isSelected());
                terrainDoc.setEntryMinTemp(parseNullableDouble(lfMinTempField.getText()));
                terrainDoc.setEntryMinRain(parseNullableDouble(lfMinRainField.getText()));
                JsonObject entry = terrainDoc.getActiveEntry();
                TreeStructureWorldDocument.setDoubleArray(entry, "terrainOctaves", parseDoubleList(lfOctavesField.getText()));
                TreeStructureWorldDocument.setDoubleArray(entry, "terrainOctaveThresholds", parseDoubleList(lfOctaveThresholdsField.getText()));
                TreeStructureWorldDocument.setDoubleArray(entry, "terrainYKeyPositions", parseDoubleList(lfYKeyPosField.getText()));
                TreeStructureWorldDocument.setDoubleArray(entry, "terrainYKeyThresholds", parseDoubleList(lfYKeyThreshField.getText()));
            }
            case GEOLOGIC_PROVINCES -> {
                terrainDoc.setRootCode(gpRootCodeField.getText().trim());
                terrainDoc.setEntryCode(gpCodeField.getText().trim());
                String hex = gpColorField.getText().trim();
                terrainDoc.setEntryHexColor(hex);
                updateSwatch(gpColorSwatch, hex);
                terrainDoc.setEntryWeight(((Number) gpWeightSpinner.getValue()).doubleValue());
                terrainDoc.setProvinceRockStrataMaxThickness("Sedimentary", parseNullableInt(gpSedMaxField.getText()));
                terrainDoc.setProvinceRockStrataMaxThickness("Metamorphic", parseNullableInt(gpMetMaxField.getText()));
                terrainDoc.setProvinceRockStrataMaxThickness("Igneous", parseNullableInt(gpIgnMaxField.getText()));
                terrainDoc.setProvinceRockStrataMaxThickness("Volcanic", parseNullableInt(gpVolMaxField.getText()));
            }
            case ROCK_STRATA -> {
                terrainDoc.setRootCode(rsRootCodeField.getText().trim());
                terrainDoc.setStratumBlockCode(rsBlockCodeField.getText().trim());
                terrainDoc.setStratumGenDir(comboText(rsGenDirCombo, "TopDown"));
                terrainDoc.setStratumRockGroup(comboText(rsRockGroupCombo, "Sedimentary"));
                JsonObject entry = terrainDoc.getActiveEntry();
                TreeStructureWorldDocument.setDoubleArray(entry, "amplitudes", parseDoubleList(rsAmplitudesField.getText()));
                TreeStructureWorldDocument.setDoubleArray(entry, "thresholds", parseDoubleList(rsThresholdsField.getText()));
                TreeStructureWorldDocument.setDoubleArray(entry, "frequencies", parseDoubleList(rsFrequenciesField.getText()));
            }
            case BLOCK_LAYERS -> {
                terrainDoc.setBlockLayerTransitionSize(((Number) blTransitionSpinner.getValue()).doubleValue());
                terrainDoc.setSnowLayerBlockCode(blSnowBlockField.getText().trim());
                terrainDoc.setBeachLayerBlockCode(blBeachBlockField.getText().trim());
                terrainDoc.setEntryName(blNameField.getText().trim());
                terrainDoc.setBlockLayerId(blIdField.getText().trim());
                terrainDoc.setBlockLayerBlockCode(blBlockCodeField.getText().trim());
                terrainDoc.setEntryMinTemp(parseNullableDouble(blMinTempField.getText()));
                terrainDoc.setEntryMaxTemp(parseNullableDouble(blMaxTempField.getText()));
                terrainDoc.setEntryMinRain(parseNullableDouble(blMinRainField.getText()));
                terrainDoc.setEntryMaxRain(parseNullableDouble(blMaxRainField.getText()));
                terrainDoc.setEntryMinFertility(parseNullableDouble(blMinFertField.getText()));
                terrainDoc.setEntryMaxFertility(parseNullableDouble(blMaxFertField.getText()));
                terrainDoc.setEntryMinY(parseNullableDouble(blMinYField.getText()));
                terrainDoc.setEntryMaxY(parseNullableDouble(blMaxYField.getText()));
            }
            case GLOBAL -> {
                for (Map.Entry<String, JTextField> e : globalStringFields.entrySet()) {
                    terrainDoc.setGlobalString(e.getKey(), e.getValue().getText().trim());
                }
                terrainDoc.setGlobalDouble("waterRapidsChance", ((Number) globalWaterRapidsChanceSpinner.getValue()).doubleValue());
                terrainDoc.setGlobalDouble("neutralCreatureSpawnMultiplier", ((Number) globalNeutralSpawnSpinner.getValue()).doubleValue());
            }
            case TREEGEN_PROPERTIES -> {
                terrainDoc.setTreesPerChunk(tgpTreesPerChunk.getDist(), tgpTreesPerChunk.getAvg(), tgpTreesPerChunk.getVar());
                terrainDoc.setShrubsPerChunk(tgpShrubsPerChunk.getDist(), tgpShrubsPerChunk.getAvg(), tgpShrubsPerChunk.getVar());
                terrainDoc.setGlobalString("vinesBlockGenerator", tgpVinesGenField.getText().trim());
                terrainDoc.setGlobalString("vinesBlockCodeEnd", tgpVinesEndField.getText().trim());
                terrainDoc.setGlobalDouble("vinesMinRain", ((Number) tgpVinesMinRainSpinner.getValue()).doubleValue());
                terrainDoc.setGlobalDouble("vinesMinTemp", ((Number) tgpVinesMinTempSpinner.getValue()).doubleValue());

                JsonObject entry = terrainDoc.getActiveEntry();
                terrainDoc.setTreeGenPropGenerator(tgpGeneratorField.getText().trim());
                terrainDoc.setTreeGenPropWeight(((Number) tgpWeightSpinner.getValue()).doubleValue());
                TreeStructureWorldDocument.setOrRemoveDoubleCI(entry, "MinTemp", parseNullableDouble(tgpMinTempField.getText()));
                TreeStructureWorldDocument.setOrRemoveDoubleCI(entry, "MaxTemp", parseNullableDouble(tgpMaxTempField.getText()));
                TreeStructureWorldDocument.setOrRemoveDoubleCI(entry, "MinRain", parseNullableDouble(tgpMinRainField.getText()));
                TreeStructureWorldDocument.setOrRemoveDoubleCI(entry, "MaxRain", parseNullableDouble(tgpMaxRainField.getText()));
                TreeStructureWorldDocument.setOrRemoveDoubleCI(entry, "MinFert", parseNullableDouble(tgpMinFertField.getText()));
                TreeStructureWorldDocument.setOrRemoveDoubleCI(entry, "MaxFert", parseNullableDouble(tgpMaxFertField.getText()));
                TreeStructureWorldDocument.setOrRemoveDoubleCI(entry, "MinForest", parseNullableDouble(tgpMinForestField.getText()));
                TreeStructureWorldDocument.setOrRemoveDoubleCI(entry, "MaxForest", parseNullableDouble(tgpMaxForestField.getText()));
                TreeStructureWorldDocument.setOrRemoveDoubleCI(entry, "MinHeight", parseNullableDouble(tgpMinHeightField.getText()));
                TreeStructureWorldDocument.setOrRemoveDoubleCI(entry, "MaxHeight", parseNullableDouble(tgpMaxHeightField.getText()));
                TreeStructureWorldDocument.setOrRemoveDoubleCI(entry, "MinSize", parseNullableDouble(tgpMinSizeField.getText()));
                TreeStructureWorldDocument.setOrRemoveDoubleCI(entry, "MaxSize", parseNullableDouble(tgpMaxSizeField.getText()));
                TreeStructureWorldDocument.setOrRemoveDoubleCI(entry, "SuitabilitySizeBonus", parseNullableDouble(tgpSuitBonusField.getText()));
            }
            default -> {
            }
        }

        if (terrainDoc.getEntryArrayKey() != null) {
            loadingTerrain = true;
            try {
                refreshEntryCombo(terrainEntryCombo, terrainDoc);
            } finally {
                loadingTerrain = false;
            }
        }
        terrainJsonPane.setJson(terrainDoc.toPrettyJson());
    }

    private void applyTerrainJson() {
        try {
            terrainDoc.replaceFromJson(terrainJsonPane.getText());
            populateTerrainUi();
        } catch (Exception ex) {
            showError(I18n.pick("Ошибка разбора Terrain JSON: ", "Invalid Terrain JSON: ") + ex.getMessage());
        }
    }

    private void saveTerrain() {
        ModWorkspace ws = getWorkspace();
        if (ws == null) {
            showError(I18n.pick("Сначала откройте или создайте мод.", "Open or create a mod workspace first."));
            return;
        }
        syncTerrainFromUi();
        String raw = terrainPathField.getText().trim();
        if (raw.isEmpty()) {
            raw = defaultFileStemForKind(terrainDoc.getKind());
            terrainPathField.setText(raw);
        }
        try {
            Path target = resolveJsonTarget(getWorldgenDir(ws), raw);
            terrainDoc.save(target);
            notifyWorkspaceChanged();
            refreshFromWorkspace();
            showSaved(I18n.pick("Конфиг worldgen сохранён:\n", "Worldgen config saved:\n") + target);
        } catch (Exception ex) {
            showError(I18n.pick("Ошибка сохранения конфига: ", "Failed to save worldgen config: ") + ex.getMessage());
        }
    }

    // =========================================================================
    // Helper Components: 2D Schematic Slice Viewer, NatFloatControls, LiveJsonPane
    // =========================================================================

    private static final class SchematicSliceCanvas extends JPanel {
        private int[][] slice = new int[0][0];
        private Map<Integer, String> blockCodes = Map.of();
        private int currentY = 0;

        SchematicSliceCanvas() {
            setBackground(VsTheme.BG_INPUT);
            setBorder(BorderFactory.createLineBorder(VsTheme.BORDER));
            ToolTipManager.sharedInstance().registerComponent(this);
        }

        void setSlice(int[][] slice, Map<Integer, String> blockCodes, int y) {
            this.slice = slice != null ? slice : new int[0][0];
            this.blockCodes = blockCodes != null ? blockCodes : Map.of();
            this.currentY = y;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                int sx = slice.length;
                int sz = sx > 0 ? slice[0].length : 0;
                if (sx == 0 || sz == 0) {
                    g2.setColor(VsTheme.TEXT_MUTED);
                    g2.drawString(I18n.pick("Нет данных среза", "No slice data"), 12, 24);
                    return;
                }
                int pad = 10;
                int availW = Math.max(1, getWidth() - pad * 2);
                int availH = Math.max(1, getHeight() - pad * 2);
                int cell = Math.max(2, Math.min(availW / sx, availH / sz));
                int gridW = cell * sx;
                int gridH = cell * sz;
                int ox = (getWidth() - gridW) / 2;
                int oy = (getHeight() - gridH) / 2;

                g2.setColor(VsTheme.BG_WINDOW);
                g2.fillRect(ox, oy, gridW, gridH);

                for (int x = 0; x < sx; x++) {
                    for (int z = 0; z < sz; z++) {
                        int id = slice[x][z];
                        if (id >= 0) {
                            g2.setColor(colorForBlock(id, blockCodes.getOrDefault(id, "")));
                            g2.fillRect(ox + x * cell, oy + z * cell, cell, cell);
                        }
                        if (cell >= 6) {
                            g2.setColor(new Color(0x36, 0x2F, 0x28, 130));
                            g2.drawRect(ox + x * cell, oy + z * cell, cell, cell);
                        }
                    }
                }
                g2.setColor(VsTheme.BORDER);
                g2.drawRect(ox, oy, gridW, gridH);
            } finally {
                g2.dispose();
            }
        }

        @Override
        public String getToolTipText(MouseEvent event) {
            int sx = slice.length;
            int sz = sx > 0 ? slice[0].length : 0;
            if (sx == 0 || sz == 0) return null;
            int pad = 10;
            int availW = Math.max(1, getWidth() - pad * 2);
            int availH = Math.max(1, getHeight() - pad * 2);
            int cell = Math.max(2, Math.min(availW / sx, availH / sz));
            int ox = (getWidth() - cell * sx) / 2;
            int oy = (getHeight() - cell * sz) / 2;
            int x = (event.getX() - ox) / cell;
            int z = (event.getY() - oy) / cell;
            if (x < 0 || x >= sx || z < 0 || z >= sz) return null;
            int id = slice[x][z];
            if (id < 0) {
                return "(" + x + ", " + currentY + ", " + z + ") — air";
            }
            String code = blockCodes.getOrDefault(id, "#" + id);
            return "(" + x + ", " + currentY + ", " + z + ") — [" + id + "] " + code;
        }

        private static Color colorForBlock(int id, String code) {
            String low = code.toLowerCase(Locale.ROOT);
            if (low.contains("meta-")) return new Color(0x4A, 0x45, 0x40);
            if (low.contains("water")) return new Color(0x3B, 0x7A, 0xB8);
            if (low.contains("lava")) return new Color(0xD9, 0x55, 0x25);
            if (low.contains("soil") || low.contains("dirt")) return new Color(0x6E, 0x4E, 0x32);
            if (low.contains("plank") || low.contains("wood") || low.contains("log")) return new Color(0x9C, 0x6F, 0x40);
            if (low.contains("leaves") || low.contains("grass")) return new Color(0x52, 0x82, 0x3C);
            if (low.contains("cobble") || low.contains("stone") || low.contains("rock")) return new Color(0x88, 0x84, 0x7E);
            float hue = ((Math.abs(id * 2654435761L) % 360) / 360.0f);
            return Color.getHSBColor(hue, 0.45f, 0.72f);
        }
    }

    private static final class NatFloatControls {
        final JComboBox<String> distCombo = new JComboBox<>(NATFLOAT_DISTS);
        final JSpinner avgSpinner;
        final JSpinner varSpinner;

        NatFloatControls(double initAvg, double initVar, double min, double max, double step) {
            distCombo.setEditable(true);
            avgSpinner = createDoubleSpinner(initAvg, min, max, step);
            varSpinner = createDoubleSpinner(initVar, 0.0, Math.max(1.0, max), step);
        }

        void load(NatFloatSpec spec) {
            distCombo.setSelectedItem(spec.dist() != null ? spec.dist() : "");
            setSpinnerDoubleClamped(avgSpinner, spec.avg());
            setSpinnerDoubleClamped(varSpinner, spec.var());
        }

        String getDist() {
            return comboText(distCombo, "");
        }

        double getAvg() {
            return ((Number) avgSpinner.getValue()).doubleValue();
        }

        double getVar() {
            return ((Number) varSpinner.getValue()).doubleValue();
        }

        void saveTo(JsonObject parent, String key) {
            TreeStructureWorldDocument.setNatFloat(parent, key, getDist(), getAvg(), getVar());
        }

        void onChange(Runnable r) {
            distCombo.addActionListener(e -> r.run());
            attachEditableComboListener(distCombo, r);
            avgSpinner.addChangeListener(e -> r.run());
            varSpinner.addChangeListener(e -> r.run());
        }
    }

    /**
     * Reusable Live JSON panel with automatic truncation guard for large files (&gt;200 KB)
     * so huge schematics or vanilla structure files never freeze Swing EDT.
     */
    private static final class LiveJsonPane extends JPanel {
        private final JTextArea textArea = createJsonArea(18, 36);
        private final JLabel largeWarningLabel = new JLabel();
        private final JButton showFullBtn = new JButton(I18n.pick("Показать полностью", "Show Full JSON"));
        private final JButton applyBtn = new JButton(I18n.pick("Применить JSON к форме", "Apply JSON to Form"));
        private final JPanel warningBar = new JPanel(new BorderLayout(6, 0));

        private String fullJson = "";
        private boolean truncated = false;

        LiveJsonPane(String title, Runnable onApply) {
            super(new BorderLayout(4, 4));
            setBorder(BorderFactory.createTitledBorder(title));

            largeWarningLabel.setForeground(VsTheme.ACCENT_BRIGHT);
            warningBar.setBorder(BorderFactory.createEmptyBorder(2, 4, 2, 4));
            warningBar.add(largeWarningLabel, BorderLayout.CENTER);
            warningBar.add(showFullBtn, BorderLayout.EAST);
            warningBar.setVisible(false);

            add(warningBar, BorderLayout.NORTH);
            add(new JScrollPane(textArea), BorderLayout.CENTER);

            JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 2));
            footer.add(applyBtn);
            add(footer, BorderLayout.SOUTH);

            showFullBtn.addActionListener(e -> {
                truncated = false;
                textArea.setEditable(true);
                textArea.setText(fullJson);
                textArea.setCaretPosition(0);
                applyBtn.setEnabled(true);
                warningBar.setVisible(false);
            });
            applyBtn.addActionListener(e -> {
                if (!truncated && onApply != null) {
                    onApply.run();
                }
            });
        }

        void setJson(String json) {
            this.fullJson = json != null ? json : "";
            if (fullJson.length() > LARGE_JSON_THRESHOLD) {
                truncated = true;
                int kb = fullJson.length() / 1024;
                largeWarningLabel.setText(I18n.pick(
                        "Большой JSON (" + kb + " КБ) — показан фрагмент",
                        "Large JSON (" + kb + " KB) — preview truncated"
                ));
                warningBar.setVisible(true);
                textArea.setEditable(false);
                textArea.setText(fullJson.substring(0, LARGE_JSON_PREVIEW_CHARS)
                        + "\n\n// ... truncated (" + kb + " KB total) ...");
                textArea.setCaretPosition(0);
                applyBtn.setEnabled(false);
            } else {
                truncated = false;
                warningBar.setVisible(false);
                textArea.setEditable(true);
                textArea.setText(fullJson);
                textArea.setCaretPosition(0);
                applyBtn.setEnabled(true);
            }
        }

        String getText() {
            return truncated ? fullJson : textArea.getText();
        }
    }

    // =========================================================================
    // Workspace Path & UI Utility Helpers
    // =========================================================================

    private ModWorkspace getWorkspace() {
        return explicitWorkspace != null ? explicitWorkspace : workspaceSupplier.get();
    }

    private Path getWorldPropertiesDir(ModWorkspace ws) {
        return ws.getAssetsDomainDir().resolve("worldproperties");
    }

    private Path getWorldgenDir(ModWorkspace ws) {
        return ws.getAssetsDomainDir().resolve("worldgen");
    }

    private Path getTreeGenDir(ModWorkspace ws) {
        return getWorldgenDir(ws).resolve("treegen");
    }

    private Path getSchematicsDir(ModWorkspace ws) {
        return getWorldgenDir(ws).resolve("schematics");
    }

    private static List<Path> listJsonFiles(Path baseDir) {
        List<Path> out = new ArrayList<>();
        if (baseDir == null || !Files.isDirectory(baseDir)) {
            return out;
        }
        try (Stream<Path> s = Files.walk(baseDir)) {
            s.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".json"))
                    .sorted(Comparator.comparing(Path::toString))
                    .forEach(out::add);
        } catch (IOException ignored) {
        }
        return out;
    }

    private static List<Path> listTopLevelWorldgenJson(Path worldgenDir) {
        List<Path> out = new ArrayList<>();
        if (worldgenDir == null || !Files.isDirectory(worldgenDir)) {
            return out;
        }
        try (Stream<Path> s = Files.list(worldgenDir)) {
            s.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".json"))
                    .sorted(Comparator.comparing(Path::toString))
                    .forEach(out::add);
        } catch (IOException ignored) {
        }
        return out;
    }

    private static void refreshFileCombo(
            JComboBox<String> combo,
            List<Path> files,
            Path baseDir,
            Runnable startGuard,
            Runnable endGuard
    ) {
        startGuard.run();
        try {
            combo.removeAllItems();
            if (files.isEmpty()) {
                combo.addItem(I18n.pick("(нет файлов)", "(no files)"));
            } else {
                combo.addItem(I18n.pick("(выбрать файл...)", "(select file...)"));
                Path normBase = baseDir != null ? baseDir.toAbsolutePath().normalize() : null;
                for (Path p : files) {
                    Path normP = p.toAbsolutePath().normalize();
                    String label = (normBase != null && normP.startsWith(normBase))
                            ? normBase.relativize(normP).toString().replace('\\', '/')
                            : normP.getFileName().toString();
                    combo.addItem(label);
                }
            }
        } finally {
            endGuard.run();
        }
    }

    private static boolean isStructureKind(Kind k) {
        return k == Kind.STRUCTURES || k == Kind.STORY_STRUCTURES || k == Kind.VILLAGES || k == Kind.TILED_DUNGEONS;
    }

    private static boolean isTerrainKind(Kind k) {
        return k == Kind.LANDFORMS || k == Kind.GEOLOGIC_PROVINCES || k == Kind.ROCK_STRATA
                || k == Kind.BLOCK_LAYERS || k == Kind.GLOBAL || k == Kind.TREEGEN_PROPERTIES;
    }

    private static String defaultFileStemForKind(Kind k) {
        return switch (k) {
            case STRUCTURES -> "structures";
            case STORY_STRUCTURES -> "storystructures";
            case VILLAGES -> "villages";
            case TILED_DUNGEONS -> "tileddungeons";
            case LANDFORMS -> "landforms";
            case GEOLOGIC_PROVINCES -> "geologicprovinces";
            case ROCK_STRATA -> "rockstrata";
            case BLOCK_LAYERS -> "blocklayers";
            case GLOBAL -> "global";
            case TREEGEN_PROPERTIES -> "treengenproperties";
            default -> "custom";
        };
    }

    private static ListCellRenderer<Object> kindRenderer() {
        return new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                if (value instanceof Kind k) {
                    setText(switch (k) {
                        case STRUCTURES -> "structures.json";
                        case STORY_STRUCTURES -> "storystructures.json";
                        case VILLAGES -> "villages.json";
                        case TILED_DUNGEONS -> "tileddungeons.json";
                        case LANDFORMS -> "landforms.json";
                        case GEOLOGIC_PROVINCES -> "geologicprovinces.json";
                        case ROCK_STRATA -> "rockstrata.json";
                        case BLOCK_LAYERS -> "blocklayers.json";
                        case GLOBAL -> "global.json";
                        case TREEGEN_PROPERTIES -> "treengenproperties.json";
                        default -> k.name();
                    });
                }
                return this;
            }
        };
    }

    private void attachAssetAuto(JTextField field) {
        AssetAutoComplete.attach(field, false, this::notifyExternalAsset);
    }

    private void notifyExternalAsset(ModAssetCatalog.CatalogEntry entry) {
        if (onExternalAssetPicked != null && entry != null) {
            onExternalAssetPicked.accept(entry);
        }
    }

    private void notifyWorkspaceChanged() {
        if (onWorkspaceChanged != null) {
            onWorkspaceChanged.run();
        }
    }

    private String extractRelativeStem(Path file, java.util.function.Function<ModWorkspace, Path> dirFn) {
        ModWorkspace ws = getWorkspace();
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
        if (rel.toLowerCase(Locale.ROOT).endsWith(".json")) {
            rel = rel.substring(0, rel.length() - 5);
        }
        return rel;
    }

    private static Path resolveJsonTarget(Path baseDir, String rawName) {
        String clean = rawName.trim().replace('\\', '/');
        while (clean.startsWith("/")) {
            clean = clean.substring(1);
        }
        if (clean.toLowerCase(Locale.ROOT).endsWith(".json")) {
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

    private static void refreshEntryCombo(JComboBox<String> combo, TreeStructureWorldDocument doc) {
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

    private static JSpinner createDoubleSpinner(double initial, double min, double max, double step) {
        double safe = Math.max(min, Math.min(max, initial));
        JSpinner s = new JSpinner(new SpinnerNumberModel(safe, min, max, step));
        s.setPreferredSize(new Dimension(88, s.getPreferredSize().height));
        return s;
    }

    private static JSpinner createIntSpinner(int initial, int min, int max, int step) {
        int safe = Math.max(min, Math.min(max, initial));
        JSpinner s = new JSpinner(new SpinnerNumberModel(safe, min, max, step));
        s.setPreferredSize(new Dimension(88, s.getPreferredSize().height));
        return s;
    }

    private static void setSpinnerDoubleClamped(JSpinner spinner, double rawValue) {
        double val = (Double.isNaN(rawValue) || Double.isInfinite(rawValue)) ? 0.0 : rawValue;
        if (spinner.getModel() instanceof SpinnerNumberModel m) {
            if (m.getMinimum() instanceof Number min) val = Math.max(min.doubleValue(), val);
            if (m.getMaximum() instanceof Number max) val = Math.min(max.doubleValue(), val);
        }
        spinner.setValue(val);
    }

    private static void setSpinnerIntClamped(JSpinner spinner, int rawValue) {
        int val = rawValue;
        if (spinner.getModel() instanceof SpinnerNumberModel m) {
            if (m.getMinimum() instanceof Number min) val = Math.max(min.intValue(), val);
            if (m.getMaximum() instanceof Number max) val = Math.min(max.intValue(), val);
        }
        spinner.setValue(val);
    }

    private static JTextArea createJsonArea(int rows, int cols) {
        JTextArea area = new JTextArea(rows, cols);
        area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        area.setTabSize(2);
        return area;
    }

    private static void attachEditableComboListener(JComboBox<String> combo, Runnable onChange) {
        Component editor = combo.getEditor().getEditorComponent();
        if (editor instanceof JTextField tf) {
            tf.getDocument().addDocumentListener(SimpleDocListener.of(onChange));
        }
    }

    private static void addDocListeners(Runnable onChange, JTextField... fields) {
        for (JTextField f : fields) {
            f.getDocument().addDocumentListener(SimpleDocListener.of(onChange));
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

    private static void addNatFloatRow(JPanel parent, GridBagConstraints g, int row, String label, NatFloatControls nf) {
        JPanel inline = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        inline.add(new JLabel("dist:"));
        inline.add(nf.distCombo);
        inline.add(new JLabel("avg:"));
        inline.add(nf.avgSpinner);
        inline.add(new JLabel("var:"));
        inline.add(nf.varSpinner);
        addFormRowSingle(parent, g, row, label, inline);
    }

    private static JPanel wrapTopAligned(JComponent content) {
        JPanel wrap = new JPanel(new BorderLayout());
        wrap.add(content, BorderLayout.NORTH);
        return wrap;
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
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private static Double parseNullableDouble(String text) {
        if (text == null || text.isBlank()) return null;
        try {
            double v = Double.parseDouble(text.trim().replace(',', '.'));
            return Double.isFinite(v) ? v : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static Integer parseNullableInt(String text) {
        if (text == null || text.isBlank()) return null;
        try {
            return Integer.parseInt(text.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static String formatNum(double v) {
        if (Math.floor(v) == v && Math.abs(v) < 1e9) {
            return String.valueOf((long) v);
        }
        return String.valueOf(VsJson.round3(v));
    }

    private static String formatNullableNum(Double v) {
        return v != null ? formatNum(v) : "";
    }

    private static String formatNullableInt(Integer v) {
        return v != null ? String.valueOf(v) : "";
    }

    private static List<String> parseCommaStrings(String text) {
        List<String> out = new ArrayList<>();
        if (text == null || text.isBlank()) return out;
        for (String part : text.split(",")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                out.add(trimmed);
            }
        }
        return out;
    }

    private static List<Double> parseDoubleList(String text) {
        List<Double> out = new ArrayList<>();
        if (text == null || text.isBlank()) return out;
        for (String part : text.split("[,\\s]+")) {
            Double v = parseNullableDouble(part);
            if (v != null) {
                out.add(v);
            }
        }
        return out;
    }

    private static String formatDoubleList(List<Double> values) {
        if (values == null || values.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) sb.append(", ");
            sb.append(formatNum(values.get(i)));
        }
        return sb.toString();
    }

    private static void updateSwatch(JPanel swatch, String hex) {
        try {
            if (hex != null && hex.startsWith("#") && hex.length() == 7) {
                swatch.setBackground(Color.decode(hex));
                return;
            }
        } catch (NumberFormatException ignored) {
        }
        swatch.setBackground(VsTheme.BG_INPUT);
    }

    private void showSaved(String message) {
        JOptionPane.showMessageDialog(this, message, I18n.pick("Сохранено", "Saved"), JOptionPane.INFORMATION_MESSAGE);
    }

    private void showError(String message) {
        JOptionPane.showMessageDialog(this, message, I18n.pick("Ошибка", "Error"), JOptionPane.ERROR_MESSAGE);
    }
}
