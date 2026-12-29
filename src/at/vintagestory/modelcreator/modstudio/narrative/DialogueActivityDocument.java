package at.vintagestory.modelcreator.modstudio.narrative;

import at.vintagestory.modelcreator.modstudio.json.VsJson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Lossless Vintage Story 1.22 document wrapper for:
 * <ul>
 *   <li>NPC Dialogues ({@code assets/<modid>/config/dialogue/*.json})</li>
 *   <li>NPC Entity Activity Collections ({@code assets/<modid>/config/activitycollections/*.json},
 *       including Newtonsoft.Json {@code $type} / {@code $values} wrappers)</li>
 * </ul>
 * All mutations edit existing {@link JsonObject} instances in place so unknown properties,
 * {@code $type} annotations, {@code minDistance}, {@code range}, {@code codes}, and custom
 * fields survive round-trip save without data loss.
 */
public class DialogueActivityDocument {

    public enum Kind {
        DIALOGUE,
        ACTIVITY_COLLECTION
    }

    public static final String TYPE_COLLECTION =
            "Vintagestory.GameContent.EntityActivityCollection, VSSurvivalMod";
    public static final String TYPE_ACTIVITY_LIST =
            "System.Collections.Generic.List`1[[Vintagestory.GameContent.EntityActivity, VSSurvivalMod]], System.Private.CoreLib";
    public static final String TYPE_ACTIVITY =
            "Vintagestory.GameContent.EntityActivity, VSSurvivalMod";
    public static final String TYPE_CONDITION_ARRAY =
            "Vintagestory.GameContent.IActionCondition[], VSSurvivalMod";
    public static final String TYPE_ACTION_ARRAY =
            "Vintagestory.GameContent.IEntityAction[], VSSurvivalMod";
    public static final String TYPE_ANIM_META =
            "Vintagestory.API.Common.AnimationMetaData, VintagestoryAPI";
    public static final String TYPE_ELEMENT_WEIGHT_DICT =
            "System.Collections.Generic.Dictionary`2[[System.String, System.Private.CoreLib],[System.Single, System.Private.CoreLib]], System.Private.CoreLib";

    public static final String[] CONDITION_TEMPLATES = {
            "EmotionStateCondition",
            "TemporalStormCondition",
            "AfterActivityCondition",
            "HeldCondition"
    };

    public static final String[] ACTION_TEMPLATES = {
            "GotoAction",
            "PlayAnimationAction",
            "EquipAction",
            "StandardAIAction",
            "TalkAction",
            "PlaySoundAction"
    };

    public record DialogueLine(
            String value,
            String jumpTo,
            String conditionJson,
            String conditionsJson
    ) {
        public DialogueLine {
            value = value == null ? "" : value;
            jumpTo = jumpTo == null ? "" : jumpTo.trim();
            conditionJson = conditionJson == null ? "" : conditionJson.trim();
            conditionsJson = conditionsJson == null ? "" : conditionsJson.trim();
        }
    }

    public record DialogueComponentSummary(
            String code,
            String owner,
            String type,
            String jumpTo,
            String variable,
            String isValue,
            String isNotValue,
            String thenJumpTo,
            String elseJumpTo,
            String sound,
            String trigger,
            String triggerDataJson,
            String setVariablesJson,
            int textCount
    ) {
    }

    public record ActivitySummary(
            int slot,
            double priority,
            String name,
            String code,
            int conditionsOp,
            int conditionCount,
            int actionCount
    ) {
    }

    private Kind kind;
    private JsonObject root;
    private Path filePath;

    public DialogueActivityDocument(Kind kind) {
        this(kind, new JsonObject(), null);
    }

    public DialogueActivityDocument(Kind kind, JsonObject root, Path filePath) {
        this.kind = kind != null ? kind : Kind.DIALOGUE;
        this.root = root != null ? root : new JsonObject();
        this.filePath = filePath;
    }

    public static DialogueActivityDocument load(Path path) throws IOException {
        JsonObject obj = VsJson.readObject(path);
        Kind detected = detectKind(path, obj);
        return new DialogueActivityDocument(detected, obj, path);
    }

    public static DialogueActivityDocument loadDialogue(Path path) throws IOException {
        return new DialogueActivityDocument(Kind.DIALOGUE, VsJson.readObject(path), path);
    }

    public static DialogueActivityDocument loadActivityCollection(Path path) throws IOException {
        return new DialogueActivityDocument(Kind.ACTIVITY_COLLECTION, VsJson.readObject(path), path);
    }

    public static Kind detectKind(Path path, JsonObject obj) {
        if (obj != null) {
            if (obj.has("Activities")) {
                return Kind.ACTIVITY_COLLECTION;
            }
            String type = VsJson.getString(obj, "$type", "");
            if (type.contains("EntityActivityCollection")) {
                return Kind.ACTIVITY_COLLECTION;
            }
            if (obj.has("components")) {
                return Kind.DIALOGUE;
            }
        }
        if (path != null) {
            String norm = path.toAbsolutePath().normalize().toString().replace('\\', '/').toLowerCase(Locale.ROOT);
            if (norm.contains("/activitycollections/")) {
                return Kind.ACTIVITY_COLLECTION;
            }
            if (norm.contains("/dialogue/")) {
                return Kind.DIALOGUE;
            }
        }
        return Kind.DIALOGUE;
    }

    public static DialogueActivityDocument createTraderDialogue(String npcOwner) {
        String owner = (npcOwner == null || npcOwner.isBlank()) ? "trader" : npcOwner.trim();
        DialogueActivityDocument doc = new DialogueActivityDocument(Kind.DIALOGUE);

        doc.addConditionComponent("testhasmet", owner, "entity.hasmet", "true", "firstmeet", "welcomeback");

        int firstIdx = doc.addTalkComponent(
                "firstmeet",
                owner,
                "Greetings, traveler! Take a look at my wares.",
                "main"
        );
        JsonObject firstObj = doc.getComponentObject(firstIdx);
        if (firstObj != null) {
            JsonObject vars = new JsonObject();
            vars.addProperty("entity.hasmet", "true");
            firstObj.add("setVariables", vars);
        }

        doc.addTalkComponent("welcomeback", owner, "Welcome back, {{playername}}! What can I do for you?", "main");

        int mainIdx = doc.addComponent("main", "player", "talk");
        doc.addDialogueLine(mainIdx, new DialogueLine("Got anything to trade, {{npcname}}?", "opentrade", "", ""));
        doc.addDialogueLine(mainIdx, new DialogueLine("Tell me about this place.", "about", "", ""));
        doc.addDialogueLine(mainIdx, new DialogueLine("Farewell.", "goodbye", "", ""));

        doc.addTalkComponent("about", owner, "Quiet roads lately, save for the occasional drifter.", "main");

        int tradeIdx = doc.addTriggerComponent("opentrade", owner, "opentrade", "");
        JsonObject tradeObj = doc.getComponentObject(tradeIdx);
        if (tradeObj != null) {
            JsonObject vars = new JsonObject();
            vars.addProperty("entity.didtrade", "true");
            tradeObj.add("setVariables", vars);
        }

        doc.addTalkComponent("goodbye", owner, "Safe travels out there.", "");
        return doc;
    }

    public static DialogueActivityDocument createNpcActivityCollection(String name) {
        String cleanName = (name == null || name.isBlank()) ? "customnpc" : name.trim();
        DialogueActivityDocument doc = new DialogueActivityDocument(Kind.ACTIVITY_COLLECTION);
        doc.root.addProperty("$type", TYPE_COLLECTION);
        doc.setCollectionName(cleanName);

        int attackedIdx = doc.addActivity("onattacked", "onattacked", 0, 20.0, 1);
        doc.addConditionTemplate(attackedIdx, "EmotionStateCondition");
        doc.addActionTemplate(attackedIdx, "EquipAction");
        doc.addActionTemplate(attackedIdx, "StandardAIAction");

        int greetIdx = doc.addActivity("greet", "greet", 0, 5.0, 1);
        doc.addActionTemplate(greetIdx, "TalkAction");
        doc.addActionTemplate(greetIdx, "PlayAnimationAction");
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
        this.root = VsJson.parseObject(jsonText);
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

    // =========================================================================
    // Dialogue API (config/dialogue/*.json)
    // =========================================================================

    public int getComponentCount() {
        JsonArray arr = getComponentsArray(false);
        return arr != null ? arr.size() : 0;
    }

    public JsonObject getComponentObject(int index) {
        JsonArray arr = getComponentsArray(false);
        if (arr == null || index < 0 || index >= arr.size()) {
            return null;
        }
        JsonElement el = arr.get(index);
        return el.isJsonObject() ? el.getAsJsonObject() : null;
    }

    public List<DialogueComponentSummary> getComponents() {
        List<DialogueComponentSummary> out = new ArrayList<>();
        JsonArray arr = getComponentsArray(false);
        if (arr == null) return out;
        for (int i = 0; i < arr.size(); i++) {
            DialogueComponentSummary s = getComponent(i);
            if (s != null) {
                out.add(s);
            }
        }
        return out;
    }

    public DialogueComponentSummary getComponent(int index) {
        JsonObject obj = getComponentObject(index);
        if (obj == null) return null;
        JsonArray textArr = VsJson.getArray(obj, "text");
        String triggerDataJson = obj.has("triggerdata") && !obj.get("triggerdata").isJsonNull()
                ? VsJson.formatPretty(obj.get("triggerdata"))
                : "";
        String setVarsJson = obj.has("setVariables") && !obj.get("setVariables").isJsonNull()
                ? VsJson.formatPretty(obj.get("setVariables"))
                : "";
        return new DialogueComponentSummary(
                VsJson.getString(obj, "code", ""),
                VsJson.getString(obj, "owner", ""),
                VsJson.getString(obj, "type", ""),
                VsJson.getString(obj, "jumpTo", ""),
                VsJson.getString(obj, "variable", ""),
                VsJson.getString(obj, "isValue", ""),
                VsJson.getString(obj, "isNotValue", ""),
                VsJson.getString(obj, "thenJumpTo", ""),
                VsJson.getString(obj, "elseJumpTo", ""),
                VsJson.getString(obj, "sound", ""),
                VsJson.getString(obj, "trigger", ""),
                triggerDataJson,
                setVarsJson,
                textArr != null ? textArr.size() : 0
        );
    }

    public int addComponent(String code, String owner, String type) {
        JsonArray arr = getComponentsArray(true);
        JsonObject comp = new JsonObject();
        VsJson.setOrRemoveString(comp, "code", code);
        VsJson.setOrRemoveString(comp, "owner", owner);
        VsJson.setOrRemoveString(comp, "type", type);
        arr.add(comp);
        return arr.size() - 1;
    }

    public int addTalkComponent(String code, String owner, String firstLineText, String jumpTo) {
        int idx = addComponent(code, owner, "talk");
        JsonObject comp = getComponentObject(idx);
        if (comp != null) {
            if (firstLineText != null && !firstLineText.isBlank()) {
                addDialogueLine(idx, new DialogueLine(firstLineText, "", "", ""));
            }
            VsJson.setOrRemoveString(comp, "jumpTo", jumpTo);
        }
        return idx;
    }

    public int addConditionComponent(
            String code,
            String owner,
            String variable,
            String isNotValue,
            String thenJumpTo,
            String elseJumpTo
    ) {
        int idx = addComponent(code, owner, "condition");
        JsonObject comp = getComponentObject(idx);
        if (comp != null) {
            VsJson.setOrRemoveString(comp, "variable", variable);
            VsJson.setOrRemoveString(comp, "isNotValue", isNotValue);
            VsJson.setOrRemoveString(comp, "thenJumpTo", thenJumpTo);
            VsJson.setOrRemoveString(comp, "elseJumpTo", elseJumpTo);
        }
        return idx;
    }

    public int addTriggerComponent(String code, String owner, String trigger, String jumpTo) {
        int idx = addComponent(code, owner, "");
        JsonObject comp = getComponentObject(idx);
        if (comp != null) {
            VsJson.setOrRemoveString(comp, "trigger", trigger);
            VsJson.setOrRemoveString(comp, "jumpTo", jumpTo);
        }
        return idx;
    }

    /**
     * Updates fields of an existing dialogue component in place so {@code text},
     * {@code minDistance}, {@code range}, {@code codes}, {@code conditions}, and any
     * unknown properties remain completely untouched.
     */
    public void updateComponent(
            int index,
            String code,
            String owner,
            String type,
            String jumpTo,
            String variable,
            String isValue,
            String isNotValue,
            String thenJumpTo,
            String elseJumpTo,
            String sound,
            String trigger,
            String triggerDataJson,
            String setVariablesJson
    ) {
        JsonObject comp = getComponentObject(index);
        if (comp == null) return;

        VsJson.setOrRemoveString(comp, "code", code);
        VsJson.setOrRemoveString(comp, "owner", owner);
        VsJson.setOrRemoveString(comp, "type", type);
        VsJson.setOrRemoveString(comp, "jumpTo", jumpTo);
        VsJson.setOrRemoveString(comp, "variable", variable);
        VsJson.setOrRemoveString(comp, "isValue", isValue);
        VsJson.setOrRemoveString(comp, "isNotValue", isNotValue);
        VsJson.setOrRemoveString(comp, "thenJumpTo", thenJumpTo);
        VsJson.setOrRemoveString(comp, "elseJumpTo", elseJumpTo);
        VsJson.setOrRemoveString(comp, "sound", sound);
        VsJson.setOrRemoveString(comp, "trigger", trigger);

        if (triggerDataJson == null || triggerDataJson.isBlank()) {
            comp.remove("triggerdata");
        } else {
            comp.add("triggerdata", VsJson.parseObject(triggerDataJson));
        }

        if (setVariablesJson == null || setVariablesJson.isBlank()) {
            comp.remove("setVariables");
        } else {
            comp.add("setVariables", VsJson.parseObject(setVariablesJson));
        }
    }

    public void removeComponent(int index) {
        JsonArray arr = getComponentsArray(false);
        if (arr == null || index < 0 || index >= arr.size()) {
            return;
        }
        arr.remove(index);
    }

    public void moveComponent(int fromIndex, int toIndex) {
        JsonArray arr = getComponentsArray(false);
        if (arr == null || fromIndex < 0 || fromIndex >= arr.size()
                || toIndex < 0 || toIndex >= arr.size() || fromIndex == toIndex) {
            return;
        }
        JsonArray reordered = moveElementInArray(arr, fromIndex, toIndex);
        root.add("components", reordered);
    }

    public List<DialogueLine> getDialogueLines(int componentIndex) {
        List<DialogueLine> out = new ArrayList<>();
        JsonObject comp = getComponentObject(componentIndex);
        if (comp == null) return out;
        JsonArray textArr = VsJson.getArray(comp, "text");
        if (textArr == null) return out;

        for (JsonElement el : textArr) {
            if (!el.isJsonObject()) continue;
            JsonObject lineObj = el.getAsJsonObject();
            String value = VsJson.getString(lineObj, "value", "");
            String jumpTo = VsJson.getString(lineObj, "jumpTo", "");
            String conditionJson = lineObj.has("condition") && !lineObj.get("condition").isJsonNull()
                    ? VsJson.formatPretty(lineObj.get("condition"))
                    : "";
            String conditionsJson = lineObj.has("conditions") && !lineObj.get("conditions").isJsonNull()
                    ? VsJson.formatPretty(lineObj.get("conditions"))
                    : "";
            out.add(new DialogueLine(value, jumpTo, conditionJson, conditionsJson));
        }
        return out;
    }

    public void addDialogueLine(int componentIndex, DialogueLine line) {
        if (line == null) return;
        JsonObject comp = getComponentObject(componentIndex);
        if (comp == null) return;
        JsonArray textArr = VsJson.getArray(comp, "text");
        if (textArr == null) {
            textArr = new JsonArray();
            comp.add("text", textArr);
        }
        JsonObject lineObj = new JsonObject();
        applyDialogueLine(lineObj, line);
        textArr.add(lineObj);
    }

    /**
     * Mutates the existing line {@link JsonObject} in place to preserve any unknown properties.
     */
    public void updateDialogueLine(int componentIndex, int lineIndex, DialogueLine line) {
        if (line == null) return;
        JsonObject comp = getComponentObject(componentIndex);
        if (comp == null) return;
        JsonArray textArr = VsJson.getArray(comp, "text");
        if (textArr == null || lineIndex < 0 || lineIndex >= textArr.size()) return;

        JsonElement el = textArr.get(lineIndex);
        JsonObject lineObj;
        if (el.isJsonObject()) {
            lineObj = el.getAsJsonObject();
        } else {
            lineObj = new JsonObject();
            textArr.set(lineIndex, lineObj);
        }
        applyDialogueLine(lineObj, line);
    }

    public void removeDialogueLine(int componentIndex, int lineIndex) {
        JsonObject comp = getComponentObject(componentIndex);
        if (comp == null) return;
        JsonArray textArr = VsJson.getArray(comp, "text");
        if (textArr == null || lineIndex < 0 || lineIndex >= textArr.size()) return;
        textArr.remove(lineIndex);
        if (textArr.isEmpty()) {
            comp.remove("text");
        }
    }

    public void moveDialogueLine(int componentIndex, int fromIndex, int toIndex) {
        JsonObject comp = getComponentObject(componentIndex);
        if (comp == null) return;
        JsonArray textArr = VsJson.getArray(comp, "text");
        if (textArr == null || fromIndex < 0 || fromIndex >= textArr.size()
                || toIndex < 0 || toIndex >= textArr.size() || fromIndex == toIndex) {
            return;
        }
        comp.add("text", moveElementInArray(textArr, fromIndex, toIndex));
    }

    public Set<String> getDefinedComponentCodes() {
        Set<String> codes = new LinkedHashSet<>();
        JsonArray arr = getComponentsArray(false);
        if (arr == null) return codes;
        for (JsonElement el : arr) {
            if (!el.isJsonObject()) continue;
            String code = VsJson.getString(el.getAsJsonObject(), "code", "");
            if (!code.isBlank()) {
                codes.add(code);
            }
        }
        return codes;
    }

    /**
     * Checks all {@code jumpTo}, {@code thenJumpTo}, {@code elseJumpTo}, and per-line {@code text[i].jumpTo}
     * references against all defined component {@code code}s.
     *
     * @return list of human-readable broken link descriptions (empty when all jumps are valid).
     */
    public List<String> findBrokenJumpTargets() {
        List<String> broken = new ArrayList<>();
        Set<String> validCodes = getDefinedComponentCodes();
        JsonArray arr = getComponentsArray(false);
        if (arr == null) return broken;

        for (int i = 0; i < arr.size(); i++) {
            JsonElement el = arr.get(i);
            if (!el.isJsonObject()) continue;
            JsonObject comp = el.getAsJsonObject();
            String src = VsJson.getString(comp, "code", "#" + i);

            checkJump(src, "jumpTo", VsJson.getString(comp, "jumpTo", ""), validCodes, broken);
            checkJump(src, "thenJumpTo", VsJson.getString(comp, "thenJumpTo", ""), validCodes, broken);
            checkJump(src, "elseJumpTo", VsJson.getString(comp, "elseJumpTo", ""), validCodes, broken);

            JsonArray textArr = VsJson.getArray(comp, "text");
            if (textArr != null) {
                for (int j = 0; j < textArr.size(); j++) {
                    JsonElement tel = textArr.get(j);
                    if (!tel.isJsonObject()) continue;
                    String target = VsJson.getString(tel.getAsJsonObject(), "jumpTo", "");
                    checkJump(src + ".text[" + j + "]", "jumpTo", target, validCodes, broken);
                }
            }
        }
        return broken;
    }

    private static void checkJump(
            String sourceLabel,
            String fieldName,
            String target,
            Set<String> validCodes,
            List<String> broken
    ) {
        if (target == null || target.isBlank()) {
            return;
        }
        if (!validCodes.contains(target.trim())) {
            broken.add(sourceLabel + "." + fieldName + " -> '" + target.trim() + "'");
        }
    }

    private static void applyDialogueLine(JsonObject lineObj, DialogueLine line) {
        lineObj.addProperty("value", line.value());
        VsJson.setOrRemoveString(lineObj, "jumpTo", line.jumpTo());

        if (line.conditionJson() == null || line.conditionJson().isBlank()) {
            lineObj.remove("condition");
        } else {
            lineObj.add("condition", VsJson.parseObject(line.conditionJson()));
        }

        if (line.conditionsJson() == null || line.conditionsJson().isBlank()) {
            lineObj.remove("conditions");
        } else {
            JsonElement parsed = VsJson.parse(line.conditionsJson());
            if (!parsed.isJsonArray()) {
                throw new IllegalArgumentException("Dialogue line 'conditions' must be a JSON array");
            }
            lineObj.add("conditions", parsed.getAsJsonArray());
        }
    }

    private JsonArray getComponentsArray(boolean createIfMissing) {
        JsonArray arr = VsJson.getArray(root, "components");
        if (arr == null && createIfMissing) {
            arr = new JsonArray();
            root.add("components", arr);
        }
        return arr;
    }

    // =========================================================================
    // Activity Collection API (config/activitycollections/*.json)
    // =========================================================================

    public String getCollectionName() {
        return VsJson.getString(root, "Name", "");
    }

    public void setCollectionName(String name) {
        if (!root.has("$type") && kind == Kind.ACTIVITY_COLLECTION) {
            root.addProperty("$type", TYPE_COLLECTION);
        }
        VsJson.setOrRemoveString(root, "Name", name);
    }

    public int getActivityCount() {
        JsonArray arr = getActivitiesArray(false);
        return arr != null ? arr.size() : 0;
    }

    public JsonObject getActivityObject(int index) {
        JsonArray arr = getActivitiesArray(false);
        if (arr == null || index < 0 || index >= arr.size()) {
            return null;
        }
        JsonElement el = arr.get(index);
        return el.isJsonObject() ? el.getAsJsonObject() : null;
    }

    public List<ActivitySummary> getActivities() {
        List<ActivitySummary> out = new ArrayList<>();
        JsonArray arr = getActivitiesArray(false);
        if (arr == null) return out;
        for (int i = 0; i < arr.size(); i++) {
            ActivitySummary summary = getActivity(i);
            if (summary != null) {
                out.add(summary);
            }
        }
        return out;
    }

    public ActivitySummary getActivity(int index) {
        JsonObject act = getActivityObject(index);
        if (act == null) return null;
        JsonArray conds = getTypedValuesArray(act, "Conditions", TYPE_CONDITION_ARRAY, false);
        JsonArray actions = getTypedValuesArray(act, "Actions", TYPE_ACTION_ARRAY, false);
        return new ActivitySummary(
                VsJson.getInt(act, "Slot", 0),
                VsJson.getDouble(act, "Priority", 1.0),
                VsJson.getString(act, "Name", ""),
                VsJson.getString(act, "Code", ""),
                VsJson.getInt(act, "ConditionsOp", 1),
                conds != null ? conds.size() : 0,
                actions != null ? actions.size() : 0
        );
    }

    public int addActivity(String code, String name, int slot, double priority, int conditionsOp) {
        if (!root.has("$type")) {
            root.addProperty("$type", TYPE_COLLECTION);
        }
        JsonArray activities = getActivitiesArray(true);
        JsonObject act = new JsonObject();
        act.addProperty("$type", TYPE_ACTIVITY);
        act.addProperty("Slot", Math.max(0, slot));
        act.addProperty("Priority", VsJson.round3(priority));
        act.addProperty("Name", name == null ? "" : name.trim());
        act.addProperty("Code", code == null ? "" : code.trim());
        act.add("Conditions", createTypedArrayWrapper(TYPE_CONDITION_ARRAY));
        act.add("Actions", createTypedArrayWrapper(TYPE_ACTION_ARRAY));
        act.addProperty("ConditionsOp", conditionsOp);
        activities.add(act);
        return activities.size() - 1;
    }

    /**
     * Updates an existing activity's metadata in place so {@code $type}, {@code Conditions},
     * {@code Actions}, and any unknown properties remain intact.
     */
    public void updateActivity(int index, String code, String name, int slot, double priority, int conditionsOp) {
        JsonObject act = getActivityObject(index);
        if (act == null) return;
        if (!act.has("$type")) {
            act.addProperty("$type", TYPE_ACTIVITY);
        }
        act.addProperty("Slot", Math.max(0, slot));
        act.addProperty("Priority", VsJson.round3(priority));
        act.addProperty("Name", name == null ? "" : name.trim());
        act.addProperty("Code", code == null ? "" : code.trim());
        act.addProperty("ConditionsOp", conditionsOp);
    }

    public void removeActivity(int index) {
        JsonArray activities = getActivitiesArray(false);
        if (activities == null || index < 0 || index >= activities.size()) {
            return;
        }
        activities.remove(index);
    }

    public void moveActivity(int fromIndex, int toIndex) {
        JsonArray activities = getActivitiesArray(false);
        if (activities == null || fromIndex < 0 || fromIndex >= activities.size()
                || toIndex < 0 || toIndex >= activities.size() || fromIndex == toIndex) {
            return;
        }
        JsonArray reordered = moveElementInArray(activities, fromIndex, toIndex);
        replaceActivitiesArray(reordered);
    }

    public String getActivityConditionsJson(int activityIndex) {
        JsonObject act = getActivityObject(activityIndex);
        if (act == null) return "[]";
        JsonArray arr = getTypedValuesArray(act, "Conditions", TYPE_CONDITION_ARRAY, false);
        return VsJson.formatPretty(arr != null ? arr : new JsonArray());
    }

    public void setActivityConditionsJson(int activityIndex, String jsonArrayText) {
        JsonObject act = getActivityObject(activityIndex);
        if (act == null) return;
        JsonArray parsed = parseArrayOrValues(jsonArrayText, "Conditions");
        setTypedValuesArray(act, "Conditions", TYPE_CONDITION_ARRAY, parsed);
    }

    public String getActivityActionsJson(int activityIndex) {
        JsonObject act = getActivityObject(activityIndex);
        if (act == null) return "[]";
        JsonArray arr = getTypedValuesArray(act, "Actions", TYPE_ACTION_ARRAY, false);
        return VsJson.formatPretty(arr != null ? arr : new JsonArray());
    }

    public void setActivityActionsJson(int activityIndex, String jsonArrayText) {
        JsonObject act = getActivityObject(activityIndex);
        if (act == null) return;
        JsonArray parsed = parseArrayOrValues(jsonArrayText, "Actions");
        setTypedValuesArray(act, "Actions", TYPE_ACTION_ARRAY, parsed);
    }

    public void addCondition(int activityIndex, JsonObject condition) {
        if (condition == null) return;
        JsonObject act = getActivityObject(activityIndex);
        if (act == null) return;
        JsonArray arr = getTypedValuesArray(act, "Conditions", TYPE_CONDITION_ARRAY, true);
        arr.add(condition);
    }

    public void addAction(int activityIndex, JsonObject action) {
        if (action == null) return;
        JsonObject act = getActivityObject(activityIndex);
        if (act == null) return;
        JsonArray arr = getTypedValuesArray(act, "Actions", TYPE_ACTION_ARRAY, true);
        arr.add(action);
    }

    public void addConditionTemplate(int activityIndex, String templateName) {
        addCondition(activityIndex, createConditionTemplate(templateName));
    }

    public void addActionTemplate(int activityIndex, String templateName) {
        addAction(activityIndex, createActionTemplate(templateName));
    }

    public static JsonObject createConditionTemplate(String templateName) {
        String key = templateName == null ? "" : templateName.trim();
        JsonObject obj = new JsonObject();
        switch (key) {
            case "TemporalStormCondition" -> {
                obj.addProperty("$type", "Vintagestory.GameContent.TemporalStormCondition, VSSurvivalMod");
                obj.addProperty("Invert", false);
            }
            case "AfterActivityCondition" -> {
                obj.addProperty("$type", "Vintagestory.GameContent.AfterActivityCondition, VSSurvivalMod");
                obj.addProperty("activity", "idle");
                obj.addProperty("Invert", false);
            }
            case "HeldCondition" -> {
                obj.addProperty("$type", "Vintagestory.GameContent.HeldCondition, VSSurvivalMod");
                obj.addProperty("Code", "game:spear-generic-blackbronze");
                obj.addProperty("Invert", false);
            }
            default -> {
                obj.addProperty("$type", "Vintagestory.GameContent.EmotionStateCondition, VSSurvivalMod");
                obj.addProperty("emotionState", "aggressiveondamage");
                obj.addProperty("Invert", false);
            }
        }
        return obj;
    }

    public static JsonObject createActionTemplate(String templateName) {
        String key = templateName == null ? "" : templateName.trim();
        JsonObject obj = new JsonObject();
        switch (key) {
            case "GotoAction" -> {
                obj.addProperty("$type", "Vintagestory.GameContent.GotoAction, VSSurvivalMod");
                obj.addProperty("AnimSpeed", 1.0);
                obj.addProperty("WalkSpeed", 0.02);
                obj.addProperty("AnimCode", "walk");
                obj.addProperty("Astar", false);
                obj.addProperty("Radius", 0.0);
                obj.addProperty("targetX", 0.0);
                obj.addProperty("targetY", 0.0);
                obj.addProperty("targetZ", 0.0);
            }
            case "PlayAnimationAction" -> {
                obj.addProperty("$type", "Vintagestory.GameContent.PlayAnimationAction, VSSurvivalMod");
                JsonObject meta = new JsonObject();
                meta.addProperty("$type", TYPE_ANIM_META);
                meta.addProperty("Code", "idle");
                meta.add("Attributes", JsonNull.INSTANCE);
                meta.addProperty("Animation", "idle");
                meta.addProperty("Weight", 1.0);
                JsonObject elemWeight = new JsonObject();
                elemWeight.addProperty("$type", TYPE_ELEMENT_WEIGHT_DICT);
                meta.add("ElementWeight", elemWeight);
                meta.addProperty("AnimationSpeed", 1.0);
                obj.add("meta", meta);
            }
            case "EquipAction" -> {
                obj.addProperty("$type", "Vintagestory.GameContent.EquipAction, VSSurvivalMod");
                obj.addProperty("Target", "righthand");
                obj.addProperty("Value", "{ type: \"item\", code: \"spear-generic-blackbronze\" }");
            }
            case "StandardAIAction" -> {
                obj.addProperty("$type", "Vintagestory.GameContent.StandardAIAction, VSSurvivalMod");
                obj.addProperty("durationSeconds", 60.0);
            }
            case "TalkAction" -> {
                obj.addProperty("$type", "Vintagestory.GameContent.TalkAction, VSSurvivalMod");
                obj.addProperty("talkType", "Meet");
            }
            case "PlaySoundAction" -> {
                obj.addProperty("$type", "Vintagestory.GameContent.PlaySoundAction, VSSurvivalMod");
                obj.addProperty("delaySeconds", 0.0);
                obj.addProperty("soundLocation", "game:sounds/effect/cashregister");
                obj.addProperty("randomizePitch", false);
                obj.addProperty("range", 32.0);
                obj.addProperty("volume", 1.0);
            }
            default -> {
                obj.addProperty("$type", "Vintagestory.GameContent.StandardAIAction, VSSurvivalMod");
                obj.addProperty("durationSeconds", 30.0);
            }
        }
        return obj;
    }

    public static JsonObject createEquipActionForAsset(String assetType, String assetCode) {
        String type = (assetType == null || assetType.isBlank()) ? "item" : assetType.trim();
        String code = (assetCode == null || assetCode.isBlank()) ? "game:stick" : assetCode.trim();
        JsonObject obj = new JsonObject();
        obj.addProperty("$type", "Vintagestory.GameContent.EquipAction, VSSurvivalMod");
        obj.addProperty("Target", "righthand");
        obj.addProperty("Value", "{ type: \"" + escapeQuotes(type) + "\", code: \"" + escapeQuotes(code) + "\" }");
        return obj;
    }

    public static JsonObject createHeldConditionForAsset(String assetCode) {
        String code = (assetCode == null || assetCode.isBlank()) ? "game:stick" : assetCode.trim();
        JsonObject obj = new JsonObject();
        obj.addProperty("$type", "Vintagestory.GameContent.HeldCondition, VSSurvivalMod");
        obj.addProperty("Code", code);
        obj.addProperty("Invert", false);
        return obj;
    }

    // ===== Internal Helpers for Newtonsoft $values & Plain Array Compatibility =====

    private JsonArray getActivitiesArray(boolean createIfMissing) {
        return getTypedValuesArray(root, "Activities", TYPE_ACTIVITY_LIST, createIfMissing);
    }

    private void replaceActivitiesArray(JsonArray newArray) {
        setTypedValuesArray(root, "Activities", TYPE_ACTIVITY_LIST, newArray);
    }

    private static JsonArray getTypedValuesArray(
            JsonObject parent,
            String fieldName,
            String wrapperType,
            boolean createIfMissing
    ) {
        if (parent == null) return null;
        JsonElement el = parent.get(fieldName);
        if (el != null && el.isJsonArray()) {
            return el.getAsJsonArray();
        }
        if (el != null && el.isJsonObject()) {
            JsonObject wrapper = el.getAsJsonObject();
            JsonArray values = VsJson.getArray(wrapper, "$values");
            if (values == null && createIfMissing) {
                values = new JsonArray();
                wrapper.add("$values", values);
            }
            return values;
        }
        if (!createIfMissing) {
            return null;
        }
        JsonObject wrapper = createTypedArrayWrapper(wrapperType);
        parent.add(fieldName, wrapper);
        return wrapper.getAsJsonArray("$values");
    }

    private static void setTypedValuesArray(
            JsonObject parent,
            String fieldName,
            String wrapperType,
            JsonArray newValues
    ) {
        JsonElement existing = parent.get(fieldName);
        if (existing != null && existing.isJsonArray()) {
            parent.add(fieldName, newValues);
            return;
        }
        JsonObject wrapper;
        if (existing != null && existing.isJsonObject()) {
            wrapper = existing.getAsJsonObject();
            if (!wrapper.has("$type")) {
                wrapper.addProperty("$type", wrapperType);
            }
        } else {
            wrapper = new JsonObject();
            wrapper.addProperty("$type", wrapperType);
            parent.add(fieldName, wrapper);
        }
        wrapper.add("$values", newValues);
    }

    private static JsonObject createTypedArrayWrapper(String typeString) {
        JsonObject wrapper = new JsonObject();
        wrapper.addProperty("$type", typeString);
        wrapper.add("$values", new JsonArray());
        return wrapper;
    }

    private static JsonArray parseArrayOrValues(String jsonText, String label) {
        if (jsonText == null || jsonText.isBlank()) {
            return new JsonArray();
        }
        JsonElement el = VsJson.parse(jsonText);
        if (el.isJsonArray()) {
            return el.getAsJsonArray();
        }
        if (el.isJsonObject()) {
            JsonArray values = VsJson.getArray(el.getAsJsonObject(), "$values");
            if (values != null) {
                return values;
            }
        }
        throw new IllegalArgumentException(label + " must be a JSON array (or object with '$values' array)");
    }

    private static JsonArray moveElementInArray(JsonArray arr, int fromIndex, int toIndex) {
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
        return reordered;
    }

    private static String escapeQuotes(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
