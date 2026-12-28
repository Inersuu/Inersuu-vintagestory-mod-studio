package at.vintagestory.modelcreator.modstudio.lang;

import at.vintagestory.modelcreator.modstudio.items.ItemDocument;
import at.vintagestory.modelcreator.modstudio.json.VsJson;
import at.vintagestory.modelcreator.modstudio.project.ModWorkspace;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Manages Vintage Story lang/en.json and lang/ru.json files for a ModWorkspace.
 */
public class LangManager {

    private final ModWorkspace workspace;

    public LangManager(ModWorkspace workspace) {
        this.workspace = workspace;
    }

    public Map<String, String> load(String langCode) throws IOException {
        Map<String, String> entries = new LinkedHashMap<>();
        Path file = workspace.getLangFile(langCode);
        if (!Files.isRegularFile(file)) {
            return entries;
        }
        JsonObject obj = VsJson.readObject(file);
        for (Map.Entry<String, JsonElement> e : obj.entrySet()) {
            if (e.getValue().isJsonPrimitive()) {
                entries.put(e.getKey(), e.getValue().getAsString());
            }
        }
        return entries;
    }

    public void save(String langCode, Map<String, String> entries) throws IOException {
        JsonObject obj = new JsonObject();
        for (Map.Entry<String, String> e : entries.entrySet()) {
            if (e.getKey() != null && !e.getKey().isBlank()) {
                obj.addProperty(e.getKey().trim(), e.getValue() == null ? "" : e.getValue());
            }
        }
        VsJson.write(workspace.getLangFile(langCode), obj);
    }

    public void putAndSave(String langCode, Map<String, String> updates) throws IOException {
        Map<String, String> existing = load(langCode);
        existing.putAll(updates);
        save(langCode, existing);
    }

    public List<String> expectedItemKeys(ItemDocument item) {
        List<String> keys = new ArrayList<>();
        List<String> variants = item.expandVariantCodes();
        if (variants.isEmpty() && !item.getCode().isBlank()) {
            variants = List.of(item.getCode());
        }
        for (String code : variants) {
            keys.add("item-" + code);
            keys.add("itemdesc-" + code);
        }
        return keys;
    }
}
