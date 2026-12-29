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
        ensureDefaultGamePath();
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

    public static void ensureDefaultGamePath() {
        if (ModelCreator.prefs == null) return;
        String current = ModelCreator.prefs.get("vsGamePath", "");
        if (current != null && !current.isBlank() && Files.isDirectory(Path.of(current))) {
            return;
        }
        String appData = System.getenv("APPDATA");
        String[] candidates = new String[] {
                "F:\\Games\\VintageStory",
                "C:\\Program Files\\Vintagestory",
                "C:\\Games\\VintageStory",
                "D:\\Games\\VintageStory",
                "E:\\Games\\VintageStory",
                appData != null ? appData + "\\Vintagestory" : ""
        };
        for (String c : candidates) {
            if (c == null || c.isBlank()) continue;
            Path p = Path.of(c);
            if (Files.isDirectory(p.resolve("assets"))) {
                ModelCreator.prefs.put("vsGamePath", p.toString());
                return;
            }
        }
    }

    public static TransformPreviewState getTransformPreview() {
        return transformPreview;
    }
}
