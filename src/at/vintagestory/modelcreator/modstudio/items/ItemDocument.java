package at.vintagestory.modelcreator.modstudio.items;

import at.vintagestory.modelcreator.modstudio.json.VsJson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Lossless Vintage Story itemtypes/*.json document.
 * Every UI field updates the underlying JsonObject directly, preserving custom mod keys,
 * *ByType overrides, and unknown attributes on round-trip save.
 */
public class ItemDocument {

    public record VariantGroup(String code, List<String> states, String loadFromProperties) {
    }

    public record TransitionEntry(
            String type,
            double freshHoursAvg,
            double transitionHoursAvg,
            String transitionedType,
            String transitionedCode,
            double transitionRatio
    ) {
    }

    public record BehaviorEntry(String name, JsonObject properties) {
    }

    private JsonObject root;
    private Path filePath;

    public ItemDocument() {
        this(new JsonObject(), null);
    }

    public ItemDocument(JsonObject root, Path filePath) {
        this.root = root != null ? root : new JsonObject();
        this.filePath = filePath;
    }

    public static ItemDocument load(Path path) throws IOException {
        return new ItemDocument(VsJson.readObject(path), path);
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

    public String getItemClass() {
        return VsJson.getString(root, "class", "Item");
    }

    public void setItemClass(String itemClass) {
        if (itemClass == null || itemClass.isBlank() || "Item".equals(itemClass.trim())) {
            root.remove("class");
        } else {
            root.addProperty("class", itemClass.trim());
        }
    }

    public int getMaxStackSize() {
        return VsJson.getInt(root, "maxstacksize", 64);
    }

    public void setMaxStackSize(int size) {
        root.addProperty("maxstacksize", Math.max(1, size));
    }

    public Integer getDurability() {
        return VsJson.getInt(root, "durability");
    }

    public void setDurability(Integer durability) {
        if (durability == null || durability <= 0) {
            root.remove("durability");
        } else {
            root.addProperty("durability", durability);
        }
    }

    public Integer getMaterialDensity() {
        return VsJson.getInt(root, "materialDensity");
    }

    public void setMaterialDensity(Integer density) {
        if (density == null || density <= 0) {
            root.remove("materialDensity");
        } else {
            root.addProperty("materialDensity", density);
        }
    }

    public Integer getStorageFlags() {
        return VsJson.getInt(root, "storageFlags");
    }

    public void setStorageFlags(Integer flags) {
        if (flags == null || flags <= 0) {
            root.remove("storageFlags");
        } else {
            root.addProperty("storageFlags", flags);
        }
    }

    public List<String> getCreativeInventoryTabs() {
        List<String> tabs = new ArrayList<>();
        JsonObject ci = VsJson.getObject(root, "creativeinventory");
        if (ci != null) {
            tabs.addAll(ci.keySet());
        }
        return tabs;
    }

    public void setCreativeInventoryTabs(List<String> tabs) {
        if (tabs == null || tabs.isEmpty()) {
            root.remove("creativeinventory");
            return;
        }
        JsonObject ci = new JsonObject();
        for (String tab : tabs) {
            if (tab == null || tab.isBlank()) continue;
            JsonArray arr = new JsonArray();
            arr.add("*");
            ci.add(tab.trim(), arr);
        }
        if (ci.isEmpty()) {
            root.remove("creativeinventory");
        } else {
            root.add("creativeinventory", ci);
        }
    }

    public List<VariantGroup> getVariantGroups() {
        List<VariantGroup> groups = new ArrayList<>();
        JsonArray arr = VsJson.getArray(root, "variantgroups");
        if (arr != null) {
            for (JsonElement el : arr) {
                if (!el.isJsonObject()) continue;
                JsonObject obj = el.getAsJsonObject();
                String code = VsJson.getString(obj, "code", "");
                List<String> states = VsJson.getStringList(obj, "states");
                String loadFrom = VsJson.getString(obj, "loadFromProperties", "");
                groups.add(new VariantGroup(code, states, loadFrom));
            }
        }
        return groups;
    }

    public void setVariantGroups(List<VariantGroup> groups) {
        if (groups == null || groups.isEmpty()) {
            root.remove("variantgroups");
            return;
        }
        JsonArray arr = new JsonArray();
        for (VariantGroup g : groups) {
            if (g.code() == null || g.code().isBlank()) continue;
            JsonObject obj = new JsonObject();
            obj.addProperty("code", g.code().trim());
            if (g.loadFromProperties() != null && !g.loadFromProperties().isBlank()) {
                obj.addProperty("loadFromProperties", g.loadFromProperties().trim());
            } else {
                VsJson.setStringList(obj, "states", g.states());
            }
            arr.add(obj);
        }
        if (arr.isEmpty()) {
            root.remove("variantgroups");
        } else {
            root.add("variantgroups", arr);
        }
    }

    /**
     * Expands concrete variant codes (e.g. code="pot", variantGroup states=[clay,copper] -> ["pot-clay", "pot-copper"]).
     */
    public List<String> expandVariantCodes() {
        String base = getCode();
        if (base.isBlank()) {
            return List.of();
        }
        List<String> acc = new ArrayList<>();
        acc.add(base);
        for (VariantGroup g : getVariantGroups()) {
            if (g.states().isEmpty()) {
                continue;
            }
            List<String> next = new ArrayList<>();
            for (String prefix : acc) {
                for (String state : g.states()) {
                    next.add(prefix + "-" + state);
                }
            }
            acc = next;
        }
        return acc;
    }

    // ===== Shape & Textures =====

    public String getShapeBase() {
        JsonObject shape = VsJson.getObject(root, "shape");
        return VsJson.getString(shape, "base", "");
    }

    /**
     * Returns shape.base if set, otherwise falls back to the first entry in shapeByType (e.g. fish variants).
     */
    public String getEffectiveShapeRef() {
        String base = getShapeBase();
        if (!base.isBlank()) return base;
        JsonObject byType = VsJson.getObject(root, "shapeByType");
        if (byType != null) {
            for (Map.Entry<String, JsonElement> e : byType.entrySet()) {
                if (e.getValue().isJsonObject()) {
                    String b = VsJson.getString(e.getValue().getAsJsonObject(), "base", "");
                    if (!b.isBlank()) return b;
                }
            }
        }
        return "";
    }

    public void setShapeBase(String base) {
        if (base == null || base.isBlank()) {
            JsonObject shape = VsJson.getObject(root, "shape");
            if (shape != null) {
                shape.remove("base");
                VsJson.removeIfEmpty(root, "shape");
            }
            return;
        }
        JsonObject shape = VsJson.getOrCreateObject(root, "shape");
        shape.addProperty("base", base.trim().replace('\\', '/'));
    }

    public double getShapeRotateX() {
        return VsJson.getDouble(VsJson.getObject(root, "shape"), "rotateX", 0.0);
    }

    public double getShapeRotateY() {
        return VsJson.getDouble(VsJson.getObject(root, "shape"), "rotateY", 0.0);
    }

    public double getShapeRotateZ() {
        return VsJson.getDouble(VsJson.getObject(root, "shape"), "rotateZ", 0.0);
    }

    public void setShapeRotation(double rx, double ry, double rz) {
        JsonObject shape = VsJson.getObject(root, "shape");
        if (shape == null && rx == 0 && ry == 0 && rz == 0) {
            return;
        }
        if (shape == null) {
            shape = VsJson.getOrCreateObject(root, "shape");
        }
        setOrRemoveZero(shape, "rotateX", rx);
        setOrRemoveZero(shape, "rotateY", ry);
        setOrRemoveZero(shape, "rotateZ", rz);
        VsJson.removeIfEmpty(root, "shape");
    }

    public Map<String, String> getTextures() {
        Map<String, String> map = new LinkedHashMap<>();
        JsonObject texObj = VsJson.getObject(root, "textures");
        if (texObj != null) {
            for (Map.Entry<String, JsonElement> e : texObj.entrySet()) {
                if (e.getValue().isJsonObject()) {
                    String base = VsJson.getString(e.getValue().getAsJsonObject(), "base", "");
                    map.put(e.getKey(), base);
                } else if (e.getValue().isJsonPrimitive()) {
                    map.put(e.getKey(), e.getValue().getAsString());
                }
            }
        }
        return map;
    }

    public void setTextures(Map<String, String> textures) {
        if (textures == null || textures.isEmpty()) {
            root.remove("textures");
            return;
        }
        JsonObject texObj = new JsonObject();
        for (Map.Entry<String, String> e : textures.entrySet()) {
            if (e.getKey() == null || e.getKey().isBlank() || e.getValue() == null || e.getValue().isBlank()) {
                continue;
            }
            JsonObject entry = new JsonObject();
            entry.addProperty("base", e.getValue().trim().replace('\\', '/'));
            texObj.add(e.getKey().trim(), entry);
        }
        if (texObj.isEmpty()) {
            root.remove("textures");
        } else {
            root.add("textures", texObj);
        }
    }

    // ===== Transforms =====

    public boolean hasTransform(String slotKey) {
        return VsJson.getObject(root, slotKey) != null;
    }

    public TransformSpec getTransform(String slotKey) {
        return TransformSpec.fromJson(VsJson.getObject(root, slotKey), slotKey);
    }

    public void setTransform(String slotKey, TransformSpec spec) {
        if (spec == null) {
            root.remove(slotKey);
        } else {
            root.add(slotKey, spec.toJson());
        }
    }

    // ===== Tool & Combat =====

    public String getTool() {
        return VsJson.getString(root, "tool", "");
    }

    public void setTool(String tool) {
        VsJson.setOrRemoveString(root, "tool", tool);
    }

    public Integer getToolTier() {
        return VsJson.getInt(root, "tooltier");
    }

    public void setToolTier(Integer tier) {
        if (tier == null || tier < 0) {
            root.remove("tooltier");
        } else {
            root.addProperty("tooltier", tier);
        }
    }

    public Double getAttackPower() {
        return VsJson.getDouble(root, "attackpower");
    }

    public void setAttackPower(Double power) {
        if (power == null || power <= 0) {
            root.remove("attackpower");
        } else {
            root.addProperty("attackpower", VsJson.round3(power));
        }
    }

    public Double getAttackRange() {
        return VsJson.getDouble(root, "attackRange");
    }

    public void setAttackRange(Double range) {
        if (range == null || range <= 0) {
            root.remove("attackRange");
        } else {
            root.addProperty("attackRange", VsJson.round3(range));
        }
    }

    public List<String> getDamagedBy() {
        return VsJson.getStringList(root, "damagedby");
    }

    public void setDamagedBy(List<String> damagedBy) {
        VsJson.setStringList(root, "damagedby", damagedBy);
    }

    public Map<String, Double> getMiningSpeed() {
        Map<String, Double> out = new LinkedHashMap<>();
        JsonObject ms = VsJson.getObject(root, "miningspeed");
        if (ms != null) {
            for (Map.Entry<String, JsonElement> e : ms.entrySet()) {
                if (e.getValue().isJsonPrimitive()) {
                    try {
                        out.put(e.getKey(), e.getValue().getAsDouble());
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
        }
        return out;
    }

    public void setMiningSpeed(Map<String, Double> speeds) {
        if (speeds == null || speeds.isEmpty()) {
            root.remove("miningspeed");
            return;
        }
        JsonObject ms = new JsonObject();
        for (Map.Entry<String, Double> e : speeds.entrySet()) {
            if (e.getKey() != null && !e.getKey().isBlank() && e.getValue() != null && e.getValue() > 0) {
                ms.addProperty(e.getKey().trim(), VsJson.round3(e.getValue()));
            }
        }
        if (ms.isEmpty()) {
            root.remove("miningspeed");
        } else {
            root.add("miningspeed", ms);
        }
    }

    // ===== Nutrition =====

    public boolean hasNutritionProps() {
        return VsJson.getObject(root, "nutritionProps") != null;
    }

    public double getSatiety() {
        return VsJson.getDouble(VsJson.getObject(root, "nutritionProps"), "satiety", 0.0);
    }

    public String getFoodCategory() {
        return VsJson.getString(VsJson.getObject(root, "nutritionProps"), "foodcategory", "Vegetable");
    }

    public double getNutritionHealth() {
        return VsJson.getDouble(VsJson.getObject(root, "nutritionProps"), "health", 0.0);
    }

    public double getIntoxication() {
        return VsJson.getDouble(VsJson.getObject(root, "nutritionProps"), "intoxication", 0.0);
    }

    public void setNutritionProps(boolean enabled, double satiety, String foodCategory, double health, double intoxication) {
        if (!enabled) {
            root.remove("nutritionProps");
            return;
        }
        JsonObject np = VsJson.getOrCreateObject(root, "nutritionProps");
        np.addProperty("satiety", VsJson.round3(satiety));
        np.addProperty("foodcategory", (foodCategory == null || foodCategory.isBlank()) ? "Vegetable" : foodCategory);
        setOrRemoveZero(np, "health", health);
        setOrRemoveZero(np, "intoxication", intoxication);
    }

    // ===== Transitions (Spoilage / Drying / Curing / Ripening / Melting) =====

    public List<TransitionEntry> getTransitionableProps() {
        List<TransitionEntry> list = new ArrayList<>();
        JsonArray arr = VsJson.getArray(root, "transitionableProps");
        if (arr != null) {
            for (JsonElement el : arr) {
                if (!el.isJsonObject()) continue;
                JsonObject obj = el.getAsJsonObject();
                String type = VsJson.getString(obj, "type", "Perish");
                double freshAvg = extractNatFloatAvg(obj.get("freshHours"), 48.0);
                double transAvg = extractNatFloatAvg(obj.get("transitionHours"), 12.0);
                JsonObject stack = VsJson.getObject(obj, "transitionedStack");
                String stackType = VsJson.getString(stack, "type", "item");
                String stackCode = VsJson.getString(stack, "code", "game:rot");
                double ratio = VsJson.getDouble(obj, "transitionRatio", 1.0);
                list.add(new TransitionEntry(type, freshAvg, transAvg, stackType, stackCode, ratio));
            }
        }
        return list;
    }

    public void setTransitionableProps(List<TransitionEntry> entries) {
        if (entries == null || entries.isEmpty()) {
            root.remove("transitionableProps");
            return;
        }
        JsonArray arr = new JsonArray();
        for (TransitionEntry t : entries) {
            JsonObject obj = new JsonObject();
            obj.addProperty("type", t.type().isBlank() ? "Perish" : t.type());

            JsonObject fresh = new JsonObject();
            fresh.addProperty("avg", VsJson.round3(t.freshHoursAvg()));
            obj.add("freshHours", fresh);

            JsonObject trans = new JsonObject();
            trans.addProperty("avg", VsJson.round3(t.transitionHoursAvg()));
            obj.add("transitionHours", trans);

            if (t.transitionedCode() != null && !t.transitionedCode().isBlank()) {
                JsonObject stack = new JsonObject();
                stack.addProperty("type", t.transitionedType().isBlank() ? "item" : t.transitionedType());
                stack.addProperty("code", t.transitionedCode().trim());
                obj.add("transitionedStack", stack);
            }
            obj.addProperty("transitionRatio", VsJson.round3(t.transitionRatio()));
            arr.add(obj);
        }
        root.add("transitionableProps", arr);
    }

    // ===== Combustible / Smelting / Cooking / Firing =====

    public boolean hasCombustibleProps() {
        return VsJson.getObject(root, "combustibleProps") != null;
    }

    public JsonObject getCombustibleProps() {
        return VsJson.getObject(root, "combustibleProps");
    }

    public void setCombustibleProps(
            boolean enabled,
            int burnTemperature,
            double burnDuration,
            int meltingPoint,
            double meltingDuration,
            int smeltedRatio,
            String smeltingType,
            String smeltedStackType,
            String smeltedStackCode,
            boolean requiresContainer
    ) {
        if (!enabled) {
            root.remove("combustibleProps");
            return;
        }
        JsonObject cp = VsJson.getOrCreateObject(root, "combustibleProps");
        if (burnTemperature > 0) cp.addProperty("burnTemperature", burnTemperature);
        else cp.remove("burnTemperature");

        if (burnDuration > 0) cp.addProperty("burnDuration", VsJson.round3(burnDuration));
        else cp.remove("burnDuration");

        if (meltingPoint > 0) cp.addProperty("meltingPoint", meltingPoint);
        else cp.remove("meltingPoint");

        if (meltingDuration > 0) cp.addProperty("meltingDuration", VsJson.round3(meltingDuration));
        else cp.remove("meltingDuration");

        if (smeltedRatio > 0) cp.addProperty("smeltedRatio", smeltedRatio);
        else cp.remove("smeltedRatio");

        VsJson.setOrRemoveString(cp, "smeltingType", smeltingType);

        if (smeltedStackCode != null && !smeltedStackCode.isBlank()) {
            JsonObject stack = new JsonObject();
            stack.addProperty("type", (smeltedStackType == null || smeltedStackType.isBlank()) ? "item" : smeltedStackType);
            stack.addProperty("code", smeltedStackCode.trim());
            cp.add("smeltedStack", stack);
        } else {
            cp.remove("smeltedStack");
        }

        if (requiresContainer) cp.addProperty("requiresContainer", true);
        else cp.remove("requiresContainer");

        VsJson.removeIfEmpty(root, "combustibleProps");
    }

    // ===== Grinding & Crushing =====

    public String getGrindingOutputCode() {
        JsonObject gp = VsJson.getObject(root, "grindingProps");
        JsonObject stack = VsJson.getObject(gp, "groundStack");
        return VsJson.getString(stack, "code", "");
    }

    public String getGrindingOutputType() {
        JsonObject gp = VsJson.getObject(root, "grindingProps");
        JsonObject stack = VsJson.getObject(gp, "groundStack");
        return VsJson.getString(stack, "type", "item");
    }

    public void setGrindingProps(String type, String code) {
        if (code == null || code.isBlank()) {
            root.remove("grindingProps");
            return;
        }
        JsonObject gp = VsJson.getOrCreateObject(root, "grindingProps");
        JsonObject stack = new JsonObject();
        stack.addProperty("type", (type == null || type.isBlank()) ? "item" : type);
        stack.addProperty("code", code.trim());
        gp.add("groundStack", stack);
    }

    public String getCrushingOutputCode() {
        JsonObject cp = VsJson.getObject(root, "crushingProps");
        JsonObject stack = VsJson.getObject(cp, "crushedStack");
        return VsJson.getString(stack, "code", "");
    }

    public String getCrushingOutputType() {
        JsonObject cp = VsJson.getObject(root, "crushingProps");
        JsonObject stack = VsJson.getObject(cp, "crushedStack");
        return VsJson.getString(stack, "type", "item");
    }

    public int getCrushingHardnessTier() {
        return VsJson.getInt(VsJson.getObject(root, "crushingProps"), "hardnessTier", 1);
    }

    public double getCrushingQuantity() {
        JsonObject cp = VsJson.getObject(root, "crushingProps");
        return extractNatFloatAvg(cp == null ? null : cp.get("quantity"), 1.0);
    }

    public void setCrushingProps(String type, String code, int hardnessTier, double quantityAvg) {
        if (code == null || code.isBlank()) {
            root.remove("crushingProps");
            return;
        }
        JsonObject cp = VsJson.getOrCreateObject(root, "crushingProps");
        JsonObject stack = new JsonObject();
        stack.addProperty("type", (type == null || type.isBlank()) ? "item" : type);
        stack.addProperty("code", code.trim());
        cp.add("crushedStack", stack);
        cp.addProperty("hardnessTier", Math.max(0, hardnessTier));
        JsonObject qty = new JsonObject();
        qty.addProperty("avg", VsJson.round3(Math.max(0.1, quantityAvg)));
        cp.add("quantity", qty);
    }

    // ===== Behaviors & Attributes =====

    public List<BehaviorEntry> getBehaviors() {
        List<BehaviorEntry> list = new ArrayList<>();
        JsonArray arr = VsJson.getArray(root, "behaviors");
        if (arr != null) {
            for (JsonElement el : arr) {
                if (!el.isJsonObject()) continue;
                JsonObject obj = el.getAsJsonObject();
                String name = VsJson.getString(obj, "name", "");
                JsonObject props = VsJson.getObject(obj, "properties");
                list.add(new BehaviorEntry(name, props != null ? props.deepCopy() : new JsonObject()));
            }
        }
        return list;
    }

    public void setBehaviors(List<BehaviorEntry> behaviors) {
        if (behaviors == null || behaviors.isEmpty()) {
            root.remove("behaviors");
            return;
        }
        JsonArray arr = new JsonArray();
        for (BehaviorEntry b : behaviors) {
            if (b.name() == null || b.name().isBlank()) continue;
            JsonObject obj = new JsonObject();
            obj.addProperty("name", b.name().trim());
            if (b.properties() != null && !b.properties().isEmpty()) {
                obj.add("properties", b.properties().deepCopy());
            }
            arr.add(obj);
        }
        if (arr.isEmpty()) {
            root.remove("behaviors");
        } else {
            root.add("behaviors", arr);
        }
    }

    public JsonObject getAttributes() {
        JsonObject attrs = VsJson.getObject(root, "attributes");
        return attrs != null ? attrs : new JsonObject();
    }

    public void setAttributes(JsonObject attributes) {
        if (attributes == null || attributes.isEmpty()) {
            root.remove("attributes");
        } else {
            root.add("attributes", attributes);
        }
    }

    public boolean getAttributeBool(String key) {
        return VsJson.getBoolean(VsJson.getObject(root, "attributes"), key, false);
    }

    public void setAttributeBool(String key, boolean enabled) {
        if (!enabled) {
            JsonObject attrs = VsJson.getObject(root, "attributes");
            if (attrs != null) {
                attrs.remove(key);
                VsJson.removeIfEmpty(root, "attributes");
            }
            return;
        }
        JsonObject attrs = VsJson.getOrCreateObject(root, "attributes");
        attrs.addProperty(key, true);
    }

    private static double extractNatFloatAvg(JsonElement el, double fallback) {
        if (el == null || el.isJsonNull()) return fallback;
        if (el.isJsonPrimitive()) {
            try {
                return el.getAsDouble();
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        if (el.isJsonObject()) {
            return VsJson.getDouble(el.getAsJsonObject(), "avg", fallback);
        }
        return fallback;
    }

    private static void setOrRemoveZero(JsonObject obj, String key, double val) {
        if (Math.abs(val) < 1e-6) {
            obj.remove(key);
        } else {
            obj.addProperty(key, VsJson.round3(val));
        }
    }
}
