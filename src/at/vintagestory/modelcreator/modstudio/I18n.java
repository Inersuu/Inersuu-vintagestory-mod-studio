package at.vintagestory.modelcreator.modstudio;

import at.vintagestory.modelcreator.ModelCreator;

import java.util.Map;

/**
 * Lightweight RU/EN localization helper for Mod Studio and enhanced menus.
 */
public final class I18n {

    public static final String LANG_RU = "ru";
    public static final String LANG_EN = "en";

    private static String currentLang = LANG_RU;

    private static final Map<String, String[]> STRINGS = Map.ofEntries(
            Map.entry("studio.title", new String[]{"VS Mod Studio — Редактор модов и предметов", "VS Mod Studio — Mod & Item Editor"}),
            Map.entry("menu.modstudio", new String[]{"Mod Studio", "Mod Studio"}),
            Map.entry("menu.openStudio", new String[]{"Открыть Mod Studio (Предметы, Рецепты, Мод)...", "Open Mod Studio (Items, Recipes, Mod)..."}),
            Map.entry("menu.newMod", new String[]{"Создать новый мод...", "Create New Mod..."}),
            Map.entry("menu.openMod", new String[]{"Открыть папку мода...", "Open Mod Folder..."}),
            Map.entry("menu.gamePath", new String[]{"Путь к игре Vintage Story...", "Set Vintage Story Game Path..."}),
            Map.entry("menu.exportZip", new String[]{"Экспортировать мод в ZIP...", "Export Mod to ZIP..."}),
            Map.entry("menu.deployMods", new String[]{"Развернуть в папку Mods для теста", "Deploy to Mods Folder for Testing"}),
            Map.entry("menu.language", new String[]{"Язык / Language", "Language / Язык"}),
            Map.entry("menu.mirror", new String[]{"Зеркалировать элемент", "Mirror Element"}),
            Map.entry("menu.mirrorX", new String[]{"По оси X (лево ⇄ право)", "Mirror X (Left ⇄ Right)"}),
            Map.entry("menu.mirrorY", new String[]{"По оси Y (верх ⇄ низ)", "Mirror Y (Top ⇄ Bottom)"}),
            Map.entry("menu.mirrorZ", new String[]{"По оси Z (перед ⇄ зад)", "Mirror Z (Front ⇄ Back)"}),
            Map.entry("btn.newMod", new String[]{"Новый мод", "New Mod"}),
            Map.entry("btn.openMod", new String[]{"Открыть мод", "Open Mod"}),
            Map.entry("btn.newItem", new String[]{"+ Предмет", "+ New Item"}),
            Map.entry("btn.saveItem", new String[]{"Сохранить предмет", "Save Item"}),
            Map.entry("btn.validate", new String[]{"Проверить мод", "Validate Mod"}),
            Map.entry("btn.exportZip", new String[]{"Экспорт ZIP", "Export ZIP"}),
            Map.entry("btn.deploy", new String[]{"В Mods игры", "Deploy to Mods"}),
            Map.entry("btn.refresh", new String[]{"Обновить", "Refresh"}),
            Map.entry("btn.vanilla", new String[]{"Ваниль", "Vanilla"}),
            Map.entry("btn.tutorial", new String[]{"? Обучение", "? Tutorial"}),
            Map.entry("tab.general", new String[]{"Основное", "General"}),
            Map.entry("tab.visuals", new String[]{"Форма и текстуры", "Shape & Textures"}),
            Map.entry("tab.transforms", new String[]{"Трансформы (3D)", "Transforms (3D)"}),
            Map.entry("tab.combat", new String[]{"Инструмент / Бой", "Tool & Combat"}),
            Map.entry("tab.survival", new String[]{"Еда / Хранение / Печь", "Food / Storage / Smelt"}),
            Map.entry("tab.behaviors", new String[]{"Поведения и атрибуты", "Behaviors & Attributes"}),
            Map.entry("tab.lang", new String[]{"Локализация RU/EN", "Localization RU/EN"}),
            Map.entry("tab.recipe", new String[]{"Рецепт (Grid)", "Grid Recipe"}),
            Map.entry("tab.voxelRecipe", new String[]{"Отколка / Ковка / Глина", "Knapping / Smithing / Clay"}),
            Map.entry("tab.json", new String[]{"JSON (живой)", "Live JSON"}),
            Map.entry("tab.modinfo", new String[]{"О моде (modinfo)", "Mod Info"}),
            Map.entry("tab.problems", new String[]{"Проблемы", "Problems"}),
            Map.entry("tab.blocks", new String[]{"Блоки", "Blocks"}),
            Map.entry("tab.specialRecipes", new String[]{"Сплав / Бочка / Котелок", "Alloy / Barrel / Cooking"}),
            Map.entry("tab.patches", new String[]{"Патчи (JSON)", "Patches (JSON)"}),
            Map.entry("tab.textures", new String[]{"Текстуры (PNG)", "Textures (PNG)"}),
            Map.entry("tab.worldgen", new String[]{"Сущности / Мир", "Entities & Worldgen"}),
            Map.entry("tab.csharp", new String[]{"C# Код-мод", "C# Code-Mod"}),
            Map.entry("tab.wearable", new String[]{"Одежда / Броня / *ByType", "Wearable / Armor / *ByType"}),
            Map.entry("tab.advWorldgen", new String[]{"Деревья / Структуры / Рельеф", "Trees / Structures / Terrain"}),
            Map.entry("tab.weather", new String[]{"Погода / Ветер / Цвета", "Weather / Wind / Colors"}),
            Map.entry("tab.shapeStudio", new String[]{"3D Анимации / PNG→3D", "3D Animations / PNG→3D"}),
            Map.entry("tab.mediaShaders", new String[]{"Звуки / Шейдеры / GUI / Шрифты", "Audio / Shaders / GUI / Fonts"}),
            Map.entry("tab.narrative", new String[]{"Справочник / Торговцы / Лор", "Handbook / Traders / Lore"}),
            Map.entry("tab.gameConfigs", new String[]{"Классы / Перки / Теги / Конфиги", "Classes / Traits / Tags / Configs"}),
            Map.entry("tab.globalLang", new String[]{"Переводы всего мода (RU/EN)", "Global Mod Lang (RU/EN)"})
    );

    private I18n() {
    }

    public static void initFromPrefs() {
        if (ModelCreator.prefs != null) {
            currentLang = ModelCreator.prefs.get("uiLanguage", LANG_RU);
        }
    }

    public static String getLanguage() {
        return currentLang;
    }

    public static void setLanguage(String lang) {
        currentLang = LANG_EN.equalsIgnoreCase(lang) ? LANG_EN : LANG_RU;
        if (ModelCreator.prefs != null) {
            ModelCreator.prefs.put("uiLanguage", currentLang);
        }
    }

    public static String t(String key) {
        String[] pair = STRINGS.get(key);
        if (pair == null) return key;
        return LANG_EN.equals(currentLang) ? pair[1] : pair[0];
    }

    public static String pick(String ru, String en) {
        return LANG_EN.equals(currentLang) ? en : ru;
    }
}
