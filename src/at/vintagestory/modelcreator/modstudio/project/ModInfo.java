package at.vintagestory.modelcreator.modstudio.project;

import at.vintagestory.modelcreator.modstudio.json.VsJson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Lossless representation of Vintage Story modinfo.json.
 */
public class ModInfo {

    private final JsonObject root;

    public ModInfo() {
        this(new JsonObject());
        setType("content");
        setVersion("1.0.0");
        Map<String, String> deps = new LinkedHashMap<>();
        deps.put("game", "1.20.0");
        setDependencies(deps);
    }

    public ModInfo(JsonObject root) {
        this.root = root != null ? root : new JsonObject();
    }

    public static ModInfo load(Path path) throws IOException {
        return new ModInfo(VsJson.readObject(path));
    }

    public void save(Path path) throws IOException {
        VsJson.write(path, root);
    }

    public JsonObject getRoot() {
        return root;
    }

    public String getType() {
        return VsJson.getString(root, "type", "content");
    }

    public void setType(String type) {
        VsJson.setOrRemoveString(root, "type", type);
    }

    public String getModId() {
        return VsJson.getString(root, "modid", "");
    }

    public void setModId(String modId) {
        String sanitized = modId == null ? "" : modId.trim().toLowerCase().replaceAll("[^a-z0-9_]", "");
        VsJson.setOrRemoveString(root, "modid", sanitized);
    }

    public String getName() {
        return VsJson.getString(root, "name", "");
    }

    public void setName(String name) {
        VsJson.setOrRemoveString(root, "name", name);
    }

    public String getDescription() {
        return VsJson.getString(root, "description", "");
    }

    public void setDescription(String description) {
        VsJson.setOrRemoveString(root, "description", description);
    }

    public String getVersion() {
        return VsJson.getString(root, "version", "1.0.0");
    }

    public void setVersion(String version) {
        VsJson.setOrRemoveString(root, "version", version);
    }

    public List<String> getAuthors() {
        return VsJson.getStringList(root, "authors");
    }

    public void setAuthors(List<String> authors) {
        VsJson.setStringList(root, "authors", authors);
    }

    public Map<String, String> getDependencies() {
        Map<String, String> map = new LinkedHashMap<>();
        JsonObject deps = VsJson.getObject(root, "dependencies");
        if (deps != null) {
            for (Map.Entry<String, JsonElement> e : deps.entrySet()) {
                if (e.getValue().isJsonPrimitive()) {
                    map.put(e.getKey(), e.getValue().getAsString());
                }
            }
        }
        return map;
    }

    public void setDependencies(Map<String, String> dependencies) {
        if (dependencies == null || dependencies.isEmpty()) {
            root.remove("dependencies");
            return;
        }
        JsonObject obj = new JsonObject();
        for (Map.Entry<String, String> e : dependencies.entrySet()) {
            if (e.getKey() != null && !e.getKey().isBlank()) {
                obj.addProperty(e.getKey().trim(), e.getValue() == null ? "" : e.getValue().trim());
            }
        }
        root.add("dependencies", obj);
    }
}
