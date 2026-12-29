package at.vintagestory.modelcreator.modstudio.items;

import at.vintagestory.modelcreator.modstudio.json.VsJson;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Lossless utility and data model helpers for Vintage Story:
 * - Variant expansion (variantgroups + allowedVariants + skipVariants)
 * - VS wildcard (*) and regex (@...) pattern matching and *ByType resolution
 * - Reading/writing/removing root & nested *ByType maps without touching sibling keys
 * - Wearable / armor / statModifiers / attachableToEntity / backpack item attributes
 */
public final class VariantMatrixHelper {

    public static final int MAX_EXPANDED_VARIANTS = 2000;
    private static final int MAX_RAW_COMBINATIONS = 20000;
    private static final int MAX_BYTYPE_SCAN_DEPTH = 5;

    private static final Gson COMPACT_GSON = new GsonBuilder()
            .disableHtmlEscaping()
            .create();

    public static final List<String> CLOTHES_CATEGORIES = List.of(
            "",
            "head", "face", "neck", "shoulder",
            "upperbody", "upperbodyover", "arm", "hand",
            "waist", "lowerbody", "foot", "emblem",
            "armorhead", "armorbody", "armorlegs", "backpack"
    );

    public static final List<String> COMMON_FOOTSTEP_SOUNDS = List.of(
            "",
            "wearable/leather*",
            "wearable/brigandine*",
            "wearable/chain*",
            "wearable/scale*",
            "wearable/plate*"
    );

    private static final List<String> COMMON_BYTYPE_PROPERTIES = List.of(
            "durabilityByType",
            "shapeByType",
            "texturesByType",
            "attackpowerByType",
            "miningspeedByType",
            "attributes.warmthByType",
            "attributes.clothesCategoryByType",
            "attributes.footStepSoundByType",
            "attributes.protectionModifiersByType",
            "attributes.statModifiersByType",
            "attributes.attachableToEntity.disableElementsByType",
            "attributes.attachableToEntity.keepElementsByType",
            "attributesByType",
            "guiTransformByType",
            "tpHandTransformByType",
            "groundTransformByType"
    );

    private static final Map<String, List<String>> BUILTIN_WORLD_PROPERTIES = Map.ofEntries(
            Map.entry("block/wood", List.of("birch", "oak", "maple", "pine", "acacia", "kapok", "baldcypress", "larch", "redwood", "ebony", "walnut", "purpleheart")),
            Map.entry("block/metal", List.of("copper", "tinbronze", "bismuthbronze", "blackbronze", "gold", "silver", "iron", "meteoriciron", "steel")),
            Map.entry("item/metal", List.of("copper", "tinbronze", "bismuthbronze", "blackbronze", "gold", "silver", "iron", "meteoriciron", "steel")),
            Map.entry("block/rock", List.of("andesite", "chalk", "chert", "conglomerate", "limestone", "claystone", "granite", "sandstone", "shale", "basalt", "peridotite", "phyllite", "slate", "bauxite")),
            Map.entry("block/color", List.of("plain", "black", "blue", "brown", "gray", "green", "orange", "pink", "purple", "red", "white", "yellow")),
            Map.entry("block/soil", List.of("verylow", "low", "medium", "compost", "high"))
    );

    public record ProtectionModifiers(
            double relativeProtection,
            double flatDamageReduction,
            int protectionTier,
            boolean highDamageTierResistant,
            double[] perTierRelativeProtectionLoss,
            double[] perTierFlatDamageReductionLoss
    ) {
        public static ProtectionModifiers defaultArmor() {
            return new ProtectionModifiers(
                    0.80,
                    1.0,
                    2,
                    false,
                    new double[]{0.03, 0.15},
                    new double[]{0.1, 0.2}
            );
        }
    }

    public record StatModifiers(
            double walkSpeed,
            double rangedWeaponsAcc,
            double rangedWeaponsSpeed,
            double healingeffectivness,
            double hungerrate
    ) {
        public static StatModifiers zero() {
            return new StatModifiers(0.0, 0.0, 0.0, 0.0, 0.0);
        }
    }

    public record AttachableSpec(
            String categoryCode,
            String texturePrefixCode,
            List<String> disableElements,
            List<String> keepElements
    ) {
        public boolean isEmpty() {
            return (categoryCode == null || categoryCode.isBlank())
                    && (texturePrefixCode == null || texturePrefixCode.isBlank())
                    && (disableElements == null || disableElements.isEmpty())
                    && (keepElements == null || keepElements.isEmpty());
        }
    }

    private VariantMatrixHelper() {
    }

    // =========================================================================
    // Variant Expansion & VS Pattern Matching
    // =========================================================================

    public static List<String> expandVariants(ItemDocument doc) {
        return doc == null ? List.of() : expandVariants(doc.getRoot());
    }

    public static List<String> expandVariants(JsonObject root) {
        if (root == null) {
            return List.of();
        }
        String baseCode = VsJson.getString(root, "code", "").trim();
        if (baseCode.isEmpty()) {
            return List.of();
        }

        List<String> candidates = new ArrayList<>();
        candidates.add(baseCode);

        JsonArray groups = VsJson.getArray(root, "variantgroups");
        if (groups != null) {
            for (JsonElement el : groups) {
                if (!el.isJsonObject()) continue;
                JsonObject g = el.getAsJsonObject();
                String groupCode = VsJson.getString(g, "code", "").trim();
                List<String> states = resolveGroupStates(g, groupCode);
                if (states.isEmpty()) {
                    continue;
                }
                List<String> next = new ArrayList<>(Math.min(MAX_RAW_COMBINATIONS, candidates.size() * states.size()));
                outer:
                for (String prefix : candidates) {
                    for (String state : states) {
                        if (next.size() >= MAX_RAW_COMBINATIONS) {
                            break outer;
                        }
                        next.add(prefix + "-" + state);
                    }
                }
                candidates = next;
            }
        }

        List<String> allowed = getAllowedVariants(root);
        List<String> skipped = getSkipVariants(root);

        List<String> result = new ArrayList<>();
        for (String candidate : candidates) {
            if (!allowed.isEmpty() && !matchesAnyPattern(candidate, allowed)) {
                continue;
            }
            if (!skipped.isEmpty() && matchesAnyPattern(candidate, skipped)) {
                continue;
            }
            result.add(candidate);
            if (result.size() >= MAX_EXPANDED_VARIANTS) {
                break;
            }
        }
        return result;
    }

    private static List<String> resolveGroupStates(JsonObject groupObj, String groupCode) {
        List<String> states = new ArrayList<>();
        String loadFrom = VsJson.getString(groupObj, "loadFromProperties", "").trim();
        if (!loadFrom.isEmpty()) {
            List<String> loaded = lookupBuiltinProperties(loadFrom);
            if (loaded != null && !loaded.isEmpty()) {
                states.addAll(loaded);
            } else {
                String placeholder = groupCode.isEmpty() ? "{state}" : "{" + groupCode + "}";
                states.add(placeholder);
            }
        }
        List<String> explicit = VsJson.getStringList(groupObj, "states");
        for (String s : explicit) {
            if (s != null && !s.isBlank() && !states.contains(s.trim())) {
                states.add(s.trim());
            }
        }
        return states;
    }

    private static List<String> lookupBuiltinProperties(String loadFrom) {
        String normalized = loadFrom.toLowerCase(Locale.ROOT).replace('\\', '/');
        if (normalized.startsWith("game:")) {
            normalized = normalized.substring("game:".length());
        }
        if (normalized.startsWith("worldproperties/")) {
            normalized = normalized.substring("worldproperties/".length());
        }
        if (normalized.endsWith(".json")) {
            normalized = normalized.substring(0, normalized.length() - ".json".length());
        }
        return BUILTIN_WORLD_PROPERTIES.get(normalized);
    }

    private static boolean matchesAnyPattern(String candidate, List<String> patterns) {
        for (String p : patterns) {
            if (p != null && !p.isBlank() && matchesVsPattern(candidate, p.trim())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Matches a variant code against a Vintage Story pattern:
     * - Exact match (case-insensitive)
     * - Wildcard '*' (matches any sequence of characters)
     * - Regex prefixed with '@' (full-string match, case-insensitive; gracefully handles vanilla '@*-...' typos)
     */
    public static boolean matchesVsPattern(String candidate, String pattern) {
        if (candidate == null || pattern == null) {
            return false;
        }
        if ("*".equals(pattern)) {
            return true;
        }
        if (pattern.isEmpty()) {
            return candidate.isEmpty();
        }
        if (pattern.startsWith("@")) {
            String regex = pattern.substring(1);
            if (regex.isEmpty()) {
                return candidate.isEmpty();
            }
            try {
                return Pattern.compile(regex, Pattern.CASE_INSENSITIVE | Pattern.DOTALL).matcher(candidate).matches();
            } catch (PatternSyntaxException ex) {
                // Vintage Story vanilla files occasionally write "@*-foo" where leading "*" was meant as ".*"
                if (regex.startsWith("*")) {
                    try {
                        String repaired = ".*" + regex.substring(1);
                        return Pattern.compile(repaired, Pattern.CASE_INSENSITIVE | Pattern.DOTALL).matcher(candidate).matches();
                    } catch (PatternSyntaxException ignored) {
                        return false;
                    }
                }
                return false;
            }
        }
        if (pattern.indexOf('*') >= 0) {
            StringBuilder sb = new StringBuilder();
            int start = 0;
            int idx;
            while ((idx = pattern.indexOf('*', start)) >= 0) {
                if (idx > start) {
                    sb.append(Pattern.quote(pattern.substring(start, idx)));
                }
                sb.append(".*");
                start = idx + 1;
            }
            if (start < pattern.length()) {
                sb.append(Pattern.quote(pattern.substring(start)));
            }
            return Pattern.compile(sb.toString(), Pattern.CASE_INSENSITIVE | Pattern.DOTALL)
                    .matcher(candidate)
                    .matches();
        }
        return candidate.equalsIgnoreCase(pattern);
    }

    /**
     * Resolves the first matching JsonElement in a *ByType JsonObject following key insertion order (Vintage Story semantics).
     */
    public static JsonElement resolveByTypeValue(JsonObject byTypeMap, String variantCode) {
        if (byTypeMap == null || variantCode == null) {
            return null;
        }
        for (Map.Entry<String, JsonElement> entry : byTypeMap.entrySet()) {
            if (matchesVsPattern(variantCode, entry.getKey())) {
                return entry.getValue();
            }
        }
        return null;
    }

    public static JsonElement resolveByTypeValue(Map<String, JsonElement> byTypeMap, String variantCode) {
        if (byTypeMap == null || variantCode == null) {
            return null;
        }
        for (Map.Entry<String, JsonElement> entry : byTypeMap.entrySet()) {
            if (matchesVsPattern(variantCode, entry.getKey())) {
                return entry.getValue();
            }
        }
        return null;
    }

    public static String resolveByTypePattern(Map<String, JsonElement> byTypeMap, String variantCode) {
        if (byTypeMap == null || variantCode == null) {
            return null;
        }
        for (Map.Entry<String, JsonElement> entry : byTypeMap.entrySet()) {
            if (matchesVsPattern(variantCode, entry.getKey())) {
                return entry.getKey();
            }
        }
        return null;
    }

    // =========================================================================
    // skipVariants & allowedVariants
    // =========================================================================

    public static List<String> getSkipVariants(JsonObject root) {
        return VsJson.getStringList(root, "skipVariants");
    }

    public static void setSkipVariants(JsonObject root, List<String> patterns) {
        if (root == null) return;
        VsJson.setStringList(root, "skipVariants", patterns);
    }

    public static List<String> getAllowedVariants(JsonObject root) {
        return VsJson.getStringList(root, "allowedVariants");
    }

    public static void setAllowedVariants(JsonObject root, List<String> patterns) {
        if (root == null) return;
        VsJson.setStringList(root, "allowedVariants", patterns);
    }

    // =========================================================================
    // *ByType Maps (Root & Nested Dot-Paths)
    // =========================================================================

    public static List<String> getCommonByTypeProperties() {
        return COMMON_BYTYPE_PROPERTIES;
    }

    /**
     * Lists all *ByType object paths present in root and nested attribute containers
     * (e.g. "durabilityByType", "shapeByType", "attributes.warmthByType",
     * "attributes.attachableToEntity.disableElementsByType").
     */
    public static List<String> listByTypeProperties(JsonObject root) {
        List<String> out = new ArrayList<>();
        if (root == null) {
            return out;
        }
        scanByTypeKeys(root, "", 0, out);
        return out;
    }

    private static void scanByTypeKeys(JsonObject obj, String prefix, int depth, List<String> out) {
        if (depth > MAX_BYTYPE_SCAN_DEPTH) {
            return;
        }
        for (Map.Entry<String, JsonElement> entry : obj.entrySet()) {
            String key = entry.getKey();
            JsonElement val = entry.getValue();
            if (!val.isJsonObject()) {
                continue;
            }
            String fullPath = prefix.isEmpty() ? key : prefix + "." + key;
            if (key.toLowerCase(Locale.ROOT).endsWith("bytype")) {
                out.add(fullPath);
            } else if ("attributes".equalsIgnoreCase(key) || !prefix.isEmpty()) {
                // Recurse into attributes and its nested sub-objects (attachableToEntity, protectionModifiers, statModifiers, etc.)
                scanByTypeKeys(val.getAsJsonObject(), fullPath, depth + 1, out);
            }
        }
    }

    public static Map<String, JsonElement> getByTypeMap(JsonObject root, String propertyPath) {
        Map<String, JsonElement> result = new LinkedHashMap<>();
        JsonObject target = resolveObjectAtPath(root, propertyPath);
        if (target == null) {
            return result;
        }
        for (Map.Entry<String, JsonElement> entry : target.entrySet()) {
            result.put(entry.getKey(), entry.getValue() == null ? null : entry.getValue().deepCopy());
        }
        return result;
    }

    /**
     * Losslessly sets or removes a *ByType map at a dot-separated path (e.g. "durabilityByType"
     * or "attributes.warmthByType"). When entries is null or empty, removes the leaf key and
     * cleans up empty intermediate parent objects without touching sibling keys.
     */
    public static void setByTypeMap(JsonObject root, String propertyPath, Map<String, JsonElement> entries) {
        if (root == null || propertyPath == null || propertyPath.isBlank()) {
            return;
        }
        String[] parts = splitPath(propertyPath);
        if (parts.length == 0) {
            return;
        }

        if (entries == null || entries.isEmpty()) {
            removeAtPath(root, parts, 0);
            return;
        }

        JsonObject mapObj = new JsonObject();
        for (Map.Entry<String, JsonElement> entry : entries.entrySet()) {
            if (entry.getKey() == null || entry.getKey().isBlank()) {
                continue;
            }
            JsonElement val = entry.getValue();
            mapObj.add(entry.getKey().trim(), val != null ? val.deepCopy() : new JsonPrimitive(""));
        }

        if (mapObj.isEmpty()) {
            removeAtPath(root, parts, 0);
            return;
        }

        JsonObject parent = root;
        for (int i = 0; i < parts.length - 1; i++) {
            parent = VsJson.getOrCreateObject(parent, parts[i]);
        }
        parent.add(parts[parts.length - 1], mapObj);
    }

    public static void putByTypeEntry(JsonObject root, String propertyPath, String pattern, JsonElement value) {
        if (root == null || propertyPath == null || propertyPath.isBlank() || pattern == null || pattern.isBlank()) {
            return;
        }
        Map<String, JsonElement> current = getByTypeMap(root, propertyPath);
        current.put(pattern.trim(), value != null ? value.deepCopy() : new JsonPrimitive(""));
        setByTypeMap(root, propertyPath, current);
    }

    public static void removeByTypeEntry(JsonObject root, String propertyPath, String pattern) {
        if (root == null || propertyPath == null || propertyPath.isBlank() || pattern == null) {
            return;
        }
        Map<String, JsonElement> current = getByTypeMap(root, propertyPath);
        if (current.remove(pattern) != null || current.remove(pattern.trim()) != null) {
            setByTypeMap(root, propertyPath, current);
        }
    }

    /**
     * Parses a user-entered string cell into a JsonElement:
     * - JSON object/array ({...} / [...]) -> parsed JsonObject / JsonArray
     * - boolean (true / false) -> JsonPrimitive(Boolean)
     * - integer/decimal number -> JsonPrimitive(Number)
     * - quoted JSON string -> unquoted JsonPrimitive(String)
     * - fallback -> JsonPrimitive(String)
     */
    public static JsonElement parseValueElement(String rawText) {
        if (rawText == null) {
            return new JsonPrimitive("");
        }
        String s = rawText.trim();
        if (s.isEmpty()) {
            return new JsonPrimitive("");
        }
        if ("true".equals(s)) {
            return new JsonPrimitive(true);
        }
        if ("false".equals(s)) {
            return new JsonPrimitive(false);
        }
        if ((s.startsWith("{") && s.endsWith("}")) || (s.startsWith("[") && s.endsWith("]"))) {
            try {
                return VsJson.parse(s);
            } catch (Exception ignored) {
                return new JsonPrimitive(s);
            }
        }
        if (s.length() >= 2 && s.startsWith("\"") && s.endsWith("\"")) {
            try {
                JsonElement el = VsJson.parse(s);
                if (el.isJsonPrimitive()) {
                    return el;
                }
            } catch (Exception ignored) {
                // fall through
            }
        }
        if (s.matches("^-?\\d+$")) {
            try {
                long lv = Long.parseLong(s);
                if (lv >= Integer.MIN_VALUE && lv <= Integer.MAX_VALUE) {
                    return new JsonPrimitive((int) lv);
                }
                return new JsonPrimitive(lv);
            } catch (NumberFormatException ignored) {
                // fall through
            }
        }
        if (s.matches("^-?\\d+\\.\\d+([eE][+-]?\\d+)?$") || s.matches("^-?\\d+[eE][+-]?\\d+$")) {
            try {
                double dv = Double.parseDouble(s);
                if (Double.isFinite(dv)) {
                    return new JsonPrimitive(dv);
                }
            } catch (NumberFormatException ignored) {
                // fall through
            }
        }
        return new JsonPrimitive(s);
    }

    public static String formatValueElement(JsonElement el) {
        if (el == null || el.isJsonNull()) {
            return "";
        }
        if (el.isJsonPrimitive()) {
            return el.getAsString();
        }
        return COMPACT_GSON.toJson(el);
    }

    private static JsonObject resolveObjectAtPath(JsonObject root, String propertyPath) {
        if (root == null || propertyPath == null || propertyPath.isBlank()) {
            return null;
        }
        String[] parts = splitPath(propertyPath);
        JsonObject cur = root;
        for (String p : parts) {
            cur = VsJson.getObject(cur, p);
            if (cur == null) {
                return null;
            }
        }
        return cur;
    }

    private static void removeAtPath(JsonObject current, String[] parts, int idx) {
        if (current == null || idx >= parts.length) {
            return;
        }
        String key = parts[idx];
        if (idx == parts.length - 1) {
            current.remove(key);
            return;
        }
        JsonObject next = VsJson.getObject(current, key);
        if (next != null) {
            removeAtPath(next, parts, idx + 1);
            if (next.isEmpty()) {
                current.remove(key);
            }
        }
    }

    private static String[] splitPath(String propertyPath) {
        String[] raw = propertyPath.trim().split("\\.");
        List<String> clean = new ArrayList<>();
        for (String r : raw) {
            if (!r.isBlank()) {
                clean.add(r.trim());
            }
        }
        return clean.toArray(new String[0]);
    }

    // =========================================================================
    // Wearable / Armor / StatModifiers / AttachableToEntity / Backpack Helpers
    // =========================================================================

    public static boolean hasBehavior(JsonObject root, String behaviorName) {
        if (root == null || behaviorName == null || behaviorName.isBlank()) {
            return false;
        }
        JsonArray arr = VsJson.getArray(root, "behaviors");
        if (arr == null) {
            return false;
        }
        for (JsonElement el : arr) {
            if (el.isJsonObject()) {
                String name = VsJson.getString(el.getAsJsonObject(), "name", "");
                if (behaviorName.equalsIgnoreCase(name)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Losslessly adds or removes a behavior by name without altering other entries in behaviors[].
     */
    public static void setBehaviorEnabled(JsonObject root, String behaviorName, boolean enabled) {
        if (root == null || behaviorName == null || behaviorName.isBlank()) {
            return;
        }
        JsonArray arr = VsJson.getArray(root, "behaviors");
        if (enabled) {
            if (hasBehavior(root, behaviorName)) {
                return;
            }
            if (arr == null) {
                arr = new JsonArray();
                root.add("behaviors", arr);
            }
            JsonObject obj = new JsonObject();
            obj.addProperty("name", behaviorName);
            arr.add(obj);
        } else {
            if (arr == null) {
                return;
            }
            for (int i = arr.size() - 1; i >= 0; i--) {
                JsonElement el = arr.get(i);
                if (el.isJsonObject()) {
                    String name = VsJson.getString(el.getAsJsonObject(), "name", "");
                    if (behaviorName.equalsIgnoreCase(name)) {
                        arr.remove(i);
                    }
                }
            }
            if (arr.isEmpty()) {
                root.remove("behaviors");
            }
        }
    }

    public static boolean isWearable(JsonObject root) {
        return hasBehavior(root, "Wearable");
    }

    public static void setWearable(JsonObject root, boolean enabled) {
        setWearable(root, enabled, true);
    }

    public static void setWearable(JsonObject root, boolean enabled, boolean autoSetStorageFlags128) {
        if (root == null) return;
        setBehaviorEnabled(root, "Wearable", enabled);
        if (enabled && autoSetStorageFlags128 && VsJson.getInt(root, "storageFlags") == null) {
            root.addProperty("storageFlags", 128);
        }
    }

    public static boolean isHeldBag(JsonObject root) {
        return hasBehavior(root, "HeldBag");
    }

    public static void setHeldBag(JsonObject root, boolean enabled) {
        setBehaviorEnabled(root, "HeldBag", enabled);
    }

    public static String getClothesCategory(JsonObject root) {
        JsonObject attrs = VsJson.getObject(root, "attributes");
        return VsJson.getString(attrs, "clothescategory", "");
    }

    public static void setClothesCategory(JsonObject root, String category) {
        if (root == null) return;
        if (category == null || category.isBlank()) {
            JsonObject attrs = VsJson.getObject(root, "attributes");
            if (attrs != null) {
                attrs.remove("clothescategory");
                VsJson.removeIfEmpty(root, "attributes");
            }
            return;
        }
        JsonObject attrs = VsJson.getOrCreateObject(root, "attributes");
        attrs.addProperty("clothescategory", category.trim());
    }

    public static boolean isWearableAttachment(JsonObject root) {
        return VsJson.getBoolean(VsJson.getObject(root, "attributes"), "wearableAttachment", false);
    }

    public static void setWearableAttachment(JsonObject root, boolean enabled) {
        setAttrBool(root, "wearableAttachment", enabled);
    }

    public static boolean isVisibleDamageEffect(JsonObject root) {
        return VsJson.getBoolean(VsJson.getObject(root, "attributes"), "visibleDamageEffect", false);
    }

    public static void setVisibleDamageEffect(JsonObject root, boolean enabled) {
        setAttrBool(root, "visibleDamageEffect", enabled);
    }

    public static Double getWarmth(JsonObject root) {
        return VsJson.getDouble(VsJson.getObject(root, "attributes"), "warmth");
    }

    public static void setWarmth(JsonObject root, Double warmth) {
        if (root == null) return;
        if (warmth == null) {
            JsonObject attrs = VsJson.getObject(root, "attributes");
            if (attrs != null) {
                attrs.remove("warmth");
                VsJson.removeIfEmpty(root, "attributes");
            }
            return;
        }
        JsonObject attrs = VsJson.getOrCreateObject(root, "attributes");
        attrs.addProperty("warmth", VsJson.round3(warmth));
    }

    public static String getFootStepSound(JsonObject root) {
        return VsJson.getString(VsJson.getObject(root, "attributes"), "footStepSound", "");
    }

    public static void setFootStepSound(JsonObject root, String sound) {
        if (root == null) return;
        if (sound == null || sound.isBlank()) {
            JsonObject attrs = VsJson.getObject(root, "attributes");
            if (attrs != null) {
                attrs.remove("footStepSound");
                VsJson.removeIfEmpty(root, "attributes");
            }
            return;
        }
        JsonObject attrs = VsJson.getOrCreateObject(root, "attributes");
        attrs.addProperty("footStepSound", sound.trim());
    }

    public static int getBackpackQuantitySlots(JsonObject root) {
        JsonObject attrs = VsJson.getObject(root, "attributes");
        JsonObject bp = VsJson.getObject(attrs, "backpack");
        return VsJson.getInt(bp, "quantitySlots", 0);
    }

    public static void setBackpackQuantitySlots(JsonObject root, int quantitySlots) {
        if (root == null) return;
        if (quantitySlots <= 0) {
            JsonObject attrs = VsJson.getObject(root, "attributes");
            if (attrs != null) {
                JsonObject bp = VsJson.getObject(attrs, "backpack");
                if (bp != null) {
                    bp.remove("quantitySlots");
                    VsJson.removeIfEmpty(attrs, "backpack");
                }
                VsJson.removeIfEmpty(root, "attributes");
            }
            return;
        }
        JsonObject attrs = VsJson.getOrCreateObject(root, "attributes");
        JsonObject bp = VsJson.getOrCreateObject(attrs, "backpack");
        bp.addProperty("quantitySlots", quantitySlots);
    }

    // ----- Protection Modifiers -----

    public static boolean hasProtectionModifiers(JsonObject root) {
        JsonObject attrs = VsJson.getObject(root, "attributes");
        return VsJson.getObject(attrs, "protectionModifiers") != null;
    }

    public static ProtectionModifiers getProtectionModifiers(JsonObject root) {
        JsonObject attrs = VsJson.getObject(root, "attributes");
        JsonObject pm = VsJson.getObject(attrs, "protectionModifiers");
        if (pm == null) {
            return null;
        }
        double relProt = VsJson.getDouble(pm, "relativeProtection", 0.0);
        double flatDmg = VsJson.getDouble(pm, "flatDamageReduction", 0.0);
        int tier = VsJson.getInt(pm, "protectionTier", 0);
        boolean highDmg = VsJson.getBoolean(pm, "highDamageTierResistant", false);
        double[] relLoss = readDoublePair(pm, "perTierRelativeProtectionLoss", new double[]{0.03, 0.15});
        double[] flatLoss = readDoublePair(pm, "perTierFlatDamageReductionLoss", new double[]{0.1, 0.2});
        return new ProtectionModifiers(relProt, flatDmg, tier, highDmg, relLoss, flatLoss);
    }

    public static void setProtectionModifiers(JsonObject root, ProtectionModifiers spec) {
        if (root == null) return;
        if (spec == null) {
            JsonObject attrs = VsJson.getObject(root, "attributes");
            if (attrs != null) {
                attrs.remove("protectionModifiers");
                VsJson.removeIfEmpty(root, "attributes");
            }
            return;
        }
        JsonObject attrs = VsJson.getOrCreateObject(root, "attributes");
        JsonObject pm = VsJson.getOrCreateObject(attrs, "protectionModifiers");
        if (pm.has("relativeProtectionByType") && Math.abs(spec.relativeProtection()) < 1e-6) {
            pm.remove("relativeProtection");
        } else {
            pm.addProperty("relativeProtection", VsJson.round3(clamp(spec.relativeProtection(), 0.0, 1.0)));
        }
        if (pm.has("flatDamageReductionByType") && Math.abs(spec.flatDamageReduction()) < 1e-6) {
            pm.remove("flatDamageReduction");
        } else {
            pm.addProperty("flatDamageReduction", VsJson.round3(Math.max(0.0, spec.flatDamageReduction())));
        }
        pm.addProperty("protectionTier", Math.max(0, spec.protectionTier()));
        if (spec.highDamageTierResistant()) {
            pm.addProperty("highDamageTierResistant", true);
        } else {
            pm.remove("highDamageTierResistant");
        }
        writeDoublePair(pm, "perTierRelativeProtectionLoss", spec.perTierRelativeProtectionLoss());
        writeDoublePair(pm, "perTierFlatDamageReductionLoss", spec.perTierFlatDamageReductionLoss());
    }

    // ----- Stat Modifiers -----

    public static boolean hasStatModifiers(JsonObject root) {
        JsonObject attrs = VsJson.getObject(root, "attributes");
        return VsJson.getObject(attrs, "statModifiers") != null;
    }

    public static StatModifiers getStatModifiers(JsonObject root) {
        JsonObject attrs = VsJson.getObject(root, "attributes");
        JsonObject sm = VsJson.getObject(attrs, "statModifiers");
        if (sm == null) {
            return null;
        }
        return new StatModifiers(
                VsJson.getDouble(sm, "walkSpeed", 0.0),
                VsJson.getDouble(sm, "rangedWeaponsAcc", 0.0),
                VsJson.getDouble(sm, "rangedWeaponsSpeed", 0.0),
                VsJson.getDouble(sm, "healingeffectivness", 0.0),
                VsJson.getDouble(sm, "hungerrate", 0.0)
        );
    }

    public static void setStatModifiers(JsonObject root, StatModifiers spec) {
        if (root == null) return;
        if (spec == null) {
            JsonObject attrs = VsJson.getObject(root, "attributes");
            if (attrs != null) {
                attrs.remove("statModifiers");
                VsJson.removeIfEmpty(root, "attributes");
            }
            return;
        }
        JsonObject attrs = VsJson.getOrCreateObject(root, "attributes");
        JsonObject sm = VsJson.getOrCreateObject(attrs, "statModifiers");
        setOrRemoveZero(sm, "rangedWeaponsAcc", spec.rangedWeaponsAcc());
        setOrRemoveZero(sm, "rangedWeaponsSpeed", spec.rangedWeaponsSpeed());
        setOrRemoveZero(sm, "walkSpeed", spec.walkSpeed());
        // Note: exact Vintage Story vanilla key spelling ("healingeffectivness")
        setOrRemoveZero(sm, "healingeffectivness", spec.healingeffectivness());
        setOrRemoveZero(sm, "hungerrate", spec.hungerrate());
        VsJson.removeIfEmpty(attrs, "statModifiers");
        VsJson.removeIfEmpty(root, "attributes");
    }

    // ----- Attachable to Entity -----

    public static AttachableSpec getAttachableToEntity(JsonObject root) {
        JsonObject attrs = VsJson.getObject(root, "attributes");
        JsonObject att = VsJson.getObject(attrs, "attachableToEntity");
        if (att == null) {
            return new AttachableSpec("", "", List.of(), List.of());
        }
        return new AttachableSpec(
                VsJson.getString(att, "categoryCode", ""),
                VsJson.getString(att, "texturePrefixCode", ""),
                VsJson.getStringList(att, "disableElements"),
                VsJson.getStringList(att, "keepElements")
        );
    }

    public static void setAttachableToEntity(JsonObject root, AttachableSpec spec) {
        if (root == null) return;
        if (spec == null || spec.isEmpty()) {
            JsonObject attrs = VsJson.getObject(root, "attributes");
            if (attrs != null) {
                JsonObject att = VsJson.getObject(attrs, "attachableToEntity");
                if (att != null) {
                    att.remove("categoryCode");
                    att.remove("texturePrefixCode");
                    att.remove("disableElements");
                    att.remove("keepElements");
                    VsJson.removeIfEmpty(attrs, "attachableToEntity");
                }
                VsJson.removeIfEmpty(root, "attributes");
            }
            return;
        }
        JsonObject attrs = VsJson.getOrCreateObject(root, "attributes");
        JsonObject att = VsJson.getOrCreateObject(attrs, "attachableToEntity");
        VsJson.setOrRemoveString(att, "categoryCode", spec.categoryCode());
        VsJson.setOrRemoveString(att, "texturePrefixCode", spec.texturePrefixCode());
        VsJson.setStringList(att, "disableElements", spec.disableElements());
        VsJson.setStringList(att, "keepElements", spec.keepElements());
        VsJson.removeIfEmpty(attrs, "attachableToEntity");
        VsJson.removeIfEmpty(root, "attributes");
    }

    // ----- Internal Helpers -----

    private static void setAttrBool(JsonObject root, String key, boolean enabled) {
        if (root == null) return;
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

    private static void setOrRemoveZero(JsonObject obj, String key, double val) {
        if (Math.abs(val) < 1e-6) {
            obj.remove(key);
        } else {
            obj.addProperty(key, VsJson.round3(val));
        }
    }

    private static double[] readDoublePair(JsonObject obj, String key, double[] fallback) {
        JsonArray arr = VsJson.getArray(obj, key);
        if (arr == null || arr.size() < 2) {
            return fallback;
        }
        try {
            double a = arr.get(0).getAsDouble();
            double b = arr.get(1).getAsDouble();
            return new double[]{a, b};
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private static void writeDoublePair(JsonObject obj, String key, double[] pair) {
        if (pair == null || pair.length < 2) {
            obj.remove(key);
            return;
        }
        JsonArray arr = new JsonArray();
        arr.add(VsJson.round3(pair[0]));
        arr.add(VsJson.round3(pair[1]));
        obj.add(key, arr);
    }

    private static double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }

    public static List<String> parseCommaList(String text) {
        if (text == null || text.isBlank()) {
            return Collections.emptyList();
        }
        List<String> out = new ArrayList<>();
        for (String part : text.split(",")) {
            String t = part.trim();
            if (!t.isEmpty()) {
                out.add(t);
            }
        }
        return out;
    }

    public static String formatCommaList(List<String> items) {
        if (items == null || items.isEmpty()) {
            return "";
        }
        return String.join(", ", items);
    }
}
