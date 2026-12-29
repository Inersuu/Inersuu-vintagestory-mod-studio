package at.vintagestory.modelcreator.modstudio.gui;

import at.vintagestory.modelcreator.ModelCreator;
import at.vintagestory.modelcreator.modstudio.I18n;
import at.vintagestory.modelcreator.modstudio.ModStudioContext;
import at.vintagestory.modelcreator.modstudio.catalog.ModAssetCatalog;
import at.vintagestory.modelcreator.modstudio.items.ItemDocument;
import at.vintagestory.modelcreator.modstudio.items.ModValidator;
import at.vintagestory.modelcreator.modstudio.json.VsJson;
import at.vintagestory.modelcreator.modstudio.project.ModExporter;
import at.vintagestory.modelcreator.modstudio.project.ModWorkspace;
import at.vintagestory.modelcreator.modstudio.recipes.VoxelRecipeDocument;
import com.google.gson.JsonObject;

import javax.swing.*;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import java.awt.*;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Embedded Vintage Story Mod Studio workspace panel hosted inside the single ModelCreator window.
 * Switches cleanly with the 3D Model Creator tab, includes a responsive right-side 3D preview dock,
 * full custom item authoring, crafting grid recipes, RU/EN localization, validation, and ZIP/Mods export.
 */
public class ModStudioFrame extends JPanel {

    private static ModStudioFrame instance;

    private record AssetNode(String label, Path path, String kind) {
        @Override
        public String toString() {
            return label;
        }
    }

    private ItemDocument currentItem = new ItemDocument();
    private boolean syncingJson = false;
    private boolean itemDirty = false;

    private final JLabel workspaceBadge = new JLabel(I18n.pick("Мод не открыт", "No mod opened"));
    private final JLabel statusBar = new JLabel(" ");

    private JButton newModBtn;
    private JButton newItemBtn;
    private JButton vanillaBtn;
    private JButton previewToggleBtn;
    private JButton validateBtn;
    private JButton deployBtn;
    private JPanel leftBrowserPanel;
    private JSplitPane outerSplit;
    private Item3DPreviewPanel preview3DPanel;
    private boolean previewDockOpen = false;

    private final DefaultMutableTreeNode treeRoot = new DefaultMutableTreeNode("Mod Workspace");
    private final DefaultTreeModel treeModel = new DefaultTreeModel(treeRoot);
    private final JTree workspaceTree = new JTree(treeModel);

    private final JTabbedPane tabs = new JTabbedPane();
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
                tabIdx -> {
                    if (tabIdx >= 0 && tabIdx < tabs.getTabCount()) {
                        tabs.setSelectedIndex(tabIdx);
                    }
                },
                this::repaint
        );

        loadItemIntoTabs(currentItem);
    }

    public TutorialOverlayPanel getTutorialOverlay() {
        return tutorialPanel;
    }

    public int getTabCount() {
        return tabs.getTabCount();
    }

    public void selectTab(int tabIndex) {
        if (tabIndex >= 0 && tabIndex < tabs.getTabCount()) {
            tabs.setSelectedIndex(tabIndex);
        }
    }

    public void onDeactivated() {
        tutorialPanel.stopAndClose();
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
        return List.of(
                // === Toolbar & Workspace ===
                new TutorialStep(-1, () -> newModBtn,
                        "Новый мод / Открыть мод", "New / Open Mod",
                        "Начните отсюда: создайте чистую структуру мода (modinfo.json и папки assets) или откройте существующую папку мода.",
                        "Start here: create a clean mod scaffold (modinfo.json + assets) or open an existing mod folder."),
                new TutorialStep(-1, () -> leftBrowserPanel,
                        "Файлы мода", "Mod Workspace Tree",
                        "Здесь собраны все файлы мода. Двойной клик по предмету, блоку или рецепту откроет его здесь, а по 3D-модели — сразу загрузит её в 3D-вьюпорт.",
                        "All mod assets live here. Double-click an item, block, or recipe to edit it, or double-click a 3D shape to load it into the 3D viewport."),
                new TutorialStep(-1, () -> newItemBtn,
                        "+ Предмет (пресеты)", "+ New Item (Presets)",
                        "Создаёт кастомный предмет по готовому шаблону: руда/слиток, инструмент, оружие, еда, посуда, одежда или пустая заготовка.",
                        "Creates a custom item from ready-made templates: ore/ingot, tool, weapon, food, pottery, wearable, or blank."),
                new TutorialStep(-1, () -> previewToggleBtn,
                        "3D-панель предпросмотра", "3D Preview Dock",
                        "Открывает или скрывает встроенную правую 3D-панель предпросмотра модели и текстур прямо рядом с редакторами параметров.",
                        "Toggles the docked right-side 3D model & texture preview panel right next to your editors."),

                // === Tab 0: Item General ===
                new TutorialStep(0, generalTab::getCodeComponent,
                        "code — Код предмета", "code — Item Code",
                        "Уникальный системный ID предмета в нижнем регистре (например, bronze_pan). По нему предмет ищут рецепты и локализация.",
                        "Unique lowercase item ID (e.g. bronze_pan), referenced by crafting recipes and translation keys."),
                new TutorialStep(0, generalTab::getClassComponent,
                        "class — Класс поведения", "class — Behavior Class",
                        "Определяет логику предмета в движке Vintage Story: обычный Item, ItemFood, ItemWearable, ItemAxe, ItemLiquidContainer или ваш C#-класс.",
                        "Selects the Vintage Story C# item class: Item, ItemFood, ItemWearable, ItemAxe, ItemLiquidContainer, or your custom class."),
                new TutorialStep(0, generalTab::getStackComponent,
                        "maxstacksize — Размер стака", "maxstacksize — Max Stack",
                        "Максимальное количество предметов, которое помещается в один слот инвентаря (для инструментов обычно 1, для ресурсов 32–64).",
                        "Maximum number of items per inventory slot (typically 1 for tools, 32–64 for resources)."),
                new TutorialStep(0, generalTab::getDurabilityComponent,
                        "durability — Прочность", "durability — Durability",
                        "Запас прочности инструмента или оружия. Значение 0 означает, что предмет не изнашивается.",
                        "Durability pool for tools and weapons. Leave at 0 for unbreakable items."),
                new TutorialStep(0, generalTab::getCreativeComponent,
                        "creativeinventory — Вкладки креатива", "creativeinventory — Creative Tabs",
                        "Отметьте вкладки творческого меню, в которых можно будет найти и выдать ваш предмет в игре.",
                        "Choose which creative inventory tabs display your item in-game."),
                new TutorialStep(0, generalTab::getVariantsComponent,
                        "variantgroups — Варианты", "variantgroups — Variants",
                        "Автоматически множит предмет по материалам или состояниям (например, metal: copper, iron → code-copper и code-iron).",
                        "Expands one item definition into multiple variants (e.g. metal: copper, iron -> code-copper and code-iron)."),

                // === Tab 1: Item Visuals ===
                new TutorialStep(1, visualsTab::getShapeComponent,
                        "shape — 3D-модель предмета", "shape — 3D Model Link",
                        "Укажите путь к модели без .json. Кнопками ниже можно открыть модель в 3D-окне или сохранить текущую сцену прямо в мод.",
                        "Relative path to the 3D shape without .json. Use the buttons to open in 3D or save the active 3D scene directly into your mod."),
                new TutorialStep(1, visualsTab::getTexturesComponent,
                        "textures — Текстуры", "textures — Texture Map",
                        "Связывает коды текстур модели с PNG-файлами. Кнопка «Подтянуть из 3D-модели» заполнит таблицу автоматически.",
                        "Maps model texture codes to PNG files. Click 'Pull from 3D Model' to import them automatically."),

                // === Tab 2: Item Transforms ===
                new TutorialStep(2, transformsTab::getSlotComponent,
                        "Слот трансформа", "Transform Slot",
                        "Выберите, где настраиваете отображение: иконка в инвентаре (guiTransform), вид от 1-го/3-го лица или на земле (groundTransform).",
                        "Pick which display slot to edit: inventory icon (guiTransform), 1st/3rd person hand, or groundTransform."),
                new TutorialStep(2, transformsTab::getLivePreviewComponent,
                        "Живое 3D-превью", "Live 3D Preview",
                        "Включите галочку — и 3D-модель в главном окне будет мгновенно вращаться и масштабироваться прямо с рамкой слота и осями!",
                        "Toggle this on to watch your 3D model transform live in the viewport with slot frame and anchor axes!"),
                new TutorialStep(2, transformsTab::getControlsComponent,
                        "Translation / Rotation / Origin / Scale", "Transform Coordinates",
                        "Точные смещения (в долях блока), углы поворота, центр вращения и масштаб модели для выбранного слота.",
                        "Fine-tune translation (block units), rotation degrees, pivot origin, and scale for the active slot."),

                // === Tab 3: Combat & Tools ===
                new TutorialStep(3, combatTab::getToolComponent,
                        "tool и tooltier", "tool & tooltier",
                        "Назначает роль инструмента (кирка, мотыга, нож, копьё...) и его тир добычи (0 — камень, 2 — медь, 3 — бронза, 4 — железо, 5 — сталь).",
                        "Sets the tool type (pickaxe, hoe, knife, spear...) and mining tier (0 stone through 5 steel)."),
                new TutorialStep(3, combatTab::getAttackComponent,
                        "attackpower — Урон и дальность", "attackpower — Combat Stats",
                        "Урон в ближнем бою и дистанция атаки. Полезно для охотничьего оружия, копий, ножей и инструментов.",
                        "Melee attack damage and reach distance for hunting gear, weapons, and tools."),
                new TutorialStep(3, combatTab::getSpeedComponent,
                        "miningspeed — Скорость добычи", "miningspeed — Mining Speed",
                        "Множители скорости разрушения блоков по материалам (wood, stone, soil, ore, plant и другим).",
                        "Block-breaking speed multipliers per material (wood, stone, soil, ore, plant, etc.)."),

                // === Tab 4: Survival ===
                new TutorialStep(4, survivalTab::getNutritionComponent,
                        "nutritionProps — Питательность", "nutritionProps — Nutrition",
                        "Делает предмет съедобным: задаёт сытость, категорию еды (белок, овощи, злаки...), бонус к здоровью и опьянение.",
                        "Makes the item edible with satiety, food category, health delta, and intoxication."),
                new TutorialStep(4, survivalTab::getTransitionsComponent,
                        "transitionableProps — Хранение и порча", "transitionableProps — Storage & Spoilage",
                        "Управляет порчей (Perish), сушкой (Dry) и засолкой (Cure): сколько часов предмет свежий и во что превращается.",
                        "Controls spoilage (Perish), drying (Dry), and curing (Cure): fresh hours, transition time, and resulting item."),
                new TutorialStep(4, survivalTab::getCombustibleComponent,
                        "combustibleProps — Печь и температура", "combustibleProps — Smelting & Cooking",
                        "Параметры топлива (температура и время горения) либо готовки/плавки/обжига с указанием готового предмета.",
                        "Fuel temperature & burn time, or cooking/smelting/firing temperature with output stack."),

                // === Tab 5: Behaviors & Attributes ===
                new TutorialStep(5, behaviorsTab::getBehaviorsComponent,
                        "behaviors — Поведения", "behaviors — Behaviors",
                        "Подключает готовые механики вроде GroundStorable, чтобы предмет можно было красиво ставить на землю или столы.",
                        "Attaches built-in behaviors like GroundStorable so players can place the item on the ground."),
                new TutorialStep(5, behaviorsTab::getAttributesComponent,
                        "attributes — Флаги и кастомный JSON", "attributes — Flags & Custom JSON",
                        "Быстрые галочки полок/витрин/стоек + редактор произвольного JSON для любых своих параметров мода.",
                        "Quick shelf/display/rack toggles plus a full JSON editor for any custom attributes your mod needs."),

                // === Tab 6: Localization ===
                new TutorialStep(6, langTab::getLangTableComponent,
                        "Локализация RU / EN", "Localization RU / EN",
                        "Таблица сама собирает все ключи item- и itemdesc- (включая варианты) и сохраняет сразу в lang/en.json и lang/ru.json.",
                        "Automatically lists all item- and itemdesc- keys (including variants) and saves straight to en.json and ru.json."),

                // === Tab 7: Grid Recipe ===
                new TutorialStep(7, recipeTab::getGridComponent,
                        "Сетка крафта 3×3", "3×3 Crafting Grid",
                        "Впишите коды ингредиентов в ячейки (для блоков добавьте префикс block:) — паттерн и JSON рецепта соберутся автоматически.",
                        "Type ingredient codes into slots (prefix block: for blocks) — pattern, dimensions, and JSON build automatically."),

                // === Tab 8: Voxel Recipes (Knapping / Smithing / Clayforming) ===
                new TutorialStep(8, voxelRecipeTab::getModeControlsComponent,
                        "Тип воксельного рецепта и файл", "Voxel Recipe Mode & File",
                        "Переключайте режим (Отколка камня 10×10, Ковка на наковальне, Лепка из глины), задавайте имя файла и сохраняйте рецепт.",
                        "Switch between Knapping (10×10 stone), Smithing (anvil), and Clayforming (layered clay), set the file name, and save."),
                new TutorialStep(8, voxelRecipeTab::getCanvasComponent,
                        "Воксельный холст и слои", "Voxel Canvas & Layers",
                        "Рисуйте мышкой (ЛКМ ставит #, ПКМ стирает _), переключайте и дублируйте слои, включайте силуэт пред. слоя и зеркало X!",
                        "Paint voxels with mouse (LMB places #, RMB erases _), switch/duplicate layers, toggle onion-skinning, and mirror X!"),
                new TutorialStep(8, voxelRecipeTab::getIngredientOutputComponent,
                        "Ингредиент и выход воксельного рецепта", "Voxel Ingredient & Output",
                        "Укажите входной материал (например, слиток или глину), допустимые варианты (allowedVariants) и готовый предмет (output).",
                        "Configure the input material (ingot, stone, or clay), allowedVariants, and the resulting output item & stack size."),

                // === Tab 9: Live JSON ===
                new TutorialStep(9, () -> liveJsonArea,
                        "Живой JSON (без потерь)", "Live Lossless JSON",
                        "Здесь виден итоговый JSON предмета. Можно править его руками — комментарии, *ByType и кастомные ключи сохранятся.",
                        "Live formatted item JSON. Edit by hand anytime — comments, *ByType overrides, and custom keys are preserved."),

                // === Tab 10: Mod Info ===
                new TutorialStep(10, modInfoTab::getModInfoComponent,
                        "Метаданные modinfo.json", "modinfo.json Metadata",
                        "Задайте modid, название, тип мода (content/code/theme), версию, авторов и описание для менеджера модов Vintage Story.",
                        "Edit modid, display name, mod type (content/code/theme), version, authors, and description for Vintage Story's mod manager."),
                new TutorialStep(10, modInfoTab::getDependenciesComponent,
                        "Зависимости модов (dependencies)", "Mod Dependencies",
                        "Управляйте зависимостями в modinfo.json: добавляйте вручную или выбирайте из установленных модов (при автодополнении они добавляются сами).",
                        "Manage modinfo.json dependencies: add manually or pick from installed mods (external assets picked via autocomplete are added automatically)."),
                new TutorialStep(10, modInfoTab::getGamePathComponent,
                        "Путь к игре Vintage Story", "Vintage Story Game Path",
                        "Укажите папку с установленной игрой — и студия сможет автоматически находить ванильные текстуры, модели и библиотеки C#.",
                        "Point to your Vintage Story install folder so Mod Studio can resolve vanilla textures, shapes, and C# assemblies automatically."),

                // === Tab 11: Problems ===
                new TutorialStep(11, problemsTab::getProblemsTableComponent,
                        "Вкладка «Проблемы» (Валидация)", "Problems Tab (Validation)",
                        "Показывает все ошибки (ERROR), предупреждения (WARNING) и подсказки по битым ссылкам, JSON-патчам, сущностям и переводам.",
                        "Lists all workspace ERROR, WARNING, and INFO diagnostics across broken asset refs, JSON patches, entities, and missing translations."),

                // === Toolbar: Vanilla Browser ===
                new TutorialStep(-1, () -> vanillaBtn,
                        "Браузер ванильных ассетов", "Vanilla Assets Browser",
                        "Ищите любые предметы, блоки, текстуры и рецепты из самой игры Vintage Story, копируйте их в свой мод или создавайте JSON-патч в 1 клик.",
                        "Search vanilla Vintage Story assets, copy them into your mod, or generate a JSON patch in 1 click."),

                // === Tab 12: Block Editor ===
                new TutorialStep(12, blockEditorTab::getPresetBarComponent,
                        "Пресеты и сохранение блока", "Block Presets & Save",
                        "Создавайте новый блок из шаблона (камень, руда, фонарь, растение, кастомная 3D-форма) и сохраняйте его в assets/<modid>/blocktypes/.",
                        "Create a new block from presets (stone, ore, lamp, plant, custom 3D shape) and save directly to assets/<modid>/blocktypes/."),
                new TutorialStep(12, blockEditorTab::getCorePropertiesComponent,
                        "Свойства блока и свечение (lightHsv)", "Core Block Props & lightHsv",
                        "Настройте code, class, drawtype, материал, прочность (resistance), уровень кирки (requiredMiningTier), поглощение света и свечение lightHsv.",
                        "Configure code, class, drawtype, blockmaterial, resistance, requiredMiningTier, lightAbsorption, and HSV light emission (lightHsv)."),
                new TutorialStep(12, blockEditorTab::getVisualsAndDropsComponent,
                        "Форма, текстуры, дропы и звуки блока", "Block Shape, Textures, Drops & Sounds",
                        "Привяжите 3D-форму (shape), текстуры граней, таблицу выпадения (drops с автодополнением) и звуки установки/ходьбы/разрушения.",
                        "Assign 3D shape, face textures, block drops (with live autocomplete), and place/walk/break/hit sounds."),
                new TutorialStep(12, blockEditorTab::getJsonPreviewComponent,
                        "Живой JSON блока", "Live Block JSON",
                        "Мгновенный предпросмотр итогового JSON файла блока с кнопками «Форматировать» и «Применить JSON» для ручной доработки.",
                        "Live formatted blocktype JSON preview with Format and Apply JSON buttons for direct hand editing."),

                // === Tab 13: Special Recipes (Alloy / Barrel / Cooking) ===
                new TutorialStep(13, specialRecipesTab::getAlloyIngredientsComponent,
                        "Сплавы: металлы и пропорции (min/maxRatio)", "Alloy: Metals & Ratios",
                        "Задайте ингредиенты сплава в тигле и допустимые доли (minRatio / maxRatio от 0 до 1). Сумма долей проверяется автоматически!",
                        "Define crucible alloy ingredients and ratio bounds (minRatio / maxRatio 0..1) with automatic ratio-sum validation!",
                        specialRecipesTab::selectAlloySubTab),
                new TutorialStep(13, specialRecipesTab::getAlloyOutputComponent,
                        "Сплавы: готовый слиток (output)", "Alloy: Output Metal",
                        "Укажите итоговый сплав (например, game:ingot-tinbronze или свой металл) и количество (stackSize) на выходе из тигля.",
                        "Select the resulting alloy item (e.g. game:ingot-tinbronze or your custom metal) and output stackSize.",
                        specialRecipesTab::selectAlloySubTab),
                new TutorialStep(13, specialRecipesTab::getBarrelControlsComponent,
                        "Бочка: запечатывание, литры и выход", "Barrel: Seal Hours, Litres & Output",
                        "Настройте время запечатывания (sealHours, 0 = мгновенно), твёрдые и жидкие ингредиенты (litres / quantity) и результат рецепта бочки.",
                        "Configure sealHours (0 = instant), solid or liquid ingredients (litres vs quantity), and barrel recipe output.",
                        specialRecipesTab::selectBarrelSubTab),
                new TutorialStep(13, specialRecipesTab::getCookingControlsComponent,
                        "Котелок: свежесть, слоты и validStacks", "Cooking Pot: Perishable, Slots & validStacks",
                        "Настройте срок годности блюда (perishableProps), опциональный cooksInto, слоты ингредиентов (min/max) и список допустимых стеков validStacks.",
                        "Configure perishableProps, optional cooksInto output, ingredient slots (min/max quantities), and allowed validStacks.",
                        specialRecipesTab::selectCookingSubTab),

                // === Tab 14: JSON Patches ===
                new TutorialStep(14, patchEditorTab::getTemplatesBarComponent,
                        "JSON-патчи: файл и быстрые шаблоны", "JSON Patches: File & Templates",
                        "Задайте имя файла патча и добавляйте готовые шаблоны (изменить maxstacksize, добавить дроп, сытость, поведение или отключить рецепт).",
                        "Name your patch file and insert common Vintage Story patch templates (maxstacksize, block drop, nutrition, behavior, disable recipe)."),
                new TutorialStep(14, patchEditorTab::getOperationsTableComponent,
                        "Таблица операций патча", "Patch Operations Table",
                        "Один файл патча может содержать десятки операций. Добавляйте, дублируйте, удаляйте и меняйте порядок операций кнопками ▲ / ▼.",
                        "A single patch file can hold many operations. Add, duplicate, remove, and reorder entries with the ▲ / ▼ controls."),
                new TutorialStep(14, patchEditorTab::getOperationEditorComponent,
                        "Редактор операции (op, file, path, value)", "Operation Editor (op, file, path, value)",
                        "Настройте тип операции (replace/add/remove/addmerge), сторону (side), целевой файл, JSON Pointer путь и JSON-значение (value).",
                        "Edit operation type (replace/add/remove/addmerge), side, target asset file, JSON Pointer path, condition, and JSON value."),

                // === Tab 15: Texture Studio ===
                new TutorialStep(15, textureStudioTab::getTextureListComponent,
                        "Список текстур мода (.png)", "Mod Textures List (.png)",
                        "Открывайте любые PNG текстуры мода, создавайте чистые холсты (16×16, 32×32, 64×64) или импортируйте готовые PNG из файла.",
                        "Browse mod PNG textures, create blank 16×16 / 32×32 / 64×64 canvases, or import external PNG files into your mod."),
                new TutorialStep(15, textureStudioTab::getPixelCanvasComponent,
                        "Пиксель-арт холст, инструменты и палитра", "Pixel-Art Canvas, Tools & Palette",
                        "Рисуйте карандашом, ластиком, пипеткой (ПКМ) и заливкой с зумом, сеткой, 30 шагами Undo (Ctrl+Z) и палитрой материалов Vintage Story.",
                        "Paint with Pencil, Eraser, Eyedropper (RMB), and Flood Fill with zoom, pixel grid, 30-step Undo (Ctrl+Z), and VS material swatches."),
                new TutorialStep(15, textureStudioTab::getToolsAndRecolorComponent,
                        "HSB-перекраска и сохранение PNG", "HSB Recolor & Save PNG",
                        "Мгновенно перекрашивайте текстуру ползунками Тон / Насыщенность / Яркость, закрепляйте «Применить HSB» и сохраняйте PNG с обновлением 3D-превью!",
                        "Recolor textures live with Hue/Saturation/Brightness sliders, commit with Apply HSB, and save PNG with instant 3D preview refresh!"),

                // === Tab 16: Entities & Worldgen ===
                new TutorialStep(16, entitiesWorldgenTab::getEntityCoreComponent,
                        "Сущности: параметры, хитбокс и здоровье", "Entities: Core, Hitbox & Health",
                        "Задайте code, class (EntityAgent/EntityHumanoid), вес, здоровье (maxHealth), хитбокс (hitboxSize), высоту глаз и 3D-форму существа.",
                        "Configure entity code, class (EntityAgent/EntityHumanoid), weight, maxHealth, hitboxSize, eyeHeight, renderer, and 3D shape.",
                        entitiesWorldgenTab::selectEntitiesSubTab),
                new TutorialStep(16, entitiesWorldgenTab::getEntityDropsSoundsComponent,
                        "Сущности: текстуры, добыча и звуки", "Entities: Textures, Drops & Sounds",
                        "Настройте текстуры существа (client.textures), добычу при разделке (harvestable.drops с автодополнением) и звуки hurt/death/idle.",
                        "Edit entity client.textures, harvestable.drops (with live autocomplete), and hurt/death/idle sound paths.",
                        entitiesWorldgenTab::selectEntitiesSubTab),
                new TutorialStep(16, entitiesWorldgenTab::getDepositEditorComponent,
                        "Генерация руд (worldgen/deposits)", "Ore Deposits (worldgen/deposits)",
                        "Настройте генератор жилы, частоту (triesPerChunk), породу/руду/поверхностные самородки и распределение (radius, yPosRel, thickness).",
                        "Configure ore deposit generator, triesPerChunk, host/ore/surface blocks, and NatFloat distributions (radius, yPosRel, thickness).",
                        entitiesWorldgenTab::selectWorldgenDepositMode),
                new TutorialStep(16, entitiesWorldgenTab::getBlockPatchEditorComponent,
                        "Патчи растений и блоков (blockpatches)", "Block Patches (worldgen/blockpatches)",
                        "Задайте размещение (placement), шанс и размер группы, климатические фильтры (minTemp/maxTemp, minRain/maxRain, лес) и коды блоков.",
                        "Configure placement, chance & quantity, climate filters (minTemp/maxTemp, minRain/maxRain, forest), and blockCodes.",
                        entitiesWorldgenTab::selectWorldgenBlockPatchMode),

                // === Tab 17: C# Code-Mod Studio ===
                new TutorialStep(17, csharpStudioTab::getScaffoldToolbarComponent,
                        "C# проект (.NET 10) и генератор классов", "C# Project (.NET 10) & Class Generator",
                        "В 1 клик создайте .NET 10 .csproj под Vintage Story 1.22, генерируйте классы ModSystem / Item / Block / BlockEntity и укажите путь к игре.",
                        "Scaffold a .NET 10 .csproj for Vintage Story 1.22 in 1 click, generate ModSystem/Item/Block/BlockEntity classes, and set the game path."),
                new TutorialStep(17, csharpStudioTab::getCodeEditorComponent,
                        "Файлы src/ и редактор кода C#", "src/ Files & C# Code Editor",
                        "Переключайтесь между .csproj и .cs файлами слева и редактируйте C# код справа с быстрым сохранением по Ctrl+S.",
                        "Switch between .csproj and .cs files on the left and edit C# source code on the right with Ctrl+S quick save."),
                new TutorialStep(17, csharpStudioTab::getBuildDeployComponent,
                        "Сборка dotnet build и консоль", "dotnet build & Live Build Console",
                        "Кнопки «Собрать (dotnet build)» и «Собрать и в Mods игры» компилируют DLL в фоне с выводом лога и ошибок прямо в эту консоль.",
                        "'Build (dotnet build)' and 'Build & Deploy to Mods' compile your DLL asynchronously and stream live build output to this console."),

                // === Toolbar: Final Validate & Deploy ===
                new TutorialStep(-1, () -> deployBtn,
                        "Проверка и экспорт в игру", "Validate & Deploy to Game",
                        "«Проверить мод» найдёт битые ссылки и ошибки, а «В Mods игры» или «Экспорт ZIP» сразу подготовят мод к запуску!",
                        "'Validate Mod' checks for broken links and errors, while 'Deploy to Mods' or 'Export ZIP' packages your mod for playtesting!")
        );
    }

    private JToolBar buildToolbar() {
        JToolBar bar = new JToolBar();
        bar.setFloatable(false);

        newModBtn = new JButton(I18n.t("btn.newMod"));
        JButton openModBtn = new JButton(I18n.t("btn.openMod"));
        newItemBtn = new JButton(I18n.t("btn.newItem"));
        JButton saveItemBtn = new JButton(I18n.t("btn.saveItem"));
        validateBtn = new JButton(I18n.t("btn.validate"));
        JButton exportZipBtn = new JButton(I18n.t("btn.exportZip"));
        deployBtn = new JButton(I18n.t("btn.deploy"));
        JButton refreshBtn = new JButton(I18n.t("btn.refresh"));
        vanillaBtn = new JButton(I18n.t("btn.vanilla"));
        previewToggleBtn = new JButton(I18n.pick("3D-панель", "3D Dock"));
        JButton tutorialBtn = new JButton(I18n.t("btn.tutorial"));
        VsTheme.styleAccentButton(tutorialBtn);

        newModBtn.addActionListener(e -> onNewMod());
        openModBtn.addActionListener(e -> onOpenMod());
        newItemBtn.addActionListener(e -> onNewItem());
        saveItemBtn.addActionListener(e -> onSaveItem());
        validateBtn.addActionListener(e -> {
            runValidation();
            tabs.setSelectedComponent(problemsTab);
        });
        exportZipBtn.addActionListener(e -> exportActiveModZip(this));
        deployBtn.addActionListener(e -> deployActiveModToGame(this));
        refreshBtn.addActionListener(e -> {
            refreshWorkspaceTree();
            ModAssetCatalog.getInstance().refreshAsync();
        });
        vanillaBtn.addActionListener(e -> VanillaBrowserDialog.showDialog(
                this,
                ModStudioContext.getActiveWorkspace(),
                this::refreshWorkspaceTree,
                targetAssetPath -> {
                    patchEditorTab.createPatchForVanillaFile(targetAssetPath);
                    tabs.setSelectedComponent(patchEditorTab);
                    statusBar.setText(I18n.pick("Создан JSON-патч для: ", "Created JSON patch for: ") + targetAssetPath);
                }
        ));
        previewToggleBtn.addActionListener(e -> setRightPreviewVisible(!previewDockOpen));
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
        bar.add(openModBtn);
        bar.addSeparator();
        bar.add(newItemBtn);
        bar.add(saveItemBtn);
        bar.addSeparator();
        bar.add(validateBtn);
        bar.add(exportZipBtn);
        bar.add(deployBtn);
        bar.addSeparator();
        bar.add(refreshBtn);
        bar.add(vanillaBtn);
        bar.add(previewToggleBtn);
        bar.addSeparator();
        bar.add(tutorialBtn);
        bar.add(Box.createHorizontalGlue());

        workspaceBadge.setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 12));
        workspaceBadge.setFont(workspaceBadge.getFont().deriveFont(Font.BOLD));
        workspaceBadge.setForeground(VsTheme.ACCENT_BRIGHT);
        bar.add(workspaceBadge);
        return bar;
    }

    private JSplitPane buildMainSplit() {
        // Left: Workspace Tree
        leftBrowserPanel = new JPanel(new BorderLayout(4, 4));
        leftBrowserPanel.setBorder(BorderFactory.createTitledBorder(I18n.pick("Файлы мода", "Mod Workspace")));
        workspaceTree.setRootVisible(true);
        workspaceTree.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) {
                    onTreeNodeActivated();
                }
            }
        });
        leftBrowserPanel.add(new JScrollPane(workspaceTree), BorderLayout.CENTER);

        JButton openSelectedBtn = new JButton(I18n.pick("Открыть выбранное", "Open Selected"));
        openSelectedBtn.addActionListener(e -> onTreeNodeActivated());
        leftBrowserPanel.add(openSelectedBtn, BorderLayout.SOUTH);

        // Right: Studio Tabs (single scrollable row so tabs never stack into multi-row towers)
        tabs.setTabLayoutPolicy(JTabbedPane.SCROLL_TAB_LAYOUT);
        tabs.addTab(I18n.t("tab.general"), generalTab);
        tabs.addTab(I18n.t("tab.visuals"), visualsTab);
        tabs.addTab(I18n.t("tab.transforms"), transformsTab);
        tabs.addTab(I18n.t("tab.combat"), combatTab);
        tabs.addTab(I18n.t("tab.survival"), survivalTab);
        tabs.addTab(I18n.t("tab.behaviors"), behaviorsTab);
        tabs.addTab(I18n.t("tab.lang"), langTab);
        tabs.addTab(I18n.t("tab.recipe"), recipeTab);
        tabs.addTab(I18n.t("tab.voxelRecipe"), voxelRecipeTab);
        tabs.addTab(I18n.t("tab.json"), buildLiveJsonTab());
        tabs.addTab(I18n.t("tab.modinfo"), modInfoTab);
        tabs.addTab(I18n.t("tab.problems"), problemsTab);
        tabs.addTab(I18n.t("tab.blocks"), blockEditorTab);
        tabs.addTab(I18n.t("tab.specialRecipes"), specialRecipesTab);
        tabs.addTab(I18n.t("tab.patches"), patchEditorTab);
        tabs.addTab(I18n.t("tab.textures"), textureStudioTab);
        tabs.addTab(I18n.t("tab.worldgen"), entitiesWorldgenTab);
        tabs.addTab(I18n.t("tab.csharp"), csharpStudioTab);

        tabs.addChangeListener(e -> {
            if (tabs.getSelectedComponent() == langTab) {
                applyTabsToItem();
                langTab.loadForItem(currentItem);
            }
        });

        JSplitPane innerSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, leftBrowserPanel, tabs);
        innerSplit.setDividerLocation(245);

        preview3DPanel.setVisible(false);
        outerSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, innerSplit, preview3DPanel);
        outerSplit.setResizeWeight(1.0);
        outerSplit.setDividerSize(0);
        return outerSplit;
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
            tabs.setSelectedComponent(generalTab);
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
    }

    private void applyTabsToItem() {
        generalTab.applyTo(currentItem);
        visualsTab.applyTo(currentItem);
        transformsTab.applyTo(currentItem);
        combatTab.applyTo(currentItem);
        survivalTab.applyTo(currentItem);
        behaviorsTab.applyTo(currentItem);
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
            langTab.loadForItem(doc);
            refreshLiveJsonText();
        } finally {
            syncingJson = false;
        }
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
        for (String code : new String[]{"en", "ru"}) {
            Path lf = ws.getLangFile(code);
            if (Files.isRegularFile(lf)) {
                langNode.add(new DefaultMutableTreeNode(new AssetNode(code + ".json", lf, "lang")));
            }
        }
        treeRoot.add(langNode);

        treeModel.reload();
        for (int i = 0; i < workspaceTree.getRowCount(); i++) {
            workspaceTree.expandRow(i);
        }
        visualsTab.refreshWorkspaceChoices();
        modInfoTab.loadFromWorkspace();
        textureStudioTab.refreshTextureList();
        csharpStudioTab.refreshFiles();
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
                tabs.setSelectedComponent(modInfoTab);
            }
            case "item" -> {
                try {
                    currentItem = ItemDocument.load(asset.path());
                    itemDirty = false;
                    loadItemIntoTabs(currentItem);
                    loadItemShapeInto3D(currentItem, true);
                    tabs.setSelectedComponent(generalTab);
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
                tabs.setSelectedComponent(recipeTab);
                statusBar.setText(I18n.pick("Открыт рецепт: ", "Opened recipe: ") + asset.label());
            }
            case "knapping" -> {
                voxelRecipeTab.loadRecipeFile(asset.path(), VoxelRecipeDocument.Kind.KNAPPING);
                tabs.setSelectedComponent(voxelRecipeTab);
                statusBar.setText(I18n.pick("Открыт рецепт отколки: ", "Opened knapping recipe: ") + asset.label());
            }
            case "smithing" -> {
                voxelRecipeTab.loadRecipeFile(asset.path(), VoxelRecipeDocument.Kind.SMITHING);
                tabs.setSelectedComponent(voxelRecipeTab);
                statusBar.setText(I18n.pick("Открыт рецепт ковки: ", "Opened smithing recipe: ") + asset.label());
            }
            case "clayforming" -> {
                voxelRecipeTab.loadRecipeFile(asset.path(), VoxelRecipeDocument.Kind.CLAYFORMING);
                tabs.setSelectedComponent(voxelRecipeTab);
                statusBar.setText(I18n.pick("Открыт рецепт лепки: ", "Opened clayforming recipe: ") + asset.label());
            }
            case "block" -> {
                blockEditorTab.openBlockFile(asset.path());
                tabs.setSelectedComponent(blockEditorTab);
                statusBar.setText(I18n.pick("Открыт блок: ", "Opened block: ") + asset.label());
            }
            case "alloy" -> {
                specialRecipesTab.openAlloyFile(asset.path());
                tabs.setSelectedComponent(specialRecipesTab);
                statusBar.setText(I18n.pick("Открыт рецепт сплава: ", "Opened alloy recipe: ") + asset.label());
            }
            case "barrel" -> {
                specialRecipesTab.openBarrelFile(asset.path());
                tabs.setSelectedComponent(specialRecipesTab);
                statusBar.setText(I18n.pick("Открыт рецепт бочки: ", "Opened barrel recipe: ") + asset.label());
            }
            case "cooking" -> {
                specialRecipesTab.openCookingFile(asset.path());
                tabs.setSelectedComponent(specialRecipesTab);
                statusBar.setText(I18n.pick("Открыт рецепт котелка: ", "Opened cooking recipe: ") + asset.label());
            }
            case "patch" -> {
                patchEditorTab.openPatchFile(asset.path());
                tabs.setSelectedComponent(patchEditorTab);
                statusBar.setText(I18n.pick("Открыт JSON-патч: ", "Opened JSON patch: ") + asset.label());
            }
            case "entity" -> {
                entitiesWorldgenTab.openEntityFile(asset.path());
                tabs.setSelectedComponent(entitiesWorldgenTab);
                statusBar.setText(I18n.pick("Открыта сущность: ", "Opened entity: ") + asset.label());
            }
            case "deposit" -> {
                entitiesWorldgenTab.openDepositFile(asset.path());
                tabs.setSelectedComponent(entitiesWorldgenTab);
                statusBar.setText(I18n.pick("Открыта рудная жила: ", "Opened ore deposit: ") + asset.label());
            }
            case "blockpatch" -> {
                entitiesWorldgenTab.openBlockPatchFile(asset.path());
                tabs.setSelectedComponent(entitiesWorldgenTab);
                statusBar.setText(I18n.pick("Открыт патч блоков: ", "Opened blockpatch: ") + asset.label());
            }
            case "csharp" -> {
                csharpStudioTab.openSourceFile(asset.path());
                tabs.setSelectedComponent(csharpStudioTab);
                statusBar.setText(I18n.pick("Открыт C# файл: ", "Opened C# file: ") + asset.label());
            }
            case "lang" -> {
                langTab.loadForItem(currentItem);
                tabs.setSelectedComponent(langTab);
            }
            case "texture" -> {
                textureStudioTab.openTextureFile(asset.path());
                tabs.setSelectedComponent(textureStudioTab);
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

    private void runValidation() {
        ModWorkspace ws = ModStudioContext.getActiveWorkspace();
        List<ModValidator.ValidationIssue> issues = new ModValidator().validateWorkspace(ws);
        problemsTab.setIssues(issues);
        statusBar.setText(I18n.pick("Проверка завершена. Найдено записей: ", "Validation complete. Issues: ") + issues.size());
    }
}
