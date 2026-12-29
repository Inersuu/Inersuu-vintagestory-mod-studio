package at.vintagestory.modelcreator.modstudio.climate;

import at.vintagestory.modelcreator.modstudio.json.VsJson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;

import java.awt.Color;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Lossless Vintage Story Weather, Climate &amp; Color configuration document supporting:
 * <ul>
 *     <li>{@code assets/<domain>/config/weatherpatterns/*.json} (JSON array)</li>
 *     <li>{@code assets/<domain>/config/weatherevents/*.json} (JSON array)</li>
 *     <li>{@code assets/<domain>/config/windpatterns/*.json} (JSON array)</li>
 *     <li>{@code assets/<domain>/config/weather.json} (JSON object)</li>
 *     <li>{@code assets/<domain>/config/riftweather.json} (JSON object with {@code patterns} array)</li>
 *     <li>{@code assets/<domain>/config/colormaps.json} (JSON array, also tolerates single JSON object)</li>
 *     <li>{@code assets/<domain>/config/colorpresets.json} (JSON object map of presetName -&gt; key -&gt; 0xAARRGGBB)</li>
 * </ul>
 * Preserves unknown fields and original root container structures during round-trip edits.
 */
public class WeatherClimateDocument {

    public enum Kind {
        WEATHER_PATTERN("weatherpatterns/custompattern.json", "weatherpatterns", true),
        WEATHER_EVENT("weatherevents/customevent.json", "weatherevents", true),
        WIND_PATTERN("windpatterns/customwind.json", "windpatterns", true),
        WEATHER_CONFIG("weather.json", "", false),
        RIFT_WEATHER("riftweather.json", "", false),
        COLOR_MAPS("colormaps.json", "", true),
        COLOR_PRESETS("colorpresets.json", "", false);

        private final String defaultRelativeConfigPath;
        private final String configSubFolder;
        private final boolean arrayRoot;

        Kind(String defaultRelativeConfigPath, String configSubFolder, boolean arrayRoot) {
            this.defaultRelativeConfigPath = defaultRelativeConfigPath;
            this.configSubFolder = configSubFolder;
            this.arrayRoot = arrayRoot;
        }

        public String getDefaultRelativeConfigPath() {
            return defaultRelativeConfigPath;
        }

        public String getConfigSubFolder() {
            return configSubFolder;
        }

        public boolean isArrayRoot() {
            return arrayRoot;
        }
    }

    public record NatFloat(double avg, double var, String dist) {
        public NatFloat(double avg, double var) {
            this(avg, var, "");
        }
    }

    public record NoiseSpec(List<Double> amplitudes, List<Double> frequencies) {
        public NoiseSpec {
            amplitudes = amplitudes == null ? List.of() : List.copyOf(amplitudes);
            frequencies = frequencies == null ? List.of() : List.copyOf(frequencies);
        }

        public boolean isEmpty() {
            return amplitudes.isEmpty() && frequencies.isEmpty();
        }
    }

    private final Kind kind;
    private JsonElement rootElement;
    private int selectedIndex = 0;
    private Path filePath;

    public WeatherClimateDocument(Kind kind) {
        this.kind = kind != null ? kind : Kind.WEATHER_PATTERN;
        this.rootElement = createDefaultRoot(this.kind);
    }

    private WeatherClimateDocument(Kind kind, JsonElement rootElement, Path filePath) {
        this.kind = kind != null ? kind : Kind.WEATHER_PATTERN;
        this.filePath = filePath;
        setRootElementInternal(rootElement);
    }

    private static JsonElement createDefaultRoot(Kind kind) {
        return switch (kind) {
            case WEATHER_PATTERN, WEATHER_EVENT, WIND_PATTERN, COLOR_MAPS -> {
                JsonArray arr = new JsonArray();
                arr.add(new JsonObject());
                yield arr;
            }
            case WEATHER_CONFIG -> {
                JsonObject obj = new JsonObject();
                obj.add("snowLayerBlockCodes", new JsonArray());
                obj.add("rainOverlayPattern", new JsonObject());
                yield obj;
            }
            case RIFT_WEATHER -> {
                JsonObject obj = new JsonObject();
                JsonArray arr = new JsonArray();
                arr.add(new JsonObject());
                obj.add("patterns", arr);
                yield obj;
            }
            case COLOR_PRESETS -> {
                JsonObject obj = new JsonObject();
                obj.add("preset1", new JsonObject());
                yield obj;
            }
        };
    }

    // ===== Detection, Loading & Parsing =====

    public static Kind detectKind(Path path) {
        if (path == null) {
            return null;
        }
        String norm = path.toString().replace('\\', '/').toLowerCase(Locale.ROOT);
        String fileName = path.getFileName() != null
                ? path.getFileName().toString().toLowerCase(Locale.ROOT)
                : "";

        if (norm.contains("/weatherpatterns/") || norm.startsWith("weatherpatterns/")
                || norm.endsWith("/weatherpatterns") || "weatherpatterns".equals(norm)) {
            return Kind.WEATHER_PATTERN;
        }
        if (norm.contains("/weatherevents/") || norm.startsWith("weatherevents/")
                || norm.endsWith("/weatherevents") || "weatherevents".equals(norm)) {
            return Kind.WEATHER_EVENT;
        }
        if (norm.contains("/windpatterns/") || norm.startsWith("windpatterns/")
                || norm.endsWith("/windpatterns") || "windpatterns".equals(norm)) {
            return Kind.WIND_PATTERN;
        }
        if ("weather.json".equals(fileName)) {
            return Kind.WEATHER_CONFIG;
        }
        if ("riftweather.json".equals(fileName)) {
            return Kind.RIFT_WEATHER;
        }
        if ("colormaps.json".equals(fileName) || fileName.contains("colormap")) {
            return Kind.COLOR_MAPS;
        }
        if ("colorpresets.json".equals(fileName) || fileName.contains("colorpreset")) {
            return Kind.COLOR_PRESETS;
        }
        return null;
    }

    public static Kind detectKindFromJson(JsonElement element) {
        if (element == null || element.isJsonNull()) {
            return Kind.WEATHER_PATTERN;
        }
        if (element.isJsonObject()) {
            JsonObject obj = element.getAsJsonObject();
            if (obj.has("snowLayerBlockCodes") || obj.has("rainOverlayPattern")) {
                return Kind.WEATHER_CONFIG;
            }
            if (obj.has("patterns") && obj.get("patterns").isJsonArray()) {
                return Kind.RIFT_WEATHER;
            }
            if (obj.has("texture") && (obj.has("loadIntoBlockTextureAtlas") || obj.has("padding"))) {
                return Kind.COLOR_MAPS;
            }
            if (looksLikeColorPresets(obj)) {
                return Kind.COLOR_PRESETS;
            }
            if (obj.has("strengthNoise")) {
                return Kind.WIND_PATTERN;
            }
            if (obj.has("lightning") || obj.has("precType")) {
                return Kind.WEATHER_EVENT;
            }
            if (obj.has("clouds") || obj.has("fog") || obj.has("precipitation")) {
                return Kind.WEATHER_PATTERN;
            }
            return Kind.WEATHER_CONFIG;
        }
        if (element.isJsonArray()) {
            JsonArray arr = element.getAsJsonArray();
            for (JsonElement el : arr) {
                if (el != null && el.isJsonObject()) {
                    JsonObject first = el.getAsJsonObject();
                    if (first.has("texture") || first.has("loadIntoBlockTextureAtlas") || first.has("padding")) {
                        return Kind.COLOR_MAPS;
                    }
                    if (first.has("strengthNoise")) {
                        return Kind.WIND_PATTERN;
                    }
                    if (first.has("lightning") || first.has("precType")) {
                        return Kind.WEATHER_EVENT;
                    }
                    if (first.has("clouds") || first.has("fog") || first.has("precipitation")) {
                        return Kind.WEATHER_PATTERN;
                    }
                    if (first.has("strength") && first.has("durationHours")) {
                        return Kind.WIND_PATTERN;
                    }
                    if (first.has("strength") || first.has("particleSize")) {
                        return Kind.WEATHER_EVENT;
                    }
                    break;
                }
            }
            return Kind.WEATHER_PATTERN;
        }
        return Kind.WEATHER_PATTERN;
    }

    private static boolean looksLikeColorPresets(JsonObject obj) {
        if (obj == null || obj.isEmpty()) {
            return false;
        }
        int presetObjects = 0;
        for (Map.Entry<String, JsonElement> entry : obj.entrySet()) {
            if (!entry.getValue().isJsonObject()) {
                return false;
            }
            JsonObject child = entry.getValue().getAsJsonObject();
            if (child.isEmpty()) {
                presetObjects++;
                continue;
            }
            for (Map.Entry<String, JsonElement> colorEntry : child.entrySet()) {
                if (!colorEntry.getValue().isJsonPrimitive()) {
                    return false;
                }
                String v = colorEntry.getValue().getAsString().trim();
                if (parseArgbColor(v) == null) {
                    return false;
                }
            }
            presetObjects++;
        }
        return presetObjects > 0;
    }

    public static WeatherClimateDocument load(Path path) throws IOException {
        JsonElement el = VsJson.read(path);
        Kind detected = detectKind(path);
        if (detected == null) {
            detected = detectKindFromJson(el);
        }
        return new WeatherClimateDocument(detected, el, path);
    }

    public static WeatherClimateDocument load(Path path, Kind kind) throws IOException {
        JsonElement el = VsJson.read(path);
        Kind effectiveKind = kind != null ? kind : (detectKind(path) != null ? detectKind(path) : detectKindFromJson(el));
        return new WeatherClimateDocument(effectiveKind, el, path);
    }

    public static WeatherClimateDocument parse(String jsonText, Kind kind) {
        JsonElement el = VsJson.parse(jsonText);
        Kind effectiveKind = kind != null ? kind : detectKindFromJson(el);
        return new WeatherClimateDocument(effectiveKind, el, null);
    }

    public void save(Path target) throws IOException {
        VsJson.write(target, rootElement);
        this.filePath = target;
    }

    public Kind getKind() {
        return kind;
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

    public String toPrettyJson() {
        return VsJson.formatPretty(rootElement);
    }

    public void replaceFromJson(String jsonText) {
        JsonElement el = VsJson.parse(jsonText);
        if (el == null || el.isJsonNull()) {
            throw new IllegalArgumentException("JSON cannot be empty");
        }
        setRootElementInternal(el);
    }

    private void setRootElementInternal(JsonElement el) {
        if (el == null || el.isJsonNull()) {
            this.rootElement = createDefaultRoot(kind);
            this.selectedIndex = 0;
            return;
        }
        if (kind.isArrayRoot()) {
            if (el.isJsonArray()) {
                this.rootElement = el.getAsJsonArray();
            } else if (el.isJsonObject()) {
                // Losslessly preserve single-object root (e.g., single colormap or pattern object)
                this.rootElement = el.getAsJsonObject();
            } else {
                throw new IllegalArgumentException(kind + " JSON must be an array or object");
            }
        } else {
            if (!el.isJsonObject()) {
                throw new IllegalArgumentException(kind + " JSON must be an object at root");
            }
            this.rootElement = el.getAsJsonObject();
        }
        clampSelectedIndex();
    }

    private void clampSelectedIndex() {
        int count = getEntryCount();
        if (count <= 0) {
            selectedIndex = 0;
        } else {
            selectedIndex = Math.max(0, Math.min(selectedIndex, count - 1));
        }
    }

    // ===== Entry Navigation (Arrays, RiftWeather patterns, ColorPresets) =====

    public int getEntryCount() {
        if (kind == Kind.WEATHER_CONFIG) {
            return 1;
        }
        if (kind == Kind.RIFT_WEATHER) {
            JsonArray arr = getRiftPatternsArray(false);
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
        if (kind == Kind.COLOR_PRESETS) {
            return getPresetNames().size();
        }
        if (rootElement.isJsonObject()) {
            return 1;
        }
        if (rootElement.isJsonArray()) {
            int count = 0;
            for (JsonElement el : rootElement.getAsJsonArray()) {
                if (el != null && el.isJsonObject()) {
                    count++;
                }
            }
            return count;
        }
        return 0;
    }

    public int getSelectedIndex() {
        clampSelectedIndex();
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

    public String getEntryLabel(int index) {
        if (kind == Kind.WEATHER_CONFIG) {
            return "weather.json (rainOverlayPattern)";
        }
        if (kind == Kind.COLOR_PRESETS) {
            List<String> names = getPresetNames();
            if (index >= 0 && index < names.size()) {
                return names.get(index);
            }
            return "#" + (index + 1);
        }
        JsonObject obj = getEntryObjectAt(index);
        if (obj == null) {
            return "#" + (index + 1);
        }
        String code = VsJson.getString(obj, "code", "");
        String name = VsJson.getString(obj, "name", "");
        if (!code.isBlank() && !name.isBlank() && !code.equalsIgnoreCase(name)) {
            return "#" + (index + 1) + " — " + code + " (" + name + ")";
        }
        if (!code.isBlank()) {
            return "#" + (index + 1) + " — " + code;
        }
        if (!name.isBlank()) {
            return "#" + (index + 1) + " — " + name;
        }
        return "#" + (index + 1);
    }

    public JsonObject getEntryObjectAt(int index) {
        if (index < 0) {
            return null;
        }
        if (kind == Kind.WEATHER_CONFIG) {
            return index == 0 ? getRootObject() : null;
        }
        if (kind == Kind.RIFT_WEATHER) {
            JsonArray arr = getRiftPatternsArray(false);
            return getObjectFromArray(arr, index);
        }
        if (kind == Kind.COLOR_PRESETS) {
            List<String> names = getPresetNames();
            if (index < names.size()) {
                return VsJson.getObject(getRootObject(), names.get(index));
            }
            return null;
        }
        if (rootElement.isJsonObject()) {
            return index == 0 ? rootElement.getAsJsonObject() : null;
        }
        if (rootElement.isJsonArray()) {
            return getObjectFromArray(rootElement.getAsJsonArray(), index);
        }
        return null;
    }

    public JsonObject getActiveEntryObject() {
        clampSelectedIndex();
        if (kind == Kind.WEATHER_CONFIG) {
            return getRootObject();
        }
        if (kind == Kind.RIFT_WEATHER) {
            JsonArray arr = getRiftPatternsArray(true);
            JsonObject existing = getObjectFromArray(arr, selectedIndex);
            if (existing != null) {
                return existing;
            }
            JsonObject created = new JsonObject();
            arr.add(created);
            selectedIndex = Math.max(0, getEntryCount() - 1);
            return created;
        }
        if (kind == Kind.COLOR_PRESETS) {
            List<String> names = getPresetNames();
            if (!names.isEmpty() && selectedIndex < names.size()) {
                return VsJson.getOrCreateObject(getRootObject(), names.get(selectedIndex));
            }
            JsonObject created = new JsonObject();
            getRootObject().add("preset1", created);
            selectedIndex = 0;
            return created;
        }
        if (rootElement.isJsonObject()) {
            return rootElement.getAsJsonObject();
        }
        JsonArray arr = rootElement.getAsJsonArray();
        JsonObject existing = getObjectFromArray(arr, selectedIndex);
        if (existing != null) {
            return existing;
        }
        JsonObject created = new JsonObject();
        arr.add(created);
        selectedIndex = Math.max(0, getEntryCount() - 1);
        return created;
    }

    public int addEntry() {
        if (kind == Kind.WEATHER_CONFIG) {
            return 0;
        }
        if (kind == Kind.COLOR_PRESETS) {
            String base = "preset";
            int n = getPresetNames().size() + 1;
            JsonObject root = getRootObject();
            while (root.has(base + n)) {
                n++;
            }
            String name = base + n;
            addPreset(name);
            selectedIndex = getPresetNames().indexOf(name);
            return selectedIndex;
        }
        JsonObject entry = createDefaultEntryObject(kind);
        if (kind == Kind.RIFT_WEATHER) {
            JsonArray arr = getRiftPatternsArray(true);
            arr.add(entry);
            selectedIndex = getEntryCount() - 1;
            return selectedIndex;
        }
        if (rootElement.isJsonObject()) {
            JsonArray arr = new JsonArray();
            arr.add(rootElement.getAsJsonObject());
            arr.add(entry);
            rootElement = arr;
            selectedIndex = 1;
            return selectedIndex;
        }
        JsonArray arr = rootElement.getAsJsonArray();
        arr.add(entry);
        selectedIndex = getEntryCount() - 1;
        return selectedIndex;
    }

    public boolean removeSelectedEntry() {
        if (kind == Kind.WEATHER_CONFIG) {
            return false;
        }
        if (kind == Kind.COLOR_PRESETS) {
            List<String> names = getPresetNames();
            if (names.size() <= 1 || selectedIndex < 0 || selectedIndex >= names.size()) {
                return false;
            }
            return removePreset(names.get(selectedIndex));
        }
        if (kind == Kind.RIFT_WEATHER) {
            JsonArray arr = getRiftPatternsArray(false);
            if (arr == null || getEntryCount() <= 1) {
                return false;
            }
            return removeObjectAtIndex(arr, selectedIndex);
        }
        if (!rootElement.isJsonArray() || getEntryCount() <= 1) {
            return false;
        }
        return removeObjectAtIndex(rootElement.getAsJsonArray(), selectedIndex);
    }

    private boolean removeObjectAtIndex(JsonArray arr, int targetIdx) {
        int objectIdx = 0;
        for (int i = 0; i < arr.size(); i++) {
            JsonElement el = arr.get(i);
            if (el != null && el.isJsonObject()) {
                if (objectIdx == targetIdx) {
                    arr.remove(i);
                    clampSelectedIndex();
                    return true;
                }
                objectIdx++;
            }
        }
        return false;
    }

    private static JsonObject createDefaultEntryObject(Kind kind) {
        JsonObject obj = new JsonObject();
        switch (kind) {
            case WEATHER_PATTERN -> {
                obj.addProperty("code", "custompattern");
                obj.addProperty("name", "Custom Weather Pattern");
                obj.addProperty("weight", 1.0);
                writeNatFloat(obj, "durationHours", 6.0, 24.0, "invexp");
                JsonObject clouds = new JsonObject();
                writeNatFloat(clouds, "baseThickness", 0.3, 0.1, "");
                writeNatFloat(clouds, "brightness", 0.9, 0.05, "");
                obj.add("clouds", clouds);
                JsonObject fog = new JsonObject();
                writeNatFloat(fog, "density", 1.0, 2.0, "");
                obj.add("fog", fog);
            }
            case WEATHER_EVENT -> {
                obj.addProperty("code", "customevent");
                obj.addProperty("weight", 1.0);
                writeNatFloat(obj, "strength", 0.4, 0.2, "");
                writeNatFloat(obj, "particleSize", 1.0, 0.2, "");
            }
            case WIND_PATTERN -> {
                obj.addProperty("code", "customwind");
                obj.addProperty("name", "Custom Wind");
                obj.addProperty("weight", 1.0);
                writeNatFloat(obj, "durationHours", 6.0, 12.0, "invexp");
                writeNatFloat(obj, "strength", 0.4, 0.15, "");
                writeNoise(obj, "strengthNoise", List.of(0.1, 0.2), List.of(15.0, 45.0));
            }
            case RIFT_WEATHER -> {
                obj.addProperty("code", "customrift");
                obj.addProperty("chance", 0.1);
                obj.addProperty("mobSpawnMul", 0.5);
                writeNatFloat(obj, "durationHours", 16.0, 6.0, "");
                obj.addProperty("startTotalHours", 72.0);
            }
            case COLOR_MAPS -> {
                obj.addProperty("code", "customTint");
                JsonObject tex = new JsonObject();
                tex.addProperty("base", "environment/planttint");
                obj.add("texture", tex);
                obj.addProperty("padding", 4);
                obj.addProperty("loadIntoBlockTextureAtlas", true);
            }
            default -> {
            }
        }
        return obj;
    }

    private JsonObject getRootObject() {
        if (!rootElement.isJsonObject()) {
            JsonObject obj = new JsonObject();
            rootElement = obj;
            return obj;
        }
        return rootElement.getAsJsonObject();
    }

    private JsonArray getRiftPatternsArray(boolean create) {
        JsonObject root = getRootObject();
        JsonArray arr = VsJson.getArray(root, "patterns");
        if (arr == null && create) {
            arr = new JsonArray();
            root.add("patterns", arr);
        }
        return arr;
    }

    private static JsonObject getObjectFromArray(JsonArray arr, int index) {
        if (arr == null || index < 0) {
            return null;
        }
        int objectIdx = 0;
        for (JsonElement el : arr) {
            if (el != null && el.isJsonObject()) {
                if (objectIdx == index) {
                    return el.getAsJsonObject();
                }
                objectIdx++;
            }
        }
        return null;
    }

    private JsonObject getActiveEntryObjectOrNull() {
        clampSelectedIndex();
        if (kind == Kind.WEATHER_CONFIG) {
            return rootElement.isJsonObject() ? rootElement.getAsJsonObject() : null;
        }
        return getEntryObjectAt(selectedIndex);
    }

    /**
     * Returns the JSON object holding pattern fields:
     * for {@link Kind#WEATHER_CONFIG} this is {@code rainOverlayPattern};
     * for other kinds it is the active entry object.
     */
    private JsonObject getPatternObject(boolean create) {
        if (kind == Kind.WEATHER_CONFIG) {
            return create
                    ? VsJson.getOrCreateObject(getRootObject(), "rainOverlayPattern")
                    : VsJson.getObject(getRootObject(), "rainOverlayPattern");
        }
        return create ? getActiveEntryObject() : getActiveEntryObjectOrNull();
    }

    // ===== Static NatFloat & Noise Helpers =====

    public static NatFloat readNatFloat(JsonObject parent, String key, double defAvg, double defVar, String defDist) {
        JsonObject nf = VsJson.getObject(parent, key);
        if (nf == null) {
            return new NatFloat(defAvg, defVar, defDist == null ? "" : defDist);
        }
        double avg = VsJson.getDouble(nf, "avg", defAvg);
        double var = VsJson.getDouble(nf, "var", defVar);
        String dist = VsJson.getString(nf, "dist", defDist == null ? "" : defDist);
        return new NatFloat(avg, var, dist);
    }

    public static void writeNatFloat(JsonObject parent, String key, double avg, double var, String dist) {
        if (parent == null || key == null || key.isBlank()) {
            return;
        }
        JsonObject nf = VsJson.getOrCreateObject(parent, key);
        nf.addProperty("avg", VsJson.round3(avg));
        if (var != 0.0 || nf.has("var")) {
            nf.addProperty("var", VsJson.round3(Math.max(0.0, var)));
        }
        if (dist != null && !dist.isBlank()) {
            nf.addProperty("dist", dist.trim());
        } else {
            nf.remove("dist");
        }
    }

    public static NoiseSpec readNoise(JsonObject parent, String key) {
        JsonObject noise = VsJson.getObject(parent, key);
        if (noise == null) {
            return new NoiseSpec(List.of(), List.of());
        }
        return new NoiseSpec(readDoubleArray(noise, "amplitudes"), readDoubleArray(noise, "frequencies"));
    }

    public static void writeNoise(JsonObject parent, String key, List<Double> amplitudes, List<Double> frequencies) {
        if (parent == null || key == null || key.isBlank()) {
            return;
        }
        boolean emptyAmp = amplitudes == null || amplitudes.isEmpty();
        boolean emptyFreq = frequencies == null || frequencies.isEmpty();
        if (emptyAmp && emptyFreq) {
            if (parent.has(key) && parent.get(key).isJsonNull()) {
                parent.add(key, JsonNull.INSTANCE);
            } else {
                parent.remove(key);
            }
            return;
        }
        JsonObject noise = VsJson.getOrCreateObject(parent, key);
        writeDoubleArray(noise, "amplitudes", amplitudes);
        writeDoubleArray(noise, "frequencies", frequencies);
    }

    private static List<Double> readDoubleArray(JsonObject obj, String key) {
        List<Double> out = new ArrayList<>();
        JsonArray arr = VsJson.getArray(obj, key);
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

    private static void writeDoubleArray(JsonObject obj, String key, List<Double> values) {
        JsonArray arr = new JsonArray();
        if (values != null) {
            for (Double v : values) {
                if (v != null && Double.isFinite(v)) {
                    arr.add(VsJson.round3(v));
                }
            }
        }
        obj.add(key, arr);
    }

    public static List<Double> parseDoubleList(String csv) {
        List<Double> out = new ArrayList<>();
        if (csv == null || csv.isBlank()) {
            return out;
        }
        String[] parts = csv.split("[,;\\s]+");
        for (String p : parts) {
            String trimmed = p.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            try {
                double val = Double.parseDouble(trimmed);
                if (Double.isFinite(val)) {
                    out.add(val);
                }
            } catch (NumberFormatException ignored) {
            }
        }
        return out;
    }

    public static String formatDoubleList(List<Double> values) {
        if (values == null || values.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) {
                sb.append(", ");
            }
            double v = values.get(i);
            if (v == Math.rint(v)) {
                sb.append((long) v);
            } else {
                sb.append(VsJson.round3(v));
            }
        }
        return sb.toString();
    }

    // ===== Shared Entry Fields (Pattern / Event / Wind / Rift / ColorMap) =====

    public String getCode() {
        return VsJson.getString(getPatternObject(false), "code", "");
    }

    public void setCode(String code) {
        VsJson.setOrRemoveString(getPatternObject(true), "code", code);
    }

    public String getName() {
        return VsJson.getString(getPatternObject(false), "name", "");
    }

    public void setName(String name) {
        VsJson.setOrRemoveString(getPatternObject(true), "name", name);
    }

    public String getDescription() {
        return VsJson.getString(getPatternObject(false), "description", "");
    }

    public void setDescription(String description) {
        VsJson.setOrRemoveString(getPatternObject(true), "description", description);
    }

    public double getWeight() {
        return VsJson.getDouble(getPatternObject(false), "weight", 1.0);
    }

    public void setWeight(double weight) {
        getPatternObject(true).addProperty("weight", VsJson.round3(Math.max(0.0, weight)));
    }

    public String getWeightFunction() {
        return VsJson.getString(getPatternObject(false), "weightFunction", "");
    }

    public void setWeightFunction(String weightFunction) {
        VsJson.setOrRemoveString(getPatternObject(true), "weightFunction", weightFunction);
    }

    public Double getMinRain() {
        return VsJson.getDouble(getPatternObject(false), "minRain");
    }

    public void setMinRain(Double minRain) {
        setOptionalDouble(getPatternObject(true), "minRain", minRain);
    }

    public Double getMaxRain() {
        return VsJson.getDouble(getPatternObject(false), "maxRain");
    }

    public void setMaxRain(Double maxRain) {
        setOptionalDouble(getPatternObject(true), "maxRain", maxRain);
    }

    public Double getRainRange() {
        return VsJson.getDouble(getPatternObject(false), "rainRange");
    }

    public void setRainRange(Double rainRange) {
        setOptionalDouble(getPatternObject(true), "rainRange", rainRange);
    }

    public Double getMinTemp() {
        return VsJson.getDouble(getPatternObject(false), "minTemp");
    }

    public void setMinTemp(Double minTemp) {
        setOptionalDouble(getPatternObject(true), "minTemp", minTemp);
    }

    public Double getMaxTemp() {
        return VsJson.getDouble(getPatternObject(false), "maxTemp");
    }

    public void setMaxTemp(Double maxTemp) {
        setOptionalDouble(getPatternObject(true), "maxTemp", maxTemp);
    }

    private static void setOptionalDouble(JsonObject obj, String key, Double value) {
        if (value == null || !Double.isFinite(value)) {
            obj.remove(key);
        } else {
            obj.addProperty(key, VsJson.round3(value));
        }
    }

    public NatFloat getDurationHours() {
        return readNatFloat(getPatternObject(false), "durationHours", 6.0, 24.0, "");
    }

    public void setDurationHours(double avg, double var, String dist) {
        writeNatFloat(getPatternObject(true), "durationHours", avg, var, dist);
    }

    public NatFloat getSceneBrightness() {
        return readNatFloat(getPatternObject(false), "sceneBrightness", 1.0, 0.0, "");
    }

    public void setSceneBrightness(double avg, double var, String dist) {
        writeNatFloat(getPatternObject(true), "sceneBrightness", avg, var, dist);
    }

    // ===== WeatherPattern Clouds (also applies to WEATHER_CONFIG.rainOverlayPattern) =====

    public NatFloat getCloudBaseThickness() {
        JsonObject clouds = VsJson.getObject(getPatternObject(false), "clouds");
        return readNatFloat(clouds, "baseThickness", 0.0, 0.0, "");
    }

    public void setCloudBaseThickness(double avg, double var, String dist) {
        JsonObject clouds = VsJson.getOrCreateObject(getPatternObject(true), "clouds");
        writeNatFloat(clouds, "baseThickness", avg, var, dist);
    }

    public NatFloat getCloudOpaqueness() {
        JsonObject clouds = VsJson.getObject(getPatternObject(false), "clouds");
        return readNatFloat(clouds, "opaqueness", 1.0, 0.0, "");
    }

    public void setCloudOpaqueness(double avg, double var, String dist) {
        JsonObject clouds = VsJson.getOrCreateObject(getPatternObject(true), "clouds");
        writeNatFloat(clouds, "opaqueness", avg, var, dist);
    }

    public NatFloat getCloudThinCloudMode() {
        JsonObject clouds = VsJson.getObject(getPatternObject(false), "clouds");
        return readNatFloat(clouds, "thinCloudMode", 0.0, 0.0, "");
    }

    public void setCloudThinCloudMode(double avg, double var, String dist) {
        JsonObject clouds = VsJson.getOrCreateObject(getPatternObject(true), "clouds");
        writeNatFloat(clouds, "thinCloudMode", avg, var, dist);
    }

    public NatFloat getCloudUndulatingCloudMode() {
        JsonObject clouds = VsJson.getObject(getPatternObject(false), "clouds");
        return readNatFloat(clouds, "undulatingCloudMode", 0.0, 0.0, "");
    }

    public void setCloudUndulatingCloudMode(double avg, double var, String dist) {
        JsonObject clouds = VsJson.getOrCreateObject(getPatternObject(true), "clouds");
        writeNatFloat(clouds, "undulatingCloudMode", avg, var, dist);
    }

    public NatFloat getCloudBrightness() {
        JsonObject clouds = VsJson.getObject(getPatternObject(false), "clouds");
        return readNatFloat(clouds, "brightness", 1.0, 0.0, "");
    }

    public void setCloudBrightness(double avg, double var, String dist) {
        JsonObject clouds = VsJson.getOrCreateObject(getPatternObject(true), "clouds");
        writeNatFloat(clouds, "brightness", avg, var, dist);
    }

    public NatFloat getCloudHeightMul() {
        JsonObject clouds = VsJson.getObject(getPatternObject(false), "clouds");
        return readNatFloat(clouds, "heightMul", 1.0, 0.0, "");
    }

    public void setCloudHeightMul(double avg, double var, String dist) {
        JsonObject clouds = VsJson.getOrCreateObject(getPatternObject(true), "clouds");
        writeNatFloat(clouds, "heightMul", avg, var, dist);
    }

    public NoiseSpec getCloudLocationalThickness() {
        JsonObject clouds = VsJson.getObject(getPatternObject(false), "clouds");
        return readNoise(clouds, "locationalThickness");
    }

    public void setCloudLocationalThickness(List<Double> amplitudes, List<Double> frequencies) {
        JsonObject clouds = VsJson.getOrCreateObject(getPatternObject(true), "clouds");
        writeNoise(clouds, "locationalThickness", amplitudes, frequencies);
    }

    // ===== WeatherPattern Fog =====

    public NatFloat getFogBrightness() {
        JsonObject fog = VsJson.getObject(getPatternObject(false), "fog");
        return readNatFloat(fog, "fogBrightness", 1.0, 0.0, "");
    }

    public void setFogBrightness(double avg, double var, String dist) {
        JsonObject fog = VsJson.getOrCreateObject(getPatternObject(true), "fog");
        writeNatFloat(fog, "fogBrightness", avg, var, dist);
    }

    public NatFloat getFogDensity() {
        JsonObject fog = VsJson.getObject(getPatternObject(false), "fog");
        return readNatFloat(fog, "density", 0.0, 0.0, "");
    }

    public void setFogDensity(double avg, double var, String dist) {
        JsonObject fog = VsJson.getOrCreateObject(getPatternObject(true), "fog");
        writeNatFloat(fog, "density", avg, var, dist);
    }

    public NatFloat getFogMistDensity() {
        JsonObject fog = VsJson.getObject(getPatternObject(false), "fog");
        return readNatFloat(fog, "mistDensity", 0.0, 0.0, "");
    }

    public void setFogMistDensity(double avg, double var, String dist) {
        JsonObject fog = VsJson.getOrCreateObject(getPatternObject(true), "fog");
        writeNatFloat(fog, "mistDensity", avg, var, dist);
    }

    public NatFloat getFogMistYPos() {
        JsonObject fog = VsJson.getObject(getPatternObject(false), "fog");
        return readNatFloat(fog, "mistYPos", 0.0, 0.0, "");
    }

    public void setFogMistYPos(double avg, double var, String dist) {
        JsonObject fog = VsJson.getOrCreateObject(getPatternObject(true), "fog");
        writeNatFloat(fog, "mistYPos", avg, var, dist);
    }

    // ===== WeatherPattern Precipitation =====

    public String getPrecipitationType() {
        JsonObject prec = VsJson.getObject(getPatternObject(false), "precipitation");
        return VsJson.getString(prec, "type", "");
    }

    public void setPrecipitationType(String type) {
        JsonObject pattern = getPatternObject(true);
        if (type == null || type.isBlank()) {
            JsonObject prec = VsJson.getObject(pattern, "precipitation");
            if (prec != null) {
                prec.remove("type");
                VsJson.removeIfEmpty(pattern, "precipitation");
            }
        } else {
            JsonObject prec = VsJson.getOrCreateObject(pattern, "precipitation");
            prec.addProperty("type", type.trim());
        }
    }

    public Double getPrecipitationParticleSize() {
        JsonObject prec = VsJson.getObject(getPatternObject(false), "precipitation");
        return VsJson.getDouble(prec, "particleSize");
    }

    public void setPrecipitationParticleSize(Double particleSize) {
        JsonObject pattern = getPatternObject(true);
        if (particleSize == null || !Double.isFinite(particleSize)) {
            JsonObject prec = VsJson.getObject(pattern, "precipitation");
            if (prec != null) {
                prec.remove("particleSize");
                VsJson.removeIfEmpty(pattern, "precipitation");
            }
        } else {
            JsonObject prec = VsJson.getOrCreateObject(pattern, "precipitation");
            prec.addProperty("particleSize", VsJson.round3(Math.max(0.0, particleSize)));
        }
    }

    public NatFloat getPrecipitationBaseIntensity() {
        JsonObject prec = VsJson.getObject(getPatternObject(false), "precipitation");
        return readNatFloat(prec, "baseIntensity", 0.0, 0.0, "");
    }

    public void setPrecipitationBaseIntensity(double avg, double var, String dist) {
        JsonObject prec = VsJson.getOrCreateObject(getPatternObject(true), "precipitation");
        writeNatFloat(prec, "baseIntensity", avg, var, dist);
    }

    // ===== WeatherEvent & WindPattern Fields =====

    public String getPrecType() {
        return VsJson.getString(getActiveEntryObjectOrNull(), "precType", "");
    }

    public void setPrecType(String precType) {
        VsJson.setOrRemoveString(getActiveEntryObject(), "precType", precType);
    }

    public NatFloat getStrength() {
        return readNatFloat(getActiveEntryObjectOrNull(), "strength", 0.4, 0.1, "");
    }

    public void setStrength(double avg, double var, String dist) {
        writeNatFloat(getActiveEntryObject(), "strength", avg, var, dist);
    }

    public NatFloat getEventParticleSize() {
        return readNatFloat(getActiveEntryObjectOrNull(), "particleSize", 1.0, 0.25, "");
    }

    public void setEventParticleSize(double avg, double var, String dist) {
        writeNatFloat(getActiveEntryObject(), "particleSize", avg, var, dist);
    }

    public boolean isLightningEnabled() {
        return VsJson.getObject(getActiveEntryObjectOrNull(), "lightning") != null;
    }

    public void setLightningEnabled(boolean enabled) {
        JsonObject entry = getActiveEntryObject();
        if (!enabled) {
            entry.remove("lightning");
            return;
        }
        JsonObject lightning = VsJson.getObject(entry, "lightning");
        if (lightning == null) {
            lightning = new JsonObject();
            lightning.addProperty("minTemperature", 12.0);
            lightning.addProperty("nearRate", 0.2);
            lightning.addProperty("distantRate", 0.5);
            lightning.addProperty("lightningRate", 0.5);
            entry.add("lightning", lightning);
        }
    }

    public double getLightningMinTemperature() {
        JsonObject lightning = VsJson.getObject(getActiveEntryObjectOrNull(), "lightning");
        return VsJson.getDouble(lightning, "minTemperature", 12.0);
    }

    public void setLightningMinTemperature(double minTemperature) {
        JsonObject lightning = VsJson.getOrCreateObject(getActiveEntryObject(), "lightning");
        lightning.addProperty("minTemperature", VsJson.round3(minTemperature));
    }

    /**
     * Returns whether the current lightning block uses {@code nearThunderRate}/{@code distantThunderRate}
     * (as in {@code lightthunder.json}) instead of {@code nearRate}/{@code distantRate}
     * (as in {@code heavythunder.json}).
     */
    public boolean usesThunderRateKeys() {
        JsonObject lightning = VsJson.getObject(getActiveEntryObjectOrNull(), "lightning");
        return lightning != null && (lightning.has("nearThunderRate") || lightning.has("distantThunderRate"));
    }

    public double getLightningNearRate() {
        JsonObject lightning = VsJson.getObject(getActiveEntryObjectOrNull(), "lightning");
        if (lightning == null) {
            return 0.0;
        }
        if (lightning.has("nearThunderRate")) {
            return VsJson.getDouble(lightning, "nearThunderRate", 0.0);
        }
        return VsJson.getDouble(lightning, "nearRate", 0.0);
    }

    public void setLightningNearRate(double rate) {
        JsonObject lightning = VsJson.getOrCreateObject(getActiveEntryObject(), "lightning");
        String key = (lightning.has("nearThunderRate")
                || (lightning.has("distantThunderRate") && !lightning.has("nearRate")))
                ? "nearThunderRate"
                : "nearRate";
        lightning.addProperty(key, VsJson.round3(Math.max(0.0, rate)));
    }

    public double getLightningDistantRate() {
        JsonObject lightning = VsJson.getObject(getActiveEntryObjectOrNull(), "lightning");
        if (lightning == null) {
            return 0.0;
        }
        if (lightning.has("distantThunderRate")) {
            return VsJson.getDouble(lightning, "distantThunderRate", 0.0);
        }
        return VsJson.getDouble(lightning, "distantRate", 0.0);
    }

    public void setLightningDistantRate(double rate) {
        JsonObject lightning = VsJson.getOrCreateObject(getActiveEntryObject(), "lightning");
        String key = (lightning.has("distantThunderRate")
                || (lightning.has("nearThunderRate") && !lightning.has("distantRate")))
                ? "distantThunderRate"
                : "distantRate";
        lightning.addProperty(key, VsJson.round3(Math.max(0.0, rate)));
    }

    public double getLightningRate() {
        JsonObject lightning = VsJson.getObject(getActiveEntryObjectOrNull(), "lightning");
        return VsJson.getDouble(lightning, "lightningRate", 0.0);
    }

    public void setLightningRate(double rate) {
        JsonObject lightning = VsJson.getOrCreateObject(getActiveEntryObject(), "lightning");
        lightning.addProperty("lightningRate", VsJson.round3(Math.max(0.0, rate)));
    }

    public NoiseSpec getStrengthNoise() {
        return readNoise(getActiveEntryObjectOrNull(), "strengthNoise");
    }

    public void setStrengthNoise(List<Double> amplitudes, List<Double> frequencies) {
        writeNoise(getActiveEntryObject(), "strengthNoise", amplitudes, frequencies);
    }

    // ===== General Weather Config (weather.json) =====

    public List<String> getSnowLayerBlockCodes() {
        return VsJson.getStringList(getRootObject(), "snowLayerBlockCodes");
    }

    public void setSnowLayerBlockCodes(List<String> codes) {
        JsonArray arr = new JsonArray();
        if (codes != null) {
            for (String c : codes) {
                if (c != null && !c.isBlank()) {
                    arr.add(c.trim());
                }
            }
        }
        getRootObject().add("snowLayerBlockCodes", arr);
    }

    // ===== Rift Weather (riftweather.json) =====

    public List<JsonObject> getRiftPatterns() {
        List<JsonObject> out = new ArrayList<>();
        JsonArray arr = getRiftPatternsArray(false);
        if (arr != null) {
            for (JsonElement el : arr) {
                if (el != null && el.isJsonObject()) {
                    out.add(el.getAsJsonObject());
                }
            }
        }
        return out;
    }

    public double getRiftChance() {
        return VsJson.getDouble(getActiveEntryObjectOrNull(), "chance", 0.1);
    }

    public void setRiftChance(double chance) {
        getActiveEntryObject().addProperty("chance", VsJson.round3(Math.max(0.0, chance)));
    }

    public double getRiftMobSpawnMul() {
        return VsJson.getDouble(getActiveEntryObjectOrNull(), "mobSpawnMul", 0.0);
    }

    public void setRiftMobSpawnMul(double mul) {
        getActiveEntryObject().addProperty("mobSpawnMul", VsJson.round3(Math.max(0.0, mul)));
    }

    public double getRiftStartTotalHours() {
        return VsJson.getDouble(getActiveEntryObjectOrNull(), "startTotalHours", 0.0);
    }

    public void setRiftStartTotalHours(double hours) {
        getActiveEntryObject().addProperty("startTotalHours", VsJson.round3(Math.max(0.0, hours)));
    }

    // ===== Color Maps (colormaps.json) =====

    public String getColorMapTextureBase() {
        JsonObject tex = VsJson.getObject(getActiveEntryObjectOrNull(), "texture");
        return VsJson.getString(tex, "base", "");
    }

    public void setColorMapTextureBase(String base) {
        JsonObject entry = getActiveEntryObject();
        if (base == null || base.isBlank()) {
            JsonObject tex = VsJson.getObject(entry, "texture");
            if (tex != null) {
                tex.remove("base");
                VsJson.removeIfEmpty(entry, "texture");
            }
        } else {
            JsonObject tex = VsJson.getOrCreateObject(entry, "texture");
            tex.addProperty("base", base.trim());
        }
    }

    public Integer getColorMapPadding() {
        return VsJson.getInt(getActiveEntryObjectOrNull(), "padding");
    }

    public void setColorMapPadding(Integer padding) {
        JsonObject entry = getActiveEntryObject();
        if (padding == null) {
            entry.remove("padding");
        } else {
            entry.addProperty("padding", Math.max(0, padding));
        }
    }

    public boolean isColorMapLoadIntoAtlas() {
        return VsJson.getBoolean(getActiveEntryObjectOrNull(), "loadIntoBlockTextureAtlas", false);
    }

    public void setColorMapLoadIntoAtlas(boolean loadIntoAtlas) {
        getActiveEntryObject().addProperty("loadIntoBlockTextureAtlas", loadIntoAtlas);
    }

    public Integer getColorMapExtraFlags() {
        return VsJson.getInt(getActiveEntryObjectOrNull(), "extraFlags");
    }

    public void setColorMapExtraFlags(Integer extraFlags) {
        JsonObject entry = getActiveEntryObject();
        if (extraFlags == null) {
            entry.remove("extraFlags");
        } else {
            entry.addProperty("extraFlags", extraFlags);
        }
    }

    // ===== Color Presets (colorpresets.json) =====

    public List<String> getPresetNames() {
        List<String> names = new ArrayList<>();
        if (!rootElement.isJsonObject()) {
            return names;
        }
        for (Map.Entry<String, JsonElement> entry : rootElement.getAsJsonObject().entrySet()) {
            if (entry.getValue() != null && entry.getValue().isJsonObject()) {
                names.add(entry.getKey());
            }
        }
        return names;
    }

    public String getSelectedPresetName() {
        List<String> names = getPresetNames();
        if (names.isEmpty()) {
            return "";
        }
        clampSelectedIndex();
        return names.get(selectedIndex);
    }

    public void setSelectedPresetName(String name) {
        if (name == null) {
            return;
        }
        int idx = getPresetNames().indexOf(name);
        if (idx >= 0) {
            selectedIndex = idx;
        }
    }

    public boolean addPreset(String name) {
        if (name == null || name.isBlank()) {
            return false;
        }
        String clean = name.trim();
        JsonObject root = getRootObject();
        if (root.has(clean)) {
            return false;
        }
        JsonObject preset = new JsonObject();
        preset.addProperty("voxelColorGreen", "0x9C64C864");
        preset.addProperty("voxelColorOrange", "0x9CE2AB5C");
        preset.addProperty("anvilColorGreen", "0xAA64C864");
        preset.addProperty("anvilColorRed", "0xDC4B002F");
        root.add(clean, preset);
        setSelectedPresetName(clean);
        return true;
    }

    public boolean renamePreset(String oldName, String newName) {
        if (oldName == null || newName == null || oldName.isBlank() || newName.isBlank()) {
            return false;
        }
        String cleanNew = newName.trim();
        if (oldName.equals(cleanNew)) {
            return false;
        }
        JsonObject root = getRootObject();
        if (!root.has(oldName) || root.has(cleanNew)) {
            return false;
        }
        // Rebuild keys in order to preserve ordering of all other entries
        Map<String, JsonElement> ordered = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> entry : root.entrySet()) {
            if (entry.getKey().equals(oldName)) {
                ordered.put(cleanNew, entry.getValue());
            } else {
                ordered.put(entry.getKey(), entry.getValue());
            }
        }
        for (String k : new ArrayList<>(root.keySet())) {
            root.remove(k);
        }
        for (Map.Entry<String, JsonElement> entry : ordered.entrySet()) {
            root.add(entry.getKey(), entry.getValue());
        }
        setSelectedPresetName(cleanNew);
        return true;
    }

    public boolean removePreset(String name) {
        if (name == null || name.isBlank()) {
            return false;
        }
        JsonObject root = getRootObject();
        if (!root.has(name)) {
            return false;
        }
        root.remove(name);
        clampSelectedIndex();
        return true;
    }

    public Map<String, String> getPresetColors(String presetName) {
        Map<String, String> out = new LinkedHashMap<>();
        JsonObject preset = VsJson.getObject(getRootObject(), presetName);
        if (preset == null) {
            return out;
        }
        for (Map.Entry<String, JsonElement> entry : preset.entrySet()) {
            if (entry.getValue() != null && entry.getValue().isJsonPrimitive()) {
                out.put(entry.getKey(), entry.getValue().getAsString());
            }
        }
        return out;
    }

    public void setPresetColor(String presetName, String colorKey, String hexArgb) {
        if (presetName == null || presetName.isBlank() || colorKey == null || colorKey.isBlank()) {
            return;
        }
        JsonObject preset = VsJson.getOrCreateObject(getRootObject(), presetName.trim());
        preset.addProperty(colorKey.trim(), hexArgb == null ? "0xFFFFFFFF" : hexArgb.trim());
    }

    public boolean removePresetColor(String presetName, String colorKey) {
        if (presetName == null || colorKey == null) {
            return false;
        }
        JsonObject preset = VsJson.getObject(getRootObject(), presetName);
        if (preset == null || !preset.has(colorKey)) {
            return false;
        }
        preset.remove(colorKey);
        return true;
    }

    /**
     * Parses Vintage Story ARGB hex strings such as {@code "0x9C64C864"}, {@code "#9C64C864"},
     * or RGB strings {@code "0x64C864"} / {@code "#64C864"} into an AWT {@link Color}.
     *
     * @return parsed Color, or {@code null} if invalid
     */
    public static Color parseArgbColor(String hex) {
        if (hex == null || hex.isBlank()) {
            return null;
        }
        String s = hex.trim();
        if (s.startsWith("0x") || s.startsWith("0X")) {
            s = s.substring(2);
        } else if (s.startsWith("#")) {
            s = s.substring(1);
        }
        if (s.length() != 6 && s.length() != 8) {
            return null;
        }
        try {
            long value = Long.parseLong(s, 16);
            if (s.length() == 6) {
                int r = (int) ((value >> 16) & 0xFF);
                int g = (int) ((value >> 8) & 0xFF);
                int b = (int) (value & 0xFF);
                return new Color(r, g, b, 255);
            }
            int a = (int) ((value >> 24) & 0xFF);
            int r = (int) ((value >> 16) & 0xFF);
            int g = (int) ((value >> 8) & 0xFF);
            int b = (int) (value & 0xFF);
            return new Color(r, g, b, a);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    /**
     * Formats an AWT {@link Color} into Vintage Story's {@code "0xAARRGGBB"} string format.
     */
    public static String formatArgbColor(Color color) {
        if (color == null) {
            return "0xFFFFFFFF";
        }
        return String.format(Locale.ROOT, "0x%02X%02X%02X%02X",
                color.getAlpha(), color.getRed(), color.getGreen(), color.getBlue());
    }

    // ===== Factory Presets =====

    public static WeatherClimateDocument createWeatherPatternPreset() {
        return createWeatherPatternPreset("cumulonimbus");
    }

    public static WeatherClimateDocument createWeatherPatternPreset(String preset) {
        String p = preset == null ? "" : preset.trim().toLowerCase(Locale.ROOT);
        WeatherClimateDocument doc = new WeatherClimateDocument(Kind.WEATHER_PATTERN);
        if ("clearsky".equals(p) || "clear".equals(p)) {
            doc.setCode("clearsky");
            doc.setName("Clear sky");
            doc.setWeight(2.0);
            doc.setDurationHours(6.0, 72.0, "invexp");
            doc.setCloudBaseThickness(0.0, 0.0, "");
            JsonObject clouds = VsJson.getOrCreateObject(doc.getActiveEntryObject(), "clouds");
            clouds.add("locationalThickness", JsonNull.INSTANCE);
            doc.setCloudBrightness(1.0, 0.0, "");
            doc.setFogDensity(1.0, 0.5, "");
        } else if ("overcast".equals(p) || "fog".equals(p)) {
            doc.setCode("overcast");
            doc.setName("Overcast everywhere");
            doc.setDescription("100% clouds");
            doc.setWeight(0.75);
            doc.setWeightFunction("AvoidHotAndDry");
            doc.setDurationHours(6.0, 24.0, "invexp");
            doc.setSceneBrightness(0.9, 0.05, "");
            doc.setCloudBaseThickness(1.0, 0.0, "");
            doc.setCloudOpaqueness(1.0, 0.0, "");
            doc.setCloudThinCloudMode(1.0, 0.0, "");
            doc.setCloudUndulatingCloudMode(0.1, 0.2, "");
            doc.setCloudBrightness(0.9, 0.05, "");
            doc.setCloudHeightMul(0.4, 0.0, "");
            doc.setFogBrightness(0.65, 0.0, "");
            doc.setFogDensity(3.0, 20.0, "stronginvexp");
        } else {
            doc.setCode("cumulonimbusr");
            doc.setName("Cumulonimbus clouds with rain");
            doc.setDescription("Towering clouds");
            doc.setWeight(1.0);
            doc.setWeightFunction("AvoidHotAndDry");
            doc.setDurationHours(6.0, 48.0, "invexp");
            doc.setSceneBrightness(0.9, 0.05, "");
            doc.setCloudBaseThickness(0.0, 0.0, "");
            doc.setCloudLocationalThickness(List.of(1.5, 0.75), List.of(1.25, 4.0));
            doc.setCloudOpaqueness(1.0, 0.1, "");
            doc.setCloudThinCloudMode(0.0, 0.0, "");
            doc.setCloudBrightness(0.9, 0.05, "");
            doc.setCloudHeightMul(1.3, 0.0, "");
            doc.setFogBrightness(0.7, 0.1, "");
            doc.setFogDensity(3.0, 12.0, "strongerinvexp");
            doc.setPrecipitationType("auto");
            doc.setPrecipitationParticleSize(1.5);
            doc.setPrecipitationBaseIntensity(0.3, 0.0, "");
        }
        return doc;
    }

    public static WeatherClimateDocument createWeatherEventPreset() {
        return createWeatherEventPreset("heavythunder");
    }

    public static WeatherClimateDocument createWeatherEventPreset(String preset) {
        String p = preset == null ? "" : preset.trim().toLowerCase(Locale.ROOT);
        WeatherClimateDocument doc = new WeatherClimateDocument(Kind.WEATHER_EVENT);
        if ("lightthunder".equals(p)) {
            doc.setCode("lightthunder");
            doc.setWeight(1.0);
            doc.setStrength(0.4, 0.2, "");
            JsonObject lightning = VsJson.getOrCreateObject(doc.getActiveEntryObject(), "lightning");
            lightning.addProperty("minTemperature", 12.0);
            lightning.addProperty("nearThunderRate", 0.1);
            lightning.addProperty("distantThunderRate", 0.4);
            lightning.addProperty("lightningRate", 0.5);
            doc.setEventParticleSize(0.85, 0.25, "");
            doc.setWeightFunction("TestRainTemp");
            doc.setMinTemp(12.0);
            doc.setMinRain(0.2);
        } else if ("largehail".equals(p) || "hail".equals(p)) {
            doc.setCode("largehail");
            doc.setWeight(0.2);
            doc.setPrecType("hail");
            doc.setEventParticleSize(0.8, 0.2, "");
            doc.setWeightFunction("TestRainTemp");
            doc.setMinTemp(18.0);
            doc.setMinRain(0.3);
        } else if ("noevent".equals(p) || "calm".equals(p)) {
            doc.setCode("noevent");
            doc.setWeight(8.0);
            doc.setStrength(0.0, 0.0, "");
        } else {
            doc.setCode("heavythunder");
            doc.setWeight(1.0);
            doc.setStrength(0.4, 0.2, "");
            doc.setLightningEnabled(true);
            doc.setLightningMinTemperature(12.0);
            doc.setLightningNearRate(0.35);
            doc.setLightningDistantRate(0.75);
            doc.setLightningRate(1.0);
            doc.setEventParticleSize(1.0, 0.25, "");
            doc.setWeightFunction("TestRainTemp");
            doc.setMinTemp(12.0);
            doc.setMinRain(0.3);
        }
        return doc;
    }

    public static WeatherClimateDocument createWindPatternPreset() {
        return createWindPatternPreset("storm");
    }

    public static WeatherClimateDocument createWindPatternPreset(String preset) {
        String p = preset == null ? "" : preset.trim().toLowerCase(Locale.ROOT);
        WeatherClimateDocument doc = new WeatherClimateDocument(Kind.WIND_PATTERN);
        if ("still".equals(p) || "calm".equals(p)) {
            doc.setCode("still");
            doc.setName("Still");
            doc.setWeight(1.0);
            doc.setDurationHours(6.0, 24.0, "invexp");
            doc.setStrength(0.0, 0.05, "");
            doc.setStrengthNoise(List.of(0.05), List.of(10.0));
        } else if ("mediumbreeze".equals(p) || "breeze".equals(p)) {
            doc.setCode("mediumbreeze");
            doc.setName("Medium breeze");
            doc.setWeight(1.5);
            doc.setDurationHours(6.0, 18.0, "invexp");
            doc.setStrength(0.35, 0.1, "");
            doc.setStrengthNoise(List.of(0.1, 0.15), List.of(15.0, 40.0));
        } else {
            doc.setCode("storm");
            doc.setName("Storm");
            doc.setWeight(0.4);
            doc.setDurationHours(4.0, 6.0, "invexp");
            doc.setStrength(1.0, 0.1, "");
            doc.setStrengthNoise(List.of(0.15, 0.1, 0.5), List.of(20.0, 40.0, 150.0));
        }
        return doc;
    }

    public static WeatherClimateDocument createWeatherConfigPreset() {
        WeatherClimateDocument doc = new WeatherClimateDocument(Kind.WEATHER_CONFIG);
        doc.setSnowLayerBlockCodes(List.of("snowlayer-1", "snowlayer-2", "snowlayer-3"));
        doc.setCode("rainoverlay");
        doc.setName("Rain overlay");
        doc.setDescription("Rain overlay");
        doc.setSceneBrightness(0.65, 0.1, "");
        doc.setCloudBaseThickness(1.0, 0.0, "");
        doc.setCloudOpaqueness(1.0, 0.0, "");
        doc.setCloudThinCloudMode(1.0, 0.0, "");
        doc.setCloudBrightness(0.55, 0.05, "");
        doc.setCloudHeightMul(0.4, 0.0, "");
        doc.setFogBrightness(0.55, 0.0, "");
        doc.setFogDensity(5.0, 30.0, "invexp");
        doc.setFogMistDensity(11.0, 2.0, "");
        doc.setFogMistYPos(11.0, 5.0, "");
        doc.setPrecipitationType("auto");
        doc.setPrecipitationParticleSize(1.5);
        doc.setPrecipitationBaseIntensity(1.0, 0.0, "");
        return doc;
    }

    public static WeatherClimateDocument createRiftWeatherPreset() {
        JsonObject root = new JsonObject();
        JsonArray patterns = new JsonArray();
        patterns.add(makeRiftPattern("calm", 0.4, 0.0, 20.0, 10.0, 72.0));
        patterns.add(makeRiftPattern("low", 0.15, 0.2, 20.0, 10.0, 0.0));
        patterns.add(makeRiftPattern("medium", 0.3, 0.5, 20.0, 10.0, 72.0));
        patterns.add(makeRiftPattern("high", 0.15, 1.0, 14.0, 5.0, 72.0));
        patterns.add(makeRiftPattern("veryhigh", 0.05, 1.5, 11.0, 3.0, 480.0));
        patterns.add(makeRiftPattern("apocalyptic", 0.02, 4.0, 9.0, 2.0, 720.0));
        root.add("patterns", patterns);
        return new WeatherClimateDocument(Kind.RIFT_WEATHER, root, null);
    }

    private static JsonObject makeRiftPattern(String code, double chance, double mobMul,
                                              double durAvg, double durVar, double startHours) {
        JsonObject obj = new JsonObject();
        obj.addProperty("code", code);
        obj.addProperty("chance", chance);
        obj.addProperty("mobSpawnMul", mobMul);
        writeNatFloat(obj, "durationHours", durAvg, durVar, "");
        obj.addProperty("startTotalHours", startHours);
        return obj;
    }

    public static WeatherClimateDocument createColorMapsPreset() {
        JsonArray arr = new JsonArray();
        arr.add(makeColorMap("climatePlantTint", "environment/planttint", 4, true, null));
        arr.add(makeColorMap("climateWaterTint", "environment/watertint", 4, true, null));
        arr.add(makeColorMap("seasonalOak", "environment/seasons/oaktint", null, true, null));
        arr.add(makeColorMap("tropicalKapok", "environment/seasons/tropictintkapok", null, true, 1));
        return new WeatherClimateDocument(Kind.COLOR_MAPS, arr, null);
    }

    private static JsonObject makeColorMap(String code, String texBase, Integer padding,
                                           boolean loadIntoAtlas, Integer extraFlags) {
        JsonObject obj = new JsonObject();
        obj.addProperty("code", code);
        JsonObject tex = new JsonObject();
        tex.addProperty("base", texBase);
        obj.add("texture", tex);
        if (padding != null) {
            obj.addProperty("padding", padding);
        }
        obj.addProperty("loadIntoBlockTextureAtlas", loadIntoAtlas);
        if (extraFlags != null) {
            obj.addProperty("extraFlags", extraFlags);
        }
        return obj;
    }

    public static WeatherClimateDocument createColorPresetsPreset() {
        JsonObject root = new JsonObject();

        JsonObject p1 = new JsonObject();
        p1.addProperty("voxelColorGreen", "0x9C64C864");
        p1.addProperty("voxelColorOrange", "0x9CE2AB5C");
        p1.addProperty("anvilColorGreen", "0xAA64C864");
        p1.addProperty("anvilColorRed", "0xDC4B002F");
        root.add("preset1", p1);

        JsonObject p2 = new JsonObject();
        p2.addProperty("voxelColorGreen", "0xDC5AFFBF");
        p2.addProperty("voxelColorOrange", "0x9CDF9F7F");
        p2.addProperty("anvilColorGreen", "0xAAC1FF26");
        p2.addProperty("anvilColorRed", "0xDC802D6D");
        root.add("preset2", p2);

        return new WeatherClimateDocument(Kind.COLOR_PRESETS, root, null);
    }
}
