package at.vintagestory.modelcreator.modstudio.items;

import at.vintagestory.modelcreator.modstudio.json.VsJson;
import com.google.gson.JsonObject;

/**
 * Vintage Story ModelTransform representation (guiTransform, fpHandTransform, tpHandTransform,
 * tpOffHandTransform, groundTransform).
 */
public class TransformSpec {

    public double translationX;
    public double translationY;
    public double translationZ;

    public double rotationX;
    public double rotationY;
    public double rotationZ;

    public double originX = 0.5;
    public double originY = 0.5;
    public double originZ = 0.5;

    public double scale = 1.0;

    public TransformSpec() {
    }

    public TransformSpec(
            double tx, double ty, double tz,
            double rx, double ry, double rz,
            double ox, double oy, double oz,
            double scale
    ) {
        this.translationX = tx;
        this.translationY = ty;
        this.translationZ = tz;
        this.rotationX = rx;
        this.rotationY = ry;
        this.rotationZ = rz;
        this.originX = ox;
        this.originY = oy;
        this.originZ = oz;
        this.scale = scale;
    }

    public static TransformSpec defaultForSlot(String slotKey) {
        return switch (slotKey) {
            case "guiTransform" -> new TransformSpec(0, 0, 0, -25, -45, 0, 0.5, 0.5, 0.5, 1.5);
            case "fpHandTransform" -> new TransformSpec(0.1, 0, 0, 15, 15, 0, 0.5, 0.5, 0.5, 1.4);
            case "tpHandTransform" -> new TransformSpec(-0.6, -0.5, -0.5, -10, 0, -90, 0.5, 0.5, 0.5, 0.9);
            case "tpOffHandTransform" -> new TransformSpec(-0.6, -0.5, -0.5, -10, 0, 90, 0.5, 0.5, 0.5, 0.9);
            case "groundTransform" -> new TransformSpec(0, 0, 0, 0, 0, 0, 0.5, 0, 0.5, 2.0);
            default -> new TransformSpec();
        };
    }

    public static TransformSpec fromJson(JsonObject obj, String slotKey) {
        TransformSpec spec = defaultForSlot(slotKey);
        if (obj == null) {
            return spec;
        }
        JsonObject t = VsJson.getObject(obj, "translation");
        if (t != null) {
            spec.translationX = VsJson.getDouble(t, "x", spec.translationX);
            spec.translationY = VsJson.getDouble(t, "y", spec.translationY);
            spec.translationZ = VsJson.getDouble(t, "z", spec.translationZ);
        }
        JsonObject r = VsJson.getObject(obj, "rotation");
        if (r != null) {
            spec.rotationX = VsJson.getDouble(r, "x", spec.rotationX);
            spec.rotationY = VsJson.getDouble(r, "y", spec.rotationY);
            spec.rotationZ = VsJson.getDouble(r, "z", spec.rotationZ);
        }
        JsonObject o = VsJson.getObject(obj, "origin");
        if (o != null) {
            spec.originX = VsJson.getDouble(o, "x", spec.originX);
            spec.originY = VsJson.getDouble(o, "y", spec.originY);
            spec.originZ = VsJson.getDouble(o, "z", spec.originZ);
        }
        spec.scale = VsJson.getDouble(obj, "scale", spec.scale);
        return spec;
    }

    public JsonObject toJson() {
        JsonObject obj = new JsonObject();

        JsonObject t = new JsonObject();
        t.addProperty("x", VsJson.round3(translationX));
        t.addProperty("y", VsJson.round3(translationY));
        t.addProperty("z", VsJson.round3(translationZ));
        obj.add("translation", t);

        JsonObject r = new JsonObject();
        r.addProperty("x", VsJson.round3(rotationX));
        r.addProperty("y", VsJson.round3(rotationY));
        r.addProperty("z", VsJson.round3(rotationZ));
        obj.add("rotation", r);

        JsonObject o = new JsonObject();
        o.addProperty("x", VsJson.round3(originX));
        o.addProperty("y", VsJson.round3(originY));
        o.addProperty("z", VsJson.round3(originZ));
        obj.add("origin", o);

        obj.addProperty("scale", VsJson.round3(scale));
        return obj;
    }

    public TransformSpec copy() {
        return new TransformSpec(
                translationX, translationY, translationZ,
                rotationX, rotationY, rotationZ,
                originX, originY, originZ,
                scale
        );
    }
}
