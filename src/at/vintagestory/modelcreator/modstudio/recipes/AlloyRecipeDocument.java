package at.vintagestory.modelcreator.modstudio.recipes;

import at.vintagestory.modelcreator.modstudio.json.VsJson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Lossless Vintage Story 1.22.7 alloy recipe document (recipes/alloy/*.json).
 * Preserves unknown custom mod attributes on the underlying JsonObject during round-trip edits.
 */
public class AlloyRecipeDocument {

    public record AlloyIngredient(
            String type,
            String code,
            double minRatio,
            double maxRatio
    ) {
        public AlloyIngredient {
            type = normalizeType(type);
            code = code == null ? "" : code.trim();
        }
    }

    private JsonObject root;
    private Path filePath;

    public AlloyRecipeDocument() {
        this(new JsonObject(), null);
        setIngredients(List.of());
        setOutput("item", "", 1);
    }

    public AlloyRecipeDocument(JsonObject root, Path filePath) {
        this.root = root != null ? root : new JsonObject();
        this.filePath = filePath;
    }

    public static AlloyRecipeDocument load(Path path) throws IOException {
        List<AlloyRecipeDocument> all = loadAll(path);
        return all.isEmpty() ? new AlloyRecipeDocument(new JsonObject(), path) : all.get(0);
    }

    public static List<AlloyRecipeDocument> loadAll(Path path) throws IOException {
        JsonElement el = VsJson.read(path);
        List<AlloyRecipeDocument> list = new ArrayList<>();
        if (el != null && el.isJsonArray()) {
            for (JsonElement item : el.getAsJsonArray()) {
                if (item != null && item.isJsonObject()) {
                    list.add(new AlloyRecipeDocument(item.getAsJsonObject(), path));
                }
            }
        } else if (el != null && el.isJsonObject()) {
            list.add(new AlloyRecipeDocument(el.getAsJsonObject(), path));
        }
        if (list.isEmpty()) {
            list.add(new AlloyRecipeDocument(new JsonObject(), path));
        }
        return list;
    }

    public static void saveAll(Path target, List<AlloyRecipeDocument> recipes) throws IOException {
        if (recipes == null || recipes.isEmpty()) {
            return;
        }
        if (recipes.size() == 1) {
            recipes.get(0).save(target);
            return;
        }
        JsonArray arr = new JsonArray();
        for (AlloyRecipeDocument doc : recipes) {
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

    public void replaceRoot(JsonObject newRoot) {
        this.root = newRoot != null ? newRoot : new JsonObject();
    }

    public Path getFilePath() {
        return filePath;
    }

    public void setFilePath(Path filePath) {
        this.filePath = filePath;
    }

    public String toPrettyJson() {
        return VsJson.formatPretty(root);
    }

    // ===== Ingredients =====

    public List<AlloyIngredient> getIngredients() {
        List<AlloyIngredient> list = new ArrayList<>();
        JsonArray arr = VsJson.getArray(root, "ingredients");
        if (arr != null) {
            for (JsonElement el : arr) {
                if (!el.isJsonObject()) continue;
                JsonObject o = el.getAsJsonObject();
                String type = normalizeType(VsJson.getString(o, "type", "item"));
                String code = VsJson.getString(o, "code", "");
                Double minR = VsJson.getDouble(o, "minRatio");
                if (minR == null) minR = VsJson.getDouble(o, "minratio");
                Double maxR = VsJson.getDouble(o, "maxRatio");
                if (maxR == null) maxR = VsJson.getDouble(o, "maxratio");
                double minRatio = minR != null ? minR : 0.0;
                double maxRatio = maxR != null ? maxR : 1.0;
                list.add(new AlloyIngredient(type, code, minRatio, maxRatio));
            }
        }
        return list;
    }

    public void setIngredients(List<AlloyIngredient> ingredients) {
        JsonArray existing = VsJson.getArray(root, "ingredients");
        JsonArray arr = new JsonArray();
        if (ingredients != null) {
            int idx = 0;
            for (AlloyIngredient ing : ingredients) {
                if (ing == null) {
                    idx++;
                    continue;
                }
                JsonObject o;
                if (existing != null && idx < existing.size() && existing.get(idx).isJsonObject()) {
                    o = existing.get(idx).getAsJsonObject().deepCopy();
                } else {
                    o = new JsonObject();
                }
                o.addProperty("type", normalizeType(ing.type()));
                o.addProperty("code", ing.code().trim());
                o.remove("minratio");
                o.remove("maxratio");
                o.addProperty("minRatio", VsJson.round3(clampRatio(ing.minRatio())));
                o.addProperty("maxRatio", VsJson.round3(clampRatio(ing.maxRatio())));
                arr.add(o);
                idx++;
            }
        }
        root.add("ingredients", arr);
    }

    // ===== Output =====

    public String getOutputType() {
        return normalizeType(VsJson.getString(VsJson.getObject(root, "output"), "type", "item"));
    }

    public String getOutputCode() {
        return VsJson.getString(VsJson.getObject(root, "output"), "code", "");
    }

    public int getOutputStackSize() {
        JsonObject out = VsJson.getObject(root, "output");
        Integer v = VsJson.getInt(out, "stackSize");
        if (v != null) return Math.max(1, v);
        v = VsJson.getInt(out, "stacksize");
        if (v != null) return Math.max(1, v);
        return Math.max(1, VsJson.getInt(out, "quantity", 1));
    }

    public void setOutput(String type, String code, int stackSize) {
        JsonObject out = VsJson.getOrCreateObject(root, "output");
        out.addProperty("type", normalizeType(type));
        out.addProperty("code", code == null ? "" : code.trim());
        out.remove("stacksize");
        out.remove("quantity");
        out.addProperty("stackSize", Math.max(1, stackSize));
    }

    private static String normalizeType(String type) {
        if (type == null || type.isBlank()) return "item";
        return type.trim().toLowerCase(java.util.Locale.ROOT);
    }

    private static double clampRatio(double value) {
        if (!Double.isFinite(value)) return 0.0;
        return Math.max(0.0, Math.min(1.0, value));
    }
}
