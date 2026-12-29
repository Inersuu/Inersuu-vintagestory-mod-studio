package at.vintagestory.modelcreator.modstudio.world;

import at.vintagestory.modelcreator.modstudio.json.VsJson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Lossless Vintage Story 1.22 entity document wrapper (assets/<modid>/entities/*.json).
 * Edits known fields directly on the underlying JsonObject so spawnconditions, taskai,
 * animations, variantgroups, and custom mod attributes are preserved during round-trip saves.
 */
public class EntityDocument {

    public record DropEntry(String type, String code, double avg, double var) {
    }

    public static final String PRESET_PASSIVE = "Passive Animal";
    public static final String PRESET_HOSTILE = "Hostile Mob";
    public static final String PRESET_NPC = "Trader / NPC";

    private JsonObject root;
    private Path filePath;

    public EntityDocument() {
        this(new JsonObject(), null);
        applyBehaviorPreset(PRESET_PASSIVE);
    }

    public EntityDocument(JsonObject root, Path filePath) {
        this.root = root != null ? root : new JsonObject();
        this.filePath = filePath;
    }

    public static EntityDocument load(Path path) throws IOException {
        return new EntityDocument(VsJson.readObject(path), path);
    }

    public static EntityDocument createPassiveAnimal(String code) {
        EntityDocument doc = new EntityDocument(new JsonObject(), null);
        doc.setCode(code == null || code.isBlank() ? "custom-creature" : code);
        doc.applyBehaviorPreset(PRESET_PASSIVE);
        return doc;
    }

    public static EntityDocument createHostileMob(String code) {
        EntityDocument doc = new EntityDocument(new JsonObject(), null);
        doc.setCode(code == null || code.isBlank() ? "custom-mob" : code);
        doc.applyBehaviorPreset(PRESET_HOSTILE);
        return doc;
    }

    public static EntityDocument createNpc(String code) {
        EntityDocument doc = new EntityDocument(new JsonObject(), null);
        doc.setCode(code == null || code.isBlank() ? "custom-npc" : code);
        doc.applyBehaviorPreset(PRESET_NPC);
        return doc;
    }

    public void save(Path target) throws IOException {
        VsJson.write(target, root);
        this.filePath = target;
    }

    public JsonObject getRoot() {
        return root;
    }

    public void replaceRoot(JsonObject newRoot) {
        this.root = newRoot != null ? newRoot : new JsonObject();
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

    // ===== Core Identity & Physics =====

    public String getCode() {
        return VsJson.getString(root, "code", "");
    }

    public void setCode(String code) {
        VsJson.setOrRemoveString(root, "code", code);
    }

    public String getEntityClass() {
        return VsJson.getString(root, "class", "EntityAgent");
    }

    public void setEntityClass(String entityClass) {
        if (entityClass == null || entityClass.isBlank()) {
            root.addProperty("class", "EntityAgent");
        } else {
            root.addProperty("class", entityClass.trim());
        }
    }

    public double getWeight() {
        return VsJson.getDouble(root, "weight", 45.0);
    }

    public void setWeight(double weight) {
        root.addProperty("weight", VsJson.round3(Math.max(0.1, weight)));
    }

    public double getHitboxX() {
        JsonObject hb = VsJson.getObject(root, "hitboxSize");
        return VsJson.getDouble(hb, "x", 0.75);
    }

    public double getHitboxY() {
        JsonObject hb = VsJson.getObject(root, "hitboxSize");
        return VsJson.getDouble(hb, "y", 1.0);
    }

    public void setHitboxSize(double x, double y) {
        JsonObject hb = VsJson.getOrCreateObject(root, "hitboxSize");
        hb.addProperty("x", VsJson.round3(Math.max(0.05, x)));
        hb.addProperty("y", VsJson.round3(Math.max(0.05, y)));
    }

    public double getEyeHeight() {
        return VsJson.getDouble(root, "eyeHeight", 0.8);
    }

    public void setEyeHeight(double eyeHeight) {
        root.addProperty("eyeHeight", VsJson.round3(Math.max(0.05, eyeHeight)));
    }

    // ===== Client Section =====

    public String getClientRenderer() {
        JsonObject client = VsJson.getObject(root, "client");
        return VsJson.getString(client, "renderer", "Shape");
    }

    public void setClientRenderer(String renderer) {
        JsonObject client = VsJson.getOrCreateObject(root, "client");
        if (renderer == null || renderer.isBlank()) {
            client.addProperty("renderer", "Shape");
        } else {
            client.addProperty("renderer", renderer.trim());
        }
    }

    public String getShapeBase() {
        JsonObject client = VsJson.getObject(root, "client");
        JsonObject shape = VsJson.getObject(client, "shape");
        return VsJson.getString(shape, "base", "");
    }

    public void setShapeBase(String shapeBase) {
        JsonObject client = VsJson.getOrCreateObject(root, "client");
        if (shapeBase == null || shapeBase.isBlank()) {
            JsonObject shape = VsJson.getObject(client, "shape");
            if (shape != null) {
                shape.remove("base");
                VsJson.removeIfEmpty(client, "shape");
            }
        } else {
            JsonObject shape = VsJson.getOrCreateObject(client, "shape");
            shape.addProperty("base", shapeBase.trim());
        }
    }

    public Map<String, String> getTextures() {
        Map<String, String> out = new LinkedHashMap<>();
        JsonObject client = VsJson.getObject(root, "client");
        JsonObject textures = VsJson.getObject(client, "textures");
        if (textures == null) {
            return out;
        }
        for (Map.Entry<String, JsonElement> entry : textures.entrySet()) {
            JsonElement val = entry.getValue();
            if (val.isJsonObject()) {
                String base = VsJson.getString(val.getAsJsonObject(), "base", "");
                out.put(entry.getKey(), base);
            } else if (val.isJsonPrimitive()) {
                out.put(entry.getKey(), val.getAsString());
            }
        }
        return out;
    }

    public void setTextures(Map<String, String> texturesMap) {
        JsonObject client = VsJson.getOrCreateObject(root, "client");
        if (texturesMap == null || texturesMap.isEmpty()) {
            client.remove("textures");
            return;
        }
        JsonObject existing = VsJson.getObject(client, "textures");
        JsonObject next = new JsonObject();
        for (Map.Entry<String, String> entry : texturesMap.entrySet()) {
            String key = entry.getKey() == null ? "" : entry.getKey().trim();
            String base = entry.getValue() == null ? "" : entry.getValue().trim();
            if (key.isEmpty() || base.isEmpty()) {
                continue;
            }
            JsonObject texObj;
            if (existing != null && existing.has(key) && existing.get(key).isJsonObject()) {
                texObj = existing.getAsJsonObject(key).deepCopy();
            } else {
                texObj = new JsonObject();
            }
            texObj.addProperty("base", base);
            next.add(key, texObj);
        }
        if (next.isEmpty()) {
            client.remove("textures");
        } else {
            client.add("textures", next);
        }
    }

    public JsonArray getClientBehaviors() {
        JsonObject client = VsJson.getObject(root, "client");
        JsonArray arr = VsJson.getArray(client, "behaviors");
        return arr != null ? arr : new JsonArray();
    }

    public JsonArray getServerBehaviors() {
        JsonObject server = VsJson.getObject(root, "server");
        JsonArray arr = VsJson.getArray(server, "behaviors");
        return arr != null ? arr : new JsonArray();
    }

    // ===== Server Health & Harvestable Drops =====

    public double getMaxHealth() {
        JsonObject health = findServerBehavior("health");
        if (health == null) {
            return 10.0;
        }
        Double max = VsJson.getDouble(health, "maxhealth");
        if (max != null) {
            return max;
        }
        return VsJson.getDouble(health, "currenthealth", 10.0);
    }

    public void setMaxHealth(double maxHealth) {
        double safe = VsJson.round3(Math.max(1.0, maxHealth));
        JsonArray behaviors = getOrCreateServerBehaviors();
        JsonObject health = findBehaviorInArray(behaviors, "health");
        if (health == null) {
            health = new JsonObject();
            health.addProperty("code", "health");
            behaviors.add(health);
        }
        health.addProperty("currenthealth", safe);
        health.addProperty("maxhealth", safe);
    }

    public List<DropEntry> getDrops() {
        List<DropEntry> out = new ArrayList<>();
        JsonObject harvestable = findServerBehavior("harvestable");
        JsonArray drops = VsJson.getArray(harvestable, "drops");
        if (drops == null) {
            return out;
        }
        for (JsonElement el : drops) {
            if (!el.isJsonObject()) {
                continue;
            }
            JsonObject d = el.getAsJsonObject();
            String type = VsJson.getString(d, "type", "item");
            String code = VsJson.getString(d, "code", "");
            JsonObject qty = VsJson.getObject(d, "quantity");
            double avg = VsJson.getDouble(qty, "avg", 1.0);
            double var = VsJson.getDouble(qty, "var", 0.0);
            if (!code.isBlank()) {
                out.add(new DropEntry(type, code, avg, var));
            }
        }
        return out;
    }

    public void setDrops(List<DropEntry> dropEntries) {
        JsonArray behaviors = getOrCreateServerBehaviors();
        JsonObject harvestable = findBehaviorInArray(behaviors, "harvestable");
        JsonArray existingDrops = VsJson.getArray(harvestable, "drops");

        JsonArray arr = new JsonArray();
        if (dropEntries != null) {
            int idx = 0;
            for (DropEntry entry : dropEntries) {
                if (entry == null || entry.code() == null || entry.code().isBlank()) {
                    idx++;
                    continue;
                }
                JsonObject d = null;
                if (existingDrops != null && idx < existingDrops.size() && existingDrops.get(idx).isJsonObject()) {
                    d = existingDrops.get(idx).getAsJsonObject().deepCopy();
                } else {
                    d = new JsonObject();
                }
                String type = (entry.type() == null || entry.type().isBlank()) ? "item" : entry.type().trim().toLowerCase(Locale.ROOT);
                d.addProperty("type", "block".equals(type) ? "block" : "item");
                d.addProperty("code", entry.code().trim());
                JsonObject qty = VsJson.getObject(d, "quantity");
                if (qty == null) {
                    qty = new JsonObject();
                    d.add("quantity", qty);
                }
                qty.addProperty("avg", VsJson.round3(Math.max(0.0, entry.avg())));
                qty.addProperty("var", VsJson.round3(Math.max(0.0, entry.var())));
                arr.add(d);
                idx++;
            }
        }

        if (arr.isEmpty()) {
            if (harvestable != null) {
                harvestable.remove("drops");
                // Remove harvestable only if it has no other keys besides "code"
                if (harvestable.size() <= 1) {
                    removeBehaviorFromArray(behaviors, "harvestable");
                }
            }
            return;
        }

        if (harvestable == null) {
            harvestable = new JsonObject();
            harvestable.addProperty("code", "harvestable");
            behaviors.add(harvestable);
        }
        harvestable.add("drops", arr);

        // Also ensure client has harvestable behavior so VS displays carcass harvesting tooltip
        JsonArray clientBehaviors = getOrCreateClientBehaviors();
        if (findBehaviorInArray(clientBehaviors, "harvestable") == null) {
            JsonObject clientHarvest = new JsonObject();
            clientHarvest.addProperty("code", "harvestable");
            clientBehaviors.add(clientHarvest);
        }
    }

    // ===== Sounds =====

    public String getSound(String key) {
        JsonObject sounds = VsJson.getObject(root, "sounds");
        if (sounds == null || key == null || !sounds.has(key)) {
            return "";
        }
        JsonElement el = sounds.get(key);
        if (el.isJsonObject()) {
            return VsJson.getString(el.getAsJsonObject(), "path", "");
        }
        return el.isJsonPrimitive() ? el.getAsString() : "";
    }

    public void setSound(String key, String value) {
        if (key == null || key.isBlank()) {
            return;
        }
        if (value == null || value.isBlank()) {
            JsonObject sounds = VsJson.getObject(root, "sounds");
            if (sounds != null) {
                sounds.remove(key);
                VsJson.removeIfEmpty(root, "sounds");
            }
        } else {
            JsonObject sounds = VsJson.getOrCreateObject(root, "sounds");
            if (sounds.has(key) && sounds.get(key).isJsonObject()) {
                sounds.getAsJsonObject(key).addProperty("path", value.trim());
            } else {
                sounds.addProperty(key, value.trim());
            }
        }
    }

    public String getHurtSound() {
        return getSound("hurt");
    }

    public void setHurtSound(String sound) {
        setSound("hurt", sound);
    }

    public String getDeathSound() {
        return getSound("death");
    }

    public void setDeathSound(String sound) {
        setSound("death", sound);
    }

    public String getIdleSound() {
        return getSound("idle");
    }

    public void setIdleSound(String sound) {
        setSound("idle", sound);
    }

    // ===== Behavior Presets =====

    public void applyBehaviorPreset(String presetName) {
        String key = presetName == null ? "" : presetName.trim().toLowerCase(Locale.ROOT);
        JsonObject client = VsJson.getOrCreateObject(root, "client");
        JsonObject server = VsJson.getOrCreateObject(root, "server");

        if (!client.has("renderer")) {
            client.addProperty("renderer", "Shape");
        }

        if (key.contains("hostile") || key.contains("mob") || key.contains("вражд")) {
            if (getCode().isBlank()) setCode("custom-mob");
            setEntityClass("EntityAgent");
            setWeight(75.0);
            setHitboxSize(0.75, 1.6);
            setEyeHeight(1.45);

            client.add("behaviors", buildClientBehaviors(true, false));

            JsonArray sb = new JsonArray();
            sb.add(behavior("repulseagents"));
            sb.add(controlledPhysics(1.1251));
            sb.add(healthBehavior(22.0));
            sb.add(deadDecay(48));
            sb.add(floatUpWhenStuck());
            sb.add(buildEmotionStatesHostile());
            sb.add(buildTaskAiHostile());
            server.add("behaviors", sb);

            setDrops(List.of(
                    new DropEntry("item", "game:flaxfibers", 1.0, 0.5),
                    new DropEntry("item", "game:gear-rusty", 0.2, 0.1)
            ));
            if (getHurtSound().isBlank()) setHurtSound("game:creature/drifter-hurt");
            if (getDeathSound().isBlank()) setDeathSound("game:creature/drifter-death");
            if (getIdleSound().isBlank()) setIdleSound("game:creature/drifter-idle");
        } else if (key.contains("npc") || key.contains("trader") || key.contains("торгов")) {
            if (getCode().isBlank()) setCode("custom-npc");
            setEntityClass("EntityHumanoid");
            setWeight(80.0);
            setHitboxSize(0.6, 1.85);
            setEyeHeight(1.7);

            client.add("behaviors", buildClientBehaviors(false, true));

            JsonArray sb = new JsonArray();
            sb.add(behavior("repulseagents"));
            sb.add(controlledPhysics(1.1251));
            sb.add(healthBehavior(100.0));
            sb.add(behavior("conversable"));
            sb.add(buildTaskAiNpc());
            server.add("behaviors", sb);
        } else {
            // Default: Passive Animal / Creature
            if (getCode().isBlank()) setCode("custom-creature");
            setEntityClass("EntityAgent");
            setWeight(45.0);
            setHitboxSize(0.9, 0.9);
            setEyeHeight(0.75);

            client.add("behaviors", buildClientBehaviors(true, false));

            JsonArray sb = new JsonArray();
            sb.add(behavior("repulseagents"));
            sb.add(controlledPhysics(1.1251));
            sb.add(healthBehavior(10.0));
            sb.add(deadDecay(96));
            sb.add(floatUpWhenStuck());
            sb.add(buildEmotionStatesPassive());
            sb.add(buildTaskAiPassive());
            server.add("behaviors", sb);

            setDrops(List.of(
                    new DropEntry("item", "game:redmeat-raw", 2.0, 0.5),
                    new DropEntry("item", "game:hide-raw-small", 1.0, 0.0)
            ));
            if (getHurtSound().isBlank()) setHurtSound("game:creature/sheep/hurt");
            if (getDeathSound().isBlank()) setDeathSound("game:creature/sheep/hurt");
            if (getIdleSound().isBlank()) setIdleSound("game:creature/sheep/bleat");
        }
    }

    // ===== Internal Helpers =====

    private JsonArray getOrCreateClientBehaviors() {
        JsonObject client = VsJson.getOrCreateObject(root, "client");
        JsonArray arr = VsJson.getArray(client, "behaviors");
        if (arr == null) {
            arr = new JsonArray();
            client.add("behaviors", arr);
        }
        return arr;
    }

    private JsonArray getOrCreateServerBehaviors() {
        JsonObject server = VsJson.getOrCreateObject(root, "server");
        JsonArray arr = VsJson.getArray(server, "behaviors");
        if (arr == null) {
            arr = new JsonArray();
            server.add("behaviors", arr);
        }
        return arr;
    }

    private JsonObject findServerBehavior(String behaviorCode) {
        JsonObject server = VsJson.getObject(root, "server");
        JsonArray behaviors = VsJson.getArray(server, "behaviors");
        return findBehaviorInArray(behaviors, behaviorCode);
    }

    private static JsonObject findBehaviorInArray(JsonArray arr, String behaviorCode) {
        if (arr == null || behaviorCode == null) {
            return null;
        }
        for (JsonElement el : arr) {
            if (!el.isJsonObject()) {
                continue;
            }
            JsonObject obj = el.getAsJsonObject();
            String code = VsJson.getString(obj, "code", "");
            if (behaviorCode.equalsIgnoreCase(code)) {
                return obj;
            }
        }
        return null;
    }

    private static void removeBehaviorFromArray(JsonArray arr, String behaviorCode) {
        if (arr == null || behaviorCode == null) {
            return;
        }
        for (int i = arr.size() - 1; i >= 0; i--) {
            JsonElement el = arr.get(i);
            if (el.isJsonObject()) {
                String code = VsJson.getString(el.getAsJsonObject(), "code", "");
                if (behaviorCode.equalsIgnoreCase(code)) {
                    arr.remove(i);
                }
            }
        }
    }

    private static JsonObject behavior(String code) {
        JsonObject b = new JsonObject();
        b.addProperty("code", code);
        return b;
    }

    private static JsonObject controlledPhysics(double stepHeight) {
        JsonObject b = behavior("controlledphysics");
        b.addProperty("stepHeight", stepHeight);
        return b;
    }

    private static JsonObject healthBehavior(double hp) {
        JsonObject b = behavior("health");
        b.addProperty("currenthealth", hp);
        b.addProperty("maxhealth", hp);
        return b;
    }

    private static JsonObject deadDecay(int hours) {
        JsonObject b = behavior("deaddecay");
        b.addProperty("hoursToDecay", hours);
        return b;
    }

    private static JsonObject floatUpWhenStuck() {
        JsonObject b = behavior("floatupwhenstuck");
        b.addProperty("onlyWhenDead", true);
        return b;
    }

    private static JsonArray buildClientBehaviors(boolean harvestable, boolean conversable) {
        JsonArray arr = new JsonArray();
        arr.add(behavior("repulseagents"));
        arr.add(controlledPhysics(1.1251));
        arr.add(behavior("interpolateposition"));
        if (harvestable) {
            arr.add(behavior("harvestable"));
        }
        if (conversable) {
            arr.add(behavior("conversable"));
        }
        return arr;
    }

    private static JsonObject buildEmotionStatesPassive() {
        JsonObject b = behavior("emotionstates");
        JsonArray states = new JsonArray();
        JsonObject flee = new JsonObject();
        flee.addProperty("code", "fleeondamage");
        flee.addProperty("duration", 10);
        flee.addProperty("chance", 1.0);
        flee.addProperty("slot", 0);
        flee.addProperty("priority", 1);
        flee.addProperty("accumType", "max");
        states.add(flee);
        b.add("states", states);
        return b;
    }

    private static JsonObject buildEmotionStatesHostile() {
        JsonObject b = behavior("emotionstates");
        JsonArray states = new JsonArray();
        JsonObject aggro = new JsonObject();
        aggro.addProperty("code", "aggressiveondamage");
        aggro.addProperty("duration", 30);
        aggro.addProperty("chance", 1.0);
        aggro.addProperty("slot", 0);
        aggro.addProperty("priority", 2);
        aggro.addProperty("accumType", "noaccum");
        states.add(aggro);
        b.add("states", states);
        return b;
    }

    private static JsonObject buildTaskAiPassive() {
        JsonObject b = behavior("taskai");
        JsonArray tasks = new JsonArray();

        JsonObject flee = new JsonObject();
        flee.addProperty("code", "fleeentity");
        JsonArray entityCodes = new JsonArray();
        entityCodes.add("player");
        flee.add("entityCodes", entityCodes);
        flee.addProperty("priority", 1.5);
        flee.addProperty("movespeed", 0.035);
        flee.addProperty("seekingRange", 12);
        flee.addProperty("whenInEmotionState", "fleeondamage");
        tasks.add(flee);

        JsonObject wander = new JsonObject();
        wander.addProperty("code", "wander");
        wander.addProperty("priority", 1.0);
        wander.addProperty("movespeed", 0.012);
        wander.addProperty("preferredLightLevel", 20);
        tasks.add(wander);

        JsonObject idle = new JsonObject();
        idle.addProperty("code", "idle");
        idle.addProperty("priority", 0.9);
        idle.addProperty("minduration", 2500);
        idle.addProperty("maxduration", 5000);
        tasks.add(idle);

        b.add("aitasks", tasks);
        return b;
    }

    private static JsonObject buildTaskAiHostile() {
        JsonObject b = behavior("taskai");
        JsonArray tasks = new JsonArray();

        JsonObject melee = new JsonObject();
        melee.addProperty("code", "meleeattack");
        JsonArray targets = new JsonArray();
        targets.add("player");
        melee.add("entityCodes", targets);
        melee.addProperty("priority", 2.0);
        melee.addProperty("damage", 4.0);
        melee.addProperty("damageTier", 1);
        melee.addProperty("mincooldown", 1500);
        melee.addProperty("maxcooldown", 2000);
        tasks.add(melee);

        JsonObject seek = new JsonObject();
        seek.addProperty("code", "seekentity");
        JsonArray seekTargets = new JsonArray();
        seekTargets.add("player");
        seek.add("entityCodes", seekTargets);
        seek.addProperty("priority", 1.5);
        seek.addProperty("movespeed", 0.028);
        seek.addProperty("seekingRange", 15);
        tasks.add(seek);

        JsonObject wander = new JsonObject();
        wander.addProperty("code", "wander");
        wander.addProperty("priority", 1.0);
        wander.addProperty("movespeed", 0.01);
        tasks.add(wander);

        b.add("aitasks", tasks);
        return b;
    }

    private static JsonObject buildTaskAiNpc() {
        JsonObject b = behavior("taskai");
        JsonArray tasks = new JsonArray();

        JsonObject look = new JsonObject();
        look.addProperty("code", "lookaround");
        look.addProperty("priority", 1.2);
        tasks.add(look);

        JsonObject idle = new JsonObject();
        idle.addProperty("code", "idle");
        idle.addProperty("priority", 1.0);
        idle.addProperty("minduration", 3000);
        idle.addProperty("maxduration", 7000);
        tasks.add(idle);

        b.add("aitasks", tasks);
        return b;
    }
}
