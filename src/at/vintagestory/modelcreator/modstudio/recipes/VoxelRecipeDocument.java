package at.vintagestory.modelcreator.modstudio.recipes;

import at.vintagestory.modelcreator.modstudio.I18n;
import at.vintagestory.modelcreator.modstudio.json.VsJson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Lossless Vintage Story voxel recipe document supporting:
 * - Knapping (recipes/knapping/*.json, 10x10, 1 layer)
 * - Smithing on anvil (recipes/smithing/*.json, up to 16x16, up to 6 layers)
 * - Clayforming (recipes/clayforming/*.json, up to 16x16, up to 16 layers)
 */
public class VoxelRecipeDocument {

    public enum Kind {
        KNAPPING("knapping", 10, 10, 1, "Отколка камнем (Knapping · 10×10)", "Knapping (Stone · 10×10)", "game:stone-flint"),
        SMITHING("smithing", 16, 16, 6, "Ковка на наковальне (Smithing · 16×16)", "Smithing (Anvil · 16×16)", "game:ingot-copper"),
        CLAYFORMING("clayforming", 16, 16, 16, "Лепка из глины (Clayforming · 16×16)", "Clayforming (Clay · 16×16)", "game:clay-blue");

        public final String folderName;
        public final int maxCols;
        public final int maxRows;
        public final int maxLayers;
        private final String labelRu;
        private final String labelEn;
        public final String defaultIngredient;

        Kind(String folderName, int maxCols, int maxRows, int maxLayers, String labelRu, String labelEn, String defaultIngredient) {
            this.folderName = folderName;
            this.maxCols = maxCols;
            this.maxRows = maxRows;
            this.maxLayers = maxLayers;
            this.labelRu = labelRu;
            this.labelEn = labelEn;
            this.defaultIngredient = defaultIngredient;
        }

        @Override
        public String toString() {
            return I18n.pick(labelRu, labelEn);
        }
    }

    private JsonObject root;
    private Path filePath;

    public VoxelRecipeDocument(Kind kind) {
        this(new JsonObject(), null);
        setIngredient("item", kind.defaultIngredient, "", List.of());
        setOutput("item", "", 1);
        List<boolean[][]> emptyLayers = new ArrayList<>();
        boolean[][] layer0 = new boolean[kind.maxRows][kind.maxCols];
        emptyLayers.add(layer0);
        setLayers(emptyLayers, kind);
    }

    public VoxelRecipeDocument(JsonObject root, Path filePath) {
        this.root = root != null ? root : new JsonObject();
        this.filePath = filePath;
    }

    public static List<VoxelRecipeDocument> loadAll(Path path) throws IOException {
        JsonElement el = VsJson.read(path);
        List<VoxelRecipeDocument> list = new ArrayList<>();
        if (el != null && el.isJsonArray()) {
            for (JsonElement item : el.getAsJsonArray()) {
                if (item != null && item.isJsonObject()) {
                    list.add(new VoxelRecipeDocument(item.getAsJsonObject(), path));
                }
            }
        } else if (el != null && el.isJsonObject()) {
            list.add(new VoxelRecipeDocument(el.getAsJsonObject(), path));
        }
        if (list.isEmpty()) {
            list.add(new VoxelRecipeDocument(new JsonObject(), path));
        }
        return list;
    }

    public static void saveAll(Path target, List<VoxelRecipeDocument> docs) throws IOException {
        if (docs == null || docs.isEmpty()) return;
        if (docs.size() == 1) {
            docs.get(0).save(target);
            return;
        }
        JsonArray arr = new JsonArray();
        for (VoxelRecipeDocument d : docs) {
            arr.add(d.getRoot());
            d.filePath = target;
        }
        VsJson.write(target, arr);
    }

    public void save(Path target) throws IOException {
        VsJson.write(target, root);
        this.filePath = target;
    }

    public JsonObject getRoot() {
        return root;
    }

    public Path getFilePath() {
        return filePath;
    }

    public String getName() {
        return VsJson.getString(root, "name", "");
    }

    public void setName(String name) {
        VsJson.setOrRemoveString(root, "name", name);
    }

    public String getCode() {
        return VsJson.getString(root, "code", "");
    }

    public void setCode(String code) {
        VsJson.setOrRemoveString(root, "code", code);
    }

    public String getIngredientType() {
        return VsJson.getString(VsJson.getObject(root, "ingredient"), "type", "item");
    }

    public String getIngredientCode() {
        return VsJson.getString(VsJson.getObject(root, "ingredient"), "code", "");
    }

    public String getIngredientName() {
        return VsJson.getString(VsJson.getObject(root, "ingredient"), "name", "");
    }

    public List<String> getAllowedVariants() {
        return VsJson.getStringList(VsJson.getObject(root, "ingredient"), "allowedVariants");
    }

    public void setIngredient(String type, String code, String variantName, List<String> allowedVariants) {
        JsonObject ing = VsJson.getOrCreateObject(root, "ingredient");
        ing.addProperty("type", (type == null || type.isBlank()) ? "item" : type.trim());
        ing.addProperty("code", code == null ? "" : code.trim());
        VsJson.setOrRemoveString(ing, "name", variantName);
        VsJson.setStringList(ing, "allowedVariants", allowedVariants);
    }

    public String getOutputType() {
        return VsJson.getString(VsJson.getObject(root, "output"), "type", "item");
    }

    public String getOutputCode() {
        return VsJson.getString(VsJson.getObject(root, "output"), "code", "");
    }

    public int getOutputStackSize() {
        JsonObject out = VsJson.getObject(root, "output");
        Integer ss = VsJson.getInt(out, "stacksize");
        if (ss != null) return ss;
        return VsJson.getInt(out, "quantity", 1);
    }

    public void setOutput(String type, String code, int stackSize) {
        JsonObject out = VsJson.getOrCreateObject(root, "output");
        out.addProperty("type", (type == null || type.isBlank()) ? "item" : type.trim());
        out.addProperty("code", code == null ? "" : code.trim());
        out.remove("quantity");
        if (stackSize > 1) {
            out.addProperty("stacksize", stackSize);
        } else {
            out.remove("stacksize");
        }
    }

    /**
     * Extracts layers into fixed-size boolean[maxRows][maxCols] grids centered on the canvas.
     */
    public List<boolean[][]> extractLayers(Kind kind) {
        List<boolean[][]> result = new ArrayList<>();
        JsonArray pat = VsJson.getArray(root, "pattern");
        if (pat == null || pat.isEmpty()) {
            result.add(new boolean[kind.maxRows][kind.maxCols]);
            return result;
        }

        // Measure max dimensions across all layers for consistent centering
        int maxH = 0;
        int maxW = 0;
        for (JsonElement layerEl : pat) {
            if (!layerEl.isJsonArray()) continue;
            JsonArray rows = layerEl.getAsJsonArray();
            maxH = Math.max(maxH, rows.size());
            for (JsonElement rowEl : rows) {
                if (rowEl.isJsonPrimitive()) {
                    maxW = Math.max(maxW, rowEl.getAsString().length());
                }
            }
        }
        int offR = kind == Kind.KNAPPING ? 0 : Math.max(0, (kind.maxRows - maxH) / 2);
        int offC = kind == Kind.KNAPPING ? 0 : Math.max(0, (kind.maxCols - maxW) / 2);

        for (JsonElement layerEl : pat) {
            if (!layerEl.isJsonArray()) continue;
            boolean[][] grid = new boolean[kind.maxRows][kind.maxCols];
            JsonArray rows = layerEl.getAsJsonArray();
            for (int r = 0; r < rows.size() && (r + offR) < kind.maxRows; r++) {
                if (!rows.get(r).isJsonPrimitive()) continue;
                String line = rows.get(r).getAsString();
                for (int c = 0; c < line.length() && (c + offC) < kind.maxCols; c++) {
                    grid[r + offR][c + offC] = (line.charAt(c) == '#');
                }
            }
            result.add(grid);
        }

        if (result.isEmpty()) {
            result.add(new boolean[kind.maxRows][kind.maxCols]);
        }
        return result;
    }

    /**
     * Serializes voxel layers back into VS JSON pattern ("#" / "_").
     * Knapping writes exact 10x10; Smithing & Clayforming trim empty outer margins uniformly across all layers.
     */
    public void setLayers(List<boolean[][]> layers, Kind kind) {
        if (layers == null || layers.isEmpty()) {
            root.remove("pattern");
            return;
        }

        int minR, maxR, minC, maxC;
        if (kind == Kind.KNAPPING) {
            minR = 0;
            maxR = kind.maxRows - 1;
            minC = 0;
            maxC = kind.maxCols - 1;
        } else {
            minR = kind.maxRows;
            maxR = -1;
            minC = kind.maxCols;
            maxC = -1;
            for (boolean[][] g : layers) {
                for (int r = 0; r < g.length; r++) {
                    for (int c = 0; c < g[r].length; c++) {
                        if (g[r][c]) {
                            minR = Math.min(minR, r);
                            maxR = Math.max(maxR, r);
                            minC = Math.min(minC, c);
                            maxC = Math.max(maxC, c);
                        }
                    }
                }
            }
            if (maxR < 0) {
                minR = 0;
                maxR = 0;
                minC = 0;
                maxC = 0;
            }
        }

        JsonArray patternArr = new JsonArray();
        int limitLayers = Math.min(kind.maxLayers, layers.size());
        for (int l = 0; l < limitLayers; l++) {
            boolean[][] g = layers.get(l);
            JsonArray layerArr = new JsonArray();
            for (int r = minR; r <= maxR; r++) {
                StringBuilder sb = new StringBuilder(maxC - minC + 1);
                for (int c = minC; c <= maxC; c++) {
                    boolean filled = r < g.length && c < g[r].length && g[r][c];
                    sb.append(filled ? '#' : '_');
                }
                layerArr.add(sb.toString());
            }
            patternArr.add(layerArr);
        }
        root.add("pattern", patternArr);
    }

    public int countSolidVoxels() {
        JsonArray pat = VsJson.getArray(root, "pattern");
        if (pat == null) return 0;
        int count = 0;
        for (JsonElement layerEl : pat) {
            if (!layerEl.isJsonArray()) continue;
            for (JsonElement rowEl : layerEl.getAsJsonArray()) {
                if (!rowEl.isJsonPrimitive()) continue;
                String s = rowEl.getAsString();
                for (int i = 0; i < s.length(); i++) {
                    if (s.charAt(i) == '#') count++;
                }
            }
        }
        return count;
    }

    public String toPrettyJson() {
        return VsJson.formatPretty(root);
    }
}
