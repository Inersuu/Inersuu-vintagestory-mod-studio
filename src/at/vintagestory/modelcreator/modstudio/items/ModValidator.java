package at.vintagestory.modelcreator.modstudio.items;

import at.vintagestory.modelcreator.modstudio.json.VsJson;
import at.vintagestory.modelcreator.modstudio.lang.LangManager;
import at.vintagestory.modelcreator.modstudio.project.ModInfo;
import at.vintagestory.modelcreator.modstudio.project.ModWorkspace;
import at.vintagestory.modelcreator.modstudio.recipes.GridRecipeDocument;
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

        return issues;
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
