package at.vintagestory.modelcreator.modstudio.gui;

import at.vintagestory.modelcreator.modstudio.I18n;

import javax.swing.*;
import java.util.function.Supplier;

/**
 * A single spotlight coach-mark step bound to a specific UI component/parameter,
 * with optional chapter metadata and beforeShow hook (e.g. switching inner sub-tabs).
 */
public record TutorialStep(
        int tabIndex,
        Supplier<JComponent> targetSupplier,
        String titleRu,
        String titleEn,
        String textRu,
        String textEn,
        Runnable beforeShow,
        String chapterRu,
        String chapterEn
) {
    public TutorialStep(
            int tabIndex,
            Supplier<JComponent> targetSupplier,
            String titleRu,
            String titleEn,
            String textRu,
            String textEn
    ) {
        this(tabIndex, targetSupplier, titleRu, titleEn, textRu, textEn, null, "", "");
    }

    public TutorialStep(
            int tabIndex,
            Supplier<JComponent> targetSupplier,
            String titleRu,
            String titleEn,
            String textRu,
            String textEn,
            Runnable beforeShow
    ) {
        this(tabIndex, targetSupplier, titleRu, titleEn, textRu, textEn, beforeShow, "", "");
    }

    public String title() {
        return I18n.pick(titleRu, titleEn);
    }

    public String text() {
        return I18n.pick(textRu, textEn);
    }

    public String chapter() {
        String ru = chapterRu != null ? chapterRu : "";
        String en = chapterEn != null ? chapterEn : "";
        return I18n.pick(ru, en);
    }

    public void runBeforeShow() {
        if (beforeShow != null) {
            beforeShow.run();
        }
    }

    public JComponent resolveTarget() {
        return targetSupplier != null ? targetSupplier.get() : null;
    }
}
