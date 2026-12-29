package at.vintagestory.modelcreator.modstudio.blocks;

import at.vintagestory.modelcreator.modstudio.I18n;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Ready-to-use Vintage Story 1.22 block templates tailored for common mod archetypes.
 */
public final class BlockPresets {

    public enum PresetType {
        SOLID_STONE("Каменный блок", "Solid Cube Stone"),
        WOOD_BLOCK("Деревянный блок", "Wooden Block"),
        CUSTOM_3D_SHAPE("Кастомная 3D-форма", "Custom 3D Shape Block"),
        GLOWING_LAMP("Светящийся фонарь", "Glowing Lamp"),
        ORE_BLOCK("Рудный блок с дропом", "Ore Block with Drops"),
        DECORATIVE_PLANT("Декоративное растение", "Decorative Plant Cross");

        private final String ruName;
        private final String enName;

        PresetType(String ruName, String enName) {
            this.ruName = ruName;
            this.enName = enName;
        }

        public String getDisplayName() {
            return I18n.pick(ruName, enName);
        }

        public String getRuName() {
            return ruName;
        }

        public String getEnName() {
            return enName;
        }

        @Override
        public String toString() {
            return getDisplayName();
        }
    }

    private BlockPresets() {
    }

    public static BlockDocument create(PresetType preset, String code, String modId) {
        PresetType safePreset = preset != null ? preset : PresetType.SOLID_STONE;
        String cleanCode = (code == null || code.isBlank())
                ? "customblock"
                : code.trim().toLowerCase().replaceAll("[^a-z0-9_-]", "");
        if (cleanCode.isBlank()) {
            cleanCode = "customblock";
        }
        String cleanMod = (modId == null || modId.isBlank())
                ? "mymod"
                : modId.trim().toLowerCase().replaceAll("[^a-z0-9_]", "");
        if (cleanMod.isBlank()) {
            cleanMod = "mymod";
        }

        BlockDocument doc = new BlockDocument();
        doc.setCode(cleanCode);

        Map<String, String> defaultTex = new LinkedHashMap<>();
        defaultTex.put("all", "block/" + cleanCode);

        switch (safePreset) {
            case SOLID_STONE -> {
                doc.setDrawtype("Cube");
                doc.setBlockMaterial("Stone");
                doc.setResistance(4.0);
                doc.setLightAbsorption(32);
                doc.setRequiredMiningTier(1);
                doc.setTextures(defaultTex);
                doc.setSoundPlace("game:block/stone");
                doc.setSoundWalk("game:walk/stone");
                doc.setSoundBreak("game:block/stone");
                doc.setSoundHit("game:block/stone");
                doc.setCreativeInventoryTabs(List.of("general", "construction"));
            }
            case WOOD_BLOCK -> {
                doc.setDrawtype("Cube");
                doc.setBlockMaterial("Wood");
                doc.setResistance(2.5);
                doc.setLightAbsorption(32);
                doc.setTextures(defaultTex);
                doc.setSoundPlace("game:block/planks");
                doc.setSoundWalk("game:walk/wood");
                doc.setSoundBreak("game:block/planks");
                doc.setSoundHit("game:block/planks");
                doc.setCreativeInventoryTabs(List.of("general", "construction"));
            }
            case CUSTOM_3D_SHAPE -> {
                doc.setDrawtype("Json");
                doc.setBlockMaterial("Wood");
                doc.setResistance(2.0);
                doc.setLightAbsorption(0);
                doc.setShapeBase("block/" + cleanCode);
                doc.setTextures(defaultTex);
                setNonOpaqueNonSolid(doc);
                doc.setSoundPlace("game:block/wood");
                doc.setSoundWalk("game:walk/wood");
                doc.setSoundBreak("game:block/wood");
                doc.setSoundHit("game:block/wood");
                doc.setCreativeInventoryTabs(List.of("general", "decorative"));
            }
            case GLOWING_LAMP -> {
                doc.setDrawtype("Json");
                doc.setBlockMaterial("Metal");
                doc.setResistance(1.5);
                doc.setLightAbsorption(0);
                doc.setLightHsv(new int[]{7, 3, 18});
                doc.setShapeBase("block/" + cleanCode);
                doc.setTextures(defaultTex);
                setNonOpaqueNonSolid(doc);
                doc.setSoundPlace("game:block/glass");
                doc.setSoundWalk("game:walk/stone");
                doc.setSoundBreak("game:block/glass");
                doc.setSoundHit("game:block/glass");
                doc.setCreativeInventoryTabs(List.of("general", "decorative"));
            }
            case ORE_BLOCK -> {
                doc.setDrawtype("Cube");
                doc.setBlockMaterial("Ore");
                doc.setResistance(5.0);
                doc.setLightAbsorption(32);
                doc.setRequiredMiningTier(2);
                doc.setTextures(defaultTex);
                doc.setDrops(List.of(
                        new BlockDocument.DropEntry("item", cleanMod + ":" + cleanCode + "-nugget", 2.0, 0.5)
                ));
                doc.setSoundPlace("game:block/stone");
                doc.setSoundWalk("game:walk/stone");
                doc.setSoundBreak("game:block/stone");
                doc.setSoundHit("game:block/stone");
                doc.setCreativeInventoryTabs(List.of("general", "terrain"));
            }
            case DECORATIVE_PLANT -> {
                doc.setDrawtype("Cross");
                doc.setBlockMaterial("Plant");
                doc.setResistance(0.5);
                doc.setLightAbsorption(0);
                doc.setTextures(defaultTex);
                setNonOpaqueNonSolid(doc);
                doc.getRoot().add("collisionbox", JsonNull.INSTANCE);
                doc.setSoundPlace("game:block/plant");
                doc.setSoundWalk("game:walk/grass");
                doc.setSoundBreak("game:block/plant");
                doc.setSoundHit("game:block/plant");
                doc.setCreativeInventoryTabs(List.of("general", "flora", "decorative"));
            }
        }

        return doc;
    }

    private static void setNonOpaqueNonSolid(BlockDocument doc) {
        JsonObject sideOpaque = new JsonObject();
        sideOpaque.addProperty("all", false);
        doc.getRoot().add("sideopaque", sideOpaque);
        JsonObject sideSolid = new JsonObject();
        sideSolid.addProperty("all", false);
        doc.getRoot().add("sidesolid", sideSolid);
    }
}
