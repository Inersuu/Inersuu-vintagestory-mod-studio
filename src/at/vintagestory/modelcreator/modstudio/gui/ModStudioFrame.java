package at.vintagestory.modelcreator.modstudio.gui;

import at.vintagestory.modelcreator.ModelCreator;
import at.vintagestory.modelcreator.modstudio.I18n;
import at.vintagestory.modelcreator.modstudio.ModStudioContext;
import at.vintagestory.modelcreator.modstudio.catalog.ModAssetCatalog;
import at.vintagestory.modelcreator.modstudio.items.ItemDocument;
import at.vintagestory.modelcreator.modstudio.items.ModValidator;
import at.vintagestory.modelcreator.modstudio.items.VariantMatrixHelper;
import at.vintagestory.modelcreator.modstudio.json.VsJson;
import at.vintagestory.modelcreator.modstudio.project.ModExporter;
import at.vintagestory.modelcreator.modstudio.project.ModWorkspace;
import at.vintagestory.modelcreator.modstudio.recipes.VoxelRecipeDocument;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import javax.swing.*;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import java.awt.*;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Embedded Vintage Story Mod Studio workspace panel hosted inside the single ModelCreator window.
 * Switches cleanly with the 3D Model Creator tab, includes a responsive right-side 3D preview dock,
 * full custom item authoring, crafting grid recipes, RU/EN localization, validation, and ZIP/Mods export.
 */
public class ModStudioFrame extends JPanel {

    private static ModStudioFrame instance;

    static final Color TAB_HIGHLIGHT_COLOR = new Color(0x98, 0xC9, 0x7A);
    static final Color TAB_DIM_COLOR = new Color(0x7A, 0x70, 0x64);

    private static final Set<String> COMBAT_TOOL_CLASSES = Set.of(
            "itemaxe", "itempickaxe", "itemshovel", "itemknife", "itemhoe", "itemscythe",
            "itemhammer", "itemchisel", "itemsword", "itemspear", "itembow", "itemsling"
    );
    private static final Set<String> SURVIVAL_CLASSES = Set.of(
            "itemfood", "itempotion", "itempoultice", "itemliquidcontainer", "itemore",
            "itemingot", "itemnugget", "itemfirestarter", "itemdrygrass"
    );
    private static final Set<String> COMBAT_ROOT_KEYS = Set.of(
            "tool", "tooltier", "attackpower", "attackrange", "miningspeed"
    );
    private static final Set<String> SURVIVAL_ROOT_KEYS = Set.of(
            "nutritionprops", "transitionableprops", "combustibleprops", "grindingprops", "crushingprops"
    );
    private static final Set<String> WEARABLE_ATTR_KEYS = Set.of(
            "clothescategory", "protectionmodifiers", "warmth", "attachabletoentity"
    );

    private record AssetNode(String label, Path path, String kind) {
        @Override
        public String toString() {
            return label;
        }
    }

    private record TabSlot(int sectionIndex, JTabbedPane sectionPane, Component component, String title) {}

    private ItemDocument currentItem = new ItemDocument();
    private boolean syncingJson = false;
    private boolean itemDirty = false;

    private final JLabel workspaceBadge = new JLabel(I18n.pick("Мод не открыт", "No mod opened"));
    private final JLabel statusBar = new JLabel(" ");

    private JButton newModBtn;
    private JButton newItemBtn;
    private JButton vanillaBtn;
    private JButton previewToggleBtn;
    private JButton deployBtn;
    private JButton quickJumpBtn;
    private JButton deleteSelectedBtn;
    private JPanel sectionBar;
    private JPanel leftBrowserPanel;
    private JSplitPane outerSplit;
    private Item3DPreviewPanel preview3DPanel;
    private boolean previewDockOpen = false;

    private final DefaultMutableTreeNode treeRoot = new DefaultMutableTreeNode("Mod Workspace");
    private final DefaultTreeModel treeModel = new DefaultTreeModel(treeRoot);
    private final JTree workspaceTree = new JTree(treeModel);

    private final CardLayout sectionCardLayout = new CardLayout();
    private final JPanel sectionCards = new JPanel(sectionCardLayout);
    private final List<JToggleButton> sectionButtons = new ArrayList<>();
    private final List<JTabbedPane> sectionPanes = new ArrayList<>();
    private final List<TabSlot> allTabs = new ArrayList<>();
    private int activeSectionIndex = 0;

    private final ItemGeneralTab generalTab;
    private final ItemVisualsTab visualsTab;
    private final ItemTransformsTab transformsTab;
    private final ItemCombatTab combatTab;
    private final ItemSurvivalTab survivalTab;
    private final ItemBehaviorsTab behaviorsTab;
    private final ItemLangTab langTab;
    private final GridRecipeTab recipeTab;
    private final VoxelRecipeTab voxelRecipeTab;
    private final ModInfoTab modInfoTab;
    private final ProblemsTab problemsTab;
    private final BlockEditorTab blockEditorTab;
    private final SpecialRecipesTab specialRecipesTab;
    private final PatchEditorTab patchEditorTab;
    private final TextureStudioTab textureStudioTab;
    private final EntitiesWorldgenTab entitiesWorldgenTab;
    private final CSharpStudioTab csharpStudioTab;
    private final WearableVariantTab wearableVariantTab;
    private final AdvancedWorldgenTab advancedWorldgenTab;
    private final WeatherClimateTab weatherClimateTab;
    private final ShapeStudioTab shapeStudioTab;
    private final MediaShadersTab mediaShadersTab;
    private final NarrativeTradeTab narrativeTradeTab;
    private final GameConfigsTab gameConfigsTab;
    private final GlobalLangTab globalLangTab;
    private final TutorialOverlayPanel tutorialPanel;

    private final JTextArea liveJsonArea = new JTextArea();

    public static ModStudioFrame getOrCreatePanel() {
        if (instance == null) {
            instance = new ModStudioFrame();
        }
        return instance;
    }

    public static void showStudio() {
        SwingUtilities.invokeLater(() -> {
            ModStudioFrame panel = getOrCreatePanel();
            ModStudioContext.restoreLastWorkspaceIfPresent();
            ModAssetCatalog.getInstance().ensureLoadedAsync();
            panel.refreshWorkspaceTree();
            if (ModelCreator.Instance != null) {
                ModelCreator.Instance.switchToModStudio();
            }
        });
    }

    public static void openNewModWizard() {
        showStudio();
        SwingUtilities.invokeLater(() -> {
            if (instance != null) instance.onNewMod();
        });
    }

    public static void openExistingModChooser() {
        showStudio();
        SwingUtilities.invokeLater(() -> {
            if (instance != null) instance.onOpenMod();
        });
    }

    public static void exportActiveModZip(Component parent) {
        ModStudioContext.restoreLastWorkspaceIfPresent();
        ModWorkspace ws = ModStudioContext.getActiveWorkspace();
        if (ws == null) {
            JOptionPane.showMessageDialog(parent, I18n.pick("Сначала откройте или создайте мод в Mod Studio.", "Open or create a mod in Mod Studio first."));
            return;
        }
        JFileChooser fc = new JFileChooser(ws.getRootDir().getParent() != null ? ws.getRootDir().getParent().toFile() : new File("."));
        fc.setSelectedFile(new File(ws.getModId() + "_" + ws.getModInfo().getVersion() + ".zip"));
        if (fc.showSaveDialog(parent) != JFileChooser.APPROVE_OPTION) return;
        Path out = fc.getSelectedFile().toPath();
        if (!out.toString().toLowerCase().endsWith(".zip")) {
            out = Path.of(out + ".zip");
        }
        try {
            new ModExporter().exportZip(ws, out);
            JOptionPane.showMessageDialog(parent, I18n.pick("Мод упакован в ZIP:\n", "Mod exported to ZIP:\n") + out);
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(parent, "Export failed: " + ex.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    public static void deployActiveModToGame(Component parent) {
        ModStudioContext.restoreLastWorkspaceIfPresent();
        ModWorkspace ws = ModStudioContext.getActiveWorkspace();
        if (ws == null) {
            JOptionPane.showMessageDialog(parent, I18n.pick("Сначала откройте или создайте мод в Mod Studio.", "Open or create a mod in Mod Studio first."));
            return;
        }
        Path modsDir = ModWorkspace.defaultModsFolder();
        int confirm = JOptionPane.showConfirmDialog(
                parent,
                I18n.pick("Скопировать мод в папку для теста?\n", "Deploy mod folder for testing?\n") + modsDir.resolve(ws.getModId() + "_dev"),
                I18n.t("btn.deploy"),
                JOptionPane.YES_NO_OPTION
        );
        if (confirm != JOptionPane.YES_OPTION) return;
        try {
            Path deployed = new ModExporter().deployToModsFolder(ws, modsDir);
            JOptionPane.showMessageDialog(parent, I18n.pick("Готово! Мод развёрнут в:\n", "Done! Deployed to:\n") + deployed);
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(parent, "Deploy failed: " + ex.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    private ModStudioFrame() {
        super(new BorderLayout(6, 6));
        setBackground(VsTheme.BG_WINDOW);

        Runnable onFormEdited = this::onItemFormChanged;

        generalTab = new ItemGeneralTab(onFormEdited);
        visualsTab = new ItemVisualsTab(ModStudioContext::getActiveWorkspace, onFormEdited);
        transformsTab = new ItemTransformsTab(onFormEdited);
        transformsTab.setOnRequestLoad3DModel(() -> {
            loadItemShapeInto3D(currentItem, false);
            if (preview3DPanel != null) preview3DPanel.refreshPreview();
        });
        transformsTab.setOnPreviewToggled(this::setRightPreviewVisible);
        transformsTab.setOnTransformVisualChanged(() -> {
            if (preview3DPanel != null && previewDockOpen) preview3DPanel.refreshPreview();
        });
        combatTab = new ItemCombatTab(onFormEdited);
        survivalTab = new ItemSurvivalTab(onFormEdited);
        survivalTab.setOnExternalAssetPicked(this::handleExternalAssetPicked);
        behaviorsTab = new ItemBehaviorsTab(onFormEdited);
        langTab = new ItemLangTab(ModStudioContext::getActiveWorkspace);
        recipeTab = new GridRecipeTab(ModStudioContext::getActiveWorkspace, () -> currentItem, this::refreshWorkspaceTree);
        recipeTab.setOnExternalAssetPicked(this::handleExternalAssetPicked);
        voxelRecipeTab = new VoxelRecipeTab(ModStudioContext::getActiveWorkspace, () -> currentItem, this::refreshWorkspaceTree);
        voxelRecipeTab.setOnExternalAssetPicked(this::handleExternalAssetPicked);
        modInfoTab = new ModInfoTab(ModStudioContext::getActiveWorkspace, this::refreshWorkspaceTree);
        problemsTab = new ProblemsTab(this::runValidation);
        preview3DPanel = new Item3DPreviewPanel(() -> transformsTab.disablePreview());

        blockEditorTab = new BlockEditorTab(ModStudioContext::getActiveWorkspace, this::refreshWorkspaceTree);
        blockEditorTab.setOnExternalAssetPicked(this::handleExternalAssetPicked);
        specialRecipesTab = new SpecialRecipesTab(ModStudioContext::getActiveWorkspace, this::refreshWorkspaceTree);
        specialRecipesTab.setOnExternalAssetPicked(this::handleExternalAssetPicked);
        patchEditorTab = new PatchEditorTab(ModStudioContext::getActiveWorkspace, this::refreshWorkspaceTree);
        patchEditorTab.setOnExternalAssetPicked(this::handleExternalAssetPicked);
        textureStudioTab = new TextureStudioTab(ModStudioContext::getActiveWorkspace, () -> {
            if (preview3DPanel != null) {
                preview3DPanel.clearTextureCache();
                preview3DPanel.refreshPreview();
            }
            refreshWorkspaceTree();
        });
        entitiesWorldgenTab = new EntitiesWorldgenTab(ModStudioContext::getActiveWorkspace, this::refreshWorkspaceTree);
        entitiesWorldgenTab.setOnExternalAssetPicked(this::handleExternalAssetPicked);
        csharpStudioTab = new CSharpStudioTab(ModStudioContext::getActiveWorkspace, this::refreshWorkspaceTree);

        wearableVariantTab = new WearableVariantTab(onFormEdited);
        advancedWorldgenTab = new AdvancedWorldgenTab(ModStudioContext::getActiveWorkspace, this::refreshWorkspaceTree);
        advancedWorldgenTab.setOnExternalAssetPicked(this::handleExternalAssetPicked);
        weatherClimateTab = new WeatherClimateTab(ModStudioContext::getActiveWorkspace, this::refreshWorkspaceTree);
        weatherClimateTab.setOnExternalAssetPicked(this::handleExternalAssetPicked);
        shapeStudioTab = new ShapeStudioTab(ModStudioContext::getActiveWorkspace, this::refreshWorkspaceTree);
        shapeStudioTab.setOnOpenIn3D(path -> {
            if (path != null && ModelCreator.Instance != null) {
                ModelCreator.Instance.LoadFile(path.toString());
                ModelCreator.Instance.switchToModelCreator();
                statusBar.setText(I18n.pick("Модель загружена в 3D-редактор: ", "Loaded into 3D viewport: ") + path.getFileName());
            }
        });
        mediaShadersTab = new MediaShadersTab(ModStudioContext::getActiveWorkspace, this::refreshWorkspaceTree);
        narrativeTradeTab = new NarrativeTradeTab(ModStudioContext::getActiveWorkspace, this::refreshWorkspaceTree);
        narrativeTradeTab.setOnExternalAssetPicked(this::handleExternalAssetPicked);
        gameConfigsTab = new GameConfigsTab(ModStudioContext::getActiveWorkspace, this::refreshWorkspaceTree);
        gameConfigsTab.setOnExternalAssetPicked(this::handleExternalAssetPicked);
        globalLangTab = new GlobalLangTab(ModStudioContext::getActiveWorkspace, this::refreshWorkspaceTree);

        add(buildToolbar(), BorderLayout.NORTH);
        add(buildMainSplit(), BorderLayout.CENTER);
        add(buildStatusBar(), BorderLayout.SOUTH);

        addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                updateResponsivePreviewWidth();
            }
        });

        tutorialPanel = new TutorialOverlayPanel(
                buildTutorialSteps(),
                this::selectTab,
                this::repaint
        );

        // Global Ctrl+K Quick Jump / Command Palette shortcut
        registerKeyboardAction(
                e -> openCommandPalette(),
                KeyStroke.getKeyStroke(KeyEvent.VK_K, InputEvent.CTRL_DOWN_MASK),
                WHEN_ANCESTOR_OF_FOCUSED_COMPONENT
        );

        loadItemIntoTabs(currentItem);
    }

    public TutorialOverlayPanel getTutorialOverlay() {
        return tutorialPanel;
    }

    public int getTabCount() {
        return allTabs.size();
    }

    public int getSectionCount() {
        return sectionPanes.size();
    }

    public void selectSection(int sectionIndex) {
        if (sectionIndex < 0 || sectionIndex >= sectionPanes.size()) return;
        activeSectionIndex = sectionIndex;
        sectionCardLayout.show(sectionCards, "sec_" + sectionIndex);
        updateSectionButtonStyles();
    }

    public void selectTab(int tabIndex) {
        if (tabIndex < 0 || tabIndex >= allTabs.size()) return;
        TabSlot slot = allTabs.get(tabIndex);
        selectSection(slot.sectionIndex());
        slot.sectionPane().setSelectedComponent(slot.component());
    }

    private void selectTabComponent(Component comp) {
        for (int i = 0; i < allTabs.size(); i++) {
            if (allTabs.get(i).component() == comp) {
                selectTab(i);
                return;
            }
        }
    }

    public void onDeactivated() {
        tutorialPanel.stopAndClose();
        mediaShadersTab.stopAudio();
    }

    public void onActivated() {
        ModStudioContext.restoreLastWorkspaceIfPresent();
        ModAssetCatalog.getInstance().ensureLoadedAsync();
        refreshWorkspaceTree();
        if (previewDockOpen) {
            SwingUtilities.invokeLater(this::updateResponsivePreviewWidth);
        }
    }

    public List<TutorialStep> buildTutorialSteps() {
        final String CH1_RU = "1. Старт и навигация", CH1_EN = "1. Start & Navigation";
        final String CH2_RU = "2. Редактор предмета", CH2_EN = "2. Item Editor";
        final String CH3_RU = "3. Рецепты", CH3_EN = "3. Recipes";
        final String CH4_RU = "4. Блоки, Патчи и Мир", CH4_EN = "4. Blocks, Patches & World";
        final String CH5_RU = "5. Текстуры и C#", CH5_EN = "5. Textures & C#";
        final String CH6_RU = "6. Проект и Экспорт", CH6_EN = "6. Project & Export";

        return List.of(
                // === Chapter 1: Toolbar, Navigation & Workspace ===
                new TutorialStep(-1, () -> newModBtn,
                        "Проект: Новый / Открыть мод", "Project: New / Open Mod",
                        "Начните отсюда: создайте чистую структуру мода (modinfo.json и папки assets), откройте существующую папку или обновите дерево.",
                        "Start here: create a clean mod scaffold (modinfo.json + assets), open an existing mod folder, or refresh the workspace tree.",
                        null, CH1_RU, CH1_EN),
                new TutorialStep(-1, () -> leftBrowserPanel,
                        "Файлы мода (сворачиваемое дерево)", "Mod Workspace Tree",
                        "Здесь собраны все файлы мода. Двойной клик откроет предмет, блок, текстуру или рецепт, а стрелка на разделителе позволяет свернуть панель на маленьком экране.",
                        "All mod assets live here. Double-click any item, block, texture, or recipe to edit it, or collapse this pane via the split arrow on compact screens.",
                        null, CH1_RU, CH1_EN),
                new TutorialStep(-1, () -> sectionBar,
                        "5 разделов студии и Ctrl+K", "5 Workspace Sections & Ctrl+K",
                        "Все 26 редакторов сгруппированы в 5 логичных разделов: Предмет, Рецепты, Блоки и Мир, Текстуры и C#, Проект. Нажмите Ctrl+K (или «Поиск») для мгновенного прыжка!",
                        "All 26 editors are grouped into 5 clear sections: Item, Recipes, Blocks & World, Art & Code, and Project. Press Ctrl+K (or Quick Jump) to jump anywhere instantly!",
                        null, CH1_RU, CH1_EN),
                new TutorialStep(-1, () -> newItemBtn,
                        "+ Создать (Предмет, Блок, Рецепт)", "+ Create (Item, Block, Recipe)",
                        "Быстрое меню создания: новый предмет из 7 пресетов, блок, сетка крафта или чистая PNG-текстура в один клик.",
                        "Quick creation menu: new custom item from 7 presets, block, crafting recipe, or blank PNG texture in one click.",
                        null, CH1_RU, CH1_EN),
                new TutorialStep(-1, () -> previewToggleBtn,
                        "3D-панель предпросмотра", "3D Preview Dock",
                        "Открывает или скрывает правую 3D-панель с настоящим Z-буфером и асинхронной подгрузкой текстур рядом с редакторами параметров.",
                        "Toggles the docked right-side 3D preview panel with per-pixel Z-buffer and async texture loading right next to your editors.",
                        null, CH1_RU, CH1_EN),
                new TutorialStep(-1, () -> vanillaBtn,
                        "Браузер ванильных ассетов", "Vanilla Assets Browser",
                        "Ищите любые предметы, блоки, текстуры и рецепты из самой игры Vintage Story, копируйте их в свой мод или создавайте JSON-патч в 1 клик.",
                        "Search vanilla Vintage Story assets, copy them into your mod, or generate a JSON patch in 1 click.",
                        null, CH1_RU, CH1_EN),

                // === Chapter 2: Item Editor (Tabs 0..6, 9) ===
                new TutorialStep(0, generalTab::getCodeComponent,
                        "code — Код предмета", "code — Item Code",
                        "Уникальный системный ID предмета в нижнем регистре (например, bronze_pan). По нему предмет ищут рецепты и локализация.",
                        "Unique lowercase item ID (e.g. bronze_pan), referenced by crafting recipes and translation keys.",
                        null, CH2_RU, CH2_EN),
                new TutorialStep(0, generalTab::getClassComponent,
                        "class — Класс поведения", "class — Behavior Class",
                        "Определяет логику предмета в движке Vintage Story: обычный Item, ItemFood, ItemWearable, ItemAxe, ItemLiquidContainer или ваш C#-класс.",
                        "Selects the Vintage Story C# item class: Item, ItemFood, ItemWearable, ItemAxe, ItemLiquidContainer, or your custom class.",
                        null, CH2_RU, CH2_EN),
                new TutorialStep(0, generalTab::getStackComponent,
                        "maxstacksize — Размер стака", "maxstacksize — Max Stack",
                        "Максимальное количество предметов, которое помещается в один слот инвентаря (для инструментов обычно 1, для ресурсов 32–64).",
                        "Maximum number of items per inventory slot (typically 1 for tools, 32–64 for resources).",
                        null, CH2_RU, CH2_EN),
                new TutorialStep(0, generalTab::getDurabilityComponent,
                        "durability — Прочность", "durability — Durability",
                        "Запас прочности инструмента или оружия. Значение 0 означает, что предмет не изнашивается.",
                        "Durability pool for tools and weapons. Leave at 0 for unbreakable items.",
                        null, CH2_RU, CH2_EN),
                new TutorialStep(0, generalTab::getCreativeComponent,
                        "creativeinventory — Вкладки креатива", "creativeinventory — Creative Tabs",
                        "Отметьте вкладки творческого меню, в которых можно будет найти и выдать ваш предмет в игре.",
                        "Choose which creative inventory tabs display your item in-game.",
                        null, CH2_RU, CH2_EN),
                new TutorialStep(0, generalTab::getVariantsComponent,
                        "variantgroups — Варианты", "variantgroups — Variants",
                        "Автоматически множит предмет по материалам или состояниям (например, metal: copper, iron → code-copper и code-iron).",
                        "Expands one item definition into multiple variants (e.g. metal: copper, iron -> code-copper and code-iron).",
                        null, CH2_RU, CH2_EN),
                new TutorialStep(1, visualsTab::getShapeComponent,
                        "shape — 3D-модель предмета", "shape — 3D Model Link",
                        "Укажите путь к модели без .json. Кнопками ниже можно открыть модель в 3D-окне или сохранить текущую сцену прямо в мод.",
                        "Relative path to the 3D shape without .json. Use the buttons to open in 3D or save the active 3D scene directly into your mod.",
                        null, CH2_RU, CH2_EN),
                new TutorialStep(1, visualsTab::getTexturesComponent,
                        "textures — Текстуры", "textures — Texture Map",
                        "Связывает коды текстур модели с PNG-файлами. Кнопка «Подтянуть из 3D-модели» заполнит таблицу автоматически.",
                        "Maps model texture codes to PNG files. Click 'Pull from 3D Model' to import them automatically.",
                        null, CH2_RU, CH2_EN),
                new TutorialStep(2, transformsTab::getSlotComponent,
                        "Слот трансформа", "Transform Slot",
                        "Выберите, где настраиваете отображение: иконка в инвентаре (guiTransform), вид от 1-го/3-го лица или на земле (groundTransform).",
                        "Pick which display slot to edit: inventory icon (guiTransform), 1st/3rd person hand, or groundTransform.",
                        null, CH2_RU, CH2_EN),
                new TutorialStep(2, transformsTab::getLivePreviewComponent,
                        "Живое 3D-превью", "Live 3D Preview",
                        "Включите галочку — и 3D-модель в правой панели будет мгновенно вращаться и масштабироваться прямо с рамкой слота и осями!",
                        "Toggle this on to watch your 3D model transform live in the preview dock with slot frame and anchor axes!",
                        null, CH2_RU, CH2_EN),
                new TutorialStep(2, transformsTab::getControlsComponent,
                        "Translation / Rotation / Origin / Scale", "Transform Coordinates",
                        "Точные смещения (в долях блока), углы поворота, центр вращения и масштаб модели для выбранного слота.",
                        "Fine-tune translation (block units), rotation degrees, pivot origin, and scale for the active slot.",
                        null, CH2_RU, CH2_EN),
                new TutorialStep(3, combatTab::getToolComponent,
                        "tool и tooltier", "tool & tooltier",
                        "Назначает роль инструмента (кирка, мотыга, нож, копьё...) и его тир добычи (0 — камень, 2 — медь, 3 — бронза, 4 — железо, 5 — сталь).",
                        "Sets the tool type (pickaxe, hoe, knife, spear...) and mining tier (0 stone through 5 steel).",
                        null, CH2_RU, CH2_EN),
                new TutorialStep(3, combatTab::getAttackComponent,
                        "attackpower — Урон и дальность", "attackpower — Combat Stats",
                        "Урон в ближнем бою и дистанция атаки. Полезно для охотничьего оружия, копий, ножей и инструментов.",
                        "Melee attack damage and reach distance for hunting gear, weapons, and tools.",
                        null, CH2_RU, CH2_EN),
                new TutorialStep(3, combatTab::getSpeedComponent,
                        "miningspeed — Скорость добычи", "miningspeed — Mining Speed",
                        "Множители скорости разрушения блоков по материалам (wood, stone, soil, ore, plant и другим).",
                        "Block-breaking speed multipliers per material (wood, stone, soil, ore, plant, etc.).",
                        null, CH2_RU, CH2_EN),
                new TutorialStep(4, survivalTab::getNutritionComponent,
                        "nutritionProps — Питательность", "nutritionProps — Nutrition",
                        "Делает предмет съедобным: задаёт сытость, категорию еды (белок, овощи, злаки...), бонус к здоровью и опьянение.",
                        "Makes the item edible with satiety, food category, health delta, and intoxication.",
                        null, CH2_RU, CH2_EN),
                new TutorialStep(4, survivalTab::getTransitionsComponent,
                        "transitionableProps — Хранение и порча", "transitionableProps — Storage & Spoilage",
                        "Управляет порчей (Perish), сушкой (Dry) и засолкой (Cure): сколько часов предмет свежий и во что превращается.",
                        "Controls spoilage (Perish), drying (Dry), and curing (Cure): fresh hours, transition time, and resulting item.",
                        null, CH2_RU, CH2_EN),
                new TutorialStep(4, survivalTab::getCombustibleComponent,
                        "combustibleProps — Печь и температура", "combustibleProps — Smelting & Cooking",
                        "Параметры топлива (температура и время горения) либо готовки/плавки/обжига с указанием готового предмета.",
                        "Fuel temperature & burn time, or cooking/smelting/firing temperature with output stack.",
                        null, CH2_RU, CH2_EN),
                new TutorialStep(5, behaviorsTab::getBehaviorsComponent,
                        "behaviors — Поведения", "behaviors — Behaviors",
                        "Подключает готовые механики вроде GroundStorable, чтобы предмет можно было красиво ставить на землю или столы.",
                        "Attaches built-in behaviors like GroundStorable so players can place the item on the ground.",
                        null, CH2_RU, CH2_EN),
                new TutorialStep(5, behaviorsTab::getAttributesComponent,
                        "attributes — Флаги и кастомный JSON", "attributes — Flags & Custom JSON",
                        "Быстрые галочки полок/витрин/стоек + редактор произвольного JSON для любых своих параметров мода.",
                        "Quick shelf/display/rack toggles plus a full JSON editor for any custom attributes your mod needs.",
                        null, CH2_RU, CH2_EN),
                new TutorialStep(6, langTab::getLangTableComponent,
                        "Локализация RU / EN", "Localization RU / EN",
                        "Таблица сама собирает все ключи item- и itemdesc- (включая варианты) и сохраняет сразу в lang/en.json и lang/ru.json.",
                        "Automatically lists all item- and itemdesc- keys (including variants) and saves straight to en.json and ru.json.",
                        null, CH2_RU, CH2_EN),
                new TutorialStep(18, wearableVariantTab::getWearablePanel,
                        "Одежда, теплота и рюкзаки", "Wearable, Warmth & Backpacks",
                        "Настройте слот одежды (clothescategory), теплоту (warmth), звук шагов, вместимость рюкзака и скрываемые части тела персонажа.",
                        "Configure clothescategory, warmth, footStepSound, backpack slots, and attachableToEntity element visibility.",
                        () -> wearableVariantTab.selectSubTab(0), CH2_RU, CH2_EN),
                new TutorialStep(18, wearableVariantTab::getArmorStatsPanel,
                        "Броня и штрафы к характеристикам", "Armor Protection & Stat Modifiers",
                        "Задайте защиту брони (protectionModifiers: тир, относительное и плоское снижение урона) и модификаторы скорости/голода/меткости.",
                        "Tune armor protectionModifiers (tier, relative & flat damage reduction) and walkSpeed/hunger/accuracy statModifiers.",
                        () -> wearableVariantTab.selectSubTab(0), CH2_RU, CH2_EN),
                new TutorialStep(18, wearableVariantTab::getVariantMatrixPanel,
                        "Матрица *ByType (варианты)", "*ByType Variant Matrix",
                        "Управляйте картами shapeByType, texturesByType, durabilityByType и любыми *ByType правилами с живым превью сопоставления вариантов!",
                        "Edit shapeByType, texturesByType, durabilityByType, and any *ByType rules with live variant pattern matching preview!",
                        () -> wearableVariantTab.selectSubTab(1), CH2_RU, CH2_EN),
                new TutorialStep(9, () -> liveJsonArea,
                        "Живой JSON (без потерь)", "Live Lossless JSON",
                        "Здесь виден итоговый JSON предмета. Можно править его руками — комментарии, *ByType и кастомные ключи сохранятся.",
                        "Live formatted item JSON. Edit by hand anytime — comments, *ByType overrides, and custom keys are preserved.",
                        null, CH2_RU, CH2_EN),

                // === Chapter 3: Recipes (Tabs 7, 8, 13) ===
                new TutorialStep(7, recipeTab::getGridComponent,
                        "Сетка крафта 3×3", "3×3 Crafting Grid",
                        "Впишите коды ингредиентов в ячейки (автопоиск подскажет все 6000+ предметов и модов) — паттерн и JSON рецепта соберутся автоматически.",
                        "Type ingredient codes into slots (live autocomplete searches 6000+ vanilla & mod assets) — pattern and JSON build automatically.",
                        null, CH3_RU, CH3_EN),
                new TutorialStep(8, voxelRecipeTab::getModeControlsComponent,
                        "Тип воксельного рецепта и файл", "Voxel Recipe Mode & File",
                        "Переключайте режим (Отколка камня 10×10, Ковка на наковальне, Лепка из глины), задавайте имя файла и сохраняйте рецепт.",
                        "Switch between Knapping (10×10 stone), Smithing (anvil), and Clayforming (layered clay), set the file name, and save.",
                        null, CH3_RU, CH3_EN),
                new TutorialStep(8, voxelRecipeTab::getCanvasComponent,
                        "Воксельный холст и слои", "Voxel Canvas & Layers",
                        "Рисуйте мышкой (ЛКМ ставит #, ПКМ стирает _), переключайте и дублируйте слои, включайте силуэт пред. слоя и зеркало X!",
                        "Paint voxels with mouse (LMB places #, RMB erases _), switch/duplicate layers, toggle onion-skinning, and mirror X!",
                        null, CH3_RU, CH3_EN),
                new TutorialStep(8, voxelRecipeTab::getIngredientOutputComponent,
                        "Ингредиент и выход воксельного рецепта", "Voxel Ingredient & Output",
                        "Укажите входной материал (например, слиток или глину), допустимые варианты (allowedVariants) и готовый предмет (output).",
                        "Configure the input material (ingot, stone, or clay), allowedVariants, and the resulting output item & stack size.",
                        null, CH3_RU, CH3_EN),
                new TutorialStep(13, specialRecipesTab::getAlloyIngredientsComponent,
                        "Сплавы: металлы и пропорции", "Alloy: Metals & Ratios",
                        "Задайте ингредиенты сплава в тигле и допустимые доли (minRatio / maxRatio от 0 до 1). Сумма долей проверяется автоматически!",
                        "Define crucible alloy ingredients and ratio bounds (minRatio / maxRatio 0..1) with automatic ratio-sum validation!",
                        specialRecipesTab::selectAlloySubTab, CH3_RU, CH3_EN),
                new TutorialStep(13, specialRecipesTab::getAlloyOutputComponent,
                        "Сплавы: готовый слиток (output)", "Alloy: Output Metal",
                        "Укажите итоговый сплав (например, game:ingot-tinbronze или свой металл) и количество (stackSize) на выходе из тигля.",
                        "Select the resulting alloy item (e.g. game:ingot-tinbronze or your custom metal) and output stackSize.",
                        specialRecipesTab::selectAlloySubTab, CH3_RU, CH3_EN),
                new TutorialStep(13, specialRecipesTab::getBarrelControlsComponent,
                        "Бочка: запечатывание и литры", "Barrel: Seal Hours & Litres",
                        "Настройте время запечатывания (sealHours, 0 = мгновенно), твёрдые и жидкие ингредиенты (litres / quantity) и результат рецепта бочки.",
                        "Configure sealHours (0 = instant), solid or liquid ingredients (litres vs quantity), and barrel recipe output.",
                        specialRecipesTab::selectBarrelSubTab, CH3_RU, CH3_EN),
                new TutorialStep(13, specialRecipesTab::getCookingControlsComponent,
                        "Котелок: слоты и validStacks", "Cooking Pot: Slots & validStacks",
                        "Настройте срок годности блюда (perishableProps), опциональный cooksInto, слоты ингредиентов (min/max) и список допустимых стеков validStacks.",
                        "Configure perishableProps, optional cooksInto output, ingredient slots (min/max quantities), and allowed validStacks.",
                        specialRecipesTab::selectCookingSubTab, CH3_RU, CH3_EN),

                // === Chapter 4: Blocks, Patches & World (Tabs 12, 14, 16) ===
                new TutorialStep(12, blockEditorTab::getPresetBarComponent,
                        "Пресеты и сохранение блока", "Block Presets & Save",
                        "Создавайте новый блок из шаблона (камень, руда, фонарь, растение, кастомная 3D-форма) и сохраняйте его в assets/<modid>/blocktypes/.",
                        "Create a new block from presets (stone, ore, lamp, plant, custom 3D shape) and save directly to assets/<modid>/blocktypes/.",
                        null, CH4_RU, CH4_EN),
                new TutorialStep(12, blockEditorTab::getCorePropertiesComponent,
                        "Свойства блока и свечение", "Core Block Props & lightHsv",
                        "Настройте code, class, drawtype, материал, прочность (resistance), уровень кирки (requiredMiningTier), поглощение света и свечение lightHsv.",
                        "Configure code, class, drawtype, blockmaterial, resistance, requiredMiningTier, lightAbsorption, and HSV light emission (lightHsv).",
                        null, CH4_RU, CH4_EN),
                new TutorialStep(12, blockEditorTab::getVisualsAndDropsComponent,
                        "Форма, текстуры, дропы и звуки", "Block Shape, Textures & Drops",
                        "Привяжите 3D-форму (shape), текстуры граней, таблицу выпадения (drops с автодополнением) и звуки установки/ходьбы/разрушения.",
                        "Assign 3D shape, face textures, block drops (with live autocomplete), and place/walk/break/hit sounds.",
                        null, CH4_RU, CH4_EN),
                new TutorialStep(12, blockEditorTab::getJsonPreviewComponent,
                        "Живой JSON блока", "Live Block JSON",
                        "Мгновенный предпросмотр итогового JSON файла блока с кнопками «Форматировать» и «Применить JSON» для ручной доработки.",
                        "Live formatted blocktype JSON preview with Format and Apply JSON buttons for direct hand editing.",
                        null, CH4_RU, CH4_EN),
                new TutorialStep(14, patchEditorTab::getTemplatesBarComponent,
                        "JSON-патчи: файл и шаблоны", "JSON Patches: File & Templates",
                        "Задайте имя файла патча и добавляйте готовые шаблоны (изменить maxstacksize, добавить дроп, сытость, поведение или отключить рецепт).",
                        "Name your patch file and insert common Vintage Story patch templates (maxstacksize, block drop, nutrition, behavior, disable recipe).",
                        null, CH4_RU, CH4_EN),
                new TutorialStep(14, patchEditorTab::getOperationsTableComponent,
                        "Таблица операций патча", "Patch Operations Table",
                        "Один файл патча может содержать десятки операций. Добавляйте, дублируйте, удаляйте и меняйте порядок операций кнопками ▲ / ▼.",
                        "A single patch file can hold many operations. Add, duplicate, remove, and reorder entries with the ▲ / ▼ controls.",
                        null, CH4_RU, CH4_EN),
                new TutorialStep(14, patchEditorTab::getOperationEditorComponent,
                        "Редактор операции (op/file/path)", "Operation Editor (op/file/path)",
                        "Настройте тип операции (replace/add/remove/addmerge), сторону (side), целевой файл, JSON Pointer путь и JSON-значение (value).",
                        "Edit operation type (replace/add/remove/addmerge), side, target asset file, JSON Pointer path, condition, and JSON value.",
                        null, CH4_RU, CH4_EN),
                new TutorialStep(16, entitiesWorldgenTab::getEntityCoreComponent,
                        "Сущности: хитбокс и здоровье", "Entities: Core, Hitbox & Health",
                        "Задайте code, class (EntityAgent/EntityHumanoid), вес, здоровье (maxHealth), хитбокс (hitboxSize), высоту глаз и 3D-форму существа.",
                        "Configure entity code, class (EntityAgent/EntityHumanoid), weight, maxHealth, hitboxSize, eyeHeight, renderer, and 3D shape.",
                        entitiesWorldgenTab::selectEntitiesSubTab, CH4_RU, CH4_EN),
                new TutorialStep(16, entitiesWorldgenTab::getEntityDropsSoundsComponent,
                        "Сущности: текстуры, добыча, звуки", "Entities: Textures, Drops, Sounds",
                        "Настройте текстуры существа (client.textures), добычу при разделке (harvestable.drops с автодополнением) и звуки hurt/death/idle.",
                        "Edit entity client.textures, harvestable.drops (with live autocomplete), and hurt/death/idle sound paths.",
                        entitiesWorldgenTab::selectEntitiesSubTab, CH4_RU, CH4_EN),
                new TutorialStep(16, entitiesWorldgenTab::getEntityAiTasksComponent,
                        "Сущности: AI-задачи (taskai)", "Entities: AI Tasks (taskai)",
                        "Собирайте поведение моба без ручного JSON: meleeattack, seekentity, wander, fleeentity, idle — с приоритетами, скоростью, уроном и анимациями.",
                        "Assemble mob AI without raw JSON: meleeattack, seekentity, wander, fleeentity, idle — with priorities, speeds, damage, and animations.",
                        entitiesWorldgenTab::selectEntitiesSubTab, CH4_RU, CH4_EN),
                new TutorialStep(16, entitiesWorldgenTab::getDepositEditorComponent,
                        "Генерация руд (deposits)", "Ore Deposits (worldgen/deposits)",
                        "Настройте генератор жилы, частоту (triesPerChunk), породу/руду/поверхностные самородки и распределение (radius, yPosRel, thickness).",
                        "Configure ore deposit generator, triesPerChunk, host/ore/surface blocks, and NatFloat distributions (radius, yPosRel, thickness).",
                        entitiesWorldgenTab::selectWorldgenDepositMode, CH4_RU, CH4_EN),
                new TutorialStep(16, entitiesWorldgenTab::getBlockPatchEditorComponent,
                        "Патчи растений (blockpatches)", "Block Patches (blockpatches)",
                        "Задайте размещение (placement), шанс и размер группы, климатические фильтры (minTemp/maxTemp, minRain/maxRain, лес) и коды блоков.",
                        "Configure placement, chance & quantity, climate filters (minTemp/maxTemp, minRain/maxRain, forest), and blockCodes.",
                        entitiesWorldgenTab::selectWorldgenBlockPatchMode, CH4_RU, CH4_EN),
                new TutorialStep(19, advancedWorldgenTab::getWorldPropVariantsComponent,
                        "Свойства мира (worldproperties)", "World Properties (worldproperties)",
                        "Редактируйте списки вариантов пород, древесины, металлов и абстрактных категорий (worldproperties/*.json) для генерации вариантов.",
                        "Edit rock, wood, metal, and custom variant registries (worldproperties/*.json) shared across block and item variants.",
                        () -> advancedWorldgenTab.selectSubTab(0), CH4_RU, CH4_EN),
                new TutorialStep(19, advancedWorldgenTab::getTreeBlocksComponent,
                        "Генератор деревьев (treegen)", "Tree Generator (worldgen/treegen)",
                        "Настраивайте брёвна, листву, лианы, стволы (trunks) и ветви (branches) для новых видов деревьев и кустарников.",
                        "Configure tree logs, leaves, vines, trunks, and branches for custom Vintage Story tree and shrub generators.",
                        () -> advancedWorldgenTab.selectSubTab(1), CH4_RU, CH4_EN),
                new TutorialStep(19, advancedWorldgenTab::getSchematicInspectorComponent,
                        "Схематики (worldgen/schematics)", "Schematics Inspector",
                        "Просматривайте 2D-срезы построек по высоте Y, инспектируйте палитру блоков и заменяйте коды блоков прямо в схематике.",
                        "Inspect 2D Y-slices of structure schematics, review block palettes, and batch-replace block codes inside schematics.",
                        () -> advancedWorldgenTab.selectSubTab(2), CH4_RU, CH4_EN),
                new TutorialStep(19, advancedWorldgenTab::getStructuresEditorComponent,
                        "Структуры, деревни и подземелья", "Structures, Villages & Dungeons",
                        "Редактируйте structures.json, storystructures.json, villages.json и tileddungeons.json с климатическими условиями спавна.",
                        "Edit structures.json, storystructures.json, villages.json, and tileddungeons.json with climate and placement rules.",
                        () -> advancedWorldgenTab.selectSubTab(3), CH4_RU, CH4_EN),
                new TutorialStep(19, advancedWorldgenTab::getTerrainEditorComponent,
                        "Рельеф, пласты и слои почвы", "Landforms, Rock Strata & Layers",
                        "Настраивайте landforms, geologicprovinces, rockstrata, blocklayers и global.json для полного контроля над генерацией мира.",
                        "Tune landforms, geologicprovinces, rockstrata, blocklayers, and global.json for full terrain generation control.",
                        () -> advancedWorldgenTab.selectSubTab(4), CH4_RU, CH4_EN),
                new TutorialStep(20, weatherClimateTab::getWeatherPatternsComponent,
                        "Паттерны погоды (weatherpatterns)", "Weather Patterns",
                        "Управляйте облаками, туманом, осадками, яркостью сцены и длительностью погодных режимов (JSON-массивы weatherpatterns/*.json).",
                        "Tune clouds, fog, precipitation, scene brightness, and duration in weatherpatterns/*.json arrays.",
                        () -> weatherClimateTab.selectSubTab(0), CH4_RU, CH4_EN),
                new TutorialStep(20, weatherClimateTab::getWeatherEventsComponent,
                        "Погодные события и грозы", "Weather Events & Lightning",
                        "Настраивайте ливни, град, грозы и параметры молний (weatherevents/*.json).",
                        "Configure storms, hail, precipitation intensity, and lightning rates in weatherevents/*.json.",
                        () -> weatherClimateTab.selectSubTab(1), CH4_RU, CH4_EN),
                new TutorialStep(20, weatherClimateTab::getWindPatternsComponent,
                        "Паттерны ветра (windpatterns)", "Wind Patterns",
                        "Задайте силу ветра (strength) и шумовые амплитуды/частоты для ветряных мельниц и атмосферы.",
                        "Edit wind strength distributions and noise amplitudes/frequencies in windpatterns/*.json.",
                        () -> weatherClimateTab.selectSubTab(2), CH4_RU, CH4_EN),
                new TutorialStep(20, weatherClimateTab::getGeneralRiftComponent,
                        "Общая погода и разломы (riftweather)", "Weather & Rift Weather",
                        "Редактируйте snowLayerBlockCodes в weather.json и расписание активности темпоральных разломов в riftweather.json.",
                        "Configure snowLayerBlockCodes in weather.json and temporal rift activity patterns in riftweather.json.",
                        () -> weatherClimateTab.selectSubTab(3), CH4_RU, CH4_EN),
                new TutorialStep(20, weatherClimateTab::getColorsComponent,
                        "Цветовые карты и пресеты", "ColorMaps & ColorPresets",
                        "Визуально выбирайте ARGB-цвета (0xAARRGGBB) для colorpresets.json и проверяйте текстуры климатических карт colormaps.json.",
                        "Pick visual ARGB colors (0xAARRGGBB) for colorpresets.json and manage climate map entries in colormaps.json.",
                        () -> weatherClimateTab.selectSubTab(4), CH4_RU, CH4_EN),

                // === Chapter 5: Textures & C# (Tabs 15, 17, 21, 22) ===
                new TutorialStep(15, textureStudioTab::getTextureListComponent,
                        "Список текстур мода (.png)", "Mod Textures List (.png)",
                        "Открывайте любые PNG текстуры мода, создавайте чистые холсты (16×16, 32×32, 64×64) или импортируйте готовые PNG из файла.",
                        "Browse mod PNG textures, create blank 16×16 / 32×32 / 64×64 canvases, or import external PNG files into your mod.",
                        null, CH5_RU, CH5_EN),
                new TutorialStep(15, textureStudioTab::getPixelCanvasComponent,
                        "Пиксель-арт холст и палитра", "Pixel-Art Canvas & Palette",
                        "Рисуйте карандашом, ластиком, пипеткой (ПКМ) и заливкой с зумом, сеткой, 30 шагами Undo (Ctrl+Z) и палитрой материалов Vintage Story.",
                        "Paint with Pencil, Eraser, Eyedropper (RMB), and Flood Fill with zoom, pixel grid, 30-step Undo (Ctrl+Z), and VS material swatches.",
                        null, CH5_RU, CH5_EN),
                new TutorialStep(15, textureStudioTab::getToolsAndRecolorComponent,
                        "HSB-перекраска и сохранение PNG", "HSB Recolor & Save PNG",
                        "Мгновенно перекрашивайте текстуру ползунками Тон / Насыщенность / Яркость, закрепляйте «Применить HSB» и сохраняйте PNG с обновлением 3D-превью!",
                        "Recolor textures live with Hue/Saturation/Brightness sliders, commit with Apply HSB, and save PNG with instant 3D preview refresh!",
                        null, CH5_RU, CH5_EN),
                new TutorialStep(17, csharpStudioTab::getScaffoldToolbarComponent,
                        "C# проект (.NET 10) и классы", "C# Project (.NET 10) & Classes",
                        "В 1 клик создайте .NET 10 .csproj под Vintage Story 1.22, генерируйте классы ModSystem / Item / Block / BlockEntity и укажите путь к игре.",
                        "Scaffold a .NET 10 .csproj for Vintage Story 1.22 in 1 click, generate ModSystem/Item/Block/BlockEntity classes, and set the game path.",
                        null, CH5_RU, CH5_EN),
                new TutorialStep(17, csharpStudioTab::getCodeEditorComponent,
                        "Файлы src/ и редактор кода C#", "src/ Files & C# Code Editor",
                        "Переключайтесь между .csproj и .cs файлами слева и редактируйте C# код справа с быстрым сохранением по Ctrl+S.",
                        "Switch between .csproj and .cs files on the left and edit C# source code on the right with Ctrl+S quick save.",
                        null, CH5_RU, CH5_EN),
                new TutorialStep(17, csharpStudioTab::getBuildDeployComponent,
                        "Сборка dotnet build и консоль", "dotnet build & Build Console",
                        "Кнопки «Собрать (dotnet build)» и «Собрать и в Mods игры» компилируют DLL в фоне с выводом лога и ошибок прямо в эту консоль.",
                        "'Build (dotnet build)' and 'Build & Deploy to Mods' compile your DLL asynchronously and stream live build output to this console.",
                        null, CH5_RU, CH5_EN),
                new TutorialStep(21, shapeStudioTab::getExtruderControlsComponent,
                        "2D→3D Экструдер спрайтов (PNG→Shape)", "2D→3D Sprite Extruder (PNG→Shape)",
                        "Превращайте любой 2D PNG-спрайт в оптимизированную (greedy-meshed) 3D-модель shape.json с идеальной UV-развёрткой и открытием в 3D в 1 клик!",
                        "Convert any 2D PNG sprite into a greedy-meshed 3D shape.json with crisp 6-face UVs and open it directly in the 3D viewport!",
                        () -> shapeStudioTab.selectSubTab(0), CH5_RU, CH5_EN),
                new TutorialStep(21, shapeStudioTab::getKeyframeEditorComponent,
                        "3D Анимации и ключевые кадры", "3D Shape Animations & Keyframes",
                        "Создавайте и правьте animations/keyframes для любой 3D-модели с пресетами (Idle, Swing, Spin, DoorOpen) без потери elements и textures.",
                        "Author animations and keyframes for any 3D shape with presets (Idle, Swing, Spin, DoorOpen) while preserving all elements and textures.",
                        () -> shapeStudioTab.selectSubTab(1), CH5_RU, CH5_EN),
                new TutorialStep(22, mediaShadersTab::getAudioPanelComponent,
                        "Звуки и музыка (OGG/WAV плеер)", "Sounds & Music (OGG/WAV Player)",
                        "Прослушивайте звуки мода и ванильной игры прямо в студии (OGG/WAV), импортируйте аудио в sounds/ и music/.",
                        "Preview mod and vanilla OGG/WAV audio right inside the studio and import tracks into sounds/ and music/.",
                        () -> mediaShadersTab.selectSubTab(0), CH5_RU, CH5_EN),
                new TutorialStep(22, mediaShadersTab::getShadersPanelComponent,
                        "Шейдеры GLSL (shaders/)", "GLSL Shaders (shaders/)",
                        "Редактируйте .vsh / .fsh / .glsl шейдеры и shaderincludes с быстрой проверкой синтаксиса и просмотром ванильных примеров.",
                        "Edit .vsh / .fsh / .glsl shaders and shaderincludes with quick syntax checks and vanilla reference browsing.",
                        () -> mediaShadersTab.selectSubTab(1), CH5_RU, CH5_EN),
                new TutorialStep(22, mediaShadersTab::getDialogsPanelComponent,
                        "GUI-диалоги (dialog/*.json)", "GUI Dialogs (dialog/*.json)",
                        "Создавайте и проверяйте декларативные диалоги интерфейса в assets/<modid>/dialog/ со сниппетами и живой JSON-валидацией.",
                        "Build and validate declarative GUI dialog layouts in assets/<modid>/dialog/ with snippets and live JSON validation.",
                        () -> mediaShadersTab.selectSubTab(2), CH5_RU, CH5_EN),
                new TutorialStep(22, mediaShadersTab::getSvgFontsPanelComponent,
                        "SVG-иконки и шрифты (icons / fonts)", "SVG Icons & Fonts (icons / fonts)",
                        "Просматривайте и правьте векторные иконки textures/icons/*.svg и тестируйте начертание шрифтов TTF/OTF в реальном времени.",
                        "Preview and edit vector textures/icons/*.svg and test TTF/OTF mod fonts with live rendering.",
                        () -> mediaShadersTab.selectSubTab(3), CH5_RU, CH5_EN),

                // === Chapter 6: Project, Validation & Export (Tabs 10, 11, 23, 24, 25, Deploy) ===
                new TutorialStep(10, modInfoTab::getModInfoComponent,
                        "Метаданные modinfo.json", "modinfo.json Metadata",
                        "Задайте modid, название, тип мода (content/code/theme), версию, авторов и описание для менеджера модов Vintage Story.",
                        "Edit modid, display name, mod type (content/code/theme), version, authors, and description for Vintage Story's mod manager.",
                        null, CH6_RU, CH6_EN),
                new TutorialStep(10, modInfoTab::getDependenciesComponent,
                        "Зависимости модов (dependencies)", "Mod Dependencies",
                        "Управляйте зависимостями в modinfo.json: добавляйте вручную или выбирайте из установленных модов (при автодополнении они добавляются сами).",
                        "Manage modinfo.json dependencies: add manually or pick from installed mods (external assets picked via autocomplete are added automatically).",
                        null, CH6_RU, CH6_EN),
                new TutorialStep(10, modInfoTab::getGamePathComponent,
                        "Путь к игре Vintage Story", "Vintage Story Game Path",
                        "Укажите папку с установленной игрой — и студия сможет автоматически находить ванильные текстуры, модели и библиотеки C#.",
                        "Point to your Vintage Story install folder so Mod Studio can resolve vanilla textures, shapes, and C# assemblies automatically.",
                        null, CH6_RU, CH6_EN),
                new TutorialStep(11, problemsTab::getProblemsTableComponent,
                        "Вкладка «Проблемы» (Валидация)", "Problems Tab (Validation)",
                        "Показывает все ошибки (ERROR), предупреждения (WARNING) и подсказки по битым ссылкам, JSON-патчам, сущностям, конфигам и переводам.",
                        "Lists all workspace ERROR, WARNING, and INFO diagnostics across broken asset refs, JSON patches, entities, configs, and translations.",
                        null, CH6_RU, CH6_EN),
                new TutorialStep(23, narrativeTradeTab::getHandbookLoreEditorComponent,
                        "Справочник (Handbook) и Лор (Lore)", "Handbook Pages & Lore Scrolls",
                        "Пишите собственные статьи в игровой справочник (config/handbook) и свитки лора (config/lore) с подсказкой ключей перевода.",
                        "Author custom in-game Handbook guides (config/handbook) and Lore scrolls (config/lore) with auto-suggested lang keys.",
                        () -> narrativeTradeTab.selectSubTab(0), CH6_RU, CH6_EN),
                new TutorialStep(23, narrativeTradeTab::getTradeListEditorComponent,
                        "Ассортимент торговцев (tradelists)", "Trader Trade Lists (tradelists)",
                        "Настраивайте товары на продажу и скупку (selling/buying), запасы, цены в шестерёнках и кошелёк торговца.",
                        "Configure trader selling/buying inventories, stock ranges, gear prices, and trader money pools.",
                        () -> narrativeTradeTab.selectSubTab(1), CH6_RU, CH6_EN),
                new TutorialStep(23, narrativeTradeTab::getDialogueEditorComponent,
                        "Диалоги NPC (config/dialogue)", "NPC Dialogues (config/dialogue)",
                        "Стройте ветвящиеся диалоги NPC (talk, condition, trigger) с автоматической проверкой битых переходов jumpTo.",
                        "Build branching NPC dialogues (talk, condition, trigger) with automatic broken jumpTo target detection.",
                        () -> narrativeTradeTab.selectSubTab(2), CH6_RU, CH6_EN),
                new TutorialStep(23, narrativeTradeTab::getActivityEditorComponent,
                        "Расписание и активности NPC", "NPC Activity Collections",
                        "Задавайте условия и действия (activitycollections/*.json) для живого поведения торговцев и жителей поселений.",
                        "Configure conditions and actions (activitycollections/*.json) for living NPC and villager behaviors.",
                        () -> narrativeTradeTab.selectSubTab(3), CH6_RU, CH6_EN),
                new TutorialStep(24, gameConfigsTab::getClassesTraitsEditorComponent,
                        "Классы персонажей и перки (traits)", "Character Classes & Traits",
                        "Создавайте новые классы игрока (characterclasses.json), стартовую экипировку и перки с модификаторами характеристик (traits.json).",
                        "Create custom player classes (characterclasses.json), starting gear, and stat-modifying traits (traits.json).",
                        () -> gameConfigsTab.selectSubTab(0), CH6_RU, CH6_EN),
                new TutorialStep(24, gameConfigsTab::getTabsTagsRemapsEditorComponent,
                        "Вкладки креатива, теги и ремапы", "Creative Tabs, Tags & Remaps",
                        "Управляйте creativetabs.json, preloaded-tags.json, remaps.json и remapentities.json для миграции старых миров.",
                        "Manage creativetabs.json, preloaded-tags.json, remaps.json, and remapentities.json for clean world upgrades.",
                        () -> gameConfigsTab.selectSubTab(1), CH6_RU, CH6_EN),
                new TutorialStep(24, gameConfigsTab::getGeneralFarmingEditorComponent,
                        "Баланс игры, фермерство и пироги", "General Balance, Farming & Pies",
                        "Править general.json (стартовые предметы, модификаторы, освещение), farming.json (сорняки/температура) и pietopcrusttypes.json.",
                        "Edit general.json (startStacks, modifiers, light levels), farming.json (weeds/temperature), and pietopcrusttypes.json.",
                        () -> gameConfigsTab.selectSubTab(2), CH6_RU, CH6_EN),
                new TutorialStep(24, gameConfigsTab::getMobExtraSpawnsEditorComponent,
                        "Спавны в шторм (mobextraspawns)", "Temporal Storm Spawns",
                        "Настраивайте дополнительные спавны монстров во время темпоральных штормов, редкие спавны и зоны опустошения.",
                        "Configure temporal storm extra mob spawns, rare storm spawns, and devastation area spawns.",
                        () -> gameConfigsTab.selectSubTab(3), CH6_RU, CH6_EN),
                new TutorialStep(24, gameConfigsTab::getAppearanceAccessoriesEditorComponent,
                        "Внешность Серафа и аксессуары NPC", "Seraph Parts & NPC Accessories",
                        "Редактируйте seraphskinnableparts.json и наборы одежды/аксессуаров для торговцев и жителей.",
                        "Edit seraphskinnableparts.json and clothing/accessory pools for traders and villagers.",
                        () -> gameConfigsTab.selectSubTab(4), CH6_RU, CH6_EN),
                new TutorialStep(25, globalLangTab::getLangTableComponent,
                        "Глобальный переводчик мода (RU/EN)", "Global Mod Translator (RU/EN)",
                        "Автоматически сканирует ВЕСЬ мод (предметы, блоки, сущности, рецепты, лор, классы), находит пропуски и сохраняет lang/*.json!",
                        "Automatically scans your ENTIRE mod (items, blocks, entities, recipes, lore, classes), highlights missing translations, and saves lang/*.json!",
                        null, CH6_RU, CH6_EN),
                new TutorialStep(-1, () -> deployBtn,
                        "Проверка и экспорт в игру", "Validate & Deploy to Game",
                        "Меню «Экспорт ▾»: проверьте мод на ошибки, упакуйте его в ZIP или в 1 клик разверните в папку Mods игры для теста!",
                        "Use the 'Export ▾' menu to validate your mod, package a ZIP release, or deploy straight to Vintage Story's Mods folder!",
                        null, CH6_RU, CH6_EN)
        );
    }

    private JToolBar buildToolbar() {
        JToolBar bar = new JToolBar();
        bar.setFloatable(false);

        // 1. Project dropdown menu (New Mod / Open Mod / Refresh)
        newModBtn = new JButton(I18n.pick("Проект ▾", "Project ▾"));
        JPopupMenu projectMenu = new JPopupMenu();
        JMenuItem miNewMod = new JMenuItem(I18n.t("btn.newMod"));
        miNewMod.addActionListener(e -> onNewMod());
        JMenuItem miOpenMod = new JMenuItem(I18n.t("btn.openMod"));
        miOpenMod.addActionListener(e -> onOpenMod());
        JMenuItem miRefresh = new JMenuItem(I18n.t("btn.refresh"));
        miRefresh.addActionListener(e -> {
            refreshWorkspaceTree();
            ModAssetCatalog.getInstance().refreshAsync();
        });
        projectMenu.add(miNewMod);
        projectMenu.add(miOpenMod);
        projectMenu.addSeparator();
        projectMenu.add(miRefresh);
        newModBtn.addActionListener(e -> projectMenu.show(newModBtn, 0, newModBtn.getHeight()));

        // 2. Create dropdown menu (+ Item / + Block / + Grid Recipe / + PNG Texture)
        newItemBtn = new JButton(I18n.pick("+ Создать ▾", "+ Create ▾"));
        JPopupMenu createMenu = new JPopupMenu();
        JMenuItem miNewItem = new JMenuItem(I18n.t("btn.newItem"));
        miNewItem.addActionListener(e -> onNewItem());
        JMenuItem miNewBlock = new JMenuItem(I18n.pick("+ Блок (blocktype)", "+ Block (blocktype)"));
        miNewBlock.addActionListener(e -> {
            selectTabComponent(blockEditorTab);
            blockEditorTab.createNewFromPreset();
        });
        JMenuItem miNewRecipe = new JMenuItem(I18n.pick("+ Рецепт (Grid 3×3)", "+ Recipe (Grid 3×3)"));
        miNewRecipe.addActionListener(e -> {
            selectTabComponent(recipeTab);
            recipeTab.createNewRecipe();
        });
        JMenuItem miNewTexture = new JMenuItem(I18n.pick("+ Текстура (PNG)", "+ Texture (PNG)"));
        miNewTexture.addActionListener(e -> selectTabComponent(textureStudioTab));
        createMenu.add(miNewItem);
        createMenu.add(miNewBlock);
        createMenu.add(miNewRecipe);
        createMenu.add(miNewTexture);
        newItemBtn.addActionListener(e -> createMenu.show(newItemBtn, 0, newItemBtn.getHeight()));

        // 3. Direct primary Save Item button
        JButton saveItemBtn = new JButton(I18n.pick("Сохранить", "Save"));
        saveItemBtn.setToolTipText(I18n.t("btn.saveItem"));
        saveItemBtn.addActionListener(e -> {
            if (activeSectionIndex >= 0 && activeSectionIndex < sectionPanes.size()
                    && sectionPanes.get(activeSectionIndex).getSelectedComponent() == recipeTab) {
                recipeTab.saveCurrentRecipe();
            } else {
                onSaveItem();
            }
        });

        // 4. Vanilla Assets Browser
        vanillaBtn = new JButton(I18n.t("btn.vanilla"));
        vanillaBtn.addActionListener(e -> VanillaBrowserDialog.showDialog(
                this,
                ModStudioContext.getActiveWorkspace(),
                this::refreshWorkspaceTree,
                targetAssetPath -> {
                    patchEditorTab.createPatchForVanillaFile(targetAssetPath);
                    selectTabComponent(patchEditorTab);
                    statusBar.setText(I18n.pick("Создан JSON-патч для: ", "Created JSON patch for: ") + targetAssetPath);
                }
        ));

        // 5. Right-side 3D Preview Dock Toggle
        previewToggleBtn = new JButton(I18n.pick("3D-панель", "3D Dock"));
        previewToggleBtn.addActionListener(e -> setRightPreviewVisible(!previewDockOpen));

        // 6. Export & Validate dropdown menu (Validate / Export ZIP / Deploy to Mods)
        deployBtn = new JButton(I18n.pick("Экспорт ▾", "Export ▾"));
        JPopupMenu exportMenu = new JPopupMenu();
        JMenuItem miValidate = new JMenuItem(I18n.t("btn.validate"));
        miValidate.addActionListener(e -> {
            runValidation();
            selectTabComponent(problemsTab);
        });
        JMenuItem miZip = new JMenuItem(I18n.t("btn.exportZip"));
        miZip.addActionListener(e -> exportActiveModZip(this));
        JMenuItem miDeploy = new JMenuItem(I18n.t("btn.deploy"));
        miDeploy.addActionListener(e -> deployActiveModToGame(this));
        exportMenu.add(miValidate);
        exportMenu.addSeparator();
        exportMenu.add(miZip);
        exportMenu.add(miDeploy);
        deployBtn.addActionListener(e -> exportMenu.show(deployBtn, 0, deployBtn.getHeight()));

        // 7. Interactive Tutorial (accent button)
        JButton tutorialBtn = new JButton(I18n.t("btn.tutorial"));
        VsTheme.styleAccentButton(tutorialBtn);
        tutorialBtn.addActionListener(e -> {
            if (ModelCreator.Instance != null) {
                ModelCreator.Instance.setGlassPane(tutorialPanel);
            }
            if (tutorialPanel.isVisible()) {
                tutorialPanel.stopAndClose();
            } else {
                tutorialPanel.start();
                revalidate();
                repaint();
            }
        });

        bar.add(newModBtn);
        bar.add(newItemBtn);
        bar.add(saveItemBtn);
        bar.addSeparator();
        bar.add(vanillaBtn);
        bar.add(previewToggleBtn);
        bar.addSeparator();
        bar.add(deployBtn);
        bar.add(tutorialBtn);
        bar.add(Box.createHorizontalGlue());

        workspaceBadge.setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 12));
        workspaceBadge.setFont(workspaceBadge.getFont().deriveFont(Font.BOLD));
        workspaceBadge.setForeground(VsTheme.ACCENT_BRIGHT);
        bar.add(workspaceBadge);
        return bar;
    }

    private JSplitPane buildMainSplit() {
        // Left: Workspace Tree (collapsible via one-touch arrow on compact screens)
        leftBrowserPanel = new JPanel(new BorderLayout(4, 4));
        leftBrowserPanel.setMinimumSize(new Dimension(0, 200));
        leftBrowserPanel.setBorder(BorderFactory.createTitledBorder(I18n.pick("Файлы мода", "Mod Workspace")));
        workspaceTree.setRootVisible(true);
        JPopupMenu treePopup = buildWorkspaceTreePopupMenu();
        workspaceTree.addMouseListener(new MouseAdapter() {
            private void maybeShowPopup(MouseEvent e) {
                if (!e.isPopupTrigger()) return;
                TreePath path = workspaceTree.getPathForLocation(e.getX(), e.getY());
                if (path != null) {
                    workspaceTree.setSelectionPath(path);
                }
                AssetNode asset = getSelectedAssetNode();
                if (asset == null) return;
                updateTreePopupMenuState(treePopup, asset);
                treePopup.show(workspaceTree, e.getX(), e.getY());
            }

            @Override
            public void mousePressed(MouseEvent e) {
                maybeShowPopup(e);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                maybeShowPopup(e);
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(e)) {
                    onTreeNodeActivated();
                }
            }
        });
        workspaceTree.addTreeSelectionListener(e -> {
            if (deleteSelectedBtn != null) {
                deleteSelectedBtn.setEnabled(canDeleteSelectedNode());
            }
        });
        workspaceTree.registerKeyboardAction(
                e -> onDeleteSelectedTreeNode(),
                KeyStroke.getKeyStroke(KeyEvent.VK_DELETE, 0),
                JComponent.WHEN_FOCUSED
        );
        leftBrowserPanel.add(new JScrollPane(workspaceTree), BorderLayout.CENTER);

        JButton openSelectedBtn = new JButton(I18n.pick("Открыть выбранное", "Open Selected"));
        openSelectedBtn.addActionListener(e -> onTreeNodeActivated());
        deleteSelectedBtn = new JButton(I18n.pick("Удалить", "Delete"));
        deleteSelectedBtn.setEnabled(false);
        deleteSelectedBtn.setToolTipText(I18n.pick("Удалить выбранный файл (Delete)", "Delete selected file (Delete)"));
        deleteSelectedBtn.addActionListener(e -> onDeleteSelectedTreeNode());
        JPanel treeBtnRow = new JPanel(new GridLayout(1, 2, 4, 0));
        treeBtnRow.add(openSelectedBtn);
        treeBtnRow.add(deleteSelectedBtn);
        leftBrowserPanel.add(treeBtnRow, BorderLayout.SOUTH);

        // Center: 5 Grouped Workspace Sections + Quick Jump (Ctrl+K) — zero 18-tab scrolling ribbon!
        JPanel centerWorkspace = buildGroupedWorkspacePanel();

        JSplitPane innerSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, leftBrowserPanel, centerWorkspace);
        innerSplit.setOneTouchExpandable(true);
        innerSplit.setDividerLocation(220);

        preview3DPanel.setVisible(false);
        outerSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, innerSplit, preview3DPanel);
        outerSplit.setOneTouchExpandable(true);
        outerSplit.setResizeWeight(1.0);
        outerSplit.setDividerSize(0);
        return outerSplit;
    }

    private JPanel buildGroupedWorkspacePanel() {
        JPanel liveJsonPanel = buildLiveJsonTab();

        String[] sectionTitles = {
                I18n.pick("Предмет", "Item"),
                I18n.pick("Рецепты", "Recipes"),
                I18n.pick("Блоки и Мир", "Blocks & World"),
                I18n.pick("Текстуры и C#", "Art & Code"),
                I18n.pick("Проект", "Project")
        };

        sectionBar = new JPanel(new BorderLayout(8, 0));
        sectionBar.setBackground(VsTheme.BG_PANEL);
        sectionBar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, VsTheme.BORDER),
                BorderFactory.createEmptyBorder(4, 6, 4, 6)
        ));

        JPanel btnStrip = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        btnStrip.setOpaque(false);

        ButtonGroup secGroup = new ButtonGroup();
        sectionButtons.clear();
        sectionPanes.clear();
        sectionCards.removeAll();
        allTabs.clear();

        for (int i = 0; i < sectionTitles.length; i++) {
            final int secIdx = i;
            JToggleButton secBtn = new JToggleButton(sectionTitles[i]);
            secBtn.setFocusable(false);
            secBtn.setFont(secBtn.getFont().deriveFont(Font.BOLD, 12f));
            secBtn.setMargin(new Insets(4, 12, 4, 12));
            secBtn.addActionListener(e -> selectSection(secIdx));
            secGroup.add(secBtn);
            sectionButtons.add(secBtn);
            btnStrip.add(secBtn);

            JTabbedPane pane = new JTabbedPane();
            pane.setTabLayoutPolicy(JTabbedPane.SCROLL_TAB_LAYOUT);
            pane.addChangeListener(e -> {
                if (pane.getSelectedComponent() == langTab) {
                    applyTabsToItem();
                    langTab.loadForItem(currentItem);
                } else if (pane.getSelectedComponent() == wearableVariantTab) {
                    applyTabsToItem();
                    wearableVariantTab.refreshPreview();
                }
            });
            sectionPanes.add(pane);
            sectionCards.add(pane, "sec_" + secIdx);
        }

        quickJumpBtn = new JButton(I18n.pick("⌘ Поиск (Ctrl+K)", "⌘ Quick Jump (Ctrl+K)"));
        quickJumpBtn.setFocusable(false);
        quickJumpBtn.setFont(quickJumpBtn.getFont().deriveFont(11.5f));
        quickJumpBtn.setMargin(new Insets(3, 10, 3, 10));
        quickJumpBtn.setToolTipText(I18n.pick("Быстрый переход к любой вкладке, редактору или действию (Ctrl+K)",
                "Instantly jump to any tab, editor, or action (Ctrl+K)"));
        quickJumpBtn.addActionListener(e -> openCommandPalette());

        sectionBar.add(btnStrip, BorderLayout.CENTER);
        sectionBar.add(quickJumpBtn, BorderLayout.EAST);

        // Register all 26 logical tabs (exact legacy order 0..17 + new 18..25), grouped cleanly into the 5 sections:
        // Sec 0: Item (9 tabs), Sec 1: Recipes (3 tabs), Sec 2: Blocks & World (5 tabs),
        // Sec 3: Art & Code (4 tabs), Sec 4: Project (5 tabs).
        registerGroupedTab(0, I18n.t("tab.general"), generalTab);           // 0
        registerGroupedTab(0, I18n.t("tab.visuals"), visualsTab);           // 1
        registerGroupedTab(0, I18n.t("tab.transforms"), transformsTab);     // 2
        registerGroupedTab(0, I18n.t("tab.combat"), combatTab);             // 3
        registerGroupedTab(0, I18n.t("tab.survival"), survivalTab);         // 4
        registerGroupedTab(0, I18n.t("tab.behaviors"), behaviorsTab);       // 5
        registerGroupedTab(0, I18n.t("tab.lang"), langTab);                 // 6
        registerGroupedTab(1, I18n.t("tab.recipe"), recipeTab);             // 7
        registerGroupedTab(1, I18n.t("tab.voxelRecipe"), voxelRecipeTab);   // 8
        registerGroupedTab(0, I18n.t("tab.json"), liveJsonPanel);           // 9
        registerGroupedTab(4, I18n.t("tab.modinfo"), modInfoTab);           // 10
        registerGroupedTab(4, I18n.t("tab.problems"), problemsTab);         // 11
        registerGroupedTab(2, I18n.t("tab.blocks"), blockEditorTab);        // 12
        registerGroupedTab(1, I18n.t("tab.specialRecipes"), specialRecipesTab); // 13
        registerGroupedTab(2, I18n.t("tab.patches"), patchEditorTab);       // 14
        registerGroupedTab(3, I18n.t("tab.textures"), textureStudioTab);    // 15
        registerGroupedTab(2, I18n.t("tab.worldgen"), entitiesWorldgenTab); // 16
        registerGroupedTab(3, I18n.t("tab.csharp"), csharpStudioTab);       // 17
        registerGroupedTab(0, I18n.t("tab.wearable"), wearableVariantTab);       // 18
        registerGroupedTab(2, I18n.t("tab.advWorldgen"), advancedWorldgenTab);   // 19
        registerGroupedTab(2, I18n.t("tab.weather"), weatherClimateTab);         // 20
        registerGroupedTab(3, I18n.t("tab.shapeStudio"), shapeStudioTab);        // 21
        registerGroupedTab(3, I18n.t("tab.mediaShaders"), mediaShadersTab);      // 22
        registerGroupedTab(4, I18n.t("tab.narrative"), narrativeTradeTab);       // 23
        registerGroupedTab(4, I18n.t("tab.gameConfigs"), gameConfigsTab);        // 24
        registerGroupedTab(4, I18n.t("tab.globalLang"), globalLangTab);          // 25

        selectSection(0);

        JPanel container = new JPanel(new BorderLayout(0, 0));
        container.setBackground(VsTheme.BG_WINDOW);
        container.add(sectionBar, BorderLayout.NORTH);
        container.add(sectionCards, BorderLayout.CENTER);
        return container;
    }

    private void registerGroupedTab(int sectionIdx, String title, Component comp) {
        JTabbedPane pane = sectionPanes.get(sectionIdx);
        pane.addTab(title, comp);
        allTabs.add(new TabSlot(sectionIdx, pane, comp, title));
    }

    private void updateSectionButtonStyles() {
        for (int i = 0; i < sectionButtons.size(); i++) {
            JToggleButton btn = sectionButtons.get(i);
            boolean active = (i == activeSectionIndex);
            btn.setSelected(active);
            if (active) {
                btn.setBackground(VsTheme.ACCENT_BTN_BG);
                btn.setForeground(VsTheme.ACCENT_BTN_FG);
            } else {
                btn.setBackground(VsTheme.BG_BUTTON);
                btn.setForeground(VsTheme.TEXT_MUTED);
            }
        }
    }

    private void openCommandPalette() {
        List<CommandPaletteDialog.CommandItem> cmds = new ArrayList<>();
        String[] secNames = {
                I18n.pick("Предмет", "Item"),
                I18n.pick("Рецепты", "Recipes"),
                I18n.pick("Блоки и Мир", "Blocks & World"),
                I18n.pick("Текстуры и C#", "Art & Code"),
                I18n.pick("Проект", "Project")
        };
        for (int i = 0; i < allTabs.size(); i++) {
            final int idx = i;
            TabSlot slot = allTabs.get(i);
            cmds.add(new CommandPaletteDialog.CommandItem(
                    secNames[slot.sectionIndex()],
                    slot.title(),
                    "tab " + slot.title(),
                    () -> selectTab(idx)
            ));
        }
        String subCat = I18n.pick("Подвкладка", "Sub-tab");
        cmds.add(new CommandPaletteDialog.CommandItem(subCat, I18n.pick("Сплавы (тигель)", "Alloy Recipes"), "alloy crucible metal",
                () -> { selectTabComponent(specialRecipesTab); specialRecipesTab.selectAlloySubTab(); }));
        cmds.add(new CommandPaletteDialog.CommandItem(subCat, I18n.pick("Рецепты бочки", "Barrel Recipes"), "barrel litres seal",
                () -> { selectTabComponent(specialRecipesTab); specialRecipesTab.selectBarrelSubTab(); }));
        cmds.add(new CommandPaletteDialog.CommandItem(subCat, I18n.pick("Рецепты котелка", "Cooking Pot Recipes"), "cooking meal stew",
                () -> { selectTabComponent(specialRecipesTab); specialRecipesTab.selectCookingSubTab(); }));
        cmds.add(new CommandPaletteDialog.CommandItem(subCat, I18n.pick("Сущности (entities)", "Entities"), "entity mob npc",
                () -> { selectTabComponent(entitiesWorldgenTab); entitiesWorldgenTab.selectEntitiesSubTab(); }));
        cmds.add(new CommandPaletteDialog.CommandItem(subCat, I18n.pick("Рудные жилы (deposits)", "Ore Deposits"), "worldgen ore deposit",
                () -> { selectTabComponent(entitiesWorldgenTab); entitiesWorldgenTab.selectWorldgenDepositMode(); }));
        cmds.add(new CommandPaletteDialog.CommandItem(subCat, I18n.pick("Патчи растений (blockpatches)", "Block Patches"), "worldgen flower bush patch",
                () -> { selectTabComponent(entitiesWorldgenTab); entitiesWorldgenTab.selectWorldgenBlockPatchMode(); }));
        cmds.add(new CommandPaletteDialog.CommandItem(subCat, I18n.pick("Одежда и Броня (Wearable)", "Wearable & Armor"), "wearable armor clothes warmth protection",
                () -> { selectTabComponent(wearableVariantTab); wearableVariantTab.selectSubTab(0); }));
        cmds.add(new CommandPaletteDialog.CommandItem(subCat, I18n.pick("Матрица *ByType (варианты)", "*ByType Variant Matrix"), "bytype variant matrix shapeByType texturesByType",
                () -> { selectTabComponent(wearableVariantTab); wearableVariantTab.selectSubTab(1); }));
        cmds.add(new CommandPaletteDialog.CommandItem(subCat, I18n.pick("Свойства мира (worldproperties)", "World Properties"), "worldproperties wood metal rock variants",
                () -> { selectTabComponent(advancedWorldgenTab); advancedWorldgenTab.selectSubTab(0); }));
        cmds.add(new CommandPaletteDialog.CommandItem(subCat, I18n.pick("Генератор деревьев (treegen)", "Tree Generator"), "treegen tree trunk branch leaves",
                () -> { selectTabComponent(advancedWorldgenTab); advancedWorldgenTab.selectSubTab(1); }));
        cmds.add(new CommandPaletteDialog.CommandItem(subCat, I18n.pick("Схематики (schematics)", "Schematics Inspector"), "schematics slice blueprint",
                () -> { selectTabComponent(advancedWorldgenTab); advancedWorldgenTab.selectSubTab(2); }));
        cmds.add(new CommandPaletteDialog.CommandItem(subCat, I18n.pick("Структуры, деревни и подземелья", "Structures, Villages & Dungeons"), "structures storystructures villages tileddungeons",
                () -> { selectTabComponent(advancedWorldgenTab); advancedWorldgenTab.selectSubTab(3); }));
        cmds.add(new CommandPaletteDialog.CommandItem(subCat, I18n.pick("Рельеф, пласты и слои (Terrain)", "Landforms, RockStrata & BlockLayers"), "landforms geologicprovinces rockstrata blocklayers global",
                () -> { selectTabComponent(advancedWorldgenTab); advancedWorldgenTab.selectSubTab(4); }));
        cmds.add(new CommandPaletteDialog.CommandItem(subCat, I18n.pick("Паттерны погоды (weatherpatterns)", "Weather Patterns"), "weather patterns clouds fog rain",
                () -> { selectTabComponent(weatherClimateTab); weatherClimateTab.selectSubTab(0); }));
        cmds.add(new CommandPaletteDialog.CommandItem(subCat, I18n.pick("Погодные события и грозы", "Weather Events & Lightning"), "weatherevents storm hail lightning",
                () -> { selectTabComponent(weatherClimateTab); weatherClimateTab.selectSubTab(1); }));
        cmds.add(new CommandPaletteDialog.CommandItem(subCat, I18n.pick("Паттерны ветра (windpatterns)", "Wind Patterns"), "windpatterns wind noise",
                () -> { selectTabComponent(weatherClimateTab); weatherClimateTab.selectSubTab(2); }));
        cmds.add(new CommandPaletteDialog.CommandItem(subCat, I18n.pick("Погода и разломы (riftweather)", "Weather & Rift Weather"), "weather riftweather temporal snow",
                () -> { selectTabComponent(weatherClimateTab); weatherClimateTab.selectSubTab(3); }));
        cmds.add(new CommandPaletteDialog.CommandItem(subCat, I18n.pick("Цветовые карты и пресеты", "ColorMaps & ColorPresets"), "colormaps colorpresets argb color",
                () -> { selectTabComponent(weatherClimateTab); weatherClimateTab.selectSubTab(4); }));
        cmds.add(new CommandPaletteDialog.CommandItem(subCat, I18n.pick("2D→3D Экструдер спрайтов (PNG→Shape)", "2D→3D Sprite Extruder"), "extrude png sprite 3d shape voxel",
                () -> { selectTabComponent(shapeStudioTab); shapeStudioTab.selectSubTab(0); }));
        cmds.add(new CommandPaletteDialog.CommandItem(subCat, I18n.pick("3D Анимации и ключевые кадры", "3D Shape Animations"), "animations keyframes shape 3d",
                () -> { selectTabComponent(shapeStudioTab); shapeStudioTab.selectSubTab(1); }));
        cmds.add(new CommandPaletteDialog.CommandItem(subCat, I18n.pick("Звуки и музыка (OGG/WAV)", "Sounds & Music (OGG/WAV)"), "sounds music audio ogg wav",
                () -> { selectTabComponent(mediaShadersTab); mediaShadersTab.selectSubTab(0); }));
        cmds.add(new CommandPaletteDialog.CommandItem(subCat, I18n.pick("Шейдеры GLSL (shaders/)", "GLSL Shaders"), "shaders vsh fsh glsl shaderincludes",
                () -> { selectTabComponent(mediaShadersTab); mediaShadersTab.selectSubTab(1); }));
        cmds.add(new CommandPaletteDialog.CommandItem(subCat, I18n.pick("GUI-диалоги (dialog/)", "GUI Dialogs"), "dialog gui json",
                () -> { selectTabComponent(mediaShadersTab); mediaShadersTab.selectSubTab(2); }));
        cmds.add(new CommandPaletteDialog.CommandItem(subCat, I18n.pick("SVG-иконки и шрифты", "SVG Icons & Fonts"), "svg icons fonts ttf otf",
                () -> { selectTabComponent(mediaShadersTab); mediaShadersTab.selectSubTab(3); }));
        cmds.add(new CommandPaletteDialog.CommandItem(subCat, I18n.pick("Справочник и Лор (handbook/lore)", "Handbook & Lore"), "handbook lore guide scroll",
                () -> { selectTabComponent(narrativeTradeTab); narrativeTradeTab.selectSubTab(0); }));
        cmds.add(new CommandPaletteDialog.CommandItem(subCat, I18n.pick("Списки торговцев (tradelists)", "Trader Trade Lists"), "tradelists trader villager buy sell",
                () -> { selectTabComponent(narrativeTradeTab); narrativeTradeTab.selectSubTab(1); }));
        cmds.add(new CommandPaletteDialog.CommandItem(subCat, I18n.pick("Диалоги NPC (dialogue)", "NPC Dialogues"), "dialogue npc talk trigger",
                () -> { selectTabComponent(narrativeTradeTab); narrativeTradeTab.selectSubTab(2); }));
        cmds.add(new CommandPaletteDialog.CommandItem(subCat, I18n.pick("Активности NPC (activitycollections)", "NPC Activities"), "activitycollections npc schedule",
                () -> { selectTabComponent(narrativeTradeTab); narrativeTradeTab.selectSubTab(3); }));
        cmds.add(new CommandPaletteDialog.CommandItem(subCat, I18n.pick("Классы и перки (characterclasses/traits)", "Character Classes & Traits"), "characterclasses traits class perk",
                () -> { selectTabComponent(gameConfigsTab); gameConfigsTab.selectSubTab(0); }));
        cmds.add(new CommandPaletteDialog.CommandItem(subCat, I18n.pick("Вкладки креатива, теги, ремапы", "Creative Tabs, Tags & Remaps"), "creativetabs preloaded-tags remaps remapentities",
                () -> { selectTabComponent(gameConfigsTab); gameConfigsTab.selectSubTab(1); }));
        cmds.add(new CommandPaletteDialog.CommandItem(subCat, I18n.pick("General, Farming, Pie Crusts", "General, Farming & Pies"), "general farming pietopcrusttypes",
                () -> { selectTabComponent(gameConfigsTab); gameConfigsTab.selectSubTab(2); }));
        cmds.add(new CommandPaletteDialog.CommandItem(subCat, I18n.pick("Спавны в шторм (mobextraspawns)", "Mob Extra Spawns"), "mobextraspawns storm rare devastation",
                () -> { selectTabComponent(gameConfigsTab); gameConfigsTab.selectSubTab(3); }));
        cmds.add(new CommandPaletteDialog.CommandItem(subCat, I18n.pick("Сераф и аксессуары NPC", "Seraph Parts & Accessories"), "seraphskinnableparts traderaccessories villageraccessories",
                () -> { selectTabComponent(gameConfigsTab); gameConfigsTab.selectSubTab(4); }));

        String actCat = I18n.pick("Действие", "Action");
        cmds.add(new CommandPaletteDialog.CommandItem(actCat, I18n.t("btn.newMod"), "new create mod", this::onNewMod));
        cmds.add(new CommandPaletteDialog.CommandItem(actCat, I18n.t("btn.openMod"), "open mod folder", this::onOpenMod));
        cmds.add(new CommandPaletteDialog.CommandItem(actCat, I18n.t("btn.newItem"), "new item preset", this::onNewItem));
        cmds.add(new CommandPaletteDialog.CommandItem(actCat, I18n.t("btn.saveItem"), "save item", this::onSaveItem));
        cmds.add(new CommandPaletteDialog.CommandItem(actCat, I18n.t("btn.vanilla"), "vanilla browser assets", () -> vanillaBtn.doClick()));
        cmds.add(new CommandPaletteDialog.CommandItem(actCat, I18n.pick("Показать/скрыть 3D-панель", "Toggle 3D Preview Dock"), "3d preview dock",
                () -> setRightPreviewVisible(!previewDockOpen)));
        cmds.add(new CommandPaletteDialog.CommandItem(actCat, I18n.t("btn.validate"), "validate check problems",
                () -> { runValidation(); selectTabComponent(problemsTab); }));
        cmds.add(new CommandPaletteDialog.CommandItem(actCat, I18n.t("btn.exportZip"), "export zip", () -> exportActiveModZip(this)));
        cmds.add(new CommandPaletteDialog.CommandItem(actCat, I18n.t("btn.deploy"), "deploy mods game", () -> deployActiveModToGame(this)));
        cmds.add(new CommandPaletteDialog.CommandItem(actCat, I18n.t("btn.tutorial"), "tutorial help guide", () -> {
            if (ModelCreator.Instance != null) ModelCreator.Instance.setGlassPane(tutorialPanel);
            tutorialPanel.start();
        }));

        CommandPaletteDialog.showDialog(this, cmds);
    }

    private void setRightPreviewVisible(boolean visible) {
        previewDockOpen = visible;
        preview3DPanel.setVisible(visible);
        if (visible) {
            outerSplit.setDividerSize(6);
            loadItemShapeInto3D(currentItem, true);
            preview3DPanel.refreshPreview();
            SwingUtilities.invokeLater(this::updateResponsivePreviewWidth);
        } else {
            outerSplit.setDividerSize(0);
        }
        outerSplit.revalidate();
        outerSplit.repaint();
    }

    /**
     * Responsive right-side 3D preview width scaling proportionally with window width (28%-34%).
     */
    private void updateResponsivePreviewWidth() {
        if (!previewDockOpen || outerSplit == null) return;
        int totalW = outerSplit.getWidth();
        if (totalW <= 400) return;
        int previewW = Math.max(260, Math.min(520, (int) Math.round(totalW * 0.31)));
        outerSplit.setDividerLocation(Math.max(580, totalW - previewW));
        preview3DPanel.refreshPreview();
    }

    private void handleExternalAssetPicked(ModAssetCatalog.CatalogEntry entry) {
        if (entry == null) return;
        ModWorkspace ws = ModStudioContext.getActiveWorkspace();
        if (ws == null) return;
        if (ws.ensureExternalDependency(entry.modId(), entry.modVersion())) {
            modInfoTab.loadFromWorkspace();
            statusBar.setText(I18n.pick(
                    "Автоматически добавлена зависимость мода в modinfo.json: ",
                    "Auto-added mod dependency to modinfo.json: ")
                    + entry.modId() + (entry.modVersion().isBlank() ? "" : " (" + entry.modVersion() + ")"));
        }
    }

    private JPanel buildLiveJsonTab() {
        JPanel p = new JPanel(new BorderLayout(6, 6));
        p.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        liveJsonArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        p.add(new JScrollPane(liveJsonArea), BorderLayout.CENTER);

        JPanel btns = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 2));
        JButton applyJsonBtn = new JButton(I18n.pick("Применить JSON к форме", "Apply JSON to Form"));
        JButton formatBtn = new JButton(I18n.pick("Форматировать", "Format JSON"));
        applyJsonBtn.addActionListener(e -> applyRawJsonToItem());
        formatBtn.addActionListener(e -> {
            try {
                JsonObject obj = VsJson.parseObject(liveJsonArea.getText());
                liveJsonArea.setText(VsJson.formatPretty(obj));
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(this, "Invalid JSON: " + ex.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
            }
        });
        btns.add(applyJsonBtn);
        btns.add(formatBtn);
        p.add(btns, BorderLayout.SOUTH);
        return p;
    }

    private JPanel buildStatusBar() {
        JPanel p = new JPanel(new BorderLayout());
        p.setBorder(BorderFactory.createEmptyBorder(2, 8, 4, 8));
        p.add(statusBar, BorderLayout.WEST);
        return p;
    }

    private void onNewMod() {
        ModWorkspace ws = ModDialogs.showNewModDialog(this);
        if (ws != null) {
            ModStudioContext.setActiveWorkspace(ws);
            ModAssetCatalog.getInstance().refreshAsync();
            refreshWorkspaceTree();
            modInfoTab.loadFromWorkspace();
            statusBar.setText(I18n.pick("Создан мод: ", "Created mod: ") + ws.getRootDir());
        }
    }

    private void onOpenMod() {
        ModWorkspace current = ModStudioContext.getActiveWorkspace();
        ModWorkspace ws = ModDialogs.showOpenModDialog(this, current != null ? current.getRootDir() : null);
        if (ws != null) {
            ModStudioContext.setActiveWorkspace(ws);
            ModAssetCatalog.getInstance().refreshAsync();
            refreshWorkspaceTree();
            modInfoTab.loadFromWorkspace();
            statusBar.setText(I18n.pick("Открыт мод: ", "Opened mod: ") + ws.getRootDir());
        }
    }

    private void onNewItem() {
        ModWorkspace ws = ModStudioContext.getActiveWorkspace();
        if (ws == null) {
            int r = JOptionPane.showConfirmDialog(this,
                    I18n.pick("Мод ещё не открыт. Создать новый мод сейчас?", "No mod workspace open. Create a new mod now?"),
                    "Mod Studio", JOptionPane.YES_NO_OPTION);
            if (r == JOptionPane.YES_OPTION) {
                onNewMod();
                ws = ModStudioContext.getActiveWorkspace();
            }
            if (ws == null) return;
        }
        ItemDocument created = ModDialogs.showNewItemDialog(this, ws);
        if (created != null) {
            currentItem = created;
            itemDirty = false;
            loadItemIntoTabs(currentItem);
            refreshWorkspaceTree();
            selectTabComponent(generalTab);
            statusBar.setText(I18n.pick("Создан предмет: ", "Created item: ") + created.getCode());
        }
    }

    private void onSaveItem() {
        applyTabsToItem();
        ModWorkspace ws = ModStudioContext.getActiveWorkspace();
        Path target = currentItem.getFilePath();
        if (target == null) {
            if (ws != null && !currentItem.getCode().isBlank()) {
                target = ws.getItemTypesDir().resolve(currentItem.getCode() + ".json");
            } else {
                JFileChooser fc = new JFileChooser(".");
                fc.setSelectedFile(new File((currentItem.getCode().isBlank() ? "item" : currentItem.getCode()) + ".json"));
                if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
                target = fc.getSelectedFile().toPath();
            }
        }
        try {
            currentItem.save(target);
            itemDirty = false;
            refreshWorkspaceTree();
            statusBar.setText(I18n.pick("Предмет сохранён: ", "Saved item: ") + target.getFileName());
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Save failed: " + ex.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void onItemFormChanged() {
        if (syncingJson) return;
        applyTabsToItem();
        itemDirty = true;
        refreshLiveJsonText();
        updateItemTabHighlights();
    }

    private void applyTabsToItem() {
        generalTab.applyTo(currentItem);
        visualsTab.applyTo(currentItem);
        transformsTab.applyTo(currentItem);
        combatTab.applyTo(currentItem);
        survivalTab.applyTo(currentItem);
        behaviorsTab.applyTo(currentItem);
        wearableVariantTab.applyTo(currentItem);
    }

    private void loadItemIntoTabs(ItemDocument doc) {
        syncingJson = true;
        try {
            generalTab.loadFrom(doc);
            visualsTab.loadFrom(doc);
            transformsTab.loadFrom(doc);
            combatTab.loadFrom(doc);
            survivalTab.loadFrom(doc);
            behaviorsTab.loadFrom(doc);
            wearableVariantTab.loadFrom(doc);
            langTab.loadForItem(doc);
            refreshLiveJsonText();
        } finally {
            syncingJson = false;
        }
        updateItemTabHighlights();
    }

    public void loadItemForTest(ItemDocument doc) {
        currentItem = doc != null ? doc : new ItemDocument();
        loadItemIntoTabs(currentItem);
    }

    public Color getItemTabForeground(Component tabComp) {
        if (sectionPanes.isEmpty()) return null;
        JTabbedPane itemPane = sectionPanes.get(0);
        int idx = itemPane.indexOfComponent(tabComp);
        return idx >= 0 ? itemPane.getForegroundAt(idx) : null;
    }

    public Component getCombatTabForTest() { return combatTab; }
    public Component getSurvivalTabForTest() { return survivalTab; }
    public Component getWearableTabForTest() { return wearableVariantTab; }

    private void updateItemTabHighlights() {
        if (sectionPanes.isEmpty() || currentItem == null) return;
        JTabbedPane itemPane = sectionPanes.get(0);
        JsonObject root = currentItem.getRoot();
        String cls = currentItem.getItemClass() == null ? "" : currentItem.getItemClass().trim().toLowerCase(Locale.ROOT);

        boolean combatRelevant = COMBAT_TOOL_CLASSES.contains(cls) || hasAnyKeyOrByType(root, COMBAT_ROOT_KEYS);
        boolean survivalRelevant = SURVIVAL_CLASSES.contains(cls) || hasAnyKeyOrByType(root, SURVIVAL_ROOT_KEYS);
        boolean wearableRelevant = "itemwearable".equals(cls)
                || hasNonEmptyKey(root, "variantgroups")
                || !VariantMatrixHelper.listByTypeProperties(root).isEmpty()
                || hasAnyAttributeKey(root, WEARABLE_ATTR_KEYS);
        boolean behaviorsRelevant = hasNonEmptyKey(root, "behaviors") || hasNonEmptyKey(root, "attributes");

        applySpecializedTabStyle(itemPane, combatTab, combatRelevant,
                I18n.pick("Активно: подходит классу предмета или содержит боевые/инструментальные свойства",
                        "Active: matches item class or contains tool/combat properties"),
                I18n.pick("Не используется для этого предмета", "Not currently used by this item"));
        applySpecializedTabStyle(itemPane, survivalTab, survivalRelevant,
                I18n.pick("Активно: подходит классу предмета или содержит свойства еды/хранения/плавки",
                        "Active: matches item class or contains food/storage/smelting properties"),
                I18n.pick("Не используется для этого предмета", "Not currently used by this item"));
        applySpecializedTabStyle(itemPane, wearableVariantTab, wearableRelevant,
                I18n.pick("Активно: одежда/броня, варианты или *ByType переопределения",
                        "Active: wearable/armor, variant groups, or *ByType overrides"),
                I18n.pick("Не используется для этого предмета", "Not currently used by this item"));
        applySpecializedTabStyle(itemPane, behaviorsTab, behaviorsRelevant,
                I18n.pick("Активно: заданы behaviors или attributes",
                        "Active: behaviors or attributes are configured"),
                I18n.pick("Не используется для этого предмета", "Not currently used by this item"));

        for (Component core : new Component[]{generalTab, visualsTab, transformsTab, langTab}) {
            int idx = itemPane.indexOfComponent(core);
            if (idx >= 0) {
                itemPane.setForegroundAt(idx, VsTheme.TEXT_PRIMARY);
            }
        }
    }

    private static void applySpecializedTabStyle(
            JTabbedPane pane,
            Component tabComp,
            boolean relevant,
            String activeTip,
            String unusedTip
    ) {
        int idx = pane.indexOfComponent(tabComp);
        if (idx < 0) return;
        pane.setForegroundAt(idx, relevant ? TAB_HIGHLIGHT_COLOR : TAB_DIM_COLOR);
        pane.setToolTipTextAt(idx, relevant ? activeTip : unusedTip);
    }

    private static boolean hasAnyKeyOrByType(JsonObject root, Set<String> baseKeys) {
        if (root == null) return false;
        for (String key : root.keySet()) {
            String low = key.toLowerCase(Locale.ROOT);
            if (baseKeys.contains(low)) return true;
            if (low.endsWith("bytype")) {
                String stem = low.substring(0, low.length() - 6);
                if (baseKeys.contains(stem)) return true;
            }
        }
        return false;
    }

    private static boolean hasNonEmptyKey(JsonObject root, String key) {
        if (root == null || !root.has(key)) return false;
        JsonElement el = root.get(key);
        if (el == null || el.isJsonNull()) return false;
        if (el.isJsonArray()) return !el.getAsJsonArray().isEmpty();
        if (el.isJsonObject()) return !el.getAsJsonObject().isEmpty();
        return true;
    }

    private static boolean hasAnyAttributeKey(JsonObject root, Set<String> attrKeys) {
        if (root == null) return false;
        JsonObject attrs = VsJson.getObject(root, "attributes");
        if (attrs == null) return false;
        for (String key : attrs.keySet()) {
            String low = key.toLowerCase(Locale.ROOT);
            if (attrKeys.contains(low)) return true;
            if (low.endsWith("bytype") && attrKeys.contains(low.substring(0, low.length() - 6))) {
                return true;
            }
        }
        return false;
    }

    private void refreshLiveJsonText() {
        liveJsonArea.setText(currentItem.toPrettyJson());
        liveJsonArea.setCaretPosition(0);
    }

    private void applyRawJsonToItem() {
        try {
            JsonObject parsed = VsJson.parseObject(liveJsonArea.getText());
            currentItem.replaceRoot(parsed);
            loadItemIntoTabs(currentItem);
            itemDirty = true;
            statusBar.setText(I18n.pick("JSON применён к форме (все кастомные поля сохранены).", "JSON applied to form (all custom fields preserved)."));
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "JSON parse error: " + ex.getMessage(), "JSON Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void refreshWorkspaceTree() {
        treeRoot.removeAllChildren();
        ModWorkspace ws = ModStudioContext.getActiveWorkspace();
        if (ws == null) {
            treeRoot.setUserObject(I18n.pick("(Мод не открыт)", "(No mod opened)"));
            workspaceBadge.setText(I18n.pick("Мод не открыт", "No mod opened"));
            treeModel.reload();
            return;
        }

        treeRoot.setUserObject(ws.getModId() + " (" + ws.getModInfo().getVersion() + ")");
        workspaceBadge.setText(ws.getModInfo().getName() + " [" + ws.getModId() + " v" + ws.getModInfo().getVersion() + "]");

        Path modInfoPath = ws.getRootDir().resolve("modinfo.json");
        if (Files.isRegularFile(modInfoPath)) {
            treeRoot.add(new DefaultMutableTreeNode(new AssetNode("modinfo.json", modInfoPath, "modinfo")));
        }

        addCategory(treeRoot, "itemtypes", ws.listItemTypes(), ws.getItemTypesDir(), "item");
        addCategory(treeRoot, "blocktypes", ws.listBlockTypes(), ws.getBlockTypesDir(), "block");
        addCategory(treeRoot, "shapes (3D)", ws.listShapes(), ws.getShapesDir(), "shape");
        addCategory(treeRoot, "textures", ws.listTextures(), ws.getTexturesDir(), "texture");
        addCategory(treeRoot, "recipes/grid", ws.listGridRecipes(), ws.getGridRecipesDir(), "recipe");
        addCategory(treeRoot, "recipes/knapping", ws.listKnappingRecipes(), ws.getKnappingRecipesDir(), "knapping");
        addCategory(treeRoot, "recipes/smithing", ws.listSmithingRecipes(), ws.getSmithingRecipesDir(), "smithing");
        addCategory(treeRoot, "recipes/clayforming", ws.listClayformingRecipes(), ws.getClayformingRecipesDir(), "clayforming");
        addCategory(treeRoot, "recipes/alloy", ws.listAlloyRecipes(), ws.getAlloyRecipesDir(), "alloy");
        addCategory(treeRoot, "recipes/barrel", ws.listBarrelRecipes(), ws.getBarrelRecipesDir(), "barrel");
        addCategory(treeRoot, "recipes/cooking", ws.listCookingRecipes(), ws.getCookingRecipesDir(), "cooking");
        addCategory(treeRoot, "patches", ws.listPatches(), ws.getPatchesDir(), "patch");
        addCategory(treeRoot, "entities", ws.listEntities(), ws.getEntitiesDir(), "entity");
        addCategory(treeRoot, "worldgen/deposits", ws.listDeposits(), ws.getDepositsDir(), "deposit");
        addCategory(treeRoot, "worldgen/blockpatches", ws.listBlockPatches(), ws.getBlockPatchesDir(), "blockpatch");

        // Extended Vintage Story asset categories (shown when non-empty to keep tree clean)
        addCategoryIfNotEmpty(treeRoot, "worldproperties", ws.listWorldProperties(), ws.getWorldPropertiesDir(), "worldprop");
        addCategoryIfNotEmpty(treeRoot, "worldgen/treegen", ws.listTreeGenFiles(), ws.getTreeGenDir(), "advworldgen");
        addCategoryIfNotEmpty(treeRoot, "worldgen/schematics", ws.listSchematicFiles(), ws.getSchematicsDir(), "advworldgen");
        addCategoryIfNotEmpty(treeRoot, "worldgen (configs)", ws.listTopLevelWorldgenFiles(), ws.getWorldgenDir(), "advworldgen");

        addCategoryIfNotEmpty(treeRoot, "config/handbook", ws.listHandbookFiles(), ws.getHandbookDir(), "narrative");
        addCategoryIfNotEmpty(treeRoot, "config/lore", ws.listLoreFiles(), ws.getLoreDir(), "narrative");
        addCategoryIfNotEmpty(treeRoot, "config/tradelists", ws.listTradeListFiles(), ws.getTradeListsDir(), "narrative");
        addCategoryIfNotEmpty(treeRoot, "config/dialogue", ws.listDialogueFiles(), ws.getDialogueDir(), "narrative");
        addCategoryIfNotEmpty(treeRoot, "config/activitycollections", ws.listActivityCollectionFiles(), ws.getActivityCollectionsDir(), "narrative");
        addCategoryIfNotEmpty(treeRoot, "config/weatherpatterns", ws.listWeatherPatternFiles(), ws.getWeatherPatternsDir(), "weather");
        addCategoryIfNotEmpty(treeRoot, "config/weatherevents", ws.listWeatherEventFiles(), ws.getWeatherEventsDir(), "weather");
        addCategoryIfNotEmpty(treeRoot, "config/windpatterns", ws.listWindPatternFiles(), ws.getWindPatternsDir(), "weather");
        addCategoryIfNotEmpty(treeRoot, "config (*.json)", ws.listTopLevelConfigFiles(), ws.getConfigDir(), "config");

        addCategoryIfNotEmpty(treeRoot, "sounds", ws.listSounds(), ws.getSoundsDir(), "media");
        addCategoryIfNotEmpty(treeRoot, "music", ws.listMusic(), ws.getMusicDir(), "media");
        addCategoryIfNotEmpty(treeRoot, "shaders", ws.listShaders(), ws.getShadersDir(), "media");
        addCategoryIfNotEmpty(treeRoot, "shaderincludes", ws.listShaderIncludes(), ws.getShaderIncludesDir(), "media");
        addCategoryIfNotEmpty(treeRoot, "dialog", ws.listDialogFiles(), ws.getDialogDir(), "media");
        addCategoryIfNotEmpty(treeRoot, "textures/icons (.svg)", ws.listSvgIcons(), ws.getTextureIconsDir(), "media");
        addCategoryIfNotEmpty(treeRoot, "fonts", ws.listFonts(), ws.getFontsDir(), "media");

        Path srcDir = ws.getRootDir().resolve("src");
        if (Files.isDirectory(srcDir)) {
            List<Path> csharpFiles = new java.util.ArrayList<>();
            try (var stream = Files.walk(srcDir)) {
                stream.filter(Files::isRegularFile)
                        .filter(p -> {
                            Path relPath = srcDir.relativize(p);
                            for (int i = 0; i < relPath.getNameCount() - 1; i++) {
                                String seg = relPath.getName(i).toString().toLowerCase();
                                if ("bin".equals(seg) || "obj".equals(seg)) return false;
                            }
                            String rel = relPath.toString().replace('\\', '/').toLowerCase();
                            return rel.endsWith(".cs") || rel.endsWith(".csproj");
                        })
                        .sorted()
                        .forEach(csharpFiles::add);
            } catch (Exception ignored) {
            }
            if (!csharpFiles.isEmpty()) {
                addCategory(treeRoot, "src (C#)", csharpFiles, srcDir, "csharp");
            }
        }

        DefaultMutableTreeNode langNode = new DefaultMutableTreeNode("lang");
        List<Path> langFiles = ws.listLangFiles();
        for (Path lf : langFiles) {
            langNode.add(new DefaultMutableTreeNode(new AssetNode(lf.getFileName().toString(), lf, "lang")));
        }
        treeRoot.add(langNode);

        Path gameLangDir = ws.getRootDir().resolve("assets").resolve("game").resolve("lang");
        if (Files.isDirectory(gameLangDir)) {
            List<Path> gameLangFiles = new ArrayList<>();
            try (var stream = Files.list(gameLangDir)) {
                stream.filter(Files::isRegularFile)
                        .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".json"))
                        .sorted()
                        .forEach(gameLangFiles::add);
            } catch (Exception ignored) {
            }
            if (!gameLangFiles.isEmpty()) {
                addCategory(treeRoot, "lang (game)", gameLangFiles, gameLangDir, "lang");
            }
        }

        treeModel.reload();
        for (int i = 0; i < workspaceTree.getRowCount(); i++) {
            workspaceTree.expandRow(i);
        }
        visualsTab.refreshWorkspaceChoices();
        modInfoTab.loadFromWorkspace();
        textureStudioTab.refreshTextureList();
        csharpStudioTab.refreshFiles();
        advancedWorldgenTab.refreshFromWorkspace();
        weatherClimateTab.refreshFromWorkspace();
        shapeStudioTab.refreshFromWorkspace();
        mediaShadersTab.refreshFromWorkspace();
        narrativeTradeTab.refreshFromWorkspace();
        gameConfigsTab.refreshFromWorkspace();
        globalLangTab.refreshFromWorkspace();
    }

    private void addCategoryIfNotEmpty(DefaultMutableTreeNode parent, String title, List<Path> files, Path baseDir, String kind) {
        if (files == null || files.isEmpty()) return;
        addCategory(parent, title, files, baseDir, kind);
    }

    private void addCategory(DefaultMutableTreeNode parent, String title, List<Path> files, Path baseDir, String kind) {
        DefaultMutableTreeNode cat = new DefaultMutableTreeNode(title + " (" + files.size() + ")");
        for (Path f : files) {
            String rel = baseDir.relativize(f).toString().replace('\\', '/');
            cat.add(new DefaultMutableTreeNode(new AssetNode(rel, f, kind)));
        }
        parent.add(cat);
    }

    private void onTreeNodeActivated() {
        TreePath sel = workspaceTree.getSelectionPath();
        if (sel == null) return;
        DefaultMutableTreeNode node = (DefaultMutableTreeNode) sel.getLastPathComponent();
        if (!(node.getUserObject() instanceof AssetNode asset)) return;

        switch (asset.kind()) {
            case "modinfo" -> {
                modInfoTab.loadFromWorkspace();
                selectTabComponent(modInfoTab);
            }
            case "item" -> {
                try {
                    currentItem = ItemDocument.load(asset.path());
                    itemDirty = false;
                    loadItemIntoTabs(currentItem);
                    loadItemShapeInto3D(currentItem, true);
                    selectTabComponent(generalTab);
                    statusBar.setText(I18n.pick("Открыт предмет: ", "Opened item: ") + asset.label());
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(this, "Failed to open item: " + ex.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
                }
            }
            case "shape" -> {
                if (ModelCreator.Instance != null) {
                    ModelCreator.Instance.LoadFile(asset.path().toString());
                    ModelCreator.Instance.switchToModelCreator();
                    statusBar.setText(I18n.pick("Модель загружена в 3D-редактор: ", "Loaded into 3D viewport: ") + asset.label());
                }
            }
            case "recipe" -> {
                recipeTab.loadRecipeFile(asset.path());
                selectTabComponent(recipeTab);
                statusBar.setText(I18n.pick("Открыт рецепт: ", "Opened recipe: ") + asset.label());
            }
            case "knapping" -> {
                voxelRecipeTab.loadRecipeFile(asset.path(), VoxelRecipeDocument.Kind.KNAPPING);
                selectTabComponent(voxelRecipeTab);
                statusBar.setText(I18n.pick("Открыт рецепт отколки: ", "Opened knapping recipe: ") + asset.label());
            }
            case "smithing" -> {
                voxelRecipeTab.loadRecipeFile(asset.path(), VoxelRecipeDocument.Kind.SMITHING);
                selectTabComponent(voxelRecipeTab);
                statusBar.setText(I18n.pick("Открыт рецепт ковки: ", "Opened smithing recipe: ") + asset.label());
            }
            case "clayforming" -> {
                voxelRecipeTab.loadRecipeFile(asset.path(), VoxelRecipeDocument.Kind.CLAYFORMING);
                selectTabComponent(voxelRecipeTab);
                statusBar.setText(I18n.pick("Открыт рецепт лепки: ", "Opened clayforming recipe: ") + asset.label());
            }
            case "block" -> {
                blockEditorTab.openBlockFile(asset.path());
                selectTabComponent(blockEditorTab);
                statusBar.setText(I18n.pick("Открыт блок: ", "Opened block: ") + asset.label());
            }
            case "alloy" -> {
                specialRecipesTab.openAlloyFile(asset.path());
                selectTabComponent(specialRecipesTab);
                statusBar.setText(I18n.pick("Открыт рецепт сплава: ", "Opened alloy recipe: ") + asset.label());
            }
            case "barrel" -> {
                specialRecipesTab.openBarrelFile(asset.path());
                selectTabComponent(specialRecipesTab);
                statusBar.setText(I18n.pick("Открыт рецепт бочки: ", "Opened barrel recipe: ") + asset.label());
            }
            case "cooking" -> {
                specialRecipesTab.openCookingFile(asset.path());
                selectTabComponent(specialRecipesTab);
                statusBar.setText(I18n.pick("Открыт рецепт котелка: ", "Opened cooking recipe: ") + asset.label());
            }
            case "patch" -> {
                patchEditorTab.openPatchFile(asset.path());
                selectTabComponent(patchEditorTab);
                statusBar.setText(I18n.pick("Открыт JSON-патч: ", "Opened JSON patch: ") + asset.label());
            }
            case "entity" -> {
                entitiesWorldgenTab.openEntityFile(asset.path());
                selectTabComponent(entitiesWorldgenTab);
                statusBar.setText(I18n.pick("Открыта сущность: ", "Opened entity: ") + asset.label());
            }
            case "deposit" -> {
                entitiesWorldgenTab.openDepositFile(asset.path());
                selectTabComponent(entitiesWorldgenTab);
                statusBar.setText(I18n.pick("Открыта рудная жила: ", "Opened ore deposit: ") + asset.label());
            }
            case "blockpatch" -> {
                entitiesWorldgenTab.openBlockPatchFile(asset.path());
                selectTabComponent(entitiesWorldgenTab);
                statusBar.setText(I18n.pick("Открыт патч блоков: ", "Opened blockpatch: ") + asset.label());
            }
            case "csharp" -> {
                csharpStudioTab.openSourceFile(asset.path());
                selectTabComponent(csharpStudioTab);
                statusBar.setText(I18n.pick("Открыт C# файл: ", "Opened C# file: ") + asset.label());
            }
            case "lang" -> {
                globalLangTab.openFile(asset.path());
                selectTabComponent(globalLangTab);
                statusBar.setText(I18n.pick("Открыт файл локализации: ", "Opened lang file: ") + asset.label());
            }
            case "worldprop", "advworldgen" -> {
                advancedWorldgenTab.openFile(asset.path());
                selectTabComponent(advancedWorldgenTab);
                statusBar.setText(I18n.pick("Открыт файл генерации мира: ", "Opened worldgen asset: ") + asset.label());
            }
            case "weather" -> {
                weatherClimateTab.openFile(asset.path());
                selectTabComponent(weatherClimateTab);
                statusBar.setText(I18n.pick("Открыт файл погоды/климата: ", "Opened weather/climate asset: ") + asset.label());
            }
            case "narrative" -> {
                narrativeTradeTab.openFile(asset.path());
                selectTabComponent(narrativeTradeTab);
                statusBar.setText(I18n.pick("Открыт нарратив/торговля: ", "Opened narrative/trade asset: ") + asset.label());
            }
            case "config" -> {
                String fn = asset.path().getFileName().toString().toLowerCase();
                if (fn.equals("weather.json") || fn.equals("riftweather.json")
                        || fn.equals("colormaps.json") || fn.equals("colorpresets.json")) {
                    weatherClimateTab.openFile(asset.path());
                    selectTabComponent(weatherClimateTab);
                } else {
                    gameConfigsTab.openFile(asset.path());
                    selectTabComponent(gameConfigsTab);
                }
                statusBar.setText(I18n.pick("Открыт конфиг: ", "Opened config: ") + asset.label());
            }
            case "media" -> {
                mediaShadersTab.openFile(asset.path());
                selectTabComponent(mediaShadersTab);
                statusBar.setText(I18n.pick("Открыт медиа/шейдер файл: ", "Opened media/shader file: ") + asset.label());
            }
            case "texture" -> {
                textureStudioTab.openTextureFile(asset.path());
                selectTabComponent(textureStudioTab);
                ModWorkspace ws = ModStudioContext.getActiveWorkspace();
                String assetPath = ws != null ? ws.toAssetPath(asset.path(), ws.getTexturesDir(), ".png") : asset.label();
                Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new java.awt.datatransfer.StringSelection(assetPath), null);
                statusBar.setText(I18n.pick("Текстура открыта в студии (путь скопирован): ", "Texture opened in Studio (path copied): ") + assetPath);
            }
        }
    }

    private void loadItemShapeInto3D(ItemDocument doc, boolean silent) {
        if (doc == null || ModelCreator.Instance == null) return;
        ModStudioContext.ensureDefaultGamePath();
        ModWorkspace ws = ModStudioContext.getActiveWorkspace();
        if (ws == null) return;

        // Avoid overwriting unsaved user edits in the 3D editor during automatic preview loads
        if (silent && ModelCreator.currentProject != null
                && ModelCreator.currentProject.needsSaving
                && !ModelCreator.currentProject.rootElements.isEmpty()) {
            return;
        }

        String shapeRef = doc.getEffectiveShapeRef();
        if (shapeRef.isBlank()) {
            if (!silent) {
                statusBar.setText(I18n.pick("У предмета не задан shape.base.", "Item has no shape.base configured."));
            }
            return;
        }

        Path resolved = ws.resolveAsset(shapeRef, "shapes", ".json");
        if (resolved == null || !Files.isRegularFile(resolved)) {
            if (!silent) {
                JOptionPane.showMessageDialog(this,
                        I18n.pick("Файл 3D-модели не найден: ", "3D shape file not found: ") + shapeRef
                                + "\n" + I18n.pick("Проверьте «Путь к игре Vintage Story» во вкладке «О моде».", "Check 'Vintage Story Game Path' in the Mod Info tab."));
            }
            return;
        }

        String resolvedStr = resolved.toString();
        if (ModelCreator.currentProject != null && resolvedStr.equals(ModelCreator.currentProject.filePath)) {
            if (preview3DPanel != null && previewDockOpen) {
                preview3DPanel.refreshPreview();
            }
            return;
        }
        ModelCreator.Instance.LoadFileForPreview(resolvedStr);
        statusBar.setText(I18n.pick("3D-модель загружена в вьюпорт: ", "3D model loaded in viewport: ") + shapeRef);
        if (preview3DPanel != null && previewDockOpen) {
            SwingUtilities.invokeLater(preview3DPanel::refreshPreview);
        }
    }

    private JPopupMenu buildWorkspaceTreePopupMenu() {
        JPopupMenu menu = new JPopupMenu();
        JMenuItem miOpen = new JMenuItem(I18n.pick("Открыть", "Open"));
        miOpen.addActionListener(e -> onTreeNodeActivated());
        JMenuItem miRename = new JMenuItem(I18n.pick("Переименовать…", "Rename…"));
        miRename.setActionCommand("rename");
        miRename.addActionListener(e -> onRenameSelectedTreeNode());
        JMenuItem miDuplicate = new JMenuItem(I18n.pick("Дублировать", "Duplicate"));
        miDuplicate.setActionCommand("duplicate");
        miDuplicate.addActionListener(e -> onDuplicateSelectedTreeNode());
        JMenuItem miReveal = new JMenuItem(I18n.pick("Показать в Проводнике", "Show in Explorer"));
        miReveal.addActionListener(e -> onRevealSelectedTreeNode());
        JMenuItem miDelete = new JMenuItem(I18n.pick("Удалить", "Delete"));
        miDelete.setActionCommand("delete");
        miDelete.addActionListener(e -> onDeleteSelectedTreeNode());

        menu.add(miOpen);
        menu.add(miRename);
        menu.add(miDuplicate);
        menu.add(miReveal);
        menu.addSeparator();
        menu.add(miDelete);
        return menu;
    }

    private static void updateTreePopupMenuState(JPopupMenu menu, AssetNode asset) {
        boolean protectedFile = "modinfo".equals(asset.kind())
                || (asset.path() != null && "modinfo.json".equalsIgnoreCase(asset.path().getFileName().toString()));
        for (Component c : menu.getComponents()) {
            if (c instanceof JMenuItem item) {
                String cmd = item.getActionCommand();
                if ("delete".equals(cmd) || "rename".equals(cmd) || "duplicate".equals(cmd)) {
                    item.setEnabled(!protectedFile);
                }
            }
        }
    }

    private AssetNode getSelectedAssetNode() {
        TreePath sel = workspaceTree.getSelectionPath();
        if (sel == null) return null;
        if (sel.getLastPathComponent() instanceof DefaultMutableTreeNode node
                && node.getUserObject() instanceof AssetNode asset) {
            return asset;
        }
        return null;
    }

    private boolean canDeleteSelectedNode() {
        AssetNode asset = getSelectedAssetNode();
        if (asset == null || asset.path() == null) return false;
        return !"modinfo".equals(asset.kind())
                && !"modinfo.json".equalsIgnoreCase(asset.path().getFileName().toString());
    }

    public static boolean deleteAssetFile(ModWorkspace ws, Path file) throws java.io.IOException {
        if (ws == null || file == null) return false;
        Path root = ws.getRootDir().toAbsolutePath().normalize();
        Path norm = file.toAbsolutePath().normalize();
        if (!norm.startsWith(root) || norm.equals(root)) {
            throw new IllegalArgumentException("File is outside active mod workspace: " + file);
        }
        if ("modinfo.json".equalsIgnoreCase(norm.getFileName().toString())) {
            return false;
        }
        return Files.deleteIfExists(norm);
    }

    public static Path renameAssetFile(ModWorkspace ws, Path file, String newFileName) throws java.io.IOException {
        if (ws == null || file == null) {
            throw new IllegalArgumentException("Workspace or file is null");
        }
        String trimmed = newFileName == null ? "" : newFileName.trim();
        if (trimmed.isEmpty() || trimmed.contains("/") || trimmed.contains("\\") || trimmed.contains("..")) {
            throw new IllegalArgumentException("Invalid file name: " + newFileName);
        }
        Path root = ws.getRootDir().toAbsolutePath().normalize();
        Path norm = file.toAbsolutePath().normalize();
        if (!norm.startsWith(root) || norm.getParent() == null) {
            throw new IllegalArgumentException("File is outside active mod workspace: " + file);
        }
        String oldName = norm.getFileName().toString();
        if ("modinfo.json".equalsIgnoreCase(oldName) || "modinfo.json".equalsIgnoreCase(trimmed)) {
            throw new IllegalArgumentException("modinfo.json cannot be renamed");
        }
        int dot = oldName.lastIndexOf('.');
        String finalName = (dot > 0 && !trimmed.contains(".")) ? (trimmed + oldName.substring(dot)) : trimmed;
        Path target = norm.getParent().resolve(finalName).toAbsolutePath().normalize();
        if (!target.startsWith(root)) {
            throw new IllegalArgumentException("Target path escapes workspace: " + target);
        }
        if (Files.exists(target)) {
            throw new java.nio.file.FileAlreadyExistsException(target.getFileName().toString());
        }
        return Files.move(norm, target);
    }

    private void onDeleteSelectedTreeNode() {
        ModWorkspace ws = ModStudioContext.getActiveWorkspace();
        AssetNode asset = getSelectedAssetNode();
        if (ws == null || asset == null || asset.path() == null) return;
        if ("modinfo".equals(asset.kind())
                || "modinfo.json".equalsIgnoreCase(asset.path().getFileName().toString())) {
            JOptionPane.showMessageDialog(this,
                    I18n.pick("Файл modinfo.json нельзя удалить.", "modinfo.json cannot be deleted."),
                    I18n.pick("Защита файла", "Protected File"),
                    JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        int confirm = JOptionPane.showConfirmDialog(
                this,
                I18n.pick("Удалить файл с диска?\n", "Delete file from disk?\n") + asset.label(),
                I18n.pick("Подтверждение удаления", "Confirm Delete"),
                JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE
        );
        if (confirm != JOptionPane.YES_OPTION) return;
        try {
            Path deletedPath = asset.path().toAbsolutePath().normalize();
            if (deleteAssetFile(ws, deletedPath)) {
                if (currentItem.getFilePath() != null
                        && deletedPath.equals(currentItem.getFilePath().toAbsolutePath().normalize())) {
                    currentItem = new ItemDocument();
                    itemDirty = false;
                    loadItemIntoTabs(currentItem);
                }
                refreshWorkspaceTree();
                ModAssetCatalog.getInstance().refreshAsync();
                statusBar.setText(I18n.pick("Файл удалён: ", "Deleted file: ") + asset.label());
            }
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this,
                    I18n.pick("Не удалось удалить файл: ", "Failed to delete file: ") + ex.getMessage(),
                    I18n.pick("Ошибка", "Error"),
                    JOptionPane.ERROR_MESSAGE);
        }
    }

    private void onRenameSelectedTreeNode() {
        ModWorkspace ws = ModStudioContext.getActiveWorkspace();
        AssetNode asset = getSelectedAssetNode();
        if (ws == null || asset == null || asset.path() == null) return;
        String oldName = asset.path().getFileName().toString();
        if ("modinfo.json".equalsIgnoreCase(oldName)) return;

        String input = JOptionPane.showInputDialog(
                this,
                I18n.pick("Новое имя файла:", "New file name:"),
                oldName
        );
        if (input == null || input.trim().isEmpty() || input.trim().equals(oldName)) return;
        try {
            Path oldNorm = asset.path().toAbsolutePath().normalize();
            Path renamed = renameAssetFile(ws, oldNorm, input);
            if (currentItem.getFilePath() != null
                    && oldNorm.equals(currentItem.getFilePath().toAbsolutePath().normalize())) {
                currentItem.setFilePath(renamed);
            }
            refreshWorkspaceTree();
            ModAssetCatalog.getInstance().refreshAsync();
            statusBar.setText(I18n.pick("Файл переименован в: ", "Renamed file to: ") + renamed.getFileName());
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this,
                    I18n.pick("Не удалось переименовать файл: ", "Failed to rename file: ") + ex.getMessage(),
                    I18n.pick("Ошибка", "Error"),
                    JOptionPane.ERROR_MESSAGE);
        }
    }

    private void onDuplicateSelectedTreeNode() {
        ModWorkspace ws = ModStudioContext.getActiveWorkspace();
        AssetNode asset = getSelectedAssetNode();
        if (ws == null || asset == null || asset.path() == null || !Files.isRegularFile(asset.path())) return;
        String oldName = asset.path().getFileName().toString();
        if ("modinfo.json".equalsIgnoreCase(oldName)) return;
        try {
            int dot = oldName.lastIndexOf('.');
            String stem = dot > 0 ? oldName.substring(0, dot) : oldName;
            String ext = dot > 0 ? oldName.substring(dot) : "";
            Path parent = asset.path().getParent();
            Path dest = parent.resolve(stem + "_copy" + ext);
            int idx = 2;
            while (Files.exists(dest)) {
                dest = parent.resolve(stem + "_copy" + idx + ext);
                idx++;
            }
            Files.copy(asset.path(), dest, StandardCopyOption.COPY_ATTRIBUTES);
            refreshWorkspaceTree();
            ModAssetCatalog.getInstance().refreshAsync();
            statusBar.setText(I18n.pick("Создана копия: ", "Duplicated to: ") + dest.getFileName());
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this,
                    I18n.pick("Не удалось дублировать файл: ", "Failed to duplicate file: ") + ex.getMessage(),
                    I18n.pick("Ошибка", "Error"),
                    JOptionPane.ERROR_MESSAGE);
        }
    }

    private void onRevealSelectedTreeNode() {
        AssetNode asset = getSelectedAssetNode();
        if (asset == null || asset.path() == null) return;
        try {
            Path abs = asset.path().toAbsolutePath().normalize();
            String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
            if (os.contains("win")) {
                new ProcessBuilder("explorer.exe", "/select," + abs).start();
            } else if (Desktop.isDesktopSupported() && abs.getParent() != null) {
                Desktop.getDesktop().open(abs.getParent().toFile());
            }
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this,
                    I18n.pick("Не удалось открыть проводник: ", "Failed to open file explorer: ") + ex.getMessage(),
                    I18n.pick("Ошибка", "Error"),
                    JOptionPane.ERROR_MESSAGE);
        }
    }

    private void runValidation() {
        ModWorkspace ws = ModStudioContext.getActiveWorkspace();
        List<ModValidator.ValidationIssue> issues = new ModValidator().validateWorkspace(ws);
        problemsTab.setIssues(issues);
        statusBar.setText(I18n.pick("Проверка завершена. Найдено записей: ", "Validation complete. Issues: ") + issues.size());
    }
}
