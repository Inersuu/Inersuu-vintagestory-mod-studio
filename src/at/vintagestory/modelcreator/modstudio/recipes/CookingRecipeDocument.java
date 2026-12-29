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
 * Lossless Vintage Story 1.22.7 cooking pot recipe document (recipes/cooking/*.json).
 * Supports meal recipes (perishableProps + shape + ingredient slots) as well as optional cooksInto item recipes.
 */
public class CookingRecipeDocument {

    public record StackRef(String type, String code) {
        public StackRef {
            type = normalizeType(type);
            code = code == null ? "" : code.trim();
        }
    }

    public record CookingIngredientSlot(
            String code,
            List<StackRef> validStacks,
            int minQuantity,
            int maxQuantity,
            double portionSizeLitres
    ) {
        public CookingIngredientSlot {
            code = code == null ? "" : code.trim();
            validStacks = validStacks == null ? List.of() : List.copyOf(validStacks);
        }
    }

    private JsonObject root;
    private Path filePath;

    public CookingRecipeDocument() {
        this(new JsonObject(), null);
        setCode("stew");
        setFreshHoursAvg(144);
        setTransitionHoursAvg(36);
        setTransitionRatio(1);
        setTransitionedStack("item", "game:rot");
        setShapeBase("game:block/food/meal/liquid");
        setIngredients(List.of());
    }

    public CookingRecipeDocument(JsonObject root, Path filePath) {
        this.root = root != null ? root : new JsonObject();
        this.filePath = filePath;
    }

    public static CookingRecipeDocument load(Path path) throws IOException {
        List<CookingRecipeDocument> all = loadAll(path);
        return all.isEmpty() ? new CookingRecipeDocument(new JsonObject(), path) : all.get(0);
    }

    public static List<CookingRecipeDocument> loadAll(Path path) throws IOException {
        JsonElement el = VsJson.read(path);
        List<CookingRecipeDocument> list = new ArrayList<>();
        if (el != null && el.isJsonArray()) {
            for (JsonElement item : el.getAsJsonArray()) {
                if (item != null && item.isJsonObject()) {
                    list.add(new CookingRecipeDocument(item.getAsJsonObject(), path));
                }
            }
        } else if (el != null && el.isJsonObject()) {
            list.add(new CookingRecipeDocument(el.getAsJsonObject(), path));
        }
        if (list.isEmpty()) {
            list.add(new CookingRecipeDocument(new JsonObject(), path));
        }
        return list;
    }

    public static void saveAll(Path target, List<CookingRecipeDocument> recipes) throws IOException {
        if (recipes == null || recipes.isEmpty()) {
            return;
        }
        if (recipes.size() == 1) {
            recipes.get(0).save(target);
            return;
        }
        JsonArray arr = new JsonArray();
        for (CookingRecipeDocument doc : recipes) {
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

    public String getShapeBase() {
        return VsJson.getString(VsJson.getObject(root, "shape"), "base", "");
    }

    public void setShapeBase(String shapeBase) {
        if (shapeBase == null || shapeBase.isBlank()) {
            JsonObject shape = VsJson.getObject(root, "shape");
            if (shape != null) {
                shape.remove("base");
                VsJson.removeIfEmpty(root, "shape");
            }
        } else {
            JsonObject shape = VsJson.getOrCreateObject(root, "shape");
            shape.addProperty("base", shapeBase.trim());
        }
    }

    // ===== Perishable Props =====

    public boolean hasPerishableProps() {
        return VsJson.getObject(root, "perishableProps") != null;
    }

    public void clearPerishableProps() {
        root.remove("perishableProps");
    }

    public double getFreshHoursAvg() {
        JsonObject pp = VsJson.getObject(root, "perishableProps");
        JsonObject fh = VsJson.getObject(pp, "freshHours");
        double v = VsJson.getDouble(fh, "avg", 0.0);
        return Double.isFinite(v) && v >= 0 ? v : 0.0;
    }

    public void setFreshHoursAvg(double avg) {
        if (!Double.isFinite(avg) || avg <= 0.0) {
            JsonObject pp = VsJson.getObject(root, "perishableProps");
            if (pp != null) {
                pp.remove("freshHours");
                cleanupPerishableProps();
            }
            return;
        }
        JsonObject pp = ensurePerishableProps();
        JsonObject fh = VsJson.getOrCreateObject(pp, "freshHours");
        putCleanNumber(fh, "avg", avg);
    }

    public double getTransitionHoursAvg() {
        JsonObject pp = VsJson.getObject(root, "perishableProps");
        JsonObject th = VsJson.getObject(pp, "transitionHours");
        double v = VsJson.getDouble(th, "avg", 0.0);
        return Double.isFinite(v) && v >= 0 ? v : 0.0;
    }

    public void setTransitionHoursAvg(double avg) {
        if (!Double.isFinite(avg) || avg <= 0.0) {
            JsonObject pp = VsJson.getObject(root, "perishableProps");
            if (pp != null) {
                pp.remove("transitionHours");
                cleanupPerishableProps();
            }
            return;
        }
        JsonObject pp = ensurePerishableProps();
        JsonObject th = VsJson.getOrCreateObject(pp, "transitionHours");
        putCleanNumber(th, "avg", avg);
    }

    public double getTransitionRatio() {
        JsonObject pp = VsJson.getObject(root, "perishableProps");
        double v = VsJson.getDouble(pp, "transitionRatio", 1.0);
        return Double.isFinite(v) && v >= 0 ? v : 1.0;
    }

    public void setTransitionRatio(double ratio) {
        JsonObject pp = ensurePerishableProps();
        double safe = Double.isFinite(ratio) ? Math.max(0.0, ratio) : 1.0;
        putCleanNumber(pp, "transitionRatio", safe);
    }

    public String getTransitionedType() {
        JsonObject pp = VsJson.getObject(root, "perishableProps");
        return normalizeType(VsJson.getString(VsJson.getObject(pp, "transitionedStack"), "type", "item"));
    }

    public String getTransitionedCode() {
        JsonObject pp = VsJson.getObject(root, "perishableProps");
        return VsJson.getString(VsJson.getObject(pp, "transitionedStack"), "code", "");
    }

    public void setTransitionedCode(String code) {
        setTransitionedStack(getTransitionedType(), code);
    }

    public void setTransitionedStack(String type, String code) {
        if (code == null || code.isBlank()) {
            JsonObject pp = VsJson.getObject(root, "perishableProps");
            if (pp != null) {
                pp.remove("transitionedStack");
                cleanupPerishableProps();
            }
            return;
        }
        JsonObject pp = ensurePerishableProps();
        JsonObject ts = VsJson.getOrCreateObject(pp, "transitionedStack");
        ts.addProperty("type", normalizeType(type));
        ts.addProperty("code", code.trim());
    }

    private JsonObject ensurePerishableProps() {
        JsonObject pp = VsJson.getOrCreateObject(root, "perishableProps");
        if (!pp.has("type")) {
            pp.addProperty("type", "Perish");
        }
        return pp;
    }

    private void cleanupPerishableProps() {
        JsonObject pp = VsJson.getObject(root, "perishableProps");
        if (pp == null) return;
        boolean hasData = pp.has("freshHours") || pp.has("transitionHours") || pp.has("transitionedStack");
        if (!hasData) {
            root.remove("perishableProps");
        }
    }

    // ===== Optional CooksInto (for recipes cooking into an item instead of a meal) =====

    public String getCooksIntoType() {
        return normalizeType(VsJson.getString(VsJson.getObject(root, "cooksInto"), "type", "item"));
    }

    public String getCooksIntoCode() {
        return VsJson.getString(VsJson.getObject(root, "cooksInto"), "code", "");
    }

    public int getCooksIntoQty() {
        JsonObject ci = VsJson.getObject(root, "cooksInto");
        if (ci == null) return 1;
        Integer q = VsJson.getInt(ci, "quantity");
        if (q != null) return Math.max(1, q);
        Integer ss = VsJson.getInt(ci, "stackSize");
        if (ss != null) return Math.max(1, ss);
        return Math.max(1, VsJson.getInt(ci, "stacksize", 1));
    }

    public void setCooksInto(String type, String code, int quantity) {
        if (code == null || code.isBlank()) {
            root.remove("cooksInto");
            return;
        }
        JsonObject ci = VsJson.getOrCreateObject(root, "cooksInto");
        ci.addProperty("type", normalizeType(type));
        ci.addProperty("code", code.trim());
        ci.remove("stackSize");
        ci.remove("stacksize");
        ci.addProperty("quantity", Math.max(1, quantity));
    }

    public void setCooksIntoCode(String code) {
        setCooksInto(getCooksIntoType(), code, getCooksIntoQty());
    }

    public void setCooksIntoQty(int quantity) {
        String existingCode = getCooksIntoCode();
        if (!existingCode.isBlank()) {
            setCooksInto(getCooksIntoType(), existingCode, quantity);
        }
    }

    // ===== Ingredients =====

    public List<CookingIngredientSlot> getIngredients() {
        List<CookingIngredientSlot> slots = new ArrayList<>();
        JsonArray arr = VsJson.getArray(root, "ingredients");
        if (arr != null) {
            for (JsonElement el : arr) {
                if (!el.isJsonObject()) continue;
                JsonObject o = el.getAsJsonObject();
                String slotCode = VsJson.getString(o, "code", "");
                List<StackRef> validStacks = new ArrayList<>();
                JsonArray vsArr = VsJson.getArray(o, "validStacks");
                if (vsArr != null) {
                    for (JsonElement sEl : vsArr) {
                        if (!sEl.isJsonObject()) continue;
                        JsonObject so = sEl.getAsJsonObject();
                        validStacks.add(new StackRef(
                                VsJson.getString(so, "type", "item"),
                                VsJson.getString(so, "code", "")
                        ));
                    }
                }
                int minQty = Math.max(0, VsJson.getInt(o, "minQuantity", 0));
                int maxQty = Math.max(minQty, VsJson.getInt(o, "maxQuantity", Math.max(1, minQty)));
                double portionLitres = VsJson.getDouble(o, "portionSizeLitres", 0.0);
                if (!Double.isFinite(portionLitres) || portionLitres < 0) portionLitres = 0.0;
                slots.add(new CookingIngredientSlot(slotCode, validStacks, minQty, maxQty, portionLitres));
            }
        }
        return slots;
    }

    public void setIngredients(List<CookingIngredientSlot> slots) {
        JsonArray existingSlots = VsJson.getArray(root, "ingredients");
        JsonArray arr = new JsonArray();
        if (slots != null) {
            int slotIdx = 0;
            for (CookingIngredientSlot slot : slots) {
                if (slot == null) {
                    slotIdx++;
                    continue;
                }
                JsonObject o;
                JsonArray existingStacks = null;
                if (existingSlots != null && slotIdx < existingSlots.size() && existingSlots.get(slotIdx).isJsonObject()) {
                    o = existingSlots.get(slotIdx).getAsJsonObject().deepCopy();
                    existingStacks = VsJson.getArray(o, "validStacks");
                } else {
                    o = new JsonObject();
                }
                o.addProperty("code", slot.code().trim());

                JsonArray vsArr = new JsonArray();
                int stackIdx = 0;
                for (StackRef ref : slot.validStacks()) {
                    if (ref == null || ref.code().isBlank()) {
                        stackIdx++;
                        continue;
                    }
                    JsonObject so;
                    if (existingStacks != null && stackIdx < existingStacks.size() && existingStacks.get(stackIdx).isJsonObject()) {
                        so = existingStacks.get(stackIdx).getAsJsonObject().deepCopy();
                    } else {
                        so = new JsonObject();
                    }
                    so.addProperty("type", normalizeType(ref.type()));
                    so.addProperty("code", ref.code().trim());
                    vsArr.add(so);
                    stackIdx++;
                }
                o.add("validStacks", vsArr);

                int minQty = Math.max(0, slot.minQuantity());
                int maxQty = Math.max(minQty, slot.maxQuantity());
                o.addProperty("minQuantity", minQty);
                o.addProperty("maxQuantity", maxQty);
                double litres = Double.isFinite(slot.portionSizeLitres()) ? Math.max(0.0, slot.portionSizeLitres()) : 0.0;
                if (litres > 0.0) {
                    putCleanNumber(o, "portionSizeLitres", litres);
                } else {
                    o.remove("portionSizeLitres");
                }
                arr.add(o);
                slotIdx++;
            }
        }
        root.add("ingredients", arr);
    }

    private static String normalizeType(String type) {
        if (type == null || type.isBlank()) return "item";
        return type.trim().toLowerCase(java.util.Locale.ROOT);
    }

    private static void putCleanNumber(JsonObject obj, String key, double value) {
        double rounded = VsJson.round3(value);
        if (Math.abs(rounded - Math.rint(rounded)) < 1e-6) {
            obj.addProperty(key, (long) Math.rint(rounded));
        } else {
            obj.addProperty(key, rounded);
        }
    }
}
