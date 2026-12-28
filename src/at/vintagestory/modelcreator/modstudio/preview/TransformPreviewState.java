package at.vintagestory.modelcreator.modstudio.preview;

import at.vintagestory.modelcreator.modstudio.items.TransformSpec;

/**
 * Thread-safe state shared between Item Studio UI and the LWJGL ModelRenderer
 * so users can preview guiTransform / fpHandTransform / tpHandTransform / groundTransform live in 3D.
 */
public class TransformPreviewState {

    private volatile boolean enabled = false;
    private volatile String activeSlot = "guiTransform";
    private volatile TransformSpec activeSpec = TransformSpec.defaultForSlot("guiTransform");

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getActiveSlot() {
        return activeSlot;
    }

    public TransformSpec getActiveSpec() {
        return activeSpec;
    }

    public void update(String slotKey, TransformSpec spec) {
        this.activeSlot = slotKey != null ? slotKey : "guiTransform";
        this.activeSpec = spec != null ? spec.copy() : TransformSpec.defaultForSlot(this.activeSlot);
    }

    public void clear() {
        this.enabled = false;
    }
}
