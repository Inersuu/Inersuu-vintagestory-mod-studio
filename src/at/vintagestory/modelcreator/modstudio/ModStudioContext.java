package at.vintagestory.modelcreator.modstudio;

import at.vintagestory.modelcreator.ModelCreator;
import at.vintagestory.modelcreator.modstudio.preview.TransformPreviewState;
import at.vintagestory.modelcreator.modstudio.project.ModWorkspace;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Global runtime bridge connecting the 3D ModelCreator with the Mod Studio workspace and 3D transform preview.
 */
public final class ModStudioContext {

    private static volatile ModWorkspace activeWorkspace;
    private static final TransformPreviewState transformPreview = new TransformPreviewState();

    private ModStudioContext() {
    }

    public static ModWorkspace getActiveWorkspace() {
        return activeWorkspace;
    }

    public static void setActiveWorkspace(ModWorkspace workspace) {
        activeWorkspace = workspace;
        if (workspace != null && ModelCreator.prefs != null) {
            ModelCreator.prefs.put("modWorkspacePath", workspace.getRootDir().toString());
            if (Files.isDirectory(workspace.getTexturesDir())) {
                ModelCreator.prefs.put("texturePath", workspace.getTexturesDir().toString());
            }
            if (Files.isDirectory(workspace.getShapesDir())) {
                ModelCreator.prefs.put("shapePath", workspace.getShapesDir().toString());
            }
        }
    }

    public static void restoreLastWorkspaceIfPresent() {
        if (activeWorkspace != null || ModelCreator.prefs == null) {
            return;
        }
        String saved = ModelCreator.prefs.get("modWorkspacePath", null);
        if (saved != null && !saved.isBlank()) {
            Path dir = Path.of(saved);
            if (Files.isDirectory(dir)) {
                try {
                    activeWorkspace = ModWorkspace.open(dir);
                } catch (Exception ignored) {
                }
            }
        }
    }

    public static TransformPreviewState getTransformPreview() {
        return transformPreview;
    }
}
