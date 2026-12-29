package at.vintagestory.modelcreator.modstudio.patches;

import at.vintagestory.modelcreator.modstudio.json.VsJson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Vintage Story JSON patch document (assets/<modid>/patches/*.json).
 * Represented on disk as a JSON array of RFC 6902-inspired patch operation objects.
 */
public class PatchDocument {

    public static final String[] SUPPORTED_OPS = {
            "replace", "add", "remove", "move", "addmerge", "addeach"
    };

    public static final String[] SUPPORTED_SIDES = {
            "", "Server", "Client"
    };

    /**
     * Lossless wrapper around a single Vintage Story JSON patch operation object.
     * Preserves unknown/extra keys such as dependsOn, fromPath, comment, enabled, etc.
     */
    public static class PatchEntry {

        private final JsonObject raw;

        public PatchEntry() {
            this(new JsonObject());
            setOp("replace");
            setPath("/");
        }

        public PatchEntry(JsonObject raw) {
            this.raw = raw != null ? raw : new JsonObject();
        }

        public PatchEntry copy() {
            return new PatchEntry(raw.deepCopy());
        }

        public String getOp() {
            return VsJson.getString(raw, "op", "replace");
        }

        public void setOp(String op) {
            if (op == null || op.isBlank()) {
                raw.addProperty("op", "replace");
            } else {
                raw.addProperty("op", op.trim());
            }
        }

        public String getPath() {
            return VsJson.getString(raw, "path", "/");
        }

        public void setPath(String path) {
            raw.addProperty("path", path == null ? "" : path.trim());
        }

        public String getValueJson() {
            if (!raw.has("value")) {
                return "";
            }
            return VsJson.formatPretty(raw.get("value"));
        }

        public void setValueFromJsonString(String jsonStr) {
            if (jsonStr == null || jsonStr.isBlank()) {
                raw.remove("value");
                return;
            }
            JsonElement parsed = VsJson.parse(jsonStr);
            raw.add("value", parsed);
        }

        public String getFile() {
            return VsJson.getString(raw, "file", "");
        }

        public void setFile(String file) {
            VsJson.setOrRemoveString(raw, "file", file);
        }

        public String getSide() {
            return VsJson.getString(raw, "side", "");
        }

        public void setSide(String side) {
            if (side == null || side.isBlank() || "Any".equalsIgnoreCase(side.trim())) {
                raw.remove("side");
            } else {
                raw.addProperty("side", side.trim());
            }
        }

        public String getConditionJson() {
            if (!raw.has("condition") || raw.get("condition").isJsonNull()) {
                return "";
            }
            return VsJson.formatPretty(raw.get("condition"));
        }

        public void setConditionFromJsonString(String jsonStr) {
            if (jsonStr == null || jsonStr.isBlank()) {
                raw.remove("condition");
                return;
            }
            JsonElement parsed = VsJson.parse(jsonStr);
            if (parsed == null || parsed.isJsonNull()) {
                raw.remove("condition");
                return;
            }
            raw.add("condition", parsed);
        }

        public JsonObject toJsonObject() {
            return raw;
        }
    }

    private final List<PatchEntry> entries = new ArrayList<>();
    private Path filePath;

    public PatchDocument() {
    }

    public PatchDocument(List<PatchEntry> entries, Path filePath) {
        if (entries != null) {
            for (PatchEntry entry : entries) {
                if (entry != null) {
                    this.entries.add(entry);
                }
            }
        }
        this.filePath = filePath;
    }

    public static PatchDocument load(Path path) throws IOException {
        JsonElement el = VsJson.read(path);
        List<PatchEntry> loaded = new ArrayList<>();
        if (el != null && el.isJsonArray()) {
            for (JsonElement item : el.getAsJsonArray()) {
                if (item != null && item.isJsonObject()) {
                    loaded.add(new PatchEntry(item.getAsJsonObject()));
                }
            }
        } else if (el != null && el.isJsonObject()) {
            loaded.add(new PatchEntry(el.getAsJsonObject()));
        }
        return new PatchDocument(loaded, path);
    }

    public void save(Path target) throws IOException {
        VsJson.write(target, toJsonArray());
        this.filePath = target;
    }

    public Path getFilePath() {
        return filePath;
    }

    public void setFilePath(Path filePath) {
        this.filePath = filePath;
    }

    public List<PatchEntry> getEntries() {
        return entries;
    }

    public void setEntries(List<PatchEntry> newEntries) {
        this.entries.clear();
        if (newEntries != null) {
            for (PatchEntry entry : newEntries) {
                if (entry != null) {
                    this.entries.add(entry);
                }
            }
        }
    }

    public void addEntry(PatchEntry entry) {
        if (entry != null) {
            this.entries.add(entry);
        }
    }

    public void removeEntry(int index) {
        if (index >= 0 && index < entries.size()) {
            entries.remove(index);
        }
    }

    public JsonArray toJsonArray() {
        JsonArray arr = new JsonArray();
        for (PatchEntry entry : entries) {
            if (entry != null) {
                arr.add(entry.toJsonObject());
            }
        }
        return arr;
    }

    public void replaceFromJson(String jsonText) {
        if (jsonText == null || jsonText.isBlank()) {
            entries.clear();
            return;
        }
        JsonElement el = VsJson.parse(jsonText);
        List<PatchEntry> parsed = new ArrayList<>();
        if (el == null || el.isJsonNull()) {
            entries.clear();
            return;
        }
        if (el.isJsonArray()) {
            for (JsonElement item : el.getAsJsonArray()) {
                if (item == null || !item.isJsonObject()) {
                    throw new IllegalArgumentException("Each patch entry must be a JSON object");
                }
                parsed.add(new PatchEntry(item.getAsJsonObject()));
            }
        } else if (el.isJsonObject()) {
            parsed.add(new PatchEntry(el.getAsJsonObject()));
        } else {
            throw new IllegalArgumentException("Expected a JSON array of patch objects");
        }
        entries.clear();
        entries.addAll(parsed);
    }

    public String toPrettyJson() {
        return VsJson.formatPretty(toJsonArray());
    }
}
