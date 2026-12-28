package at.vintagestory.modelcreator.modstudio;

import at.vintagestory.modelcreator.enums.EnumAxis;
import at.vintagestory.modelcreator.model.Element;
import at.vintagestory.modelcreator.modstudio.gui.GridRecipeTab;
import at.vintagestory.modelcreator.modstudio.gui.ItemBehaviorsTab;
import at.vintagestory.modelcreator.modstudio.gui.ItemCombatTab;
import at.vintagestory.modelcreator.modstudio.gui.ItemGeneralTab;
import at.vintagestory.modelcreator.modstudio.gui.ItemLangTab;
import at.vintagestory.modelcreator.modstudio.gui.ItemSurvivalTab;
import at.vintagestory.modelcreator.modstudio.gui.ItemTransformsTab;
import at.vintagestory.modelcreator.modstudio.gui.ItemVisualsTab;
import at.vintagestory.modelcreator.modstudio.gui.ModInfoTab;
import at.vintagestory.modelcreator.modstudio.gui.ProblemsTab;
import at.vintagestory.modelcreator.modstudio.gui.TutorialOverlayPanel;
import at.vintagestory.modelcreator.modstudio.gui.TutorialStep;
import at.vintagestory.modelcreator.modstudio.items.ItemDocument;
import at.vintagestory.modelcreator.modstudio.items.ItemPresets;
import at.vintagestory.modelcreator.modstudio.items.ModValidator;
import at.vintagestory.modelcreator.modstudio.items.TransformSpec;
import at.vintagestory.modelcreator.modstudio.json.VsJson;
import at.vintagestory.modelcreator.modstudio.lang.LangManager;
import at.vintagestory.modelcreator.modstudio.project.ModExporter;
import at.vintagestory.modelcreator.modstudio.project.ModWorkspace;
import at.vintagestory.modelcreator.modstudio.recipes.GridRecipeDocument;
import at.vintagestory.modelcreator.modstudio.util.ElementMirrorUtil;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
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
}
