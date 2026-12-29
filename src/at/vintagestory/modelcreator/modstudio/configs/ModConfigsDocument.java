package at.vintagestory.modelcreator.modstudio.configs;

import at.vintagestory.modelcreator.modstudio.json.VsJson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Lossless Vintage Story JSON document covering all game config files under assets/<modid>/config/*.json
 * (other than characterclasses.json and traits.json handled by CharacterClassTraitDocument).
 *
 * Strictly enforces and preserves the exact vanilla JSON root type (Array vs Object) for each ConfigType
 * while retaining unknown fields across round-trip edits.
 */
public class ModConfigsDocument {

    public enum ConfigType {
        CREATIVE_TABS("creativetabs.json", false),
        PRELOADED_TAGS("preloaded-tags.json", false),
        REMAPS("remaps.json", false),
        REMAP_ENTITIES("remapentities.json", true),
        MOB_EXTRA_SPAWNS("mobextraspawns.json", false),
        FARMING("farming.json", false),
        PIE_TOP_CRUST_TYPES("pietopcrusttypes.json", true),
        GENERAL("general.json", false),
        SERAPH_SKINNABLE_PARTS("seraphskinnableparts.json", true),
        ACCESSORIES("traderaccessories-female.json", false);

        private final String defaultFileName;
        private final boolean arrayRoot;

        ConfigType(String defaultFileName, boolean arrayRoot) {
            this.defaultFileName = defaultFileName;
            this.arrayRoot = arrayRoot;
        }

        public String getDefaultFileName() {
            return defaultFileName;
        }

        public boolean isArrayRoot() {
            return arrayRoot;
        }

        public boolean isObjectRoot() {
            return !arrayRoot;
        }
    }

    // ===== Typed Models =====

    public record CreativeTabConfig(String code, double listOrder, Integer paddingTop) {
        public CreativeTabConfig(String code, double listOrder) {
            this(code, listOrder, null);
        }
    }

    public record SpawnPattern(String name, double weight, Map<String, Double> groupWeights) {
    }

    public record RareSpawnVariant(String code, String groupCode, double chancePerStorm) {
    }

    public record WeedBlockCode(String code, double chance) {
    }

    public record PieTopCrustType(String code, String shapeElement) {
    }

    public record StartStack(String type, String code, int quantity) {
    }

    public record SkinnablePartVariant(String category, String code, String texture) {
        public SkinnablePartVariant(String category, String code) {
            this(category, code, null);
        }
    }

    public record SkinnablePart(
            String code,
            String type,
            String shapeTemplateBase,
            List<SkinnablePartVariant> variants
    ) {
    }

    public record AccessoryVariant(
            String key,
            String base,
            Double weight,
            Map<String, String> overrideTextures,
            List<String> disableElements
    ) {
    }

    public record AccessorySlot(String code, List<String> variants) {
    }

    private static final double[] DEFAULT_SUN_LIGHT_LEVELS = {
            0.03, 0.176, 0.206, 0.236, 0.266, 0.296, 0.326, 0.356,
            0.386, 0.416, 0.446, 0.476, 0.506, 0.536, 0.566, 0.596,
            0.626, 0.656, 0.686, 0.716, 0.746, 0.776, 0.806, 0.836,
            0.866, 0.896, 0.926, 0.956, 0.986, 1.0, 1.0, 1.0
    };

    private static final double[] DEFAULT_BLOCK_LIGHT_LEVELS = {
            0.04, 0.149, 0.184, 0.219, 0.254, 0.289, 0.324, 0.359,
            0.394, 0.429, 0.464, 0.499, 0.534, 0.569, 0.604, 0.639,
            0.674, 0.709, 0.744, 0.779, 0.814, 0.849, 0.884, 0.919,
            0.954, 0.989, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0
    };

    private final ConfigType type;
    private JsonElement rootElement;
    private Path filePath;

    private ModConfigsDocument(ConfigType type, JsonElement rootElement, Path filePath) {
        this.type = type != null ? type : ConfigType.GENERAL;
        this.filePath = filePath;
        validateRootForType(this.type, rootElement);
        this.rootElement = rootElement;
    }

    // ===== Type Detection =====

    public static ConfigType detectType(Path path) {
        if (path == null) {
            return ConfigType.GENERAL;
        }
        String name = path.getFileName() != null
                ? path.getFileName().toString().toLowerCase(Locale.ROOT)
                : "";
        switch (name) {
            case "creativetabs.json" -> {
                return ConfigType.CREATIVE_TABS;
            }
            case "preloaded-tags.json" -> {
                return ConfigType.PRELOADED_TAGS;
            }
            case "remaps.json" -> {
                return ConfigType.REMAPS;
            }
            case "remapentities.json" -> {
                return ConfigType.REMAP_ENTITIES;
            }
            case "mobextraspawns.json" -> {
                return ConfigType.MOB_EXTRA_SPAWNS;
            }
            case "farming.json" -> {
                return ConfigType.FARMING;
            }
            case "pietopcrusttypes.json" -> {
                return ConfigType.PIE_TOP_CRUST_TYPES;
            }
            case "general.json" -> {
                return ConfigType.GENERAL;
            }
            case "seraphskinnableparts.json" -> {
                return ConfigType.SERAPH_SKINNABLE_PARTS;
            }
            default -> {
                if (name.startsWith("traderaccessories") || name.startsWith("villageraccessories")) {
                    return ConfigType.ACCESSORIES;
                }
            }
        }
        // Fallback: inspect JSON structure if the file exists on disk
        if (Files.isRegularFile(path)) {
            try {
                JsonElement el = VsJson.read(path);
                return detectTypeFromJson(el);
            } catch (Exception ignored) {
            }
        }
        return ConfigType.GENERAL;
    }

    private static ConfigType detectTypeFromJson(JsonElement el) {
        if (el == null || el.isJsonNull()) {
            return ConfigType.GENERAL;
        }
        if (el.isJsonArray()) {
            JsonArray arr = el.getAsJsonArray();
            for (JsonElement item : arr) {
                if (item == null || item.isJsonNull()) continue;
                if (item.isJsonPrimitive()) {
                    return ConfigType.REMAP_ENTITIES;
                }
                if (item.isJsonObject()) {
                    JsonObject obj = item.getAsJsonObject();
                    if (obj.has("shapeElement")) {
                        return ConfigType.PIE_TOP_CRUST_TYPES;
                    }
                    if (obj.has("variants") || obj.has("shapeTemplate")) {
                        return ConfigType.SERAPH_SKINNABLE_PARTS;
                    }
                }
            }
            return ConfigType.REMAP_ENTITIES;
        }
        if (el.isJsonObject()) {
            JsonObject obj = el.getAsJsonObject();
            if (obj.has("tabConfigs")) return ConfigType.CREATIVE_TABS;
            if (obj.has("temporalStormSpawns") || obj.has("devastationAreaSpawns")) return ConfigType.MOB_EXTRA_SPAWNS;
            if (obj.has("weedBlockCodes") || obj.has("delayGrowthBelowSunLight")) return ConfigType.FARMING;
            if (obj.has("byslot") && obj.has("variants")) return ConfigType.ACCESSORIES;
            if (obj.has("entities") || obj.has("collectibles")) return ConfigType.PRELOADED_TAGS;
            if (obj.has("startStacks") || obj.has("sunLightLevels") || obj.has("baseMoveSpeed")) return ConfigType.GENERAL;
            // Check if looks like remaps (all values are arrays of /bir or /iir strings)
            boolean hasRemapArray = false;
            for (Map.Entry<String, JsonElement> e : obj.entrySet()) {
                if (e.getValue().isJsonArray()) {
                    JsonArray arr = e.getValue().getAsJsonArray();
                    if (!arr.isEmpty() && arr.get(0).isJsonPrimitive()) {
                        String s = arr.get(0).getAsString();
                        if (s.startsWith("/bir") || s.startsWith("/iir")) {
                            hasRemapArray = true;
                            break;
                        }
                    }
                }
            }
            if (hasRemapArray) return ConfigType.REMAPS;
        }
        return ConfigType.GENERAL;
    }

    // ===== Default Factories =====

    public static ModConfigsDocument createDefault(ConfigType type) {
        ConfigType t = type != null ? type : ConfigType.GENERAL;
        ModConfigsDocument doc = new ModConfigsDocument(
                t,
                t.isArrayRoot() ? new JsonArray() : new JsonObject(),
                null
        );
        switch (t) {
            case CREATIVE_TABS -> doc.setCreativeTabs(List.of(
                    new CreativeTabConfig("mymod-items", 0.55, 15),
                    new CreativeTabConfig("mymod-blocks", 0.56, null)
            ));
            case PRELOADED_TAGS -> {
                doc.setPreloadedEntityTags(List.of("state-swimming", "state-alive"));
                doc.setPreloadedCollectibleTags(List.of("weapon", "weapon-melee", "flux"));
            }
            case REMAPS -> {
                Map<String, List<String>> groups = new LinkedHashMap<>();
                groups.put("mymod:v1.0", List.of(
                        "/bir remapq mymod:oldblock mymod:newblock force",
                        "/iir remapq mymod:olditem mymod:newitem force"
                ));
                doc.setRemapGroups(groups);
            }
            case REMAP_ENTITIES -> doc.setRemapEntities(List.of(
                    "/eir remapq mymod:new-creature mymod:old-creature"
            ));
            case MOB_EXTRA_SPAWNS -> {
                doc.setStormQuantityMul(1.0);
                Map<String, List<String>> vGroups = new LinkedHashMap<>();
                vGroups.put("drifter", List.of("drifter-normal", "drifter-deep", "drifter-tainted", "drifter-corrupt", "drifter-nightmare"));
                vGroups.put("shiver", List.of("shiver-surface", "shiver-deep", "shiver-tainted", "shiver-corrupt", "shiver-nightmare"));
                vGroups.put("bowtorn", List.of("bowtorn-surface", "bowtorn-deep", "bowtorn-tainted", "bowtorn-corrupt", "bowtorn-nightmare"));
                doc.setStormVariantGroups(vGroups);

                Map<String, Double> qMuls = new LinkedHashMap<>();
                qMuls.put("drifter", 1.0);
                qMuls.put("shiver", 0.75);
                qMuls.put("bowtorn", 0.75);
                doc.setStormVariantQuantityMuls(qMuls);

                Map<String, Double> defaultWeights = new LinkedHashMap<>();
                defaultWeights.put("drifter", 0.5);
                defaultWeights.put("shiver", 0.25);
                defaultWeights.put("bowtorn", 0.25);
                doc.setStormSpawnPatterns(List.of(
                        new SpawnPattern("default", 5.0, defaultWeights)
                ));
                doc.setRareSpawnVariants(List.of(
                        new RareSpawnVariant("drifter-double-headed", "boss", 1.0)
                ));

                Map<String, Double> devQty = new LinkedHashMap<>();
                devQty.put("drifter", 1.0);
                devQty.put("shiver", 2.0);
                doc.setDevastationQuantities(devQty);

                Map<String, List<String>> devGroups = new LinkedHashMap<>();
                devGroups.put("drifter", List.of("drifter-tainted", "drifter-corrupt"));
                devGroups.put("shiver", List.of("shiver-tainted", "shiver-corrupt"));
                doc.setDevastationVariantGroups(devGroups);
            }
            case FARMING -> {
                doc.setDelayGrowthBelowSunLight(19);
                doc.setLossPerLevel(0.1);
                doc.setDelayGrowthBelowTemperature(10.0);
                doc.setLossPerDegree(0.1);
                doc.setWeedBlockCodes(List.of(
                        new WeedBlockCode("tallgrass-veryshort-free", 1.0),
                        new WeedBlockCode("flower-horsetail-free", 0.2)
                ));
            }
            case PIE_TOP_CRUST_TYPES -> doc.setPieTopCrustTypes(List.of(
                    new PieTopCrustType("full", "origin/base/top crust full/*"),
                    new PieTopCrustType("square", "origin/base/top crust square/*"),
                    new PieTopCrustType("diagonal", "origin/base/top crust diagonal/*"),
                    new PieTopCrustType("slit", "origin/base/top crust slit/*")
            ));
            case GENERAL -> {
                doc.setStartStacks(List.of());
                doc.setPerishSpeedModifier(1.0);
                doc.setCreatureDamageModifier(1.0);
                doc.setToolDurabilityModifier(1.0);
                doc.setToolMiningSpeedModifier(1.0);
                doc.setHungerSpeedModifier(1.0);
                doc.setBaseMoveSpeed(1.5);
                doc.setSunLightLevels(toDoubleList(DEFAULT_SUN_LIGHT_LEVELS));
                doc.setBlockLightLevels(toDoubleList(DEFAULT_BLOCK_LIGHT_LEVELS));
                doc.setSunBrightness(22);
            }
            case SERAPH_SKINNABLE_PARTS -> doc.setSkinnableParts(List.of(
                    new SkinnablePart(
                            "baseskin",
                            "texture",
                            null,
                            List.of(new SkinnablePartVariant("custom", "variant1", "entity/humanoid/seraphskinparts/body/variant1"))
                    ),
                    new SkinnablePart(
                            "hairbase",
                            "shape",
                            "entity/humanoid/seraphskinparts/hair-base/{code}",
                            List.of(new SkinnablePartVariant("custom", "customhair", null))
                    )
            ));
            case ACCESSORIES -> {
                doc.setAccessoryVariants(List.of(
                        new AccessoryVariant("nothing-w10", null, 10.0, Map.of(), List.of()),
                        new AccessoryVariant(
                                "head-customhat",
                                "entity/humanoid/traderaccessories/head/beret",
                                1.0,
                                Map.of("head-material", "entity/humanoid/traderaccessories/head/customhat"),
                                List.of("hair-base-Hair-Upper")
                        )
                ));
                doc.setAccessorySlots(List.of(
                        new AccessorySlot("head", List.of("nothing-w10", "head-customhat"))
                ));
            }
        }
        return doc;
    }

    // ===== Load / Save =====

    public static ModConfigsDocument load(Path path) throws IOException {
        return load(path, detectType(path));
    }

    public static ModConfigsDocument load(Path path, ConfigType type) throws IOException {
        ConfigType resolvedType = type != null ? type : detectType(path);
        JsonElement el = VsJson.read(path);
        if (el == null || el.isJsonNull()) {
            el = resolvedType.isArrayRoot() ? new JsonArray() : new JsonObject();
        }
        if (resolvedType.isArrayRoot() && !el.isJsonArray()) {
            throw new IOException("Expected JSON array at root for " + resolvedType + " in " + path);
        }
        if (resolvedType.isObjectRoot() && !el.isJsonObject()) {
            throw new IOException("Expected JSON object at root for " + resolvedType + " in " + path);
        }
        return new ModConfigsDocument(resolvedType, el, path);
    }

    public void save(Path target) throws IOException {
        VsJson.write(target, rootElement);
        this.filePath = target;
    }

    // ===== Core Accessors =====

    public ConfigType getType() {
        return type;
    }

    public Path getFilePath() {
        return filePath;
    }

    public void setFilePath(Path filePath) {
        this.filePath = filePath;
    }

    public JsonElement getRootElement() {
        return rootElement;
    }

    public JsonObject getRootObject() {
        if (!rootElement.isJsonObject()) {
            throw new IllegalStateException(type + " has an array root, not an object root");
        }
        return rootElement.getAsJsonObject();
    }

    public JsonArray getRootArray() {
        if (!rootElement.isJsonArray()) {
            throw new IllegalStateException(type + " has an object root, not an array root");
        }
        return rootElement.getAsJsonArray();
    }

    public String toPrettyJson() {
        return VsJson.formatPretty(rootElement);
    }

    public void replaceFromJson(String jsonText) {
        if (jsonText == null || jsonText.isBlank()) {
            throw new IllegalArgumentException("JSON cannot be empty");
        }
        JsonElement parsed = VsJson.parse(jsonText);
        validateRootForType(type, parsed);
        this.rootElement = parsed;
    }

    private static void validateRootForType(ConfigType type, JsonElement el) {
        if (el == null || el.isJsonNull()) {
            throw new IllegalArgumentException("JSON root cannot be null for " + type);
        }
        if (type.isArrayRoot() && !el.isJsonArray()) {
            throw new IllegalArgumentException(type.getDefaultFileName() + " requires a JSON array at root");
        }
        if (type.isObjectRoot() && !el.isJsonObject()) {
            throw new IllegalArgumentException(type.getDefaultFileName() + " requires a JSON object at root");
        }
    }

    // =========================================================================
    // 1. CREATIVE_TABS (creativetabs.json — Object)
    // =========================================================================

    public List<CreativeTabConfig> getCreativeTabs() {
        List<CreativeTabConfig> out = new ArrayList<>();
        if (!rootElement.isJsonObject()) return out;
        JsonArray arr = VsJson.getArray(rootElement.getAsJsonObject(), "tabConfigs");
        if (arr == null) return out;
        for (JsonElement el : arr) {
            if (el != null && el.isJsonObject()) {
                JsonObject obj = el.getAsJsonObject();
                String code = VsJson.getString(obj, "code", "");
                double listOrder = VsJson.getDouble(obj, "listOrder", 0.0);
                Integer paddingTop = VsJson.getInt(obj, "paddingTop");
                out.add(new CreativeTabConfig(code, listOrder, paddingTop));
            }
        }
        return out;
    }

    public void setCreativeTabs(List<CreativeTabConfig> tabs) {
        JsonObject root = getRootObject();
        List<JsonObject> oldObjects = extractObjects(VsJson.getArray(root, "tabConfigs"));
        boolean[] used = new boolean[oldObjects.size()];

        JsonArray arr = new JsonArray();
        if (tabs != null) {
            for (int i = 0; i < tabs.size(); i++) {
                CreativeTabConfig tab = tabs.get(i);
                if (tab == null) continue;
                String code = safeTrim(tab.code());
                if (code.isEmpty()) continue;

                JsonObject target = matchByStringFieldOrIndex(oldObjects, used, "code", code, i);
                target.addProperty("code", code);
                target.add("listOrder", cleanNumber(tab.listOrder(), target.get("listOrder")));
                if (tab.paddingTop() != null) {
                    target.addProperty("paddingTop", tab.paddingTop());
                } else {
                    target.remove("paddingTop");
                }
                arr.add(target);
            }
        }
        root.add("tabConfigs", arr);
    }

    // =========================================================================
    // 2. PRELOADED_TAGS (preloaded-tags.json — Object)
    // =========================================================================

    public List<String> getPreloadedEntityTags() {
        return getPreloadedTagGroup("entities");
    }

    public void setPreloadedEntityTags(List<String> tags) {
        setPreloadedTagGroup("entities", tags);
    }

    public List<String> getPreloadedCollectibleTags() {
        return getPreloadedTagGroup("collectibles");
    }

    public void setPreloadedCollectibleTags(List<String> tags) {
        setPreloadedTagGroup("collectibles", tags);
    }

    public List<String> getPreloadedTagGroup(String groupName) {
        if (!rootElement.isJsonObject() || groupName == null || groupName.isBlank()) {
            return new ArrayList<>();
        }
        return VsJson.getStringList(rootElement.getAsJsonObject(), groupName.trim());
    }

    public Map<String, List<String>> getAllPreloadedTagGroups() {
        Map<String, List<String>> out = new LinkedHashMap<>();
        if (!rootElement.isJsonObject()) return out;
        for (Map.Entry<String, JsonElement> e : rootElement.getAsJsonObject().entrySet()) {
            if (e.getValue() != null && e.getValue().isJsonArray()) {
                List<String> list = new ArrayList<>();
                for (JsonElement item : e.getValue().getAsJsonArray()) {
                    if (item != null && item.isJsonPrimitive()) {
                        list.add(item.getAsString());
                    }
                }
                out.put(e.getKey(), list);
            }
        }
        return out;
    }

    public void setPreloadedTagGroup(String groupName, List<String> tags) {
        String key = safeTrim(groupName);
        if (key.isEmpty()) return;
        JsonObject root = getRootObject();
        JsonArray arr = new JsonArray();
        if (tags != null) {
            for (String t : tags) {
                String clean = safeTrim(t);
                if (!clean.isEmpty()) {
                    arr.add(clean);
                }
            }
        }
        root.add(key, arr);
    }

    public void removePreloadedTagGroup(String groupName) {
        if (groupName == null || groupName.isBlank()) return;
        getRootObject().remove(groupName.trim());
    }

    // =========================================================================
    // 3. REMAPS (remaps.json — Object: groupKey -> List<String>)
    // =========================================================================

    public Map<String, List<String>> getRemapGroups() {
        Map<String, List<String>> out = new LinkedHashMap<>();
        if (!rootElement.isJsonObject()) return out;
        for (Map.Entry<String, JsonElement> e : rootElement.getAsJsonObject().entrySet()) {
            if (e.getValue() != null && e.getValue().isJsonArray()) {
                List<String> cmds = new ArrayList<>();
                for (JsonElement item : e.getValue().getAsJsonArray()) {
                    if (item != null && item.isJsonPrimitive()) {
                        cmds.add(item.getAsString());
                    }
                }
                out.put(e.getKey(), cmds);
            }
        }
        return out;
    }

    public void setRemapGroups(Map<String, List<String>> groups) {
        JsonObject root = getRootObject();
        // Preserve any non-array unknown fields on root
        Map<String, JsonElement> preservedNonArrays = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> e : root.entrySet()) {
            if (e.getValue() != null && !e.getValue().isJsonArray()) {
                preservedNonArrays.put(e.getKey(), e.getValue().deepCopy());
            }
        }
        for (String key : new ArrayList<>(root.keySet())) {
            root.remove(key);
        }
        if (groups != null) {
            for (Map.Entry<String, List<String>> e : groups.entrySet()) {
                String k = safeTrim(e.getKey());
                if (k.isEmpty()) continue;
                JsonArray arr = new JsonArray();
                if (e.getValue() != null) {
                    for (String cmd : e.getValue()) {
                        String clean = safeTrim(cmd);
                        if (!clean.isEmpty()) {
                            arr.add(clean);
                        }
                    }
                }
                root.add(k, arr);
            }
        }
        for (Map.Entry<String, JsonElement> e : preservedNonArrays.entrySet()) {
            if (!root.has(e.getKey())) {
                root.add(e.getKey(), e.getValue());
            }
        }
    }

    public void setRemapGroup(String groupKey, List<String> commands) {
        String key = safeTrim(groupKey);
        if (key.isEmpty()) return;
        JsonObject root = getRootObject();
        JsonArray arr = new JsonArray();
        if (commands != null) {
            for (String cmd : commands) {
                String clean = safeTrim(cmd);
                if (!clean.isEmpty()) {
                    arr.add(clean);
                }
            }
        }
        root.add(key, arr);
    }

    public void removeRemapGroup(String groupKey) {
        if (groupKey == null || groupKey.isBlank()) return;
        getRootObject().remove(groupKey.trim());
    }

    // =========================================================================
    // 4. REMAP_ENTITIES (remapentities.json — Array of Strings)
    // =========================================================================

    public List<String> getRemapEntities() {
        List<String> out = new ArrayList<>();
        if (!rootElement.isJsonArray()) return out;
        for (JsonElement el : rootElement.getAsJsonArray()) {
            if (el != null && el.isJsonPrimitive()) {
                out.add(el.getAsString());
            }
        }
        return out;
    }

    public void setRemapEntities(List<String> commands) {
        JsonArray next = new JsonArray();
        if (commands != null) {
            for (String cmd : commands) {
                String clean = safeTrim(cmd);
                if (!clean.isEmpty()) {
                    next.add(clean);
                }
            }
        }
        this.rootElement = next;
    }

    // =========================================================================
    // 5. MOB_EXTRA_SPAWNS (mobextraspawns.json — Object)
    // =========================================================================

    private JsonObject getStormSpawnsObj(boolean create) {
        if (!rootElement.isJsonObject()) return null;
        JsonObject root = rootElement.getAsJsonObject();
        JsonObject temporal = create
                ? VsJson.getOrCreateObject(root, "temporalStormSpawns")
                : VsJson.getObject(root, "temporalStormSpawns");
        if (temporal == null) return null;
        return create
                ? VsJson.getOrCreateObject(temporal, "spawnsByStormStrength")
                : VsJson.getObject(temporal, "spawnsByStormStrength");
    }

    public double getStormQuantityMul() {
        JsonObject spawns = getStormSpawnsObj(false);
        return VsJson.getDouble(spawns, "quantityMul", 1.0);
    }

    public void setStormQuantityMul(double quantityMul) {
        JsonObject spawns = getStormSpawnsObj(true);
        spawns.add("quantityMul", cleanNumber(Math.max(0.0, quantityMul), spawns.get("quantityMul")));
    }

    public Map<String, List<String>> getStormVariantGroups() {
        JsonObject spawns = getStormSpawnsObj(false);
        return readStringListMap(VsJson.getObject(spawns, "variantGroups"));
    }

    public void setStormVariantGroups(Map<String, List<String>> groups) {
        JsonObject spawns = getStormSpawnsObj(true);
        spawns.add("variantGroups", buildStringListMapObject(groups));
    }

    public Map<String, Double> getStormVariantQuantityMuls() {
        JsonObject spawns = getStormSpawnsObj(false);
        return readDoubleMap(VsJson.getObject(spawns, "variantQuantityMuls"));
    }

    public void setStormVariantQuantityMuls(Map<String, Double> muls) {
        JsonObject spawns = getStormSpawnsObj(true);
        JsonObject oldObj = VsJson.getObject(spawns, "variantQuantityMuls");
        spawns.add("variantQuantityMuls", buildDoubleMapObject(muls, oldObj));
    }

    public List<SpawnPattern> getStormSpawnPatterns() {
        List<SpawnPattern> out = new ArrayList<>();
        JsonObject spawns = getStormSpawnsObj(false);
        JsonObject patternsObj = VsJson.getObject(spawns, "spawnPatterns");
        if (patternsObj == null) return out;
        for (Map.Entry<String, JsonElement> e : patternsObj.entrySet()) {
            if (e.getValue() != null && e.getValue().isJsonObject()) {
                JsonObject p = e.getValue().getAsJsonObject();
                double weight = VsJson.getDouble(p, "weight", 1.0);
                Map<String, Double> groupWeights = readDoubleMap(VsJson.getObject(p, "groupWeights"));
                out.add(new SpawnPattern(e.getKey(), weight, groupWeights));
            }
        }
        return out;
    }

    public void setStormSpawnPatterns(List<SpawnPattern> patterns) {
        JsonObject spawns = getStormSpawnsObj(true);
        JsonObject oldPatterns = VsJson.getObject(spawns, "spawnPatterns");
        JsonObject nextPatterns = new JsonObject();
        if (patterns != null) {
            for (SpawnPattern pattern : patterns) {
                if (pattern == null) continue;
                String name = safeTrim(pattern.name());
                if (name.isEmpty()) continue;
                JsonObject target = (oldPatterns != null && oldPatterns.has(name) && oldPatterns.get(name).isJsonObject())
                        ? oldPatterns.getAsJsonObject(name).deepCopy()
                        : new JsonObject();
                target.add("weight", cleanNumber(Math.max(0.0, pattern.weight()), target.get("weight")));
                JsonObject oldGw = VsJson.getObject(target, "groupWeights");
                target.add("groupWeights", buildDoubleMapObject(pattern.groupWeights(), oldGw));
                nextPatterns.add(name, target);
            }
        }
        spawns.add("spawnPatterns", nextPatterns);
    }

    public List<RareSpawnVariant> getRareSpawnVariants() {
        List<RareSpawnVariant> out = new ArrayList<>();
        if (!rootElement.isJsonObject()) return out;
        JsonObject temporal = VsJson.getObject(rootElement.getAsJsonObject(), "temporalStormSpawns");
        JsonObject rare = VsJson.getObject(temporal, "rareSpawns");
        JsonArray arr = VsJson.getArray(rare, "variants");
        if (arr == null) return out;
        for (JsonElement el : arr) {
            if (el != null && el.isJsonObject()) {
                JsonObject o = el.getAsJsonObject();
                out.add(new RareSpawnVariant(
                        VsJson.getString(o, "code", ""),
                        VsJson.getString(o, "groupCode", "boss"),
                        VsJson.getDouble(o, "chancePerStorm", 1.0)
                ));
            }
        }
        return out;
    }

    public void setRareSpawnVariants(List<RareSpawnVariant> variants) {
        JsonObject temporal = VsJson.getOrCreateObject(getRootObject(), "temporalStormSpawns");
        JsonObject rare = VsJson.getOrCreateObject(temporal, "rareSpawns");
        List<JsonObject> oldObjects = extractObjects(VsJson.getArray(rare, "variants"));
        boolean[] used = new boolean[oldObjects.size()];

        JsonArray next = new JsonArray();
        if (variants != null) {
            for (int i = 0; i < variants.size(); i++) {
                RareSpawnVariant v = variants.get(i);
                if (v == null) continue;
                String code = safeTrim(v.code());
                if (code.isEmpty()) continue;
                JsonObject target = matchByStringFieldOrIndex(oldObjects, used, "code", code, i);
                target.addProperty("code", code);
                String group = safeTrim(v.groupCode());
                if (!group.isEmpty()) {
                    target.addProperty("groupCode", group);
                } else {
                    target.remove("groupCode");
                }
                target.add("chancePerStorm", cleanNumber(Math.max(0.0, v.chancePerStorm()), target.get("chancePerStorm")));
                next.add(target);
            }
        }
        rare.add("variants", next);
    }

    public Map<String, Double> getDevastationQuantities() {
        if (!rootElement.isJsonObject()) return new LinkedHashMap<>();
        JsonObject dev = VsJson.getObject(rootElement.getAsJsonObject(), "devastationAreaSpawns");
        return readDoubleMap(VsJson.getObject(dev, "quantities"));
    }

    public void setDevastationQuantities(Map<String, Double> quantities) {
        JsonObject dev = VsJson.getOrCreateObject(getRootObject(), "devastationAreaSpawns");
        JsonObject oldObj = VsJson.getObject(dev, "quantities");
        dev.add("quantities", buildDoubleMapObject(quantities, oldObj));
    }

    public Map<String, List<String>> getDevastationVariantGroups() {
        if (!rootElement.isJsonObject()) return new LinkedHashMap<>();
        JsonObject dev = VsJson.getObject(rootElement.getAsJsonObject(), "devastationAreaSpawns");
        return readStringListMap(VsJson.getObject(dev, "variantGroups"));
    }

    public void setDevastationVariantGroups(Map<String, List<String>> groups) {
        JsonObject dev = VsJson.getOrCreateObject(getRootObject(), "devastationAreaSpawns");
        dev.add("variantGroups", buildStringListMapObject(groups));
    }

    // =========================================================================
    // 6. FARMING (farming.json — Object)
    // =========================================================================

    public int getDelayGrowthBelowSunLight() {
        return rootElement.isJsonObject()
                ? VsJson.getInt(rootElement.getAsJsonObject(), "delayGrowthBelowSunLight", 19)
                : 19;
    }

    public void setDelayGrowthBelowSunLight(int value) {
        getRootObject().addProperty("delayGrowthBelowSunLight", Math.max(0, value));
    }

    public double getLossPerLevel() {
        return rootElement.isJsonObject()
                ? VsJson.getDouble(rootElement.getAsJsonObject(), "lossPerLevel", 0.1)
                : 0.1;
    }

    public void setLossPerLevel(double value) {
        JsonObject root = getRootObject();
        root.add("lossPerLevel", cleanNumber(Math.max(0.0, value), root.get("lossPerLevel")));
    }

    public double getDelayGrowthBelowTemperature() {
        return rootElement.isJsonObject()
                ? VsJson.getDouble(rootElement.getAsJsonObject(), "delayGrowthBelowTemperature", 10.0)
                : 10.0;
    }

    public void setDelayGrowthBelowTemperature(double value) {
        JsonObject root = getRootObject();
        root.add("delayGrowthBelowTemperature", cleanNumber(value, root.get("delayGrowthBelowTemperature")));
    }

    public double getLossPerDegree() {
        return rootElement.isJsonObject()
                ? VsJson.getDouble(rootElement.getAsJsonObject(), "lossPerDegree", 0.1)
                : 0.1;
    }

    public void setLossPerDegree(double value) {
        JsonObject root = getRootObject();
        root.add("lossPerDegree", cleanNumber(Math.max(0.0, value), root.get("lossPerDegree")));
    }

    public List<WeedBlockCode> getWeedBlockCodes() {
        List<WeedBlockCode> out = new ArrayList<>();
        if (!rootElement.isJsonObject()) return out;
        JsonArray arr = VsJson.getArray(rootElement.getAsJsonObject(), "weedBlockCodes");
        if (arr == null) return out;
        for (JsonElement el : arr) {
            if (el != null && el.isJsonObject()) {
                JsonObject o = el.getAsJsonObject();
                out.add(new WeedBlockCode(
                        VsJson.getString(o, "code", ""),
                        VsJson.getDouble(o, "chance", 1.0)
                ));
            }
        }
        return out;
    }

    public void setWeedBlockCodes(List<WeedBlockCode> weeds) {
        JsonObject root = getRootObject();
        List<JsonObject> oldObjects = extractObjects(VsJson.getArray(root, "weedBlockCodes"));
        boolean[] used = new boolean[oldObjects.size()];

        JsonArray next = new JsonArray();
        if (weeds != null) {
            for (int i = 0; i < weeds.size(); i++) {
                WeedBlockCode w = weeds.get(i);
                if (w == null) continue;
                String code = safeTrim(w.code());
                if (code.isEmpty()) continue;
                JsonObject target = matchByStringFieldOrIndex(oldObjects, used, "code", code, i);
                target.addProperty("code", code);
                target.add("chance", cleanNumber(Math.max(0.0, w.chance()), target.get("chance")));
                next.add(target);
            }
        }
        root.add("weedBlockCodes", next);
    }

    // =========================================================================
    // 7. PIE_TOP_CRUST_TYPES (pietopcrusttypes.json — Array of Objects)
    // =========================================================================

    public List<PieTopCrustType> getPieTopCrustTypes() {
        List<PieTopCrustType> out = new ArrayList<>();
        if (!rootElement.isJsonArray()) return out;
        for (JsonElement el : rootElement.getAsJsonArray()) {
            if (el != null && el.isJsonObject()) {
                JsonObject o = el.getAsJsonObject();
                out.add(new PieTopCrustType(
                        VsJson.getString(o, "code", ""),
                        VsJson.getString(o, "shapeElement", "")
                ));
            }
        }
        return out;
    }

    public void setPieTopCrustTypes(List<PieTopCrustType> types) {
        List<JsonObject> oldObjects = extractObjects(getRootArray());
        boolean[] used = new boolean[oldObjects.size()];
        JsonArray next = new JsonArray();
        if (types != null) {
            for (int i = 0; i < types.size(); i++) {
                PieTopCrustType item = types.get(i);
                if (item == null) continue;
                String code = safeTrim(item.code());
                if (code.isEmpty()) continue;
                JsonObject target = matchByStringFieldOrIndex(oldObjects, used, "code", code, i);
                target.addProperty("code", code);
                target.addProperty("shapeElement", item.shapeElement() != null ? item.shapeElement().trim() : "");
                next.add(target);
            }
        }
        this.rootElement = next;
    }

    // =========================================================================
    // 8. GENERAL (general.json — Object)
    // =========================================================================

    public List<StartStack> getStartStacks() {
        List<StartStack> out = new ArrayList<>();
        if (!rootElement.isJsonObject()) return out;
        JsonArray arr = VsJson.getArray(rootElement.getAsJsonObject(), "startStacks");
        if (arr == null) return out;
        for (JsonElement el : arr) {
            if (el != null && el.isJsonObject()) {
                JsonObject o = el.getAsJsonObject();
                out.add(new StartStack(
                        VsJson.getString(o, "type", "item"),
                        VsJson.getString(o, "code", ""),
                        Math.max(1, VsJson.getInt(o, "quantity", 1))
                ));
            }
        }
        return out;
    }

    public void setStartStacks(List<StartStack> stacks) {
        JsonObject root = getRootObject();
        List<JsonObject> oldObjects = extractObjects(VsJson.getArray(root, "startStacks"));
        boolean[] used = new boolean[oldObjects.size()];

        JsonArray next = new JsonArray();
        if (stacks != null) {
            for (int i = 0; i < stacks.size(); i++) {
                StartStack s = stacks.get(i);
                if (s == null) continue;
                String code = safeTrim(s.code());
                if (code.isEmpty()) continue;
                String stType = safeTrim(s.type()).isEmpty() ? "item" : safeTrim(s.type());
                JsonObject target = matchByStringFieldOrIndex(oldObjects, used, "code", code, i);
                target.addProperty("type", stType);
                target.addProperty("code", code);
                target.addProperty("quantity", Math.max(1, s.quantity()));
                next.add(target);
            }
        }
        root.add("startStacks", next);
    }

    public double getPerishSpeedModifier() {
        return getGeneralDouble("perishSpeedModifier", 1.0);
    }

    public void setPerishSpeedModifier(double v) {
        setGeneralDouble("perishSpeedModifier", v);
    }

    public double getCreatureDamageModifier() {
        return getGeneralDouble("creatureDamageModifier", 1.0);
    }

    public void setCreatureDamageModifier(double v) {
        setGeneralDouble("creatureDamageModifier", v);
    }

    public double getToolDurabilityModifier() {
        return getGeneralDouble("toolDurabilityModifier", 1.0);
    }

    public void setToolDurabilityModifier(double v) {
        setGeneralDouble("toolDurabilityModifier", v);
    }

    public double getToolMiningSpeedModifier() {
        return getGeneralDouble("toolMiningSpeedModifier", 1.0);
    }

    public void setToolMiningSpeedModifier(double v) {
        setGeneralDouble("toolMiningSpeedModifier", v);
    }

    public double getHungerSpeedModifier() {
        return getGeneralDouble("hungerSpeedModifier", 1.0);
    }

    public void setHungerSpeedModifier(double v) {
        setGeneralDouble("hungerSpeedModifier", v);
    }

    public double getBaseMoveSpeed() {
        return getGeneralDouble("baseMoveSpeed", 1.5);
    }

    public void setBaseMoveSpeed(double v) {
        setGeneralDouble("baseMoveSpeed", v);
    }

    public int getSunBrightness() {
        return rootElement.isJsonObject()
                ? VsJson.getInt(rootElement.getAsJsonObject(), "sunBrightness", 22)
                : 22;
    }

    public void setSunBrightness(int sunBrightness) {
        getRootObject().addProperty("sunBrightness", Math.max(0, Math.min(31, sunBrightness)));
    }

    public List<Double> getSunLightLevels() {
        return readDoubleArray("sunLightLevels", DEFAULT_SUN_LIGHT_LEVELS);
    }

    public void setSunLightLevels(List<Double> levels) {
        writeDoubleArray("sunLightLevels", levels);
    }

    public List<Double> getBlockLightLevels() {
        return readDoubleArray("blockLightLevels", DEFAULT_BLOCK_LIGHT_LEVELS);
    }

    public void setBlockLightLevels(List<Double> levels) {
        writeDoubleArray("blockLightLevels", levels);
    }

    private double getGeneralDouble(String key, double fallback) {
        return rootElement.isJsonObject() ? VsJson.getDouble(rootElement.getAsJsonObject(), key, fallback) : fallback;
    }

    private void setGeneralDouble(String key, double value) {
        JsonObject root = getRootObject();
        root.add(key, cleanNumber(value, root.get(key)));
    }

    private List<Double> readDoubleArray(String key, double[] fallback) {
        List<Double> out = new ArrayList<>();
        if (rootElement.isJsonObject()) {
            JsonArray arr = VsJson.getArray(rootElement.getAsJsonObject(), key);
            if (arr != null && !arr.isEmpty()) {
                for (JsonElement el : arr) {
                    if (el != null && el.isJsonPrimitive()) {
                        try {
                            out.add(el.getAsDouble());
                        } catch (NumberFormatException ignored) {
                        }
                    }
                }
                if (!out.isEmpty()) {
                    return out;
                }
            }
        }
        return toDoubleList(fallback);
    }

    private void writeDoubleArray(String key, List<Double> levels) {
        JsonObject root = getRootObject();
        JsonArray arr = new JsonArray();
        if (levels != null) {
            for (Double d : levels) {
                if (d != null && !d.isNaN() && !d.isInfinite()) {
                    arr.add(VsJson.round3(d));
                }
            }
        }
        root.add(key, arr);
    }

    // =========================================================================
    // 9. SERAPH_SKINNABLE_PARTS (seraphskinnableparts.json — Array of Objects)
    // =========================================================================

    public List<SkinnablePart> getSkinnableParts() {
        List<SkinnablePart> out = new ArrayList<>();
        if (!rootElement.isJsonArray()) return out;
        for (JsonElement el : rootElement.getAsJsonArray()) {
            if (el != null && el.isJsonObject()) {
                JsonObject obj = el.getAsJsonObject();
                String code = VsJson.getString(obj, "code", "");
                String partType = VsJson.getString(obj, "type", "texture");
                JsonObject shapeTpl = VsJson.getObject(obj, "shapeTemplate");
                String shapeBase = shapeTpl != null ? VsJson.getString(shapeTpl, "base", "") : "";
                List<SkinnablePartVariant> variants = new ArrayList<>();
                JsonArray varArr = VsJson.getArray(obj, "variants");
                if (varArr != null) {
                    for (JsonElement vEl : varArr) {
                        if (vEl != null && vEl.isJsonObject()) {
                            JsonObject vo = vEl.getAsJsonObject();
                            String tex = VsJson.getString(vo, "texture", null);
                            variants.add(new SkinnablePartVariant(
                                    VsJson.getString(vo, "category", ""),
                                    VsJson.getString(vo, "code", ""),
                                    tex
                            ));
                        }
                    }
                }
                out.add(new SkinnablePart(code, partType, shapeBase.isBlank() ? null : shapeBase, variants));
            }
        }
        return out;
    }

    public void setSkinnableParts(List<SkinnablePart> parts) {
        List<JsonObject> oldParts = extractObjects(getRootArray());
        boolean[] usedParts = new boolean[oldParts.size()];
        JsonArray nextParts = new JsonArray();

        if (parts != null) {
            for (int i = 0; i < parts.size(); i++) {
                SkinnablePart part = parts.get(i);
                if (part == null) continue;
                String code = safeTrim(part.code());
                if (code.isEmpty()) continue;

                JsonObject target = matchByStringFieldOrIndex(oldParts, usedParts, "code", code, i);
                target.addProperty("code", code);
                String partType = safeTrim(part.type()).isEmpty() ? "texture" : safeTrim(part.type());
                target.addProperty("type", partType);

                String shapeBase = safeTrim(part.shapeTemplateBase());
                if (!shapeBase.isEmpty()) {
                    JsonObject shapeTpl = VsJson.getOrCreateObject(target, "shapeTemplate");
                    shapeTpl.addProperty("base", shapeBase);
                } else {
                    JsonObject existingTpl = VsJson.getObject(target, "shapeTemplate");
                    if (existingTpl != null) {
                        existingTpl.remove("base");
                        VsJson.removeIfEmpty(target, "shapeTemplate");
                    }
                }

                List<JsonObject> oldVars = extractObjects(VsJson.getArray(target, "variants"));
                boolean[] usedVars = new boolean[oldVars.size()];
                JsonArray nextVars = new JsonArray();
                if (part.variants() != null) {
                    for (int j = 0; j < part.variants().size(); j++) {
                        SkinnablePartVariant v = part.variants().get(j);
                        if (v == null) continue;
                        String vCode = safeTrim(v.code());
                        if (vCode.isEmpty()) continue;
                        JsonObject vObj = matchByStringFieldOrIndex(oldVars, usedVars, "code", vCode, j);
                        String cat = safeTrim(v.category());
                        if (!cat.isEmpty()) {
                            vObj.addProperty("category", cat);
                        } else {
                            vObj.remove("category");
                        }
                        vObj.addProperty("code", vCode);
                        String tex = safeTrim(v.texture());
                        if (!tex.isEmpty()) {
                            vObj.addProperty("texture", tex);
                        } else {
                            vObj.remove("texture");
                        }
                        nextVars.add(vObj);
                    }
                }
                target.add("variants", nextVars);
                nextParts.add(target);
            }
        }
        this.rootElement = nextParts;
    }

    // =========================================================================
    // 10. ACCESSORIES (traderaccessories-*.json / villageraccessories-*.json — Object)
    // =========================================================================

    public List<AccessoryVariant> getAccessoryVariants() {
        List<AccessoryVariant> out = new ArrayList<>();
        if (!rootElement.isJsonObject()) return out;
        JsonObject variantsObj = VsJson.getObject(rootElement.getAsJsonObject(), "variants");
        if (variantsObj == null) return out;
        for (Map.Entry<String, JsonElement> e : variantsObj.entrySet()) {
            if (e.getValue() != null && e.getValue().isJsonObject()) {
                JsonObject vo = e.getValue().getAsJsonObject();
                String base = VsJson.getString(vo, "base", null);
                Double weight = VsJson.getDouble(vo, "weight");
                Map<String, String> overrides = new LinkedHashMap<>();
                JsonObject ovObj = VsJson.getObject(vo, "overrideTextures");
                if (ovObj != null) {
                    for (Map.Entry<String, JsonElement> ov : ovObj.entrySet()) {
                        if (ov.getValue() != null && ov.getValue().isJsonPrimitive()) {
                            overrides.put(ov.getKey(), ov.getValue().getAsString());
                        }
                    }
                }
                List<String> disableEls = VsJson.getStringList(vo, "disableElements");
                out.add(new AccessoryVariant(e.getKey(), base, weight, overrides, disableEls));
            }
        }
        return out;
    }

    public void setAccessoryVariants(List<AccessoryVariant> variants) {
        JsonObject root = getRootObject();
        JsonObject oldVariants = VsJson.getObject(root, "variants");
        JsonObject nextVariants = new JsonObject();

        if (variants != null) {
            for (AccessoryVariant v : variants) {
                if (v == null) continue;
                String key = safeTrim(v.key());
                if (key.isEmpty()) continue;

                JsonObject target = (oldVariants != null && oldVariants.has(key) && oldVariants.get(key).isJsonObject())
                        ? oldVariants.getAsJsonObject(key).deepCopy()
                        : new JsonObject();

                String base = safeTrim(v.base());
                if (!base.isEmpty()) {
                    target.addProperty("base", base);
                } else {
                    target.remove("base");
                }

                if (v.weight() != null && !v.weight().isNaN() && !v.weight().isInfinite()) {
                    target.add("weight", cleanNumber(v.weight(), target.get("weight")));
                } else {
                    target.remove("weight");
                }

                if (v.overrideTextures() != null && !v.overrideTextures().isEmpty()) {
                    JsonObject ov = new JsonObject();
                    for (Map.Entry<String, String> e : v.overrideTextures().entrySet()) {
                        String ok = safeTrim(e.getKey());
                        String ovVal = safeTrim(e.getValue());
                        if (!ok.isEmpty() && !ovVal.isEmpty()) {
                            ov.addProperty(ok, ovVal);
                        }
                    }
                    if (!ov.isEmpty()) {
                        target.add("overrideTextures", ov);
                    } else {
                        target.remove("overrideTextures");
                    }
                } else {
                    target.remove("overrideTextures");
                }

                VsJson.setStringList(target, "disableElements", v.disableElements());
                nextVariants.add(key, target);
            }
        }
        root.add("variants", nextVariants);
    }

    public List<AccessorySlot> getAccessorySlots() {
        List<AccessorySlot> out = new ArrayList<>();
        if (!rootElement.isJsonObject()) return out;
        JsonArray arr = VsJson.getArray(rootElement.getAsJsonObject(), "byslot");
        if (arr == null) return out;
        for (JsonElement el : arr) {
            if (el != null && el.isJsonObject()) {
                JsonObject so = el.getAsJsonObject();
                out.add(new AccessorySlot(
                        VsJson.getString(so, "code", ""),
                        VsJson.getStringList(so, "variants")
                ));
            }
        }
        return out;
    }

    public void setAccessorySlots(List<AccessorySlot> slots) {
        JsonObject root = getRootObject();
        List<JsonObject> oldSlots = extractObjects(VsJson.getArray(root, "byslot"));
        boolean[] used = new boolean[oldSlots.size()];

        JsonArray next = new JsonArray();
        if (slots != null) {
            for (int i = 0; i < slots.size(); i++) {
                AccessorySlot slot = slots.get(i);
                if (slot == null) continue;
                String code = safeTrim(slot.code());
                if (code.isEmpty()) continue;

                JsonObject target = matchByStringFieldOrIndex(oldSlots, used, "code", code, i);
                target.addProperty("code", code);
                JsonArray vArr = new JsonArray();
                if (slot.variants() != null) {
                    for (String v : slot.variants()) {
                        String clean = safeTrim(v);
                        if (!clean.isEmpty()) {
                            vArr.add(clean);
                        }
                    }
                }
                target.add("variants", vArr);
                next.add(target);
            }
        }
        root.add("byslot", next);
    }

    // ===== Internal Helpers =====

    private static String safeTrim(String s) {
        return s == null ? "" : s.trim();
    }

    private static List<Double> toDoubleList(double[] arr) {
        List<Double> out = new ArrayList<>(arr.length);
        for (double v : arr) {
            out.add(v);
        }
        return out;
    }

    private static List<JsonObject> extractObjects(JsonArray arr) {
        List<JsonObject> out = new ArrayList<>();
        if (arr != null) {
            for (JsonElement el : arr) {
                if (el != null && el.isJsonObject()) {
                    out.add(el.getAsJsonObject());
                }
            }
        }
        return out;
    }

    private static JsonObject matchByStringFieldOrIndex(
            List<JsonObject> oldObjects,
            boolean[] used,
            String key,
            String value,
            int index
    ) {
        for (int j = 0; j < oldObjects.size(); j++) {
            if (used[j]) continue;
            if (value.equals(VsJson.getString(oldObjects.get(j), key, ""))) {
                used[j] = true;
                return oldObjects.get(j).deepCopy();
            }
        }
        if (index < oldObjects.size() && !used[index]) {
            used[index] = true;
            return oldObjects.get(index).deepCopy();
        }
        return new JsonObject();
    }

    private static JsonPrimitive cleanNumber(double value, JsonElement previous) {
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

    private static Map<String, List<String>> readStringListMap(JsonObject obj) {
        Map<String, List<String>> out = new LinkedHashMap<>();
        if (obj == null) return out;
        for (Map.Entry<String, JsonElement> e : obj.entrySet()) {
            if (e.getValue() != null && e.getValue().isJsonArray()) {
                List<String> list = new ArrayList<>();
                for (JsonElement item : e.getValue().getAsJsonArray()) {
                    if (item != null && item.isJsonPrimitive()) {
                        list.add(item.getAsString());
                    }
                }
                out.put(e.getKey(), list);
            }
        }
        return out;
    }

    private static JsonObject buildStringListMapObject(Map<String, List<String>> map) {
        JsonObject out = new JsonObject();
        if (map != null) {
            for (Map.Entry<String, List<String>> e : map.entrySet()) {
                String k = safeTrim(e.getKey());
                if (k.isEmpty()) continue;
                JsonArray arr = new JsonArray();
                if (e.getValue() != null) {
                    for (String s : e.getValue()) {
                        String clean = safeTrim(s);
                        if (!clean.isEmpty()) {
                            arr.add(clean);
                        }
                    }
                }
                out.add(k, arr);
            }
        }
        return out;
    }

    private static Map<String, Double> readDoubleMap(JsonObject obj) {
        Map<String, Double> out = new LinkedHashMap<>();
        if (obj == null) return out;
        for (Map.Entry<String, JsonElement> e : obj.entrySet()) {
            if (e.getValue() != null && e.getValue().isJsonPrimitive()) {
                try {
                    out.put(e.getKey(), e.getValue().getAsDouble());
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return out;
    }

    private static JsonObject buildDoubleMapObject(Map<String, Double> map, JsonObject previous) {
        JsonObject out = new JsonObject();
        if (map != null) {
            for (Map.Entry<String, Double> e : map.entrySet()) {
                String k = safeTrim(e.getKey());
                Double v = e.getValue();
                if (k.isEmpty() || v == null || v.isNaN() || v.isInfinite()) continue;
                out.add(k, cleanNumber(v, previous != null ? previous.get(k) : null));
            }
        }
        return out;
    }
}
