package at.vintagestory.modelcreator.modstudio.shapes;

import at.vintagestory.modelcreator.modstudio.json.VsJson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Generates a valid Vintage Story 3D {@code shape.json} from a 2D PNG sprite using
 * 2D greedy meshing and exact per-face UV mapping matching {@code Face.CubeVertices} / {@code Face.cubeUVCoords}.
 */
public final class SpriteToShapeExtruder {

    private SpriteToShapeExtruder() {
    }

    /**
     * Merged opaque pixel rectangle in top-left image coordinates ({@code x, y, width, height}).
     */
    public record VoxelRect(int x, int y, int width, int height) {
        public int area() {
            return width * height;
        }
    }

    /**
     * Configuration options for 2D sprite to 3D Vintage Story shape extrusion.
     */
    public static class Options {
        public int alphaThreshold = 128;
        public double thickness = 1.0;
        public double targetSize = 16.0;
        /**
         * Explicit voxel units per pixel; when {@code <= 0}, computed automatically as
         * {@code targetSize / Math.max(imageWidth, imageHeight)}.
         */
        public double pixelScale = 0.0;
        public String textureCode = "sprite";
        public String texturePath = "item/sprite";
        public boolean centerOnOrigin = true;
        public boolean greedyMeshing = true;
        public String elementNamePrefix = "Voxel";

        public Options() {
        }

        public int getAlphaThreshold() {
            return alphaThreshold;
        }

        public Options setAlphaThreshold(int alphaThreshold) {
            this.alphaThreshold = Math.max(1, Math.min(255, alphaThreshold));
            return this;
        }

        public double getThickness() {
            return thickness;
        }

        public Options setThickness(double thickness) {
            this.thickness = Math.max(0.05, thickness);
            return this;
        }

        public double getTargetSize() {
            return targetSize;
        }

        public Options setTargetSize(double targetSize) {
            this.targetSize = Math.max(0.1, targetSize);
            return this;
        }

        public double getPixelScale() {
            return pixelScale;
        }

        public Options setPixelScale(double pixelScale) {
            this.pixelScale = Math.max(0.0, pixelScale);
            return this;
        }

        public String getTextureCode() {
            return textureCode;
        }

        public Options setTextureCode(String textureCode) {
            this.textureCode = (textureCode == null || textureCode.isBlank()) ? "sprite" : textureCode.trim();
            return this;
        }

        public String getTexturePath() {
            return texturePath;
        }

        public Options setTexturePath(String texturePath) {
            this.texturePath = (texturePath == null || texturePath.isBlank()) ? "item/sprite" : texturePath.trim();
            return this;
        }

        public boolean isCenterOnOrigin() {
            return centerOnOrigin;
        }

        public Options setCenterOnOrigin(boolean centerOnOrigin) {
            this.centerOnOrigin = centerOnOrigin;
            return this;
        }

        public boolean isGreedyMeshing() {
            return greedyMeshing;
        }

        public Options setGreedyMeshing(boolean greedyMeshing) {
            this.greedyMeshing = greedyMeshing;
            return this;
        }

        public String getElementNamePrefix() {
            return elementNamePrefix;
        }

        public Options setElementNamePrefix(String elementNamePrefix) {
            this.elementNamePrefix = (elementNamePrefix == null || elementNamePrefix.isBlank())
                    ? "Voxel" : elementNamePrefix.trim();
            return this;
        }
    }

    /**
     * Result of extruding a 2D sprite into a Vintage Story 3D shape.
     */
    public static class ExtrudeResult {
        public final JsonObject shapeJson;
        public final int imageWidth;
        public final int imageHeight;
        public final int solidPixelCount;
        public final int elementCount;
        public final List<VoxelRect> rects;

        public ExtrudeResult(JsonObject shapeJson,
                             int imageWidth,
                             int imageHeight,
                             int solidPixelCount,
                             List<VoxelRect> rects) {
            this.shapeJson = shapeJson;
            this.imageWidth = imageWidth;
            this.imageHeight = imageHeight;
            this.solidPixelCount = solidPixelCount;
            this.rects = rects == null ? List.of() : Collections.unmodifiableList(new ArrayList<>(rects));
            this.elementCount = this.rects.size();
        }

        public JsonObject getShapeJson() {
            return shapeJson;
        }

        public int getImageWidth() {
            return imageWidth;
        }

        public int getImageHeight() {
            return imageHeight;
        }

        public int getSolidPixelCount() {
            return solidPixelCount;
        }

        public int getElementCount() {
            return elementCount;
        }

        public List<VoxelRect> getRects() {
            return rects;
        }

        /**
         * Reduction percentage achieved by greedy meshing compared to 1 cube per opaque pixel.
         */
        public double getCompressionPercent() {
            if (solidPixelCount <= 0) {
                return 0.0;
            }
            return Math.max(0.0, (1.0 - (double) elementCount / (double) solidPixelCount) * 100.0);
        }

        public String toJsonString() {
            return VsJson.formatPretty(shapeJson);
        }

        public void saveTo(Path path) throws IOException {
            VsJson.write(path, shapeJson);
        }
    }

    /**
     * Extrudes a 2D {@link BufferedImage} using default {@link Options}.
     */
    public static ExtrudeResult extrude(BufferedImage image) {
        return extrude(image, new Options());
    }

    /**
     * Loads a PNG image from disk and extrudes it using default {@link Options}.
     */
    public static ExtrudeResult extrude(Path pngPath) throws IOException {
        return extrude(pngPath, new Options());
    }

    /**
     * Loads a PNG image from disk and extrudes it into a Vintage Story 3D shape.
     */
    public static ExtrudeResult extrude(Path pngPath, Options options) throws IOException {
        if (pngPath == null || !Files.isRegularFile(pngPath)) {
            throw new IOException("PNG file does not exist: " + pngPath);
        }
        BufferedImage img = ImageIO.read(pngPath.toFile());
        if (img == null) {
            throw new IOException("Unable to decode image file: " + pngPath);
        }
        return extrude(img, options);
    }

    /**
     * Extrudes a 2D {@link BufferedImage} into a Vintage Story 3D {@code shape.json}.
     */
    public static ExtrudeResult extrude(BufferedImage image, Options options) {
        if (image == null) {
            throw new IllegalArgumentException("BufferedImage must not be null");
        }
        Options opt = options != null ? options : new Options();

        int imgW = image.getWidth();
        int imgH = image.getHeight();
        int threshold = Math.max(1, Math.min(255, opt.alphaThreshold));
        double thickness = Math.max(0.05, opt.thickness);
        double targetSize = Math.max(0.1, opt.targetSize);
        String texCode = sanitizeTextureCode(opt.textureCode);
        String texPath = (opt.texturePath == null || opt.texturePath.isBlank())
                ? "item/sprite"
                : opt.texturePath.trim().replace('\\', '/');
        String prefix = (opt.elementNamePrefix == null || opt.elementNamePrefix.isBlank())
                ? "Voxel"
                : opt.elementNamePrefix.trim();

        boolean[][] solid = new boolean[imgH][imgW];
        int solidCount = 0;
        for (int y = 0; y < imgH; y++) {
            for (int x = 0; x < imgW; x++) {
                int alpha = (image.getRGB(x, y) >>> 24) & 0xFF;
                if (alpha > 0 && alpha >= threshold) {
                    solid[y][x] = true;
                    solidCount++;
                }
            }
        }

        List<VoxelRect> rects = opt.greedyMeshing
                ? greedyMesh(solid)
                : collectIndividualPixels(solid);

        double maxDim = Math.max(1, Math.max(imgW, imgH));
        double scale = opt.pixelScale > 0.0 ? opt.pixelScale : (targetSize / maxDim);
        double totalWidth = imgW * scale;
        double offsetX = opt.centerOnOrigin ? (8.0 - totalWidth / 2.0) : 0.0;
        double offsetY = 0.0;
        double offsetZ = opt.centerOnOrigin ? (8.0 - thickness / 2.0) : 0.0;
        double originX = opt.centerOnOrigin ? 8.0 : round4(totalWidth / 2.0);
        double originY = 0.0;
        double originZ = opt.centerOnOrigin ? 8.0 : round4(thickness / 2.0);

        JsonObject root = new JsonObject();

        JsonObject editor = new JsonObject();
        editor.addProperty("allAngles", false);
        editor.addProperty("entityTextureMode", false);
        root.add("editor", editor);

        root.addProperty("textureWidth", imgW);
        root.addProperty("textureHeight", imgH);

        JsonObject textureSizes = new JsonObject();
        JsonArray sizePair = new JsonArray();
        sizePair.add(imgW);
        sizePair.add(imgH);
        textureSizes.add(texCode, sizePair);
        root.add("textureSizes", textureSizes);

        JsonObject textures = new JsonObject();
        textures.addProperty(texCode, texPath);
        root.add("textures", textures);

        JsonArray elements = new JsonArray();
        String texRef = "#" + texCode;
        for (int i = 0; i < rects.size(); i++) {
            VoxelRect r = rects.get(i);
            JsonObject elem = buildCubeElement(
                    prefix + "_" + (i + 1),
                    r,
                    imgH,
                    scale,
                    offsetX,
                    offsetY,
                    offsetZ,
                    thickness,
                    originX,
                    originY,
                    originZ,
                    texRef
            );
            elements.add(elem);
        }
        root.add("elements", elements);

        return new ExtrudeResult(root, imgW, imgH, solidCount, rects);
    }

    /**
     * Performs 2D greedy meshing over a boolean opacity mask {@code solid[y][x]},
     * merging adjacent opaque cells into a compact set of non-overlapping rectangles.
     */
    public static List<VoxelRect> greedyMesh(boolean[][] solid) {
        if (solid == null || solid.length == 0) {
            return List.of();
        }
        int height = solid.length;
        int maxWidth = 0;
        for (boolean[] row : solid) {
            if (row != null && row.length > maxWidth) {
                maxWidth = row.length;
            }
        }
        if (maxWidth == 0) {
            return List.of();
        }

        boolean[][] visited = new boolean[height][maxWidth];
        List<VoxelRect> rects = new ArrayList<>();

        for (int y = 0; y < height; y++) {
            boolean[] row = solid[y];
            if (row == null) {
                continue;
            }
            int rowLen = row.length;
            for (int x = 0; x < rowLen; x++) {
                if (!row[x] || visited[y][x]) {
                    continue;
                }

                // Expand width to the right along row y
                int rw = 1;
                while (x + rw < rowLen && row[x + rw] && !visited[y][x + rw]) {
                    rw++;
                }

                // Expand height downward while the full span [x .. x + rw - 1] is opaque and unvisited
                int rh = 1;
                while (y + rh < height) {
                    boolean[] nextRow = solid[y + rh];
                    if (nextRow == null || x + rw > nextRow.length) {
                        break;
                    }
                    boolean fullSpanOpaque = true;
                    for (int cx = x; cx < x + rw; cx++) {
                        if (!nextRow[cx] || visited[y + rh][cx]) {
                            fullSpanOpaque = false;
                            break;
                        }
                    }
                    if (!fullSpanOpaque) {
                        break;
                    }
                    rh++;
                }

                for (int cy = y; cy < y + rh; cy++) {
                    for (int cx = x; cx < x + rw; cx++) {
                        visited[cy][cx] = true;
                    }
                }
                rects.add(new VoxelRect(x, y, rw, rh));
            }
        }

        return rects;
    }

    private static List<VoxelRect> collectIndividualPixels(boolean[][] solid) {
        List<VoxelRect> rects = new ArrayList<>();
        for (int y = 0; y < solid.length; y++) {
            boolean[] row = solid[y];
            if (row == null) {
                continue;
            }
            for (int x = 0; x < row.length; x++) {
                if (row[x]) {
                    rects.add(new VoxelRect(x, y, 1, 1));
                }
            }
        }
        return rects;
    }

    private static JsonObject buildCubeElement(String name,
                                               VoxelRect r,
                                               int imgH,
                                               double scale,
                                               double offsetX,
                                               double offsetY,
                                               double offsetZ,
                                               double thickness,
                                               double originX,
                                               double originY,
                                               double originZ,
                                               String texRef) {
        int px = r.x();
        int py = r.y();
        int rw = r.width();
        int rh = r.height();

        // In Vintage Story image coordinates, py = 0 is the TOP of the sprite (maxY) and py = imgH is the BOTTOM (minY).
        double x0 = round4(offsetX + px * scale);
        double x1 = round4(offsetX + (px + rw) * scale);
        double y0 = round4(offsetY + (imgH - (py + rh)) * scale);
        double y1 = round4(offsetY + (imgH - py) * scale);
        double z0 = round4(offsetZ);
        double z1 = round4(offsetZ + thickness);

        JsonObject elem = new JsonObject();
        elem.addProperty("name", name);
        elem.add("from", numArray(x0, y0, z0));
        elem.add("to", numArray(x1, y1, z1));
        elem.add("rotationOrigin", numArray(originX, originY, originZ));

        /*
         * UV orientation verified directly against Face.CubeVertices and Face.cubeUVCoords:
         *  - south (+Z, front): minX->uStart, maxX->uEnd, maxY->vStart, minY->vEnd
         *      => [px, py, px + rw, py + rh]
         *  - north (-Z, back):  c=0 (-1,-1,-1) maps to (uEnd,vEnd) and c=2 (+1,+1,-1) maps to (uStart,vStart),
         *      so minX->uEnd and maxX->uStart; reversing U ([px + rw, py, px, py + rh]) aligns front & back pixels!
         *  - west  (-X, left edge at column px):
         *      => [px, py, px + 1, py + rh]
         *  - east  (+X, right edge at column px + rw - 1):
         *      => [px + rw - 1, py, px + rw, py + rh]
         *  - up    (+Y, top edge at row py): minX->uStart, maxX->uEnd
         *      => [px, py, px + rw, py + 1]
         *  - down  (-Y, bottom edge at row py + rh - 1): c=0 (-1,-1,-1)->(uEnd,vStart), c=1 (+1,-1,-1)->(uStart,vStart),
         *      so reversing U ([px + rw, py + rh - 1, px, py + rh]) aligns bottom edge pixels with front/back!
         */
        JsonObject faces = new JsonObject();
        faces.add("north", buildFace(texRef, px + rw, py, px, py + rh));
        faces.add("east", buildFace(texRef, px + rw - 1, py, px + rw, py + rh));
        faces.add("south", buildFace(texRef, px, py, px + rw, py + rh));
        faces.add("west", buildFace(texRef, px, py, px + 1, py + rh));
        faces.add("up", buildFace(texRef, px, py, px + rw, py + 1));
        faces.add("down", buildFace(texRef, px + rw, py + rh - 1, px, py + rh));
        elem.add("faces", faces);

        return elem;
    }

    private static JsonObject buildFace(String texRef, double u1, double v1, double u2, double v2) {
        JsonObject face = new JsonObject();
        face.addProperty("texture", texRef);
        face.add("uv", numArray(u1, v1, u2, v2));
        face.addProperty("autoUv", false);
        return face;
    }

    private static String sanitizeTextureCode(String raw) {
        if (raw == null || raw.isBlank()) {
            return "sprite";
        }
        String cleaned = raw.trim().replace("#", "");
        return cleaned.isBlank() ? "sprite" : cleaned;
    }

    private static JsonArray numArray(double... values) {
        JsonArray arr = new JsonArray();
        for (double v : values) {
            arr.add(round4(v));
        }
        return arr;
    }

    private static double round4(double v) {
        if (!Double.isFinite(v)) {
            return 0.0;
        }
        double rounded = Math.round(v * 10000.0) / 10000.0;
        return rounded == -0.0 ? 0.0 : rounded;
    }
}
