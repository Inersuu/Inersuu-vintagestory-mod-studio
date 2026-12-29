package at.vintagestory.modelcreator.modstudio.world;

import at.vintagestory.modelcreator.modstudio.json.VsJson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Lossless Vintage Story worldproperties document ({@code assets/<modid>/worldproperties/**&#47;*.json}).
 * Preserves all unknown root keys, original key casing (e.g. {@code Code} vs {@code code}),
 * and arbitrary per-variant properties during round-trip edits.
 */
public class WorldPropertyDocument {

    /**
     * Immutable snapshot of a single variant entry in {@code variants[]}.
     */
    public record VariantEntry(String code, Map<String, JsonElement> extraProperties) {
    }

    private JsonObject root;
    private Path filePath;

    public WorldPropertyDocument() {
        this(new JsonObject(), null);
        ensureBasicStructure("custom");
    }

    public WorldPropertyDocument(JsonObject root, Path filePath) {
        this.root = root != null ? root : new JsonObject();
        this.filePath = filePath;
    }

    public static WorldPropertyDocument load(Path path) throws IOException {
        JsonObject obj = VsJson.readObject(path);
        return new WorldPropertyDocument(obj, path);
    }

    public static WorldPropertyDocument createEmpty(String code) {
        WorldPropertyDocument doc = new WorldPropertyDocument(new JsonObject(), null);
        doc.setCode((code == null || code.isBlank()) ? "custom" : code.trim());
        doc.getOrCreateVariantsArray();
        return doc;
    }

    public void save(Path target) throws IOException {
        VsJson.write(target, root);
        this.filePath = target;
    }

    public Path getFilePath() {
        return filePath;
    }

    public void setFilePath(Path filePath) {
        this.filePath = filePath;
    }

    public JsonObject getRoot() {
        return root;
    }

    public String toPrettyJson() {
        return VsJson.formatPretty(root);
    }

    public void replaceFromJson(String jsonText) {
        JsonObject parsed = VsJson.parseObject(jsonText);
        if (parsed == null) {
            throw new IllegalArgumentException("WorldProperty JSON must be an object");
        }
        this.root = parsed;
    }

    private void ensureBasicStructure(String defaultCode) {
        if (findKeyIgnoreCase(root, "code") == null) {
            root.addProperty("code", defaultCode);
        }
        getOrCreateVariantsArray();
    }

    // ===== Root Code =====

    public String getCode() {
        String key = findKeyIgnoreCase(root, "code");
        return key != null ? VsJson.getString(root, key, "") : "";
    }

    public void setCode(String code) {
        String existingKey = findKeyIgnoreCase(root, "code");
        String targetKey = existingKey != null ? existingKey : "code";
        VsJson.setOrRemoveString(root, targetKey, code);
    }

    // ===== Variants Array =====

    public JsonArray getVariantsArray() {
        String key = findKeyIgnoreCase(root, "variants");
        return key != null ? VsJson.getArray(root, key) : null;
    }

    public JsonArray getOrCreateVariantsArray() {
        String existingKey = findKeyIgnoreCase(root, "variants");
        if (existingKey != null) {
            JsonElement el = root.get(existingKey);
            if (el != null && el.isJsonArray()) {
                return el.getAsJsonArray();
            }
            JsonArray created = new JsonArray();
            root.add(existingKey, created);
            return created;
        }
        JsonArray created = new JsonArray();
        root.add("variants", created);
        return created;
    }

    public int getVariantCount() {
        JsonArray arr = getVariantsArray();
        if (arr == null) {
            return 0;
        }
        int count = 0;
        for (JsonElement el : arr) {
            if (el != null && el.isJsonObject()) {
                count++;
            }
        }
        return count;
    }

    public JsonObject getVariantObject(int index) {
        JsonArray arr = getVariantsArray();
        if (arr == null || index < 0) {
            return null;
        }
        int objIdx = 0;
        for (JsonElement el : arr) {
            if (el != null && el.isJsonObject()) {
                if (objIdx == index) {
                    return el.getAsJsonObject();
                }
                objIdx++;
            }
        }
        return null;
    }

    public List<VariantEntry> getVariants() {
        List<VariantEntry> list = new ArrayList<>();
        int count = getVariantCount();
        for (int i = 0; i < count; i++) {
            list.add(new VariantEntry(getVariantCode(i), getVariantExtraProperties(i)));
        }
        return list;
    }

    public List<String> getVariantCodes() {
        List<String> codes = new ArrayList<>();
        int count = getVariantCount();
        for (int i = 0; i < count; i++) {
            codes.add(getVariantCode(i));
        }
        return codes;
    }

    public String getVariantCode(int index) {
        JsonObject obj = getVariantObject(index);
        if (obj == null) {
            return "";
        }
        String key = findKeyIgnoreCase(obj, "code");
        return key != null ? VsJson.getString(obj, key, "") : "";
    }

    public void setVariantCode(int index, String code) {
        JsonObject obj = getVariantObject(index);
        if (obj == null) {
            return;
        }
        String existingKey = findKeyIgnoreCase(obj, "code");
        String targetKey = existingKey != null ? existingKey : "code";
        if (code == null) {
            obj.addProperty(targetKey, "");
        } else {
            obj.addProperty(targetKey, code.trim());
        }
    }

    public Map<String, JsonElement> getVariantExtraProperties(int index) {
        Map<String, JsonElement> extras = new LinkedHashMap<>();
        JsonObject obj = getVariantObject(index);
        if (obj == null) {
            return extras;
        }
        for (Map.Entry<String, JsonElement> entry : obj.entrySet()) {
            if (!"code".equalsIgnoreCase(entry.getKey())) {
                extras.put(entry.getKey(), entry.getValue().deepCopy());
            }
        }
        return extras;
    }

    public JsonElement getVariantProperty(int index, String key) {
        JsonObject obj = getVariantObject(index);
        if (obj == null || key == null || key.isBlank()) {
            return null;
        }
        String actualKey = findKeyIgnoreCase(obj, key.trim());
        return actualKey != null ? obj.get(actualKey) : null;
    }

    public String getVariantStringProperty(int index, String key, String fallback) {
        JsonElement el = getVariantProperty(index, key);
        if (el == null || !el.isJsonPrimitive()) {
            return fallback;
        }
        return el.getAsString();
    }

    public Double getVariantDoubleProperty(int index, String key, Double fallback) {
        JsonElement el = getVariantProperty(index, key);
        if (el == null || !el.isJsonPrimitive()) {
            return fallback;
        }
        try {
            return el.getAsDouble();
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    public Boolean getVariantBooleanProperty(int index, String key, Boolean fallback) {
        JsonElement el = getVariantProperty(index, key);
        if (el == null || !el.isJsonPrimitive()) {
            return fallback;
        }
        JsonPrimitive prim = el.getAsJsonPrimitive();
        if (prim.isBoolean()) {
            return prim.getAsBoolean();
        }
        String s = prim.getAsString().trim().toLowerCase();
        if ("true".equals(s)) return true;
        if ("false".equals(s)) return false;
        return fallback;
    }

    public void setVariantProperty(int index, String key, JsonElement value) {
        JsonObject obj = getVariantObject(index);
        if (obj == null || key == null || key.isBlank()) {
            return;
        }
        String cleanKey = key.trim();
        String existingKey = findKeyIgnoreCase(obj, cleanKey);
        String targetKey = existingKey != null ? existingKey : cleanKey;
        if (value == null || value.isJsonNull()) {
            obj.remove(targetKey);
        } else {
            obj.add(targetKey, value.deepCopy());
        }
    }

    /**
     * Parses a user-entered string into an appropriate JSON element (boolean, number, JSON object/array, or string)
     * and sets it on the variant. Blank value removes the property.
     */
    public void setVariantPropertyFromString(int index, String key, String rawValue) {
        if (rawValue == null || rawValue.isBlank()) {
            removeVariantProperty(index, key);
            return;
        }
        setVariantProperty(index, key, parseSmartJsonValue(rawValue));
    }

    public boolean removeVariantProperty(int index, String key) {
        JsonObject obj = getVariantObject(index);
        if (obj == null || key == null || key.isBlank()) {
            return false;
        }
        String actualKey = findKeyIgnoreCase(obj, key.trim());
        if (actualKey == null || "code".equalsIgnoreCase(actualKey)) {
            return false;
        }
        return obj.remove(actualKey) != null;
    }

    public String getVariantExtraPropertiesJson(int index) {
        JsonObject extraObj = new JsonObject();
        for (Map.Entry<String, JsonElement> entry : getVariantExtraProperties(index).entrySet()) {
            extraObj.add(entry.getKey(), entry.getValue());
        }
        return VsJson.formatPretty(extraObj);
    }

    /**
     * Replaces all non-{@code code} properties of variant {@code index} with the entries from {@code jsonText},
     * preserving the variant's existing {@code code} (and its key casing).
     */
    public void replaceVariantExtraPropertiesJson(int index, String jsonText) {
        JsonObject target = getVariantObject(index);
        if (target == null) {
            return;
        }
        JsonObject parsed = (jsonText == null || jsonText.isBlank()) ? new JsonObject() : VsJson.parseObject(jsonText);

        List<String> toRemove = new ArrayList<>();
        for (String k : target.keySet()) {
            if (!"code".equalsIgnoreCase(k)) {
                toRemove.add(k);
            }
        }
        for (String k : toRemove) {
            target.remove(k);
        }
        for (Map.Entry<String, JsonElement> entry : parsed.entrySet()) {
            if (!"code".equalsIgnoreCase(entry.getKey())) {
                target.add(entry.getKey(), entry.getValue().deepCopy());
            }
        }
    }

    public String getVariantExtraSummary(int index) {
        Map<String, JsonElement> extras = getVariantExtraProperties(index);
        if (extras.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        int shown = 0;
        for (Map.Entry<String, JsonElement> entry : extras.entrySet()) {
            if (shown > 0) sb.append(", ");
            if (shown >= 5) {
                sb.append("+").append(extras.size() - shown);
                break;
            }
            sb.append(entry.getKey()).append("=");
            JsonElement val = entry.getValue();
            if (val.isJsonPrimitive()) {
                sb.append(val.getAsString());
            } else {
                sb.append(val.toString());
            }
            shown++;
        }
        return sb.toString();
    }

    public List<String> getAllExtraPropertyKeys() {
        Set<String> keys = new LinkedHashSet<>();
        int count = getVariantCount();
        for (int i = 0; i < count; i++) {
            keys.addAll(getVariantExtraProperties(i).keySet());
        }
        return new ArrayList<>(keys);
    }

    public int addVariant(String code) {
        return addVariant(code, null);
    }

    public int addVariant(String code, Map<String, JsonElement> extraProps) {
        JsonArray arr = getOrCreateVariantsArray();
        JsonObject variant = new JsonObject();
        // Match existing casing if previous variants use "Code"
        String codeKey = detectVariantCodeKey();
        variant.addProperty(codeKey, code == null ? "" : code.trim());
        if (extraProps != null) {
            for (Map.Entry<String, JsonElement> entry : extraProps.entrySet()) {
                if (entry.getKey() != null && !"code".equalsIgnoreCase(entry.getKey()) && entry.getValue() != null) {
                    variant.add(entry.getKey(), entry.getValue().deepCopy());
                }
            }
        }
        arr.add(variant);
        return getVariantCount() - 1;
    }

    public int duplicateVariant(int index) {
        JsonObject source = getVariantObject(index);
        if (source == null) {
            return -1;
        }
        JsonObject copy = source.deepCopy();
        String codeKey = findKeyIgnoreCase(copy, "code");
        String targetKey = codeKey != null ? codeKey : "code";
        String baseCode = VsJson.getString(copy, targetKey, "variant");
        copy.addProperty(targetKey, baseCode + "-copy");

        JsonArray arr = getOrCreateVariantsArray();
        arr.add(copy);
        return getVariantCount() - 1;
    }

    public boolean removeVariant(int index) {
        JsonArray arr = getVariantsArray();
        if (arr == null || index < 0) {
            return false;
        }
        int rawIndex = toRawVariantIndex(arr, index);
        if (rawIndex < 0) {
            return false;
        }
        arr.remove(rawIndex);
        return true;
    }

    public boolean moveVariant(int fromIndex, int toIndex) {
        JsonArray arr = getVariantsArray();
        if (arr == null || fromIndex == toIndex) {
            return false;
        }
        int count = getVariantCount();
        if (fromIndex < 0 || fromIndex >= count || toIndex < 0 || toIndex >= count) {
            return false;
        }
        int rawFrom = toRawVariantIndex(arr, fromIndex);
        int rawTo = toRawVariantIndex(arr, toIndex);
        if (rawFrom < 0 || rawTo < 0) {
            return false;
        }
        List<JsonElement> elements = new ArrayList<>(arr.size());
        for (JsonElement el : arr) {
            elements.add(el);
        }
        JsonElement moved = elements.remove(rawFrom);
        elements.add(rawTo, moved);

        while (!arr.isEmpty()) {
            arr.remove(arr.size() - 1);
        }
        for (JsonElement el : elements) {
            arr.add(el);
        }
        return true;
    }

    private int toRawVariantIndex(JsonArray arr, int objectIndex) {
        int objIdx = 0;
        for (int i = 0; i < arr.size(); i++) {
            JsonElement el = arr.get(i);
            if (el != null && el.isJsonObject()) {
                if (objIdx == objectIndex) {
                    return i;
                }
                objIdx++;
            }
        }
        return -1;
    }

    private String detectVariantCodeKey() {
        JsonObject first = getVariantObject(0);
        if (first != null) {
            String key = findKeyIgnoreCase(first, "code");
            if (key != null) {
                return key;
            }
        }
        return "code";
    }

    private static String findKeyIgnoreCase(JsonObject obj, String targetKey) {
        if (obj == null || targetKey == null) {
            return null;
        }
        if (obj.has(targetKey)) {
            return targetKey;
        }
        for (String k : obj.keySet()) {
            if (k.equalsIgnoreCase(targetKey)) {
                return k;
            }
        }
        return null;
    }

    public static JsonElement parseSmartJsonValue(String rawValue) {
        String trimmed = rawValue.trim();
        if ("true".equalsIgnoreCase(trimmed)) {
            return new JsonPrimitive(true);
        }
        if ("false".equalsIgnoreCase(trimmed)) {
            return new JsonPrimitive(false);
        }
        if ((trimmed.startsWith("{") && trimmed.endsWith("}"))
                || (trimmed.startsWith("[") && trimmed.endsWith("]"))) {
            try {
                return VsJson.parse(trimmed);
            } catch (Exception ignored) {
                return new JsonPrimitive(trimmed);
            }
        }
        if (trimmed.startsWith("\"") && trimmed.endsWith("\"") && trimmed.length() >= 2) {
            try {
                JsonElement el = VsJson.parse(trimmed);
                if (el != null && el.isJsonPrimitive()) {
                    return el;
                }
            } catch (Exception ignored) {
            }
        }
        try {
            if (trimmed.matches("-?\\d+")) {
                long l = Long.parseLong(trimmed);
                return new JsonPrimitive(l);
            }
            if (trimmed.matches("-?\\d+\\.\\d+")) {
                double d = Double.parseDouble(trimmed);
                if (Double.isFinite(d)) {
                    return new JsonPrimitive(d);
                }
            }
        } catch (NumberFormatException ignored) {
        }
        return new JsonPrimitive(trimmed);
    }

    // ===== Presets (based on real Vintage Story worldproperties/*.json) =====

    public static WorldPropertyDocument createWoodPreset() {
        WorldPropertyDocument doc = createEmpty("wood");
        addPresetVariant(doc, "birch", Map.of("treeType", new JsonPrimitive("Decidious")));
        addPresetVariant(doc, "oak", Map.of("treeType", new JsonPrimitive("Decidious")));
        addPresetVariant(doc, "maple", Map.of("treeType", new JsonPrimitive("Decidious")));
        addPresetVariant(doc, "pine", Map.of("treeType", new JsonPrimitive("Conifer")));
        addPresetVariant(doc, "acacia", Map.of("treeType", new JsonPrimitive("Acacia")));
        addPresetVariant(doc, "kapok", Map.of("treeType", new JsonPrimitive("Tropical")));
        return doc;
    }

    public static WorldPropertyDocument createMetalPreset() {
        WorldPropertyDocument doc = createEmpty("metal");
        Map<String, JsonElement> copper = new LinkedHashMap<>();
        copper.put("meltPoint", new JsonPrimitive(1084.62));
        copper.put("boilPoint", new JsonPrimitive(2562));
        copper.put("density", new JsonPrimitive(8960));
        copper.put("specificHeatCapacity", new JsonPrimitive(0.39));
        copper.put("elemental", new JsonPrimitive(true));
        copper.put("tier", new JsonPrimitive(1));
        doc.addVariant("copper", copper);

        Map<String, JsonElement> tinbronze = new LinkedHashMap<>();
        tinbronze.put("meltPoint", new JsonPrimitive(950));
        tinbronze.put("boilPoint", new JsonPrimitive(2300));
        tinbronze.put("density", new JsonPrimitive(7600));
        tinbronze.put("specificHeatCapacity", new JsonPrimitive(0.435));
        tinbronze.put("elemental", new JsonPrimitive(false));
        tinbronze.put("tier", new JsonPrimitive(2));
        doc.addVariant("tinbronze", tinbronze);

        Map<String, JsonElement> iron = new LinkedHashMap<>();
        iron.put("meltPoint", new JsonPrimitive(1538.0));
        iron.put("boilPoint", new JsonPrimitive(2862.0));
        iron.put("density", new JsonPrimitive(7870));
        iron.put("specificHeatCapacity", new JsonPrimitive(0.45));
        iron.put("elemental", new JsonPrimitive(true));
        iron.put("tier", new JsonPrimitive(3));
        doc.addVariant("iron", iron);
        return doc;
    }

    public static WorldPropertyDocument createRockPreset() {
        WorldPropertyDocument doc = createEmpty("rock");
        Map<String, JsonElement> granite = new LinkedHashMap<>();
        granite.put("Weight", new JsonPrimitive("80"));
        granite.put("SoilpH", new JsonPrimitive("7.3"));
        granite.put("WeatheringFactor", new JsonPrimitive("0.7"));
        granite.put("RockGroup", new JsonPrimitive("igneous_intrusive"));
        doc.addVariant("granite", granite);

        Map<String, JsonElement> limestone = new LinkedHashMap<>();
        limestone.put("Weight", new JsonPrimitive("40"));
        limestone.put("SoilpH", new JsonPrimitive("7.5"));
        limestone.put("WeatheringFactor", new JsonPrimitive("0.7"));
        limestone.put("RockGroup", new JsonPrimitive("sedimentary"));
        doc.addVariant("limestone", limestone);

        Map<String, JsonElement> basalt = new LinkedHashMap<>();
        basalt.put("Weight", new JsonPrimitive("80"));
        basalt.put("SoilpH", new JsonPrimitive("6.5"));
        basalt.put("WeatheringFactor", new JsonPrimitive("0.7"));
        basalt.put("RockGroup", new JsonPrimitive("igneous_extrusive"));
        doc.addVariant("basalt", basalt);
        return doc;
    }

    public static WorldPropertyDocument createSimpleListPreset(String code) {
        String cleanCode = (code == null || code.isBlank()) ? "customlist" : code.trim();
        WorldPropertyDocument doc = createEmpty(cleanCode);
        doc.addVariant("variant1");
        doc.addVariant("variant2");
        doc.addVariant("variant3");
        return doc;
    }

    private static void addPresetVariant(WorldPropertyDocument doc, String code, Map<String, JsonElement> props) {
        doc.addVariant(code, new LinkedHashMap<>(props));
    }
}
