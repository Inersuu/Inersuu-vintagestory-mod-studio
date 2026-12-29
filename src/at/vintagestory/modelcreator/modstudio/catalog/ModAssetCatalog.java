package at.vintagestory.modelcreator.modstudio.catalog;

import at.vintagestory.modelcreator.ModelCreator;
import at.vintagestory.modelcreator.modstudio.ModStudioContext;
import at.vintagestory.modelcreator.modstudio.json.VsJson;
import at.vintagestory.modelcreator.modstudio.project.ModWorkspace;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Indexes items and blocks from:
 * 1) Active ModWorkspace,
 * 2) Vanilla Vintage Story installation (vsGamePath),
 * 3) Installed mods in %APPDATA%\VintagestoryData\Mods (both folders and .zip archives).
 */
public final class ModAssetCatalog {

    public record ModSummary(String modId, String name, String version, Path sourcePath) {
        @Override
        public String toString() {
            return modId + " (" + name + " v" + version + ")";
        }
    }

    public record CatalogEntry(
            String type,         // "item" or "block"
            String fullCode,     // e.g. "game:fishingrod" or "chingishan:thermos"
            String modId,        // e.g. "game", "chingishan", "expandedfoods"
            String modVersion,   // e.g. "1.22.0", "1.0.0"
            String displayName,  // localized RU/EN name if found
            String searchBlob    // lowercase combined search text
    ) {
        public String formatForField(boolean allowBlockPrefix) {
            if (allowBlockPrefix && "block".equals(type)) {
                return "block:" + fullCode;
            }
            return fullCode;
        }

        public String formatPopupLabel() {
            StringBuilder sb = new StringBuilder();
            sb.append(fullCode);
            if (displayName != null && !displayName.isBlank()) {
                sb.append("  —  ").append(displayName);
            }
            sb.append("  [").append(type).append(" · ").append(modId);
            if (!"game".equals(modId) && modVersion != null && !modVersion.isBlank()) {
                sb.append(" v").append(modVersion);
            }
            sb.append("]");
            return sb.toString();
        }
    }

    private static final Pattern CODE_PATTERN = Pattern.compile("[\"']?code[\"']?\\s*:\\s*\"([^\"]+)\"");
    private static final ModAssetCatalog INSTANCE = new ModAssetCatalog();

    private final List<CatalogEntry> entries = new CopyOnWriteArrayList<>();
    private final List<ModSummary> installedMods = new CopyOnWriteArrayList<>();
    private final List<Runnable> onLoadedListeners = new CopyOnWriteArrayList<>();
    private volatile boolean loaded = false;
    private volatile boolean loading = false;

    private ModAssetCatalog() {
    }

    public static ModAssetCatalog getInstance() {
        return INSTANCE;
    }

    public boolean isLoaded() {
        return loaded;
    }

    public boolean isLoading() {
        return loading;
    }

    public void addOnLoadedListener(Runnable listener) {
        if (listener == null) return;
        if (loaded) {
            listener.run();
        } else {
            onLoadedListeners.add(listener);
        }
    }

    public int size() {
        return entries.size();
    }

    public List<ModSummary> getInstalledMods() {
        return List.copyOf(installedMods);
    }

    public void ensureLoadedAsync() {
        if (loaded || loading) return;
        refreshAsync();
    }

    public CompletableFuture<Void> refreshAsync() {
        if (loading) {
            return CompletableFuture.completedFuture(null);
        }
        loading = true;
        return CompletableFuture.runAsync(() -> {
            try {
                rebuildNow(
                        ModStudioContext.getActiveWorkspace(),
                        resolveGamePath(),
                        ModWorkspace.defaultModsFolder()
                );
            } finally {
                loading = false;
                loaded = true;
                List<Runnable> pending = new ArrayList<>(onLoadedListeners);
                onLoadedListeners.clear();
                for (Runnable r : pending) {
                    try {
                        r.run();
                    } catch (Exception ignored) {
                    }
                }
            }
        });
    }

    /**
     * Synchronous rebuild (also used directly by unit tests with custom paths).
     */
    public void rebuildNow(ModWorkspace activeWorkspace, Path gameDir, Path modsDir) {
        Map<String, CatalogEntry> dedup = new LinkedHashMap<>();
        List<ModSummary> discoveredMods = new ArrayList<>();

        // 1. Active workspace first (highest priority)
        String activeModId = null;
        if (activeWorkspace != null) {
            activeModId = activeWorkspace.getModId();
            String ver = activeWorkspace.getModInfo().getVersion();
            indexModFolder(activeWorkspace.getRootDir(), activeModId, ver, dedup);
        }

        // 2. Installed mods in VintagestoryData/Mods (folders + .zip archives)
        if (modsDir != null && Files.isDirectory(modsDir)) {
            try (Stream<Path> children = Files.list(modsDir)) {
                for (Path child : children.sorted().toList()) {
                    if (Files.isDirectory(child)) {
                        ModSummary summary = readModInfoFromFolder(child);
                        if (summary != null) {
                            discoveredMods.add(summary);
                            if (!summary.modId().equalsIgnoreCase(activeModId)) {
                                indexModFolder(child, summary.modId(), summary.version(), dedup);
                            }
                        }
                    } else if (Files.isRegularFile(child) && child.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".zip")) {
                        ModSummary summary = indexModZip(child, activeModId, dedup);
                        if (summary != null) {
                            discoveredMods.add(summary);
                        }
                    }
                }
            } catch (IOException ignored) {
            }
        }

        // 3. Vanilla Vintage Story assets (shared lang from assets/game/lang + itemtypes/blocktypes)
        if (gameDir != null && Files.isDirectory(gameDir.resolve("assets"))) {
            indexVanillaGame(gameDir.resolve("assets"), dedup);
        }

        entries.clear();
        entries.addAll(dedup.values());
        installedMods.clear();
        installedMods.addAll(discoveredMods);
        loaded = true;
    }

    public List<CatalogEntry> search(String rawQuery, int limit) {
        String q = rawQuery == null ? "" : rawQuery.trim().toLowerCase(Locale.ROOT);
        if (q.startsWith("block:")) q = q.substring(6).trim();
        else if (q.startsWith("item:")) q = q.substring(5).trim();

        if (q.isEmpty()) {
            return limit > 0 ? entries.stream().limit(limit).toList() : List.copyOf(entries);
        }

        String[] tokens = q.split("\\s+");
        record Scored(CatalogEntry entry, int score) {}
        List<Scored> matches = new ArrayList<>();

        for (CatalogEntry e : entries) {
            boolean ok = true;
            for (String tok : tokens) {
                if (!e.searchBlob().contains(tok)) {
                    ok = false;
                    break;
                }
            }
            if (!ok) continue;

            String codeLower = e.fullCode().toLowerCase(Locale.ROOT);
            String pathOnly = codeLower.contains(":") ? codeLower.substring(codeLower.indexOf(':') + 1) : codeLower;
            String nameLower = e.displayName().toLowerCase(Locale.ROOT);

            int score = 100;
            if (codeLower.equals(q) || pathOnly.equals(q)) score = 0;
            else if (pathOnly.startsWith(q) || codeLower.startsWith(q)) score = 10;
            else if (nameLower.startsWith(q)) score = 20;
            else if (pathOnly.contains(q)) score = 30;
            else if (nameLower.contains(q)) score = 40;

            if (codeLower.contains("*")) score += 5;
            if (!"game".equals(e.modId())) score -= 2; // Highlight mod items near top
            matches.add(new Scored(e, score));
        }

        var stream = matches.stream()
                .sorted(Comparator.comparingInt(Scored::score)
                        .thenComparing(s -> s.entry().fullCode()));
        if (limit > 0) {
            stream = stream.limit(limit);
        }
        return stream.map(Scored::entry).toList();
    }

    private static Path resolveGamePath() {
        ModStudioContext.ensureDefaultGamePath();
        if (ModelCreator.prefs == null) return null;
        String p = ModelCreator.prefs.get("vsGamePath", "");
        return (p != null && !p.isBlank()) ? Path.of(p) : null;
    }

    private ModSummary readModInfoFromFolder(Path modDir) {
        Path infoPath = modDir.resolve("modinfo.json");
        if (!Files.isRegularFile(infoPath)) return null;
        try {
            JsonObject obj = VsJson.readObject(infoPath);
            String modId = VsJson.getString(obj, "modid", "").trim().toLowerCase(Locale.ROOT);
            if (modId.isBlank()) return null;
            String name = VsJson.getString(obj, "name", modId);
            String ver = VsJson.getString(obj, "version", "1.0.0");
            return new ModSummary(modId, name, ver, modDir);
        } catch (Exception e) {
            return null;
        }
    }

    private void indexModFolder(Path modDir, String modId, String modVersion, Map<String, CatalogEntry> out) {
        Path assetsDir = modDir.resolve("assets");
        if (!Files.isDirectory(assetsDir)) return;

        try (Stream<Path> domains = Files.list(assetsDir)) {
            for (Path domainDir : domains.filter(Files::isDirectory).toList()) {
                String domain = domainDir.getFileName().toString().toLowerCase(Locale.ROOT);
                String targetDomain = ("survival".equals(domain) || "creative".equals(domain)) ? "game" : domain;
                Map<String, String> langEn = readLangMap(domainDir.resolve("lang/en.json"));
                Map<String, String> langRu = readLangMap(domainDir.resolve("lang/ru.json"));

                scanTypeFolder(domainDir.resolve("itemtypes"), "item", targetDomain, modId, modVersion, langEn, langRu, out);
                scanTypeFolder(domainDir.resolve("blocktypes"), "block", targetDomain, modId, modVersion, langEn, langRu, out);
                indexConcreteEntriesFromLang(targetDomain, modId, modVersion, langEn, langRu, out);
            }
        } catch (IOException ignored) {
        }
    }

    private void indexVanillaGame(Path gameAssetsDir, Map<String, CatalogEntry> out) {
        // In Vintage Story, vanilla translations for survival + game live in assets/game/lang/
        Map<String, String> langEn = new HashMap<>(readLangMap(gameAssetsDir.resolve("game/lang/en.json")));
        Map<String, String> langRu = new HashMap<>(readLangMap(gameAssetsDir.resolve("game/lang/ru.json")));
        langEn.putAll(readLangMap(gameAssetsDir.resolve("survival/lang/en.json")));
        langRu.putAll(readLangMap(gameAssetsDir.resolve("survival/lang/ru.json")));

        // 1. Index all concrete item-* / block-* entries directly from lang (captures all loadFromProperties variants!)
        indexConcreteEntriesFromLang("game", "game", "", langEn, langRu, out);

        // 2. Also scan itemtypes/ and blocktypes/ for wildcard entries (e.g. game:plank-*, game:hammer-*)
        for (String domainFolder : new String[]{"survival", "game"}) {
            Path domainDir = gameAssetsDir.resolve(domainFolder);
            if (!Files.isDirectory(domainDir)) continue;
            scanTypeFolder(domainDir.resolve("itemtypes"), "item", "game", "game", "", langEn, langRu, out);
            scanTypeFolder(domainDir.resolve("blocktypes"), "block", "game", "game", "", langEn, langRu, out);
        }
    }

    /**
     * Extracts all concrete item-* and block-* codes from lang files (crucial for Vintage Story
     * where most variants like ingot-copper, salt, stick, planks-oak are generated via loadFromProperties).
     */
    private void indexConcreteEntriesFromLang(
            String defaultDomain,
            String modId,
            String modVersion,
            Map<String, String> langEn,
            Map<String, String> langRu,
            Map<String, CatalogEntry> out
    ) {
        java.util.Set<String> allKeys = new java.util.LinkedHashSet<>();
        allKeys.addAll(langEn.keySet());
        allKeys.addAll(langRu.keySet());

        for (String rawKey : allKeys) {
            if (rawKey == null || rawKey.isBlank()) continue;
            if (rawKey.contains("*") || rawKey.contains("{") || rawKey.contains(" ")) continue;

            String domain = defaultDomain;
            String key = rawKey;
            int colon = rawKey.indexOf(':');
            if (colon > 0) {
                domain = rawKey.substring(0, colon).toLowerCase(Locale.ROOT);
                key = rawKey.substring(colon + 1);
            }

            String kind = null;
            String codePath = null;
            if (key.startsWith("item-") && !key.startsWith("item-handbooktitle-") && !key.startsWith("item-handbooktext-")) {
                kind = "item";
                codePath = key.substring("item-".length());
            } else if (key.startsWith("block-") && !key.startsWith("block-handbooktitle-") && !key.startsWith("block-handbooktext-")) {
                kind = "block";
                codePath = key.substring("block-".length());
            }

            if (kind == null || codePath == null || codePath.isBlank()) continue;
            // Skip internal handbook/help subkeys or malformed entries
            if (codePath.startsWith("handbooktitle") || codePath.startsWith("handbooktext")) continue;
            if (!codePath.matches("[a-z0-9_.-]+")) continue;

            addEntry(kind, domain, codePath, modId, modVersion, langEn, langRu, out);
        }
    }

    private void scanTypeFolder(
            Path dir,
            String kind,
            String domain,
            String modId,
            String modVersion,
            Map<String, String> langEn,
            Map<String, String> langRu,
            Map<String, CatalogEntry> out
    ) {
        if (!Files.isDirectory(dir)) return;
        try (Stream<Path> walk = Files.walk(dir)) {
            for (Path file : walk.filter(Files::isRegularFile).toList()) {
                if (!file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".json")) continue;
                try {
                    String raw = Files.readString(file, StandardCharsets.UTF_8);
                    indexJsonContent(raw, kind, domain, modId, modVersion, langEn, langRu, out);
                } catch (Exception ignored) {
                }
            }
        } catch (IOException ignored) {
        }
    }

    private ModSummary indexModZip(Path zipPath, String skipModId, Map<String, CatalogEntry> out) {
        try (ZipFile zf = new ZipFile(zipPath.toFile(), StandardCharsets.UTF_8)) {
            ZipEntry infoEntry = zf.getEntry("modinfo.json");
            if (infoEntry == null) return null;

            JsonObject infoObj = VsJson.parseObject(readZipEntry(zf, infoEntry));
            String modId = VsJson.getString(infoObj, "modid", "").trim().toLowerCase(Locale.ROOT);
            if (modId.isBlank()) return null;
            String name = VsJson.getString(infoObj, "name", modId);
            String version = VsJson.getString(infoObj, "version", "1.0.0");
            ModSummary summary = new ModSummary(modId, name, version, zipPath);

            if (modId.equalsIgnoreCase(skipModId)) {
                return summary;
            }

            Map<String, Map<String, String>> enByDomain = new HashMap<>();
            Map<String, Map<String, String>> ruByDomain = new HashMap<>();
            List<ZipEntry> assetEntries = new ArrayList<>();

            Enumeration<? extends ZipEntry> en = zf.entries();
            while (en.hasMoreElements()) {
                ZipEntry ze = en.nextElement();
                if (ze.isDirectory()) continue;
                String p = ze.getName().replace('\\', '/');
                if (!p.startsWith("assets/") || !p.endsWith(".json")) continue;
                String[] parts = p.split("/");
                if (parts.length < 4) continue;
                String dom = parts[1].toLowerCase(Locale.ROOT);
                String cat = parts[2].toLowerCase(Locale.ROOT);
                if ("lang".equals(cat)) {
                    if (p.endsWith("/en.json")) {
                        enByDomain.put(dom, parseLangString(readZipEntry(zf, ze)));
                    } else if (p.endsWith("/ru.json")) {
                        ruByDomain.put(dom, parseLangString(readZipEntry(zf, ze)));
                    }
                } else if ("itemtypes".equals(cat) || "blocktypes".equals(cat)) {
                    assetEntries.add(ze);
                }
            }

            for (ZipEntry ze : assetEntries) {
                String p = ze.getName().replace('\\', '/');
                String[] parts = p.split("/");
                String dom = parts[1].toLowerCase(Locale.ROOT);
                String cat = parts[2].toLowerCase(Locale.ROOT);
                String kind = "blocktypes".equals(cat) ? "block" : "item";
                String targetDom = ("survival".equals(dom) || "creative".equals(dom)) ? "game" : dom;
                try {
                    indexJsonContent(
                            readZipEntry(zf, ze),
                            kind,
                            targetDom,
                            modId,
                            version,
                            enByDomain.getOrDefault(dom, Map.of()),
                            ruByDomain.getOrDefault(dom, Map.of()),
                            out
                    );
                } catch (Exception ignored) {
                }
            }

            for (String dom : enByDomain.keySet()) {
                String targetDom = ("survival".equals(dom) || "creative".equals(dom)) ? "game" : dom;
                indexConcreteEntriesFromLang(
                        targetDom, modId, version,
                        enByDomain.getOrDefault(dom, Map.of()),
                        ruByDomain.getOrDefault(dom, Map.of()),
                        out
                );
            }

            return summary;
        } catch (Exception e) {
            return null;
        }
    }

    private void indexJsonContent(
            String raw,
            String kind,
            String domain,
            String modId,
            String modVersion,
            Map<String, String> langEn,
            Map<String, String> langRu,
            Map<String, CatalogEntry> out
    ) {
        String baseCode = null;
        List<String> firstVariantStates = new ArrayList<>();
        boolean hasVariants = false;

        try {
            JsonObject obj = VsJson.parseObject(raw);
            baseCode = VsJson.getString(obj, "code", "");
            JsonArray vg = VsJson.getArray(obj, "variantgroups");
            if (vg != null && !vg.isEmpty()) {
                hasVariants = true;
                if (vg.get(0).isJsonObject()) {
                    JsonObject first = vg.get(0).getAsJsonObject();
                    List<String> states = VsJson.getStringList(first, "states");
                    // Expand up to 16 concrete first-level states for convenient autocomplete
                    if (!states.isEmpty() && states.size() <= 16 && vg.size() == 1) {
                        firstVariantStates.addAll(states);
                    }
                }
            }
        } catch (Exception ignored) {
            // Fast regex fallback for exotic vanilla JSON files
            Matcher m = CODE_PATTERN.matcher(raw);
            if (m.find()) {
                baseCode = m.group(1);
            }
        }

        if (baseCode == null || baseCode.isBlank()) return;

        if (!firstVariantStates.isEmpty()) {
            for (String st : firstVariantStates) {
                addEntry(kind, domain, baseCode + "-" + st, modId, modVersion, langEn, langRu, out);
            }
            // Also register wildcard variant for recipes like game:plank-*
            addEntry(kind, domain, baseCode + "-*", modId, modVersion, langEn, langRu, out);
        } else if (hasVariants) {
            // Variant-based items/blocks only exist in VS with a variant suffix or wildcard
            addEntry(kind, domain, baseCode + "-*", modId, modVersion, langEn, langRu, out);
        } else {
            addEntry(kind, domain, baseCode, modId, modVersion, langEn, langRu, out);
        }
    }

    private void addEntry(
            String kind,
            String domain,
            String codePath,
            String modId,
            String modVersion,
            Map<String, String> langEn,
            Map<String, String> langRu,
            Map<String, CatalogEntry> out
    ) {
        String fullCode = domain + ":" + codePath;
        String dedupKey = kind + ":" + fullCode;
        if (out.containsKey(dedupKey)) return;

        String cleanKey = codePath.replace("-*", "");
        String langKey = kind + "-" + codePath;
        String langFallbackKey = kind + "-" + cleanKey;
        String prefixedKey = domain + ":" + langKey;
        String prefixedFallback = domain + ":" + langFallbackKey;

        String ru = firstNonBlank(langRu.get(langKey), langRu.get(prefixedKey), langRu.get(langFallbackKey), langRu.get(prefixedFallback));
        String en = firstNonBlank(langEn.get(langKey), langEn.get(prefixedKey), langEn.get(langFallbackKey), langEn.get(prefixedFallback));

        String display;
        if (!ru.isBlank() && !en.isBlank() && !ru.equalsIgnoreCase(en)) {
            display = ru + " / " + en;
        } else {
            display = !ru.isBlank() ? ru : en;
        }

        String blob = (fullCode + " " + ru + " " + en + " " + modId).toLowerCase(Locale.ROOT);
        out.put(dedupKey, new CatalogEntry(kind, fullCode, modId, modVersion, display, blob));
    }

    private static Map<String, String> readLangMap(Path file) {
        if (!Files.isRegularFile(file)) return Map.of();
        try {
            return parseLangString(Files.readString(file, StandardCharsets.UTF_8));
        } catch (Exception e) {
            return Map.of();
        }
    }

    private static Map<String, String> parseLangString(String raw) {
        Map<String, String> map = new HashMap<>();
        try {
            JsonObject obj = VsJson.parseObject(raw);
            for (Map.Entry<String, JsonElement> e : obj.entrySet()) {
                if (e.getValue().isJsonPrimitive()) {
                    map.put(e.getKey(), e.getValue().getAsString());
                }
            }
        } catch (Exception ignored) {
        }
        return map;
    }

    private static String readZipEntry(ZipFile zf, ZipEntry ze) throws IOException {
        try (InputStream is = zf.getInputStream(ze)) {
            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) return v.trim();
        }
        return "";
    }
}
