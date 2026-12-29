package at.vintagestory.modelcreator.modstudio.narrative;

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
import java.util.Locale;
import java.util.Map;

/**
 * Lossless Vintage Story 1.22 document wrapper for both:
 * <ul>
 *   <li>Handbook guides: {@code assets/<modid>/config/handbook/*.json}</li>
 *   <li>Lore scrolls / books: {@code assets/<modid>/config/lore/*.json}</li>
 * </ul>
 * All edits mutate the underlying {@link JsonObject} in place so unknown properties
 * (such as {@code sortOrder} or custom mod fields) are preserved on round-trip save.
 */
public class HandbookLoreDocument {

    public enum Kind {
        HANDBOOK,
        LORE
    }

    private Kind kind;
    private JsonObject root;
    private Path filePath;

    public HandbookLoreDocument(Kind kind) {
        this(kind, new JsonObject(), null);
    }

    public HandbookLoreDocument(Kind kind, JsonObject root, Path filePath) {
        this.kind = kind != null ? kind : Kind.HANDBOOK;
        this.root = root != null ? root : new JsonObject();
        this.filePath = filePath;
    }

    /**
     * Loads a handbook or lore JSON file and automatically detects its {@link Kind}
     * from JSON fields and/or parent folder path.
     */
    public static HandbookLoreDocument load(Path path) throws IOException {
        JsonObject obj = VsJson.readObject(path);
        Kind detected = detectKind(path, obj);
        return new HandbookLoreDocument(detected, obj, path);
    }

    public static HandbookLoreDocument loadHandbook(Path path) throws IOException {
        return new HandbookLoreDocument(Kind.HANDBOOK, VsJson.readObject(path), path);
    }

    public static HandbookLoreDocument loadLore(Path path) throws IOException {
        return new HandbookLoreDocument(Kind.LORE, VsJson.readObject(path), path);
    }

    public static Kind detectKind(Path path, JsonObject obj) {
        if (obj != null) {
            if (obj.has("pageCode")) {
                return Kind.HANDBOOK;
            }
            if (obj.has("pieces")) {
                return Kind.LORE;
            }
        }
        if (path != null) {
            String norm = path.toAbsolutePath().normalize().toString().replace('\\', '/').toLowerCase(Locale.ROOT);
            if (norm.contains("/config/lore/") || norm.contains("/lore/")) {
                return Kind.LORE;
            }
            if (norm.contains("/config/handbook/") || norm.contains("/handbook/")) {
                return Kind.HANDBOOK;
            }
        }
        if (obj != null && obj.has("code") && !obj.has("text")) {
            return Kind.LORE;
        }
        return Kind.HANDBOOK;
    }

    public static HandbookLoreDocument createHandbookGuide(String modId, String slug) {
        String cleanMod = sanitizeSlug(modId, "mymod");
        String cleanSlug = sanitizeSlug(slug, "starterguide");
        String prefix = cleanMod + ":handbook-" + cleanSlug;

        HandbookLoreDocument doc = new HandbookLoreDocument(Kind.HANDBOOK);
        doc.setPageCode(prefix);
        doc.setTitle(prefix + "-title");
        doc.setText(prefix + "-text");
        return doc;
    }

    public static HandbookLoreDocument createLoreScroll(String modId, String slug, String category) {
        String cleanMod = sanitizeSlug(modId, "mymod");
        String cleanSlug = sanitizeSlug(slug, "chronicle");
        String cleanCategory = (category == null || category.isBlank()) ? "villager" : category.trim();
        String keyBase = cleanMod + ":lore-" + cleanSlug;

        HandbookLoreDocument doc = new HandbookLoreDocument(Kind.LORE);
        doc.setCode(cleanSlug);
        doc.setCategory(cleanCategory);
        doc.setTitle(keyBase + "-title");
        doc.setPieces(List.of(keyBase + "-piece1", keyBase + "-piece2"));
        return doc;
    }

    public void save(Path target) throws IOException {
        VsJson.write(target, root);
        this.filePath = target;
    }

    public Kind getKind() {
        return kind;
    }

    public JsonObject getRoot() {
        return root;
    }

    public void replaceRoot(JsonObject newRoot) {
        this.root = newRoot != null ? newRoot : new JsonObject();
    }

    public void replaceFromJson(String jsonText) {
        JsonObject parsed = VsJson.parseObject(jsonText);
        if (parsed.has("pieces")) {
            this.kind = Kind.LORE;
        } else if (parsed.has("pageCode")) {
            this.kind = Kind.HANDBOOK;
        }
        this.root = parsed;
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

    // ===== Handbook Fields =====

    public String getPageCode() {
        return VsJson.getString(root, "pageCode", "");
    }

    public void setPageCode(String pageCode) {
        VsJson.setOrRemoveString(root, "pageCode", pageCode);
    }

    public String getTitle() {
        return VsJson.getString(root, "title", "");
    }

    public void setTitle(String title) {
        VsJson.setOrRemoveString(root, "title", title);
    }

    public String getText() {
        return VsJson.getString(root, "text", "");
    }

    public void setText(String text) {
        VsJson.setOrRemoveString(root, "text", text);
    }

    public String getCategoryCode() {
        return VsJson.getString(root, "categoryCode", "");
    }

    public void setCategoryCode(String categoryCode) {
        VsJson.setOrRemoveString(root, "categoryCode", categoryCode);
    }

    public Integer getSortOrder() {
        return VsJson.getInt(root, "sortOrder");
    }

    public void setSortOrder(Integer sortOrder) {
        if (sortOrder == null) {
            root.remove("sortOrder");
        } else {
            root.addProperty("sortOrder", sortOrder);
        }
    }

    // ===== Lore Fields =====

    public String getCode() {
        return VsJson.getString(root, "code", "");
    }

    public void setCode(String code) {
        VsJson.setOrRemoveString(root, "code", code);
    }

    public String getCategory() {
        return VsJson.getString(root, "category", "");
    }

    public void setCategory(String category) {
        VsJson.setOrRemoveString(root, "category", category);
    }

    public List<String> getPieces() {
        return VsJson.getStringList(root, "pieces");
    }

    public void setPieces(List<String> pieces) {
        if (pieces == null) {
            root.remove("pieces");
            return;
        }
        JsonArray arr = new JsonArray();
        for (String p : pieces) {
            if (p != null && !p.isBlank()) {
                arr.add(p.trim());
            }
        }
        if (arr.isEmpty()) {
            root.remove("pieces");
        } else {
            root.add("pieces", arr);
        }
    }

    public void addPiece(String pieceKey) {
        if (pieceKey == null || pieceKey.isBlank()) {
            return;
        }
        JsonArray arr = VsJson.getArray(root, "pieces");
        if (arr == null) {
            arr = new JsonArray();
            root.add("pieces", arr);
        }
        arr.add(pieceKey.trim());
    }

    public void updatePiece(int index, String pieceKey) {
        JsonArray arr = VsJson.getArray(root, "pieces");
        if (arr == null || index < 0 || index >= arr.size()) {
            return;
        }
        if (pieceKey == null || pieceKey.isBlank()) {
            arr.remove(index);
            if (arr.isEmpty()) {
                root.remove("pieces");
            }
            return;
        }
        arr.set(index, new JsonPrimitive(pieceKey.trim()));
    }

    public void removePiece(int index) {
        JsonArray arr = VsJson.getArray(root, "pieces");
        if (arr == null || index < 0 || index >= arr.size()) {
            return;
        }
        arr.remove(index);
        if (arr.isEmpty()) {
            root.remove("pieces");
        }
    }

    public void movePiece(int fromIndex, int toIndex) {
        JsonArray arr = VsJson.getArray(root, "pieces");
        if (arr == null || fromIndex < 0 || fromIndex >= arr.size()
                || toIndex < 0 || toIndex >= arr.size() || fromIndex == toIndex) {
            return;
        }
        List<JsonElement> elements = new ArrayList<>(arr.size());
        for (JsonElement el : arr) {
            elements.add(el);
        }
        JsonElement moved = elements.remove(fromIndex);
        elements.add(toIndex, moved);
        JsonArray reordered = new JsonArray();
        for (JsonElement el : elements) {
            reordered.add(el);
        }
        root.add("pieces", reordered);
    }

    // ===== Localization Helper =====

    /**
     * Builds a map of recommended localization keys and placeholder values suitable
     * for pasting into {@code assets/<modid>/lang/en.json} or {@code lang/ru.json}.
     */
    public Map<String, String> suggestLangEntries() {
        Map<String, String> entries = new LinkedHashMap<>();
        if (kind == Kind.HANDBOOK) {
            String titleKey = stripDomainPrefix(getTitle());
            String textKey = stripDomainPrefix(getText());
            String pageCode = getPageCode();
            String humanTitle = humanizeSlug(pageCode.isBlank() ? titleKey : pageCode);

            if (!titleKey.isBlank()) {
                entries.put(titleKey, humanTitle);
            }
            if (!textKey.isBlank()) {
                entries.put(textKey, "<strong>" + humanTitle + "</strong><br><br>Describe your mod guide or mechanic here.");
            }
            String categoryCode = getCategoryCode();
            if (!categoryCode.isBlank()) {
                entries.put("handbook-category-" + stripDomainPrefix(categoryCode), humanizeSlug(categoryCode));
            }
        } else {
            String titleKey = stripDomainPrefix(getTitle());
            String code = getCode();
            String humanTitle = humanizeSlug(code.isBlank() ? titleKey : code);
            if (!titleKey.isBlank()) {
                entries.put(titleKey, humanTitle);
            }
            List<String> pieces = getPieces();
            for (int i = 0; i < pieces.size(); i++) {
                String pieceKey = stripDomainPrefix(pieces.get(i));
                if (!pieceKey.isBlank()) {
                    entries.put(pieceKey, "Part " + (i + 1) + ": Write the lore excerpt here...");
                }
            }
        }
        return entries;
    }

    private static String stripDomainPrefix(String key) {
        if (key == null) return "";
        String trimmed = key.trim();
        int colon = trimmed.indexOf(':');
        return colon >= 0 && colon + 1 < trimmed.length() ? trimmed.substring(colon + 1) : trimmed;
    }

    private static String sanitizeSlug(String raw, String fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        String cleaned = raw.trim().toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9_-]+", "-")
                .replaceAll("-+", "-")
                .replaceAll("^-|-$", "");
        return cleaned.isEmpty() ? fallback : cleaned;
    }

    private static String humanizeSlug(String raw) {
        if (raw == null || raw.isBlank()) {
            return "Untitled";
        }
        String s = stripDomainPrefix(raw)
                .replace("-title", "")
                .replace("-text", "")
                .replace("handbook-", "")
                .replace("lore-", "")
                .replace('_', ' ')
                .replace('-', ' ')
                .trim();
        if (s.isEmpty()) {
            return "Untitled";
        }
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
