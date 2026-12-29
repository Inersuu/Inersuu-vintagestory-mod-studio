package at.vintagestory.modelcreator.modstudio.world;

import at.vintagestory.modelcreator.modstudio.json.VsJson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Lossless Vintage Story 1.22 advanced worldgen document supporting:
 * <ul>
 *     <li>{@code worldgen/treegen/*.json} ({@link Kind#TREEGEN})</li>
 *     <li>{@code worldgen/treengenproperties.json} ({@link Kind#TREEGEN_PROPERTIES})</li>
 *     <li>{@code worldgen/schematics/**&#47;*.json} ({@link Kind#SCHEMATIC})</li>
 *     <li>{@code worldgen/structures.json} ({@link Kind#STRUCTURES})</li>
 *     <li>{@code worldgen/storystructures.json} ({@link Kind#STORY_STRUCTURES})</li>
 *     <li>{@code worldgen/villages.json} ({@link Kind#VILLAGES})</li>
 *     <li>{@code worldgen/tileddungeons.json} ({@link Kind#TILED_DUNGEONS})</li>
 *     <li>{@code worldgen/landforms.json} ({@link Kind#LANDFORMS})</li>
 *     <li>{@code worldgen/geologicprovinces.json} ({@link Kind#GEOLOGIC_PROVINCES})</li>
 *     <li>{@code worldgen/rockstrata.json} ({@link Kind#ROCK_STRATA})</li>
 *     <li>{@code worldgen/blocklayers.json} ({@link Kind#BLOCK_LAYERS})</li>
 *     <li>{@code worldgen/global.json} ({@link Kind#GLOBAL})</li>
 *     <li>Any other {@code worldgen/**&#47;*.json} ({@link Kind#GENERIC_WORLDGEN})</li>
 * </ul>
 * Preserves every unknown root/nested field and original key casing during round-trip edits.
 */
public class TreeStructureWorldDocument {

    public enum Kind {
        TREEGEN,
        TREEGEN_PROPERTIES,
        SCHEMATIC,
        STRUCTURES,
        STORY_STRUCTURES,
        VILLAGES,
        TILED_DUNGEONS,
        LANDFORMS,
        GEOLOGIC_PROVINCES,
        ROCK_STRATA,
        BLOCK_LAYERS,
        GLOBAL,
        GENERIC_WORLDGEN
    }

    /**
     * Vintage Story NatFloat representation ({@code dist}, {@code avg}, {@code var}).
     */
    public record NatFloatSpec(String dist, double avg, double var) {
    }

    /**
     * Weighted schematic reference entry inside {@code villages.json -> villageTypes[].schematics[]}.
     */
    public record VillageSchematicRef(String path, double weight, Integer minQuantity, Integer maxQuantity) {
    }

    private Kind kind;
    private JsonElement rootElement;
    private Path filePath;
    private int selectedIndex = 0;
    private boolean useSecondaryArray = false;

    public TreeStructureWorldDocument(Kind kind) {
        this(kind, new JsonObject(), null);
    }

    public TreeStructureWorldDocument(Kind kind, JsonElement rootElement, Path filePath) {
        this.kind = kind != null ? kind : Kind.GENERIC_WORLDGEN;
        this.rootElement = (rootElement == null || rootElement.isJsonNull()) ? new JsonObject() : rootElement;
        this.filePath = filePath;
        clampSelectedIndex();
    }

    // ===== Kind Detection & Loading =====

    public static Kind detectKind(Path path) {
        return detectKind(path, null);
    }

    public static Kind detectKind(Path path, JsonElement json) {
        if (path != null) {
            String norm = path.toString().replace('\\', '/').toLowerCase(Locale.ROOT);
            String fileName = path.getFileName() != null
                    ? path.getFileName().toString().toLowerCase(Locale.ROOT)
                    : "";

            if (norm.contains("/treegen/") || norm.startsWith("treegen/")) {
                return Kind.TREEGEN;
            }
            if (norm.contains("/schematics/") || norm.startsWith("schematics/")) {
                return Kind.SCHEMATIC;
            }
            if ("treengenproperties.json".equals(fileName) || "treegenproperties.json".equals(fileName)) {
                return Kind.TREEGEN_PROPERTIES;
            }
            if ("storystructures.json".equals(fileName)) {
                return Kind.STORY_STRUCTURES;
            }
            if ("structures.json".equals(fileName)) {
                return Kind.STRUCTURES;
            }
            if ("villages.json".equals(fileName)) {
                return Kind.VILLAGES;
            }
            if ("tileddungeons.json".equals(fileName)) {
                return Kind.TILED_DUNGEONS;
            }
            if ("landforms.json".equals(fileName)) {
                return Kind.LANDFORMS;
            }
            if ("geologicprovinces.json".equals(fileName)) {
                return Kind.GEOLOGIC_PROVINCES;
            }
            if ("rockstrata.json".equals(fileName)) {
                return Kind.ROCK_STRATA;
            }
            if ("blocklayers.json".equals(fileName)) {
                return Kind.BLOCK_LAYERS;
            }
            if ("global.json".equals(fileName)) {
                return Kind.GLOBAL;
            }
        }

        if (json != null && json.isJsonObject()) {
            JsonObject obj = json.getAsJsonObject();
            if (hasKeyCI(obj, "SizeX") && hasKeyCI(obj, "SizeY") && hasKeyCI(obj, "BlockCodes")) {
                return Kind.SCHEMATIC;
            }
            if (hasKeyCI(obj, "treeBlocks") || hasKeyCI(obj, "trunks") || hasKeyCI(obj, "treeWorldPropertyCode")) {
                return Kind.TREEGEN;
            }
            if (hasKeyCI(obj, "treegens") || hasKeyCI(obj, "shrubgens")) {
                return Kind.TREEGEN_PROPERTIES;
            }
            if (hasKeyCI(obj, "villageTypes")) {
                return Kind.VILLAGES;
            }
            if (hasKeyCI(obj, "dungeons")) {
                return Kind.TILED_DUNGEONS;
            }
            if (hasKeyCI(obj, "blocklayers")) {
                return Kind.BLOCK_LAYERS;
            }
            if (hasKeyCI(obj, "defaultRockCode") || hasKeyCI(obj, "waterBlockCode") || hasKeyCI(obj, "mantleBlockCode")) {
                return Kind.GLOBAL;
            }
            if (hasKeyCI(obj, "structures")) {
                JsonArray arr = getArrayCI(obj, "structures");
                if (arr != null && !arr.isEmpty() && arr.get(0).isJsonObject()) {
                    JsonObject first = arr.get(0).getAsJsonObject();
                    String group = getStringCI(first, "group", "");
                    if ("storystructure".equalsIgnoreCase(group)
                            || hasKeyCI(first, "dependsOnStructure")
                            || hasKeyCI(first, "minSpawnDistX")) {
                        return Kind.STORY_STRUCTURES;
                    }
                }
                return Kind.STRUCTURES;
            }
            if (hasKeyCI(obj, "variants")) {
                String code = getStringCI(obj, "code", "").toLowerCase(Locale.ROOT);
                if ("landforms".equals(code)) return Kind.LANDFORMS;
                if ("geologicprovinces".equals(code)) return Kind.GEOLOGIC_PROVINCES;
                if ("rockstrata".equals(code)) return Kind.ROCK_STRATA;
                JsonArray variants = getArrayCI(obj, "variants");
                if (variants != null && !variants.isEmpty() && variants.get(0).isJsonObject()) {
                    JsonObject first = variants.get(0).getAsJsonObject();
                    if (hasKeyCI(first, "terrainOctaves")) return Kind.LANDFORMS;
                    if (hasKeyCI(first, "rockstrata")) return Kind.GEOLOGIC_PROVINCES;
                    if (hasKeyCI(first, "blockcode") && hasKeyCI(first, "rockGroup")) return Kind.ROCK_STRATA;
                }
            }
        }
        return Kind.GENERIC_WORLDGEN;
    }

    public static TreeStructureWorldDocument load(Path path) throws IOException {
        JsonElement el = VsJson.read(path);
        Kind detected = detectKind(path, el);
        return new TreeStructureWorldDocument(detected, el, path);
    }

    public static TreeStructureWorldDocument load(Path path, Kind explicitKind) throws IOException {
        JsonElement el = VsJson.read(path);
        Kind resolved = explicitKind != null ? explicitKind : detectKind(path, el);
        return new TreeStructureWorldDocument(resolved, el, path);
    }

    public void save(Path target) throws IOException {
        VsJson.write(target, rootElement);
        this.filePath = target;
    }

    // ===== Core Accessors =====

    public Kind getKind() {
        return kind;
    }

    public void setKind(Kind kind) {
        this.kind = kind != null ? kind : Kind.GENERIC_WORLDGEN;
        clampSelectedIndex();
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
        if (rootElement != null && rootElement.isJsonObject()) {
            return rootElement.getAsJsonObject();
        }
        return null;
    }

    private JsonObject ensureRootObject() {
        if (rootElement == null || !rootElement.isJsonObject()) {
            rootElement = new JsonObject();
        }
        return rootElement.getAsJsonObject();
    }

    public String toPrettyJson() {
        return VsJson.formatPretty(rootElement);
    }

    public void replaceFromJson(String jsonText) {
        JsonElement parsed = VsJson.parse(jsonText);
        if (parsed == null || parsed.isJsonNull()) {
            throw new IllegalArgumentException("JSON cannot be empty");
        }
        if (!parsed.isJsonObject() && !parsed.isJsonArray()) {
            throw new IllegalArgumentException("Worldgen JSON root must be an object or array");
        }
        this.rootElement = parsed;
        clampSelectedIndex();
    }

    // ===== Universal Collection Navigation =====

    public boolean isUsingSecondaryArray() {
        return useSecondaryArray;
    }

    public void setUseSecondaryArray(boolean useSecondaryArray) {
        this.useSecondaryArray = useSecondaryArray;
        this.selectedIndex = 0;
        clampSelectedIndex();
    }

    public String getEntryArrayKey() {
        return switch (kind) {
            case STRUCTURES, STORY_STRUCTURES -> "structures";
            case VILLAGES -> "villageTypes";
            case TILED_DUNGEONS -> "dungeons";
            case LANDFORMS, GEOLOGIC_PROVINCES, ROCK_STRATA -> "variants";
            case BLOCK_LAYERS -> "blocklayers";
            case TREEGEN_PROPERTIES -> useSecondaryArray ? "shrubgens" : "treegens";
            default -> null;
        };
    }

    public JsonArray getEntriesArray() {
        if (rootElement != null && rootElement.isJsonArray()) {
            return rootElement.getAsJsonArray();
        }
        String key = getEntryArrayKey();
        if (key == null) {
            return null;
        }
        return getArrayCI(getRootObject(), key);
    }

    private JsonArray getOrCreateEntriesArray() {
        if (rootElement != null && rootElement.isJsonArray()) {
            return rootElement.getAsJsonArray();
        }
        String key = getEntryArrayKey();
        if (key == null) {
            return null;
        }
        JsonObject root = ensureRootObject();
        String actualKey = findKeyCI(root, key);
        String targetKey = actualKey != null ? actualKey : key;
        JsonElement existing = root.get(targetKey);
        if (existing != null && existing.isJsonArray()) {
            return existing.getAsJsonArray();
        }
        JsonArray created = new JsonArray();
        root.add(targetKey, created);
        return created;
    }

    public int getEntryCount() {
        JsonArray arr = getEntriesArray();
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

    public int getSelectedIndex() {
        return selectedIndex;
    }

    public void setSelectedIndex(int index) {
        int count = getEntryCount();
        if (count <= 0) {
            this.selectedIndex = 0;
        } else {
            this.selectedIndex = Math.max(0, Math.min(index, count - 1));
        }
    }

    private void clampSelectedIndex() {
        setSelectedIndex(selectedIndex);
    }

    public JsonObject getEntryAt(int index) {
        JsonArray arr = getEntriesArray();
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

    public JsonObject getActiveEntry() {
        if (getEntryArrayKey() == null && rootElement != null && rootElement.isJsonObject()) {
            return rootElement.getAsJsonObject();
        }
        JsonObject active = getEntryAt(selectedIndex);
        if (active != null) {
            return active;
        }
        JsonArray arr = getOrCreateEntriesArray();
        if (arr == null) {
            return ensureRootObject();
        }
        JsonObject created = createStubEntryForKind();
        arr.add(created);
        selectedIndex = Math.max(0, getEntryCount() - 1);
        return created;
    }

    public String getEntryLabel(int index) {
        JsonObject obj = getEntryAt(index);
        if (obj == null) {
            return "#" + (index + 1);
        }
        String primary = switch (kind) {
            case ROCK_STRATA -> getStringCI(obj, "blockcode", "");
            case BLOCK_LAYERS -> {
                String name = getStringCI(obj, "name", "");
                String id = getStringCI(obj, "id", "");
                yield !name.isBlank() ? name : id;
            }
            case TREEGEN_PROPERTIES -> getStringCI(obj, "Generator", "");
            default -> {
                String code = getStringCI(obj, "code", "");
                String name = getStringCI(obj, "name", "");
                if (!code.isBlank() && !name.isBlank() && !code.equalsIgnoreCase(name)) {
                    yield code + " (" + name + ")";
                }
                yield !code.isBlank() ? code : name;
            }
        };
        return primary.isBlank() ? "#" + (index + 1) : "#" + (index + 1) + " — " + primary;
    }

    public int addEntry() {
        JsonArray arr = getOrCreateEntriesArray();
        if (arr == null) {
            return -1;
        }
        arr.add(createStubEntryForKind());
        selectedIndex = getEntryCount() - 1;
        return selectedIndex;
    }

    public int duplicateSelectedEntry() {
        JsonArray arr = getOrCreateEntriesArray();
        JsonObject active = getEntryAt(selectedIndex);
        if (arr == null || active == null) {
            return -1;
        }
        JsonObject copy = active.deepCopy();
        String codeKey = findKeyCI(copy, "code");
        if (codeKey != null) {
            String base = VsJson.getString(copy, codeKey, "entry");
            copy.addProperty(codeKey, base + "-copy");
        }
        arr.add(copy);
        selectedIndex = getEntryCount() - 1;
        return selectedIndex;
    }

    public boolean removeSelectedEntry() {
        JsonArray arr = getEntriesArray();
        if (arr == null || getEntryCount() <= 1) {
            return false;
        }
        int objIdx = 0;
        for (int i = 0; i < arr.size(); i++) {
            JsonElement el = arr.get(i);
            if (el != null && el.isJsonObject()) {
                if (objIdx == selectedIndex) {
                    arr.remove(i);
                    clampSelectedIndex();
                    return true;
                }
                objIdx++;
            }
        }
        return false;
    }

    private JsonObject createStubEntryForKind() {
        JsonObject obj = new JsonObject();
        switch (kind) {
            case STRUCTURES -> {
                obj.addProperty("code", "custom-ruin");
                obj.addProperty("name", "Custom Ruin");
                obj.addProperty("chance", 0.5);
                obj.addProperty("placement", "surface");
                JsonArray schems = new JsonArray();
                schems.add("surface/custom/*");
                obj.add("schematics", schems);
                obj.addProperty("offsetY", -1);
            }
            case STORY_STRUCTURES -> {
                obj.addProperty("code", "custom-story-site");
                obj.addProperty("group", "storystructure");
                obj.addProperty("name", "Custom Story Site");
                JsonArray schems = new JsonArray();
                schems.add("story/customsite");
                obj.add("schematics", schems);
                obj.addProperty("buildProtected", true);
                obj.addProperty("placement", "surface");
                obj.addProperty("dependsOnStructure", "spawn");
                obj.addProperty("minSpawnDistX", 1000);
                obj.addProperty("maxSpawnDistX", 2000);
                obj.addProperty("minSpawnDistZ", 1000);
                obj.addProperty("maxSpawnDistZ", 2000);
                obj.addProperty("requireLandform", "veryflat");
                obj.addProperty("landformRadius", 200);
            }
            case VILLAGES -> {
                obj.addProperty("code", "custom-village");
                obj.addProperty("chance", 0.05);
                obj.addProperty("generator", "LooselyGrouped");
                JsonObject qty = new JsonObject();
                qty.addProperty("avg", 4);
                qty.addProperty("var", 2);
                qty.addProperty("dist", "InvExp");
                obj.add("quantityStructures", qty);
                JsonArray schems = new JsonArray();
                JsonObject ref = new JsonObject();
                ref.addProperty("path", "surface/housetiny/*");
                ref.addProperty("weight", 50);
                schems.add(ref);
                obj.add("schematics", schems);
                obj.addProperty("rockTypeRemapGroup", "standard");
            }
            case TILED_DUNGEONS -> {
                obj.addProperty("worldgen", true);
                obj.addProperty("code", "custom-dungeon");
                obj.addProperty("start", "customdungeon/shaft/bottom1");
                obj.addProperty("surface", "customdungeon/shaft/top1");
                obj.addProperty("surfaceConnectorName", "shaft");
                obj.addProperty("rockTypeRemapGroup", "underground");
                obj.addProperty("minSpawnDistance", 1000);
                obj.addProperty("surfaceYOffset", -3);
                obj.addProperty("MinDepth", 20);
                obj.addProperty("MaxDepth", 40);
                obj.addProperty("chance", 1.0);
                obj.addProperty("minTiles", 6);
                obj.addProperty("maxTiles", 12);
                obj.add("tiles", new JsonArray());
            }
            case LANDFORMS -> {
                obj.addProperty("code", "customlandform");
                obj.addProperty("hexcolor", "#79E02E");
                obj.addProperty("weight", 5);
                setDoubleArray(obj, "terrainOctaves", List.of(1.0, 1.0, 0.5, 0.25, 0.1, 0.1, 0.1, 0.05, 0.0));
                setDoubleArray(obj, "terrainOctaveThresholds", List.of(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0));
                setDoubleArray(obj, "terrainYKeyPositions", List.of(0.41, 0.52));
                setDoubleArray(obj, "terrainYKeyThresholds", List.of(1.0, 0.0));
            }
            case GEOLOGIC_PROVINCES -> {
                obj.addProperty("code", "customprovince");
                obj.addProperty("hexcolor", "#90C0E9");
                obj.addProperty("weight", 40);
                JsonObject strata = new JsonObject();
                JsonObject sed = new JsonObject();
                sed.addProperty("maxThickness", 30);
                JsonObject met = new JsonObject();
                met.addProperty("maxThickness", 10);
                JsonObject ign = new JsonObject();
                ign.addProperty("maxThickness", 255);
                strata.add("Sedimentary", sed);
                strata.add("Metamorphic", met);
                strata.add("Igneous", ign);
                obj.add("rockstrata", strata);
            }
            case ROCK_STRATA -> {
                obj.addProperty("blockcode", "rock-granite");
                setDoubleArray(obj, "amplitudes", List.of(4.0, 2.0, 1.0));
                setDoubleArray(obj, "thresholds", List.of(2.2, 1.1, 0.5));
                setDoubleArray(obj, "frequencies", List.of(0.05, 0.1, 0.2));
                obj.addProperty("genDir", "TopDown");
                obj.addProperty("rockGroup", "Sedimentary");
            }
            case BLOCK_LAYERS -> {
                obj.addProperty("name", "Custom Layer");
                obj.addProperty("id", "customlayer");
                obj.addProperty("blockCode", "soil-medium-normal");
                obj.addProperty("minFertility", 0.2);
                obj.addProperty("minTemp", -10);
                obj.addProperty("minRain", 0.1);
                obj.addProperty("maxY", 0.85);
            }
            case TREEGEN_PROPERTIES -> {
                obj.addProperty("Generator", "englishoak");
                obj.addProperty("Weight", 50);
                obj.addProperty("MinTemp", 2);
                obj.addProperty("MaxTemp", 22);
                obj.addProperty("MinRain", 90);
                obj.addProperty("MaxRain", 200);
                obj.addProperty("MinFert", 50);
                obj.addProperty("MaxFert", 255);
                obj.addProperty("MinForest", 20);
                obj.addProperty("MaxForest", 255);
                obj.addProperty("MinHeight", 0.0);
                obj.addProperty("MaxHeight", 0.75);
            }
            default -> obj.addProperty("code", "entry");
        }
        return obj;
    }

    // =========================================================================
    // 1. TreeGen Accessors (worldgen/treegen/*.json)
    // =========================================================================

    public String getTreeWorldPropertyCode() {
        return getStringCI(getRootObject(), "treeWorldPropertyCode", "");
    }

    public void setTreeWorldPropertyCode(String code) {
        setOrRemoveStringCI(ensureRootObject(), "treeWorldPropertyCode", code);
    }

    public boolean isTropical() {
        return getBooleanCI(getRootObject(), "isTropical", false);
    }

    public void setTropical(boolean tropical) {
        JsonObject root = ensureRootObject();
        if (!tropical && !hasKeyCI(root, "isTropical")) {
            return;
        }
        setBooleanCI(root, "isTropical", tropical);
    }

    public double getSizeMultiplier() {
        return getDoubleCI(getRootObject(), "sizeMultiplier", 1.0);
    }

    public void setSizeMultiplier(double sizeMultiplier) {
        setDoubleCI(ensureRootObject(), "sizeMultiplier", VsJson.round3(Math.max(0.01, sizeMultiplier)));
    }

    public Double getSizeVar() {
        return getDoubleNullableCI(getRootObject(), "sizeVar");
    }

    public void setSizeVar(Double sizeVar) {
        JsonObject root = ensureRootObject();
        if (sizeVar == null) {
            removeCI(root, "sizeVar");
        } else {
            setDoubleCI(root, "sizeVar", VsJson.round3(Math.max(0.0, sizeVar)));
        }
    }

    public int getYOffset() {
        return getIntCI(getRootObject(), "yOffset", 0);
    }

    public void setYOffset(int yOffset) {
        JsonObject root = ensureRootObject();
        if (yOffset == 0 && !hasKeyCI(root, "yOffset")) {
            return;
        }
        setIntCI(root, "yOffset", yOffset);
    }

    public JsonObject getTreeBlocks() {
        return getObjectCI(getRootObject(), "treeBlocks");
    }

    private JsonObject getOrCreateTreeBlocks() {
        return getOrCreateObjectCI(ensureRootObject(), "treeBlocks");
    }

    public String getLogBlockCode() {
        return getStringCI(getTreeBlocks(), "logBlockCode", "");
    }

    public void setLogBlockCode(String code) {
        setOrRemoveStringCI(getOrCreateTreeBlocks(), "logBlockCode", code);
    }

    public String getOtherLogBlockCode() {
        return getStringCI(getTreeBlocks(), "otherLogBlockCode", "");
    }

    public void setOtherLogBlockCode(String code) {
        setOrRemoveStringCI(getOrCreateTreeBlocks(), "otherLogBlockCode", code);
    }

    public double getOtherLogChance() {
        return getDoubleCI(getTreeBlocks(), "otherLogChance", 0.0);
    }

    public void setOtherLogChance(double chance) {
        JsonObject tb = getOrCreateTreeBlocks();
        double clamped = VsJson.round3(Math.max(0.0, Math.min(1.0, chance)));
        if (clamped <= 0.0 && getOtherLogBlockCode().isBlank()) {
            removeCI(tb, "otherLogChance");
        } else {
            setDoubleCI(tb, "otherLogChance", clamped);
        }
    }

    public String getLeavesBlockCode() {
        return getStringCI(getTreeBlocks(), "leavesBlockCode", "");
    }

    public void setLeavesBlockCode(String code) {
        setOrRemoveStringCI(getOrCreateTreeBlocks(), "leavesBlockCode", code);
    }

    public String getLeavesBranchyBlockCode() {
        return getStringCI(getTreeBlocks(), "leavesBranchyBlockCode", "");
    }

    public void setLeavesBranchyBlockCode(String code) {
        setOrRemoveStringCI(getOrCreateTreeBlocks(), "leavesBranchyBlockCode", code);
    }

    public String getVinesBlockCode() {
        return getStringCI(getTreeBlocks(), "vinesBlockCode", "");
    }

    public void setVinesBlockCode(String code) {
        setOrRemoveStringCI(getOrCreateTreeBlocks(), "vinesBlockCode", code);
    }

    public String getVinesEndBlockCode() {
        return getStringCI(getTreeBlocks(), "vinesEndBlockCode", "");
    }

    public void setVinesEndBlockCode(String code) {
        setOrRemoveStringCI(getOrCreateTreeBlocks(), "vinesEndBlockCode", code);
    }

    public String getMossDecorCode() {
        return getStringCI(getTreeBlocks(), "mossDecorCode", "");
    }

    public void setMossDecorCode(String code) {
        setOrRemoveStringCI(getOrCreateTreeBlocks(), "mossDecorCode", code);
    }

    public String getTrunkSegmentBase() {
        return getStringCI(getTreeBlocks(), "trunkSegmentBase", "");
    }

    public void setTrunkSegmentBase(String code) {
        setOrRemoveStringCI(getOrCreateTreeBlocks(), "trunkSegmentBase", code);
    }

    public List<String> getTrunkSegmentVariants() {
        JsonObject tb = getTreeBlocks();
        if (tb == null) return List.of();
        String key = findKeyCI(tb, "trunkSegmentVariants");
        return key != null ? VsJson.getStringList(tb, key) : List.of();
    }

    public void setTrunkSegmentVariants(List<String> variants) {
        JsonObject tb = getOrCreateTreeBlocks();
        String key = findKeyCI(tb, "trunkSegmentVariants");
        VsJson.setStringList(tb, key != null ? key : "trunkSegmentVariants", variants);
    }

    public int getTrunkCount() {
        return countObjectElements(getArrayCI(getRootObject(), "trunks"));
    }

    public List<JsonObject> getTrunks() {
        return collectObjectElements(getArrayCI(getRootObject(), "trunks"));
    }

    public JsonObject getTrunk(int index) {
        return getObjectElementAt(getArrayCI(getRootObject(), "trunks"), index);
    }

    public int addTrunk() {
        JsonArray arr = getOrCreateArrayCI(ensureRootObject(), "trunks");
        JsonObject trunk = new JsonObject();
        trunk.addProperty("widthloss", 0.08);
        setNatFloat(trunk, "branchStart", null, 0.35, 0.05);
        setNatFloat(trunk, "branchSpacing", null, 0.1, 0.0);
        setNatFloat(trunk, "branchVerticalAngle", null, 1.3, 0.1);
        setNatFloat(trunk, "branchHorizontalAngle", null, 0.0, 3.1415);
        setNatFloat(trunk, "branchWidthMultiplier", null, 0.25, 0.0);
        setNatFloat(trunk, "branchQuantity", null, 4.0, 0.0);
        arr.add(trunk);
        return getTrunkCount() - 1;
    }

    public boolean removeTrunk(int index) {
        return removeObjectElementAt(getArrayCI(getRootObject(), "trunks"), index);
    }

    public int getBranchCount() {
        return countObjectElements(getArrayCI(getRootObject(), "branches"));
    }

    public List<JsonObject> getBranches() {
        return collectObjectElements(getArrayCI(getRootObject(), "branches"));
    }

    public JsonObject getBranch(int index) {
        return getObjectElementAt(getArrayCI(getRootObject(), "branches"), index);
    }

    public int addBranch() {
        JsonArray arr = getOrCreateArrayCI(ensureRootObject(), "branches");
        JsonObject branch = new JsonObject();
        branch.addProperty("widthLoss", 0.06);
        branch.addProperty("gravityDrag", 0.0);
        setNatFloat(branch, "branchStart", null, 0.1, 0.0);
        setNatFloat(branch, "branchSpacing", null, 0.15, 0.0);
        setNatFloat(branch, "branchVerticalAngle", null, 1.2, 0.2);
        setNatFloat(branch, "branchHorizontalAngle", null, 0.0, 3.1415);
        setNatFloat(branch, "branchQuantity", null, 1.0, 0.0);
        setNatFloat(branch, "branchWidthMultiplier", null, 0.5, 0.0);
        arr.add(branch);
        return getBranchCount() - 1;
    }

    public boolean removeBranch(int index) {
        return removeObjectElementAt(getArrayCI(getRootObject(), "branches"), index);
    }

    // ===== Shared NatFloat & Double Array Helpers =====

    public static NatFloatSpec getNatFloat(
            JsonObject parent,
            String key,
            String defaultDist,
            double defaultAvg,
            double defaultVar
    ) {
        JsonObject nf = getObjectCI(parent, key);
        if (nf == null) {
            return new NatFloatSpec(defaultDist != null ? defaultDist : "", defaultAvg, defaultVar);
        }
        String dist = getStringCI(nf, "dist", defaultDist != null ? defaultDist : "");
        double avg = getDoubleCI(nf, "avg", defaultAvg);
        double var = getDoubleCI(nf, "var", defaultVar);
        return new NatFloatSpec(dist, avg, var);
    }

    public static void setNatFloat(JsonObject parent, String key, String dist, double avg, double var) {
        if (parent == null || key == null || key.isBlank()) {
            return;
        }
        JsonObject nf = getOrCreateObjectCI(parent, key);
        if (dist == null || dist.isBlank()) {
            removeCI(nf, "dist");
        } else {
            setOrRemoveStringCI(nf, "dist", dist);
        }
        setDoubleCI(nf, "avg", VsJson.round3(avg));
        setDoubleCI(nf, "var", VsJson.round3(Math.max(0.0, var)));
    }

    public static List<Double> getDoubleArray(JsonObject obj, String key) {
        List<Double> out = new ArrayList<>();
        JsonArray arr = getArrayCI(obj, key);
        if (arr != null) {
            for (JsonElement el : arr) {
                if (el != null && el.isJsonPrimitive()) {
                    try {
                        out.add(el.getAsDouble());
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
        }
        return out;
    }

    public static void setDoubleArray(JsonObject obj, String key, List<Double> values) {
        if (obj == null || key == null || key.isBlank()) {
            return;
        }
        String actualKey = findKeyCI(obj, key);
        String targetKey = actualKey != null ? actualKey : key;
        if (values == null || values.isEmpty()) {
            obj.remove(targetKey);
            return;
        }
        JsonArray arr = new JsonArray();
        for (Double v : values) {
            if (v != null && Double.isFinite(v)) {
                arr.add(VsJson.round3(v));
            }
        }
        obj.add(targetKey, arr);
    }

    // =========================================================================
    // 2. Schematic Accessors (worldgen/schematics/**/*.json)
    // =========================================================================

    public String getSchematicGameVersion() {
        return getStringCI(getRootObject(), "GameVersion", "");
    }

    public void setSchematicGameVersion(String version) {
        setOrRemoveStringCI(ensureRootObject(), "GameVersion", version);
    }

    public int getSchematicSizeX() {
        return Math.max(0, getIntCI(getRootObject(), "SizeX", 0));
    }

    public int getSchematicSizeY() {
        return Math.max(0, getIntCI(getRootObject(), "SizeY", 0));
    }

    public int getSchematicSizeZ() {
        return Math.max(0, getIntCI(getRootObject(), "SizeZ", 0));
    }

    public int getSchematicReplaceMode() {
        return getIntCI(getRootObject(), "ReplaceMode", 2);
    }

    public void setSchematicReplaceMode(int mode) {
        setIntCI(ensureRootObject(), "ReplaceMode", mode);
    }

    public int getSchematicEntranceRotation() {
        return getIntCI(getRootObject(), "EntranceRotation", -1);
    }

    public void setSchematicEntranceRotation(int rotation) {
        setIntCI(ensureRootObject(), "EntranceRotation", rotation);
    }

    public int getSchematicBlockCount() {
        JsonArray indices = getArrayCI(getRootObject(), "Indices");
        if (indices != null) {
            return indices.size();
        }
        JsonArray blockIds = getArrayCI(getRootObject(), "BlockIds");
        return blockIds != null ? blockIds.size() : 0;
    }

    public int getSchematicBlockEntityCount() {
        JsonObject be = getObjectCI(getRootObject(), "BlockEntities");
        return be != null ? be.size() : 0;
    }

    public int getSchematicEntityCount() {
        JsonArray entities = getArrayCI(getRootObject(), "Entities");
        return entities != null ? entities.size() : 0;
    }

    public int getSchematicDecorCount() {
        JsonArray decors = getArrayCI(getRootObject(), "DecorIndices");
        return decors != null ? decors.size() : 0;
    }

    public Map<Integer, String> getSchematicBlockCodes() {
        return readIdCodeMap(getObjectCI(getRootObject(), "BlockCodes"));
    }

    public Map<Integer, String> getSchematicItemCodes() {
        return readIdCodeMap(getObjectCI(getRootObject(), "ItemCodes"));
    }

    public Map<Integer, Integer> getSchematicBlockUsageCounts() {
        Map<Integer, Integer> counts = new LinkedHashMap<>();
        JsonArray blockIds = getArrayCI(getRootObject(), "BlockIds");
        if (blockIds == null) {
            return counts;
        }
        for (JsonElement el : blockIds) {
            if (el != null && el.isJsonPrimitive()) {
                try {
                    int id = el.getAsInt();
                    counts.merge(id, 1, Integer::sum);
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return counts;
    }

    public boolean replaceSchematicBlockCode(int blockId, String newBlockCode) {
        if (newBlockCode == null || newBlockCode.isBlank()) {
            return false;
        }
        JsonObject blockCodes = getObjectCI(getRootObject(), "BlockCodes");
        if (blockCodes == null) {
            return false;
        }
        String key = String.valueOf(blockId);
        if (!blockCodes.has(key)) {
            return false;
        }
        blockCodes.addProperty(key, newBlockCode.trim());
        return true;
    }

    public int replaceSchematicBlockCodeByName(String oldCode, String newCode) {
        if (oldCode == null || newCode == null || newCode.isBlank()) {
            return 0;
        }
        JsonObject blockCodes = getObjectCI(getRootObject(), "BlockCodes");
        if (blockCodes == null) {
            return 0;
        }
        int updated = 0;
        for (String key : new ArrayList<>(blockCodes.keySet())) {
            String cur = VsJson.getString(blockCodes, key, "");
            if (cur.equals(oldCode.trim())) {
                blockCodes.addProperty(key, newCode.trim());
                updated++;
            }
        }
        return updated;
    }

    public boolean replaceSchematicItemCode(int itemId, String newItemCode) {
        if (newItemCode == null || newItemCode.isBlank()) {
            return false;
        }
        JsonObject itemCodes = getObjectCI(getRootObject(), "ItemCodes");
        if (itemCodes == null) {
            return false;
        }
        String key = String.valueOf(itemId);
        if (!itemCodes.has(key)) {
            return false;
        }
        itemCodes.addProperty(key, newItemCode.trim());
        return true;
    }

    /**
     * Decodes a 2D horizontal slice {@code [sizeX][sizeZ]} at height {@code y} from Vintage Story's packed
     * {@code Indices} and {@code BlockIds} arrays ({@code x = idx & 0x3FF}, {@code z = (idx >> 10) & 0x3FF},
     * {@code y = (idx >> 20) & 0x3FF}). Empty cells hold {@code -1}.
     */
    public int[][] getSchematicSlice(int y) {
        int sx = Math.min(getSchematicSizeX(), 512);
        int sz = Math.min(getSchematicSizeZ(), 512);
        int[][] grid = new int[sx][sz];
        for (int x = 0; x < sx; x++) {
            for (int z = 0; z < sz; z++) {
                grid[x][z] = -1;
            }
        }
        if (sx <= 0 || sz <= 0 || y < 0 || y >= getSchematicSizeY()) {
            return grid;
        }
        JsonArray indices = getArrayCI(getRootObject(), "Indices");
        JsonArray blockIds = getArrayCI(getRootObject(), "BlockIds");
        if (indices == null || blockIds == null) {
            return grid;
        }
        int len = Math.min(indices.size(), blockIds.size());
        for (int i = 0; i < len; i++) {
            JsonElement idxEl = indices.get(i);
            JsonElement idEl = blockIds.get(i);
            if (idxEl == null || !idxEl.isJsonPrimitive() || idEl == null || !idEl.isJsonPrimitive()) {
                continue;
            }
            try {
                long packed = idxEl.getAsLong();
                int py = (int) ((packed >> 20) & 0x3FFL);
                if (py != y) {
                    continue;
                }
                int px = (int) (packed & 0x3FFL);
                int pz = (int) ((packed >> 10) & 0x3FFL);
                if (px >= 0 && px < sx && pz >= 0 && pz < sz) {
                    grid[px][pz] = idEl.getAsInt();
                }
            } catch (NumberFormatException ignored) {
            }
        }
        return grid;
    }

    private static Map<Integer, String> readIdCodeMap(JsonObject obj) {
        Map<Integer, String> map = new TreeMap<>();
        if (obj == null) {
            return map;
        }
        for (Map.Entry<String, JsonElement> entry : obj.entrySet()) {
            if (entry.getValue() != null && entry.getValue().isJsonPrimitive()) {
                try {
                    int id = Integer.parseInt(entry.getKey().trim());
                    map.put(id, entry.getValue().getAsString());
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return map;
    }

    // =========================================================================
    // 3. Structures / StoryStructures / Villages / TiledDungeons Accessors
    // =========================================================================

    public double getChanceMultiplier() {
        return getDoubleCI(getRootObject(), "chanceMultiplier", 1.0);
    }

    public void setChanceMultiplier(double chanceMultiplier) {
        setDoubleCI(ensureRootObject(), "chanceMultiplier", VsJson.round3(Math.max(0.0, chanceMultiplier)));
    }

    public int getMinDistance() {
        return getIntCI(getRootObject(), "minDistance", 1500);
    }

    public void setMinDistance(int minDistance) {
        setIntCI(ensureRootObject(), "minDistance", Math.max(0, minDistance));
    }

    public int getStoryStructMinDistance() {
        return getIntCI(getRootObject(), "storyStructMinDistance", 1000);
    }

    public void setStoryStructMinDistance(int minDistance) {
        setIntCI(ensureRootObject(), "storyStructMinDistance", Math.max(0, minDistance));
    }

    public String getEntryCode() {
        return getStringCI(getActiveEntry(), "code", "");
    }

    public void setEntryCode(String code) {
        setOrRemoveStringCI(getActiveEntry(), "code", code);
    }

    public String getEntryName() {
        return getStringCI(getActiveEntry(), "name", "");
    }

    public void setEntryName(String name) {
        setOrRemoveStringCI(getActiveEntry(), "name", name);
    }

    public String getEntryGroup() {
        return getStringCI(getActiveEntry(), "group", "");
    }

    public void setEntryGroup(String group) {
        setOrRemoveStringCI(getActiveEntry(), "group", group);
    }

    public double getEntryChance() {
        return getDoubleCI(getActiveEntry(), "chance", 0.5);
    }

    public void setEntryChance(double chance) {
        setDoubleCI(getActiveEntry(), "chance", VsJson.round3(Math.max(0.0, chance)));
    }

    public String getEntryPlacement() {
        return getStringCI(getActiveEntry(), "placement", "surface");
    }

    public void setEntryPlacement(String placement) {
        setOrRemoveStringCI(getActiveEntry(), "placement", placement);
    }

    public int getEntryOffsetY() {
        return getIntCI(getActiveEntry(), "offsetY", 0);
    }

    public void setEntryOffsetY(int offsetY) {
        JsonObject active = getActiveEntry();
        if (offsetY == 0 && !hasKeyCI(active, "offsetY")) {
            return;
        }
        setIntCI(active, "offsetY", offsetY);
    }

    public int getEntryMinGroupDistance() {
        return getIntCI(getActiveEntry(), "minGroupDistance", 0);
    }

    public void setEntryMinGroupDistance(int dist) {
        JsonObject active = getActiveEntry();
        if (dist <= 0) {
            removeCI(active, "minGroupDistance");
        } else {
            setIntCI(active, "minGroupDistance", dist);
        }
    }

    public String getEntryBuildMode() {
        return getStringCI(getActiveEntry(), "buildMode", "");
    }

    public void setEntryBuildMode(String buildMode) {
        setOrRemoveStringCI(getActiveEntry(), "buildMode", buildMode);
    }

    public String getEntryRockTypeRemapGroup() {
        return getStringCI(getActiveEntry(), "rockTypeRemapGroup", "");
    }

    public void setEntryRockTypeRemapGroup(String group) {
        setOrRemoveStringCI(getActiveEntry(), "rockTypeRemapGroup", group);
    }

    public String getEntryWoodTypeRemapGroup() {
        return getStringCI(getActiveEntry(), "woodTypeRemapGroup", "");
    }

    public void setEntryWoodTypeRemapGroup(String group) {
        setOrRemoveStringCI(getActiveEntry(), "woodTypeRemapGroup", group);
    }

    public Double getEntryMinTemp() {
        return getDoubleNullableCI(getActiveEntry(), "minTemp");
    }

    public void setEntryMinTemp(Double val) {
        setOrRemoveDoubleCI(getActiveEntry(), "minTemp", val);
    }

    public Double getEntryMaxTemp() {
        return getDoubleNullableCI(getActiveEntry(), "maxTemp");
    }

    public void setEntryMaxTemp(Double val) {
        setOrRemoveDoubleCI(getActiveEntry(), "maxTemp", val);
    }

    public Double getEntryMinRain() {
        return getDoubleNullableCI(getActiveEntry(), "minRain");
    }

    public void setEntryMinRain(Double val) {
        setOrRemoveDoubleCI(getActiveEntry(), "minRain", val);
    }

    public Double getEntryMaxRain() {
        return getDoubleNullableCI(getActiveEntry(), "maxRain");
    }

    public void setEntryMaxRain(Double val) {
        setOrRemoveDoubleCI(getActiveEntry(), "maxRain", val);
    }

    public Double getEntryMinForest() {
        return getDoubleNullableCI(getActiveEntry(), "minForest");
    }

    public void setEntryMinForest(Double val) {
        setOrRemoveDoubleCI(getActiveEntry(), "minForest", val);
    }

    public Double getEntryMaxForest() {
        return getDoubleNullableCI(getActiveEntry(), "maxForest");
    }

    public void setEntryMaxForest(Double val) {
        setOrRemoveDoubleCI(getActiveEntry(), "maxForest", val);
    }

    public boolean isEntrySuppressRivulets() {
        return getBooleanCI(getActiveEntry(), "suppressRivulets", false);
    }

    public void setEntrySuppressRivulets(boolean suppress) {
        setOptionalBooleanCI(getActiveEntry(), "suppressRivulets", suppress);
    }

    public boolean isEntrySuppressTrees() {
        JsonObject active = getActiveEntry();
        if (hasKeyCI(active, "suppressTreesAndShrubs")) {
            return getBooleanCI(active, "suppressTreesAndShrubs", false);
        }
        return getBooleanCI(active, "suppressTrees", false);
    }

    public void setEntrySuppressTrees(boolean suppress) {
        JsonObject active = getActiveEntry();
        String key = hasKeyCI(active, "suppressTreesAndShrubs") ? "suppressTreesAndShrubs" : "suppressTrees";
        setOptionalBooleanCI(active, key, suppress);
    }

    public boolean isEntryBuildProtected() {
        return getBooleanCI(getActiveEntry(), "buildProtected", false);
    }

    public void setEntryBuildProtected(boolean buildProtected) {
        setOptionalBooleanCI(getActiveEntry(), "buildProtected", buildProtected);
    }

    public boolean isEntryPostPass() {
        return getBooleanCI(getActiveEntry(), "postPass", false);
    }

    public void setEntryPostPass(boolean postPass) {
        setOptionalBooleanCI(getActiveEntry(), "postPass", postPass);
    }

    public List<String> getEntrySchematics() {
        List<String> out = new ArrayList<>();
        JsonArray arr = getArrayCI(getActiveEntry(), "schematics");
        if (arr == null) {
            return out;
        }
        for (JsonElement el : arr) {
            if (el == null) continue;
            if (el.isJsonPrimitive()) {
                out.add(el.getAsString());
            } else if (el.isJsonObject()) {
                String p = getStringCI(el.getAsJsonObject(), "path", "");
                if (!p.isBlank()) {
                    out.add(p);
                }
            }
        }
        return out;
    }

    public void setEntrySchematics(List<String> schematics) {
        JsonObject active = getActiveEntry();
        String key = findKeyCI(active, "schematics");
        VsJson.setStringList(active, key != null ? key : "schematics", schematics);
    }

    // --- StoryStructure-specific ---

    public String getStoryDependsOnStructure() {
        return getStringCI(getActiveEntry(), "dependsOnStructure", "");
    }

    public void setStoryDependsOnStructure(String dep) {
        setOrRemoveStringCI(getActiveEntry(), "dependsOnStructure", dep);
    }

    public int getStoryMinSpawnDistX() {
        return getIntCI(getActiveEntry(), "minSpawnDistX", 0);
    }

    public void setStoryMinSpawnDistX(int v) {
        setIntCI(getActiveEntry(), "minSpawnDistX", v);
    }

    public int getStoryMaxSpawnDistX() {
        return getIntCI(getActiveEntry(), "maxSpawnDistX", 0);
    }

    public void setStoryMaxSpawnDistX(int v) {
        setIntCI(getActiveEntry(), "maxSpawnDistX", v);
    }

    public int getStoryMinSpawnDistZ() {
        return getIntCI(getActiveEntry(), "minSpawnDistZ", 0);
    }

    public void setStoryMinSpawnDistZ(int v) {
        setIntCI(getActiveEntry(), "minSpawnDistZ", v);
    }

    public int getStoryMaxSpawnDistZ() {
        return getIntCI(getActiveEntry(), "maxSpawnDistZ", 0);
    }

    public void setStoryMaxSpawnDistZ(int v) {
        setIntCI(getActiveEntry(), "maxSpawnDistZ", v);
    }

    public String getStoryRequireLandform() {
        return getStringCI(getActiveEntry(), "requireLandform", "");
    }

    public void setStoryRequireLandform(String landform) {
        setOrRemoveStringCI(getActiveEntry(), "requireLandform", landform);
    }

    public int getStoryLandformRadius() {
        return getIntCI(getActiveEntry(), "landformRadius", 200);
    }

    public void setStoryLandformRadius(int radius) {
        setIntCI(getActiveEntry(), "landformRadius", Math.max(0, radius));
    }

    public String getStoryBuildProtectionName() {
        return getStringCI(getActiveEntry(), "buildProtectionName", "");
    }

    public void setStoryBuildProtectionName(String name) {
        setOrRemoveStringCI(getActiveEntry(), "buildProtectionName", name);
    }

    public String getStoryBuildProtectionDesc() {
        return getStringCI(getActiveEntry(), "buildProtectionDesc", "");
    }

    public void setStoryBuildProtectionDesc(String desc) {
        setOrRemoveStringCI(getActiveEntry(), "buildProtectionDesc", desc);
    }

    // --- Village-specific ---

    public String getVillageGenerator() {
        return getStringCI(getActiveEntry(), "generator", "LooselyGrouped");
    }

    public void setVillageGenerator(String generator) {
        setOrRemoveStringCI(getActiveEntry(), "generator", generator);
    }

    public NatFloatSpec getVillageQuantityStructures() {
        return getNatFloat(getActiveEntry(), "quantityStructures", "InvExp", 4.0, 3.0);
    }

    public void setVillageQuantityStructures(String dist, double avg, double var) {
        setNatFloat(getActiveEntry(), "quantityStructures", dist, avg, var);
    }

    public List<VillageSchematicRef> getVillageSchematics() {
        List<VillageSchematicRef> out = new ArrayList<>();
        JsonArray arr = getArrayCI(getActiveEntry(), "schematics");
        if (arr == null) {
            return out;
        }
        for (JsonElement el : arr) {
            if (el != null && el.isJsonObject()) {
                JsonObject obj = el.getAsJsonObject();
                String path = getStringCI(obj, "path", "");
                double weight = getDoubleCI(obj, "weight", 10.0);
                Integer minQ = getIntNullableCI(obj, "minQuantity");
                Integer maxQ = getIntNullableCI(obj, "maxQuantity");
                out.add(new VillageSchematicRef(path, weight, minQ, maxQ));
            } else if (el != null && el.isJsonPrimitive()) {
                out.add(new VillageSchematicRef(el.getAsString(), 10.0, null, null));
            }
        }
        return out;
    }

    public void setVillageSchematics(List<VillageSchematicRef> refs) {
        JsonObject active = getActiveEntry();
        String key = findKeyCI(active, "schematics");
        String targetKey = key != null ? key : "schematics";
        if (refs == null || refs.isEmpty()) {
            active.remove(targetKey);
            return;
        }
        List<JsonObject> oldObjects = new ArrayList<>();
        JsonArray oldArr = getArrayCI(active, "schematics");
        if (oldArr != null) {
            for (JsonElement el : oldArr) {
                oldObjects.add(el != null && el.isJsonObject() ? el.getAsJsonObject() : null);
            }
        }
        boolean[] consumed = new boolean[oldObjects.size()];

        JsonArray arr = new JsonArray();
        for (int i = 0; i < refs.size(); i++) {
            VillageSchematicRef ref = refs.get(i);
            if (ref == null || ref.path() == null || ref.path().isBlank()) continue;
            String cleanPath = ref.path().trim();

            JsonObject base = null;
            if (i < oldObjects.size() && !consumed[i] && oldObjects.get(i) != null
                    && cleanPath.equals(getStringCI(oldObjects.get(i), "path", ""))) {
                consumed[i] = true;
                base = oldObjects.get(i).deepCopy();
            } else {
                for (int j = 0; j < oldObjects.size(); j++) {
                    if (!consumed[j] && oldObjects.get(j) != null
                            && cleanPath.equals(getStringCI(oldObjects.get(j), "path", ""))) {
                        consumed[j] = true;
                        base = oldObjects.get(j).deepCopy();
                        break;
                    }
                }
            }
            if (base == null) {
                base = new JsonObject();
            }

            setOrRemoveStringCI(base, "path", cleanPath);
            setDoubleCI(base, "weight", VsJson.round3(Math.max(0.0, ref.weight())));
            if (ref.minQuantity() != null) {
                setIntCI(base, "minQuantity", ref.minQuantity());
            } else {
                removeCI(base, "minQuantity");
            }
            if (ref.maxQuantity() != null) {
                setIntCI(base, "maxQuantity", ref.maxQuantity());
            } else {
                removeCI(base, "maxQuantity");
            }
            arr.add(base);
        }
        active.add(targetKey, arr);
    }

    // --- TiledDungeon-specific ---

    public boolean isDungeonWorldgen() {
        return getBooleanCI(getActiveEntry(), "worldgen", true);
    }

    public void setDungeonWorldgen(boolean worldgen) {
        setBooleanCI(getActiveEntry(), "worldgen", worldgen);
    }

    public String getDungeonStart() {
        return getStringCI(getActiveEntry(), "start", "");
    }

    public void setDungeonStart(String start) {
        setOrRemoveStringCI(getActiveEntry(), "start", start);
    }

    public String getDungeonSurface() {
        return getStringCI(getActiveEntry(), "surface", "");
    }

    public void setDungeonSurface(String surface) {
        setOrRemoveStringCI(getActiveEntry(), "surface", surface);
    }

    public String getDungeonSurfaceConnectorName() {
        return getStringCI(getActiveEntry(), "surfaceConnectorName", "");
    }

    public void setDungeonSurfaceConnectorName(String name) {
        setOrRemoveStringCI(getActiveEntry(), "surfaceConnectorName", name);
    }

    public int getDungeonMinSpawnDistance() {
        return getIntCI(getActiveEntry(), "minSpawnDistance", 1000);
    }

    public void setDungeonMinSpawnDistance(int dist) {
        setIntCI(getActiveEntry(), "minSpawnDistance", Math.max(0, dist));
    }

    public int getDungeonSurfaceYOffset() {
        return getIntCI(getActiveEntry(), "surfaceYOffset", -3);
    }

    public void setDungeonSurfaceYOffset(int offset) {
        setIntCI(getActiveEntry(), "surfaceYOffset", offset);
    }

    public int getDungeonMinDepth() {
        return getIntCI(getActiveEntry(), "MinDepth", 20);
    }

    public void setDungeonMinDepth(int depth) {
        setIntCI(getActiveEntry(), "MinDepth", Math.max(0, depth));
    }

    public int getDungeonMaxDepth() {
        return getIntCI(getActiveEntry(), "MaxDepth", 40);
    }

    public void setDungeonMaxDepth(int depth) {
        setIntCI(getActiveEntry(), "MaxDepth", Math.max(0, depth));
    }

    public int getDungeonMinTiles() {
        return getIntCI(getActiveEntry(), "minTiles", 7);
    }

    public void setDungeonMinTiles(int tiles) {
        setIntCI(getActiveEntry(), "minTiles", Math.max(1, tiles));
    }

    public int getDungeonMaxTiles() {
        return getIntCI(getActiveEntry(), "maxTiles", 12);
    }

    public void setDungeonMaxTiles(int tiles) {
        setIntCI(getActiveEntry(), "maxTiles", Math.max(1, tiles));
    }

    public int getDungeonTileCount() {
        return countObjectElements(getArrayCI(getActiveEntry(), "tiles"));
    }

    // =========================================================================
    // 4. Terrain / Worldgen Config Accessors
    //    (landforms, geologicprovinces, rockstrata, blocklayers, global, treengenproperties)
    // =========================================================================

    public String getRootCode() {
        return getStringCI(getRootObject(), "code", "");
    }

    public void setRootCode(String code) {
        setOrRemoveStringCI(ensureRootObject(), "code", code);
    }

    public String getEntryHexColor() {
        return getStringCI(getActiveEntry(), "hexcolor", "#79E02E");
    }

    public void setEntryHexColor(String hexColor) {
        setOrRemoveStringCI(getActiveEntry(), "hexcolor", hexColor);
    }

    public double getEntryWeight() {
        return getDoubleCI(getActiveEntry(), "weight", 10.0);
    }

    public void setEntryWeight(double weight) {
        setDoubleCI(getActiveEntry(), "weight", VsJson.round3(Math.max(0.0, weight)));
    }

    public boolean isLandformUseClimateMap() {
        return getBooleanCI(getActiveEntry(), "useClimateMap", false);
    }

    public void setLandformUseClimateMap(boolean useClimateMap) {
        setOptionalBooleanCI(getActiveEntry(), "useClimateMap", useClimateMap);
    }

    public Integer getProvinceRockStrataMaxThickness(String group) {
        JsonObject strata = getObjectCI(getActiveEntry(), "rockstrata");
        JsonObject groupObj = getObjectCI(strata, group);
        return getIntNullableCI(groupObj, "maxThickness");
    }

    public void setProvinceRockStrataMaxThickness(String group, Integer maxThickness) {
        if (group == null || group.isBlank()) return;
        JsonObject strata = getOrCreateObjectCI(getActiveEntry(), "rockstrata");
        if (maxThickness == null) {
            removeCI(strata, group);
        } else {
            JsonObject groupObj = getOrCreateObjectCI(strata, group);
            setIntCI(groupObj, "maxThickness", Math.max(0, maxThickness));
        }
    }

    public String getStratumBlockCode() {
        return getStringCI(getActiveEntry(), "blockcode", "");
    }

    public void setStratumBlockCode(String blockCode) {
        setOrRemoveStringCI(getActiveEntry(), "blockcode", blockCode);
    }

    public String getStratumGenDir() {
        return getStringCI(getActiveEntry(), "genDir", "TopDown");
    }

    public void setStratumGenDir(String genDir) {
        setOrRemoveStringCI(getActiveEntry(), "genDir", genDir);
    }

    public String getStratumRockGroup() {
        return getStringCI(getActiveEntry(), "rockGroup", "Sedimentary");
    }

    public void setStratumRockGroup(String rockGroup) {
        setOrRemoveStringCI(getActiveEntry(), "rockGroup", rockGroup);
    }

    // --- BlockLayers ---

    public double getBlockLayerTransitionSize() {
        return getDoubleCI(getRootObject(), "blockLayerTransitionSize", 0.0);
    }

    public void setBlockLayerTransitionSize(double size) {
        setDoubleCI(ensureRootObject(), "blockLayerTransitionSize", VsJson.round3(Math.max(0.0, size)));
    }

    public String getSnowLayerBlockCode() {
        JsonObject snow = getObjectCI(getRootObject(), "snowlayer");
        return getStringCI(snow, "blockCode", "");
    }

    public void setSnowLayerBlockCode(String code) {
        if (code == null || code.isBlank()) {
            JsonObject snow = getObjectCI(getRootObject(), "snowlayer");
            if (snow != null) removeCI(snow, "blockCode");
            return;
        }
        setOrRemoveStringCI(getOrCreateObjectCI(ensureRootObject(), "snowlayer"), "blockCode", code);
    }

    public String getBeachLayerBlockCode() {
        JsonObject beach = getObjectCI(getRootObject(), "beachlayer");
        return getStringCI(beach, "blockCode", "");
    }

    public void setBeachLayerBlockCode(String code) {
        if (code == null || code.isBlank()) {
            JsonObject beach = getObjectCI(getRootObject(), "beachlayer");
            if (beach != null) removeCI(beach, "blockCode");
            return;
        }
        setOrRemoveStringCI(getOrCreateObjectCI(ensureRootObject(), "beachlayer"), "blockCode", code);
    }

    public String getBlockLayerId() {
        return getStringCI(getActiveEntry(), "id", "");
    }

    public void setBlockLayerId(String id) {
        setOrRemoveStringCI(getActiveEntry(), "id", id);
    }

    public String getBlockLayerBlockCode() {
        return getStringCI(getActiveEntry(), "blockCode", "");
    }

    public void setBlockLayerBlockCode(String blockCode) {
        setOrRemoveStringCI(getActiveEntry(), "blockCode", blockCode);
    }

    public Double getEntryMinFertility() {
        return getDoubleNullableCI(getActiveEntry(), "minFertility");
    }

    public void setEntryMinFertility(Double val) {
        setOrRemoveDoubleCI(getActiveEntry(), "minFertility", val);
    }

    public Double getEntryMaxFertility() {
        return getDoubleNullableCI(getActiveEntry(), "maxFertility");
    }

    public void setEntryMaxFertility(Double val) {
        setOrRemoveDoubleCI(getActiveEntry(), "maxFertility", val);
    }

    public Double getEntryMinY() {
        return getDoubleNullableCI(getActiveEntry(), "minY");
    }

    public void setEntryMinY(Double val) {
        setOrRemoveDoubleCI(getActiveEntry(), "minY", val);
    }

    public Double getEntryMaxY() {
        return getDoubleNullableCI(getActiveEntry(), "maxY");
    }

    public void setEntryMaxY(Double val) {
        setOrRemoveDoubleCI(getActiveEntry(), "maxY", val);
    }

    // --- Global (worldgen/global.json) ---

    public String getGlobalString(String key) {
        return getStringCI(getRootObject(), key, "");
    }

    public void setGlobalString(String key, String value) {
        setOrRemoveStringCI(ensureRootObject(), key, value);
    }

    public double getGlobalDouble(String key, double fallback) {
        return getDoubleCI(getRootObject(), key, fallback);
    }

    public void setGlobalDouble(String key, double value) {
        setDoubleCI(ensureRootObject(), key, VsJson.round3(value));
    }

    // --- TreeGenProperties (worldgen/treengenproperties.json) ---

    public NatFloatSpec getTreesPerChunk() {
        return getNatFloat(getRootObject(), "treesPerChunk", "gaussian", 70.0, 40.0);
    }

    public void setTreesPerChunk(String dist, double avg, double var) {
        setNatFloat(ensureRootObject(), "treesPerChunk", dist, avg, var);
    }

    public NatFloatSpec getShrubsPerChunk() {
        return getNatFloat(getRootObject(), "shrubsPerChunk", "gaussian", 90.0, 40.0);
    }

    public void setShrubsPerChunk(String dist, double avg, double var) {
        setNatFloat(ensureRootObject(), "shrubsPerChunk", dist, avg, var);
    }

    public String getTreeGenPropGenerator() {
        return getStringCI(getActiveEntry(), "Generator", "");
    }

    public void setTreeGenPropGenerator(String generator) {
        setOrRemoveStringCI(getActiveEntry(), "Generator", generator);
    }

    public double getTreeGenPropWeight() {
        return getDoubleCI(getActiveEntry(), "Weight", 50.0);
    }

    public void setTreeGenPropWeight(double weight) {
        setDoubleCI(getActiveEntry(), "Weight", VsJson.round3(Math.max(0.0, weight)));
    }

    // =========================================================================
    // Presets (strictly matching real Vintage Story 1.22 schemas)
    // =========================================================================

    public static TreeStructureWorldDocument createTreePreset() {
        TreeStructureWorldDocument doc = new TreeStructureWorldDocument(Kind.TREEGEN);
        doc.setTreeWorldPropertyCode("englishoak");
        doc.setSizeMultiplier(1.2);

        JsonObject trunk = new JsonObject();
        trunk.addProperty("widthloss", 0.1);
        setNatFloat(trunk, "branchStart", null, 0.3, 0.05);
        setNatFloat(trunk, "branchSpacing", null, 0.0, 0.0);
        setNatFloat(trunk, "branchVerticalAngle", null, 1.32, 0.0);
        setNatFloat(trunk, "branchHorizontalAngle", null, 0.0, 3.1415);
        setNatFloat(trunk, "branchWidthMultiplier", null, 0.1, 0.0);
        JsonObject bwEvolve = new JsonObject();
        bwEvolve.addProperty("transform", "linear");
        bwEvolve.addProperty("factor", 1.4);
        trunk.add("branchWidthMultiplierEvolve", bwEvolve);
        setNatFloat(trunk, "branchQuantity", null, 10.0, 0.0);
        JsonObject bqEvolve = new JsonObject();
        bqEvolve.addProperty("transform", "linear");
        bqEvolve.addProperty("factor", 3.0);
        trunk.add("branchQuantityEvolve", bqEvolve);
        JsonArray trunks = new JsonArray();
        trunks.add(trunk);
        doc.ensureRootObject().add("trunks", trunks);

        JsonObject branch = new JsonObject();
        branch.addProperty("widthLoss", 0.08);
        branch.addProperty("gravityDrag", 0.0);
        setNatFloat(branch, "branchStart", null, 0.0, 0.0);
        setNatFloat(branch, "branchSpacing", null, 0.01, 0.0);
        setNatFloat(branch, "branchVerticalAngle", null, 1.1, 0.2);
        setNatFloat(branch, "branchHorizontalAngle", null, 0.0, 3.1415);
        setNatFloat(branch, "branchQuantity", null, 1.0, 0.0);
        setNatFloat(branch, "branchWidthMultiplier", null, 0.5, 0.0);
        JsonArray branches = new JsonArray();
        branches.add(branch);
        doc.ensureRootObject().add("branches", branches);

        doc.setLogBlockCode("log-grown-oak-ud");
        doc.setLeavesBlockCode("leaves-grown-oak");
        doc.setLeavesBranchyBlockCode("leavesbranchy-grown-oak");
        doc.setVinesBlockCode("wildvine-section-north");
        doc.setVinesEndBlockCode("wildvine-end-north");
        doc.setMossDecorCode("attachingplant-spottymoss");
        return doc;
    }

    public static TreeStructureWorldDocument createPineTreePreset() {
        TreeStructureWorldDocument doc = new TreeStructureWorldDocument(Kind.TREEGEN);
        doc.setTreeWorldPropertyCode("baldcypress");
        doc.setSizeMultiplier(1.0);

        JsonObject trunk = new JsonObject();
        trunk.addProperty("widthloss", 0.06);
        setNatFloat(trunk, "dieAt", null, 0.001, 0.0);
        setNatFloat(trunk, "branchStart", "gaussian", 0.3, 0.05);
        setNatFloat(trunk, "branchSpacing", null, 0.1, 0.005);
        setNatFloat(trunk, "branchVerticalAngle", "gaussian", 1.2, 0.1);
        setNatFloat(trunk, "branchHorizontalAngle", null, 0.0, 3.1415);
        setNatFloat(trunk, "branchWidthMultiplier", null, 0.1, 0.0);
        setNatFloat(trunk, "branchQuantity", null, 0.5, 0.0);
        JsonArray trunks = new JsonArray();
        trunks.add(trunk);
        doc.ensureRootObject().add("trunks", trunks);

        JsonObject branch = new JsonObject();
        branch.addProperty("widthLoss", 0.03);
        branch.addProperty("gravityDrag", 0.12);
        setNatFloat(branch, "branchStart", null, 0.95, 0.0);
        setNatFloat(branch, "branchSpacing", null, 0.5, 0.0);
        setNatFloat(branch, "branchVerticalAngle", null, 1.57, 0.5);
        setNatFloat(branch, "branchHorizontalAngle", null, 0.0, 3.1415);
        setNatFloat(branch, "branchQuantity", null, 1.0, 0.0);
        setNatFloat(branch, "branchWidthMultiplier", null, 0.4, 0.0);
        JsonArray branches = new JsonArray();
        branches.add(branch);
        doc.ensureRootObject().add("branches", branches);

        doc.setLogBlockCode("log-grown-pine-ud");
        doc.setOtherLogBlockCode("log-resin-pine-ud");
        doc.setOtherLogChance(0.01);
        doc.setLeavesBlockCode("leaves-grown-pine");
        doc.setLeavesBranchyBlockCode("leavesbranchy-grown-pine");
        doc.setVinesBlockCode("wildvine-section-north");
        doc.setVinesEndBlockCode("wildvine-end-north");
        doc.setMossDecorCode("attachingplant-spottymoss");
        return doc;
    }

    public static TreeStructureWorldDocument createTropicalTreePreset() {
        TreeStructureWorldDocument doc = new TreeStructureWorldDocument(Kind.TREEGEN);
        doc.setTreeWorldPropertyCode("vineykapok");
        doc.setTropical(true);
        doc.setSizeMultiplier(1.0);

        JsonObject trunk = new JsonObject();
        trunk.addProperty("widthloss", 0.06);
        setNatFloat(trunk, "dieAt", null, 0.002, 0.0);
        setNatFloat(trunk, "branchStart", null, 0.5, 0.05);
        setNatFloat(trunk, "branchSpacing", null, 0.0, 0.0);
        setNatFloat(trunk, "branchVerticalAngle", null, 1.6, 0.1);
        setNatFloat(trunk, "branchHorizontalAngle", null, 0.0, 3.1415);
        setNatFloat(trunk, "branchWidthMultiplier", null, 1.0, 0.0);
        setNatFloat(trunk, "branchQuantity", null, 10.0, 0.0);
        trunk.addProperty("branchWidthLossMul", 0.5);
        JsonArray trunks = new JsonArray();
        trunks.add(trunk);
        doc.ensureRootObject().add("trunks", trunks);

        JsonObject branch = new JsonObject();
        branch.addProperty("widthLoss", 0.06);
        branch.addProperty("gravityDrag", 0.0);
        setNatFloat(branch, "dieAt", null, 0.002, 0.0);
        setNatFloat(branch, "branchStart", null, 0.2, 0.1);
        setNatFloat(branch, "branchSpacing", null, 0.4, 0.0);
        setNatFloat(branch, "branchVerticalAngle", "gaussian", 1.2, 0.2);
        setNatFloat(branch, "branchHorizontalAngle", "inversegaussian", 0.0, 3.1415);
        setNatFloat(branch, "branchQuantity", null, 6.0, 0.0);
        setNatFloat(branch, "branchWidthMultiplier", null, 0.8, 0.0);
        JsonArray branches = new JsonArray();
        branches.add(branch);
        doc.ensureRootObject().add("branches", branches);

        doc.setLogBlockCode("log-grown-kapok-ud");
        doc.setLeavesBlockCode("leaves-grown-kapok");
        doc.setLeavesBranchyBlockCode("leavesbranchy-grown-kapok");
        doc.setVinesBlockCode("wildvine-tropical-section-north");
        doc.setVinesEndBlockCode("wildvine-tropical-end-north");
        doc.setMossDecorCode("attachingplant-spottymoss");
        return doc;
    }

    public static TreeStructureWorldDocument createTreeGenPropertiesPreset() {
        TreeStructureWorldDocument doc = new TreeStructureWorldDocument(Kind.TREEGEN_PROPERTIES);
        doc.setTreesPerChunk("gaussian", 70.0, 40.0);
        doc.setShrubsPerChunk("gaussian", 90.0, 40.0);
        doc.setGlobalString("vinesBlockGenerator", "wildvine-section-north");
        doc.setGlobalString("vinesBlockCodeEnd", "wildvine-end-north");
        doc.setGlobalDouble("vinesMinRain", 0.5);
        doc.setGlobalDouble("vinesMinTemp", 15.0);
        doc.addEntry();

        // Also include an initial shrubgen entry
        doc.setUseSecondaryArray(true);
        doc.addEntry();
        doc.setTreeGenPropGenerator("dwarfbirch");
        doc.setTreeGenPropWeight(100.0);
        doc.setUseSecondaryArray(false);
        return doc;
    }

    public static TreeStructureWorldDocument createSchematicStub() {
        TreeStructureWorldDocument doc = new TreeStructureWorldDocument(Kind.SCHEMATIC);
        JsonObject root = doc.ensureRootObject();
        root.addProperty("GameVersion", "1.22.0");
        root.addProperty("SizeX", 3);
        root.addProperty("SizeY", 3);
        root.addProperty("SizeZ", 3);

        JsonObject blockCodes = new JsonObject();
        blockCodes.addProperty("1", "game:cobblestone-granite");
        blockCodes.addProperty("2", "game:planks-oak-ns");
        root.add("BlockCodes", blockCodes);
        root.add("ItemCodes", new JsonObject());

        // 3x3 base floor at y=0 (cobblestone) + 4 corner pillars at y=1 (planks)
        JsonArray indices = new JsonArray();
        JsonArray blockIds = new JsonArray();
        for (int x = 0; x < 3; x++) {
            for (int z = 0; z < 3; z++) {
                int idx = x | (z << 10);
                indices.add(idx);
                blockIds.add(1);
            }
        }
        int[][] corners = {{0, 0}, {2, 0}, {0, 2}, {2, 2}};
        for (int[] c : corners) {
            int idx = c[0] | (c[1] << 10) | (1 << 20);
            indices.add(idx);
            blockIds.add(2);
        }
        root.add("Indices", indices);
        root.add("BlockIds", blockIds);
        root.add("DecorIndices", new JsonArray());
        root.add("DecorIds", new JsonArray());
        root.add("BlockEntities", new JsonObject());
        root.add("Entities", new JsonArray());
        root.addProperty("ReplaceMode", 2);
        root.addProperty("EntranceRotation", -1);
        return doc;
    }

    public static TreeStructureWorldDocument createStructurePreset() {
        TreeStructureWorldDocument doc = new TreeStructureWorldDocument(Kind.STRUCTURES);
        doc.setChanceMultiplier(0.46);
        doc.addEntry();
        doc.setEntryCode("custom-surface-ruin");
        doc.setEntryName("Custom surface ruin");
        doc.setEntryChance(1.0);
        doc.setEntryPlacement("surface");
        doc.setEntrySchematics(List.of("surface/custom/*"));
        doc.setEntryRockTypeRemapGroup("standard");
        doc.setEntryMinTemp(-5.0);
        doc.setEntryMaxTemp(28.0);
        doc.setEntryOffsetY(-2);
        return doc;
    }

    public static TreeStructureWorldDocument createStoryStructurePreset() {
        TreeStructureWorldDocument doc = new TreeStructureWorldDocument(Kind.STORY_STRUCTURES);
        doc.addEntry();
        doc.setEntryCode("custom-sanctuary");
        doc.setEntryGroup("storystructure");
        doc.setEntryName("Custom Sanctuary");
        doc.setEntrySchematics(List.of("story/sanctuary"));
        doc.setEntryBuildProtected(true);
        doc.setStoryBuildProtectionName("custommessage-sacred");
        doc.setStoryBuildProtectionDesc("Custom Sanctuary");
        doc.setEntryPlacement("surface");
        doc.setStoryDependsOnStructure("spawn");
        doc.setStoryMinSpawnDistX(1500);
        doc.setStoryMaxSpawnDistX(3000);
        doc.setStoryMinSpawnDistZ(1500);
        doc.setStoryMaxSpawnDistZ(3000);
        doc.setStoryRequireLandform("veryflat");
        doc.setStoryLandformRadius(200);
        return doc;
    }

    public static TreeStructureWorldDocument createVillagePreset() {
        TreeStructureWorldDocument doc = new TreeStructureWorldDocument(Kind.VILLAGES);
        doc.setChanceMultiplier(0.05);
        doc.addEntry();
        doc.setEntryCode("custom-hamlet");
        doc.setEntryChance(0.08);
        doc.setVillageGenerator("LooselyGrouped");
        doc.setVillageQuantityStructures("InvExp", 4.0, 2.0);
        doc.setVillageSchematics(List.of(
                new VillageSchematicRef("surface/housetiny/*", 50.0, null, null),
                new VillageSchematicRef("surface/housesmall/*", 40.0, null, 2),
                new VillageSchematicRef("surface/housemedium/*", 25.0, null, 1)
        ));
        doc.setEntryRockTypeRemapGroup("standard");
        return doc;
    }

    public static TreeStructureWorldDocument createTiledDungeonPreset() {
        TreeStructureWorldDocument doc = new TreeStructureWorldDocument(Kind.TILED_DUNGEONS);
        doc.setMinDistance(1500);
        doc.setStoryStructMinDistance(1000);
        doc.addEntry();
        return doc;
    }

    public static TreeStructureWorldDocument createLandformPreset() {
        TreeStructureWorldDocument doc = new TreeStructureWorldDocument(Kind.LANDFORMS);
        doc.setRootCode("landforms");
        doc.addEntry();
        doc.setEntryCode("rolling-hills");
        doc.setEntryHexColor("#79E02E");
        doc.setEntryWeight(8.0);
        return doc;
    }

    public static TreeStructureWorldDocument createGeologicProvincePreset() {
        TreeStructureWorldDocument doc = new TreeStructureWorldDocument(Kind.GEOLOGIC_PROVINCES);
        doc.setRootCode("geologicprovinces");
        doc.addEntry();
        doc.setEntryCode("custom-platform");
        doc.setEntryHexColor("#EEA1DC");
        doc.setEntryWeight(100.0);
        return doc;
    }

    public static TreeStructureWorldDocument createRockStrataPreset() {
        TreeStructureWorldDocument doc = new TreeStructureWorldDocument(Kind.ROCK_STRATA);
        doc.setRootCode("rockstrata");
        doc.addEntry();
        doc.setStratumBlockCode("rock-sandstone");
        doc.setStratumGenDir("TopDown");
        doc.setStratumRockGroup("Sedimentary");
        return doc;
    }

    public static TreeStructureWorldDocument createBlockLayersPreset() {
        TreeStructureWorldDocument doc = new TreeStructureWorldDocument(Kind.BLOCK_LAYERS);
        doc.setBlockLayerTransitionSize(0.0);
        doc.setSnowLayerBlockCode("snowlayer-1");
        doc.setBeachLayerBlockCode("sand-{rocktype}");
        doc.addEntry();
        return doc;
    }

    public static TreeStructureWorldDocument createGlobalPreset() {
        TreeStructureWorldDocument doc = new TreeStructureWorldDocument(Kind.GLOBAL);
        doc.setGlobalString("saltwaterBlockCode", "saltwater-still-7");
        doc.setGlobalString("waterBlockCode", "water-still-7");
        doc.setGlobalString("waterRapidsBlockCode", "rapidwater-still-7");
        doc.setGlobalDouble("waterRapidsChance", 0.025);
        doc.setGlobalString("lakeIceBlockCode", "lakeice");
        doc.setGlobalString("basaltBlockCode", "rock-basalt");
        doc.setGlobalString("lavaBlockCode", "lava-still-7");
        doc.setGlobalString("mantleBlockCode", "mantle");
        doc.setGlobalString("defaultRockCode", "rock-granite");
        doc.setGlobalDouble("neutralCreatureSpawnMultiplier", 1.0);
        doc.setGlobalString("metaFillerBlockCode", "meta-filler");
        doc.setGlobalString("metaPathwayBlockCode", "meta-pathway");
        doc.setGlobalString("metaUndergroundBlockCode", "meta-underground");
        doc.setGlobalString("metaAbovegroundBlockCode", "meta-aboveground");
        doc.setGlobalString("spottyMossDecorCode", "attachingplant-spottymoss");
        return doc;
    }

    // =========================================================================
    // Case-Insensitive Lossless JSON Helpers (public static for UI reuse)
    // =========================================================================

    public static String findKeyCI(JsonObject obj, String key) {
        if (obj == null || key == null) {
            return null;
        }
        if (obj.has(key)) {
            return key;
        }
        for (String k : obj.keySet()) {
            if (k.equalsIgnoreCase(key)) {
                return k;
            }
        }
        return null;
    }

    public static boolean hasKeyCI(JsonObject obj, String key) {
        return findKeyCI(obj, key) != null;
    }

    public static String getStringCI(JsonObject obj, String key, String fallback) {
        String k = findKeyCI(obj, key);
        return k != null ? VsJson.getString(obj, k, fallback) : fallback;
    }

    public static void setOrRemoveStringCI(JsonObject obj, String key, String value) {
        if (obj == null || key == null) return;
        String k = findKeyCI(obj, key);
        VsJson.setOrRemoveString(obj, k != null ? k : key, value);
    }

    public static int getIntCI(JsonObject obj, String key, int fallback) {
        String k = findKeyCI(obj, key);
        return k != null ? VsJson.getInt(obj, k, fallback) : fallback;
    }

    public static Integer getIntNullableCI(JsonObject obj, String key) {
        String k = findKeyCI(obj, key);
        return k != null ? VsJson.getInt(obj, k) : null;
    }

    public static void setIntCI(JsonObject obj, String key, int value) {
        if (obj == null || key == null) return;
        String k = findKeyCI(obj, key);
        obj.addProperty(k != null ? k : key, value);
    }

    public static double getDoubleCI(JsonObject obj, String key, double fallback) {
        String k = findKeyCI(obj, key);
        return k != null ? VsJson.getDouble(obj, k, fallback) : fallback;
    }

    public static Double getDoubleNullableCI(JsonObject obj, String key) {
        String k = findKeyCI(obj, key);
        return k != null ? VsJson.getDouble(obj, k) : null;
    }

    public static void setDoubleCI(JsonObject obj, String key, double value) {
        if (obj == null || key == null) return;
        String k = findKeyCI(obj, key);
        obj.addProperty(k != null ? k : key, value);
    }

    public static void setOrRemoveDoubleCI(JsonObject obj, String key, Double value) {
        if (obj == null || key == null) return;
        String k = findKeyCI(obj, key);
        String target = k != null ? k : key;
        if (value == null || !Double.isFinite(value)) {
            obj.remove(target);
        } else {
            obj.addProperty(target, VsJson.round3(value));
        }
    }

    public static boolean getBooleanCI(JsonObject obj, String key, boolean fallback) {
        String k = findKeyCI(obj, key);
        return k != null ? VsJson.getBoolean(obj, k, fallback) : fallback;
    }

    public static void setBooleanCI(JsonObject obj, String key, boolean value) {
        if (obj == null || key == null) return;
        String k = findKeyCI(obj, key);
        obj.addProperty(k != null ? k : key, value);
    }

    public static void setOptionalBooleanCI(JsonObject obj, String key, boolean value) {
        if (obj == null || key == null) return;
        String k = findKeyCI(obj, key);
        if (!value && k == null) {
            return;
        }
        obj.addProperty(k != null ? k : key, value);
    }

    public static void removeCI(JsonObject obj, String key) {
        if (obj == null || key == null) return;
        String k = findKeyCI(obj, key);
        if (k != null) {
            obj.remove(k);
        }
    }

    public static JsonObject getObjectCI(JsonObject obj, String key) {
        String k = findKeyCI(obj, key);
        return k != null ? VsJson.getObject(obj, k) : null;
    }

    public static JsonObject getOrCreateObjectCI(JsonObject obj, String key) {
        String k = findKeyCI(obj, key);
        return VsJson.getOrCreateObject(obj, k != null ? k : key);
    }

    public static JsonArray getArrayCI(JsonObject obj, String key) {
        String k = findKeyCI(obj, key);
        return k != null ? VsJson.getArray(obj, k) : null;
    }

    public static JsonArray getOrCreateArrayCI(JsonObject obj, String key) {
        String k = findKeyCI(obj, key);
        String target = k != null ? k : key;
        JsonElement el = obj.get(target);
        if (el != null && el.isJsonArray()) {
            return el.getAsJsonArray();
        }
        JsonArray created = new JsonArray();
        obj.add(target, created);
        return created;
    }

    private static int countObjectElements(JsonArray arr) {
        if (arr == null) return 0;
        int count = 0;
        for (JsonElement el : arr) {
            if (el != null && el.isJsonObject()) count++;
        }
        return count;
    }

    private static List<JsonObject> collectObjectElements(JsonArray arr) {
        List<JsonObject> list = new ArrayList<>();
        if (arr == null) return list;
        for (JsonElement el : arr) {
            if (el != null && el.isJsonObject()) {
                list.add(el.getAsJsonObject());
            }
        }
        return list;
    }

    private static JsonObject getObjectElementAt(JsonArray arr, int index) {
        if (arr == null || index < 0) return null;
        int idx = 0;
        for (JsonElement el : arr) {
            if (el != null && el.isJsonObject()) {
                if (idx == index) return el.getAsJsonObject();
                idx++;
            }
        }
        return null;
    }

    private static boolean removeObjectElementAt(JsonArray arr, int index) {
        if (arr == null || index < 0) return false;
        int idx = 0;
        for (int i = 0; i < arr.size(); i++) {
            JsonElement el = arr.get(i);
            if (el != null && el.isJsonObject()) {
                if (idx == index) {
                    arr.remove(i);
                    return true;
                }
                idx++;
            }
        }
        return false;
    }
}
