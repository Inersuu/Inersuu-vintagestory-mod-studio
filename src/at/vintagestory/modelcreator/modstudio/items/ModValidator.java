package at.vintagestory.modelcreator.modstudio.items;

import at.vintagestory.modelcreator.modstudio.blocks.BlockDocument;
import at.vintagestory.modelcreator.modstudio.climate.WeatherClimateDocument;
import at.vintagestory.modelcreator.modstudio.configs.CharacterClassTraitDocument;
import at.vintagestory.modelcreator.modstudio.json.VsJson;
import at.vintagestory.modelcreator.modstudio.lang.LangManager;
import at.vintagestory.modelcreator.modstudio.narrative.DialogueActivityDocument;
import at.vintagestory.modelcreator.modstudio.narrative.HandbookLoreDocument;
import at.vintagestory.modelcreator.modstudio.narrative.TradeListDocument;
import at.vintagestory.modelcreator.modstudio.patches.PatchDocument;
import at.vintagestory.modelcreator.modstudio.project.ModInfo;
import at.vintagestory.modelcreator.modstudio.project.ModWorkspace;
import at.vintagestory.modelcreator.modstudio.recipes.AlloyRecipeDocument;
import at.vintagestory.modelcreator.modstudio.recipes.BarrelRecipeDocument;
import at.vintagestory.modelcreator.modstudio.recipes.CookingRecipeDocument;
import at.vintagestory.modelcreator.modstudio.recipes.GridRecipeDocument;
import at.vintagestory.modelcreator.modstudio.recipes.VoxelRecipeDocument;
import at.vintagestory.modelcreator.modstudio.shapes.ShapeAnimationDocument;
import at.vintagestory.modelcreator.modstudio.world.EntityDocument;
import at.vintagestory.modelcreator.modstudio.world.TreeStructureWorldDocument;
import at.vintagestory.modelcreator.modstudio.world.WorldPropertyDocument;
import at.vintagestory.modelcreator.modstudio.world.WorldgenDocument;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Validates a Vintage Story ModWorkspace (modinfo, itemtypes, shapes, textures, recipes, lang).
 */
public class ModValidator {

    public enum Severity {
        ERROR,
        WARNING,
        INFO
    }

    public record ValidationIssue(Severity severity, String category, String file, String message) {
    }

    public List<ValidationIssue> validateWorkspace(ModWorkspace ws) {
        List<ValidationIssue> issues = new ArrayList<>();
        if (ws == null) {
            issues.add(new ValidationIssue(Severity.ERROR, "Workspace", "", "No mod workspace open."));
            return issues;
        }

        validateModInfo(ws, issues);

        LangManager langManager = new LangManager(ws);
        Map<String, String> enLang = loadLangSafe(langManager, "en", issues);
        Map<String, String> ruLang = loadLangSafe(langManager, "ru", issues);

        Map<String, Path> seenItemCodes = new HashMap<>();
        for (Path itemPath : ws.listItemTypes()) {
            String rel = ws.getRootDir().relativize(itemPath).toString().replace('\\', '/');
            try {
                ItemDocument doc = ItemDocument.load(itemPath);
                validateItem(ws, doc, rel, enLang, ruLang, seenItemCodes, issues);
            } catch (Exception e) {
                issues.add(new ValidationIssue(Severity.ERROR, "Item JSON", rel, "Failed to parse JSON: " + e.getMessage()));
            }
        }

        for (Path recipePath : ws.listGridRecipes()) {
            String rel = ws.getRootDir().relativize(recipePath).toString().replace('\\', '/');
            validateRecipeFile(recipePath, rel, issues);
        }

        for (Path p : ws.listKnappingRecipes()) {
            validateVoxelRecipeFile(p, ws.getRootDir().relativize(p).toString().replace('\\', '/'), "Knapping", issues);
        }
        for (Path p : ws.listSmithingRecipes()) {
            validateVoxelRecipeFile(p, ws.getRootDir().relativize(p).toString().replace('\\', '/'), "Smithing", issues);
        }
        for (Path p : ws.listClayformingRecipes()) {
            validateVoxelRecipeFile(p, ws.getRootDir().relativize(p).toString().replace('\\', '/'), "Clayforming", issues);
        }

        Map<String, Path> seenBlockCodes = new HashMap<>();
        for (Path blockPath : ws.listBlockTypes()) {
            String rel = ws.getRootDir().relativize(blockPath).toString().replace('\\', '/');
            try {
                BlockDocument doc = BlockDocument.load(blockPath);
                validateBlock(ws, doc, rel, seenBlockCodes, issues);
            } catch (Exception e) {
                issues.add(new ValidationIssue(Severity.ERROR, "Block JSON", rel, "Failed to parse block JSON: " + e.getMessage()));
            }
        }

        for (Path p : ws.listAlloyRecipes()) {
            validateAlloyRecipeFile(p, ws.getRootDir().relativize(p).toString().replace('\\', '/'), issues);
        }
        for (Path p : ws.listBarrelRecipes()) {
            validateBarrelRecipeFile(p, ws.getRootDir().relativize(p).toString().replace('\\', '/'), issues);
        }
        for (Path p : ws.listCookingRecipes()) {
            validateCookingRecipeFile(p, ws.getRootDir().relativize(p).toString().replace('\\', '/'), issues);
        }
        for (Path p : ws.listPatches()) {
            validatePatchFile(p, ws.getRootDir().relativize(p).toString().replace('\\', '/'), issues);
        }
        for (Path p : ws.listEntities()) {
            validateEntityFile(p, ws.getRootDir().relativize(p).toString().replace('\\', '/'), issues);
        }
        for (Path p : ws.listDeposits()) {
            validateDepositFile(p, ws.getRootDir().relativize(p).toString().replace('\\', '/'), issues);
        }
        for (Path p : ws.listBlockPatches()) {
            validateBlockPatchFile(p, ws.getRootDir().relativize(p).toString().replace('\\', '/'), issues);
        }

        // Narrative, Trade, Dialogue & Activities
        for (Path p : ws.listHandbookFiles()) {
            validateHandbookFile(p, ws.getRootDir().relativize(p).toString().replace('\\', '/'), issues);
        }
        for (Path p : ws.listLoreFiles()) {
            validateLoreFile(p, ws.getRootDir().relativize(p).toString().replace('\\', '/'), issues);
        }
        for (Path p : ws.listTradeListFiles()) {
            validateTradeListFile(p, ws.getRootDir().relativize(p).toString().replace('\\', '/'), issues);
        }
        for (Path p : ws.listDialogueFiles()) {
            validateDialogueFile(p, ws.getRootDir().relativize(p).toString().replace('\\', '/'), issues);
        }

        // Character classes & traits configs
        Path classesFile = ws.getConfigDir().resolve("characterclasses.json");
        if (Files.isRegularFile(classesFile)) {
            validateCharacterClassesOrTraits(classesFile, ws.getRootDir().relativize(classesFile).toString().replace('\\', '/'),
                    CharacterClassTraitDocument.Kind.CHARACTER_CLASSES, "Character Classes", issues);
        }
        Path traitsFile = ws.getConfigDir().resolve("traits.json");
        if (Files.isRegularFile(traitsFile)) {
            validateCharacterClassesOrTraits(traitsFile, ws.getRootDir().relativize(traitsFile).toString().replace('\\', '/'),
                    CharacterClassTraitDocument.Kind.TRAITS, "Traits", issues);
        }

        // Weather patterns, events & wind patterns
        for (Path p : ws.listWeatherPatternFiles()) {
            validateWeatherArrayFile(p, ws.getRootDir().relativize(p).toString().replace('\\', '/'),
                    WeatherClimateDocument.Kind.WEATHER_PATTERN, "Weather Pattern", issues);
        }
        for (Path p : ws.listWeatherEventFiles()) {
            validateWeatherArrayFile(p, ws.getRootDir().relativize(p).toString().replace('\\', '/'),
                    WeatherClimateDocument.Kind.WEATHER_EVENT, "Weather Event", issues);
        }
        for (Path p : ws.listWindPatternFiles()) {
            validateWeatherArrayFile(p, ws.getRootDir().relativize(p).toString().replace('\\', '/'),
                    WeatherClimateDocument.Kind.WIND_PATTERN, "Wind Pattern", issues);
        }

        // WorldProperties & TreeGen
        for (Path p : ws.listWorldProperties()) {
            validateWorldPropertyFile(p, ws.getRootDir().relativize(p).toString().replace('\\', '/'), issues);
        }
        for (Path p : ws.listTreeGenFiles()) {
            validateTreeGenFile(p, ws.getRootDir().relativize(p).toString().replace('\\', '/'), issues);
        }

        // Shape animations element reference check
        for (Path p : ws.listShapes()) {
            validateShapeAnimationsFile(p, ws.getRootDir().relativize(p).toString().replace('\\', '/'), issues);
        }

        return issues;
    }

    private void validateHandbookFile(Path path, String relPath, List<ValidationIssue> issues) {
        try {
            HandbookLoreDocument doc = HandbookLoreDocument.loadHandbook(path);
            if (doc.getPageCode().isBlank()) {
                issues.add(new ValidationIssue(Severity.ERROR, "Handbook", relPath, "Handbook 'pageCode' is empty."));
            }
            if (doc.getTitle().isBlank()) {
                issues.add(new ValidationIssue(Severity.WARNING, "Handbook", relPath, "Handbook 'title' key is empty."));
            }
            if (doc.getText().isBlank()) {
                issues.add(new ValidationIssue(Severity.WARNING, "Handbook", relPath, "Handbook 'text' key is empty."));
            }
        } catch (Exception e) {
            issues.add(new ValidationIssue(Severity.ERROR, "Handbook", relPath, "Failed to parse handbook JSON: " + e.getMessage()));
        }
    }

    private void validateLoreFile(Path path, String relPath, List<ValidationIssue> issues) {
        try {
            HandbookLoreDocument doc = HandbookLoreDocument.loadLore(path);
            if (doc.getCode().isBlank()) {
                issues.add(new ValidationIssue(Severity.ERROR, "Lore", relPath, "Lore 'code' is empty."));
            }
            if (doc.getPieces().isEmpty()) {
                issues.add(new ValidationIssue(Severity.WARNING, "Lore", relPath, "Lore 'pieces' list is empty."));
            }
        } catch (Exception e) {
            issues.add(new ValidationIssue(Severity.ERROR, "Lore", relPath, "Failed to parse lore JSON: " + e.getMessage()));
        }
    }

    private void validateTradeListFile(Path path, String relPath, List<ValidationIssue> issues) {
        try {
            TradeListDocument doc = TradeListDocument.load(path);
            List<TradeListDocument.TradeItem> selling = doc.getItems(TradeListDocument.Side.SELLING);
            List<TradeListDocument.TradeItem> buying = doc.getItems(TradeListDocument.Side.BUYING);
            if (selling.isEmpty() && buying.isEmpty()) {
                issues.add(new ValidationIssue(Severity.WARNING, "TradeList", relPath, "TradeList has no selling or buying entries."));
            }
            for (TradeListDocument.Side side : TradeListDocument.Side.values()) {
                int idx = 0;
                for (TradeListDocument.TradeItem item : doc.getItems(side)) {
                    idx++;
                    if (item.code() == null || item.code().isBlank()) {
                        issues.add(new ValidationIssue(Severity.ERROR, "TradeList", relPath,
                                side.jsonKey() + " item #" + idx + " has empty 'code'."));
                    }
                    if (item.priceAvg() < 0) {
                        issues.add(new ValidationIssue(Severity.WARNING, "TradeList", relPath,
                                side.jsonKey() + " item '" + item.code() + "' has negative price.avg."));
                    }
                }
            }
        } catch (Exception e) {
            issues.add(new ValidationIssue(Severity.ERROR, "TradeList", relPath, "Failed to parse tradelist JSON: " + e.getMessage()));
        }
    }

    private void validateDialogueFile(Path path, String relPath, List<ValidationIssue> issues) {
        try {
            DialogueActivityDocument doc = DialogueActivityDocument.loadDialogue(path);
            if (doc.getComponentCount() == 0) {
                issues.add(new ValidationIssue(Severity.WARNING, "Dialogue", relPath, "Dialogue has no components."));
            }
            for (String broken : doc.findBrokenJumpTargets()) {
                issues.add(new ValidationIssue(Severity.WARNING, "Dialogue", relPath, "Broken jump target: " + broken));
            }
        } catch (Exception e) {
            issues.add(new ValidationIssue(Severity.ERROR, "Dialogue", relPath, "Failed to parse dialogue JSON: " + e.getMessage()));
        }
    }

    private void validateCharacterClassesOrTraits(
            Path path,
            String relPath,
            CharacterClassTraitDocument.Kind kind,
            String category,
            List<ValidationIssue> issues
    ) {
        try {
            JsonElement raw = VsJson.read(path);
            if (raw == null || !raw.isJsonArray()) {
                issues.add(new ValidationIssue(Severity.ERROR, category, relPath, "Root element must be a JSON array '[ ... ]'."));
                return;
            }
            CharacterClassTraitDocument doc = CharacterClassTraitDocument.load(path, kind);
            if (doc.getEntryCount() == 0) {
                issues.add(new ValidationIssue(Severity.WARNING, category, relPath, "File contains no entries."));
                return;
            }
            Set<String> seen = new HashSet<>();
            for (int i = 0; i < doc.getEntryCount(); i++) {
                doc.setSelectedIndex(i);
                String code = doc.getCode();
                if (code == null || code.isBlank()) {
                    issues.add(new ValidationIssue(Severity.ERROR, category, relPath, "Entry #" + (i + 1) + " has empty 'code'."));
                } else if (!seen.add(code)) {
                    issues.add(new ValidationIssue(Severity.ERROR, category, relPath, "Duplicate code '" + code + "'."));
                }
            }
        } catch (Exception e) {
            issues.add(new ValidationIssue(Severity.ERROR, category, relPath, "Failed to parse JSON: " + e.getMessage()));
        }
    }

    private void validateWeatherArrayFile(
            Path path,
            String relPath,
            WeatherClimateDocument.Kind kind,
            String category,
            List<ValidationIssue> issues
    ) {
        try {
            JsonElement raw = VsJson.read(path);
            if (raw == null || !raw.isJsonArray()) {
                issues.add(new ValidationIssue(Severity.WARNING, category, relPath,
                        "Expected JSON array '[ ... ]' root for " + category + "."));
            }
            WeatherClimateDocument doc = WeatherClimateDocument.load(path, kind);
            if (doc.getEntryCount() == 0) {
                issues.add(new ValidationIssue(Severity.WARNING, category, relPath, category + " file contains no entries."));
                return;
            }
            for (int i = 0; i < doc.getEntryCount(); i++) {
                doc.setSelectedIndex(i);
                if (doc.getCode().isBlank()) {
                    issues.add(new ValidationIssue(Severity.ERROR, category, relPath, "Entry #" + (i + 1) + " has empty 'code'."));
                }
            }
        } catch (Exception e) {
            issues.add(new ValidationIssue(Severity.ERROR, category, relPath, "Failed to parse JSON: " + e.getMessage()));
        }
    }

    private void validateWorldPropertyFile(Path path, String relPath, List<ValidationIssue> issues) {
        try {
            WorldPropertyDocument doc = WorldPropertyDocument.load(path);
            if (doc.getCode().isBlank()) {
                issues.add(new ValidationIssue(Severity.ERROR, "WorldProperty", relPath, "WorldProperty 'code' is empty."));
            }
            if (doc.getVariantCount() == 0) {
                issues.add(new ValidationIssue(Severity.WARNING, "WorldProperty", relPath, "WorldProperty has no variants."));
            }
        } catch (Exception e) {
            issues.add(new ValidationIssue(Severity.ERROR, "WorldProperty", relPath, "Failed to parse worldproperty JSON: " + e.getMessage()));
        }
    }

    private void validateTreeGenFile(Path path, String relPath, List<ValidationIssue> issues) {
        try {
            TreeStructureWorldDocument doc = TreeStructureWorldDocument.load(path, TreeStructureWorldDocument.Kind.TREEGEN);
            if (doc.getLogBlockCode().isBlank()) {
                issues.add(new ValidationIssue(Severity.WARNING, "TreeGen", relPath, "TreeGen 'treeBlocks.logBlockCode' is empty."));
            }
            if (doc.getTrunkCount() == 0) {
                issues.add(new ValidationIssue(Severity.WARNING, "TreeGen", relPath, "TreeGen has no trunk definitions."));
            }
        } catch (Exception e) {
            issues.add(new ValidationIssue(Severity.ERROR, "TreeGen", relPath, "Failed to parse treegen JSON: " + e.getMessage()));
        }
    }

    private void validateShapeAnimationsFile(Path path, String relPath, List<ValidationIssue> issues) {
        try {
            ShapeAnimationDocument doc = ShapeAnimationDocument.load(path);
            if (!doc.getAnimations().isEmpty()) {
                for (String missing : doc.findMissingAnimatedElements()) {
                    issues.add(new ValidationIssue(Severity.WARNING, "Shape Animation", relPath,
                            "Animation references missing shape element: " + missing));
                }
            }
        } catch (Exception e) {
            issues.add(new ValidationIssue(Severity.ERROR, "Shape JSON", relPath, "Failed to parse shape JSON: " + e.getMessage()));
        }
    }

    private void validateBlock(
            ModWorkspace ws,
            BlockDocument doc,
            String relPath,
            Map<String, Path> seenBlockCodes,
            List<ValidationIssue> issues
    ) {
        String code = doc.getCode();
        if (code.isBlank()) {
            issues.add(new ValidationIssue(Severity.ERROR, "Block", relPath, "Block 'code' is empty."));
        } else {
            if (!code.matches("[a-z0-9_-]+")) {
                issues.add(new ValidationIssue(Severity.WARNING, "Block", relPath, "Block code should be lowercase alphanumeric/dash: " + code));
            }
            if (seenBlockCodes.containsKey(code)) {
                issues.add(new ValidationIssue(Severity.ERROR, "Block", relPath, "Duplicate block code '" + code + "' (also in " + seenBlockCodes.get(code).getFileName() + ")."));
            } else {
                seenBlockCodes.put(code, doc.getFilePath());
            }
        }
        String shapeBase = doc.getShapeBase();
        if (!shapeBase.isBlank() && !shapeBase.contains("{")) {
            if (ws.resolveAsset(shapeBase, "shapes", ".json") == null) {
                issues.add(new ValidationIssue(Severity.WARNING, "Block Shape", relPath, "Block shape not found locally: " + shapeBase));
            }
        }
        for (Map.Entry<String, String> tex : doc.getTextures().entrySet()) {
            String ref = tex.getValue();
            if (ref == null || ref.isBlank() || ref.contains("{")) continue;
            if (ws.resolveAsset(ref, "textures", ".png") == null) {
                issues.add(new ValidationIssue(Severity.WARNING, "Block Texture", relPath, "Block texture '" + tex.getKey() + "' not found locally: " + ref));
            }
        }
    }

    private void validateAlloyRecipeFile(Path path, String relPath, List<ValidationIssue> issues) {
        try {
            List<AlloyRecipeDocument> docs = AlloyRecipeDocument.loadAll(path);
            if (docs.isEmpty()) {
                issues.add(new ValidationIssue(Severity.WARNING, "Alloy Recipe", relPath, "Alloy recipe file has no entries."));
                return;
            }
            for (AlloyRecipeDocument doc : docs) {
                if (doc.getIngredients().isEmpty()) {
                    issues.add(new ValidationIssue(Severity.ERROR, "Alloy Recipe", relPath, "Alloy recipe has no ingredients."));
                }
                if (doc.getOutputCode().isBlank()) {
                    issues.add(new ValidationIssue(Severity.ERROR, "Alloy Recipe", relPath, "Alloy recipe output.code is empty."));
                }
                double minSum = 0, maxSum = 0;
                for (AlloyRecipeDocument.AlloyIngredient ing : doc.getIngredients()) {
                    if (ing.code().isBlank()) {
                        issues.add(new ValidationIssue(Severity.ERROR, "Alloy Recipe", relPath, "Alloy ingredient code is empty."));
                    }
                    minSum += ing.minRatio();
                    maxSum += ing.maxRatio();
                }
                if (minSum > 1.001 || maxSum < 0.999) {
                    issues.add(new ValidationIssue(Severity.WARNING, "Alloy Recipe", relPath,
                            String.format("Alloy ratios cannot sum to 1.0 (minSum=%.2f, maxSum=%.2f).", minSum, maxSum)));
                }
            }
        } catch (Exception e) {
            issues.add(new ValidationIssue(Severity.ERROR, "Alloy Recipe", relPath, "Failed to parse alloy recipe JSON: " + e.getMessage()));
        }
    }

    private void validateBarrelRecipeFile(Path path, String relPath, List<ValidationIssue> issues) {
        try {
            List<BarrelRecipeDocument> docs = BarrelRecipeDocument.loadAll(path);
            if (docs.isEmpty()) {
                issues.add(new ValidationIssue(Severity.WARNING, "Barrel Recipe", relPath, "Barrel recipe file has no entries."));
                return;
            }
            for (BarrelRecipeDocument doc : docs) {
                if (doc.getCode().isBlank()) {
                    issues.add(new ValidationIssue(Severity.WARNING, "Barrel Recipe", relPath, "Barrel recipe 'code' is empty."));
                }
                if (doc.getIngredients().isEmpty()) {
                    issues.add(new ValidationIssue(Severity.ERROR, "Barrel Recipe", relPath, "Barrel recipe has no ingredients."));
                }
                if (doc.getOutputCode().isBlank()) {
                    issues.add(new ValidationIssue(Severity.ERROR, "Barrel Recipe", relPath, "Barrel recipe output.code is empty."));
                }
            }
        } catch (Exception e) {
            issues.add(new ValidationIssue(Severity.ERROR, "Barrel Recipe", relPath, "Failed to parse barrel recipe JSON: " + e.getMessage()));
        }
    }

    private void validateCookingRecipeFile(Path path, String relPath, List<ValidationIssue> issues) {
        try {
            List<CookingRecipeDocument> docs = CookingRecipeDocument.loadAll(path);
            if (docs.isEmpty()) {
                issues.add(new ValidationIssue(Severity.WARNING, "Cooking Recipe", relPath, "Cooking recipe file has no entries."));
                return;
            }
            for (CookingRecipeDocument doc : docs) {
                if (doc.getCode().isBlank()) {
                    issues.add(new ValidationIssue(Severity.ERROR, "Cooking Recipe", relPath, "Cooking recipe 'code' is empty."));
                }
                if (doc.getIngredients().isEmpty()) {
                    issues.add(new ValidationIssue(Severity.ERROR, "Cooking Recipe", relPath, "Cooking recipe has no ingredient slots."));
                }
            }
        } catch (Exception e) {
            issues.add(new ValidationIssue(Severity.ERROR, "Cooking Recipe", relPath, "Failed to parse cooking recipe JSON: " + e.getMessage()));
        }
    }

    private void validatePatchFile(Path path, String relPath, List<ValidationIssue> issues) {
        try {
            PatchDocument doc = PatchDocument.load(path);
            if (doc.getEntries().isEmpty()) {
                issues.add(new ValidationIssue(Severity.WARNING, "Patch", relPath, "Patch file contains no operations."));
                return;
            }
            int idx = 0;
            for (PatchDocument.PatchEntry entry : doc.getEntries()) {
                idx++;
                JsonObject raw = entry.toJsonObject();
                String rawOp = VsJson.getString(raw, "op", "");
                String rawFile = VsJson.getString(raw, "file", "");
                String rawPath = VsJson.getString(raw, "path", "");
                if (rawOp.isBlank()) {
                    issues.add(new ValidationIssue(Severity.ERROR, "Patch", relPath, "Patch #" + idx + " is missing 'op'."));
                }
                if (rawFile.isBlank()) {
                    issues.add(new ValidationIssue(Severity.ERROR, "Patch", relPath, "Patch #" + idx + " is missing target 'file'."));
                }
                if (rawPath.isBlank()) {
                    issues.add(new ValidationIssue(Severity.ERROR, "Patch", relPath, "Patch #" + idx + " is missing JSON pointer 'path'."));
                }
            }
        } catch (Exception e) {
            issues.add(new ValidationIssue(Severity.ERROR, "Patch", relPath, "Failed to parse patch JSON: " + e.getMessage()));
        }
    }

    private void validateEntityFile(Path path, String relPath, List<ValidationIssue> issues) {
        try {
            EntityDocument doc = EntityDocument.load(path);
            if (doc.getCode().isBlank()) {
                issues.add(new ValidationIssue(Severity.ERROR, "Entity", relPath, "Entity 'code' is empty."));
            }
            if (VsJson.getString(doc.getRoot(), "class", "").isBlank()) {
                issues.add(new ValidationIssue(Severity.WARNING, "Entity", relPath, "Entity 'class' is empty."));
            }
        } catch (Exception e) {
            issues.add(new ValidationIssue(Severity.ERROR, "Entity", relPath, "Failed to parse entity JSON: " + e.getMessage()));
        }
    }

    private void validateDepositFile(Path path, String relPath, List<ValidationIssue> issues) {
        try {
            WorldgenDocument doc = WorldgenDocument.loadDeposit(path);
            if (doc.getEntryCount() == 0) {
                issues.add(new ValidationIssue(Severity.WARNING, "Worldgen Deposit", relPath, "Deposit file contains no entries."));
                return;
            }
            for (int i = 0; i < doc.getEntryCount(); i++) {
                doc.setSelectedIndex(i);
                if (doc.getCode().isBlank()) {
                    issues.add(new ValidationIssue(Severity.ERROR, "Worldgen Deposit", relPath, "Deposit #" + (i + 1) + " has empty 'code'."));
                }
                if (doc.getPlaceblockCode().isBlank()) {
                    issues.add(new ValidationIssue(Severity.WARNING, "Worldgen Deposit", relPath, "Deposit #" + (i + 1) + " has empty placeblock.code."));
                }
            }
        } catch (Exception e) {
            issues.add(new ValidationIssue(Severity.ERROR, "Worldgen Deposit", relPath, "Failed to parse deposit JSON: " + e.getMessage()));
        }
    }

    private void validateBlockPatchFile(Path path, String relPath, List<ValidationIssue> issues) {
        try {
            JsonElement rawRoot = VsJson.read(path);
            if (rawRoot != null && !rawRoot.isJsonNull() && !rawRoot.isJsonArray()) {
                issues.add(new ValidationIssue(Severity.WARNING, "Worldgen BlockPatch", relPath,
                        "BlockPatch file root should be a JSON array '[ ... ]' (Vintage Story expects BlockPatch[])."));
            }
            WorldgenDocument doc = WorldgenDocument.loadBlockPatch(path);
            if (doc.getEntryCount() == 0) {
                issues.add(new ValidationIssue(Severity.WARNING, "Worldgen BlockPatch", relPath, "BlockPatch file contains no entries."));
                return;
            }
            for (int i = 0; i < doc.getEntryCount(); i++) {
                doc.setSelectedIndex(i);
                if (doc.getBlockCodes().isEmpty()) {
                    issues.add(new ValidationIssue(Severity.ERROR, "Worldgen BlockPatch", relPath, "BlockPatch #" + (i + 1) + " has no blockCodes."));
                }
            }
        } catch (Exception e) {
            issues.add(new ValidationIssue(Severity.ERROR, "Worldgen BlockPatch", relPath, "Failed to parse blockpatch JSON: " + e.getMessage()));
        }
    }

    private void validateVoxelRecipeFile(Path path, String relPath, String category, List<ValidationIssue> issues) {
        try {
            List<VoxelRecipeDocument> docs = VoxelRecipeDocument.loadAll(path);
            for (VoxelRecipeDocument doc : docs) {
                if (doc.getIngredientCode().isBlank()) {
                    issues.add(new ValidationIssue(Severity.ERROR, category, relPath, "Voxel recipe ingredient.code is empty."));
                }
                if (doc.getOutputCode().isBlank()) {
                    issues.add(new ValidationIssue(Severity.ERROR, category, relPath, "Voxel recipe output.code is empty."));
                }
                if (doc.countSolidVoxels() == 0) {
                    issues.add(new ValidationIssue(Severity.WARNING, category, relPath, "Voxel recipe pattern has no '#' voxels."));
                }
            }
        } catch (Exception e) {
            issues.add(new ValidationIssue(Severity.ERROR, category, relPath, "Failed to parse voxel recipe JSON: " + e.getMessage()));
        }
    }

    private void validateModInfo(ModWorkspace ws, List<ValidationIssue> issues) {
        Path modInfoFile = ws.getRootDir().resolve("modinfo.json");
        if (!Files.isRegularFile(modInfoFile)) {
            issues.add(new ValidationIssue(Severity.ERROR, "ModInfo", "modinfo.json", "Missing modinfo.json at mod root."));
            return;
        }
        ModInfo info = ws.getModInfo();
        String modId = info.getModId();
        if (modId.isBlank()) {
            issues.add(new ValidationIssue(Severity.ERROR, "ModInfo", "modinfo.json", "modid is required."));
        } else if (!modId.matches("[a-z0-9_]+")) {
            issues.add(new ValidationIssue(Severity.ERROR, "ModInfo", "modinfo.json", "modid must contain only lowercase letters, digits, or underscores: " + modId));
        }
        if (info.getName().isBlank()) {
            issues.add(new ValidationIssue(Severity.WARNING, "ModInfo", "modinfo.json", "Mod display name is empty."));
        }
        if (!info.getVersion().matches("\\d+\\.\\d+\\.\\d+.*")) {
            issues.add(new ValidationIssue(Severity.WARNING, "ModInfo", "modinfo.json", "Version should follow semver (e.g. 1.0.0): " + info.getVersion()));
        }
    }

    private Map<String, String> loadLangSafe(LangManager manager, String code, List<ValidationIssue> issues) {
        try {
            return manager.load(code);
        } catch (Exception e) {
            issues.add(new ValidationIssue(Severity.ERROR, "Lang", "lang/" + code + ".json", "Invalid JSON: " + e.getMessage()));
            return Map.of();
        }
    }

    private void validateItem(
            ModWorkspace ws,
            ItemDocument doc,
            String relPath,
            Map<String, String> enLang,
            Map<String, String> ruLang,
            Map<String, Path> seenCodes,
            List<ValidationIssue> issues
    ) {
        String code = doc.getCode();
        if (code.isBlank()) {
            issues.add(new ValidationIssue(Severity.ERROR, "Item", relPath, "Item 'code' is empty."));
        } else {
            if (!code.matches("[a-z0-9_-]+")) {
                issues.add(new ValidationIssue(Severity.WARNING, "Item", relPath, "Item code should be lowercase alphanumeric/dash: " + code));
            }
            if (seenCodes.containsKey(code)) {
                issues.add(new ValidationIssue(Severity.ERROR, "Item", relPath, "Duplicate item code '" + code + "' (also in " + seenCodes.get(code).getFileName() + ")."));
            } else {
                seenCodes.put(code, doc.getFilePath());
            }
        }

        // Shape check
        String shapeBase = doc.getShapeBase();
        if (!shapeBase.isBlank() && !shapeBase.contains("{")) {
            Path resolved = ws.resolveAsset(shapeBase, "shapes", ".json");
            if (resolved == null) {
                issues.add(new ValidationIssue(Severity.WARNING, "Shape", relPath, "Shape not found locally: " + shapeBase));
            }
        }

        // Textures check
        for (Map.Entry<String, String> tex : doc.getTextures().entrySet()) {
            String ref = tex.getValue();
            if (ref == null || ref.isBlank() || ref.contains("{")) continue;
            Path resolved = ws.resolveAsset(ref, "textures", ".png");
            if (resolved == null) {
                issues.add(new ValidationIssue(Severity.WARNING, "Texture", relPath, "Texture '" + tex.getKey() + "' not found locally: " + ref));
            }
        }

        // Nutrition sanity
        if (doc.hasNutritionProps() && doc.getSatiety() <= 0) {
            issues.add(new ValidationIssue(Severity.WARNING, "Nutrition", relPath, "nutritionProps present, but satiety <= 0."));
        }

        // Combustible sanity
        JsonObject cp = doc.getCombustibleProps();
        if (cp != null && cp.has("smeltedStack")) {
            int mp = VsJson.getInt(cp, "meltingPoint", 0);
            if (mp <= 0) {
                issues.add(new ValidationIssue(Severity.WARNING, "Combustible", relPath, "smeltedStack is set, but meltingPoint <= 0."));
            }
        }

        // Translations check
        for (String variantCode : doc.expandVariantCodes()) {
            String nameKey = "item-" + variantCode;
            if (!enLang.containsKey(nameKey) || enLang.get(nameKey).isBlank()) {
                issues.add(new ValidationIssue(Severity.INFO, "Lang EN", relPath, "Missing English name key: " + nameKey));
            }
            if (!ruLang.containsKey(nameKey) || ruLang.get(nameKey).isBlank()) {
                issues.add(new ValidationIssue(Severity.INFO, "Lang RU", relPath, "Missing Russian name key: " + nameKey));
            }
        }
    }

    private void validateRecipeFile(Path path, String relPath, List<ValidationIssue> issues) {
        try {
            JsonElement el = VsJson.read(path);
            List<JsonObject> recipes = new ArrayList<>();
            if (el.isJsonObject()) {
                recipes.add(el.getAsJsonObject());
            } else if (el.isJsonArray()) {
                for (JsonElement item : el.getAsJsonArray()) {
                    if (item.isJsonObject()) recipes.add(item.getAsJsonObject());
                }
            }
            if (recipes.isEmpty()) {
                issues.add(new ValidationIssue(Severity.WARNING, "Recipe", relPath, "Recipe file contains no recipe objects."));
                return;
            }
            for (JsonObject r : recipes) {
                GridRecipeDocument doc = new GridRecipeDocument(r, path);
                String pattern = doc.getIngredientPattern();
                if (pattern.isBlank()) {
                    issues.add(new ValidationIssue(Severity.ERROR, "Recipe", relPath, "ingredientPattern is empty."));
                }
                Map<String, GridRecipeDocument.IngredientSpec> ingredients = doc.getIngredients();
                Set<String> usedSymbols = new HashSet<>();
                for (char ch : pattern.toCharArray()) {
                    if (ch != ',' && ch != '_' && ch != ' ') {
                        String sym = String.valueOf(ch);
                        usedSymbols.add(sym);
                        if (!ingredients.containsKey(sym)) {
                            issues.add(new ValidationIssue(Severity.ERROR, "Recipe", relPath, "Pattern symbol '" + sym + "' is missing from ingredients."));
                        }
                    }
                }
                if (usedSymbols.isEmpty()) {
                    issues.add(new ValidationIssue(Severity.WARNING, "Recipe", relPath, "Recipe pattern has no ingredients."));
                }
                if (doc.getOutputCode().isBlank()) {
                    issues.add(new ValidationIssue(Severity.ERROR, "Recipe", relPath, "Recipe output.code is empty."));
                }
            }
        } catch (IOException | RuntimeException e) {
            issues.add(new ValidationIssue(Severity.ERROR, "Recipe", relPath, "Failed to parse recipe JSON: " + e.getMessage()));
        }
    }
}
