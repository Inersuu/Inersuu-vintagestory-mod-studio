package at.vintagestory.modelcreator.modstudio.blocks;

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
 * Lossless Vintage Story 1.22 blocktypes/*.json document.
 * Every UI field updates the underlying JsonObject directly, preserving custom mod keys,
 * *ByType overrides, and unknown attributes on round-trip save.
 */
public class BlockDocument {

    public record DropEntry(String type, String code, double avg, double var) {
    }

    private JsonObject root;
    private Path filePath;

    public BlockDocument() {
        this(new JsonObject(), null);
    }

    public BlockDocument(JsonObject root, Path filePath) {
        this.root = root != null ? root : new JsonObject();
        this.filePath = filePath;
    }

    public static BlockDocument load(Path path) throws IOException {
        return new BlockDocument(VsJson.readObject(path), path);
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

    // ===== Core Properties =====

    public String getCode() {
        return VsJson.getString(root, "code", "");
    }

    public void setCode(String code) {
        VsJson.setOrRemoveString(root, "code", code);
    }

    public String getBlockClass() {
        return VsJson.getString(root, "class", "Block");
    }

    public void setBlockClass(String blockClass) {
        if (blockClass == null || blockClass.isBlank() || "Block".equals(blockClass.trim())) {
            root.remove("class");
        } else {
            root.addProperty("class", blockClass.trim());
        }
    }

    public String getDrawtype() {
        return VsJson.getString(root, "drawtype", "Cube");
    }

    public void setDrawtype(String drawtype) {
        VsJson.setOrRemoveString(root, "drawtype", drawtype);
    }

    public String getBlockMaterial() {
        return VsJson.getString(root, "blockmaterial", "Stone");
    }

    public void setBlockMaterial(String blockMaterial) {
        VsJson.setOrRemoveString(root, "blockmaterial", blockMaterial);
    }

    public double getResistance() {
        return VsJson.getDouble(root, "resistance", 2.0);
    }

    public void setResistance(double resistance) {
        double safe = Double.isFinite(resistance) ? Math.max(0.0, resistance) : 2.0;
        root.addProperty("resistance", VsJson.round3(safe));
    }

    public int getLightAbsorption() {
        return VsJson.getInt(root, "lightAbsorption", 32);
    }

    public void setLightAbsorption(int lightAbsorption) {
        int clamped = Math.max(0, Math.min(32, lightAbsorption));
        root.addProperty("lightAbsorption", clamped);
    }

    public int[] getLightHsv() {
        JsonArray arr = VsJson.getArray(root, "lightHsv");
        if (arr == null || arr.size() < 3) {
            return null;
        }
        try {
            int h = arr.get(0).isJsonPrimitive() ? arr.get(0).getAsInt() : 0;
            int s = arr.get(1).isJsonPrimitive() ? arr.get(1).getAsInt() : 0;
            int v = arr.get(2).isJsonPrimitive() ? arr.get(2).getAsInt() : 0;
            return new int[]{h, s, v};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public void setLightHsv(int[] hsv) {
        if (hsv == null || hsv.length < 3) {
            root.remove("lightHsv");
            return;
        }
        JsonArray arr = new JsonArray();
        arr.add(Math.max(0, Math.min(63, hsv[0])));
        arr.add(Math.max(0, Math.min(7, hsv[1])));
        arr.add(Math.max(0, Math.min(31, hsv[2])));
        root.add("lightHsv", arr);
    }

    public int getRequiredMiningTier() {
        return VsJson.getInt(root, "requiredMiningTier", 0);
    }

    public void setRequiredMiningTier(int tier) {
        if (tier <= 0) {
            root.remove("requiredMiningTier");
        } else {
            root.addProperty("requiredMiningTier", Math.min(6, tier));
        }
    }

    // ===== Shape & Textures =====

    public String getShapeBase() {
        JsonObject shape = VsJson.getObject(root, "shape");
        return VsJson.getString(shape, "base", "");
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
        JsonObject existing = VsJson.getObject(root, "textures");
        JsonObject texObj = new JsonObject();
        for (Map.Entry<String, String> e : textures.entrySet()) {
            if (e.getKey() == null || e.getKey().isBlank() || e.getValue() == null || e.getValue().isBlank()) {
                continue;
            }
            String key = e.getKey().trim();
            JsonObject entry;
            if (existing != null && existing.has(key) && existing.get(key).isJsonObject()) {
                entry = existing.getAsJsonObject(key).deepCopy();
            } else {
                entry = new JsonObject();
            }
            entry.addProperty("base", e.getValue().trim().replace('\\', '/'));
            texObj.add(key, entry);
        }
        if (texObj.isEmpty()) {
            root.remove("textures");
        } else {
            root.add("textures", texObj);
        }
    }

    // ===== Drops =====

    public List<DropEntry> getDrops() {
        List<DropEntry> list = new ArrayList<>();
        JsonArray arr = VsJson.getArray(root, "drops");
        if (arr != null) {
            for (JsonElement el : arr) {
                if (!el.isJsonObject()) continue;
                JsonObject obj = el.getAsJsonObject();
                String type = VsJson.getString(obj, "type", "item");
                String code = VsJson.getString(obj, "code", "");
                double avg = 1.0;
                double var = 0.0;
                if (obj.has("quantity")) {
                    JsonElement q = obj.get("quantity");
                    if (q.isJsonObject()) {
                        JsonObject qObj = q.getAsJsonObject();
                        avg = VsJson.getDouble(qObj, "avg", 1.0);
                        var = VsJson.getDouble(qObj, "var", 0.0);
                    } else if (q.isJsonPrimitive()) {
                        try {
                            avg = q.getAsDouble();
                        } catch (NumberFormatException ignored) {
                        }
                    }
                }
                list.add(new DropEntry(type, code, avg, var));
            }
        }
        return list;
    }

    public void setDrops(List<DropEntry> drops) {
        if (drops == null || drops.isEmpty()) {
            root.remove("drops");
            return;
        }
        JsonArray existing = VsJson.getArray(root, "drops");
        JsonArray arr = new JsonArray();
        int idx = 0;
        for (DropEntry d : drops) {
            if (d == null || d.code() == null || d.code().isBlank()) {
                idx++;
                continue;
            }
            JsonObject obj;
            if (existing != null && idx < existing.size() && existing.get(idx).isJsonObject()) {
                obj = existing.get(idx).getAsJsonObject().deepCopy();
            } else {
                obj = new JsonObject();
            }
            obj.addProperty("type", (d.type() == null || d.type().isBlank()) ? "item" : d.type().trim().toLowerCase());
            obj.addProperty("code", d.code().trim());
            JsonObject qty = VsJson.getObject(obj, "quantity");
            if (qty == null) {
                qty = new JsonObject();
                obj.add("quantity", qty);
            }
            qty.addProperty("avg", VsJson.round3(Math.max(0.0, d.avg())));
            qty.addProperty("var", VsJson.round3(Math.max(0.0, d.var())));
            arr.add(obj);
            idx++;
        }
        if (arr.isEmpty()) {
            root.remove("drops");
        } else {
            root.add("drops", arr);
        }
    }

    // ===== Sounds =====

    public String getSound(String key) {
        JsonObject sounds = VsJson.getObject(root, "sounds");
        return VsJson.getString(sounds, key, "");
    }

    public void setSound(String key, String value) {
        if (key == null || key.isBlank()) return;
        if (value == null || value.isBlank()) {
            JsonObject sounds = VsJson.getObject(root, "sounds");
            if (sounds != null) {
                sounds.remove(key);
                VsJson.removeIfEmpty(root, "sounds");
            }
            return;
        }
        JsonObject sounds = VsJson.getOrCreateObject(root, "sounds");
        sounds.addProperty(key, value.trim());
    }

    public String getSoundPlace() {
        return getSound("place");
    }

    public void setSoundPlace(String value) {
        setSound("place", value);
    }

    public String getSoundWalk() {
        return getSound("walk");
    }

    public void setSoundWalk(String value) {
        setSound("walk", value);
    }

    public String getSoundBreak() {
        return getSound("break");
    }

    public void setSoundBreak(String value) {
        setSound("break", value);
    }

    public String getSoundHit() {
        return getSound("hit");
    }

    public void setSoundHit(String value) {
        setSound("hit", value);
    }

    // ===== Creative Inventory =====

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
        JsonObject existing = VsJson.getObject(root, "creativeinventory");
        JsonObject ci = new JsonObject();
        for (String tab : tabs) {
            if (tab == null || tab.isBlank()) continue;
            String key = tab.trim();
            if (existing != null && existing.has(key) && existing.get(key).isJsonArray()) {
                ci.add(key, existing.getAsJsonArray(key).deepCopy());
            } else {
                JsonArray arr = new JsonArray();
                arr.add("*");
                ci.add(key, arr);
            }
        }
        if (ci.isEmpty()) {
            root.remove("creativeinventory");
        } else {
            root.add("creativeinventory", ci);
        }
    }

    // ===== Raw Behaviors & VariantGroups =====

    public String getBehaviorsJson() {
        JsonArray arr = VsJson.getArray(root, "behaviors");
        return arr != null ? VsJson.formatPretty(arr) : "";
    }

    public void setBehaviorsJson(String json) {
        if (json == null || json.isBlank()) {
            root.remove("behaviors");
            return;
        }
        JsonElement el = VsJson.parse(json);
        if (el == null || el.isJsonNull()) {
            root.remove("behaviors");
            return;
        }
        if (!el.isJsonArray()) {
            throw new IllegalArgumentException("Expected JSON array for behaviors");
        }
        JsonArray arr = el.getAsJsonArray();
        if (arr.isEmpty()) {
            root.remove("behaviors");
        } else {
            root.add("behaviors", arr);
        }
    }

    public String getVariantGroupsJson() {
        JsonArray arr = VsJson.getArray(root, "variantgroups");
        return arr != null ? VsJson.formatPretty(arr) : "";
    }

    public void setVariantGroupsJson(String json) {
        if (json == null || json.isBlank()) {
            root.remove("variantgroups");
            return;
        }
        JsonElement el = VsJson.parse(json);
        if (el == null || el.isJsonNull()) {
            root.remove("variantgroups");
            return;
        }
        if (!el.isJsonArray()) {
            throw new IllegalArgumentException("Expected JSON array for variantgroups");
        }
        JsonArray arr = el.getAsJsonArray();
        if (arr.isEmpty()) {
            root.remove("variantgroups");
        } else {
            root.add("variantgroups", arr);
        }
    }

    /**
     * Expands concrete variant codes (e.g. code="mybrick", variantgroups states=[red,blue] -> ["mybrick-red", "mybrick-blue"]).
     */
    public List<String> expandVariantCodes() {
        String base = getCode();
        if (base.isBlank()) {
            return List.of();
        }
        List<String> acc = new ArrayList<>();
        acc.add(base);
        JsonArray arr = VsJson.getArray(root, "variantgroups");
        if (arr != null) {
            for (JsonElement el : arr) {
                if (!el.isJsonObject()) continue;
                JsonObject obj = el.getAsJsonObject();
                List<String> states = VsJson.getStringList(obj, "states");
                if (states.isEmpty()) {
                    continue;
                }
                List<String> next = new ArrayList<>();
                for (String prefix : acc) {
                    for (String state : states) {
                        next.add(prefix + "-" + state);
                    }
                }
                acc = next;
            }
        }
        return acc;
    }
}
