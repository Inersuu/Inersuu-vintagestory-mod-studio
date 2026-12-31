package at.vintagestory.modelcreator.modstudio.recipes;

import at.vintagestory.modelcreator.modstudio.json.VsJson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Vintage Story crafting grid recipe document (recipes/grid/*.json).
 */
public class GridRecipeDocument {

    public record IngredientSpec(
            String type,
            String code,
            int quantity,
            boolean isTool,
            int toolDurabilityCost
    ) {
    }

    private JsonObject root;
    private Path filePath;

    public GridRecipeDocument() {
        this(new JsonObject(), null);
        setWidth(3);
        setHeight(3);
        setIngredientPattern("___,___,___");
        setOutput("item", "", 1);
    }

    public GridRecipeDocument(JsonObject root, Path filePath) {
        this.root = root != null ? root : new JsonObject();
        this.filePath = filePath;
    }

    public static GridRecipeDocument load(Path path) throws IOException {
        List<GridRecipeDocument> all = loadAll(path);
        return all.isEmpty() ? new GridRecipeDocument(new JsonObject(), path) : all.get(0);
    }

    public static List<GridRecipeDocument> loadAll(Path path) throws IOException {
        JsonElement el = VsJson.read(path);
        List<GridRecipeDocument> list = new java.util.ArrayList<>();
        if (el != null && el.isJsonArray()) {
            for (JsonElement item : el.getAsJsonArray()) {
                if (item != null && item.isJsonObject()) {
                    list.add(new GridRecipeDocument(item.getAsJsonObject(), path));
                }
            }
        } else if (el != null && el.isJsonObject()) {
            list.add(new GridRecipeDocument(el.getAsJsonObject(), path));
        }
        if (list.isEmpty()) {
            list.add(new GridRecipeDocument(new JsonObject(), path));
        }
        return list;
    }

    public static void saveAll(Path target, List<GridRecipeDocument> recipes) throws IOException {
        if (recipes == null || recipes.isEmpty()) return;
        if (recipes.size() == 1) {
            recipes.get(0).save(target);
            return;
        }
        JsonArray arr = new JsonArray();
        for (GridRecipeDocument doc : recipes) {
            arr.add(doc.getRoot());
            doc.filePath = target;
        }
        VsJson.write(target, arr);
    }

    public void save(Path target) throws IOException {
        VsJson.write(target, root);
        this.filePath = target;
    }

    public JsonObject getRoot() {
        return root;
    }

    public Path getFilePath() {
        return filePath;
    }

    public String getIngredientPattern() {
        return VsJson.getString(root, "ingredientPattern", "___,___,___");
    }

    public void setIngredientPattern(String pattern) {
        VsJson.setOrRemoveString(root, "ingredientPattern", pattern);
    }

    public int getWidth() {
        return VsJson.getInt(root, "width", 3);
    }

    public void setWidth(int width) {
        root.addProperty("width", Math.max(1, Math.min(3, width)));
    }

    public int getHeight() {
        return VsJson.getInt(root, "height", 3);
    }

    public void setHeight(int height) {
        root.addProperty("height", Math.max(1, Math.min(3, height)));
    }

    public boolean isShapeless() {
        return VsJson.getBoolean(root, "shapeless", false);
    }

    public void setShapeless(boolean shapeless) {
        if (shapeless) {
            root.addProperty("shapeless", true);
        } else {
            root.remove("shapeless");
        }
    }

    public Map<String, IngredientSpec> getIngredients() {
        Map<String, IngredientSpec> map = new LinkedHashMap<>();
        JsonObject ing = VsJson.getObject(root, "ingredients");
        if (ing != null) {
            for (Map.Entry<String, JsonElement> e : ing.entrySet()) {
                if (!e.getValue().isJsonObject()) continue;
                JsonObject o = e.getValue().getAsJsonObject();
                map.put(e.getKey(), new IngredientSpec(
                        VsJson.getString(o, "type", "item"),
                        VsJson.getString(o, "code", ""),
                        VsJson.getInt(o, "quantity", 1),
                        VsJson.getBoolean(o, "isTool", false),
                        VsJson.getInt(o, "toolDurabilityCost", 1)
                ));
            }
        }
        return map;
    }

    public void setIngredients(Map<String, IngredientSpec> ingredients) {
        JsonObject ing = new JsonObject();
        if (ingredients != null) {
            for (Map.Entry<String, IngredientSpec> e : ingredients.entrySet()) {
                IngredientSpec s = e.getValue();
                if (e.getKey() == null || e.getKey().isBlank() || s == null || s.code().isBlank()) continue;
                JsonObject o = new JsonObject();
                o.addProperty("type", s.type().isBlank() ? "item" : s.type());
                o.addProperty("code", s.code().trim());
                if (s.quantity() > 1) {
                    o.addProperty("quantity", s.quantity());
                }
                if (s.isTool()) {
                    o.addProperty("isTool", true);
                    o.addProperty("toolDurabilityCost", Math.max(1, s.toolDurabilityCost()));
                }
                ing.add(e.getKey().trim(), o);
            }
        }
        root.add("ingredients", ing);
    }

    public String getOutputType() {
        return VsJson.getString(VsJson.getObject(root, "output"), "type", "item");
    }

    public String getOutputCode() {
        return VsJson.getString(VsJson.getObject(root, "output"), "code", "");
    }

    public int getOutputQuantity() {
        return VsJson.getInt(VsJson.getObject(root, "output"), "quantity", 1);
    }

    public void setOutput(String type, String code, int quantity) {
        JsonObject out = new JsonObject();
        out.addProperty("type", (type == null || type.isBlank()) ? "item" : type);
        out.addProperty("code", code == null ? "" : code.trim());
        out.addProperty("quantity", Math.max(1, quantity));
        root.add("output", out);
    }

    /**
     * Builds a normalized pattern and ingredient map directly from a 3x3 cell array of item codes.
     */
    public void applyGrid(String[][] cells3x3, Map<String, IngredientSpec> symbolOverrides) {
        // Determine bounding box of non-empty cells
        int minR = 3, maxR = -1, minC = 3, maxC = -1;
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 3; c++) {
                String val = cells3x3[r][c];
                if (val != null && !val.isBlank()) {
                    minR = Math.min(minR, r);
                    maxR = Math.max(maxR, r);
                    minC = Math.min(minC, c);
                    maxC = Math.max(maxC, c);
                }
            }
        }
        if (maxR < 0) {
            setWidth(1);
            setHeight(1);
            setIngredientPattern("_");
            setIngredients(Map.of());
            return;
        }

        Map<String, String> codeToSymbol = new LinkedHashMap<>();
        Map<String, IngredientSpec> ingredients = new LinkedHashMap<>();
        char nextSym = 'A';

        StringBuilder pattern = new StringBuilder();
        for (int r = minR; r <= maxR; r++) {
            if (r > minR) pattern.append(',');
            for (int c = minC; c <= maxC; c++) {
                String raw = cells3x3[r][c];
                if (raw == null || raw.isBlank()) {
                    pattern.append('_');
                } else {
                    String trimmed = raw.trim();
                    String sym = codeToSymbol.get(trimmed);
                    if (sym == null) {
                        sym = String.valueOf(nextSym++);
                        codeToSymbol.put(trimmed, sym);
                        IngredientSpec override = symbolOverrides != null ? symbolOverrides.get(trimmed) : null;
                        if (override != null) {
                            ingredients.put(sym, override);
                        } else {
                            String type = trimmed.startsWith("block:") ? "block" : "item";
                            String cleanCode = trimmed.startsWith("block:") ? trimmed.substring(6)
                                    : (trimmed.startsWith("item:") ? trimmed.substring(5) : trimmed);
                            ingredients.put(sym, new IngredientSpec(type, cleanCode, 1, false, 1));
                        }
                    }
                    pattern.append(sym);
                }
            }
        }
        setWidth(maxC - minC + 1);
        setHeight(maxR - minR + 1);
        setIngredientPattern(pattern.toString());
        setIngredients(ingredients);
    }

    public void applyGridSpecs(String[][] cells3x3, boolean[][] isTool3x3, int[][] toolCost3x3, int[][] qty3x3) {
        int minR = 3, maxR = -1, minC = 3, maxC = -1;
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 3; c++) {
                String val = cells3x3[r][c];
                if (val != null && !val.isBlank()) {
                    minR = Math.min(minR, r);
                    maxR = Math.max(maxR, r);
                    minC = Math.min(minC, c);
                    maxC = Math.max(maxC, c);
                }
            }
        }
        if (maxR < 0) {
            setWidth(1);
            setHeight(1);
            setIngredientPattern("_");
            setIngredients(Map.of());
            return;
        }

        Map<String, String> keyToSymbol = new LinkedHashMap<>();
        Map<String, IngredientSpec> ingredients = new LinkedHashMap<>();
        char nextSym = 'A';

        StringBuilder pattern = new StringBuilder();
        for (int r = minR; r <= maxR; r++) {
            if (r > minR) pattern.append(',');
            for (int c = minC; c <= maxC; c++) {
                String raw = cells3x3[r][c];
                if (raw == null || raw.isBlank()) {
                    pattern.append('_');
                } else {
                    String trimmed = raw.trim();
                    boolean isTool = isTool3x3 != null && isTool3x3[r][c];
                    int toolCost = isTool && toolCost3x3 != null ? Math.max(1, toolCost3x3[r][c]) : 1;
                    int qty = !isTool && qty3x3 != null ? Math.max(1, qty3x3[r][c]) : 1;
                    String cacheKey = trimmed + "|" + isTool + "|" + toolCost + "|" + qty;

                    String sym = keyToSymbol.get(cacheKey);
                    if (sym == null) {
                        sym = String.valueOf(nextSym++);
                        keyToSymbol.put(cacheKey, sym);
                        String type = trimmed.startsWith("block:") ? "block" : "item";
                        String cleanCode = trimmed.startsWith("block:") ? trimmed.substring(6)
                                : (trimmed.startsWith("item:") ? trimmed.substring(5) : trimmed);
                        ingredients.put(sym, new IngredientSpec(type, cleanCode, qty, isTool, toolCost));
                    }
                    pattern.append(sym);
                }
            }
        }
        setWidth(maxC - minC + 1);
        setHeight(maxR - minR + 1);
        setIngredientPattern(pattern.toString());
        setIngredients(ingredients);
    }

    public IngredientSpec[][] extractGridSpecs3x3() {
        IngredientSpec[][] grid = new IngredientSpec[3][3];
        Map<String, IngredientSpec> ingredients = getIngredients();
        String[] rows = getIngredientPattern().split(",");
        for (int r = 0; r < Math.min(3, rows.length); r++) {
            String row = rows[r].trim();
            for (int c = 0; c < Math.min(3, row.length()); c++) {
                String ch = String.valueOf(row.charAt(c));
                if (!"_".equals(ch) && !" ".equals(ch)) {
                    grid[r][c] = ingredients.get(ch);
                }
            }
        }
        return grid;
    }

    public String[][] extractGrid3x3() {
        String[][] grid = new String[3][3];
        Map<String, IngredientSpec> ingredients = getIngredients();
        String[] rows = getIngredientPattern().split(",");
        for (int r = 0; r < Math.min(3, rows.length); r++) {
            String row = rows[r].trim();
            for (int c = 0; c < Math.min(3, row.length()); c++) {
                String ch = String.valueOf(row.charAt(c));
                if ("_".equals(ch) || " ".equals(ch)) {
                    grid[r][c] = "";
                } else {
                    IngredientSpec spec = ingredients.get(ch);
                    if (spec != null) {
                        grid[r][c] = "block".equals(spec.type()) ? ("block:" + spec.code()) : spec.code();
                    } else {
                        grid[r][c] = "";
                    }
                }
            }
        }
        return grid;
    }

    public String toPrettyJson() {
        return VsJson.formatPretty(root);
    }
}
