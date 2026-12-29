package at.vintagestory.modelcreator.modstudio.world;

import at.vintagestory.modelcreator.modstudio.json.VsJson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Lossless model and JSON helper for Vintage Story entity server.behaviors[code="taskai"].
 * Preserves aiCreatureType, all sibling server behaviors, and rare / *ByType fields inside each AI task.
 */
public final class EntityAiTaskHelper {

    private static final List<String> KNOWN_TASK_CODES = List.of(
            "meleeattack",
            "seekentity",
            "fleeentity",
            "wander",
            "idle",
            "lookaround",
            "getoutofwater",
            "seekfoodandeat",
            "throwatentity",
            "stayclosetoentity",
            "gotoentity",
            "seekblockandlay",
            "stayclose",
            "followmaster",
            "useinventory",
            "turretmode"
    );

    private static final List<String> KNOWN_EMOTION_STATES = List.of(
            "",
            "fleeondamage",
            "aggressiveondamage",
            "saturated",
            "alarmherdondamage",
            "fleeing"
    );

    private static final List<String> KNOWN_CREATURE_TYPES = List.of(
            "",
            "LandCreature",
            "SeaCreature",
            "AirCreature",
            "Humanoid"
    );

    private static final List<String> KNOWN_DAMAGE_TYPES = List.of(
            "",
            "SlashingAttack",
            "PiercingAttack",
            "BluntAttack"
    );

    private static final Set<String> STANDARD_TASK_KEYS = Set.of(
            "code", "priority", "priorityForCancel", "entityCodes",
            "movespeed", "seekingRange", "damage", "damageTier", "damageType",
            "mincooldown", "maxcooldown", "minduration", "maxduration",
            "animation", "animationSpeed", "sound",
            "whenInEmotionState", "whenNotInEmotionState",
            "executionChance", "preferredLightLevel", "slot"
    );

    /**
     * Mutable lossless representation of a single entry in taskai.aitasks[].
     * Stores both typed primary fields and a deep-copied rawJson backing object so rare
     * and *ByType fields (e.g. damageByType, movespeedByType, duringDayTimeFrames) survive edits.
     */
    public static final class AiTaskEntry {
        private String code;
        private double priority;
        private Double priorityForCancel;
        private List<String> entityCodes = new ArrayList<>();
        private Double movespeed;
        private Double seekingRange;
        private Double damage;
        private Integer damageTier;
        private String damageType = "";
        private Integer mincooldown;
        private Integer maxcooldown;
        private Integer minduration;
        private Integer maxduration;
        private String animation = "";
        private Double animationSpeed;
        private String sound = "";
        private String whenInEmotionState = "";
        private String whenNotInEmotionState = "";
        private Double executionChance;
        private Integer preferredLightLevel;
        private Integer slot;
        private JsonObject rawJson = new JsonObject();

        public AiTaskEntry() {
            this("idle", 1.0);
        }

        public AiTaskEntry(String code, double priority) {
            this.code = (code == null || code.isBlank()) ? "idle" : code.trim();
            this.priority = priority;
        }

        public AiTaskEntry copy() {
            return EntityAiTaskHelper.fromJson(EntityAiTaskHelper.toJson(this));
        }

        public String getCode() {
            return code;
        }

        public void setCode(String code) {
            this.code = (code == null || code.isBlank()) ? "idle" : code.trim();
        }

        public double getPriority() {
            return priority;
        }

        public void setPriority(double priority) {
            this.priority = priority;
        }

        public Double getPriorityForCancel() {
            return priorityForCancel;
        }

        public void setPriorityForCancel(Double priorityForCancel) {
            this.priorityForCancel = priorityForCancel;
        }

        public List<String> getEntityCodes() {
            return entityCodes;
        }

        public void setEntityCodes(List<String> entityCodes) {
            this.entityCodes = entityCodes != null ? new ArrayList<>(entityCodes) : new ArrayList<>();
        }

        public Double getMovespeed() {
            return movespeed;
        }

        public void setMovespeed(Double movespeed) {
            this.movespeed = movespeed;
        }

        public Double getSeekingRange() {
            return seekingRange;
        }

        public void setSeekingRange(Double seekingRange) {
            this.seekingRange = seekingRange;
        }

        public Double getDamage() {
            return damage;
        }

        public void setDamage(Double damage) {
            this.damage = damage;
        }

        public Integer getDamageTier() {
            return damageTier;
        }

        public void setDamageTier(Integer damageTier) {
            this.damageTier = damageTier;
        }

        public String getDamageType() {
            return damageType;
        }

        public void setDamageType(String damageType) {
            this.damageType = damageType != null ? damageType.trim() : "";
        }

        public Integer getMincooldown() {
            return mincooldown;
        }

        public void setMincooldown(Integer mincooldown) {
            this.mincooldown = mincooldown;
        }

        public Integer getMaxcooldown() {
            return maxcooldown;
        }

        public void setMaxcooldown(Integer maxcooldown) {
            this.maxcooldown = maxcooldown;
        }

        public Integer getMinduration() {
            return minduration;
        }

        public void setMinduration(Integer minduration) {
            this.minduration = minduration;
        }

        public Integer getMaxduration() {
            return maxduration;
        }

        public void setMaxduration(Integer maxduration) {
            this.maxduration = maxduration;
        }

        public String getAnimation() {
            return animation;
        }

        public void setAnimation(String animation) {
            this.animation = animation != null ? animation.trim() : "";
        }

        public Double getAnimationSpeed() {
            return animationSpeed;
        }

        public void setAnimationSpeed(Double animationSpeed) {
            this.animationSpeed = animationSpeed;
        }

        public String getSound() {
            return sound;
        }

        public void setSound(String sound) {
            this.sound = sound != null ? sound.trim() : "";
        }

        public String getWhenInEmotionState() {
            return whenInEmotionState;
        }

        public void setWhenInEmotionState(String whenInEmotionState) {
            this.whenInEmotionState = whenInEmotionState != null ? whenInEmotionState.trim() : "";
        }

        public String getWhenNotInEmotionState() {
            return whenNotInEmotionState;
        }

        public void setWhenNotInEmotionState(String whenNotInEmotionState) {
            this.whenNotInEmotionState = whenNotInEmotionState != null ? whenNotInEmotionState.trim() : "";
        }

        public Double getExecutionChance() {
            return executionChance;
        }

        public void setExecutionChance(Double executionChance) {
            this.executionChance = executionChance;
        }

        public Integer getPreferredLightLevel() {
            return preferredLightLevel;
        }

        public void setPreferredLightLevel(Integer preferredLightLevel) {
            this.preferredLightLevel = preferredLightLevel;
        }

        public Integer getSlot() {
            return slot;
        }

        public void setSlot(Integer slot) {
            this.slot = slot;
        }

        public JsonObject getRawJson() {
            return rawJson != null ? rawJson.deepCopy() : new JsonObject();
        }

        public void setRawJson(JsonObject rawJson) {
            this.rawJson = rawJson != null ? rawJson.deepCopy() : new JsonObject();
        }
    }

    private EntityAiTaskHelper() {
    }

    // =========================================================================
    // Known Constants
    // =========================================================================

    public static List<String> getKnownTaskCodes() {
        return KNOWN_TASK_CODES;
    }

    public static List<String> getKnownEmotionStates() {
        return KNOWN_EMOTION_STATES;
    }

    public static List<String> getKnownCreatureTypes() {
        return KNOWN_CREATURE_TYPES;
    }

    public static List<String> getKnownDamageTypes() {
        return KNOWN_DAMAGE_TYPES;
    }

    // =========================================================================
    // Read / Write Tasks & aiCreatureType (Lossless)
    // =========================================================================

    public static List<AiTaskEntry> readTasks(EntityDocument doc) {
        return doc == null ? new ArrayList<>() : readTasks(doc.getRoot());
    }

    public static List<AiTaskEntry> readTasks(JsonObject entityRoot) {
        List<AiTaskEntry> out = new ArrayList<>();
        JsonObject taskAi = findTaskAiBehavior(entityRoot);
        if (taskAi == null) {
            return out;
        }
        JsonArray tasks = VsJson.getArray(taskAi, "aitasks");
        if (tasks == null) {
            return out;
        }
        for (JsonElement el : tasks) {
            if (el.isJsonObject()) {
                out.add(fromJson(el.getAsJsonObject()));
            }
        }
        return out;
    }

    public static void writeTasks(EntityDocument doc, List<AiTaskEntry> tasks) {
        if (doc == null) return;
        writeTasks(doc.getRoot(), tasks);
    }

    public static void writeTasks(JsonObject entityRoot, List<AiTaskEntry> tasks) {
        if (entityRoot == null) return;

        if (tasks == null || tasks.isEmpty()) {
            JsonObject taskAi = findTaskAiBehavior(entityRoot);
            if (taskAi != null) {
                taskAi.remove("aitasks");
                if (taskAi.size() <= 1) {
                    removeTaskAiBehavior(entityRoot);
                }
            }
            return;
        }

        JsonObject taskAi = getOrCreateTaskAiBehavior(entityRoot);
        JsonArray arr = new JsonArray();
        for (AiTaskEntry entry : tasks) {
            if (entry == null) continue;
            arr.add(toJson(entry));
        }
        taskAi.add("aitasks", arr);
    }

    public static String getAiCreatureType(EntityDocument doc) {
        return doc == null ? "" : getAiCreatureType(doc.getRoot());
    }

    public static String getAiCreatureType(JsonObject entityRoot) {
        JsonObject taskAi = findTaskAiBehavior(entityRoot);
        return VsJson.getString(taskAi, "aiCreatureType", "");
    }

    public static void setAiCreatureType(EntityDocument doc, String creatureType) {
        if (doc == null) return;
        setAiCreatureType(doc.getRoot(), creatureType);
    }

    public static void setAiCreatureType(JsonObject entityRoot, String creatureType) {
        if (entityRoot == null) return;
        if (creatureType == null || creatureType.isBlank()) {
            JsonObject taskAi = findTaskAiBehavior(entityRoot);
            if (taskAi != null) {
                taskAi.remove("aiCreatureType");
                if (taskAi.size() <= 1) {
                    removeTaskAiBehavior(entityRoot);
                }
            }
            return;
        }
        JsonObject taskAi = getOrCreateTaskAiBehavior(entityRoot);
        taskAi.addProperty("aiCreatureType", creatureType.trim());
    }

    // =========================================================================
    // Single-Task Serialization (Lossless)
    // =========================================================================

    public static AiTaskEntry fromJson(JsonObject obj) {
        AiTaskEntry entry = new AiTaskEntry();
        if (obj == null) {
            return entry;
        }
        entry.setRawJson(obj.deepCopy());
        entry.setCode(VsJson.getString(obj, "code", "idle"));
        entry.setPriority(VsJson.getDouble(obj, "priority", 1.0));
        entry.setPriorityForCancel(VsJson.getDouble(obj, "priorityForCancel"));
        entry.setEntityCodes(VsJson.getStringList(obj, "entityCodes"));
        entry.setMovespeed(VsJson.getDouble(obj, "movespeed"));
        entry.setSeekingRange(VsJson.getDouble(obj, "seekingRange"));
        entry.setDamage(VsJson.getDouble(obj, "damage"));
        entry.setDamageTier(VsJson.getInt(obj, "damageTier"));
        entry.setDamageType(VsJson.getString(obj, "damageType", ""));
        entry.setMincooldown(VsJson.getInt(obj, "mincooldown"));
        entry.setMaxcooldown(VsJson.getInt(obj, "maxcooldown"));
        entry.setMinduration(VsJson.getInt(obj, "minduration"));
        entry.setMaxduration(VsJson.getInt(obj, "maxduration"));
        entry.setAnimation(VsJson.getString(obj, "animation", ""));
        entry.setAnimationSpeed(VsJson.getDouble(obj, "animationSpeed"));
        entry.setSound(VsJson.getString(obj, "sound", ""));
        entry.setWhenInEmotionState(VsJson.getString(obj, "whenInEmotionState", ""));
        entry.setWhenNotInEmotionState(VsJson.getString(obj, "whenNotInEmotionState", ""));
        entry.setExecutionChance(VsJson.getDouble(obj, "executionChance"));
        entry.setPreferredLightLevel(VsJson.getInt(obj, "preferredLightLevel"));
        entry.setSlot(VsJson.getInt(obj, "slot"));
        return entry;
    }

    public static JsonObject toJson(AiTaskEntry entry) {
        if (entry == null) {
            return new JsonObject();
        }
        JsonObject out = entry.rawJson != null ? entry.rawJson.deepCopy() : new JsonObject();

        out.addProperty("code", (entry.getCode() == null || entry.getCode().isBlank()) ? "idle" : entry.getCode().trim());
        out.addProperty("priority", VsJson.round3(entry.getPriority()));

        setOrRemovePositiveDouble(out, "priorityForCancel", entry.getPriorityForCancel());
        VsJson.setStringList(out, "entityCodes", entry.getEntityCodes());
        setOrRemovePositiveDouble(out, "movespeed", entry.getMovespeed());
        setOrRemovePositiveDouble(out, "seekingRange", entry.getSeekingRange());
        setOrRemovePositiveDouble(out, "damage", entry.getDamage());
        setOrRemoveNonNegativeInt(out, "damageTier", entry.getDamageTier());
        VsJson.setOrRemoveString(out, "damageType", entry.getDamageType());
        setOrRemoveNonNegativeInt(out, "mincooldown", entry.getMincooldown());
        setOrRemoveNonNegativeInt(out, "maxcooldown", entry.getMaxcooldown());
        setOrRemoveNonNegativeInt(out, "minduration", entry.getMinduration());
        setOrRemoveNonNegativeInt(out, "maxduration", entry.getMaxduration());
        VsJson.setOrRemoveString(out, "animation", entry.getAnimation());
        setOrRemovePositiveDouble(out, "animationSpeed", entry.getAnimationSpeed());
        VsJson.setOrRemoveString(out, "sound", entry.getSound());
        VsJson.setOrRemoveString(out, "whenInEmotionState", entry.getWhenInEmotionState());
        VsJson.setOrRemoveString(out, "whenNotInEmotionState", entry.getWhenNotInEmotionState());
        setOrRemovePositiveDouble(out, "executionChance", entry.getExecutionChance());
        setOrRemoveNonNegativeInt(out, "preferredLightLevel", entry.getPreferredLightLevel());
        setOrRemoveNonNegativeInt(out, "slot", entry.getSlot());

        return out;
    }

    /**
     * Returns only the extra/rare keys (e.g. damageByType, movespeedByType, duringDayTimeFrames)
     * preserved in rawJson outside the standard typed fields.
     */
    public static JsonObject extractExtraProperties(AiTaskEntry entry) {
        JsonObject extras = new JsonObject();
        if (entry == null || entry.rawJson == null) {
            return extras;
        }
        for (var e : entry.rawJson.entrySet()) {
            if (!STANDARD_TASK_KEYS.contains(e.getKey())) {
                extras.add(e.getKey(), e.getValue().deepCopy());
            }
        }
        return extras;
    }

    // =========================================================================
    // Vanilla-Accurate Task Templates
    // =========================================================================

    public static AiTaskEntry createTemplate(String taskCode) {
        String code = (taskCode == null || taskCode.isBlank()) ? "idle" : taskCode.trim();
        String lower = code.toLowerCase(Locale.ROOT);
        AiTaskEntry t = new AiTaskEntry(code, 1.0);

        switch (lower) {
            case "meleeattack" -> {
                t.setPriority(2.0);
                t.setEntityCodes(List.of("player"));
                t.setDamage(4.0);
                t.setDamageTier(1);
                t.setDamageType("SlashingAttack");
                t.setMincooldown(1500);
                t.setMaxcooldown(2000);
                t.setAnimation("Attack");
                t.setAnimationSpeed(1.0);
                JsonObject raw = new JsonObject();
                raw.addProperty("attackDurationMs", 800);
                raw.addProperty("damagePlayerAtMs", 500);
                t.setRawJson(raw);
            }
            case "seekentity" -> {
                t.setPriority(1.5);
                t.setEntityCodes(List.of("player"));
                t.setMovespeed(0.028);
                t.setSeekingRange(15.0);
                t.setMincooldown(400);
                t.setMaxcooldown(800);
                t.setAnimation("Run");
                t.setAnimationSpeed(1.3);
            }
            case "fleeentity" -> {
                t.setPriority(1.7);
                t.setEntityCodes(List.of("player"));
                t.setMovespeed(0.035);
                t.setSeekingRange(15.0);
                t.setWhenInEmotionState("fleeondamage");
                t.setAnimation("Run");
                t.setAnimationSpeed(1.5);
            }
            case "wander" -> {
                t.setPriority(1.0);
                t.setMovespeed(0.012);
                t.setPreferredLightLevel(15);
                t.setAnimation("Walk");
                t.setAnimationSpeed(1.0);
            }
            case "idle" -> {
                t.setPriority(0.9);
                t.setMinduration(2500);
                t.setMaxduration(5000);
                t.setMincooldown(2000);
                t.setMaxcooldown(10000);
                t.setAnimation("Idle");
                t.setAnimationSpeed(1.0);
            }
            case "lookaround" -> {
                t.setPriority(0.5);
                t.setMinduration(1500);
                t.setMaxduration(3000);
            }
            case "getoutofwater" -> {
                t.setPriority(1.4);
                t.setMovespeed(0.015);
                t.setAnimation("Walk");
                t.setAnimationSpeed(1.4);
            }
            case "seekfoodandeat" -> {
                t.setPriority(1.3);
                t.setMovespeed(0.015);
                t.setSeekingRange(12.0);
                t.setMincooldown(2000);
                t.setMaxcooldown(6000);
                t.setWhenNotInEmotionState("saturated");
                t.setAnimation("Walk");
            }
            case "throwatentity" -> {
                t.setPriority(1.5);
                t.setPriorityForCancel(9.0);
                t.setEntityCodes(List.of("player"));
                t.setSeekingRange(15.0);
                t.setMincooldown(1000);
                t.setMaxcooldown(8000);
                t.setAnimation("Throw");
                t.setAnimationSpeed(1.5);
                JsonObject raw = new JsonObject();
                raw.addProperty("durationMs", 1200);
                raw.addProperty("releaseAtMs", 700);
                raw.addProperty("projectileDamage", 2);
                raw.addProperty("projectileDamageTier", 1);
                t.setRawJson(raw);
            }
            case "stayclosetoentity" -> {
                t.setPriority(1.3);
                t.setEntityCodes(List.of("player"));
                t.setMovespeed(0.02);
                t.setSeekingRange(10.0);
                t.setAnimation("Walk");
            }
            default -> {
                t.setPriority(1.0);
            }
        }
        return t;
    }

    // =========================================================================
    // Internal Helpers
    // =========================================================================

    private static JsonObject findTaskAiBehavior(JsonObject entityRoot) {
        JsonObject server = VsJson.getObject(entityRoot, "server");
        JsonArray behaviors = VsJson.getArray(server, "behaviors");
        if (behaviors == null) {
            return null;
        }
        for (JsonElement el : behaviors) {
            if (el.isJsonObject()) {
                JsonObject b = el.getAsJsonObject();
                if ("taskai".equalsIgnoreCase(VsJson.getString(b, "code", ""))) {
                    return b;
                }
            }
        }
        return null;
    }

    private static JsonObject getOrCreateTaskAiBehavior(JsonObject entityRoot) {
        JsonObject server = VsJson.getOrCreateObject(entityRoot, "server");
        JsonArray behaviors = VsJson.getArray(server, "behaviors");
        if (behaviors == null) {
            behaviors = new JsonArray();
            server.add("behaviors", behaviors);
        }
        for (JsonElement el : behaviors) {
            if (el.isJsonObject()) {
                JsonObject b = el.getAsJsonObject();
                if ("taskai".equalsIgnoreCase(VsJson.getString(b, "code", ""))) {
                    return b;
                }
            }
        }
        JsonObject taskAi = new JsonObject();
        taskAi.addProperty("code", "taskai");
        behaviors.add(taskAi);
        return taskAi;
    }

    private static void removeTaskAiBehavior(JsonObject entityRoot) {
        JsonObject server = VsJson.getObject(entityRoot, "server");
        JsonArray behaviors = VsJson.getArray(server, "behaviors");
        if (behaviors == null) return;
        for (int i = behaviors.size() - 1; i >= 0; i--) {
            JsonElement el = behaviors.get(i);
            if (el.isJsonObject() && "taskai".equalsIgnoreCase(VsJson.getString(el.getAsJsonObject(), "code", ""))) {
                behaviors.remove(i);
            }
        }
    }

    private static void setOrRemovePositiveDouble(JsonObject obj, String key, Double value) {
        if (value == null || value <= 0.0) {
            obj.remove(key);
        } else {
            obj.addProperty(key, VsJson.round3(value));
        }
    }

    private static void setOrRemoveNonNegativeInt(JsonObject obj, String key, Integer value) {
        if (value == null || value < 0) {
            obj.remove(key);
        } else {
            obj.addProperty(key, value);
        }
    }
}
