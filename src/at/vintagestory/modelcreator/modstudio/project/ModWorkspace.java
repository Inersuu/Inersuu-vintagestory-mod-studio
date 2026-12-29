package at.vintagestory.modelcreator.modstudio.project;

import at.vintagestory.modelcreator.ModelCreator;
import at.vintagestory.modelcreator.modstudio.json.VsJson;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * Represents a Vintage Story mod folder on disk (modinfo.json + assets/<modid>/...).
 */
public class ModWorkspace {

    private final Path rootDir;
    private ModInfo modInfo;

    public ModWorkspace(Path rootDir, ModInfo modInfo) {
        this.rootDir = rootDir.toAbsolutePath().normalize();
        this.modInfo = modInfo;
    }

    public static ModWorkspace open(Path rootDir) throws IOException {
        Path normalized = rootDir.toAbsolutePath().normalize();
        Path modInfoPath = normalized.resolve("modinfo.json");
        ModInfo info;
        if (Files.isRegularFile(modInfoPath)) {
            info = ModInfo.load(modInfoPath);
        } else {
            info = new ModInfo();
            info.setModId(normalized.getFileName().toString());
            info.setName(normalized.getFileName().toString());
        }
        return new ModWorkspace(normalized, info);
    }

    public static ModWorkspace createNew(
            Path rootDir,
            String modId,
            String name,
            String version,
            String description,
            List<String> authors,
            String gameVersion
    ) throws IOException {
        Path normalized = rootDir.toAbsolutePath().normalize();
        Files.createDirectories(normalized);

        ModInfo info = new ModInfo();
        info.setType("content");
        info.setModId(modId);
        info.setName(name);
        info.setVersion(version == null || version.isBlank() ? "1.0.0" : version.trim());
        info.setDescription(description);
        info.setAuthors(authors);
        if (gameVersion != null && !gameVersion.isBlank()) {
            info.setDependencies(java.util.Map.of("game", gameVersion.trim()));
        }
        info.save(normalized.resolve("modinfo.json"));

        ModWorkspace ws = new ModWorkspace(normalized, info);
        Files.createDirectories(ws.getShapesDir().resolve("item"));
        Files.createDirectories(ws.getTexturesDir().resolve("item"));
        Files.createDirectories(ws.getItemTypesDir());
        Files.createDirectories(ws.getGridRecipesDir());
        Files.createDirectories(ws.getLangDir());

        Path enLang = ws.getLangFile("en");
        if (!Files.exists(enLang)) {
            VsJson.write(enLang, new JsonObject());
        }
        Path ruLang = ws.getLangFile("ru");
        if (!Files.exists(ruLang)) {
            VsJson.write(ruLang, new JsonObject());
        }
        return ws;
    }

    public Path getRootDir() {
        return rootDir;
    }

    public ModInfo getModInfo() {
        return modInfo;
    }

    public void saveModInfo() throws IOException {
        modInfo.save(rootDir.resolve("modinfo.json"));
    }

    /**
     * Automatically adds an external mod dependency to modinfo.json when the user references
     * an item/block belonging to another mod. Returns true if a new dependency was added.
     */
    public boolean ensureExternalDependency(String externalModId, String version) {
        if (externalModId == null || externalModId.isBlank()) return false;
        String cleanId = externalModId.trim().toLowerCase();
        if ("game".equals(cleanId) || cleanId.equalsIgnoreCase(getModId())) {
            return false;
        }
        java.util.Map<String, String> deps = new java.util.LinkedHashMap<>(modInfo.getDependencies());
        if (deps.containsKey(cleanId)) {
            return false;
        }
        deps.put(cleanId, version == null ? "" : version.trim());
        modInfo.setDependencies(deps);
        try {
            saveModInfo();
        } catch (IOException ignored) {
        }
        return true;
    }

    public String getModId() {
        String id = modInfo.getModId();
        return id.isBlank() ? "mymod" : id;
    }

    public Path getAssetsDomainDir() {
        return rootDir.resolve("assets").resolve(getModId());
    }

    public Path getShapesDir() {
        return getAssetsDomainDir().resolve("shapes");
    }

    public Path getTexturesDir() {
        return getAssetsDomainDir().resolve("textures");
    }

    public Path getItemTypesDir() {
        return getAssetsDomainDir().resolve("itemtypes");
    }

    public Path getBlockTypesDir() {
        return getAssetsDomainDir().resolve("blocktypes");
    }

    public Path getGridRecipesDir() {
        return getAssetsDomainDir().resolve("recipes").resolve("grid");
    }

    public Path getKnappingRecipesDir() {
        return getAssetsDomainDir().resolve("recipes").resolve("knapping");
    }

    public Path getSmithingRecipesDir() {
        return getAssetsDomainDir().resolve("recipes").resolve("smithing");
    }

    public Path getClayformingRecipesDir() {
        return getAssetsDomainDir().resolve("recipes").resolve("clayforming");
    }

    public Path getAlloyRecipesDir() {
        return getAssetsDomainDir().resolve("recipes").resolve("alloy");
    }

    public Path getBarrelRecipesDir() {
        return getAssetsDomainDir().resolve("recipes").resolve("barrel");
    }

    public Path getCookingRecipesDir() {
        return getAssetsDomainDir().resolve("recipes").resolve("cooking");
    }

    public Path getPatchesDir() {
        return getAssetsDomainDir().resolve("patches");
    }

    public Path getEntitiesDir() {
        return getAssetsDomainDir().resolve("entities");
    }

    public Path getDepositsDir() {
        return getAssetsDomainDir().resolve("worldgen").resolve("deposits");
    }

    public Path getBlockPatchesDir() {
        return getAssetsDomainDir().resolve("worldgen").resolve("blockpatches");
    }

    public Path getLangDir() {
        return getAssetsDomainDir().resolve("lang");
    }

    public Path getLangFile(String langCode) {
        return getLangDir().resolve(langCode + ".json");
    }

    public Path getConfigDir() {
        return getAssetsDomainDir().resolve("config");
    }

    public Path getHandbookDir() {
        return getConfigDir().resolve("handbook");
    }

    public Path getLoreDir() {
        return getConfigDir().resolve("lore");
    }

    public Path getTradeListsDir() {
        return getConfigDir().resolve("tradelists");
    }

    public Path getDialogueDir() {
        return getConfigDir().resolve("dialogue");
    }

    public Path getActivityCollectionsDir() {
        return getConfigDir().resolve("activitycollections");
    }

    public Path getWeatherPatternsDir() {
        return getConfigDir().resolve("weatherpatterns");
    }

    public Path getWeatherEventsDir() {
        return getConfigDir().resolve("weatherevents");
    }

    public Path getWindPatternsDir() {
        return getConfigDir().resolve("windpatterns");
    }

    public Path getWorldPropertiesDir() {
        return getAssetsDomainDir().resolve("worldproperties");
    }

    public Path getWorldgenDir() {
        return getAssetsDomainDir().resolve("worldgen");
    }

    public Path getTreeGenDir() {
        return getWorldgenDir().resolve("treegen");
    }

    public Path getSchematicsDir() {
        return getWorldgenDir().resolve("schematics");
    }

    public Path getSoundsDir() {
        return getAssetsDomainDir().resolve("sounds");
    }

    public Path getMusicDir() {
        return getAssetsDomainDir().resolve("music");
    }

    public Path getShadersDir() {
        return getAssetsDomainDir().resolve("shaders");
    }

    public Path getShaderIncludesDir() {
        return getAssetsDomainDir().resolve("shaderincludes");
    }

    public Path getDialogDir() {
        return getAssetsDomainDir().resolve("dialog");
    }

    public Path getFontsDir() {
        return getAssetsDomainDir().resolve("fonts");
    }

    public Path getTextureIconsDir() {
        return getTexturesDir().resolve("icons");
    }

    public List<Path> listShapes() {
        return listFilesWithExtension(getShapesDir(), ".json");
    }

    public List<Path> listTextures() {
        return listFilesWithExtension(getTexturesDir(), ".png");
    }

    public List<Path> listItemTypes() {
        return listFilesWithExtension(getItemTypesDir(), ".json");
    }

    public List<Path> listBlockTypes() {
        return listFilesWithExtension(getBlockTypesDir(), ".json");
    }

    public List<Path> listGridRecipes() {
        return listFilesWithExtension(getGridRecipesDir(), ".json");
    }

    public List<Path> listKnappingRecipes() {
        return listFilesWithExtension(getKnappingRecipesDir(), ".json");
    }

    public List<Path> listSmithingRecipes() {
        return listFilesWithExtension(getSmithingRecipesDir(), ".json");
    }

    public List<Path> listClayformingRecipes() {
        return listFilesWithExtension(getClayformingRecipesDir(), ".json");
    }

    public List<Path> listAlloyRecipes() {
        return listFilesWithExtension(getAlloyRecipesDir(), ".json");
    }

    public List<Path> listBarrelRecipes() {
        return listFilesWithExtension(getBarrelRecipesDir(), ".json");
    }

    public List<Path> listCookingRecipes() {
        return listFilesWithExtension(getCookingRecipesDir(), ".json");
    }

    public List<Path> listPatches() {
        return listFilesWithExtension(getPatchesDir(), ".json");
    }

    public List<Path> listEntities() {
        return listFilesWithExtension(getEntitiesDir(), ".json");
    }

    public List<Path> listDeposits() {
        return listFilesWithExtension(getDepositsDir(), ".json");
    }

    public List<Path> listBlockPatches() {
        return listFilesWithExtension(getBlockPatchesDir(), ".json");
    }

    public List<Path> listHandbookFiles() {
        return listFilesWithExtension(getHandbookDir(), ".json");
    }

    public List<Path> listLoreFiles() {
        return listFilesWithExtension(getLoreDir(), ".json");
    }

    public List<Path> listTradeListFiles() {
        return listFilesWithExtension(getTradeListsDir(), ".json");
    }

    public List<Path> listDialogueFiles() {
        return listFilesWithExtension(getDialogueDir(), ".json");
    }

    public List<Path> listActivityCollectionFiles() {
        return listFilesWithExtension(getActivityCollectionsDir(), ".json");
    }

    public List<Path> listWeatherPatternFiles() {
        return listFilesWithExtension(getWeatherPatternsDir(), ".json");
    }

    public List<Path> listWeatherEventFiles() {
        return listFilesWithExtension(getWeatherEventsDir(), ".json");
    }

    public List<Path> listWindPatternFiles() {
        return listFilesWithExtension(getWindPatternsDir(), ".json");
    }

    public List<Path> listTopLevelConfigFiles() {
        return listDirectFilesWithExtensions(getConfigDir(), ".json");
    }

    public List<Path> listWorldProperties() {
        return listFilesWithExtension(getWorldPropertiesDir(), ".json");
    }

    public List<Path> listTreeGenFiles() {
        return listFilesWithExtension(getTreeGenDir(), ".json");
    }

    public List<Path> listSchematicFiles() {
        return listFilesWithExtension(getSchematicsDir(), ".json");
    }

    public List<Path> listTopLevelWorldgenFiles() {
        return listDirectFilesWithExtensions(getWorldgenDir(), ".json");
    }

    public List<Path> listSounds() {
        return listFilesWithExtensions(getSoundsDir(), ".ogg", ".wav");
    }

    public List<Path> listMusic() {
        return listFilesWithExtensions(getMusicDir(), ".ogg", ".wav");
    }

    public List<Path> listShaders() {
        return listFilesWithExtensions(getShadersDir(), ".vsh", ".fsh", ".glsl", ".gsh");
    }

    public List<Path> listShaderIncludes() {
        return listFilesWithExtensions(getShaderIncludesDir(), ".vsh", ".fsh", ".glsl", ".gsh");
    }

    public List<Path> listDialogFiles() {
        return listFilesWithExtension(getDialogDir(), ".json");
    }

    public List<Path> listFonts() {
        return listFilesWithExtensions(getFontsDir(), ".ttf", ".otf");
    }

    public List<Path> listSvgIcons() {
        return listFilesWithExtension(getTextureIconsDir(), ".svg");
    }

    public List<Path> listLangFiles() {
        return listDirectFilesWithExtensions(getLangDir(), ".json");
    }

    private List<Path> listFilesWithExtension(Path baseDir, String ext) {
        return listFilesWithExtensions(baseDir, ext);
    }

    private List<Path> listFilesWithExtensions(Path baseDir, String... exts) {
        List<Path> results = new ArrayList<>();
        if (!Files.isDirectory(baseDir)) {
            return results;
        }
        try (Stream<Path> stream = Files.walk(baseDir)) {
            stream.filter(Files::isRegularFile)
                    .filter(p -> matchesAnyExtension(p, exts))
                    .sorted(Comparator.comparing(Path::toString))
                    .forEach(results::add);
        } catch (IOException ignored) {
        }
        return results;
    }

    private List<Path> listDirectFilesWithExtensions(Path baseDir, String... exts) {
        List<Path> results = new ArrayList<>();
        if (!Files.isDirectory(baseDir)) {
            return results;
        }
        try (Stream<Path> stream = Files.list(baseDir)) {
            stream.filter(Files::isRegularFile)
                    .filter(p -> matchesAnyExtension(p, exts))
                    .sorted(Comparator.comparing(Path::toString))
                    .forEach(results::add);
        } catch (IOException ignored) {
        }
        return results;
    }

    private static boolean matchesAnyExtension(Path p, String... exts) {
        String name = p.getFileName().toString().toLowerCase();
        for (String ext : exts) {
            if (name.endsWith(ext)) return true;
        }
        return false;
    }

    /**
     * Converts a file under shapes/ or textures/ into a Vintage Story relative asset path (without extension).
     */
    public String toAssetPath(Path file, Path categoryDir, String extension) {
        if (file == null) {
            return "";
        }
        Path normFile = file.toAbsolutePath().normalize();
        Path normCat = categoryDir.toAbsolutePath().normalize();
        if (normFile.startsWith(normCat)) {
            String rel = normCat.relativize(normFile).toString().replace('\\', '/');
            if (rel.toLowerCase().endsWith(extension)) {
                rel = rel.substring(0, rel.length() - extension.length());
            }
            return rel;
        }
        return normFile.getFileName().toString().replace(extension, "");
    }

    /**
     * Resolves a Vintage Story asset reference (e.g. "item/pot", "mymod:item/pot", "game:block/wood/oak")
     * inside this workspace, ModelCreator's configured texture/shape paths, or optional Vintage Story install dir.
     */
    public Path resolveAsset(String ref, String category, String extension) {
        if (ref == null || ref.isBlank()) {
            return null;
        }
        String clean = ref.trim().replace('\\', '/');
        String domain = getModId();
        String subPath = clean;
        int colon = clean.indexOf(':');
        if (colon > 0) {
            domain = clean.substring(0, colon);
            subPath = clean.substring(colon + 1);
        }
        if (!subPath.toLowerCase().endsWith(extension)) {
            subPath = subPath + extension;
        }

        // 1. Check inside current workspace assets/<domain>/<category>/<subPath>
        Path inWorkspace = rootDir.resolve("assets").resolve(domain).resolve(category).resolve(subPath);
        if (Files.isRegularFile(inWorkspace)) {
            return inWorkspace;
        }
        // Fallback: if no explicit domain, also check workspace mod domain
        if (colon < 0) {
            Path inOwnDomain = getAssetsDomainDir().resolve(category).resolve(subPath);
            if (Files.isRegularFile(inOwnDomain)) {
                return inOwnDomain;
            }
        }

        // 2. Check configured ModelCreator prefs (texturePath / shapePath)
        String prefKey = "textures".equals(category) ? "texturePath" : ("shapes".equals(category) ? "shapePath" : null);
        if (prefKey != null && ModelCreator.prefs != null) {
            String prefDir = ModelCreator.prefs.get(prefKey, null);
            if (prefDir != null && !prefDir.isBlank()) {
                Path p = Path.of(prefDir, subPath);
                if (Files.isRegularFile(p)) {
                    return p;
                }
            }
        }

        // 3. Check optional Vintage Story game install directory
        if (ModelCreator.prefs != null) {
            String gameDir = ModelCreator.prefs.get("vsGamePath", null);
            if (gameDir != null && !gameDir.isBlank()) {
                Path gameAssets = Path.of(gameDir, "assets");
                String[] domainsToTry = "game".equals(domain)
                        ? new String[]{"survival", "game", "creative"}
                        : new String[]{domain, "survival", "game"};
                for (String d : domainsToTry) {
                    Path candidate = gameAssets.resolve(d).resolve(category).resolve(subPath);
                    if (Files.isRegularFile(candidate)) {
                        return candidate;
                    }
                }
            }
        }

        return null;
    }

    public static Path defaultModsFolder() {
        String appData = System.getenv("APPDATA");
        if (appData != null && !appData.isBlank()) {
            return Path.of(appData, "VintagestoryData", "Mods");
        }
        return Path.of(System.getProperty("user.home"), ".config", "VintagestoryData", "Mods");
    }
}
