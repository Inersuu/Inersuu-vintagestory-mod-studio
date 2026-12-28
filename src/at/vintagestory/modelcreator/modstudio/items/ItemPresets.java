package at.vintagestory.modelcreator.modstudio.items;

import com.google.gson.JsonObject;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Ready-to-use Vintage Story item templates tailored for common mod archetypes.
 */
public final class ItemPresets {

    public enum PresetType {
        BLANK("Blank Item / Пустой предмет"),
        MATERIAL_ORE("Material / Ore / Ingot (Руда / Слиток)"),
        TOOL_FARMING("Tool / Farming Tool (Инструмент / Ферма)"),
        WEAPON_HUNTING("Weapon / Hunting / Fishing (Оружие / Охота / Рыбалка)"),
        FOOD_DISH("Food / Dish / Ingredient (Еда / Блюдо)"),
        POTTERY_CONTAINER("Pottery / Storage Container (Посуда / Контейнер)"),
        WEARABLE("Wearable / Gear (Одежда / Снаряжение)");

        private final String label;

        PresetType(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private ItemPresets() {
    }

    public static ItemDocument create(PresetType type, String code, String modId) {
        String cleanCode = (code == null || code.isBlank()) ? "customitem" : code.trim().toLowerCase().replaceAll("[^a-z0-9_-]", "");
        ItemDocument doc = new ItemDocument();
        doc.setCode(cleanCode);
        doc.setShapeBase("item/" + cleanCode);
        doc.setCreativeInventoryTabs(List.of("general", "items"));
        doc.setTransform("guiTransform", TransformSpec.defaultForSlot("guiTransform"));
        doc.setTransform("fpHandTransform", TransformSpec.defaultForSlot("fpHandTransform"));
        doc.setTransform("tpHandTransform", TransformSpec.defaultForSlot("tpHandTransform"));
        doc.setTransform("groundTransform", TransformSpec.defaultForSlot("groundTransform"));

        switch (type) {
            case BLANK -> {
                doc.setMaxStackSize(64);
            }
            case MATERIAL_ORE -> {
                doc.setMaxStackSize(64);
                doc.setMaterialDensity(1200);
                doc.setCreativeInventoryTabs(List.of("general", "items", "resources"));
                doc.setCombustibleProps(
                        true,
                        0, 0,
                        1084, 30,
                        1, "smelt",
                        "item", modId + ":" + cleanCode + "-smelted",
                        true
                );
                doc.setAttributeBool("shelvable", true);
                doc.setAttributeBool("displaycaseable", true);
            }
            case TOOL_FARMING -> {
                doc.setMaxStackSize(1);
                doc.setDurability(450);
                doc.setTool("hoe");
                doc.setToolTier(3);
                doc.setAttackPower(2.5);
                doc.setAttackRange(2.2);
                doc.setDamagedBy(List.of("blockbreaking", "attacking"));
                Map<String, Double> speeds = new LinkedHashMap<>();
                speeds.put("soil", 4.5);
                speeds.put("plant", 3.5);
                doc.setMiningSpeed(speeds);
                doc.setCreativeInventoryTabs(List.of("general", "tools"));
                doc.setAttributeBool("toolrackable", true);
                doc.setAttributeBool("displaycaseable", true);
                doc.setTransform("tpHandTransform", new TransformSpec(-0.7, -0.5, -0.5, -15, 0, -90, 0.5, 0.5, 0.5, 0.95));
            }
            case WEAPON_HUNTING -> {
                doc.setMaxStackSize(1);
                doc.setDurability(350);
                doc.setTool("spear");
                doc.setToolTier(3);
                doc.setAttackPower(4.5);
                doc.setAttackRange(3.0);
                doc.setDamagedBy(List.of("attacking"));
                doc.setCreativeInventoryTabs(List.of("general", "tools"));
                doc.setAttributeBool("toolrackable", true);
                doc.setAttributeBool("displaycaseable", true);
            }
            case FOOD_DISH -> {
                doc.setMaxStackSize(32);
                doc.setCreativeInventoryTabs(List.of("general", "items"));
                doc.setNutritionProps(true, 180, "Protein", 0.5, 0.0);
                doc.setTransitionableProps(List.of(
                        new ItemDocument.TransitionEntry("Perish", 72, 24, "item", "game:rot", 0.5)
                ));
                doc.setCombustibleProps(
                        true,
                        0, 0,
                        150, 20,
                        1, "cook",
                        "item", modId + ":" + cleanCode + "-cooked",
                        true
                );
                doc.setAttributeBool("shelvable", true);
                doc.setAttributeBool("displaycaseable", true);
            }
            case POTTERY_CONTAINER -> {
                doc.setMaxStackSize(4);
                doc.setCreativeInventoryTabs(List.of("general", "items"));
                doc.setAttributeBool("shelvable", true);
                doc.setAttributeBool("displaycaseable", true);

                JsonObject groundProps = new JsonObject();
                groundProps.addProperty("layout", "Quadrants");
                groundProps.addProperty("collisionBox", "full");
                doc.setBehaviors(List.of(
                        new ItemDocument.BehaviorEntry("GroundStorable", groundProps)
                ));

                JsonObject attrs = doc.getAttributes();
                JsonObject liquidProps = new JsonObject();
                liquidProps.addProperty("capacityLitres", 2.0);
                liquidProps.addProperty("transferSizeLitres", 0.25);
                attrs.add("liquidContainerProps", liquidProps);
                doc.setAttributes(attrs);
            }
            case WEARABLE -> {
                doc.setItemClass("ItemWearable");
                doc.setMaxStackSize(1);
                doc.setDurability(300);
                doc.setCreativeInventoryTabs(List.of("general", "clothing"));
                JsonObject attrs = doc.getAttributes();
                attrs.addProperty("clothescategory", "upperbody");
                attrs.addProperty("warmth", 1.5);
                doc.setAttributes(attrs);
            }
        }
        return doc;
    }
}
