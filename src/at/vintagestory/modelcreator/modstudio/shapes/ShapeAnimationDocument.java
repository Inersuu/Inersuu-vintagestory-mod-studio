package at.vintagestory.modelcreator.modstudio.shapes;

import at.vintagestory.modelcreator.modstudio.json.VsJson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.IOException;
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

/**
 * Lossless Vintage Story {@code shape.json} document focused on editing {@code animations}
 * and {@code keyframes} while preserving all model geometry ({@code editor}, {@code textureWidth},
 * {@code textureHeight}, {@code textureSizes}, {@code textures}, {@code elements}, {@code groups},
 * and any unknown fields at root, animation, keyframe, and keyframe-element levels).
 */
public class ShapeAnimationDocument {

    /**
     * Exact values matching Vintage Story's {@code EnumEntityActivityStoppedHandling}.
     */
    public static final String[] ACTIVITY_STOPPED_MODES = {
            "PlayTillEnd", "Rewind", "Stop", "EaseOut"
    };

    /**
     * Exact values matching Vintage Story's {@code EnumEntityAnimationEndHandling}.
     */
    public static final String[] ANIMATION_END_MODES = {
            "Repeat", "Hold", "Stop", "EaseOut"
    };

    private static final Set<String> KNOWN_ANIMATION_KEYS = Set.of(
            "name", "code", "quantityframes", "version",
            "onActivityStopped", "onAnimationEnd", "keyframes"
    );

    private static final Set<String> KNOWN_KEYFRAME_KEYS = Set.of(
            "frame", "elements"
    );

    private static final Set<String> KNOWN_TRANSFORM_KEYS = Set.of(
            "offsetX", "offsetY", "offsetZ",
            "rotationX", "rotationY", "rotationZ",
            "stretchX", "stretchY", "stretchZ",
            "rotShortestDistanceX", "rotShortestDistanceY", "rotShortestDistanceZ"
    );

    /**
     * Animation definition inside a Vintage Story shape's {@code animations} array.
     */
    public static class AnimationDef {
        public String name = "Idle";
        public String code = "idle";
        public int quantityFrames = 30;
        public int version = 0;
        public String onActivityStopped = "PlayTillEnd";
        public String onAnimationEnd = "Repeat";
        public final List<KeyframeDef> keyframes = new ArrayList<>();
        public final Map<String, JsonElement> extraFields = new LinkedHashMap<>();

        public AnimationDef() {
        }

        public AnimationDef(String name, String code, int quantityFrames,
                            String onActivityStopped, String onAnimationEnd) {
            setName(name);
            setCode(code);
            setQuantityFrames(quantityFrames);
            setOnActivityStopped(onActivityStopped);
            setOnAnimationEnd(onAnimationEnd);
        }

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = (name == null || name.isBlank()) ? "Animation" : name.trim();
        }

        public String getCode() {
            return code;
        }

        public void setCode(String code) {
            String raw = (code == null || code.isBlank()) ? this.name : code.trim();
            this.code = raw.toLowerCase(Locale.ROOT).replaceAll("\\s+", "_");
        }

        public int getQuantityFrames() {
            return quantityFrames;
        }

        public void setQuantityFrames(int quantityFrames) {
            this.quantityFrames = Math.max(1, quantityFrames);
        }

        public int getVersion() {
            return version;
        }

        public void setVersion(int version) {
            this.version = Math.max(0, version);
        }

        public String getOnActivityStopped() {
            return onActivityStopped;
        }

        public void setOnActivityStopped(String onActivityStopped) {
            this.onActivityStopped = normalizeMode(onActivityStopped, ACTIVITY_STOPPED_MODES, "PlayTillEnd");
        }

        public String getOnAnimationEnd() {
            return onAnimationEnd;
        }

        public void setOnAnimationEnd(String onAnimationEnd) {
            this.onAnimationEnd = normalizeMode(onAnimationEnd, ANIMATION_END_MODES, "Repeat");
        }

        public List<KeyframeDef> getKeyframes() {
            return keyframes;
        }

        public Map<String, JsonElement> getExtraFields() {
            return extraFields;
        }

        public KeyframeDef findKeyframe(int frame) {
            for (KeyframeDef kf : keyframes) {
                if (kf.frame == frame) {
                    return kf;
                }
            }
            return null;
        }

        public void sortKeyframes() {
            keyframes.sort(Comparator.comparingInt(kf -> kf.frame));
        }

        public JsonObject toJsonObject() {
            JsonObject obj = new JsonObject();
            String safeName = (name == null || name.isBlank()) ? "Animation" : name.trim();
            String safeCode = (code == null || code.isBlank())
                    ? safeName.toLowerCase(Locale.ROOT)
                    : code.trim().toLowerCase(Locale.ROOT);

            obj.addProperty("name", safeName);
            obj.addProperty("code", safeCode);
            if (version > 0) {
                obj.addProperty("version", version);
            }
            obj.addProperty("quantityframes", Math.max(1, quantityFrames));
            obj.addProperty("onActivityStopped", normalizeMode(onActivityStopped, ACTIVITY_STOPPED_MODES, "PlayTillEnd"));
            obj.addProperty("onAnimationEnd", normalizeMode(onAnimationEnd, ANIMATION_END_MODES, "Repeat"));

            for (Map.Entry<String, JsonElement> entry : extraFields.entrySet()) {
                if (!KNOWN_ANIMATION_KEYS.contains(entry.getKey())) {
                    obj.add(entry.getKey(), entry.getValue().deepCopy());
                }
            }

            List<KeyframeDef> sorted = new ArrayList<>(keyframes);
            sorted.sort(Comparator.comparingInt(kf -> kf.frame));
            JsonArray kfArray = new JsonArray();
            for (KeyframeDef kf : sorted) {
                kfArray.add(kf.toJsonObject());
            }
            obj.add("keyframes", kfArray);
            return obj;
        }

        public static AnimationDef fromJsonObject(JsonObject obj) {
            AnimationDef def = new AnimationDef();
            if (obj == null) {
                return def;
            }
            def.name = VsJson.getString(obj, "name", "Animation");
            String rawCode = VsJson.getString(obj, "code", def.name);
            def.code = rawCode.toLowerCase(Locale.ROOT);
            def.quantityFrames = Math.max(1, VsJson.getInt(obj, "quantityframes", 30));
            def.version = Math.max(0, VsJson.getInt(obj, "version", 0));
            def.onActivityStopped = VsJson.getString(obj, "onActivityStopped", "PlayTillEnd");
            def.onAnimationEnd = VsJson.getString(obj, "onAnimationEnd", "Repeat");

            JsonArray kfs = VsJson.getArray(obj, "keyframes");
            if (kfs != null) {
                for (JsonElement el : kfs) {
                    if (el != null && el.isJsonObject()) {
                        def.keyframes.add(KeyframeDef.fromJsonObject(el.getAsJsonObject()));
                    }
                }
            }
            def.sortKeyframes();

            for (Map.Entry<String, JsonElement> entry : obj.entrySet()) {
                if (!KNOWN_ANIMATION_KEYS.contains(entry.getKey())) {
                    def.extraFields.put(entry.getKey(), entry.getValue().deepCopy());
                }
            }
            return def;
        }

        @Override
        public String toString() {
            return name + " [" + code + "] (" + quantityFrames + "f)";
        }
    }

    /**
     * Single keyframe entry inside {@code animation.keyframes}.
     */
    public static class KeyframeDef {
        public int frame = 0;
        public final Map<String, KeyframeElementTransform> elements = new LinkedHashMap<>();
        public final Map<String, JsonElement> extraFields = new LinkedHashMap<>();

        public KeyframeDef() {
        }

        public KeyframeDef(int frame) {
            this.frame = Math.max(0, frame);
        }

        public int getFrame() {
            return frame;
        }

        public void setFrame(int frame) {
            this.frame = Math.max(0, frame);
        }

        public Map<String, KeyframeElementTransform> getElements() {
            return elements;
        }

        public Map<String, JsonElement> getExtraFields() {
            return extraFields;
        }

        public JsonObject toJsonObject() {
            JsonObject obj = new JsonObject();
            obj.addProperty("frame", Math.max(0, frame));

            JsonObject elemsObj = new JsonObject();
            for (Map.Entry<String, KeyframeElementTransform> entry : elements.entrySet()) {
                String elemName = entry.getKey();
                KeyframeElementTransform tr = entry.getValue();
                if (elemName == null || elemName.isBlank() || tr == null || tr.isEmpty()) {
                    continue;
                }
                elemsObj.add(elemName, tr.toJsonObject());
            }
            obj.add("elements", elemsObj);

            for (Map.Entry<String, JsonElement> entry : extraFields.entrySet()) {
                if (!KNOWN_KEYFRAME_KEYS.contains(entry.getKey())) {
                    obj.add(entry.getKey(), entry.getValue().deepCopy());
                }
            }
            return obj;
        }

        public static KeyframeDef fromJsonObject(JsonObject obj) {
            KeyframeDef kf = new KeyframeDef();
            if (obj == null) {
                return kf;
            }
            kf.frame = Math.max(0, VsJson.getInt(obj, "frame", 0));

            JsonObject elemsObj = VsJson.getObject(obj, "elements");
            if (elemsObj != null) {
                for (Map.Entry<String, JsonElement> entry : elemsObj.entrySet()) {
                    if (entry.getValue() != null && entry.getValue().isJsonObject()) {
                        kf.elements.put(
                                entry.getKey(),
                                KeyframeElementTransform.fromJsonObject(entry.getValue().getAsJsonObject())
                        );
                    }
                }
            }

            for (Map.Entry<String, JsonElement> entry : obj.entrySet()) {
                if (!KNOWN_KEYFRAME_KEYS.contains(entry.getKey())) {
                    kf.extraFields.put(entry.getKey(), entry.getValue().deepCopy());
                }
            }
            return kf;
        }

        @Override
        public String toString() {
            return "Frame " + frame + " (" + elements.size() + " el)";
        }
    }

    /**
     * Per-element transform inside a keyframe ({@code offsetX/Y/Z}, {@code rotationX/Y/Z},
     * {@code stretchX/Y/Z}, {@code rotShortestDistanceX/Y/Z}, and any unknown extra fields).
     */
    public static class KeyframeElementTransform {
        public boolean positionSet;
        public double offsetX;
        public double offsetY;
        public double offsetZ;

        public boolean rotationSet;
        public double rotationX;
        public double rotationY;
        public double rotationZ;

        public boolean stretchSet;
        public double stretchX = 1.0;
        public double stretchY = 1.0;
        public double stretchZ = 1.0;

        public boolean rotShortestDistanceX;
        public boolean rotShortestDistanceY;
        public boolean rotShortestDistanceZ;

        public final Map<String, JsonElement> extraFields = new LinkedHashMap<>();

        public KeyframeElementTransform() {
        }

        public static KeyframeElementTransform ofOffset(double x, double y, double z) {
            KeyframeElementTransform t = new KeyframeElementTransform();
            t.setPosition(x, y, z);
            return t;
        }

        public static KeyframeElementTransform ofRotation(double rx, double ry, double rz) {
            KeyframeElementTransform t = new KeyframeElementTransform();
            t.setRotation(rx, ry, rz);
            return t;
        }

        public static KeyframeElementTransform ofStretch(double sx, double sy, double sz) {
            KeyframeElementTransform t = new KeyframeElementTransform();
            t.setStretch(sx, sy, sz);
            return t;
        }

        public KeyframeElementTransform setPosition(double x, double y, double z) {
            this.positionSet = true;
            this.offsetX = x;
            this.offsetY = y;
            this.offsetZ = z;
            return this;
        }

        public KeyframeElementTransform setRotation(double rx, double ry, double rz) {
            this.rotationSet = true;
            this.rotationX = rx;
            this.rotationY = ry;
            this.rotationZ = rz;
            return this;
        }

        public KeyframeElementTransform setStretch(double sx, double sy, double sz) {
            this.stretchSet = true;
            this.stretchX = sx;
            this.stretchY = sy;
            this.stretchZ = sz;
            return this;
        }

        public KeyframeElementTransform copy() {
            KeyframeElementTransform c = new KeyframeElementTransform();
            c.positionSet = this.positionSet;
            c.offsetX = this.offsetX;
            c.offsetY = this.offsetY;
            c.offsetZ = this.offsetZ;
            c.rotationSet = this.rotationSet;
            c.rotationX = this.rotationX;
            c.rotationY = this.rotationY;
            c.rotationZ = this.rotationZ;
            c.stretchSet = this.stretchSet;
            c.stretchX = this.stretchX;
            c.stretchY = this.stretchY;
            c.stretchZ = this.stretchZ;
            c.rotShortestDistanceX = this.rotShortestDistanceX;
            c.rotShortestDistanceY = this.rotShortestDistanceY;
            c.rotShortestDistanceZ = this.rotShortestDistanceZ;
            for (Map.Entry<String, JsonElement> e : this.extraFields.entrySet()) {
                c.extraFields.put(e.getKey(), e.getValue().deepCopy());
            }
            return c;
        }

        public boolean isEmpty() {
            return !positionSet
                    && !rotationSet
                    && !stretchSet
                    && !rotShortestDistanceX
                    && !rotShortestDistanceY
                    && !rotShortestDistanceZ
                    && extraFields.isEmpty();
        }

        public JsonObject toJsonObject() {
            JsonObject obj = new JsonObject();
            if (positionSet) {
                obj.addProperty("offsetX", round4(offsetX));
                obj.addProperty("offsetY", round4(offsetY));
                obj.addProperty("offsetZ", round4(offsetZ));
            }
            if (rotationSet) {
                obj.addProperty("rotationX", round4(rotationX));
                obj.addProperty("rotationY", round4(rotationY));
                obj.addProperty("rotationZ", round4(rotationZ));
            }
            if (stretchSet) {
                obj.addProperty("stretchX", round4(stretchX));
                obj.addProperty("stretchY", round4(stretchY));
                obj.addProperty("stretchZ", round4(stretchZ));
            }
            if (rotShortestDistanceX) {
                obj.addProperty("rotShortestDistanceX", true);
            }
            if (rotShortestDistanceY) {
                obj.addProperty("rotShortestDistanceY", true);
            }
            if (rotShortestDistanceZ) {
                obj.addProperty("rotShortestDistanceZ", true);
            }
            for (Map.Entry<String, JsonElement> entry : extraFields.entrySet()) {
                if (!KNOWN_TRANSFORM_KEYS.contains(entry.getKey())) {
                    obj.add(entry.getKey(), entry.getValue().deepCopy());
                }
            }
            return obj;
        }

        public static KeyframeElementTransform fromJsonObject(JsonObject obj) {
            KeyframeElementTransform t = new KeyframeElementTransform();
            if (obj == null) {
                return t;
            }
            if (obj.has("offsetX") || obj.has("offsetY") || obj.has("offsetZ")) {
                t.positionSet = true;
                t.offsetX = VsJson.getDouble(obj, "offsetX", 0.0);
                t.offsetY = VsJson.getDouble(obj, "offsetY", 0.0);
                t.offsetZ = VsJson.getDouble(obj, "offsetZ", 0.0);
            }
            if (obj.has("rotationX") || obj.has("rotationY") || obj.has("rotationZ")) {
                t.rotationSet = true;
                t.rotationX = VsJson.getDouble(obj, "rotationX", 0.0);
                t.rotationY = VsJson.getDouble(obj, "rotationY", 0.0);
                t.rotationZ = VsJson.getDouble(obj, "rotationZ", 0.0);
            }
            if (obj.has("stretchX") || obj.has("stretchY") || obj.has("stretchZ")) {
                t.stretchSet = true;
                t.stretchX = VsJson.getDouble(obj, "stretchX", 1.0);
                t.stretchY = VsJson.getDouble(obj, "stretchY", 1.0);
                t.stretchZ = VsJson.getDouble(obj, "stretchZ", 1.0);
            }
            t.rotShortestDistanceX = VsJson.getBoolean(obj, "rotShortestDistanceX", false);
            t.rotShortestDistanceY = VsJson.getBoolean(obj, "rotShortestDistanceY", false);
            t.rotShortestDistanceZ = VsJson.getBoolean(obj, "rotShortestDistanceZ", false);

            for (Map.Entry<String, JsonElement> entry : obj.entrySet()) {
                if (!KNOWN_TRANSFORM_KEYS.contains(entry.getKey())) {
                    t.extraFields.put(entry.getKey(), entry.getValue().deepCopy());
                }
            }
            return t;
        }
    }

    private final JsonObject root;
    private Path sourcePath;
    private final List<AnimationDef> animations = new ArrayList<>();
    private boolean hadEmptyAnimationsArray;

    private ShapeAnimationDocument(JsonObject root, Path sourcePath) {
        this.root = root != null ? root : new JsonObject();
        this.sourcePath = sourcePath;
        parseAnimationsFromRoot();
    }

    /**
     * Loads a Vintage Story {@code shape.json} from disk losslessly.
     */
    public static ShapeAnimationDocument load(Path path) throws IOException {
        JsonObject obj = VsJson.readObject(path);
        return new ShapeAnimationDocument(obj, path);
    }

    /**
     * Parses a Vintage Story {@code shape.json} string losslessly (supports lenient comments/trailing commas).
     */
    public static ShapeAnimationDocument fromJson(String json) {
        JsonObject obj = VsJson.parseObject(json);
        return new ShapeAnimationDocument(obj, null);
    }

    /**
     * Wraps an existing {@link JsonObject} representing a Vintage Story shape (deep-copied for isolation).
     */
    public static ShapeAnimationDocument fromJsonObject(JsonObject root) {
        return new ShapeAnimationDocument(root != null ? root.deepCopy() : new JsonObject(), null);
    }

    /**
     * Creates a minimal valid Vintage Story shape containing a single {@code Root} element.
     */
    public static ShapeAnimationDocument createEmpty() {
        JsonObject root = new JsonObject();
        JsonObject editor = new JsonObject();
        editor.addProperty("allAngles", false);
        editor.addProperty("entityTextureMode", false);
        root.add("editor", editor);
        root.addProperty("textureWidth", 16);
        root.addProperty("textureHeight", 16);
        root.add("textureSizes", new JsonObject());

        JsonObject textures = new JsonObject();
        textures.addProperty("all", "block/wood/planks/oak1");
        root.add("textures", textures);

        JsonArray elements = new JsonArray();
        JsonObject cube = new JsonObject();
        cube.addProperty("name", "Root");
        cube.add("from", doubleArray(4.0, 0.0, 4.0));
        cube.add("to", doubleArray(12.0, 8.0, 12.0));
        cube.add("rotationOrigin", doubleArray(8.0, 0.0, 8.0));

        JsonObject faces = new JsonObject();
        String[] faceNames = {"north", "east", "south", "west", "up", "down"};
        for (String faceName : faceNames) {
            JsonObject face = new JsonObject();
            face.addProperty("texture", "#all");
            face.add("uv", doubleArray(0.0, 0.0, 8.0, 8.0));
            faces.add(faceName, face);
        }
        cube.add("faces", faces);
        elements.add(cube);
        root.add("elements", elements);

        return new ShapeAnimationDocument(root, null);
    }

    private void parseAnimationsFromRoot() {
        animations.clear();
        hadEmptyAnimationsArray = false;
        JsonArray arr = VsJson.getArray(root, "animations");
        if (arr == null) {
            return;
        }
        if (arr.isEmpty()) {
            hadEmptyAnimationsArray = true;
            return;
        }
        for (JsonElement el : arr) {
            if (el != null && el.isJsonObject()) {
                animations.add(AnimationDef.fromJsonObject(el.getAsJsonObject()));
            }
        }
    }

    /**
     * Synchronizes {@code animations} back into {@code root} without touching any other root fields,
     * and writes pretty JSON to {@code path}.
     */
    public void save(Path path) throws IOException {
        JsonObject out = toJsonObject();
        VsJson.write(path, out);
        this.sourcePath = path;
    }

    /**
     * Synchronizes {@code animations} into the underlying {@code root} object and returns it.
     * Keyframes inside each animation are sorted ascending by {@code frame}.
     */
    public JsonObject toJsonObject() {
        if (animations.isEmpty()) {
            if (hadEmptyAnimationsArray) {
                root.add("animations", new JsonArray());
            } else {
                root.remove("animations");
            }
        } else {
            hadEmptyAnimationsArray = false;
            JsonArray animArray = new JsonArray();
            for (AnimationDef anim : animations) {
                animArray.add(anim.toJsonObject());
            }
            root.add("animations", animArray);
        }
        return root;
    }

    public String toJsonString() {
        return VsJson.formatPretty(toJsonObject());
    }

    public JsonObject getRoot() {
        return root;
    }

    public Path getSourcePath() {
        return sourcePath;
    }

    public void setSourcePath(Path path) {
        this.sourcePath = path;
    }

    // ===== Element Tree Inspection =====

    /**
     * Recursively collects unique element names from {@code elements} and nested {@code children}
     * in depth-first tree order.
     */
    public List<String> getElementNames() {
        Set<String> ordered = new LinkedHashSet<>();
        collectElementNames(VsJson.getArray(root, "elements"), ordered);
        return new ArrayList<>(ordered);
    }

    public boolean hasElement(String name) {
        if (name == null || name.isBlank()) {
            return false;
        }
        return getElementNames().contains(name);
    }

    public int getElementCount() {
        return countElements(VsJson.getArray(root, "elements"));
    }

    private static void collectElementNames(JsonArray elements, Set<String> out) {
        if (elements == null) {
            return;
        }
        for (JsonElement el : elements) {
            if (el == null || !el.isJsonObject()) {
                continue;
            }
            JsonObject obj = el.getAsJsonObject();
            String name = VsJson.getString(obj, "name", null);
            if (name != null && !name.isBlank()) {
                out.add(name);
            }
            collectElementNames(VsJson.getArray(obj, "children"), out);
        }
    }

    private static int countElements(JsonArray elements) {
        if (elements == null) {
            return 0;
        }
        int count = 0;
        for (JsonElement el : elements) {
            if (el == null || !el.isJsonObject()) {
                continue;
            }
            count++;
            count += countElements(VsJson.getArray(el.getAsJsonObject(), "children"));
        }
        return count;
    }

    // ===== Animation & Keyframe CRUD =====

    public List<AnimationDef> getAnimations() {
        return animations;
    }

    public AnimationDef addAnimation(String name, String code, int quantityFrames,
                                     String onActivityStopped, String onAnimationEnd) {
        AnimationDef anim = new AnimationDef(name, code, quantityFrames, onActivityStopped, onAnimationEnd);
        animations.add(anim);
        return anim;
    }

    public boolean removeAnimation(int index) {
        if (index < 0 || index >= animations.size()) {
            return false;
        }
        animations.remove(index);
        return true;
    }

    public boolean removeAnimationByCode(String code) {
        if (code == null) {
            return false;
        }
        String target = code.trim().toLowerCase(Locale.ROOT);
        for (int i = 0; i < animations.size(); i++) {
            String cur = animations.get(i).code;
            if (cur != null && cur.trim().toLowerCase(Locale.ROOT).equals(target)) {
                animations.remove(i);
                return true;
            }
        }
        return false;
    }

    public KeyframeDef addOrGetKeyframe(AnimationDef anim, int frame) {
        if (anim == null) {
            throw new IllegalArgumentException("AnimationDef must not be null");
        }
        int clamped = Math.max(0, frame);
        KeyframeDef existing = anim.findKeyframe(clamped);
        if (existing != null) {
            return existing;
        }
        KeyframeDef created = new KeyframeDef(clamped);
        anim.keyframes.add(created);
        anim.sortKeyframes();
        return created;
    }

    public boolean removeKeyframe(AnimationDef anim, int frame) {
        if (anim == null) {
            return false;
        }
        return anim.keyframes.removeIf(kf -> kf.frame == frame);
    }

    public void setKeyframeElementTransform(KeyframeDef keyframe, String elementName,
                                            KeyframeElementTransform transform) {
        if (keyframe == null || elementName == null || elementName.isBlank()) {
            return;
        }
        if (transform == null || transform.isEmpty()) {
            keyframe.elements.remove(elementName);
        } else {
            keyframe.elements.put(elementName, transform);
        }
    }

    public void removeKeyframeElementTransform(KeyframeDef keyframe, String elementName) {
        if (keyframe == null || elementName == null) {
            return;
        }
        keyframe.elements.remove(elementName);
    }

    // ===== Animation Presets =====

    /**
     * Adds a gentle breathing / swaying idle animation bound to {@code targetElement}
     * (or the first element in the shape if null/blank).
     */
    public AnimationDef addPresetIdle(String targetElement) {
        String elem = resolveTargetElement(targetElement);
        AnimationDef anim = addAnimation(
                uniqueAnimationName("Idle"),
                uniqueAnimationCode("idle"),
                40,
                "EaseOut",
                "Repeat"
        );
        KeyframeDef f0 = addOrGetKeyframe(anim, 0);
        setKeyframeElementTransform(f0, elem,
                new KeyframeElementTransform().setPosition(0.0, 0.0, 0.0).setRotation(0.0, 0.0, 0.0));

        KeyframeDef f20 = addOrGetKeyframe(anim, 20);
        setKeyframeElementTransform(f20, elem,
                new KeyframeElementTransform().setPosition(0.0, 0.35, 0.0).setRotation(2.0, 0.0, 0.0));

        KeyframeDef f39 = addOrGetKeyframe(anim, 39);
        setKeyframeElementTransform(f39, elem,
                new KeyframeElementTransform().setPosition(0.0, 0.0, 0.0).setRotation(0.0, 0.0, 0.0));
        return anim;
    }

    /**
     * Adds a tool/weapon swing animation bound to {@code targetElement}.
     */
    public AnimationDef addPresetSwing(String targetElement) {
        String elem = resolveTargetElement(targetElement);
        AnimationDef anim = addAnimation(
                uniqueAnimationName("Swing"),
                uniqueAnimationCode("swing"),
                20,
                "Rewind",
                "Stop"
        );
        KeyframeDef f0 = addOrGetKeyframe(anim, 0);
        setKeyframeElementTransform(f0, elem,
                new KeyframeElementTransform().setRotation(0.0, 0.0, 0.0));

        KeyframeDef f5 = addOrGetKeyframe(anim, 5);
        setKeyframeElementTransform(f5, elem,
                new KeyframeElementTransform().setRotation(-35.0, 10.0, 0.0));

        KeyframeDef f12 = addOrGetKeyframe(anim, 12);
        setKeyframeElementTransform(f12, elem,
                new KeyframeElementTransform().setRotation(65.0, -15.0, 0.0));

        KeyframeDef f19 = addOrGetKeyframe(anim, 19);
        setKeyframeElementTransform(f19, elem,
                new KeyframeElementTransform().setRotation(0.0, 0.0, 0.0));
        return anim;
    }

    /**
     * Adds a continuous 360-degree Y-axis spin animation (0 -> 180 -> 360).
     */
    public AnimationDef addPresetSpin(String targetElement) {
        String elem = resolveTargetElement(targetElement);
        AnimationDef anim = addAnimation(
                uniqueAnimationName("Spin"),
                uniqueAnimationCode("spin"),
                36,
                "Stop",
                "Repeat"
        );
        KeyframeDef f0 = addOrGetKeyframe(anim, 0);
        setKeyframeElementTransform(f0, elem,
                new KeyframeElementTransform().setRotation(0.0, 0.0, 0.0));

        KeyframeDef f18 = addOrGetKeyframe(anim, 18);
        setKeyframeElementTransform(f18, elem,
                new KeyframeElementTransform().setRotation(0.0, 180.0, 0.0));

        KeyframeDef f35 = addOrGetKeyframe(anim, 35);
        setKeyframeElementTransform(f35, elem,
                new KeyframeElementTransform().setRotation(0.0, 360.0, 0.0));
        return anim;
    }

    /**
     * Adds a door-open animation rotating 90 degrees around Y and holding open until stopped.
     */
    public AnimationDef addPresetDoorOpen(String targetElement) {
        String elem = resolveTargetElement(targetElement);
        AnimationDef anim = addAnimation(
                uniqueAnimationName("Door Open"),
                uniqueAnimationCode("dooropen"),
                15,
                "Rewind",
                "Hold"
        );
        KeyframeDef f0 = addOrGetKeyframe(anim, 0);
        setKeyframeElementTransform(f0, elem,
                new KeyframeElementTransform().setRotation(0.0, 0.0, 0.0));

        KeyframeDef f14 = addOrGetKeyframe(anim, 14);
        setKeyframeElementTransform(f14, elem,
                new KeyframeElementTransform().setRotation(0.0, 90.0, 0.0));
        return anim;
    }

    // ===== Validation =====

    /**
     * Finds all element names referenced by keyframes across all animations that do not exist
     * in this shape's {@code elements} tree.
     */
    public List<String> findMissingAnimatedElements() {
        Set<String> existing = new LinkedHashSet<>(getElementNames());
        Set<String> missing = new LinkedHashSet<>();
        for (AnimationDef anim : animations) {
            for (KeyframeDef kf : anim.keyframes) {
                for (String elemName : kf.elements.keySet()) {
                    if (elemName != null && !elemName.isBlank() && !existing.contains(elemName)) {
                        missing.add(elemName);
                    }
                }
            }
        }
        return Collections.unmodifiableList(new ArrayList<>(missing));
    }

    // ===== Helpers =====

    private String resolveTargetElement(String targetElement) {
        if (targetElement != null && !targetElement.isBlank()) {
            return targetElement.trim();
        }
        List<String> names = getElementNames();
        return names.isEmpty() ? "Root" : names.get(0);
    }

    private String uniqueAnimationName(String base) {
        Set<String> used = new LinkedHashSet<>();
        for (AnimationDef a : animations) {
            if (a.name != null) {
                used.add(a.name);
            }
        }
        if (!used.contains(base)) {
            return base;
        }
        for (int i = 2; i < 1000; i++) {
            String candidate = base + " " + i;
            if (!used.contains(candidate)) {
                return candidate;
            }
        }
        return base + "_" + System.currentTimeMillis();
    }

    private String uniqueAnimationCode(String base) {
        String lower = base.toLowerCase(Locale.ROOT);
        Set<String> used = new LinkedHashSet<>();
        for (AnimationDef a : animations) {
            if (a.code != null) {
                used.add(a.code.toLowerCase(Locale.ROOT));
            }
        }
        if (!used.contains(lower)) {
            return lower;
        }
        for (int i = 2; i < 1000; i++) {
            String candidate = lower + i;
            if (!used.contains(candidate)) {
                return candidate;
            }
        }
        return lower + "_" + System.currentTimeMillis();
    }

    private static String normalizeMode(String value, String[] allowed, String fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        String trimmed = value.trim();
        for (String a : allowed) {
            if (a.equalsIgnoreCase(trimmed)) {
                return a;
            }
        }
        return trimmed;
    }

    private static double round4(double v) {
        if (!Double.isFinite(v)) {
            return 0.0;
        }
        double rounded = Math.round(v * 10000.0) / 10000.0;
        return rounded == -0.0 ? 0.0 : rounded;
    }

    private static JsonArray doubleArray(double... values) {
        JsonArray arr = new JsonArray();
        for (double v : values) {
            arr.add(round4(v));
        }
        return arr;
    }
}
