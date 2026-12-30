package at.vintagestory.modelcreator.modstudio.configs;

import at.vintagestory.modelcreator.ModelCreator;
import at.vintagestory.modelcreator.modstudio.gui.SuggestionAutoComplete.Suggestion;
import at.vintagestory.modelcreator.modstudio.json.VsJson;
import at.vintagestory.modelcreator.modstudio.project.ModWorkspace;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Provides RU/EN autocomplete suggestions for Vintage Story 1.22.7:
 * - Trait attribute modifier keys (traits.json -> attributes)
 * - Trait codes (custom mod traits + all vanilla traits)
 * - Character class codes (custom mod classes + all vanilla classes)
 */
public final class TraitClassCatalog {

    private static final List<Suggestion> BUILTIN_TRAIT_ATTRIBUTES = List.of(
            new Suggestion("meleeWeaponsDamage", "Урон в ближнем бою (+0.1 = +10%)", "Melee weapons damage (+0.1 = +10%)", "combat", false),
            new Suggestion("rangedWeaponsDamage", "Урон дальнобойного оружия", "Ranged weapons damage", "combat", false),
            new Suggestion("rangedWeaponsAcc", "Точность дальнобойного оружия", "Ranged weapons accuracy", "combat", false),
            new Suggestion("rangedWeaponsSpeed", "Скорость стрельбы", "Ranged weapons speed", "combat", false),
            new Suggestion("bowDrawingStrength", "Сила натяжения лука", "Bow drawing strength", "combat", false),
            new Suggestion("mechanicalsDamage", "Урон по механизмам", "Damage vs mechanicals", "combat", false),
            new Suggestion("walkspeed", "Скорость ходьбы", "Walk speed", "movement", false),
            new Suggestion("miningSpeedMul", "Скорость копания", "Mining speed multiplier", "tools", false),
            new Suggestion("maxhealthExtraPoints", "Доп. очки здоровья (+5 HP)", "Max health extra points (+5 HP)", "survival", false),
            new Suggestion("hungerrate", "Скорость голода (+0.3 = +30% быстрее)", "Hunger rate (+0.3 = faster)", "survival", false),
            new Suggestion("healingeffectivness", "Эффективность лечения", "Healing effectiveness", "survival", false),
            new Suggestion("oreDropRate", "Шанс/кол-во дропа руды", "Ore drop rate", "loot", false),
            new Suggestion("animalLootDropRate", "Добыча с животных", "Animal loot drop rate", "loot", false),
            new Suggestion("animalHarvestingTime", "Время разделки (-0.25 = быстрее)", "Animal harvesting time (-0.25 = faster)", "loot", false),
            new Suggestion("animalSeekingRange", "Дальность обнаружения животными", "Animal seeking range", "stealth", false),
            new Suggestion("forageDropRate", "Добыча при собирательстве", "Forage drop rate", "loot", false),
            new Suggestion("wildCropDropRate", "Добыча диких культур", "Wild crop drop rate", "loot", false),
            new Suggestion("vesselContentsDropRate", "Лут из сосудов", "Cracked vessel contents drop rate", "loot", false),
            new Suggestion("rustyGearDropRate", "Добыча ржавых шестерёнок", "Rusty gear drop rate", "loot", false),
            new Suggestion("wholeVesselLootChance", "Шанс целого сосуда", "Whole vessel loot chance", "loot", false),
            new Suggestion("armorDurabilityLoss", "Износ брони (-0.15 = медленнее)", "Armor durability loss (-0.15 = slower)", "armor", false),
            new Suggestion("armorWalkSpeedAffectedness", "Штраф скорости от брони", "Armor walk speed penalty", "armor", false),
            new Suggestion("temporalGearTLRepairCost", "Цена починки транслокатора", "Translocator repair gear cost", "temporal", false),
            new Suggestion("jumpHeightMul", "Высота прыжка", "Jump height multiplier", "movement", false),
            new Suggestion("fallDamageMul", "Урон от падения", "Fall damage multiplier", "survival", false)
    );

    private static final List<Suggestion> BUILTIN_TRAITS = List.of(
            new Suggestion("focused", "Сфокусированный (лучник)", "Focused (ranged)", "positive", false),
            new Suggestion("resourceful", "Находчивый (разделка)", "Resourceful (hunting)", "positive", false),
            new Suggestion("fleetfooted", "Быстроногий (+скорость)", "Fleetfooted (+walkspeed)", "positive", false),
            new Suggestion("bowyer", "Мастер луков", "Bowyer", "positive", false),
            new Suggestion("forager", "Собиратель", "Forager", "positive", false),
            new Suggestion("pilferer", "Расхититель сосудов", "Pilferer", "positive", false),
            new Suggestion("furtive", "Скрытный", "Furtive", "positive", false),
            new Suggestion("precise", "Точный (по механизмам)", "Precise (vs mechanicals)", "positive", false),
            new Suggestion("technical", "Техничный (транслокатор)", "Technical", "positive", false),
            new Suggestion("soldier", "Солдат (ближний бой и броня)", "Soldier (melee & armor)", "positive", false),
            new Suggestion("hardy", "Выносливый (+HP, +копание)", "Hardy (+HP, +mining)", "positive", false),
            new Suggestion("clothier", "Портной (шитье)", "Clothier", "positive", false),
            new Suggestion("mender", "Мастер починки брони", "Mender", "positive", false),
            new Suggestion("merciless", "Безжалостный", "Merciless", "positive", false),
            new Suggestion("improviser", "Импровизатор", "Improviser", "positive", false),
            new Suggestion("tinkerer", "Изобретатель", "Tinkerer", "positive", false),
            new Suggestion("farsighted", "Дальнозоркий (-ближний бой)", "Farsighted (-melee)", "negative", false),
            new Suggestion("claustrophobic", "Клаустрофобия (-руда/-копание)", "Claustrophobic", "negative", false),
            new Suggestion("frail", "Хрупкий (-HP, -лук)", "Frail (-HP, -bow)", "negative", false),
            new Suggestion("nervous", "Нервный (-ближний бой)", "Nervous (-melee)", "negative", false),
            new Suggestion("ravenous", "Прожорливый (+голод)", "Ravenous (+hunger)", "negative", false),
            new Suggestion("nearsighted", "Близорукий (-дальний бой)", "Nearsighted (-ranged)", "negative", false),
            new Suggestion("heavyhanded", "Неуклюжий (-лут/-собирательство)", "Heavyhanded", "negative", false),
            new Suggestion("kind", "Добрый (-добыча с животных)", "Kind (-animal loot)", "negative", false),
            new Suggestion("weak", "Слабый (-HP, -копание)", "Weak (-HP, -mining)", "negative", false),
            new Suggestion("civil", "Городской (-собирательство)", "Civil (-forage)", "negative", false)
    );

    private static final List<Suggestion> BUILTIN_CLASSES = List.of(
            new Suggestion("commoner", "Обыватель", "Commoner", "game", false),
            new Suggestion("hunter", "Охотник", "Hunter", "game", false),
            new Suggestion("malefactor", "Преступник", "Malefactor", "game", false),
            new Suggestion("clockmaker", "Часовщик", "Clockmaker", "game", false),
            new Suggestion("blackguard", "Чёрный страж", "Blackguard", "game", false),
            new Suggestion("tailor", "Портной", "Tailor", "game", false)
    );

    private TraitClassCatalog() {
    }

    private static final Pattern CS_CONST_STRING_PATTERN = Pattern.compile(
            "const\\s+string\\s+(\\w+)\\s*=\\s*\"([A-Za-z_][A-Za-z0-9_.-]*)\""
    );
    private static final Pattern CS_STATS_CALL_PATTERN = Pattern.compile(
            "Stats\\.(?:GetBlended|Set|Remove)\\(\\s*(?:\"([A-Za-z_][A-Za-z0-9_.-]*)\"|(\\w+))"
    );
    private static final Pattern CS_WATCHED_ATTR_PATTERN = Pattern.compile(
            "WatchedAttributes\\.(?:GetFloat|GetDouble|SetFloat|SetDouble|RegisterModifiedListener)\\(\\s*(?:\"([A-Za-z_][A-Za-z0-9_.-]*)\"|(\\w+))"
    );
    private static final Set<String> IGNORED_ENGINE_ATTRS = Set.of(
            "characterclass", "stats", "skinParts", "appliedSkins", "health", "hunger"
    );

    public static List<Suggestion> getTraitAttributeKeySuggestions(ModWorkspace ws, CharacterClassTraitDocument activeTraitsDoc) {
        Map<String, Suggestion> map = new LinkedHashMap<>();
        // Custom attributes discovered from the mod's own C# source appear first in warm brass
        collectTraitAttrsFromCSharp(ws, map);
        collectTraitAttrsFromDoc(activeTraitsDoc, "mod", true, map);
        collectTraitAttrsFromFile(resolveModConfig(ws, "traits.json"), "mod", true, map);
        for (Suggestion s : BUILTIN_TRAIT_ATTRIBUTES) {
            map.putIfAbsent(s.value(), s);
        }
        collectTraitAttrsFromFile(resolveVanillaConfig("traits.json"), "game", false, map);
        return new ArrayList<>(map.values());
    }

    private static void collectTraitAttrsFromCSharp(ModWorkspace ws, Map<String, Suggestion> out) {
        if (ws == null) return;
        Path srcDir = ws.getRootDir().resolve("src");
        if (!Files.isDirectory(srcDir)) return;

        List<Path> csFiles = new ArrayList<>();
        try (Stream<Path> stream = Files.walk(srcDir)) {
            stream.filter(Files::isRegularFile)
                    .filter(p -> {
                        Path rel = srcDir.relativize(p);
                        for (int i = 0; i < rel.getNameCount() - 1; i++) {
                            String seg = rel.getName(i).toString().toLowerCase(Locale.ROOT);
                            if ("bin".equals(seg) || "obj".equals(seg)) return false;
                        }
                        return p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".cs");
                    })
                    .sorted()
                    .forEach(csFiles::add);
        } catch (Exception ignored) {
            return;
        }

        for (Path csFile : csFiles) {
            try {
                String code = Files.readString(csFile, StandardCharsets.UTF_8);
                Map<String, String> consts = new HashMap<>();

                Matcher cm = CS_CONST_STRING_PATTERN.matcher(code);
                while (cm.find()) {
                    String varName = cm.group(1);
                    String val = cm.group(2);
                    consts.put(varName, val);
                    String varLow = varName.toLowerCase(Locale.ROOT);
                    if (varLow.contains("attr") || varLow.contains("stat") || varLow.contains("trait") || varLow.contains("key")) {
                        addCSharpAttrSuggestion(val, out);
                    }
                }

                Matcher sm = CS_STATS_CALL_PATTERN.matcher(code);
                while (sm.find()) {
                    String key = sm.group(1) != null ? sm.group(1) : consts.get(sm.group(2));
                    addCSharpAttrSuggestion(key, out);
                }

                Matcher wm = CS_WATCHED_ATTR_PATTERN.matcher(code);
                while (wm.find()) {
                    String key = wm.group(1) != null ? wm.group(1) : consts.get(wm.group(2));
                    addCSharpAttrSuggestion(key, out);
                }
            } catch (Exception ignored) {
            }
        }
    }

    private static void addCSharpAttrSuggestion(String key, Map<String, Suggestion> out) {
        if (key == null || key.isBlank()) return;
        String clean = key.trim();
        if (IGNORED_ENGINE_ATTRS.contains(clean.toLowerCase(Locale.ROOT))) return;
        out.putIfAbsent(clean, new Suggestion(
                clean,
                "Атрибут из C# кода мода",
                "Custom attribute from mod C#",
                "C# · mod",
                true
        ));
    }

    public static List<Suggestion> getTraitCodeSuggestions(ModWorkspace ws, CharacterClassTraitDocument activeTraitsDoc) {
        Map<String, Suggestion> map = new LinkedHashMap<>();
        // Custom mod traits first so they stand out in warm brass
        collectTraitsFromDoc(activeTraitsDoc, map);
        collectTraitsFromFile(resolveModConfig(ws, "traits.json"), "mod", true, map);
        for (Suggestion s : BUILTIN_TRAITS) {
            map.putIfAbsent(s.value(), s);
        }
        collectTraitsFromFile(resolveVanillaConfig("traits.json"), "game", false, map);
        return new ArrayList<>(map.values());
    }

    public static List<Suggestion> getCharacterClassSuggestions(ModWorkspace ws, CharacterClassTraitDocument activeClassesDoc) {
        Map<String, Suggestion> map = new LinkedHashMap<>();
        collectClassesFromDoc(activeClassesDoc, map);
        collectClassesFromFile(resolveModConfig(ws, "characterclasses.json"), "mod", true, map);
        for (Suggestion s : BUILTIN_CLASSES) {
            map.putIfAbsent(s.value(), s);
        }
        collectClassesFromFile(resolveVanillaConfig("characterclasses.json"), "game", false, map);
        return new ArrayList<>(map.values());
    }

    private static void collectTraitAttrsFromDoc(CharacterClassTraitDocument doc, String source, boolean isMod, Map<String, Suggestion> out) {
        if (doc == null || doc.getKind() != CharacterClassTraitDocument.Kind.TRAITS) return;
        collectTraitAttrsFromArray(doc.getRootArray(), source, isMod, out);
    }

    private static void collectTraitAttrsFromFile(Path file, String source, boolean isMod, Map<String, Suggestion> out) {
        if (file == null || !Files.isRegularFile(file)) return;
        try {
            JsonElement el = VsJson.read(file);
            if (el != null && el.isJsonArray()) {
                collectTraitAttrsFromArray(el.getAsJsonArray(), source, isMod, out);
            }
        } catch (Exception ignored) {
        }
    }

    private static void collectTraitAttrsFromArray(JsonArray arr, String source, boolean isMod, Map<String, Suggestion> out) {
        if (arr == null) return;
        for (JsonElement el : arr) {
            if (!el.isJsonObject()) continue;
            JsonObject attrs = VsJson.getObject(el.getAsJsonObject(), "attributes");
            if (attrs == null) continue;
            for (String key : attrs.keySet()) {
                if (key == null || key.isBlank()) continue;
                out.putIfAbsent(key, new Suggestion(key, "Пользовательский модификатор", "Custom modifier", source, isMod));
            }
        }
    }

    private static void collectTraitsFromDoc(CharacterClassTraitDocument doc, Map<String, Suggestion> out) {
        if (doc == null || doc.getKind() != CharacterClassTraitDocument.Kind.TRAITS) return;
        collectTraitsFromArray(doc.getRootArray(), "mod", true, out);
    }

    private static void collectTraitsFromFile(Path file, String source, boolean isMod, Map<String, Suggestion> out) {
        if (file == null || !Files.isRegularFile(file)) return;
        try {
            JsonElement el = VsJson.read(file);
            if (el != null && el.isJsonArray()) {
                collectTraitsFromArray(el.getAsJsonArray(), source, isMod, out);
            }
        } catch (Exception ignored) {
        }
    }

    private static void collectTraitsFromArray(JsonArray arr, String source, boolean isMod, Map<String, Suggestion> out) {
        if (arr == null) return;
        for (JsonElement el : arr) {
            if (!el.isJsonObject()) continue;
            JsonObject obj = el.getAsJsonObject();
            String code = VsJson.getString(obj, "code", "").trim();
            if (code.isEmpty()) continue;
            String type = VsJson.getString(obj, "type", "positive");
            String tag = isMod ? (source + " · " + type) : type;
            out.putIfAbsent(code, new Suggestion(code, isMod ? "Трейт мода" : "Ванильный трейт", isMod ? "Mod trait" : "Vanilla trait", tag, isMod));
        }
    }

    private static void collectClassesFromDoc(CharacterClassTraitDocument doc, Map<String, Suggestion> out) {
        if (doc == null || doc.getKind() != CharacterClassTraitDocument.Kind.CHARACTER_CLASSES) return;
        collectClassesFromArray(doc.getRootArray(), "mod", true, out);
    }

    private static void collectClassesFromFile(Path file, String source, boolean isMod, Map<String, Suggestion> out) {
        if (file == null || !Files.isRegularFile(file)) return;
        try {
            JsonElement el = VsJson.read(file);
            if (el != null && el.isJsonArray()) {
                collectClassesFromArray(el.getAsJsonArray(), source, isMod, out);
            }
        } catch (Exception ignored) {
        }
    }

    private static void collectClassesFromArray(JsonArray arr, String source, boolean isMod, Map<String, Suggestion> out) {
        if (arr == null) return;
        for (JsonElement el : arr) {
            if (!el.isJsonObject()) continue;
            String code = VsJson.getString(el.getAsJsonObject(), "code", "").trim();
            if (code.isEmpty()) continue;
            out.putIfAbsent(code, new Suggestion(code, isMod ? "Класс мода" : "Ванильный класс", isMod ? "Mod class" : "Vanilla class", source, isMod));
        }
    }

    private static Path resolveModConfig(ModWorkspace ws, String fileName) {
        if (ws == null) return null;
        return ws.getAssetsDomainDir().resolve("config").resolve(fileName);
    }

    private static Path resolveVanillaConfig(String fileName) {
        if (ModelCreator.prefs != null) {
            String gameDir = ModelCreator.prefs.get("vsGamePath", null);
            if (gameDir != null && !gameDir.isBlank()) {
                Path p = Path.of(gameDir, "assets", "survival", "config", fileName);
                if (Files.isRegularFile(p)) return p;
            }
        }
        Path fallback = Path.of("F:\\Games\\VintageStory\\assets\\survival\\config", fileName);
        return Files.isRegularFile(fallback) ? fallback : null;
    }
}
