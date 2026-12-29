package at.vintagestory.modelcreator.modstudio.world;

import at.vintagestory.modelcreator.modstudio.json.VsJson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * Lossless Vintage Story 1.22 worldgen document supporting both:
 * 1) Ore/rock deposits (assets/<modid>/worldgen/deposits/*.json — JSON array of deposit definitions), and
 * 2) Block patches (assets/<modid>/worldgen/blockpatches/*.json — JSON object or array of blockpatch definitions).
 */
public class WorldgenDocument {

    public enum Kind {
        DEPOSIT,
        BLOCKPATCH
    }

    private final Kind kind;
    private JsonElement rootElement;
    private int selectedIndex = 0;
    private Path filePath;

    public WorldgenDocument(Kind kind) {
        this.kind = kind != null ? kind : Kind.DEPOSIT;
        JsonArray arr = new JsonArray();
        arr.add(new JsonObject());
        this.rootElement = arr;
    }

    private WorldgenDocument(Kind kind, JsonElement rootElement, Path filePath) {
        this.kind = kind;
        this.filePath = filePath;
        setRootElementInternal(rootElement);
    }

    public static WorldgenDocument loadDeposit(Path path) throws IOException {
        JsonElement el = VsJson.read(path);
        if (el == null || el.isJsonNull()) {
            JsonArray arr = new JsonArray();
            arr.add(new JsonObject());
            el = arr;
        } else if (el.isJsonObject()) {
            JsonArray arr = new JsonArray();
            arr.add(el.getAsJsonObject());
            el = arr;
        } else if (!el.isJsonArray()) {
            throw new IOException("Expected JSON array or object in deposit file " + path);
        }
        return new WorldgenDocument(Kind.DEPOSIT, el, path);
    }

    public static WorldgenDocument loadBlockPatch(Path path) throws IOException {
        JsonElement el = VsJson.read(path);
        if (el == null || el.isJsonNull()) {
            JsonArray arr = new JsonArray();
            arr.add(new JsonObject());
            el = arr;
        } else if (el.isJsonObject()) {
            JsonArray arr = new JsonArray();
            arr.add(el.getAsJsonObject());
            el = arr;
        } else if (!el.isJsonArray()) {
            throw new IOException("Expected JSON array or object in blockpatch file " + path);
        }
        return new WorldgenDocument(Kind.BLOCKPATCH, el, path);
    }

    public void save(Path target) throws IOException {
        VsJson.write(target, rootElement);
        this.filePath = target;
    }

    public Kind getKind() {
        return kind;
    }

    public Path getFilePath() {
        return filePath;
    }

    public void setFilePath(Path filePath) {
        this.filePath = filePath;
    }

    public JsonElement getRootElement() {
        return rootElement;
    }

    public String toPrettyJson() {
        return VsJson.formatPretty(rootElement);
    }

    public void replaceFromJson(String jsonText) {
        JsonElement el = VsJson.parse(jsonText);
        if (el == null || el.isJsonNull()) {
            throw new IllegalArgumentException("JSON cannot be empty");
        }
        if (el.isJsonObject()) {
            JsonArray arr = new JsonArray();
            arr.add(el.getAsJsonObject());
            setRootElementInternal(arr);
        } else if (el.isJsonArray()) {
            setRootElementInternal(el.getAsJsonArray());
        } else {
            throw new IllegalArgumentException(
                    (kind == Kind.DEPOSIT ? "Deposit" : "BlockPatch") + " JSON must be an array or object");
        }
    }

    private void setRootElementInternal(JsonElement el) {
        if (el == null || el.isJsonNull()) {
            JsonArray arr = new JsonArray();
            arr.add(new JsonObject());
            this.rootElement = arr;
        } else if (el.isJsonArray()) {
            JsonArray arr = el.getAsJsonArray();
            if (arr.isEmpty()) {
                arr.add(new JsonObject());
            }
            this.rootElement = arr;
        } else if (el.isJsonObject()) {
            JsonArray arr = new JsonArray();
            arr.add(el.getAsJsonObject());
            this.rootElement = arr;
        } else {
            throw new IllegalArgumentException("Unsupported JSON root element");
        }
        selectedIndex = Math.max(0, Math.min(selectedIndex, getEntryCount() - 1));
    }

    // ===== Entry Selection (for arrays of deposits / blockpatches) =====

    public int getEntryCount() {
        if (rootElement.isJsonArray()) {
            int count = 0;
            for (JsonElement el : rootElement.getAsJsonArray()) {
                if (el.isJsonObject()) {
                    count++;
                }
            }
            return Math.max(1, count);
        }
        return 1;
    }

    public int getSelectedIndex() {
        return selectedIndex;
    }

    public void setSelectedIndex(int index) {
        int max = Math.max(0, getEntryCount() - 1);
        this.selectedIndex = Math.max(0, Math.min(index, max));
    }

    public JsonObject getActiveObject() {
        if (rootElement.isJsonObject()) {
            return rootElement.getAsJsonObject();
        }
        JsonArray arr = rootElement.getAsJsonArray();
        int objectIdx = 0;
        for (int i = 0; i < arr.size(); i++) {
            JsonElement el = arr.get(i);
            if (el.isJsonObject()) {
                if (objectIdx == selectedIndex) {
                    return el.getAsJsonObject();
                }
                objectIdx++;
            }
        }
        JsonObject created = new JsonObject();
        arr.add(created);
        selectedIndex = Math.max(0, objectIdx);
        return created;
    }

    public String getEntryLabel(int index) {
        JsonObject obj = getObjectAt(index);
        if (obj == null) {
            return "#" + (index + 1);
        }
        if (kind == Kind.DEPOSIT) {
            String code = VsJson.getString(obj, "code", "");
            return code.isBlank() ? "#" + (index + 1) : "#" + (index + 1) + " — " + code;
        }
        String comment = VsJson.getString(obj, "comment", "");
        if (!comment.isBlank()) {
            return "#" + (index + 1) + " — " + comment;
        }
        List<String> codes = VsJson.getStringList(obj, "blockCodes");
        if (!codes.isEmpty()) {
            return "#" + (index + 1) + " — " + codes.get(0);
        }
        return "#" + (index + 1);
    }

    private JsonObject getObjectAt(int index) {
        if (rootElement.isJsonObject()) {
            return index == 0 ? rootElement.getAsJsonObject() : null;
        }
        JsonArray arr = rootElement.getAsJsonArray();
        int objectIdx = 0;
        for (JsonElement el : arr) {
            if (el.isJsonObject()) {
                if (objectIdx == index) {
                    return el.getAsJsonObject();
                }
                objectIdx++;
            }
        }
        return null;
    }

    public int addEntry() {
        JsonObject next = new JsonObject();
        if (kind == Kind.DEPOSIT) {
            next.addProperty("code", "customdeposit");
            next.addProperty("triesPerChunk", 5.0);
            next.addProperty("withOreMap", true);
            next.addProperty("generator", "disc-followsealevel");
        } else {
            next.addProperty("comment", "Custom block patch");
            next.addProperty("placement", "OnSurface");
            next.addProperty("chance", 0.05);
        }
        if (rootElement.isJsonObject()) {
            JsonArray arr = new JsonArray();
            arr.add(rootElement.getAsJsonObject());
            arr.add(next);
            rootElement = arr;
            selectedIndex = 1;
        } else {
            JsonArray arr = rootElement.getAsJsonArray();
            arr.add(next);
            selectedIndex = getEntryCount() - 1;
        }
        return selectedIndex;
    }

    public boolean removeSelectedEntry() {
        if (!rootElement.isJsonArray() || getEntryCount() <= 1) {
            return false;
        }
        JsonArray arr = rootElement.getAsJsonArray();
        int objectIdx = 0;
        for (int i = 0; i < arr.size(); i++) {
            if (arr.get(i).isJsonObject()) {
                if (objectIdx == selectedIndex) {
                    arr.remove(i);
                    selectedIndex = Math.max(0, Math.min(selectedIndex, getEntryCount() - 1));
                    return true;
                }
                objectIdx++;
            }
        }
        return false;
    }

    // ===== Deposit Accessors =====

    public String getCode() {
        return VsJson.getString(getActiveObject(), "code", "");
    }

    public void setCode(String code) {
        VsJson.setOrRemoveString(getActiveObject(), "code", code);
    }

    public double getTriesPerChunk() {
        return VsJson.getDouble(getActiveObject(), "triesPerChunk", 5.0);
    }

    public void setTriesPerChunk(double triesPerChunk) {
        getActiveObject().addProperty("triesPerChunk", VsJson.round3(Math.max(0.0, triesPerChunk)));
    }

    public boolean isWithOreMap() {
        return VsJson.getBoolean(getActiveObject(), "withOreMap", true);
    }

    public void setWithOreMap(boolean withOreMap) {
        getActiveObject().addProperty("withOreMap", withOreMap);
    }

    public String getHandbookPageCode() {
        return VsJson.getString(getActiveObject(), "handbookPageCode", "");
    }

    public void setHandbookPageCode(String handbookPageCode) {
        VsJson.setOrRemoveString(getActiveObject(), "handbookPageCode", handbookPageCode);
    }

    public String getGenerator() {
        return VsJson.getString(getActiveObject(), "generator", "disc-followsealevel");
    }

    public void setGenerator(String generator) {
        if (generator == null || generator.isBlank()) {
            getActiveObject().addProperty("generator", "disc-followsealevel");
        } else {
            getActiveObject().addProperty("generator", generator.trim());
        }
    }

    public String getInblockCode() {
        JsonObject attrs = VsJson.getObject(getActiveObject(), "attributes");
        JsonObject inblock = VsJson.getObject(attrs, "inblock");
        return VsJson.getString(inblock, "code", "");
    }

    public void setInblockCode(String code) {
        JsonObject attrs = VsJson.getOrCreateObject(getActiveObject(), "attributes");
        JsonObject inblock = VsJson.getOrCreateObject(attrs, "inblock");
        VsJson.setOrRemoveString(inblock, "code", code);
        VsJson.removeIfEmpty(attrs, "inblock");
    }

    public String getInblockName() {
        JsonObject attrs = VsJson.getObject(getActiveObject(), "attributes");
        JsonObject inblock = VsJson.getObject(attrs, "inblock");
        return VsJson.getString(inblock, "name", "rock");
    }

    public void setInblockName(String name) {
        JsonObject attrs = VsJson.getOrCreateObject(getActiveObject(), "attributes");
        JsonObject inblock = VsJson.getOrCreateObject(attrs, "inblock");
        VsJson.setOrRemoveString(inblock, "name", name);
        VsJson.removeIfEmpty(attrs, "inblock");
    }

    public String getPlaceblockCode() {
        JsonObject attrs = VsJson.getObject(getActiveObject(), "attributes");
        JsonObject placeblock = VsJson.getObject(attrs, "placeblock");
        return VsJson.getString(placeblock, "code", "");
    }

    public void setPlaceblockCode(String code) {
        JsonObject attrs = VsJson.getOrCreateObject(getActiveObject(), "attributes");
        if (code == null || code.isBlank()) {
            JsonObject placeblock = VsJson.getObject(attrs, "placeblock");
            if (placeblock != null) {
                placeblock.remove("code");
                VsJson.removeIfEmpty(attrs, "placeblock");
            }
        } else {
            JsonObject placeblock = VsJson.getOrCreateObject(attrs, "placeblock");
            placeblock.addProperty("code", code.trim());
        }
    }

    public String getSurfaceBlockCode() {
        JsonObject attrs = VsJson.getObject(getActiveObject(), "attributes");
        JsonObject surfaceBlock = VsJson.getObject(attrs, "surfaceBlock");
        return VsJson.getString(surfaceBlock, "code", "");
    }

    public void setSurfaceBlockCode(String code) {
        JsonObject attrs = VsJson.getOrCreateObject(getActiveObject(), "attributes");
        if (code == null || code.isBlank()) {
            attrs.remove("surfaceBlock");
        } else {
            JsonObject surfaceBlock = VsJson.getOrCreateObject(attrs, "surfaceBlock");
            surfaceBlock.addProperty("code", code.trim());
        }
    }

    public double getSurfaceBlockChance() {
        JsonObject attrs = VsJson.getObject(getActiveObject(), "attributes");
        return VsJson.getDouble(attrs, "surfaceBlockChance", 0.0);
    }

    public void setSurfaceBlockChance(double chance) {
        JsonObject attrs = VsJson.getOrCreateObject(getActiveObject(), "attributes");
        double clamped = VsJson.round3(Math.max(0.0, Math.min(1.0, chance)));
        if (clamped <= 0.0 && getSurfaceBlockCode().isBlank()) {
            attrs.remove("surfaceBlockChance");
        } else {
            attrs.addProperty("surfaceBlockChance", clamped);
        }
    }

    public String getRadiusDist() {
        return getNatFloatDist("radius", "gaussian");
    }

    public double getRadiusAvg() {
        return getNatFloatAvg("radius", 6.0);
    }

    public double getRadiusVar() {
        return getNatFloatVar("radius", 2.0);
    }

    public void setRadius(String dist, double avg, double var) {
        setNatFloat("radius", dist, avg, var);
    }

    public String getYPosRelDist() {
        return getNatFloatDist("yPosRel", "uniform");
    }

    public double getYPosRelAvg() {
        return getNatFloatAvg("yPosRel", 0.5);
    }

    public double getYPosRelVar() {
        return getNatFloatVar("yPosRel", 0.2);
    }

    public void setYPosRel(String dist, double avg, double var) {
        setNatFloat("yPosRel", dist, avg, var);
    }

    public String getThicknessDist() {
        return getNatFloatDist("thickness", "uniform");
    }

    public double getThicknessAvg() {
        return getNatFloatAvg("thickness", 1.0);
    }

    public double getThicknessVar() {
        return getNatFloatVar("thickness", 0.0);
    }

    public void setThickness(String dist, double avg, double var) {
        setNatFloat("thickness", dist, avg, var);
    }

    private String getNatFloatDist(String attrKey, String fallback) {
        JsonObject attrs = VsJson.getObject(getActiveObject(), "attributes");
        JsonObject nf = VsJson.getObject(attrs, attrKey);
        return VsJson.getString(nf, "dist", fallback);
    }

    private double getNatFloatAvg(String attrKey, double fallback) {
        JsonObject attrs = VsJson.getObject(getActiveObject(), "attributes");
        JsonObject nf = VsJson.getObject(attrs, attrKey);
        return VsJson.getDouble(nf, "avg", fallback);
    }

    private double getNatFloatVar(String attrKey, double fallback) {
        JsonObject attrs = VsJson.getObject(getActiveObject(), "attributes");
        JsonObject nf = VsJson.getObject(attrs, attrKey);
        return VsJson.getDouble(nf, "var", fallback);
    }

    private void setNatFloat(String attrKey, String dist, double avg, double var) {
        JsonObject attrs = VsJson.getOrCreateObject(getActiveObject(), "attributes");
        JsonObject nf = VsJson.getOrCreateObject(attrs, attrKey);
        nf.addProperty("dist", (dist == null || dist.isBlank()) ? "uniform" : dist.trim());
        nf.addProperty("avg", VsJson.round3(avg));
        nf.addProperty("var", VsJson.round3(Math.max(0.0, var)));
    }

    // ===== BlockPatch Accessors =====

    public String getComment() {
        return VsJson.getString(getActiveObject(), "comment", "");
    }

    public void setComment(String comment) {
        VsJson.setOrRemoveString(getActiveObject(), "comment", comment);
    }

    public List<String> getBlockCodes() {
        return VsJson.getStringList(getActiveObject(), "blockCodes");
    }

    public void setBlockCodes(List<String> blockCodes) {
        VsJson.setStringList(getActiveObject(), "blockCodes", blockCodes);
    }

    public double getMinTemp() {
        return VsJson.getDouble(getActiveObject(), "minTemp", -10.0);
    }

    public void setMinTemp(double minTemp) {
        getActiveObject().addProperty("minTemp", VsJson.round3(minTemp));
    }

    public double getMaxTemp() {
        return VsJson.getDouble(getActiveObject(), "maxTemp", 30.0);
    }

    public void setMaxTemp(double maxTemp) {
        getActiveObject().addProperty("maxTemp", VsJson.round3(maxTemp));
    }

    public double getMinRain() {
        return VsJson.getDouble(getActiveObject(), "minRain", 0.0);
    }

    public void setMinRain(double minRain) {
        getActiveObject().addProperty("minRain", VsJson.round3(Math.max(0.0, Math.min(1.0, minRain))));
    }

    public double getMaxRain() {
        return VsJson.getDouble(getActiveObject(), "maxRain", 1.0);
    }

    public void setMaxRain(double maxRain) {
        getActiveObject().addProperty("maxRain", VsJson.round3(Math.max(0.0, Math.min(1.0, maxRain))));
    }

    public double getMinForest() {
        return VsJson.getDouble(getActiveObject(), "minForest", 0.0);
    }

    public void setMinForest(double minForest) {
        getActiveObject().addProperty("minForest", VsJson.round3(Math.max(0.0, Math.min(1.0, minForest))));
    }

    public double getMaxForest() {
        return VsJson.getDouble(getActiveObject(), "maxForest", 1.0);
    }

    public void setMaxForest(double maxForest) {
        getActiveObject().addProperty("maxForest", VsJson.round3(Math.max(0.0, Math.min(1.0, maxForest))));
    }

    public double getQuantityAvg() {
        JsonObject qty = VsJson.getObject(getActiveObject(), "quantity");
        return VsJson.getDouble(qty, "avg", 8.0);
    }

    public double getQuantityVar() {
        JsonObject qty = VsJson.getObject(getActiveObject(), "quantity");
        return VsJson.getDouble(qty, "var", 4.0);
    }

    public void setQuantity(double avg, double var) {
        JsonObject qty = VsJson.getOrCreateObject(getActiveObject(), "quantity");
        qty.addProperty("avg", VsJson.round3(Math.max(0.0, avg)));
        qty.addProperty("var", VsJson.round3(Math.max(0.0, var)));
    }

    public double getChance() {
        return VsJson.getDouble(getActiveObject(), "chance", 0.05);
    }

    public void setChance(double chance) {
        getActiveObject().addProperty("chance", VsJson.round3(Math.max(0.0, chance)));
    }

    public String getPlacement() {
        return VsJson.getString(getActiveObject(), "placement", "OnSurface");
    }

    public void setPlacement(String placement) {
        if (placement == null || placement.isBlank()) {
            getActiveObject().addProperty("placement", "OnSurface");
        } else {
            getActiveObject().addProperty("placement", placement.trim());
        }
    }

    // ===== Presets =====

    public static WorldgenDocument createCopperLikeDeposit() {
        WorldgenDocument doc = new WorldgenDocument(Kind.DEPOSIT);
        doc.setCode("surfacecopper");
        doc.setTriesPerChunk(14.0);
        doc.setWithOreMap(true);
        doc.setHandbookPageCode("item-nugget-nativecopper");
        doc.setGenerator("disc-followsealevel");
        doc.setInblockCode("game:rock-*");
        doc.setInblockName("rock");
        doc.setPlaceblockCode("game:ore-poor-nativecopper-{rock}");
        doc.setSurfaceBlockCode("game:looseores-nativecopper-{rock}-free");
        doc.setSurfaceBlockChance(0.33);
        doc.setRadius("gaussian", 6.0, 3.0);
        doc.setYPosRel("uniform", 0.9, 0.1);
        doc.setThickness("uniform", 1.0, 0.0);
        return doc;
    }

    public static WorldgenDocument createCoalLikeDeposit() {
        WorldgenDocument doc = new WorldgenDocument(Kind.DEPOSIT);
        doc.setCode("deepcoal");
        doc.setTriesPerChunk(5.0);
        doc.setWithOreMap(true);
        doc.setHandbookPageCode("item-ore-bituminouscoal");
        doc.setGenerator("disc-anywhere");
        doc.setInblockCode("game:rock-*");
        doc.setInblockName("rock");
        doc.setPlaceblockCode("game:ore-bituminouscoal-{rock}");
        doc.setSurfaceBlockCode("");
        doc.setSurfaceBlockChance(0.0);
        doc.setRadius("gaussian", 18.0, 6.0);
        doc.setYPosRel("uniform", 0.45, 0.25);
        doc.setThickness("uniform", 2.0, 1.0);
        return doc;
    }

    public static WorldgenDocument createFlowerPatch() {
        WorldgenDocument doc = new WorldgenDocument(Kind.BLOCKPATCH);
        doc.setComment("Wild flower patch");
        doc.setBlockCodes(List.of(
                "game:flower-cornflower-free",
                "game:flower-forgetmenot-free",
                "game:flower-horsetail-free"
        ));
        doc.setMinTemp(5.0);
        doc.setMaxTemp(28.0);
        doc.setMinRain(0.35);
        doc.setMaxRain(0.95);
        doc.setMinForest(0.0);
        doc.setMaxForest(0.5);
        doc.setQuantity(10.0, 5.0);
        doc.setChance(0.06);
        doc.setPlacement("OnSurface");
        return doc;
    }

    public static WorldgenDocument createBerryBushPatch() {
        WorldgenDocument doc = new WorldgenDocument(Kind.BLOCKPATCH);
        doc.setComment("Wild berry bush patch");
        doc.setBlockCodes(List.of(
                "game:fruitingbush-wild-blueberry-free",
                "game:fruitingbush-wild-cranberry-free"
        ));
        doc.setMinTemp(-5.0);
        doc.setMaxTemp(22.0);
        doc.setMinRain(0.4);
        doc.setMaxRain(1.0);
        doc.setMinForest(0.2);
        doc.setMaxForest(0.85);
        doc.setQuantity(5.0, 2.0);
        doc.setChance(0.04);
        doc.setPlacement("OnSurface");
        return doc;
    }
}
