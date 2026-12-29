package at.vintagestory.modelcreator.modstudio.configs;

import at.vintagestory.modelcreator.modstudio.json.VsJson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Lossless Vintage Story JSON array document for:
 * - assets/<modid>/config/characterclasses.json (Kind.CHARACTER_CLASSES)
 * - assets/<modid>/config/traits.json (Kind.TRAITS)
 *
 * Always preserves a JSON Array root (matching vanilla schemas) and keeps all unknown fields
 * inside class, gear, and trait objects across round-trip edits.
 */
public class CharacterClassTraitDocument {

    public enum Kind {
        CHARACTER_CLASSES("characterclasses.json"),
        TRAITS("traits.json");

        private final String defaultFileName;

        Kind(String defaultFileName) {
            this.defaultFileName = defaultFileName;
        }

        public String getDefaultFileName() {
            return defaultFileName;
        }
    }

    public record GearEntry(String type, String code, Integer quantity) {
        public GearEntry(String type, String code) {
            this(type, code, null);
        }
    }

    private final Kind kind;
    private JsonArray rootArray;
    private int selectedIndex = 0;
    private Path filePath;

    public CharacterClassTraitDocument(Kind kind) {
        this.kind = kind != null ? kind : Kind.CHARACTER_CLASSES;
        this.rootArray = new JsonArray();
    }

    private CharacterClassTraitDocument(Kind kind, JsonArray rootArray, Path filePath) {
        this.kind = kind != null ? kind : Kind.CHARACTER_CLASSES;
        this.filePath = filePath;
        setRootArrayInternal(rootArray);
    }

    // ===== Static Factories & Presets =====

    public static CharacterClassTraitDocument createCharacterClasses() {
        return createDefaultCharacterClasses();
    }

    public static CharacterClassTraitDocument createDefaultCharacterClasses() {
        CharacterClassTraitDocument doc = new CharacterClassTraitDocument(Kind.CHARACTER_CLASSES);
        doc.addClassEntry("wanderer");
        doc.setEnabled(true);
        doc.setTraits(List.of("focused", "fleetfooted"));
        doc.setGear(List.of(
                new GearEntry("item", "clothes-upperbody-commoner-shirt", null),
                new GearEntry("item", "clothes-lowerbody-commoner-trousers", null),
                new GearEntry("item", "clothes-foot-commoner-boots", null)
        ));
        doc.setSelectedIndex(0);
        return doc;
    }

    public static CharacterClassTraitDocument createTraits() {
        return createDefaultTraits();
    }

    public static CharacterClassTraitDocument createDefaultTraits() {
        CharacterClassTraitDocument doc = new CharacterClassTraitDocument(Kind.TRAITS);
        doc.addTraitEntry("sharpeyed", "positive");
        Map<String, Double> posAttrs = new LinkedHashMap<>();
        posAttrs.put("rangedWeaponsDamage", 0.15);
        posAttrs.put("rangedWeaponsAcc", 0.25);
        doc.setAttributes(posAttrs);

        doc.addTraitEntry("clumsy", "negative");
        Map<String, Double> negAttrs = new LinkedHashMap<>();
        negAttrs.put("meleeWeaponsDamage", -0.1);
        doc.setAttributes(negAttrs);

        doc.setSelectedIndex(0);
        return doc;
    }

    // ===== Load / Save =====

    public static CharacterClassTraitDocument loadCharacterClasses(Path path) throws IOException {
        return load(path, Kind.CHARACTER_CLASSES);
    }

    public static CharacterClassTraitDocument loadTraits(Path path) throws IOException {
        return load(path, Kind.TRAITS);
    }

    public static CharacterClassTraitDocument load(Path path, Kind kind) throws IOException {
        Kind resolvedKind = kind != null ? kind : Kind.CHARACTER_CLASSES;
        JsonElement el = VsJson.read(path);
        if (el == null || el.isJsonNull()) {
            return new CharacterClassTraitDocument(resolvedKind, new JsonArray(), path);
        }
        if (!el.isJsonArray()) {
            throw new IOException("Expected JSON array at root in " + path);
        }
        return new CharacterClassTraitDocument(resolvedKind, el.getAsJsonArray(), path);
    }

    public void save(Path target) throws IOException {
        VsJson.write(target, rootArray);
        this.filePath = target;
    }

    // ===== Core Accessors =====

    public Kind getKind() {
        return kind;
    }

    public Path getFilePath() {
        return filePath;
    }

    public void setFilePath(Path filePath) {
        this.filePath = filePath;
    }

    public JsonArray getRootArray() {
        return rootArray;
    }

    public String toPrettyJson() {
        return VsJson.formatPretty(rootArray);
    }

    public void replaceFromJson(String jsonText) {
        if (jsonText == null || jsonText.isBlank()) {
            throw new IllegalArgumentException("JSON cannot be empty");
        }
        JsonElement el = VsJson.parse(jsonText);
        if (el == null || !el.isJsonArray()) {
            throw new IllegalArgumentException(
                    (kind == Kind.CHARACTER_CLASSES ? "characterclasses.json" : "traits.json")
                            + " must have a JSON array at root");
        }
        setRootArrayInternal(el.getAsJsonArray());
    }

    private void setRootArrayInternal(JsonArray arr) {
        this.rootArray = arr != null ? arr : new JsonArray();
        int count = getEntryCount();
        if (count <= 0) {
            selectedIndex = -1;
        } else if (selectedIndex < 0) {
            selectedIndex = 0;
        } else if (selectedIndex >= count) {
            selectedIndex = count - 1;
        }
    }

    // ===== Array Entry Navigation =====

    public int getEntryCount() {
        int count = 0;
        for (JsonElement el : rootArray) {
            if (el != null && el.isJsonObject()) {
                count++;
            }
        }
        return count;
    }

    public int getSelectedIndex() {
        int count = getEntryCount();
        if (count <= 0) {
            return -1;
        }
        if (selectedIndex < 0) {
            selectedIndex = 0;
        } else if (selectedIndex >= count) {
            selectedIndex = count - 1;
        }
        return selectedIndex;
    }

    public void setSelectedIndex(int index) {
        int count = getEntryCount();
        if (count <= 0) {
            this.selectedIndex = -1;
            return;
        }
        this.selectedIndex = Math.max(0, Math.min(index, count - 1));
    }

    public JsonObject getObjectAt(int index) {
        if (index < 0) return null;
        int objIdx = 0;
        for (JsonElement el : rootArray) {
            if (el != null && el.isJsonObject()) {
                if (objIdx == index) {
                    return el.getAsJsonObject();
                }
                objIdx++;
            }
        }
        return null;
    }

    public JsonObject getActiveObject() {
        int idx = getSelectedIndex();
        return idx >= 0 ? getObjectAt(idx) : null;
    }

    private JsonObject getOrCreateActiveObject() {
        JsonObject active = getActiveObject();
        if (active != null) {
            return active;
        }
        if (kind == Kind.CHARACTER_CLASSES) {
            addClassEntry("customclass");
        } else {
            addTraitEntry("customtrait", "positive");
        }
        return getActiveObject();
    }

    public String getEntryLabel(int index) {
        JsonObject obj = getObjectAt(index);
        if (obj == null) {
            return "#" + (index + 1);
        }
        String code = VsJson.getString(obj, "code", "");
        if (kind == Kind.TRAITS) {
            String type = VsJson.getString(obj, "type", "");
            String base = code.isBlank() ? "#" + (index + 1) : "#" + (index + 1) + " — " + code;
            return type.isBlank() ? base : base + " [" + type + "]";
        }
        boolean enabled = VsJson.getBoolean(obj, "enabled", true);
        String base = code.isBlank() ? "#" + (index + 1) : "#" + (index + 1) + " — " + code;
        return enabled ? base : base + " (disabled)";
    }

    public int addClassEntry(String code) {
        JsonObject obj = new JsonObject();
        obj.addProperty("enabled", true);
        String cleanCode = (code == null || code.isBlank()) ? "customclass" : code.trim();
        obj.addProperty("code", cleanCode);
        obj.add("traits", new JsonArray());
        obj.add("gear", new JsonArray());
        rootArray.add(obj);
        selectedIndex = getEntryCount() - 1;
        return selectedIndex;
    }

    public int addTraitEntry(String code, String type) {
        JsonObject obj = new JsonObject();
        String cleanCode = (code == null || code.isBlank()) ? "customtrait" : code.trim();
        String cleanType = (type == null || type.isBlank()) ? "positive" : type.trim();
        obj.addProperty("code", cleanCode);
        obj.addProperty("type", cleanType);
        obj.add("attributes", new JsonObject());
        rootArray.add(obj);
        selectedIndex = getEntryCount() - 1;
        return selectedIndex;
    }

    public boolean removeEntry(int index) {
        if (index < 0) return false;
        int objIdx = 0;
        for (int i = 0; i < rootArray.size(); i++) {
            JsonElement el = rootArray.get(i);
            if (el != null && el.isJsonObject()) {
                if (objIdx == index) {
                    rootArray.remove(i);
                    int count = getEntryCount();
                    if (count <= 0) {
                        selectedIndex = -1;
                    } else {
                        selectedIndex = Math.max(0, Math.min(selectedIndex, count - 1));
                    }
                    return true;
                }
                objIdx++;
            }
        }
        return false;
    }

    public boolean removeSelectedEntry() {
        return removeEntry(getSelectedIndex());
    }

    // ===== Common Field: code =====

    public String getCode() {
        JsonObject obj = getActiveObject();
        return obj != null ? VsJson.getString(obj, "code", "") : "";
    }

    public void setCode(String code) {
        JsonObject obj = getOrCreateActiveObject();
        VsJson.setOrRemoveString(obj, "code", code);
    }

    // ===== Character Class Fields =====

    public boolean isEnabled() {
        JsonObject obj = getActiveObject();
        return obj == null || VsJson.getBoolean(obj, "enabled", true);
    }

    public void setEnabled(boolean enabled) {
        JsonObject obj = getOrCreateActiveObject();
        obj.addProperty("enabled", enabled);
    }

    public List<String> getTraits() {
        JsonObject obj = getActiveObject();
        return obj != null ? VsJson.getStringList(obj, "traits") : new ArrayList<>();
    }

    public void setTraits(List<String> traits) {
        JsonObject obj = getOrCreateActiveObject();
        JsonArray arr = new JsonArray();
        if (traits != null) {
            for (String trait : traits) {
                if (trait != null && !trait.isBlank()) {
                    arr.add(trait.trim());
                }
            }
        }
        obj.add("traits", arr);
    }

    public List<GearEntry> getGear() {
        List<GearEntry> result = new ArrayList<>();
        JsonObject obj = getActiveObject();
        if (obj == null) return result;
        JsonArray arr = VsJson.getArray(obj, "gear");
        if (arr == null) return result;
        for (JsonElement el : arr) {
            if (el != null && el.isJsonObject()) {
                JsonObject g = el.getAsJsonObject();
                String type = VsJson.getString(g, "type", "item");
                String code = VsJson.getString(g, "code", "");
                Integer qty = VsJson.getInt(g, "quantity");
                if (qty != null && qty <= 0) {
                    qty = null;
                }
                result.add(new GearEntry(type, code, qty));
            }
        }
        return result;
    }

    public void setGear(List<GearEntry> entries) {
        JsonObject obj = getOrCreateActiveObject();
        JsonArray oldArr = VsJson.getArray(obj, "gear");
        List<JsonObject> oldObjects = new ArrayList<>();
        if (oldArr != null) {
            for (JsonElement el : oldArr) {
                if (el != null && el.isJsonObject()) {
                    oldObjects.add(el.getAsJsonObject());
                }
            }
        }
        boolean[] usedOld = new boolean[oldObjects.size()];

        JsonArray nextArr = new JsonArray();
        if (entries != null) {
            for (int i = 0; i < entries.size(); i++) {
                GearEntry entry = entries.get(i);
                if (entry == null) continue;
                String code = entry.code() != null ? entry.code().trim() : "";
                if (code.isEmpty()) continue;
                String type = (entry.type() == null || entry.type().isBlank()) ? "item" : entry.type().trim();

                JsonObject target = findMatchingGearObject(oldObjects, usedOld, type, code, i);
                target.addProperty("type", type);
                target.addProperty("code", code);
                if (entry.quantity() != null && entry.quantity() > 0) {
                    target.addProperty("quantity", entry.quantity());
                } else {
                    target.remove("quantity");
                }
                nextArr.add(target);
            }
        }
        obj.add("gear", nextArr);
    }

    private static JsonObject findMatchingGearObject(
            List<JsonObject> oldObjects,
            boolean[] usedOld,
            String type,
            String code,
            int index
    ) {
        // Prefer exact (type, code) match to preserve extra fields like attributes even when reordered
        for (int j = 0; j < oldObjects.size(); j++) {
            if (usedOld[j]) continue;
            JsonObject candidate = oldObjects.get(j);
            String cType = VsJson.getString(candidate, "type", "item");
            String cCode = VsJson.getString(candidate, "code", "");
            if (cType.equals(type) && cCode.equals(code)) {
                usedOld[j] = true;
                return candidate.deepCopy();
            }
        }
        // Fallback to same positional slot if unused (covers in-place rename of code/type)
        if (index < oldObjects.size() && !usedOld[index]) {
            usedOld[index] = true;
            return oldObjects.get(index).deepCopy();
        }
        return new JsonObject();
    }

    // ===== Trait Fields =====

    public String getTraitType() {
        JsonObject obj = getActiveObject();
        return obj != null ? VsJson.getString(obj, "type", "positive") : "positive";
    }

    public void setTraitType(String type) {
        JsonObject obj = getOrCreateActiveObject();
        String clean = (type == null || type.isBlank()) ? "positive" : type.trim();
        obj.addProperty("type", clean);
    }

    public Map<String, Double> getAttributes() {
        Map<String, Double> out = new LinkedHashMap<>();
        JsonObject obj = getActiveObject();
        if (obj == null) return out;
        JsonObject attrs = VsJson.getObject(obj, "attributes");
        if (attrs == null) return out;
        for (Map.Entry<String, JsonElement> e : attrs.entrySet()) {
            JsonElement val = e.getValue();
            if (val != null && val.isJsonPrimitive()) {
                try {
                    out.put(e.getKey(), val.getAsDouble());
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return out;
    }

    public void setAttributes(Map<String, Double> attributes) {
        JsonObject obj = getOrCreateActiveObject();
        JsonObject oldAttrs = VsJson.getObject(obj, "attributes");
        JsonObject nextAttrs = new JsonObject();
        if (attributes != null) {
            for (Map.Entry<String, Double> e : attributes.entrySet()) {
                String key = e.getKey() != null ? e.getKey().trim() : "";
                Double val = e.getValue();
                if (key.isEmpty() || val == null || val.isNaN() || val.isInfinite()) continue;
                nextAttrs.add(key, toCleanNumberPrimitive(val, oldAttrs != null ? oldAttrs.get(key) : null));
            }
        }
        // Preserve non-numeric unknown attribute entries if any existed
        if (oldAttrs != null) {
            for (Map.Entry<String, JsonElement> e : oldAttrs.entrySet()) {
                JsonElement oldVal = e.getValue();
                if (oldVal != null && !oldVal.isJsonPrimitive() && !nextAttrs.has(e.getKey())) {
                    nextAttrs.add(e.getKey(), oldVal.deepCopy());
                }
            }
        }
        obj.add("attributes", nextAttrs);
    }

    private static JsonPrimitive toCleanNumberPrimitive(double value, JsonElement previous) {
        if (previous != null && previous.isJsonPrimitive() && previous.getAsJsonPrimitive().isNumber()) {
            try {
                if (Double.compare(previous.getAsDouble(), value) == 0) {
                    return previous.getAsJsonPrimitive().deepCopy();
                }
            } catch (NumberFormatException ignored) {
            }
        }
        double roundedInt = Math.rint(value);
        if (Math.abs(value - roundedInt) < 1e-9 && Math.abs(roundedInt) <= Integer.MAX_VALUE) {
            return new JsonPrimitive((int) roundedInt);
        }
        return new JsonPrimitive(value);
    }
}
