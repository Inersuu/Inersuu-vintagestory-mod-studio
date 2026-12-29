package at.vintagestory.modelcreator.modstudio.gui;

import at.vintagestory.modelcreator.modstudio.I18n;

import javax.swing.*;
import java.util.function.Supplier;

/**
 * A single spotlight coach-mark step bound to a specific UI component/parameter.
 */
public record TutorialStep(
        int tabIndex,
        Supplier<JComponent> targetSupplier,
        String titleRu,
        String titleEn,
        String textRu,
        String textEn,
        Runnable beforeShow
) {
    public TutorialStep(
            int tabIndex,
            Supplier<JComponent> targetSupplier,
            String titleRu,
            String titleEn,
            String textRu,
            String textEn
    ) {
        this(tabIndex, targetSupplier, titleRu, titleEn, textRu, textEn, null);
    }

    public String title() {
        return I18n.pick(titleRu, titleEn);
    }

    public String text() {
        return I18n.pick(textRu, textEn);
    }

    public JComponent resolveTarget() {
        return targetSupplier != null ? targetSupplier.get() : null;
    }

    public void runBeforeShow() {
        if (beforeShow != null) {
            beforeShow.run();
        }
    }
}
