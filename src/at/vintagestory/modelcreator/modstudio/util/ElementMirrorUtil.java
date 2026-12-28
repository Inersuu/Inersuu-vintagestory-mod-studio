package at.vintagestory.modelcreator.modstudio.util;

import at.vintagestory.modelcreator.enums.EnumAxis;
import at.vintagestory.modelcreator.model.Element;

/**
 * Mirrors an Element (and its children recursively) across the X, Y, or Z axis
 * around the standard 16x16x16 block center (8.0) for root elements or around 0 for child offsets.
 */
public final class ElementMirrorUtil {

    private ElementMirrorUtil() {
    }

    public static void mirror(Element elem, EnumAxis axis) {
        if (elem == null || axis == null) return;
        double pivot = (elem.ParentElement == null) ? 8.0 : 0.0;
        mirrorRecursive(elem, axis, pivot, true);
    }

    private static void mirrorRecursive(Element elem, EnumAxis axis, double pivot, boolean isRootTarget) {
        double p = isRootTarget ? pivot : 0.0;
        switch (axis) {
            case X -> {
                double newStartX = 2.0 * p - (elem.getStartX() + elem.getWidth());
                elem.setStartX(newStartX);
                elem.setOriginX(2.0 * p - elem.getOriginX());
                elem.setRotationY(-elem.getRotationY());
                elem.setRotationZ(-elem.getRotationZ());
            }
            case Y -> {
                double newStartY = 2.0 * p - (elem.getStartY() + elem.getHeight());
                elem.setStartY(newStartY);
                elem.setOriginY(2.0 * p - elem.getOriginY());
                elem.setRotationX(-elem.getRotationX());
                elem.setRotationZ(-elem.getRotationZ());
            }
            case Z -> {
                double newStartZ = 2.0 * p - (elem.getStartZ() + elem.getDepth());
                elem.setStartZ(newStartZ);
                elem.setOriginZ(2.0 * p - elem.getOriginZ());
                elem.setRotationX(-elem.getRotationX());
                elem.setRotationY(-elem.getRotationY());
            }
        }
        elem.updateUV();
        for (Element child : elem.ChildElements) {
            mirrorRecursive(child, axis, 0.0, false);
        }
    }
}
