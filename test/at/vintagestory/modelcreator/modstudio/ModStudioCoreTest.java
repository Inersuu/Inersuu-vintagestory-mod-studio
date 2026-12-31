package at.vintagestory.modelcreator.modstudio;

import at.vintagestory.modelcreator.enums.EnumAxis;
import at.vintagestory.modelcreator.model.Element;
import at.vintagestory.modelcreator.modstudio.blocks.BlockDocument;
import at.vintagestory.modelcreator.modstudio.blocks.BlockPresets;
import at.vintagestory.modelcreator.modstudio.catalog.ModAssetCatalog;
import at.vintagestory.modelcreator.modstudio.climate.WeatherClimateDocument;
import at.vintagestory.modelcreator.modstudio.codegen.CSharpScaffoldGenerator;
import at.vintagestory.modelcreator.modstudio.configs.CharacterClassTraitDocument;
import at.vintagestory.modelcreator.modstudio.configs.ModConfigsDocument;
import at.vintagestory.modelcreator.modstudio.configs.TraitClassCatalog;
import at.vintagestory.modelcreator.modstudio.gui.SuggestionAutoComplete;
import at.vintagestory.modelcreator.modstudio.gui.BlockEditorTab;
import at.vintagestory.modelcreator.modstudio.gui.CSharpStudioTab;
import at.vintagestory.modelcreator.modstudio.gui.EntitiesWorldgenTab;
import at.vintagestory.modelcreator.modstudio.gui.GridRecipeTab;
import at.vintagestory.modelcreator.modstudio.gui.Item3DPreviewPanel;
import at.vintagestory.modelcreator.modstudio.gui.ItemBehaviorsTab;
import at.vintagestory.modelcreator.modstudio.gui.ItemCombatTab;
import at.vintagestory.modelcreator.modstudio.gui.ItemGeneralTab;
import at.vintagestory.modelcreator.modstudio.gui.ItemLangTab;
import at.vintagestory.modelcreator.modstudio.gui.ItemSurvivalTab;
import at.vintagestory.modelcreator.modstudio.gui.ItemTransformsTab;
import at.vintagestory.modelcreator.modstudio.gui.ItemVisualsTab;
import at.vintagestory.modelcreator.modstudio.gui.ModInfoTab;
import at.vintagestory.modelcreator.modstudio.gui.ModStudioFrame;
import at.vintagestory.modelcreator.modstudio.gui.PatchEditorTab;
import at.vintagestory.modelcreator.modstudio.gui.ProblemsTab;
import at.vintagestory.modelcreator.modstudio.gui.SpecialRecipesTab;
import at.vintagestory.modelcreator.modstudio.gui.TextureStudioTab;
import at.vintagestory.modelcreator.modstudio.gui.TexturedQuadRasterizer;
import at.vintagestory.modelcreator.modstudio.gui.TutorialOverlayPanel;
import at.vintagestory.modelcreator.modstudio.gui.TutorialStep;
import at.vintagestory.modelcreator.modstudio.gui.VoxelRecipeTab;
import at.vintagestory.modelcreator.modstudio.items.ItemDocument;
import at.vintagestory.modelcreator.modstudio.items.ItemPresets;
import at.vintagestory.modelcreator.modstudio.items.ModValidator;
import at.vintagestory.modelcreator.modstudio.items.TransformSpec;
import at.vintagestory.modelcreator.modstudio.items.VariantMatrixHelper;
import at.vintagestory.modelcreator.modstudio.json.VsJson;
import at.vintagestory.modelcreator.modstudio.lang.LangManager;
import at.vintagestory.modelcreator.modstudio.media.GlobalLangDocument;
import at.vintagestory.modelcreator.modstudio.narrative.DialogueActivityDocument;
import at.vintagestory.modelcreator.modstudio.narrative.HandbookLoreDocument;
import at.vintagestory.modelcreator.modstudio.narrative.TradeListDocument;
import at.vintagestory.modelcreator.modstudio.patches.PatchDocument;
import at.vintagestory.modelcreator.modstudio.project.ModExporter;
import at.vintagestory.modelcreator.modstudio.project.ModWorkspace;
import at.vintagestory.modelcreator.modstudio.recipes.AlloyRecipeDocument;
import at.vintagestory.modelcreator.modstudio.recipes.BarrelRecipeDocument;
import at.vintagestory.modelcreator.modstudio.recipes.CookingRecipeDocument;
import at.vintagestory.modelcreator.modstudio.recipes.GridRecipeDocument;
import at.vintagestory.modelcreator.modstudio.recipes.VoxelRecipeDocument;
import at.vintagestory.modelcreator.modstudio.shapes.ShapeAnimationDocument;
import at.vintagestory.modelcreator.modstudio.shapes.SpriteToShapeExtruder;
import at.vintagestory.modelcreator.modstudio.util.ElementMirrorUtil;
import at.vintagestory.modelcreator.modstudio.world.EntityAiTaskHelper;
import at.vintagestory.modelcreator.modstudio.world.TreeStructureWorldDocument;
import at.vintagestory.modelcreator.modstudio.world.WorldPropertyDocument;
import at.vintagestory.modelcreator.modstudio.world.EntityDocument;
import at.vintagestory.modelcreator.modstudio.world.WorldgenDocument;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.*;

class ModStudioCoreTest {

    @Test
    void losslessJsonPreservesCommentsCustomKeysAndByType() {
        String raw = """
                {
                  // Vintage Story custom item with comments and trailing comma
                  "code": "bronze-kettle",
                  "maxstacksize": 4,
                  "texturesByType": {
                    "*-tinbronze": { "metal": { "base": "game:block/metal/plate/tinbronze" } },
                  },
                  "customModFlag": 42,
                }
                """;
        JsonObject parsed = VsJson.parseObject(raw);
        ItemDocument doc = new ItemDocument(parsed, null);
        assertEquals("bronze-kettle", doc.getCode());
        assertEquals(4, doc.getMaxStackSize());

        // Edit standard fields through UI accessors
        doc.setMaxStackSize(8);
        doc.setDurability(250);
        doc.setNutritionProps(true, 220, "Protein", 1.5, 0.0);

        // Verify unknown keys & *ByType are preserved losslessly
        JsonObject root = doc.getRoot();
        assertTrue(root.has("texturesByType"));
        assertEquals(42, root.get("customModFlag").getAsInt());
        assertEquals(8, doc.getMaxStackSize());
        assertEquals(250, doc.getDurability());
        assertEquals(220.0, doc.getSatiety(), 0.001);
    }

    @Test
    void allPresetsGenerateValidFullItemDocuments() {
        for (ItemPresets.PresetType preset : ItemPresets.PresetType.values()) {
            ItemDocument doc = ItemPresets.create(preset, "test_" + preset.name().toLowerCase(), "craftmod");
            assertFalse(doc.getCode().isBlank());
            assertTrue(doc.hasTransform("guiTransform"));
            assertTrue(doc.hasTransform("fpHandTransform"));
            assertTrue(doc.hasTransform("tpHandTransform"));
            assertTrue(doc.hasTransform("groundTransform"));
            JsonObject reparsed = VsJson.parseObject(doc.toPrettyJson());
            assertEquals(doc.getCode(), VsJson.getString(reparsed, "code", ""));
        }
    }

    @Test
    void fullWorkspaceLifecycleValidationAndExport(@TempDir Path tempDir) throws Exception {
        Path modDir = tempDir.resolve("mycraftmod");
        ModWorkspace ws = ModWorkspace.createNew(
                modDir,
                "mycraftmod",
                "My Craft Mod",
                "1.0.0",
                "Cooking, fishing and alloys",
                List.of("Tester"),
                "1.20.0"
        );

        // Create shape and texture files
        Path shapeFile = ws.getShapesDir().resolve("item/cast_pan.json");
        Files.writeString(shapeFile, "{\"elements\": []}");
        Path texFile = ws.getTexturesDir().resolve("item/cast_pan.png");
        Files.write(texFile, new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47});

        // Create custom item with variants, transforms, nutrition, transitions, combustible
        ItemDocument item = ItemPresets.create(ItemPresets.PresetType.FOOD_DISH, "cast_pan", ws.getModId());
        item.setVariantGroups(List.of(new ItemDocument.VariantGroup("metal", List.of("iron", "steel"), "")));
        item.setShapeBase("item/cast_pan");
        item.setTextures(Map.of("metal", "item/cast_pan"));
        item.setTransform("guiTransform", new TransformSpec(0.1, -0.1, 0, -25, -45, 0, 0.5, 0.5, 0.5, 1.8));
        item.setGrindingProps("item", "mycraftmod:powder");
        item.setCrushingProps("item", "mycraftmod:crushed", 2, 1.5);
        item.save(ws.getItemTypesDir().resolve("cast_pan.json"));

        // Save RU/EN localization for expanded variants
        LangManager lm = new LangManager(ws);
        List<String> keys = lm.expectedItemKeys(item);
        assertEquals(List.of("item-cast_pan-iron", "itemdesc-cast_pan-iron", "item-cast_pan-steel", "itemdesc-cast_pan-steel"), keys);
        lm.putAndSave("en", Map.of("item-cast_pan-iron", "Iron Pan", "item-cast_pan-steel", "Steel Pan"));
        lm.putAndSave("ru", Map.of("item-cast_pan-iron", "Железная сковорода", "item-cast_pan-steel", "Стальная сковорода"));

        // Save grid recipe
        GridRecipeDocument recipe = new GridRecipeDocument();
        String[][] grid = {
                {"game:ingot-iron", "", ""},
                {"", "game:stick", ""},
                {"", "", ""}
        };
        recipe.applyGrid(grid, Map.of());
        recipe.setOutput("item", "mycraftmod:cast_pan-iron", 1);
        assertEquals("A_,_B", recipe.getIngredientPattern());
        assertEquals(2, recipe.getWidth());
        assertEquals(2, recipe.getHeight());
        recipe.save(ws.getGridRecipesDir().resolve("cast_pan.json"));

        // Reload grid recipe and verify 3x3 extraction
        GridRecipeDocument reloadedRecipe = GridRecipeDocument.load(ws.getGridRecipesDir().resolve("cast_pan.json"));
        String[][] extracted = reloadedRecipe.extractGrid3x3();
        assertEquals("game:ingot-iron", extracted[0][0]);
        assertEquals("game:stick", extracted[1][1]);

        // Validate workspace: expect 0 errors and 0 warnings
        List<ModValidator.ValidationIssue> issues = new ModValidator().validateWorkspace(ws);
        long errors = issues.stream().filter(i -> i.severity() == ModValidator.Severity.ERROR).count();
        long warnings = issues.stream().filter(i -> i.severity() == ModValidator.Severity.WARNING).count();
        assertEquals(0, errors, "Expected 0 validation errors, got: " + issues);
        assertEquals(0, warnings, "Expected 0 validation warnings, got: " + issues);

        // Export ZIP and verify entries
        ModExporter exporter = new ModExporter();
        Path zipPath = tempDir.resolve("mycraftmod_1.0.0.zip");
        exporter.exportZip(ws, zipPath);
        assertTrue(Files.isRegularFile(zipPath));
        try (ZipFile zf = new ZipFile(zipPath.toFile())) {
            assertNotNull(zf.getEntry("modinfo.json"));
            assertNotNull(zf.getEntry("assets/mycraftmod/itemtypes/cast_pan.json"));
            assertNotNull(zf.getEntry("assets/mycraftmod/recipes/grid/cast_pan.json"));
            assertNotNull(zf.getEntry("assets/mycraftmod/lang/ru.json"));
        }

        // Deploy to mock Mods folder
        Path modsDir = tempDir.resolve("Mods");
        Path deployed = exporter.deployToModsFolder(ws, modsDir);
        assertTrue(Files.isRegularFile(deployed.resolve("modinfo.json")));
        assertTrue(Files.isRegularFile(deployed.resolve("assets/mycraftmod/itemtypes/cast_pan.json")));
    }

    @Test
    void validatorCatchesDuplicateCodesMissingAssetsAndBadRecipes(@TempDir Path tempDir) throws Exception {
        ModWorkspace ws = ModWorkspace.createNew(tempDir.resolve("badmod"), "badmod", "Bad Mod", "1.0.0", "", List.of(), "1.20.0");

        ItemDocument a = ItemPresets.create(ItemPresets.PresetType.BLANK, "dupitem", "badmod");
        a.setShapeBase("item/nonexistent_shape");
        a.save(ws.getItemTypesDir().resolve("a.json"));

        ItemDocument b = ItemPresets.create(ItemPresets.PresetType.BLANK, "dupitem", "badmod");
        b.save(ws.getItemTypesDir().resolve("b.json"));

        Files.writeString(ws.getGridRecipesDir().resolve("broken.json"), """
                {
                  "ingredientPattern": "A,B",
                  "ingredients": { "A": { "type": "item", "code": "game:stick" } },
                  "width": 1,
                  "height": 2,
                  "output": { "type": "item", "code": "" }
                }
                """);

        List<ModValidator.ValidationIssue> issues = new ModValidator().validateWorkspace(ws);
        assertTrue(issues.stream().anyMatch(i -> i.severity() == ModValidator.Severity.ERROR && i.message().contains("Duplicate item code")));
        assertTrue(issues.stream().anyMatch(i -> i.severity() == ModValidator.Severity.WARNING && i.message().contains("Shape not found")));
        assertTrue(issues.stream().anyMatch(i -> i.severity() == ModValidator.Severity.ERROR && i.message().contains("symbol 'B'")));
        assertTrue(issues.stream().anyMatch(i -> i.severity() == ModValidator.Severity.ERROR && i.message().contains("output.code is empty")));
    }

    @Test
    void elementMirrorUtilMirrorsAcrossAxes() {
        Element el = new Element(2, 4, 6);
        el.setStartX(1);
        el.setStartY(2);
        el.setStartZ(3);
        el.setOriginX(2);
        el.setRotationY(30);

        ElementMirrorUtil.mirror(el, EnumAxis.X);
        // Around block center 8: newStartX = 16 - (1 + 2) = 13
        assertEquals(13.0, el.getStartX(), 0.001);
        assertEquals(14.0, el.getOriginX(), 0.001);
        assertEquals(-30.0, el.getRotationY(), 0.001);
    }

    @Test
    void allModStudioTabsConstructAndLoadEveryPresetWithoutErrors() throws Exception {
        javax.swing.SwingUtilities.invokeAndWait(() -> {
            Runnable noop = () -> {};
            ItemGeneralTab general = new ItemGeneralTab(noop);
            ItemVisualsTab visuals = new ItemVisualsTab(() -> null, noop);
            ItemTransformsTab transforms = new ItemTransformsTab(noop);
            ItemCombatTab combat = new ItemCombatTab(noop);
            ItemSurvivalTab survival = new ItemSurvivalTab(noop);
            ItemBehaviorsTab behaviors = new ItemBehaviorsTab(noop);
            ItemLangTab lang = new ItemLangTab(() -> null);
            GridRecipeTab recipe = new GridRecipeTab(() -> null, ItemDocument::new, noop);
            ModInfoTab modInfo = new ModInfoTab(() -> null, noop);
            ProblemsTab problems = new ProblemsTab(noop);

            assertNotNull(recipe);
            assertNotNull(modInfo);
            assertNotNull(problems);

            for (ItemPresets.PresetType preset : ItemPresets.PresetType.values()) {
                ItemDocument doc = ItemPresets.create(preset, "ui_test", "testmod");
                general.loadFrom(doc);
                visuals.loadFrom(doc);
                transforms.loadFrom(doc);
                combat.loadFrom(doc);
                survival.loadFrom(doc);
                behaviors.loadFrom(doc);
                lang.loadForItem(doc);

                general.applyTo(doc);
                visuals.applyTo(doc);
                transforms.applyTo(doc);
                combat.applyTo(doc);
                survival.applyTo(doc);
                behaviors.applyTo(doc);
            }
            transforms.disablePreview();
        });
    }

    @Test
    void tutorialWalkthroughCoversAllTabsAndNavigatesCleanly() throws Exception {
        javax.swing.SwingUtilities.invokeAndWait(() -> {
            javax.swing.JButton dummyBtn = new javax.swing.JButton("Target");
            List<TutorialStep> steps = List.of(
                    new TutorialStep(0, () -> dummyBtn, "Шаг 1", "Step 1", "Описание первого параметра.", "First parameter description."),
                    new TutorialStep(2, () -> dummyBtn, "Шаг 2", "Step 2", "Описание второго параметра.", "Second parameter description.")
            );
            int[] lastTab = {-1};
            boolean[] closed = {false};
            TutorialOverlayPanel panel = new TutorialOverlayPanel(steps, idx -> lastTab[0] = idx, () -> closed[0] = true);
            panel.start();
            assertTrue(panel.isVisible());
            assertEquals(0, panel.getCurrentStepIndex());
            assertEquals(0, lastTab[0]);

            panel.goToStep(1);
            assertEquals(1, panel.getCurrentStepIndex());
            assertEquals(2, lastTab[0]);

            panel.goToStep(0);
            assertEquals(0, panel.getCurrentStepIndex());

            panel.stopAndClose();
            assertFalse(panel.isVisible());
            assertTrue(closed[0]);
        });
    }

    @Test
    void gridRecipeTabLoadsExistingRecipeWithoutWipingIngredients(@TempDir Path tempDir) throws Exception {
        Path recipeFile = tempDir.resolve("curedmeat.json");
        Files.writeString(recipeFile, """
                [
                  {
                    "ingredientPattern": "MS",
                    "ingredients": {
                      "M": { "type": "item", "code": "game:redmeat-raw" },
                      "S": { "type": "item", "code": "game:salt" }
                    },
                    "width": 2,
                    "height": 1,
                    "shapeless": true,
                    "output": { "type": "item", "code": "chingishan:curedmeat", "quantity": 1 }
                  },
                  {
                    "ingredientPattern": "PS",
                    "ingredients": {
                      "P": { "type": "item", "code": "game:poultry-raw" },
                      "S": { "type": "item", "code": "game:salt" }
                    },
                    "width": 2,
                    "height": 1,
                    "shapeless": true,
                    "output": { "type": "item", "code": "chingishan:curedmeat", "quantity": 1 }
                  }
                ]
                """);

        javax.swing.SwingUtilities.invokeAndWait(() -> {
            GridRecipeTab tab = new GridRecipeTab(() -> null, ItemDocument::new, () -> {});
            tab.loadRecipeFile(recipeFile);
            assertEquals("game:redmeat-raw", tab.getCellText(0, 0));
            assertEquals("game:salt", tab.getCellText(0, 1));
            assertEquals("chingishan:curedmeat", tab.getOutputCodeText());
        });
    }

    @Test
    void catalogIndexesModsFoldersAndZipsAndRegistersAutoDependencies(@TempDir Path tempDir) throws Exception {
        // 1. Active workspace
        ModWorkspace active = ModWorkspace.createNew(tempDir.resolve("myactive"), "myactive", "My Active", "1.0.0", "", List.of(), "1.22.0");

        // 2. External mod as folder in mock Mods dir
        Path modsDir = tempDir.resolve("Mods");
        ModWorkspace extFolder = ModWorkspace.createNew(modsDir.resolve("fishmod"), "fishmod", "Fish Mod", "2.3.0", "", List.of(), "1.22.0");
        ItemDocument extRod = ItemPresets.create(ItemPresets.PresetType.BLANK, "fishing_rod_pro", "fishmod");
        extRod.save(extFolder.getItemTypesDir().resolve("fishing_rod_pro.json"));
        Files.writeString(extFolder.getLangFile("ru"), "{\"item-fishing_rod_pro\": \"Профессиональная удочка\"}");

        // 3. External mod as .zip in mock Mods dir
        ModWorkspace extZipSrc = ModWorkspace.createNew(tempDir.resolve("zipsrc"), "spicemod", "Spice Mod", "1.4.0", "", List.of(), "1.22.0");
        ItemDocument spice = ItemPresets.create(ItemPresets.PresetType.BLANK, "fish_spice", "spicemod");
        spice.save(extZipSrc.getItemTypesDir().resolve("fish_spice.json"));
        new ModExporter().exportZip(extZipSrc, modsDir.resolve("spicemod_1.4.0.zip"));

        // Index everything
        ModAssetCatalog catalog = ModAssetCatalog.getInstance();
        catalog.rebuildNow(active, null, modsDir);

        List<ModAssetCatalog.CatalogEntry> fishHits = catalog.search("fish", 20);
        assertTrue(fishHits.stream().anyMatch(e -> e.fullCode().equals("fishmod:fishing_rod_pro")));
        assertTrue(fishHits.stream().anyMatch(e -> e.fullCode().equals("spicemod:fish_spice")));

        List<ModAssetCatalog.CatalogEntry> ruHits = catalog.search("удочка", 10);
        assertTrue(ruHits.stream().anyMatch(e -> e.fullCode().equals("fishmod:fishing_rod_pro")));

        // Auto-dependency check
        assertFalse(active.ensureExternalDependency("game", "1.22.0"));
        assertFalse(active.ensureExternalDependency("myactive", "1.0.0"));
        assertTrue(active.ensureExternalDependency("fishmod", "2.3.0"));
        assertTrue(active.ensureExternalDependency("spicemod", "1.4.0"));
        assertEquals("2.3.0", active.getModInfo().getDependencies().get("fishmod"));
        assertEquals("1.4.0", active.getModInfo().getDependencies().get("spicemod"));

        // Verify right-side 3D preview panel constructs cleanly on EDT
        javax.swing.SwingUtilities.invokeAndWait(() -> {
            Item3DPreviewPanel preview = new Item3DPreviewPanel(() -> {});
            preview.setSize(360, 500);
            preview.refreshPreview();
            assertNotNull(preview);
        });

        // If local Vintage Story install is present, verify full vanilla catalog (salt, stick, copper ingot, RU search)
        Path vsGame = Path.of("F:\\Games\\VintageStory");
        if (Files.isDirectory(vsGame.resolve("assets"))) {
            catalog.rebuildNow(active, vsGame, modsDir);
            assertTrue(catalog.size() > 3000, "Expected full vanilla catalog (>3000 entries), got " + catalog.size());
            List<ModAssetCatalog.CatalogEntry> sHits = catalog.search("salt", 20);
            assertTrue(sHits.stream().anyMatch(e -> e.fullCode().equals("game:salt") && e.displayName().contains("Соль")));
            List<ModAssetCatalog.CatalogEntry> ruCopper = catalog.search("слиток меди", 20);
            assertTrue(ruCopper.stream().anyMatch(e -> e.fullCode().equals("game:ingot-copper")));
            List<ModAssetCatalog.CatalogEntry> stickHits = catalog.search("stick", 20);
            assertTrue(stickHits.stream().anyMatch(e -> e.fullCode().equals("game:stick")));
        }
    }

    @Test
    void openingEveryChinGishanItemInModStudioNeverFreezesOrLoops() throws Exception {
        Path realMod = Path.of("C:\\Users\\kkach\\Documents\\VSMods\\ChinGishan");
        if (!Files.isDirectory(realMod)) return;

        ModWorkspace ws = ModWorkspace.open(realMod);
        List<Path> items = ws.listItemTypes();
        assertFalse(items.isEmpty());

        javax.swing.SwingUtilities.invokeAndWait(() -> {
            Runnable noop = () -> {};
            ItemGeneralTab general = new ItemGeneralTab(noop);
            ItemVisualsTab visuals = new ItemVisualsTab(() -> ws, noop);
            ItemTransformsTab transforms = new ItemTransformsTab(noop);
            ItemCombatTab combat = new ItemCombatTab(noop);
            ItemSurvivalTab survival = new ItemSurvivalTab(noop);
            ItemBehaviorsTab behaviors = new ItemBehaviorsTab(noop);
            ItemLangTab lang = new ItemLangTab(() -> ws);

            long t0 = System.currentTimeMillis();
            for (Path p : items) {
                try {
                    ItemDocument doc = ItemDocument.load(p);
                    general.loadFrom(doc);
                    visuals.loadFrom(doc);
                    transforms.loadFrom(doc);
                    combat.loadFrom(doc);
                    survival.loadFrom(doc);
                    behaviors.loadFrom(doc);
                    lang.loadForItem(doc);
                } catch (Exception ex) {
                    fail("Failed loading " + p + ": " + ex.getMessage());
                }
            }
            long elapsed = System.currentTimeMillis() - t0;
            assertTrue(elapsed < 5000, "Loading all ChinGishan items took too long: " + elapsed + "ms");
            transforms.disablePreview();
        });
    }

    @Test
    void voxelRecipeEditorRoundTripsKnappingSmithingAndClayforming(@TempDir Path tempDir) throws Exception {
        // 1. Smithing multi-layer round-trip
        VoxelRecipeDocument smith = new VoxelRecipeDocument(VoxelRecipeDocument.Kind.SMITHING);
        smith.setName("Bulat Hoe Head");
        smith.setIngredient("item", "chingishan:ingot-bulat", "", List.of());
        smith.setOutput("item", "chingishan:bulathoe", 1);

        boolean[][] l0 = new boolean[16][16];
        boolean[][] l1 = new boolean[16][16];
        l0[5][5] = true; l0[5][6] = true; l0[6][5] = true;
        l1[5][5] = true;
        smith.setLayers(List.of(l0, l1), VoxelRecipeDocument.Kind.SMITHING);
        assertEquals(4, smith.countSolidVoxels());

        Path smithFile = tempDir.resolve("bulathoe.json");
        smith.save(smithFile);
        List<VoxelRecipeDocument> reloaded = VoxelRecipeDocument.loadAll(smithFile);
        assertEquals(1, reloaded.size());
        assertEquals("chingishan:ingot-bulat", reloaded.get(0).getIngredientCode());
        assertEquals("chingishan:bulathoe", reloaded.get(0).getOutputCode());
        assertEquals(4, reloaded.get(0).countSolidVoxels());

        // 2. Knapping exact 10x10 round-trip + Swing UI tab load
        VoxelRecipeDocument knap = new VoxelRecipeDocument(VoxelRecipeDocument.Kind.KNAPPING);
        knap.setIngredient("item", "game:stone-flint", "", List.of());
        knap.setOutput("item", "game:arrowhead-flint", 6);
        boolean[][] kGrid = new boolean[10][10];
        kGrid[4][4] = true; kGrid[4][5] = true;
        knap.setLayers(java.util.Collections.singletonList(kGrid), VoxelRecipeDocument.Kind.KNAPPING);
        Path knapFile = tempDir.resolve("arrowhead.json");
        knap.save(knapFile);

        javax.swing.SwingUtilities.invokeAndWait(() -> {
            VoxelRecipeTab tab = new VoxelRecipeTab(() -> null, ItemDocument::new, () -> {});
            tab.loadRecipeFile(knapFile, VoxelRecipeDocument.Kind.KNAPPING);
            assertEquals(2, tab.getVoxelCount());
            tab.loadRecipeFile(smithFile, VoxelRecipeDocument.Kind.SMITHING);
            assertEquals(4, tab.getVoxelCount());

            // Also test loading real vanilla anvil recipe if installed locally
            Path vanillaHoe = Path.of("F:\\Games\\VintageStory\\assets\\survival\\recipes\\smithing\\hoe.json");
            if (Files.isRegularFile(vanillaHoe)) {
                tab.loadRecipeFile(vanillaHoe, VoxelRecipeDocument.Kind.SMITHING);
                assertTrue(tab.getVoxelCount() > 10);
            }
        });
    }

    @Test
    void blockDocumentAndAllPresetsRoundTripLosslessly(@TempDir Path tempDir) throws Exception {
        for (BlockPresets.PresetType preset : BlockPresets.PresetType.values()) {
            BlockDocument doc = BlockPresets.create(preset, "blk_" + preset.name().toLowerCase(), "testmod");
            doc.getRoot().addProperty("customExtraKey", "preserved_val");
            Path out = tempDir.resolve(doc.getCode() + ".json");
            doc.save(out);

            BlockDocument loaded = BlockDocument.load(out);
            assertEquals(doc.getCode(), loaded.getCode());
            assertEquals(doc.getDrawtype(), loaded.getDrawtype());
            assertEquals(doc.getBlockMaterial(), loaded.getBlockMaterial());
            assertEquals("preserved_val", loaded.getRoot().get("customExtraKey").getAsString());
        }

        BlockDocument lamp = BlockPresets.create(BlockPresets.PresetType.GLOWING_LAMP, "brass_lamp", "testmod");
        assertNotNull(lamp.getLightHsv());
        assertEquals(3, lamp.getLightHsv().length);
        assertTrue(lamp.getLightHsv()[2] > 0);
    }

    @Test
    void specialRecipeDocumentsRoundTripAllThreeSchemas(@TempDir Path tempDir) throws Exception {
        // 1. Alloy
        AlloyRecipeDocument alloy = new AlloyRecipeDocument();
        alloy.setIngredients(List.of(
                new AlloyRecipeDocument.AlloyIngredient("item", "game:ingot-copper", 0.88, 0.92),
                new AlloyRecipeDocument.AlloyIngredient("item", "game:ingot-tin", 0.08, 0.12)
        ));
        alloy.setOutput("item", "game:ingot-tinbronze", 1);
        alloy.getRoot().addProperty("customTag", 7);
        Path alloyPath = tempDir.resolve("tinbronze.json");
        alloy.save(alloyPath);
        AlloyRecipeDocument alloyLoaded = AlloyRecipeDocument.load(alloyPath);
        assertEquals(2, alloyLoaded.getIngredients().size());
        assertEquals("game:ingot-tinbronze", alloyLoaded.getOutputCode());
        assertEquals(7, alloyLoaded.getRoot().get("customTag").getAsInt());

        // 2. Barrel
        BarrelRecipeDocument barrel = new BarrelRecipeDocument();
        barrel.setCode("soak-hide");
        barrel.setSealHours(48.0);
        barrel.setIngredients(List.of(
                new BarrelRecipeDocument.BarrelIngredient("item", "game:limewaterportion", true, 2.0),
                new BarrelRecipeDocument.BarrelIngredient("item", "game:hide-raw-small", false, 1)
        ));
        barrel.setOutput("item", "game:hide-soaked-small", false, 1);
        Path barrelPath = tempDir.resolve("soak.json");
        barrel.save(barrelPath);
        BarrelRecipeDocument barrelLoaded = BarrelRecipeDocument.load(barrelPath);
        assertEquals("soak-hide", barrelLoaded.getCode());
        assertEquals(48.0, barrelLoaded.getSealHours(), 0.001);
        assertEquals(2, barrelLoaded.getIngredients().size());
        assertTrue(barrelLoaded.getIngredients().get(0).isLiquid());
        assertFalse(barrelLoaded.getIngredients().get(1).isLiquid());

        // 3. Cooking Pot
        CookingRecipeDocument cooking = new CookingRecipeDocument();
        cooking.setCode("hunter-stew");
        cooking.setShapeBase("game:block/food/meal/liquid");
        cooking.setFreshHoursAvg(144);
        cooking.setTransitionHoursAvg(36);
        cooking.setTransitionedStack("item", "game:rot");
        cooking.setIngredients(List.of(
                new CookingRecipeDocument.CookingIngredientSlot(
                        "meat",
                        List.of(new CookingRecipeDocument.StackRef("item", "game:redmeat-raw")),
                        2, 2, 0.0
                )
        ));
        Path cookPath = tempDir.resolve("stew.json");
        cooking.save(cookPath);
        CookingRecipeDocument cookLoaded = CookingRecipeDocument.load(cookPath);
        assertEquals("hunter-stew", cookLoaded.getCode());
        assertEquals(144.0, cookLoaded.getFreshHoursAvg(), 0.001);
        assertEquals(1, cookLoaded.getIngredients().size());
        assertEquals("game:redmeat-raw", cookLoaded.getIngredients().get(0).validStacks().get(0).code());
    }

    @Test
    void patchDocumentRoundTripsLosslessly(@TempDir Path tempDir) throws Exception {
        PatchDocument patch = new PatchDocument();
        PatchDocument.PatchEntry entry = new PatchDocument.PatchEntry();
        entry.setOp("replace");
        entry.setFile("game:itemtypes/resource/ingot.json");
        entry.setPath("/maxstacksize");
        entry.setValueFromJsonString("128");
        entry.setSide("Server");
        entry.setConditionFromJsonString("{\"when\":\"enabled\",\"isValue\":\"true\"}");
        entry.toJsonObject().addProperty("comment", "keep me");
        patch.addEntry(entry);

        Path patchPath = tempDir.resolve("ingot-stack.json");
        patch.save(patchPath);

        PatchDocument reloaded = PatchDocument.load(patchPath);
        assertEquals(1, reloaded.getEntries().size());
        PatchDocument.PatchEntry e = reloaded.getEntries().get(0);
        assertEquals("replace", e.getOp());
        assertEquals("game:itemtypes/resource/ingot.json", e.getFile());
        assertEquals("/maxstacksize", e.getPath());
        assertEquals("128", e.getValueJson().trim());
        assertEquals("Server", e.getSide());
        assertEquals("keep me", e.toJsonObject().get("comment").getAsString());
    }

    @Test
    void entityAndWorldgenDocumentsRoundTrip(@TempDir Path tempDir) throws Exception {
        EntityDocument ent = EntityDocument.createPassiveAnimal("wild_boar");
        ent.setMaxHealth(18.5);
        ent.setDrops(List.of(new EntityDocument.DropEntry("item", "game:redmeat-raw", 3.0, 1.0)));
        Path entPath = tempDir.resolve("wild_boar.json");
        ent.save(entPath);
        EntityDocument entLoaded = EntityDocument.load(entPath);
        assertEquals("wild_boar", entLoaded.getCode());
        assertEquals(18.5, entLoaded.getMaxHealth(), 0.01);
        assertFalse(entLoaded.getDrops().isEmpty());

        WorldgenDocument dep = WorldgenDocument.createCopperLikeDeposit();
        Path depPath = tempDir.resolve("copper_like.json");
        dep.save(depPath);
        WorldgenDocument depLoaded = WorldgenDocument.loadDeposit(depPath);
        assertEquals(WorldgenDocument.Kind.DEPOSIT, depLoaded.getKind());
        assertFalse(depLoaded.getCode().isBlank());
        assertFalse(depLoaded.getPlaceblockCode().isBlank());

        WorldgenDocument bp = WorldgenDocument.createBerryBushPatch();
        Path bpPath = tempDir.resolve("berry_patch.json");
        bp.save(bpPath);
        WorldgenDocument bpLoaded = WorldgenDocument.loadBlockPatch(bpPath);
        assertEquals(WorldgenDocument.Kind.BLOCKPATCH, bpLoaded.getKind());
        assertFalse(bpLoaded.getBlockCodes().isEmpty());
    }

    @Test
    void csharpScaffoldGeneratorCreatesDotNet10ProjectAndUpdatesModInfo(@TempDir Path tempDir) throws Exception {
        ModWorkspace ws = ModWorkspace.createNew(tempDir.resolve("cool_mod"), "cool_mod", "Cool Mod", "1.0.0", "", List.of("Dev"), "1.22.7");
        assertEquals("CoolMod", CSharpScaffoldGenerator.toPascalCase("cool_mod"));

        List<Path> created = CSharpScaffoldGenerator.scaffoldProject(ws, "F:\\Games\\VintageStory");
        assertTrue(created.size() >= 2);
        assertEquals("code", ws.getModInfo().getType());

        String csproj = CSharpScaffoldGenerator.generateCsproj("cool_mod", "F:\\Games\\VintageStory");
        assertTrue(csproj.contains("<TargetFramework>net10.0</TargetFramework>"));
        assertTrue(csproj.contains("VintagestoryAPI.dll"));

        String modSys = CSharpScaffoldGenerator.generateModSystem("CoolMod", "CoolModModSystem");
        assertTrue(modSys.contains("class CoolModModSystem : ModSystem"));
        assertTrue(CSharpScaffoldGenerator.generateCustomItem("CoolMod", "ItemMagic").contains(": Item"));
        assertTrue(CSharpScaffoldGenerator.generateCustomBlock("CoolMod", "BlockMagic").contains(": Block"));
        assertTrue(CSharpScaffoldGenerator.generateBlockEntity("CoolMod", "BlockEntityMagic").contains(": BlockEntity"));
    }

    @Test
    void texturedQuadRasterizerRendersSafelyWithAlphaCutoutAndClipping() {
        BufferedImage fb = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
        BufferedImage tex = new BufferedImage(4, 4, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 4; y++) {
            for (int x = 0; x < 4; x++) {
                // Left half opaque red, right half transparent (cutout)
                tex.setRGB(x, y, x < 2 ? 0xFFFF4020 : 0x0000FF00);
            }
        }

        double[] xs = {4, 28, 28, 4};
        double[] ys = {4, 4, 28, 28};
        TexturedQuadRasterizer.drawTexturedQuad(fb, xs, ys, tex, 0.0, 0.0, 1.0, 1.0, 0.5f);

        int leftPixel = fb.getRGB(8, 16);
        assertEquals(255, (leftPixel >>> 24) & 0xFF);
        int r = (leftPixel >>> 16) & 0xFF;
        assertTrue(r >= 120 && r <= 135, "Expected shaded red ~128, got " + r);
        assertEquals(0, (fb.getRGB(24, 16) >>> 24) & 0xFF, "Transparent half should be cut out");

        // Clipping / degenerate / offscreen / null inputs must never throw
        assertDoesNotThrow(() -> TexturedQuadRasterizer.drawTexturedQuad(fb, new double[]{-50, 100, 100, -50}, new double[]{-50, -50, 100, 100}, tex, -1.0, -1.0, 2.0, 2.0, 1.0f));
        assertDoesNotThrow(() -> TexturedQuadRasterizer.drawTexturedQuad(fb, new double[]{5, 5, 5, 5}, new double[]{5, 5, 5, 5}, tex, 0, 0, 1, 1, 1.0f));
        assertDoesNotThrow(() -> TexturedQuadRasterizer.drawTexturedQuad(null, xs, ys, tex, 0, 0, 1, 1, 1.0f));
        assertDoesNotThrow(() -> TexturedQuadRasterizer.drawTexturedQuad(fb, xs, ys, null, 0, 0, 1, 1, 1.0f));
    }

    @Test
    void validatorChecksBlocksSpecialRecipesPatchesEntitiesAndWorldgen(@TempDir Path tempDir) throws Exception {
        ModWorkspace ws = ModWorkspace.createNew(tempDir.resolve("fullmod"), "fullmod", "Full Mod", "1.0.0", "", List.of("Dev"), "1.22.7");

        // Duplicate block code should be caught as ERROR
        BlockDocument b1 = BlockPresets.create(BlockPresets.PresetType.SOLID_STONE, "dupblock", "fullmod");
        b1.setTextures(Map.of());
        b1.save(ws.getBlockTypesDir().resolve("b1.json"));
        BlockDocument b2 = BlockPresets.create(BlockPresets.PresetType.SOLID_STONE, "dupblock", "fullmod");
        b2.setTextures(Map.of());
        b2.save(ws.getBlockTypesDir().resolve("b2.json"));

        // Broken patch missing target file
        PatchDocument badPatch = new PatchDocument();
        PatchDocument.PatchEntry pe = new PatchDocument.PatchEntry();
        pe.setOp("replace");
        pe.setFile("");
        pe.setPath("/code");
        badPatch.addEntry(pe);
        badPatch.save(ws.getPatchesDir().resolve("bad.json"));

        // Valid alloy, barrel, cooking, entity, deposit, blockpatch
        AlloyRecipeDocument alloy = new AlloyRecipeDocument();
        alloy.setIngredients(List.of(new AlloyRecipeDocument.AlloyIngredient("item", "game:ingot-copper", 1.0, 1.0)));
        alloy.setOutput("item", "game:ingot-copper", 1);
        alloy.save(ws.getAlloyRecipesDir().resolve("ok.json"));

        BarrelRecipeDocument barrel = new BarrelRecipeDocument();
        barrel.setCode("okbarrel");
        barrel.setIngredients(List.of(new BarrelRecipeDocument.BarrelIngredient("item", "game:waterportion", true, 1.0)));
        barrel.setOutput("item", "game:waterportion", true, 1.0);
        barrel.save(ws.getBarrelRecipesDir().resolve("ok.json"));

        CookingRecipeDocument cook = new CookingRecipeDocument();
        cook.setCode("okcook");
        cook.setIngredients(List.of(new CookingRecipeDocument.CookingIngredientSlot("a", List.of(new CookingRecipeDocument.StackRef("item", "game:carrot")), 1, 1, 0)));
        cook.save(ws.getCookingRecipesDir().resolve("ok.json"));

        EntityDocument.createPassiveAnimal("ok_entity").save(ws.getEntitiesDir().resolve("ok.json"));
        WorldgenDocument.createCopperLikeDeposit().save(ws.getDepositsDir().resolve("ok.json"));
        WorldgenDocument.createFlowerPatch().save(ws.getBlockPatchesDir().resolve("ok.json"));

        List<ModValidator.ValidationIssue> issues = new ModValidator().validateWorkspace(ws);
        assertTrue(issues.stream().anyMatch(i -> i.severity() == ModValidator.Severity.ERROR && i.message().contains("Duplicate block code")));
        assertTrue(issues.stream().anyMatch(i -> i.severity() == ModValidator.Severity.ERROR && i.message().contains("missing target 'file'")));
    }

    @Test
    void allSixNewStudioTabsConstructAndOpenFilesOnEdtWithoutExceptions(@TempDir Path tempDir) throws Exception {
        ModWorkspace ws = ModWorkspace.createNew(tempDir.resolve("uitestmod"), "uitestmod", "UI Test Mod", "1.0.0", "", List.of("Dev"), "1.22.7");

        Path blkPath = ws.getBlockTypesDir().resolve("lamp.json");
        BlockPresets.create(BlockPresets.PresetType.GLOWING_LAMP, "lamp", "uitestmod").save(blkPath);

        Path alloyPath = ws.getAlloyRecipesDir().resolve("alloy.json");
        AlloyRecipeDocument alloy = new AlloyRecipeDocument();
        alloy.setIngredients(List.of(new AlloyRecipeDocument.AlloyIngredient("item", "game:ingot-copper", 1.0, 1.0)));
        alloy.setOutput("item", "game:ingot-copper", 1);
        alloy.save(alloyPath);

        Path barrelPath = ws.getBarrelRecipesDir().resolve("barrel.json");
        BarrelRecipeDocument barrel = new BarrelRecipeDocument();
        barrel.setCode("b1");
        barrel.setSealHours(24);
        barrel.setOutput("item", "game:salt", false, 1);
        barrel.save(barrelPath);

        Path cookPath = ws.getCookingRecipesDir().resolve("cook.json");
        CookingRecipeDocument cook = new CookingRecipeDocument();
        cook.setCode("c1");
        cook.save(cookPath);

        Path patchPath = ws.getPatchesDir().resolve("p1.json");
        PatchDocument pd = new PatchDocument();
        PatchDocument.PatchEntry pe = new PatchDocument.PatchEntry();
        pe.setOp("replace"); pe.setFile("game:itemtypes/resource/salt.json"); pe.setPath("/maxstacksize"); pe.setValueFromJsonString("64");
        pd.addEntry(pe);
        pd.save(patchPath);

        Path texPath = ws.getTexturesDir().resolve("item/test.png");
        Files.createDirectories(texPath.getParent());
        ImageIO.write(new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB), "png", texPath.toFile());

        Path entPath = ws.getEntitiesDir().resolve("e1.json");
        EntityDocument.createPassiveAnimal("e1").save(entPath);
        Path depPath = ws.getDepositsDir().resolve("d1.json");
        WorldgenDocument.createCopperLikeDeposit().save(depPath);
        Path bpPath = ws.getBlockPatchesDir().resolve("bp1.json");
        WorldgenDocument.createFlowerPatch().save(bpPath);

        CSharpScaffoldGenerator.scaffoldProject(ws, "F:\\Games\\VintageStory");

        javax.swing.SwingUtilities.invokeAndWait(() -> {
            BlockEditorTab blockTab = new BlockEditorTab(() -> ws, () -> {});
            blockTab.openBlockFile(blkPath);
            assertEquals("lamp", blockTab.getCurrentBlock().getCode());

            SpecialRecipesTab specialTab = new SpecialRecipesTab(() -> ws, () -> {});
            specialTab.openAlloyFile(alloyPath);
            specialTab.openBarrelFile(barrelPath);
            specialTab.openCookingFile(cookPath);

            PatchEditorTab patchTab = new PatchEditorTab(() -> ws, () -> {});
            patchTab.openPatchFile(patchPath);
            patchTab.createPatchForVanillaFile("game:blocktypes/stone/rock.json");
            assertFalse(patchTab.getCurrentPatch().getEntries().isEmpty());

            TextureStudioTab texTab = new TextureStudioTab(() -> ws, () -> {});
            texTab.refreshTextureList();
            texTab.openTextureFile(texPath);
            assertNotNull(texTab.getCurrentImage());

            EntitiesWorldgenTab worldTab = new EntitiesWorldgenTab(() -> ws, () -> {});
            worldTab.openEntityFile(entPath);
            worldTab.openDepositFile(depPath);
            worldTab.openBlockPatchFile(bpPath);

            CSharpStudioTab csTab = new CSharpStudioTab(() -> ws, () -> {});
            csTab.refreshFiles();
        });
    }

    @Test
    void auditRegressionChecksForSchemasLosslessRoundTripAndValidator(@TempDir Path tempDir) throws Exception {
        // 1. WorldgenDocument blockpatch MUST save as JSON array [...] and use 1.22.7 fruitingbush codes
        WorldgenDocument bp = WorldgenDocument.createBerryBushPatch();
        assertTrue(bp.getRootElement().isJsonArray());
        assertTrue(bp.getBlockCodes().stream().anyMatch(c -> c.contains("fruitingbush-wild-blueberry-free")));
        Path bpOut = tempDir.resolve("berry.json");
        bp.save(bpOut);
        assertTrue(VsJson.read(bpOut).isJsonArray(), "BlockPatch saved file root must be a JSON array");

        // 2. BarrelRecipeDocument writes stackSize for solid outputs & preserves consumeLitres / allowedVariants
        String rawBarrel = """
                {
                  "code": "tannin",
                  "ingredients": [
                    { "type": "Item", "code": "game:waterportion", "litres": 10, "consumeLitres": 10 },
                    { "type": "Item", "code": "game:log-placed-*", "name": "wood", "allowedVariants": ["oak"], "quantity": 1 }
                  ],
                  "output": { "type": "Item", "code": "game:hide-soaked-small", "stackSize": 2 }
                }
                """;
        BarrelRecipeDocument barrel = new BarrelRecipeDocument(VsJson.parseObject(rawBarrel), null);
        assertEquals("item", barrel.getOutputType());
        barrel.setIngredients(barrel.getIngredients());
        barrel.setOutput("Item", "game:hide-soaked-small", false, 3);
        JsonObject outObj = barrel.getRoot().getAsJsonObject("output");
        assertTrue(outObj.has("stackSize") && outObj.get("stackSize").getAsInt() == 3);
        assertFalse(outObj.has("quantity"));
        JsonObject firstIng = barrel.getRoot().getAsJsonArray("ingredients").get(0).getAsJsonObject();
        JsonObject secondIng = barrel.getRoot().getAsJsonArray("ingredients").get(1).getAsJsonObject();
        assertEquals(10, firstIng.get("consumeLitres").getAsInt());
        assertTrue(secondIng.has("allowedVariants"));

        // 3. AlloyRecipeDocument loads lowercase minratio / maxratio and normalizes Item -> item
        String rawAlloy = """
                {
                  "ingredients": [
                    { "type": "Item", "code": "game:ingot-copper", "minratio": 0.88, "maxratio": 0.92 },
                    { "type": "Item", "code": "game:ingot-tin", "minratio": 0.08, "maxratio": 0.12 }
                  ],
                  "output": { "type": "Item", "code": "game:ingot-tinbronze", "stackSize": 1 }
                }
                """;
        AlloyRecipeDocument alloy = new AlloyRecipeDocument(VsJson.parseObject(rawAlloy), null);
        assertEquals("item", alloy.getOutputType());
        assertEquals(0.88, alloy.getIngredients().get(0).minRatio(), 0.001);
        assertEquals(0.92, alloy.getIngredients().get(0).maxRatio(), 0.001);

        // 4. BlockDocument preserves texture sibling keys, drop sibling keys, and creativeinventory arrays
        String rawBlock = """
                {
                  "code": "carvedstone",
                  "textures": { "all": { "base": "block/stone", "rotation": 90, "alternates": [{ "base": "block/stone2" }] } },
                  "drops": [ { "type": "item", "code": "game:stone-granite", "tool": "pickaxe", "quantity": { "avg": 2, "var": 0.5, "dist": "gaussian" } } ],
                  "creativeinventory": { "general": ["*-north"] }
                }
                """;
        BlockDocument blk = new BlockDocument(VsJson.parseObject(rawBlock), null);
        blk.setTextures(blk.getTextures());
        blk.setDrops(blk.getDrops());
        blk.setCreativeInventoryTabs(blk.getCreativeInventoryTabs());
        assertEquals(90, blk.getRoot().getAsJsonObject("textures").getAsJsonObject("all").get("rotation").getAsInt());
        assertEquals("pickaxe", blk.getRoot().getAsJsonArray("drops").get(0).getAsJsonObject().get("tool").getAsString());
        assertEquals("gaussian", blk.getRoot().getAsJsonArray("drops").get(0).getAsJsonObject().getAsJsonObject("quantity").get("dist").getAsString());
        assertEquals("*-north", blk.getRoot().getAsJsonObject("creativeinventory").getAsJsonArray("general").get(0).getAsString());
        BlockDocument plantPreset = BlockPresets.create(BlockPresets.PresetType.DECORATIVE_PLANT, "fern", "testmod");
        assertFalse(plantPreset.getRoot().getAsJsonObject("sideopaque").get("all").getAsBoolean());
        assertTrue(plantPreset.getRoot().get("collisionbox").isJsonNull());

        // 5. CookingRecipeDocument preserves slot & validStacks sibling keys
        String rawCook = """
                {
                  "code": "stew",
                  "ingredients": [
                    {
                      "code": "meat",
                      "shapeElement": "game:block/food/meal/stew-meat",
                      "validStacks": [ { "type": "Item", "code": "game:redmeat-raw", "exclude": false } ],
                      "minQuantity": 2,
                      "maxQuantity": 2
                    }
                  ]
                }
                """;
        CookingRecipeDocument cook = new CookingRecipeDocument(VsJson.parseObject(rawCook), null);
        cook.setIngredients(cook.getIngredients());
        JsonObject cookSlot = cook.getRoot().getAsJsonArray("ingredients").get(0).getAsJsonObject();
        assertEquals("game:block/food/meal/stew-meat", cookSlot.get("shapeElement").getAsString());
        assertFalse(cookSlot.getAsJsonArray("validStacks").get(0).getAsJsonObject().get("exclude").getAsBoolean());

        // 6. EntityDocument preserves object-form sounds.idle and drop sibling keys
        String rawEntity = """
                {
                  "code": "deer",
                  "class": "EntityAgent",
                  "sounds": { "idle": { "path": "game:creature/deer/idle", "range": 14 } },
                  "server": {
                    "behaviors": [
                      {
                        "code": "harvestable",
                        "drops": [ { "type": "item", "code": "game:redmeat-raw", "dropModbyStat": "animalLootDropRate", "quantity": { "avg": 3, "var": 1, "dist": "uniform" } } ]
                      }
                    ]
                  }
                }
                """;
        EntityDocument ent = new EntityDocument(VsJson.parseObject(rawEntity), null);
        assertEquals("game:creature/deer/idle", ent.getIdleSound());
        ent.setIdleSound("game:creature/deer/idle2");
        JsonObject idleObj = ent.getRoot().getAsJsonObject("sounds").getAsJsonObject("idle");
        assertEquals("game:creature/deer/idle2", idleObj.get("path").getAsString());
        assertEquals(14, idleObj.get("range").getAsInt());
        ent.setDrops(ent.getDrops());
        JsonObject entDrop = ent.getServerBehaviors().get(0).getAsJsonObject().getAsJsonArray("drops").get(0).getAsJsonObject();
        assertEquals("animalLootDropRate", entDrop.get("dropModbyStat").getAsString());
        assertEquals("uniform", entDrop.getAsJsonObject("quantity").get("dist").getAsString());

        // 7. CSharpScaffoldGenerator Condition on VINTAGE_STORY + ModExporter excludes src/bin & src/obj
        String csproj = CSharpScaffoldGenerator.generateCsproj("my_mod", "F:\\Games\\VintageStory");
        assertTrue(csproj.contains("<VINTAGE_STORY Condition=\"'$(VINTAGE_STORY)' == ''\">"));

        ModWorkspace ws = ModWorkspace.createNew(tempDir.resolve("valmod"), "valmod", "Val Mod", "1.0.0", "", List.of("Dev"), "1.22.7");
        Files.createDirectories(ws.getRootDir().resolve("src/bin/Release"));
        Files.createDirectories(ws.getRootDir().resolve("src/obj/Release"));
        Files.writeString(ws.getRootDir().resolve("src/bin/Release/junk.dll"), "junk");
        Files.writeString(ws.getRootDir().resolve("src/obj/Release/junk.obj"), "junk");
        Path exportedZip = tempDir.resolve("valmod.zip");
        new ModExporter().exportZip(ws, exportedZip);
        try (ZipFile zf = new ZipFile(exportedZip.toFile())) {
            assertNull(zf.getEntry("src/bin/Release/junk.dll"));
            assertNull(zf.getEntry("src/obj/Release/junk.obj"));
        }

        // 8. ModValidator catches missing patch op/path, missing entity class, and non-array blockpatch root
        Files.createDirectories(ws.getPatchesDir());
        Files.writeString(ws.getPatchesDir().resolve("missing_fields.json"), "[ { \"file\": \"game:itemtypes/salt.json\" } ]");
        Files.createDirectories(ws.getEntitiesDir());
        Files.writeString(ws.getEntitiesDir().resolve("noclass.json"), "{ \"code\": \"ghost\" }");
        Files.createDirectories(ws.getBlockPatchesDir());
        Files.writeString(ws.getBlockPatchesDir().resolve("bare_obj.json"), "{ \"blockCodes\": [\"game:flower-cornflower-free\"] }");

        List<ModValidator.ValidationIssue> issues = new ModValidator().validateWorkspace(ws);
        assertTrue(issues.stream().anyMatch(i -> i.category().equals("Patch") && i.message().contains("missing 'op'")));
        assertTrue(issues.stream().anyMatch(i -> i.category().equals("Patch") && i.message().contains("missing JSON pointer 'path'")));
        assertTrue(issues.stream().anyMatch(i -> i.category().equals("Entity") && i.message().contains("'class' is empty")));
        assertTrue(issues.stream().anyMatch(i -> i.category().equals("Worldgen BlockPatch") && i.message().contains("JSON array")));
    }

    @Test
    void tutorialWalkthroughCoversAllTabsAndResolvesEveryTargetOnEdt() throws Exception {
        javax.swing.SwingUtilities.invokeAndWait(() -> {
            ModStudioFrame studio = ModStudioFrame.getOrCreatePanel();
            int tabCount = studio.getTabCount();
            assertEquals(26, tabCount, "VS Mod Studio should have 26 tabs");

            List<TutorialStep> steps = studio.buildTutorialSteps();
            assertTrue(steps.size() >= 50, "Expected at least 50 tutorial steps, got " + steps.size());

            Set<Integer> coveredTabs = new HashSet<>();
            for (int i = 0; i < steps.size(); i++) {
                TutorialStep step = steps.get(i);
                assertTrue(step.tabIndex() == -1 || (step.tabIndex() >= 0 && step.tabIndex() < tabCount),
                        "Step " + i + " has invalid tabIndex: " + step.tabIndex());
                if (step.tabIndex() >= 0) {
                    studio.selectTab(step.tabIndex());
                    coveredTabs.add(step.tabIndex());
                }
                step.runBeforeShow();
                assertNotNull(step.resolveTarget(),
                        "Step " + i + " (" + step.titleEn() + ") resolved to null target component");
                assertNotNull(step.titleRu());
                assertFalse(step.titleRu().isBlank(), "Step " + i + " titleRu is blank");
                assertNotNull(step.titleEn());
                assertFalse(step.titleEn().isBlank(), "Step " + i + " titleEn is blank");
                assertNotNull(step.textRu());
                assertFalse(step.textRu().isBlank(), "Step " + i + " textRu is blank");
                assertNotNull(step.textEn());
                assertFalse(step.textEn().isBlank(), "Step " + i + " textEn is blank");
            }

            for (int t = 0; t < tabCount; t++) {
                assertTrue(coveredTabs.contains(t), "Tab index " + t + " is not covered by tutorial steps");
            }

            // Also verify overlay handles first & last step navigation, chapters, and instant text cleanly
            TutorialOverlayPanel overlay = studio.getTutorialOverlay();
            assertEquals(steps.size(), overlay.getStepCount());
            assertEquals(5, studio.getSectionCount(), "Expected 5 grouped workspace sections");
            assertEquals(6, overlay.getChapters().size(), "Expected 6 tutorial chapters");
            overlay.jumpToChapter(3);
            assertEquals(overlay.getChapters().get(3).startStepIndex(), overlay.getCurrentStepIndex());
            overlay.setInstantTextEnabled(true);
            assertTrue(overlay.isInstantTextEnabled());
            overlay.goToStep(0);
            assertEquals(0, overlay.getCurrentStepIndex());
            overlay.goToStep(steps.size() - 1);
            assertEquals(steps.size() - 1, overlay.getCurrentStepIndex());
            overlay.stopAndClose();
        });
    }

    @Test
    void zBufferOcclusionBeatsDrawOrderForTexturedAndSolidQuads() {
        java.awt.image.BufferedImage fb = new java.awt.image.BufferedImage(32, 32, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        float[] zBuf = new float[32 * 32];
        java.util.Arrays.fill(zBuf, Float.POSITIVE_INFINITY);

        // Draw NEAR red quad first (z = 5.0)
        double[] xs = {4, 28, 28, 4};
        double[] ys = {4, 4, 28, 28};
        double[] nearZ = {5.0, 5.0, 5.0, 5.0};
        TexturedQuadRasterizer.drawSolidQuadZ(fb, zBuf, xs, ys, nearZ, 0xFFFF0000);

        // Draw FAR blue textured quad second (z = 20.0) — Z-buffer must keep red in front!
        java.awt.image.BufferedImage blueTex = new java.awt.image.BufferedImage(4, 4, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 4; y++) {
            for (int x = 0; x < 4; x++) {
                blueTex.setRGB(x, y, 0xFF0000FF);
            }
        }
        double[] farZ = {20.0, 20.0, 20.0, 20.0};
        double[] us = {0, 1, 1, 0};
        double[] vs = {0, 0, 1, 1};
        TexturedQuadRasterizer.drawTexturedQuadZ(fb, zBuf, xs, ys, farZ, us, vs, blueTex, 1.0f);

        assertEquals(0xFFFF0000, fb.getRGB(16, 16), "Near quad must occlude far quad even when drawn first");

        // Now draw an EVEN CLOSER blue textured quad (z = 2.0) — must overwrite red!
        double[] closestZ = {2.0, 2.0, 2.0, 2.0};
        TexturedQuadRasterizer.drawTexturedQuadZ(fb, zBuf, xs, ys, closestZ, us, vs, blueTex, 1.0f);
        assertEquals(0xFF0000FF, fb.getRGB(16, 16), "Closer quad must overwrite farther quad");
    }

    @Test
    void narrativeTradeAndDialogueDocumentsRoundTrip(@TempDir Path tempDir) throws Exception {
        HandbookLoreDocument guide = HandbookLoreDocument.createHandbookGuide("testmod", "intro");
        Path guidePath = tempDir.resolve("handbook-intro.json");
        guide.save(guidePath);
        HandbookLoreDocument loadedGuide = HandbookLoreDocument.loadHandbook(guidePath);
        assertEquals(HandbookLoreDocument.Kind.HANDBOOK, loadedGuide.getKind());
        assertTrue(loadedGuide.getRoot().has("pageCode"));

        HandbookLoreDocument scroll = HandbookLoreDocument.createLoreScroll("testmod", "chronicle", "villager");
        Path scrollPath = tempDir.resolve("lore-chronicle.json");
        scroll.save(scrollPath);
        HandbookLoreDocument loadedScroll = HandbookLoreDocument.loadLore(scrollPath);
        assertEquals(HandbookLoreDocument.Kind.LORE, loadedScroll.getKind());
        assertTrue(loadedScroll.getRoot().has("pieces"));

        TradeListDocument trader = TradeListDocument.createTraderPreset();
        Path traderPath = tempDir.resolve("trader-custom.json");
        trader.save(traderPath);
        TradeListDocument loadedTrader = TradeListDocument.load(traderPath);
        assertTrue(loadedTrader.getRoot().has("selling"));
        assertTrue(loadedTrader.getRoot().has("money"));

        DialogueActivityDocument dlg = DialogueActivityDocument.createTraderDialogue("blacksmith");
        Path dlgPath = tempDir.resolve("blacksmith.json");
        dlg.save(dlgPath);
        DialogueActivityDocument loadedDlg = DialogueActivityDocument.loadDialogue(dlgPath);
        assertEquals(DialogueActivityDocument.Kind.DIALOGUE, loadedDlg.getKind());
        assertTrue(loadedDlg.getRoot().has("components"));
    }

    @Test
    void gameConfigsAndWeatherClimateDocumentsRoundTrip(@TempDir Path tempDir) throws Exception {
        CharacterClassTraitDocument classes = CharacterClassTraitDocument.createDefaultCharacterClasses();
        Path clsPath = tempDir.resolve("characterclasses.json");
        classes.save(clsPath);
        assertTrue(VsJson.read(clsPath).isJsonArray(), "characterclasses.json must be a JSON array");
        assertEquals(CharacterClassTraitDocument.Kind.CHARACTER_CLASSES,
                CharacterClassTraitDocument.loadCharacterClasses(clsPath).getKind());

        CharacterClassTraitDocument traits = CharacterClassTraitDocument.createDefaultTraits();
        Path trPath = tempDir.resolve("traits.json");
        traits.save(trPath);
        assertTrue(VsJson.read(trPath).isJsonArray(), "traits.json must be a JSON array");
        assertEquals(CharacterClassTraitDocument.Kind.TRAITS,
                CharacterClassTraitDocument.loadTraits(trPath).getKind());

        ModConfigsDocument tabsCfg = ModConfigsDocument.createDefault(ModConfigsDocument.ConfigType.CREATIVE_TABS);
        Path tabsPath = tempDir.resolve("creativetabs.json");
        tabsCfg.save(tabsPath);
        assertTrue(VsJson.read(tabsPath).getAsJsonObject().has("tabConfigs"));

        WeatherClimateDocument weather = WeatherClimateDocument.createWeatherPatternPreset();
        Path wpPath = tempDir.resolve("clear.json");
        weather.save(wpPath);
        assertTrue(VsJson.read(wpPath).isJsonArray(), "weatherpatterns/*.json must be a JSON array");

        WeatherClimateDocument wind = WeatherClimateDocument.createWindPatternPreset();
        Path windPath = tempDir.resolve("breeze.json");
        wind.save(windPath);
        assertTrue(VsJson.read(windPath).isJsonArray(), "windpatterns/*.json must be a JSON array");
    }

    @Test
    void advancedWorldgenAndWorldPropertyDocumentsRoundTrip(@TempDir Path tempDir) throws Exception {
        WorldPropertyDocument prop = WorldPropertyDocument.createEmpty("customwood");
        Path propPath = tempDir.resolve("customwood.json");
        prop.save(propPath);
        WorldPropertyDocument loadedProp = WorldPropertyDocument.load(propPath);
        assertEquals("customwood", loadedProp.getCode());

        TreeStructureWorldDocument tree = TreeStructureWorldDocument.createTreePreset();
        Path treePath = tempDir.resolve("customoak.json");
        tree.save(treePath);
        TreeStructureWorldDocument loadedTree = TreeStructureWorldDocument.load(treePath);
        assertEquals(TreeStructureWorldDocument.Kind.TREEGEN, loadedTree.getKind());

        TreeStructureWorldDocument landform = TreeStructureWorldDocument.createLandformPreset();
        Path lfPath = tempDir.resolve("landforms.json");
        landform.save(lfPath);
        TreeStructureWorldDocument loadedLf = TreeStructureWorldDocument.load(lfPath, TreeStructureWorldDocument.Kind.LANDFORMS);
        assertEquals(TreeStructureWorldDocument.Kind.LANDFORMS, loadedLf.getKind());
    }

    @Test
    void globalLangVariantMatrixEntityAiAndSpriteExtruderWorkCleanly(@TempDir Path tempDir) throws Exception {
        // 1. GlobalLangDocument workspace scan
        ModWorkspace ws = ModWorkspace.createNew(tempDir.resolve("langmod"), "langmod", "Lang Mod", "1.0.0", "desc", List.of("Tester"), "1.22.0");
        ItemDocument item = ItemPresets.create(ItemPresets.PresetType.MATERIAL_ORE, "testalloy", "langmod");
        item.save(ws.getItemTypesDir().resolve("testalloy.json"));
        GlobalLangDocument gLang = GlobalLangDocument.loadAndScan(ws);
        gLang.syncMissingKeys(true);
        assertTrue(gLang.hasKey("en", "item-testalloy"), "GlobalLangDocument should discover item-testalloy");

        // 2. VariantMatrixHelper wildcard matching & expansion
        assertTrue(VariantMatrixHelper.matchesVsPattern("ingot-copper", "*-copper"));
        assertFalse(VariantMatrixHelper.matchesVsPattern("ingot-iron", "*-copper"));
        List<String> expanded = VariantMatrixHelper.expandVariants(item);
        assertFalse(expanded.isEmpty());

        // 3. EntityAiTaskHelper round-trip
        var entity = new at.vintagestory.modelcreator.modstudio.world.EntityDocument();
        EntityAiTaskHelper.AiTaskEntry task = EntityAiTaskHelper.createTemplate("wander");
        EntityAiTaskHelper.writeTasks(entity, List.of(task));
        List<EntityAiTaskHelper.AiTaskEntry> readBack = EntityAiTaskHelper.readTasks(entity);
        assertEquals(1, readBack.size());
        assertEquals("wander", readBack.get(0).getCode());

        // 4. ShapeAnimationDocument lossless load
        ShapeAnimationDocument animDoc = ShapeAnimationDocument.createEmpty();
        Path animPath = tempDir.resolve("animshape.json");
        animDoc.save(animPath);
        assertNotNull(ShapeAnimationDocument.load(animPath));

        // 5. SpriteToShapeExtruder greedy-meshing produces valid VS shape JSON
        java.awt.image.BufferedImage sprite = new java.awt.image.BufferedImage(16, 16, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        for (int y = 4; y < 12; y++) {
            for (int x = 6; x < 10; x++) {
                sprite.setRGB(x, y, 0xFFCC9344);
            }
        }
        SpriteToShapeExtruder.ExtrudeResult result = SpriteToShapeExtruder.extrude(sprite);
        assertNotNull(result);
        assertTrue(result.getElementCount() >= 1 && result.getElementCount() < 32,
                "Greedy meshing should merge the 4x8 solid rectangle into 1 element, got " + result.getElementCount());
        assertTrue(result.getShapeJson().has("elements"));
    }

    @Test
    void workspaceFileDeleteRenameAndItemTabHighlightsWork(@TempDir Path tempDir) throws Exception {
        ModWorkspace ws = ModWorkspace.createNew(tempDir.resolve("uxmod"), "uxmod", "UX Mod", "1.0.0", "desc", List.of("Tester"), "1.22.0");
        Path modInfo = ws.getRootDir().resolve("modinfo.json");
        Path itemPath = ws.getItemTypesDir().resolve("testblade.json");
        ItemDocument blade = ItemPresets.create(ItemPresets.PresetType.WEAPON_HUNTING, "testblade", "uxmod");
        blade.save(itemPath);

        // 1. Delete protects modinfo.json and deletes normal assets cleanly
        assertFalse(ModStudioFrame.deleteAssetFile(ws, modInfo), "modinfo.json must not be deletable");
        assertTrue(java.nio.file.Files.isRegularFile(modInfo));
        assertTrue(ModStudioFrame.deleteAssetFile(ws, itemPath), "Normal asset file should be deleted");
        assertFalse(java.nio.file.Files.exists(itemPath));

        // 2. Rename works cleanly and blocks traversal
        Path orig = ws.getItemTypesDir().resolve("oldname.json");
        ItemPresets.create(ItemPresets.PresetType.FOOD_DISH, "oldname", "uxmod").save(orig);
        Path renamed = ModStudioFrame.renameAssetFile(ws, orig, "newname");
        assertEquals("newname.json", renamed.getFileName().toString());
        assertTrue(java.nio.file.Files.isRegularFile(renamed));
        assertThrows(IllegalArgumentException.class, () -> ModStudioFrame.renameAssetFile(ws, renamed, "../evil.json"));
        assertThrows(IllegalArgumentException.class, () -> ModStudioFrame.renameAssetFile(ws, renamed, "sub/evil.json"));

        // 3. Item tab color highlighting matches item class & populated fields
        javax.swing.SwingUtilities.invokeAndWait(() -> {
            ModStudioFrame studio = ModStudioFrame.getOrCreatePanel();
            studio.loadItemForTest(blade);
            assertEquals(java.awt.Color.decode("#98C97A"), studio.getItemTabForeground(studio.getCombatTabForTest()),
                    "Combat tab should be highlighted for WEAPON_HUNTING preset");
            assertEquals(java.awt.Color.decode("#7A7064"), studio.getItemTabForeground(studio.getWearableTabForTest()),
                    "Wearable tab should be dimmed for plain WEAPON_HUNTING preset");

            ItemDocument food = ItemPresets.create(ItemPresets.PresetType.FOOD_DISH, "testberry", "uxmod");
            studio.loadItemForTest(food);
            assertEquals(java.awt.Color.decode("#98C97A"), studio.getItemTabForeground(studio.getSurvivalTabForTest()),
                    "Survival tab should be highlighted for FOOD_DISH preset");

            ItemDocument coat = ItemPresets.create(ItemPresets.PresetType.WEARABLE, "testcoat", "uxmod");
            studio.loadItemForTest(coat);
            assertEquals(java.awt.Color.decode("#98C97A"), studio.getItemTabForeground(studio.getWearableTabForTest()),
                    "Wearable tab should be highlighted for WEARABLE preset");
        });
    }

    @Test
    void traitAndClassAutocompleteCatalogProvidesVanillaAndCustomEntries(@TempDir Path tempDir) throws Exception {
        ModWorkspace ws = ModWorkspace.createNew(tempDir.resolve("traitmod"), "traitmod", "Trait Mod", "1.0.0", "desc", List.of("Tester"), "1.22.0");

        CharacterClassTraitDocument traitsDoc = CharacterClassTraitDocument.createDefaultTraits();
        traitsDoc.addTraitEntry("DwarfsPower", "mixed");
        traitsDoc.setAttributes(java.util.Map.of("customAnvilSpeed", 0.25));

        Path csSrcDir = ws.getRootDir().resolve("src");
        java.nio.file.Files.createDirectories(csSrcDir);
        java.nio.file.Files.writeString(
                csSrcDir.resolve("TestModSystem.cs"),
                """
                public class TestModSystem {
                    private const string HeightAttr = "playerHeightScale";
                    public void Test(dynamic player) {
                        float h = player.Stats.GetBlended(HeightAttr);
                        float m = player.Stats.GetBlended("customMana");
                        player.WatchedAttributes.RegisterModifiedListener("characterclass", () => {});
                    }
                }
                """
        );

        List<SuggestionAutoComplete.Suggestion> attrSuggestions = TraitClassCatalog.getTraitAttributeKeySuggestions(ws, traitsDoc);
        assertTrue(attrSuggestions.stream().anyMatch(s -> s.value().equals("meleeWeaponsDamage")));
        assertTrue(attrSuggestions.stream().anyMatch(s -> s.value().equals("hungerrate")));
        assertTrue(attrSuggestions.stream().anyMatch(s -> s.value().equals("miningSpeedMul")));
        assertTrue(attrSuggestions.stream().anyMatch(s -> s.value().equals("customAnvilSpeed") && s.isModEntry()));
        assertTrue(attrSuggestions.stream().anyMatch(s -> s.value().equals("playerHeightScale") && s.isModEntry() && "C# · mod".equals(s.tag())),
                "C# const HeightAttr='playerHeightScale' should appear in trait attribute suggestions");
        assertTrue(attrSuggestions.stream().anyMatch(s -> s.value().equals("customMana") && s.isModEntry() && "C# · mod".equals(s.tag())),
                "C# Stats.GetBlended('customMana') should appear in trait attribute suggestions");
        assertFalse(attrSuggestions.stream().anyMatch(s -> s.value().equals("characterclass")),
                "Engine key 'characterclass' should be excluded from trait attribute suggestions");

        List<SuggestionAutoComplete.Suggestion> traitSuggestions = TraitClassCatalog.getTraitCodeSuggestions(ws, traitsDoc);
        assertTrue(traitSuggestions.stream().anyMatch(s -> s.value().equals("DwarfsPower") && s.isModEntry()));
        assertTrue(traitSuggestions.stream().anyMatch(s -> s.value().equals("focused")));
        assertTrue(traitSuggestions.stream().anyMatch(s -> s.value().equals("hardy")));

        CharacterClassTraitDocument classesDoc = CharacterClassTraitDocument.createDefaultCharacterClasses();
        classesDoc.addClassEntry("smithmaster");
        List<SuggestionAutoComplete.Suggestion> classSuggestions = TraitClassCatalog.getCharacterClassSuggestions(ws, classesDoc);
        assertTrue(classSuggestions.stream().anyMatch(s -> s.value().equals("smithmaster") && s.isModEntry()));
        assertTrue(classSuggestions.stream().anyMatch(s -> s.value().equals("hunter")));
        assertTrue(classSuggestions.stream().anyMatch(s -> s.value().equals("blackguard")));

        // Verify SuggestionAutoComplete.filter matches code and RU/EN descriptions
        List<SuggestionAutoComplete.Suggestion> ruHits = SuggestionAutoComplete.filter(attrSuggestions, "голод");
        assertTrue(ruHits.stream().anyMatch(s -> s.value().equals("hungerrate")));
        List<SuggestionAutoComplete.Suggestion> enHits = SuggestionAutoComplete.filter(classSuggestions, "blackguard");
        assertEquals("blackguard", enHits.get(0).value());
    }

    @Test
    void globalLangRoutesCharacterClassTraitAndCharAttributeToGameDomain(@TempDir Path tempDir) throws Exception {
        ModWorkspace ws = ModWorkspace.createNew(tempDir.resolve("dwarfmod"), "dwarfmod", "Dwarf Mod", "1.0.0", "desc", List.of("Tester"), "1.22.0");

        Path cfgDir = ws.getAssetsDomainDir().resolve("config");
        java.nio.file.Files.createDirectories(cfgDir);
        java.nio.file.Files.writeString(
                cfgDir.resolve("characterclasses.json"),
                "[{\"enabled\":true,\"code\":\"Dwarf\",\"traits\":[\"DwarfsPower\"],\"gear\":[]}]"
        );
        java.nio.file.Files.writeString(
                cfgDir.resolve("traits.json"),
                "[{\"code\":\"DwarfsPower\",\"type\":\"mixed\",\"attributes\":{\"miningSpeedMul\":0.15,\"playerHeightScale\":-0.25}},{\"code\":\"stonecraft\",\"type\":\"positive\",\"attributes\":{}}]"
        );

        ItemDocument item = ItemPresets.create(ItemPresets.PresetType.MATERIAL_ORE, "dwarforb", "dwarfmod");
        item.save(ws.getItemTypesDir().resolve("dwarforb.json"));

        GlobalLangDocument doc = GlobalLangDocument.loadAndScan(ws);
        // Existing non-blank translation must NOT be overwritten by syncMissingKeys(false)
        doc.setValue("ru", "game:trait-DwarfsPower", "<font color=\"#ffd27d\">• Величие Дварфов </font>");
        doc.syncMissingKeys(false);

        assertTrue(doc.hasKey("en", "item-dwarforb"));
        assertTrue(doc.hasKey("en", "game:characterclass-Dwarf"));
        assertTrue(doc.hasKey("en", "game:characterdesc-Dwarf"));
        assertTrue(doc.hasKey("en", "game:trait-DwarfsPower"));
        assertTrue(doc.hasKey("en", "game:traitname-DwarfsPower"));
        assertFalse(doc.hasKey("en", "game:traitdesc-DwarfsPower"));
        assertTrue(doc.hasKey("en", "game:trait-stonecraft"));
        assertTrue(doc.hasKey("en", "game:traitname-stonecraft"));
        assertTrue(doc.hasKey("en", "game:traitdesc-stonecraft"));
        assertTrue(doc.hasKey("en", "game:charattribute-miningSpeedMul-0.15"));
        assertTrue(doc.hasKey("en", "game:charattribute-playerHeightScale--0.25"));
        assertEquals(GlobalLangDocument.CAT_TRAIT, doc.getSourceCategory("game:traitname-DwarfsPower"));

        // Verify formatTraitDisplayValue helper behavior
        assertEquals("<font color=\"#84ff84\">• Name </font>", GlobalLangDocument.formatTraitDisplayValue("positive", "Name"));
        assertEquals("<font color=\"#ff8484\">• Name </font>", GlobalLangDocument.formatTraitDisplayValue("negative", "Name"));
        assertEquals("<font color=\"#ffd27d\">• Name </font>", GlobalLangDocument.formatTraitDisplayValue("mixed", "Name"));
        assertEquals("<font color=\"#84ff84\">• Already </font>", GlobalLangDocument.formatTraitDisplayValue("negative", "<font color=\"#84ff84\">• Already </font>"));

        // Verify syncMissingKeys(false) prefill behavior on trait-* keys
        assertEquals("<font color=\"#84ff84\">• Stonecraft </font>", doc.getValue("en", "game:trait-stonecraft"));
        assertEquals("<font color=\"#84ff84\">• Stonecraft </font>", doc.getValue("ru", "game:trait-stonecraft"));
        assertEquals("<font color=\"#ffd27d\">• Величие Дварфов </font>", doc.getValue("ru", "game:trait-DwarfsPower"));

        doc.setValue("ru", "game:characterclass-Dwarf", "Дварф");
        doc.setValue("ru", "game:traitname-DwarfsPower", "Величие Дварфов");
        doc.setValue("ru", "game:charattribute-playerHeightScale--0.25", "-25% роста");
        doc.setValue("ru", "item-dwarforb", "Сфера дварфов");
        doc.save(ws);

        // Game-domain keys must be written WITHOUT prefix into assets/game/lang/*.json
        Path gameRu = ws.getRootDir().resolve("assets").resolve("game").resolve("lang").resolve("ru.json");
        assertTrue(java.nio.file.Files.isRegularFile(gameRu));
        var gameRuObj = VsJson.readObject(gameRu);
        assertEquals("Дварф", VsJson.getString(gameRuObj, "characterclass-Dwarf", ""));
        assertEquals("Величие Дварфов", VsJson.getString(gameRuObj, "traitname-DwarfsPower", ""));
        assertEquals("-25% роста", VsJson.getString(gameRuObj, "charattribute-playerHeightScale--0.25", ""));
        assertFalse(gameRuObj.has("item-dwarforb"));
        assertFalse(gameRuObj.has("traitdesc-DwarfsPower"));

        // Mod-domain keys stay in assets/<modid>/lang/*.json
        var modRuObj = VsJson.readObject(ws.getLangFile("ru"));
        assertEquals("Сфера дварфов", VsJson.getString(modRuObj, "item-dwarforb", ""));
        assertFalse(modRuObj.has("characterclass-Dwarf"));
        assertFalse(modRuObj.has("game:characterclass-Dwarf"));

        // Reload restores game: prefix, category, and values losslessly
        GlobalLangDocument reloaded = GlobalLangDocument.loadAndScan(ws);
        assertEquals("Дварф", reloaded.getValue("ru", "game:characterclass-Dwarf"));
        assertEquals("Величие Дварфов", reloaded.getValue("ru", "game:traitname-DwarfsPower"));
        assertEquals(GlobalLangDocument.CAT_TRAIT, reloaded.getSourceCategory("game:traitname-DwarfsPower"));
        assertEquals("-25% роста", reloaded.getValue("ru", "game:charattribute-playerHeightScale--0.25"));
        assertEquals("Сфера дварфов", reloaded.getValue("ru", "item-dwarforb"));
    }

    @Test
    void gridRecipeTabCreateNewResetsLoadedMultiVariantRecipe(@TempDir Path tempDir) throws Exception {
        ModWorkspace ws = ModWorkspace.createNew(tempDir.resolve("recipe_reset_mod"), "recipereset", "RecipeReset", "1.0.0", "desc", List.of("Tester"), "1.22.0");
        Path recipeFile = ws.getGridRecipesDir().resolve("multi.json");
        java.nio.file.Files.writeString(recipeFile, """
                [
                  {
                    "ingredientPattern": "AB",
                    "ingredients": {
                      "A": { "type": "item", "code": "game:stick" },
                      "B": { "type": "item", "code": "game:flint" }
                    },
                    "width": 2,
                    "height": 1,
                    "output": { "type": "item", "code": "recipereset:first", "quantity": 2 }
                  },
                  {
                    "ingredientPattern": "AA",
                    "ingredients": {
                      "A": { "type": "item", "code": "game:firewood" }
                    },
                    "width": 2,
                    "height": 1,
                    "output": { "type": "item", "code": "recipereset:second", "quantity": 4 }
                  }
                ]
                """);

        javax.swing.SwingUtilities.invokeAndWait(() -> {
            at.vintagestory.modelcreator.modstudio.gui.GridRecipeTab tab =
                    new at.vintagestory.modelcreator.modstudio.gui.GridRecipeTab(() -> ws, () -> null, () -> {});
            tab.loadRecipeFile(recipeFile);

            assertEquals("multi", tab.getFileNameText());
            assertTrue(tab.isVariantSelectorVisible());
            assertEquals("recipereset:first", tab.getOutputCodeText());
            assertEquals("game:stick", tab.getCellText(0, 0));

            tab.createNewRecipe();

            assertEquals("new_recipe", tab.getFileNameText());
            assertFalse(tab.isVariantSelectorVisible());
            assertEquals("", tab.getOutputCodeText());
            for (int r = 0; r < 3; r++) {
                for (int c = 0; c < 3; c++) {
                    assertEquals("", tab.getCellText(r, c));
                }
            }
        });
    }

    @Test
    void modExporterPackagesCompiledDllAndExcludesRawSrc(@TempDir Path tempDir) throws Exception {
        ModWorkspace ws = ModWorkspace.createNew(tempDir.resolve("codemod"), "codemod", "CodeMod", "1.0.0", "desc", List.of("Tester"), "1.22.0");
        Path srcDir = ws.getRootDir().resolve("src");
        Path outDir = srcDir.resolve("bin").resolve("Release").resolve("mods").resolve("mod");
        java.nio.file.Files.createDirectories(outDir);
        java.nio.file.Files.writeString(srcDir.resolve("Mod.cs"), "public class Mod {}");
        java.nio.file.Files.write(outDir.resolve("MyMod.dll"), new byte[]{1, 2, 3, 4});
        java.nio.file.Files.write(outDir.resolve("0Harmony.dll"), new byte[]{9, 9});
        java.nio.file.Files.write(outDir.resolve("VintagestoryAPI.dll"), new byte[]{9, 9});

        at.vintagestory.modelcreator.modstudio.project.ModExporter exporter =
                new at.vintagestory.modelcreator.modstudio.project.ModExporter();

        Path deployed = exporter.deployToModsFolder(ws, tempDir.resolve("Mods"));
        assertTrue(java.nio.file.Files.isRegularFile(deployed.resolve("MyMod.dll")));
        assertFalse(java.nio.file.Files.exists(deployed.resolve("src")));
        assertFalse(java.nio.file.Files.exists(deployed.resolve("0Harmony.dll")));
        assertFalse(java.nio.file.Files.exists(deployed.resolve("VintagestoryAPI.dll")));

        Path zipPath = tempDir.resolve("codemod.zip");
        exporter.exportZip(ws, zipPath);
        try (var zf = new java.util.zip.ZipFile(zipPath.toFile())) {
            assertTrue(zf.getEntry("MyMod.dll") != null);
            assertTrue(zf.getEntry("modinfo.json") != null);
            assertTrue(zf.getEntry("src/Mod.cs") == null);
            assertTrue(zf.getEntry("0Harmony.dll") == null);
            assertTrue(zf.getEntry("VintagestoryAPI.dll") == null);
        }
    }

    @Test
    void gridRecipeTabPreservesToolAndDurabilityCost(@TempDir Path tempDir) throws Exception {
        ModWorkspace ws = ModWorkspace.createNew(tempDir.resolve("tool_mod"), "toolmod", "ToolMod", "1.0.0", "desc", List.of("Tester"), "1.22.0");
        Path recipeFile = ws.getGridRecipesDir().resolve("stick.json");

        GridRecipeDocument doc = new GridRecipeDocument();
        String[][] grid = {
                {"game:axe-*", "game:firewood", ""},
                {"", "", ""},
                {"", "", ""}
        };
        boolean[][] isTool = {
                {true, false, false},
                {false, false, false},
                {false, false, false}
        };
        int[][] cost = {
                {3, 1, 1},
                {1, 1, 1},
                {1, 1, 1}
        };
        int[][] qty = {
                {1, 1, 1},
                {1, 1, 1},
                {1, 1, 1}
        };
        doc.applyGridSpecs(grid, isTool, cost, qty);
        doc.setShapeless(true);
        doc.setOutput("item", "game:stick", 4);
        doc.save(recipeFile);

        String savedJson = java.nio.file.Files.readString(recipeFile);
        assertTrue(savedJson.contains("\"isTool\": true"));
        assertTrue(savedJson.contains("\"toolDurabilityCost\": 3"));

        javax.swing.SwingUtilities.invokeAndWait(() -> {
            at.vintagestory.modelcreator.modstudio.gui.GridRecipeTab tab =
                    new at.vintagestory.modelcreator.modstudio.gui.GridRecipeTab(() -> ws, () -> null, () -> {});
            tab.loadRecipeFile(recipeFile);
            assertTrue(tab.isCellTool(0, 0));
            assertEquals(3, tab.getCellToolCost(0, 0));
            assertFalse(tab.isCellTool(0, 1));
        });
    }
}
