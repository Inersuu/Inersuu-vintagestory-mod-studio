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
 * Lossless Vintage Story 1.22.7 barrel recipe document (recipes/barrel/*.json).
 * Supports both solid (quantity) and liquid (litres) ingredients/outputs, plus optional sealHours.
 */
public class BarrelRecipeDocument {

    public record BarrelIngredient(
            String type,
            String code,
            boolean isLiquid,
            double amount
    ) {
        public BarrelIngredient {
            type = normalizeType(type);
            code = code == null ? "" : code.trim();
        }
    }

    private JsonObject root;
    private Path filePath;

    public BarrelRecipeDocument() {
        this(new JsonObject(), null);
        setCode("mybarrelrecipe");
        setIngredients(List.of());
        setOutput("item", "", false, 1);
    }

    public BarrelRecipeDocument(JsonObject root, Path filePath) {
        this.root = root != null ? root : new JsonObject();
        this.filePath = filePath;
    }

    public static BarrelRecipeDocument load(Path path) throws IOException {
        List<BarrelRecipeDocument> all = loadAll(path);
        return all.isEmpty() ? new BarrelRecipeDocument(new JsonObject(), path) : all.get(0);
    }

    public static List<BarrelRecipeDocument> loadAll(Path path) throws IOException {
        JsonElement el = VsJson.read(path);
        List<BarrelRecipeDocument> list = new ArrayList<>();
        if (el != null && el.isJsonArray()) {
            for (JsonElement item : el.getAsJsonArray()) {
                if (item != null && item.isJsonObject()) {
                    list.add(new BarrelRecipeDocument(item.getAsJsonObject(), path));
                }
            }
        } else if (el != null && el.isJsonObject()) {
            list.add(new BarrelRecipeDocument(el.getAsJsonObject(), path));
        }
        if (list.isEmpty()) {
            list.add(new BarrelRecipeDocument(new JsonObject(), path));
        }
        return list;
    }

    public static void saveAll(Path target, List<BarrelRecipeDocument> recipes) throws IOException {
        if (recipes == null || recipes.isEmpty()) {
            return;
        }
        if (recipes.size() == 1) {
            recipes.get(0).save(target);
            return;
        }
        JsonArray arr = new JsonArray();
        for (BarrelRecipeDocument doc : recipes) {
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

    // ===== Core =====

    public String getCode() {
        return VsJson.getString(root, "code", "");
    }

    public void setCode(String code) {
        VsJson.setOrRemoveString(root, "code", code);
    }

    public double getSealHours() {
        double v = VsJson.getDouble(root, "sealHours", 0.0);
        return Double.isFinite(v) && v > 0 ? v : 0.0;
    }

    public void setSealHours(double sealHours) {
        if (!Double.isFinite(sealHours) || sealHours <= 0.0) {
            root.remove("sealHours");
        } else {
            double rounded = VsJson.round3(sealHours);
            if (Math.abs(rounded - Math.rint(rounded)) < 1e-6) {
                root.addProperty("sealHours", (long) Math.rint(rounded));
            } else {
                root.addProperty("sealHours", rounded);
            }
        }
    }

    // ===== Ingredients =====

    public List<BarrelIngredient> getIngredients() {
        List<BarrelIngredient> list = new ArrayList<>();
        JsonArray arr = VsJson.getArray(root, "ingredients");
        if (arr != null) {
            for (JsonElement el : arr) {
                if (!el.isJsonObject()) continue;
                JsonObject o = el.getAsJsonObject();
                String type = normalizeType(VsJson.getString(o, "type", "item"));
                String code = VsJson.getString(o, "code", "");
                Double litres = VsJson.getDouble(o, "litres");
                if (litres != null) {
                    list.add(new BarrelIngredient(type, code, true, Math.max(0.01, litres)));
                } else {
                    int qty = Math.max(1, VsJson.getInt(o, "quantity", 1));
                    list.add(new BarrelIngredient(type, code, false, qty));
                }
            }
        }
        return list;
    }

    public void setIngredients(List<BarrelIngredient> ingredients) {
        JsonArray existing = VsJson.getArray(root, "ingredients");
        JsonArray arr = new JsonArray();
        if (ingredients != null) {
            int idx = 0;
            for (BarrelIngredient ing : ingredients) {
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
                if (ing.isLiquid()) {
                    o.remove("quantity");
                    double safeLitres = Double.isFinite(ing.amount()) ? Math.max(0.01, ing.amount()) : 1.0;
                    o.addProperty("litres", VsJson.round3(safeLitres));
                } else {
                    o.remove("litres");
                    int safeQty = Double.isFinite(ing.amount()) ? Math.max(1, (int) Math.round(ing.amount())) : 1;
                    o.addProperty("quantity", safeQty);
                }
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

    public boolean isOutputLiquid() {
        JsonObject out = VsJson.getObject(root, "output");
        return out != null && VsJson.getDouble(out, "litres") != null;
    }

    public double getOutputAmount() {
        JsonObject out = VsJson.getObject(root, "output");
        if (out == null) return 1.0;
        Double litres = VsJson.getDouble(out, "litres");
        if (litres != null) {
            return Math.max(0.01, litres);
        }
        Integer qty = VsJson.getInt(out, "quantity");
        if (qty != null) return Math.max(1, qty);
        Integer ss = VsJson.getInt(out, "stackSize");
        if (ss != null) return Math.max(1, ss);
        return Math.max(1, VsJson.getInt(out, "stacksize", 1));
    }

    public void setOutput(String type, String code, boolean isLiquid, double amount) {
        JsonObject out = VsJson.getOrCreateObject(root, "output");
        out.addProperty("type", normalizeType(type));
        out.addProperty("code", code == null ? "" : code.trim());
        out.remove("quantity");
        out.remove("stacksize");
        if (isLiquid) {
            out.remove("stackSize");
            double safeLitres = Double.isFinite(amount) ? Math.max(0.01, amount) : 1.0;
            out.addProperty("litres", VsJson.round3(safeLitres));
        } else {
            out.remove("litres");
            int safeQty = Double.isFinite(amount) ? Math.max(1, (int) Math.round(amount)) : 1;
            out.addProperty("stackSize", safeQty);
        }
    }

    private static String normalizeType(String type) {
        if (type == null || type.isBlank()) return "item";
        return type.trim().toLowerCase(java.util.Locale.ROOT);
    }
}
