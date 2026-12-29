package at.vintagestory.modelcreator.modstudio.media;

import at.vintagestory.modelcreator.modstudio.items.ItemDocument;
import at.vintagestory.modelcreator.modstudio.json.VsJson;
import at.vintagestory.modelcreator.modstudio.project.ModWorkspace;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Global localization document for an entire Vintage Story mod ({@code assets/<modid>/lang/*.json}).
 * <p>
 * Supports all language JSON files present in {@code lang/} ({@code en}, {@code ru}, and any additional
 * language codes), scans mod assets (items, blocks, entities, recipes, handbook, lore, character classes,
 * traits, dialogs, and other configs) to discover expected localization keys, and saves losslessly without
 * discarding unknown or custom keys.
 */
public class GlobalLangDocument {

    public static final String CAT_ITEM = "item";
    public static final String CAT_BLOCK = "block";
    public static final String CAT_ENTITY = "entity";
    public static final String CAT_RECIPE = "recipe";
    public static final String CAT_HANDBOOK = "handbook";
    public static final String CAT_LORE = "lore";
    public static final String CAT_CLASS = "class";
    public static final String CAT_TRAIT = "trait";
    public static final String CAT_CONFIG = "config";
    public static final String CAT_DIALOG = "dialog";
    public static final String CAT_EXISTING = "existing";

    public static final List<String> ALL_CATEGORIES = List.of(
            CAT_ITEM, CAT_BLOCK, CAT_ENTITY, CAT_RECIPE,
            CAT_HANDBOOK, CAT_LORE, CAT_CLASS, CAT_TRAIT,
            CAT_CONFIG, CAT_DIALOG, CAT_EXISTING
    );

    private static final int MAX_EXPANDED_VARIANTS = 2048;

    private static final Set<String> LANG_FIELD_NAMES = Set.of(
            "langkey", "dialogtitle", "title", "text", "name",
            "label", "tooltip", "description", "header", "buttontext",
            "displayname", "subtitle"
    );

    private static final Set<String> DIALOG_LANG_FIELD_NAMES = Set.of(
            "langkey", "dialogtitle", "title", "text", "name",
            "label", "tooltip", "description", "header", "buttontext",
            "displayname", "subtitle", "value"
    );

    private static final Comparator<String> DETERMINISTIC_KEY_ORDER =
            String.CASE_INSENSITIVE_ORDER.thenComparing(Comparator.naturalOrder());

    /**
     * Snapshot row representing a single localization key with its source category and EN/RU status.
     */
    public record LangRow(
            String key,
            String category,
            String enValue,
            String ruValue,
            boolean missingEn,
            boolean missingRu
    ) {
    }

    private final Map<String, LinkedHashMap<String, String>> translations = new LinkedHashMap<>();
    private final Map<String, List<String>> originalKeyOrder = new LinkedHashMap<>();
    private final LinkedHashMap<String, String> keyCategories = new LinkedHashMap<>();

    public GlobalLangDocument() {
        ensureLanguage("en");
        ensureLanguage("ru");
    }

    /**
     * Creates a new {@link GlobalLangDocument}, loads all existing {@code lang/*.json} files,
     * and scans the entire workspace for localization keys.
     */
    public static GlobalLangDocument loadAndScan(ModWorkspace workspace) {
        GlobalLangDocument doc = new GlobalLangDocument();
        if (workspace != null) {
            doc.scanWorkspace(workspace);
        }
        return doc;
    }

    /**
     * Ensures that a language map exists for the given language code (normalized to lower-case).
     */
    public void ensureLanguage(String langCode) {
        String norm = normalizeLangCode(langCode);
        if (norm.isEmpty()) {
            return;
        }
        translations.computeIfAbsent(norm, k -> new LinkedHashMap<>());
        originalKeyOrder.computeIfAbsent(norm, k -> new ArrayList<>());
    }

    /**
     * Loads all existing {@code assets/<modid>/lang/*.json} files into this document,
     * preserving their key order and unknown/custom entries.
     */
    public void loadExistingLanguages(ModWorkspace workspace) {
        translations.clear();
        originalKeyOrder.clear();
        keyCategories.clear();
        ensureLanguage("en");
        ensureLanguage("ru");

        if (workspace == null) {
            return;
        }
        Path langDir = workspace.getLangDir();
        if (!Files.isDirectory(langDir)) {
            return;
        }

        List<Path> langFiles = new ArrayList<>();
        try (Stream<Path> stream = Files.list(langDir)) {
            stream.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".json"))
                    .sorted(Comparator.comparing(p -> p.getFileName().toString().toLowerCase(Locale.ROOT)))
                    .forEach(langFiles::add);
        } catch (IOException ignored) {
            return;
        }

        for (Path file : langFiles) {
            String fileName = file.getFileName().toString();
            String code = normalizeLangCode(fileName.substring(0, fileName.length() - 5));
            if (code.isEmpty()) {
                continue;
            }
            try {
                LinkedHashMap<String, String> loaded = loadLanguage(file);
                translations.put(code, loaded);
                originalKeyOrder.put(code, new ArrayList<>(loaded.keySet()));
                for (String k : loaded.keySet()) {
                    registerDiscoveredKey(k, CAT_EXISTING);
                }
            } catch (Exception ignored) {
                // Resilient to malformed JSON files
                ensureLanguage(code);
            }
        }
    }

    /**
     * Reloads existing {@code lang/*.json} files and scans the entire mod workspace
     * (items, blocks, entities, recipes, handbook, lore, character classes, traits, dialogs, configs).
     * Resilient to missing directories or corrupted JSON files.
     */
    public void scanWorkspace(ModWorkspace workspace) {
        loadExistingLanguages(workspace);
        if (workspace == null) {
            return;
        }
        String modId = workspace.getModId();
        Path domainDir = workspace.getAssetsDomainDir();

        scanItems(workspace, modId);
        scanBlocks(workspace, modId);
        scanEntities(workspace, modId);
        scanRecipes(domainDir.resolve("recipes"), modId);
        scanHandbook(domainDir.resolve("config").resolve("handbook"), modId);
        scanHandbook(domainDir.resolve("handbook"), modId);
        scanLore(domainDir.resolve("config").resolve("lore"), modId);
        scanLore(domainDir.resolve("lore"), modId);
        scanCharacterClasses(domainDir.resolve("config"), modId);
        scanTraits(domainDir.resolve("config"), modId);
        scanDialogs(domainDir.resolve("dialog"), modId);
        scanOtherConfigs(domainDir.resolve("config"), modId);
    }

    private void scanItems(ModWorkspace workspace, String modId) {
        for (Path file : workspace.listItemTypes()) {
            try {
                ItemDocument doc = ItemDocument.load(file);
                List<String> codes = doc.expandVariantCodes();
                if (codes.isEmpty() && !doc.getCode().isBlank()) {
                    codes = List.of(doc.getCode());
                }
                for (String code : codes) {
                    registerDiscoveredKey("item-" + code, CAT_ITEM);
                    registerDiscoveredKey("itemdesc-" + code, CAT_ITEM);
                }
                extractHandbookAttributeKeys(doc.getRoot(), modId, CAT_ITEM);
            } catch (Exception ignored) {
                // Skip broken item JSON safely
            }
        }
    }

    private void scanBlocks(ModWorkspace workspace, String modId) {
        for (Path file : workspace.listBlockTypes()) {
            try {
                JsonObject root = VsJson.readObject(file);
                List<String> codes = expandVariantCodes(root);
                for (String code : codes) {
                    registerDiscoveredKey("block-" + code, CAT_BLOCK);
                    registerDiscoveredKey("blockdesc-" + code, CAT_BLOCK);
                    String helpKey = "blockhelp-" + code;
                    if (hasKeyInAnyLanguage(helpKey)) {
                        registerDiscoveredKey(helpKey, CAT_BLOCK);
                    }
                }
                extractHandbookAttributeKeys(root, modId, CAT_BLOCK);
            } catch (Exception ignored) {
                // Skip broken block JSON safely
            }
        }
    }

    private void scanEntities(ModWorkspace workspace, String modId) {
        for (Path file : workspace.listEntities()) {
            try {
                JsonObject root = VsJson.readObject(file);
                List<String> codes = expandVariantCodes(root);
                for (String code : codes) {
                    registerDiscoveredKey("item-creature-" + code, CAT_ENTITY);
                    registerDiscoveredKey("entity-" + code, CAT_ENTITY);
                }
                extractHandbookAttributeKeys(root, modId, CAT_ENTITY);
            } catch (Exception ignored) {
                // Skip broken entity JSON safely
            }
        }
    }

    private void scanRecipes(Path recipesDir, String modId) {
        for (Path file : listJsonFilesSafe(recipesDir)) {
            try {
                JsonElement el = VsJson.read(file);
                for (JsonObject obj : extractTopLevelObjects(el)) {
                    String name = VsJson.getString(obj, "name", "");
                    if (looksLikeLangKey(name)) {
                        registerNormalizedKey(name, modId, CAT_RECIPE);
                    }
                    String recipeGroup = VsJson.getString(obj, "recipeGroupName", "");
                    if (looksLikeLangKey(recipeGroup)) {
                        registerNormalizedKey(recipeGroup, modId, CAT_RECIPE);
                    }
                    JsonElement hb = obj.get("handbook");
                    if (hb != null && hb.isJsonObject()) {
                        extractExplicitLangFields(hb.getAsJsonObject(), modId, CAT_RECIPE);
                    } else if (hb != null && hb.isJsonPrimitive() && looksLikeLangKey(hb.getAsString())) {
                        registerNormalizedKey(hb.getAsString(), modId, CAT_RECIPE);
                    }
                }
            } catch (Exception ignored) {
                // Skip broken recipe JSON safely
            }
        }
    }

    private void scanHandbook(Path handbookDir, String modId) {
        for (Path file : listJsonFilesSafe(handbookDir)) {
            try {
                JsonElement el = VsJson.read(file);
                for (JsonObject obj : extractTopLevelObjects(el)) {
                    String pageCode = VsJson.getString(obj, "pageCode", "");
                    String title = VsJson.getString(obj, "title", "");
                    String text = VsJson.getString(obj, "text", "");
                    if (!title.isBlank()) {
                        registerNormalizedKey(title, modId, CAT_HANDBOOK);
                    }
                    if (!text.isBlank()) {
                        registerNormalizedKey(text, modId, CAT_HANDBOOK);
                    }
                    if (!pageCode.isBlank() && title.isBlank() && text.isBlank()) {
                        String normPage = stripOwnDomain(pageCode, modId);
                        if (normPage != null && !normPage.isBlank()) {
                            registerDiscoveredKey(normPage + "-title", CAT_HANDBOOK);
                            registerDiscoveredKey(normPage + "-text", CAT_HANDBOOK);
                        }
                    }
                }
            } catch (Exception ignored) {
                // Skip broken handbook JSON safely
            }
        }
    }

    private void scanLore(Path loreDir, String modId) {
        for (Path file : listJsonFilesSafe(loreDir)) {
            try {
                JsonElement el = VsJson.read(file);
                for (JsonObject obj : extractTopLevelObjects(el)) {
                    String code = VsJson.getString(obj, "code", "");
                    String title = VsJson.getString(obj, "title", "");
                    if (!title.isBlank()) {
                        registerNormalizedKey(title, modId, CAT_LORE);
                    } else if (!code.isBlank()) {
                        String normCode = stripOwnDomain(code, modId);
                        if (normCode != null && !normCode.isBlank()) {
                            registerDiscoveredKey("lore-" + normCode + "-title", CAT_LORE);
                        }
                    }

                    List<String> texts = VsJson.getStringList(obj, "texts");
                    for (String t : texts) {
                        if (looksLikeLangKey(t) || !t.contains(" ")) {
                            registerNormalizedKey(t, modId, CAT_LORE);
                        }
                    }

                    List<String> pieceIds = new java.util.ArrayList<>(VsJson.getStringList(obj, "pieceIds"));
                    pieceIds.addAll(VsJson.getStringList(obj, "pieces"));
                    for (String piece : pieceIds) {
                        if (piece.isBlank()) {
                            continue;
                        }
                        if (piece.startsWith("lore-") || piece.contains(":")) {
                            registerNormalizedKey(piece, modId, CAT_LORE);
                        } else if (!code.isBlank()) {
                            String normCode = stripOwnDomain(code, modId);
                            if (normCode != null && !normCode.isBlank()) {
                                registerDiscoveredKey("lore-" + normCode + "-" + piece, CAT_LORE);
                            }
                        } else {
                            registerDiscoveredKey("lore-" + piece, CAT_LORE);
                        }
                    }
                }
            } catch (Exception ignored) {
                // Skip broken lore JSON safely
            }
        }
    }

    private void scanCharacterClasses(Path configDir, String modId) {
        List<Path> files = new ArrayList<>();
        Path single = configDir.resolve("characterclasses.json");
        if (Files.isRegularFile(single)) {
            files.add(single);
        }
        files.addAll(listJsonFilesSafe(configDir.resolve("characterclasses")));

        for (Path file : files) {
            try {
                JsonElement el = VsJson.read(file);
                for (JsonObject obj : extractTopLevelObjects(el)) {
                    String code = VsJson.getString(obj, "code", "");
                    if (!code.isBlank()) {
                        String norm = stripOwnDomain(code, modId);
                        if (norm != null && !norm.isBlank()) {
                            registerDiscoveredKey("characterclass-" + norm, CAT_CLASS);
                            registerDiscoveredKey("characterdesc-" + norm, CAT_CLASS);
                        }
                    }
                }
            } catch (Exception ignored) {
                // Skip broken characterclasses JSON safely
            }
        }
    }

    private void scanTraits(Path configDir, String modId) {
        List<Path> files = new ArrayList<>();
        Path single = configDir.resolve("traits.json");
        if (Files.isRegularFile(single)) {
            files.add(single);
        }
        files.addAll(listJsonFilesSafe(configDir.resolve("traits")));

        for (Path file : files) {
            try {
                JsonElement el = VsJson.read(file);
                for (JsonObject obj : extractTopLevelObjects(el)) {
                    String code = VsJson.getString(obj, "code", "");
                    if (!code.isBlank()) {
                        String norm = stripOwnDomain(code, modId);
                        if (norm != null && !norm.isBlank()) {
                            registerDiscoveredKey("trait-" + norm, CAT_TRAIT);
                            registerDiscoveredKey("traitdesc-" + norm, CAT_TRAIT);
                        }
                    }
                }
            } catch (Exception ignored) {
                // Skip broken traits JSON safely
            }
        }
    }

    private void scanDialogs(Path dialogDir, String modId) {
        for (Path file : listJsonFilesSafe(dialogDir)) {
            try {
                JsonElement el = VsJson.read(file);
                extractExplicitLangFields(el, modId, CAT_DIALOG, DIALOG_LANG_FIELD_NAMES);
            } catch (Exception ignored) {
                // Skip broken dialog JSON safely
            }
        }
    }

    private void scanOtherConfigs(Path configDir, String modId) {
        if (!Files.isDirectory(configDir)) {
            return;
        }
        Path handbookSub = configDir.resolve("handbook").toAbsolutePath().normalize();
        Path loreSub = configDir.resolve("lore").toAbsolutePath().normalize();
        Path classesSub = configDir.resolve("characterclasses").toAbsolutePath().normalize();
        Path traitsSub = configDir.resolve("traits").toAbsolutePath().normalize();
        Path classesFile = configDir.resolve("characterclasses.json").toAbsolutePath().normalize();
        Path traitsFile = configDir.resolve("traits.json").toAbsolutePath().normalize();

        for (Path file : listJsonFilesSafe(configDir)) {
            Path norm = file.toAbsolutePath().normalize();
            if (norm.startsWith(handbookSub) || norm.startsWith(loreSub)
                    || norm.startsWith(classesSub) || norm.startsWith(traitsSub)
                    || norm.equals(classesFile) || norm.equals(traitsFile)) {
                continue;
            }
            try {
                JsonElement el = VsJson.read(file);
                extractExplicitLangFields(el, modId, CAT_CONFIG);
            } catch (Exception ignored) {
                // Skip broken config JSON safely
            }
        }
    }

    private void extractHandbookAttributeKeys(JsonObject root, String modId, String category) {
        JsonObject attrs = VsJson.getObject(root, "attributes");
        if (attrs == null) {
            return;
        }
        JsonObject handbook = VsJson.getObject(attrs, "handbook");
        if (handbook == null) {
            return;
        }
        JsonArray sections = VsJson.getArray(handbook, "extraSections");
        if (sections != null) {
            for (JsonElement secEl : sections) {
                if (!secEl.isJsonObject()) continue;
                JsonObject sec = secEl.getAsJsonObject();
                String title = VsJson.getString(sec, "title", "");
                String text = VsJson.getString(sec, "text", "");
                if (looksLikeLangKey(title)) {
                    registerNormalizedKey(title, modId, category);
                }
                if (looksLikeLangKey(text)) {
                    registerNormalizedKey(text, modId, category);
                }
            }
        }
    }

    private void extractExplicitLangFields(JsonElement element, String modId, String category) {
        extractExplicitLangFields(element, modId, category, LANG_FIELD_NAMES);
    }

    private void extractExplicitLangFields(JsonElement element, String modId, String category, Set<String> fieldNames) {
        if (element == null || element.isJsonNull()) {
            return;
        }
        if (element.isJsonArray()) {
            for (JsonElement child : element.getAsJsonArray()) {
                extractExplicitLangFields(child, modId, category, fieldNames);
            }
            return;
        }
        if (!element.isJsonObject()) {
            return;
        }
        JsonObject obj = element.getAsJsonObject();
        for (Map.Entry<String, JsonElement> entry : obj.entrySet()) {
            String field = entry.getKey();
            JsonElement val = entry.getValue();
            if (val == null || val.isJsonNull()) {
                continue;
            }
            if (val.isJsonPrimitive() && val.getAsJsonPrimitive().isString()) {
                String lowerField = field.toLowerCase(Locale.ROOT);
                if (fieldNames.contains(lowerField)) {
                    String s = val.getAsString().trim();
                    if (looksLikeLangKey(s)) {
                        registerNormalizedKey(s, modId, category);
                    }
                }
            } else if (val.isJsonObject() || val.isJsonArray()) {
                extractExplicitLangFields(val, modId, category, fieldNames);
            }
        }
    }

    private void registerNormalizedKey(String rawKey, String modId, String category) {
        String norm = stripOwnDomain(rawKey, modId);
        if (norm != null && !norm.isBlank()) {
            registerDiscoveredKey(norm, category);
        }
    }

    private void registerDiscoveredKey(String key, String category) {
        if (key == null || key.isBlank()) {
            return;
        }
        String clean = key.trim();
        String existing = keyCategories.get(clean);
        if (existing == null || (CAT_EXISTING.equals(existing) && !CAT_EXISTING.equals(category))) {
            keyCategories.put(clean, category == null || category.isBlank() ? CAT_EXISTING : category);
        }
    }

    private boolean hasKeyInAnyLanguage(String key) {
        for (LinkedHashMap<String, String> map : translations.values()) {
            if (map.containsKey(key)) {
                return true;
            }
        }
        return false;
    }

    // ===== Synchronization & CRUD =====

    /**
     * Adds all discovered/known keys that are absent from {@code en} and {@code ru}
     * (and any other loaded language maps) as empty strings so they are ready for translation and saving.
     *
     * @return number of missing language entries added across all loaded languages
     */
    public int syncMissingKeys() {
        return syncMissingKeys(false);
    }

    /**
     * Adds all missing keys to all loaded languages.
     *
     * @param autoFillEnFromKey if {@code true}, generates a readable fallback English label for blank EN keys
     * @return number of entries added or populated
     */
    public int syncMissingKeys(boolean autoFillEnFromKey) {
        ensureLanguage("en");
        ensureLanguage("ru");
        List<String> keys = getAllKeys();
        int added = 0;
        for (String lang : translations.keySet()) {
            LinkedHashMap<String, String> map = translations.get(lang);
            for (String key : keys) {
                if (!map.containsKey(key)) {
                    String val = (autoFillEnFromKey && "en".equals(lang)) ? humanizeKey(key) : "";
                    map.put(key, val);
                    added++;
                } else if (autoFillEnFromKey && "en".equals(lang) && isBlank(map.get(key))) {
                    map.put(key, humanizeKey(key));
                    added++;
                }
            }
        }
        return added;
    }

    /**
     * Returns all available language codes ({@code en} and {@code ru} first, followed by any others sorted).
     */
    public List<String> getLanguages() {
        List<String> result = new ArrayList<>();
        if (translations.containsKey("en")) result.add("en");
        if (translations.containsKey("ru")) result.add("ru");
        List<String> others = new ArrayList<>();
        for (String lang : translations.keySet()) {
            if (!"en".equals(lang) && !"ru".equals(lang)) {
                others.add(lang);
            }
        }
        others.sort(String.CASE_INSENSITIVE_ORDER);
        result.addAll(others);
        return Collections.unmodifiableList(result);
    }

    /**
     * Returns all known localization keys (union of discovered asset keys and keys loaded from {@code lang/*.json}).
     */
    public List<String> getAllKeys() {
        Set<String> all = new LinkedHashSet<>(keyCategories.keySet());
        for (LinkedHashMap<String, String> map : translations.values()) {
            all.addAll(map.keySet());
        }
        return new ArrayList<>(all);
    }

    /**
     * Returns structured {@link LangRow} entries for all keys.
     */
    public List<LangRow> getRows() {
        List<String> keys = getAllKeys();
        List<LangRow> rows = new ArrayList<>(keys.size());
        for (String key : keys) {
            String en = getValue("en", key);
            String ru = getValue("ru", key);
            rows.add(new LangRow(
                    key,
                    getSourceCategory(key),
                    en,
                    ru,
                    en.isBlank(),
                    ru.isBlank()
            ));
        }
        return rows;
    }

    public String getValue(String langCode, String key) {
        if (langCode == null || key == null) {
            return "";
        }
        LinkedHashMap<String, String> map = translations.get(normalizeLangCode(langCode));
        if (map == null) {
            return "";
        }
        String val = map.get(key);
        return val != null ? val : "";
    }

    public boolean hasKey(String langCode, String key) {
        if (langCode == null || key == null) {
            return false;
        }
        LinkedHashMap<String, String> map = translations.get(normalizeLangCode(langCode));
        return map != null && map.containsKey(key);
    }

    public void setValue(String langCode, String key, String value) {
        if (langCode == null || key == null || key.isBlank()) {
            return;
        }
        String normLang = normalizeLangCode(langCode);
        String cleanKey = key.trim();
        ensureLanguage(normLang);
        translations.get(normLang).put(cleanKey, value == null ? "" : value);
        keyCategories.putIfAbsent(cleanKey, CAT_EXISTING);
    }

    public void addKey(String key, String enValue, String ruValue) {
        addKey(key, CAT_EXISTING, enValue, ruValue);
    }

    public void addKey(String key, String category, String enValue, String ruValue) {
        if (key == null || key.isBlank()) {
            return;
        }
        String cleanKey = key.trim();
        registerDiscoveredKey(cleanKey, category == null || category.isBlank() ? CAT_EXISTING : category);
        ensureLanguage("en");
        ensureLanguage("ru");
        translations.get("en").put(cleanKey, enValue == null ? "" : enValue);
        translations.get("ru").put(cleanKey, ruValue == null ? "" : ruValue);
    }

    public boolean removeKey(String key) {
        if (key == null || key.isBlank()) {
            return false;
        }
        String cleanKey = key.trim();
        boolean removed = keyCategories.remove(cleanKey) != null;
        for (LinkedHashMap<String, String> map : translations.values()) {
            if (map.remove(cleanKey) != null) {
                removed = true;
            }
        }
        for (List<String> order : originalKeyOrder.values()) {
            order.remove(cleanKey);
        }
        return removed;
    }

    public String getSourceCategory(String key) {
        if (key == null) {
            return CAT_EXISTING;
        }
        return keyCategories.getOrDefault(key.trim(), CAT_EXISTING);
    }

    public int getTotalKeyCount() {
        return getAllKeys().size();
    }

    public int getMissingEnCount() {
        return getMissingCount("en");
    }

    public int getMissingRuCount() {
        return getMissingCount("ru");
    }

    public int getMissingCount(String langCode) {
        int missing = 0;
        for (String key : getAllKeys()) {
            if (getValue(langCode, key).isBlank()) {
                missing++;
            }
        }
        return missing;
    }

    public Map<String, String> getLanguageMap(String langCode) {
        LinkedHashMap<String, String> map = translations.get(normalizeLangCode(langCode));
        if (map == null) {
            return Collections.emptyMap();
        }
        return Collections.unmodifiableMap(new LinkedHashMap<>(map));
    }

    // ===== Persistence =====

    public void save(ModWorkspace workspace) throws IOException {
        save(workspace, false);
    }

    public void save(ModWorkspace workspace, boolean sortKeys) throws IOException {
        if (workspace == null) {
            throw new IllegalArgumentException("Workspace must not be null");
        }
        for (String lang : getLanguages()) {
            saveLanguage(workspace, lang, sortKeys);
        }
    }

    public void saveLanguage(ModWorkspace workspace, String langCode, boolean sortKeys) throws IOException {
        if (workspace == null) {
            throw new IllegalArgumentException("Workspace must not be null");
        }
        String normLang = normalizeLangCode(langCode);
        if (normLang.isEmpty()) {
            throw new IllegalArgumentException("Language code must not be blank");
        }
        LinkedHashMap<String, String> map = translations.getOrDefault(normLang, new LinkedHashMap<>());
        Map<String, String> ordered = buildDeterministicOrderedMap(normLang, map, sortKeys);
        saveLanguageToPath(workspace.getLangFile(normLang), ordered, sortKeys);
        originalKeyOrder.put(normLang, new ArrayList<>(ordered.keySet()));
    }

    public static LinkedHashMap<String, String> loadLanguage(Path file) throws IOException {
        LinkedHashMap<String, String> entries = new LinkedHashMap<>();
        if (file == null || !Files.isRegularFile(file)) {
            return entries;
        }
        JsonObject obj = VsJson.readObject(file);
        for (Map.Entry<String, JsonElement> e : obj.entrySet()) {
            if (e.getKey() == null || e.getKey().isBlank()) {
                continue;
            }
            if (e.getValue() != null && e.getValue().isJsonPrimitive()) {
                entries.put(e.getKey(), e.getValue().getAsString());
            } else if (e.getValue() != null && !e.getValue().isJsonNull()) {
                entries.put(e.getKey(), e.getValue().toString());
            }
        }
        return entries;
    }

    public static void saveLanguageToPath(Path file, Map<String, String> entries, boolean sortKeys) throws IOException {
        if (file == null) {
            throw new IllegalArgumentException("Target path must not be null");
        }
        List<String> keys = new ArrayList<>();
        if (entries != null) {
            for (String k : entries.keySet()) {
                if (k != null && !k.isBlank()) {
                    keys.add(k);
                }
            }
        }
        if (sortKeys) {
            keys.sort(DETERMINISTIC_KEY_ORDER);
        }
        JsonObject obj = new JsonObject();
        for (String key : keys) {
            String val = entries.get(key);
            obj.addProperty(key, val == null ? "" : val);
        }
        VsJson.write(file, obj);
    }

    private Map<String, String> buildDeterministicOrderedMap(String langCode, Map<String, String> map, boolean sortKeys) {
        LinkedHashMap<String, String> ordered = new LinkedHashMap<>();
        if (sortKeys) {
            List<String> sortedKeys = new ArrayList<>(map.keySet());
            sortedKeys.sort(DETERMINISTIC_KEY_ORDER);
            for (String k : sortedKeys) {
                ordered.put(k, map.get(k));
            }
            return ordered;
        }
        // Keep original loaded order first, then append new keys in deterministic sorted order
        List<String> orig = originalKeyOrder.getOrDefault(langCode, List.of());
        for (String k : orig) {
            if (map.containsKey(k)) {
                ordered.put(k, map.get(k));
            }
        }
        List<String> addedKeys = new ArrayList<>();
        for (String k : map.keySet()) {
            if (!ordered.containsKey(k)) {
                addedKeys.add(k);
            }
        }
        addedKeys.sort(DETERMINISTIC_KEY_ORDER);
        for (String k : addedKeys) {
            ordered.put(k, map.get(k));
        }
        return ordered;
    }

    // ===== Static Helpers =====

    /**
     * Expands {@code code} + {@code variantgroups[].states} for Vintage Story JSON asset documents.
     */
    public static List<String> expandVariantCodes(JsonObject root) {
        String base = VsJson.getString(root, "code", "");
        if (base.isBlank()) {
            return List.of();
        }
        List<String> acc = new ArrayList<>();
        acc.add(base);

        JsonArray groups = VsJson.getArray(root, "variantgroups");
        if (groups == null) {
            return acc;
        }
        for (JsonElement gEl : groups) {
            if (!gEl.isJsonObject()) continue;
            JsonObject gObj = gEl.getAsJsonObject();
            List<String> states = VsJson.getStringList(gObj, "states");
            if (states.isEmpty()) continue;

            List<String> next = new ArrayList<>(Math.min(MAX_EXPANDED_VARIANTS, acc.size() * states.size()));
            outer:
            for (String prefix : acc) {
                for (String state : states) {
                    next.add(prefix + "-" + state);
                    if (next.size() >= MAX_EXPANDED_VARIANTS) {
                        break outer;
                    }
                }
            }
            acc = next;
        }
        return acc;
    }

    private static List<JsonObject> extractTopLevelObjects(JsonElement el) {
        List<JsonObject> out = new ArrayList<>();
        if (el == null || el.isJsonNull()) {
            return out;
        }
        if (el.isJsonObject()) {
            out.add(el.getAsJsonObject());
        } else if (el.isJsonArray()) {
            for (JsonElement child : el.getAsJsonArray()) {
                if (child != null && child.isJsonObject()) {
                    out.add(child.getAsJsonObject());
                }
            }
        }
        return out;
    }

    private static List<Path> listJsonFilesSafe(Path dir) {
        List<Path> results = new ArrayList<>();
        if (dir == null || !Files.isDirectory(dir)) {
            return results;
        }
        try (Stream<Path> stream = Files.walk(dir)) {
            stream.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".json"))
                    .sorted(Comparator.comparing(Path::toString))
                    .forEach(results::add);
        } catch (IOException ignored) {
        }
        return results;
    }

    private static String stripOwnDomain(String raw, String modId) {
        if (raw == null) {
            return null;
        }
        String s = raw.trim();
        if (s.isEmpty()) {
            return null;
        }
        int colon = s.indexOf(':');
        if (colon > 0) {
            String domain = s.substring(0, colon).trim();
            String rest = s.substring(colon + 1).trim();
            if ("game".equalsIgnoreCase(domain)) {
                return null;
            }
            if (modId != null && !modId.isBlank() && domain.equalsIgnoreCase(modId)) {
                return rest;
            }
            return s;
        }
        return s;
    }

    private static boolean looksLikeLangKey(String s) {
        if (s == null || s.isBlank() || s.length() > 160) {
            return false;
        }
        String t = s.trim();
        // Lang keys in VS do not contain whitespace, slashes, or HTML tags
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (Character.isWhitespace(c) || c == '/' || c == '\\' || c == '<' || c == '>' || c == '{' || c == '}') {
                return false;
            }
        }
        if (t.startsWith("#")) {
            return false;
        }
        return t.indexOf('-') > 0 || t.indexOf(':') > 0 || t.indexOf('.') > 0;
    }

    private static String normalizeLangCode(String code) {
        if (code == null) {
            return "";
        }
        return code.trim().toLowerCase(Locale.ROOT);
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    private static String humanizeKey(String key) {
        if (key == null || key.isBlank()) {
            return "";
        }
        String s = key;
        String[] prefixes = {
                "item-creature-", "itemdesc-", "item-",
                "blockdesc-", "blockhelp-", "block-",
                "entity-", "characterclass-", "characterdesc-",
                "traitdesc-", "trait-", "lore-", "handbook-"
        };
        for (String p : prefixes) {
            if (s.startsWith(p) && s.length() > p.length()) {
                s = s.substring(p.length());
                break;
            }
        }
        String[] parts = s.split("[-_]+");
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (part.isBlank()) continue;
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(Character.toUpperCase(part.charAt(0)));
            if (part.length() > 1) {
                sb.append(part.substring(1));
            }
        }
        return sb.toString();
    }
}
