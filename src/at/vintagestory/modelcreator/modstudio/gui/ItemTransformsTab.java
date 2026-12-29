package at.vintagestory.modelcreator.modstudio.gui;

import at.vintagestory.modelcreator.modstudio.I18n;
import at.vintagestory.modelcreator.modstudio.ModStudioContext;
import at.vintagestory.modelcreator.modstudio.items.ItemDocument;
import at.vintagestory.modelcreator.modstudio.items.TransformSpec;

import javax.swing.*;
import java.awt.*;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Tab 3: Visual Vintage Story transform editor with LIVE 3D viewport preview!
 */
public class ItemTransformsTab extends JPanel {

    private static final String[] SLOTS = {
            "guiTransform",
            "fpHandTransform",
            "tpHandTransform",
            "tpOffHandTransform",
            "groundTransform"
    };

    private final Runnable onModified;
    private Runnable onRequestLoad3DModel;
    private java.util.function.Consumer<Boolean> onPreviewToggled;
    private Runnable onTransformVisualChanged;
    private boolean loading;

    private final Map<String, TransformSpec> specs = new LinkedHashMap<>();
    private final Map<String, Boolean> enabledSlots = new LinkedHashMap<>();

    private final JComboBox<String> slotCombo = new JComboBox<>(SLOTS);
    private final JCheckBox includeInJsonCheck = new JCheckBox(I18n.pick("Сохранять этот трансформ в JSON", "Include this transform in JSON"));
    private final JCheckBox live3DPreviewCheck = new JCheckBox(I18n.pick("Живое 3D-превью во вьюпорте", "Live 3D Preview in Viewport"));
    private final JPanel controlsPanel;

    private final JSpinner tx = spinner(-5.0, 5.0, 0.05);
    private final JSpinner ty = spinner(-5.0, 5.0, 0.05);
    private final JSpinner tz = spinner(-5.0, 5.0, 0.05);

    private final JSpinner rx = spinner(-180.0, 180.0, 1.0);
    private final JSpinner ry = spinner(-180.0, 180.0, 1.0);
    private final JSpinner rz = spinner(-180.0, 180.0, 1.0);

    private final JSpinner ox = spinner(-2.0, 2.0, 0.05);
    private final JSpinner oy = spinner(-2.0, 2.0, 0.05);
    private final JSpinner oz = spinner(-2.0, 2.0, 0.05);

    private final JSpinner scale = spinner(1.0, 0.05, 10.0, 0.05);

    public ItemTransformsTab(Runnable onModified) {
        this.onModified = onModified;
        for (String slot : SLOTS) {
            specs.put(slot, TransformSpec.defaultForSlot(slot));
            enabledSlots.put(slot, false);
        }

        setLayout(new BorderLayout(8, 8));
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        JPanel topBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        topBar.add(new JLabel(I18n.pick("Слот трансформа:", "Transform Slot:")));
        topBar.add(slotCombo);
        topBar.add(includeInJsonCheck);
        topBar.add(live3DPreviewCheck);

        JButton load3dBtn = new JButton(I18n.pick("Загрузить модель в 3D", "Load Model in 3D"));
        JButton resetBtn = new JButton(I18n.pick("Сброс VS", "Reset Default"));
        topBar.add(load3dBtn);
        topBar.add(resetBtn);
        add(topBar, BorderLayout.NORTH);

        controlsPanel = new JPanel(new GridBagLayout());
        controlsPanel.setBorder(BorderFactory.createTitledBorder(I18n.pick("Параметры трансформа (в координатах блока VS)", "Transform Values (VS Block Units)")));
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(6, 6, 6, 6);
        g.fill = GridBagConstraints.HORIZONTAL;

        addTripleRow(controlsPanel, g, 0, "Translation (X / Y / Z):", tx, ty, tz);
        addTripleRow(controlsPanel, g, 1, "Rotation deg (X / Y / Z):", rx, ry, rz);
        addTripleRow(controlsPanel, g, 2, "Origin (X / Y / Z):", ox, oy, oz);

        g.gridx = 0; g.gridy = 3; g.weightx = 0;
        controlsPanel.add(new JLabel("Scale:"), g);
        g.gridx = 1; g.weightx = 1.0;
        controlsPanel.add(scale, g);

        JTextArea hint = new JTextArea(I18n.pick(
                "Подсказка: включите «Живое 3D-превью во вьюпорте», чтобы видеть поворот, масштаб и смещение модели прямо в 3D-окне Model Creator.\n"
                        + "• guiTransform — золотая рамка слота инвентаря.\n"
                        + "• groundTransform — зелёная плоскость земли.\n"
                        + "• fpHand / tpHand — оси крепления в руке (красная X, зелёная Y, синяя Z).",
                "Tip: Enable 'Live 3D Preview in Viewport' to see rotation, scale and translation live on your 3D model.\n"
                        + "• guiTransform — golden inventory slot frame.\n"
                        + "• groundTransform — green ground plane.\n"
                        + "• fpHand / tpHand — hand anchor axes (X red, Y green, Z blue)."
        ));
        hint.setEditable(false);
        hint.setOpaque(false);
        hint.setLineWrap(true);
        hint.setWrapStyleWord(true);
        hint.setBorder(BorderFactory.createEmptyBorder(8, 4, 4, 4));

        JPanel center = new JPanel(new BorderLayout(6, 6));
        center.add(controlsPanel, BorderLayout.NORTH);
        center.add(hint, BorderLayout.CENTER);
        add(center, BorderLayout.CENTER);

        slotCombo.addActionListener(e -> loadSelectedSlotToWidgets());
        includeInJsonCheck.addActionListener(e -> {
            if (!loading) {
                enabledSlots.put(currentSlot(), includeInJsonCheck.isSelected());
                syncPreview();
                notifyChanged();
            }
        });
        live3DPreviewCheck.addActionListener(e -> {
            boolean enabled = live3DPreviewCheck.isSelected();
            ModStudioContext.getTransformPreview().setEnabled(enabled);
            syncPreview();
            if (enabled && onRequestLoad3DModel != null) {
                onRequestLoad3DModel.run();
            }
            if (onPreviewToggled != null) {
                onPreviewToggled.accept(enabled);
            }
        });
        load3dBtn.addActionListener(e -> {
            if (onRequestLoad3DModel != null) {
                onRequestLoad3DModel.run();
            }
            if (!live3DPreviewCheck.isSelected()) {
                live3DPreviewCheck.setSelected(true);
                ModStudioContext.getTransformPreview().setEnabled(true);
                syncPreview();
            }
            if (onPreviewToggled != null) {
                onPreviewToggled.accept(true);
            }
        });
        resetBtn.addActionListener(e -> {
            String slot = currentSlot();
            specs.put(slot, TransformSpec.defaultForSlot(slot));
            enabledSlots.put(slot, true);
            loadSelectedSlotToWidgets();
            syncPreview();
            notifyChanged();
        });

        for (JSpinner sp : new JSpinner[]{tx, ty, tz, rx, ry, rz, ox, oy, oz, scale}) {
            sp.addChangeListener(e -> {
                if (!loading) {
                    readWidgetsIntoCurrentSlot();
                    enabledSlots.put(currentSlot(), true);
                    includeInJsonCheck.setSelected(true);
                    syncPreview();
                    notifyChanged();
                }
            });
        }
    }

    public void loadFrom(ItemDocument doc) {
        loading = true;
        try {
            for (String slot : SLOTS) {
                boolean present = doc.hasTransform(slot);
                enabledSlots.put(slot, present);
                specs.put(slot, doc.getTransform(slot));
            }
        } finally {
            loading = false;
        }
        loadSelectedSlotToWidgets();
        syncPreview();
    }

    public void applyTo(ItemDocument doc) {
        readWidgetsIntoCurrentSlot();
        for (String slot : SLOTS) {
            if (Boolean.TRUE.equals(enabledSlots.get(slot))) {
                doc.setTransform(slot, specs.get(slot));
            } else {
                doc.setTransform(slot, null);
            }
        }
    }

    public void setOnRequestLoad3DModel(Runnable callback) {
        this.onRequestLoad3DModel = callback;
    }

    public void setOnPreviewToggled(java.util.function.Consumer<Boolean> callback) {
        this.onPreviewToggled = callback;
    }

    public void setOnTransformVisualChanged(Runnable callback) {
        this.onTransformVisualChanged = callback;
    }

    public void disablePreview() {
        live3DPreviewCheck.setSelected(false);
        ModStudioContext.getTransformPreview().clear();
        if (onPreviewToggled != null) {
            onPreviewToggled.accept(false);
        }
    }

    private String currentSlot() {
        Object sel = slotCombo.getSelectedItem();
        return sel != null ? sel.toString() : SLOTS[0];
    }

    private void loadSelectedSlotToWidgets() {
        loading = true;
        try {
            String slot = currentSlot();
            TransformSpec s = specs.getOrDefault(slot, TransformSpec.defaultForSlot(slot));
            includeInJsonCheck.setSelected(Boolean.TRUE.equals(enabledSlots.get(slot)));
            tx.setValue(s.translationX);
            ty.setValue(s.translationY);
            tz.setValue(s.translationZ);
            rx.setValue(s.rotationX);
            ry.setValue(s.rotationY);
            rz.setValue(s.rotationZ);
            ox.setValue(s.originX);
            oy.setValue(s.originY);
            oz.setValue(s.originZ);
            scale.setValue(s.scale);
        } finally {
            loading = false;
        }
        syncPreview();
    }

    private void readWidgetsIntoCurrentSlot() {
        String slot = currentSlot();
        TransformSpec s = new TransformSpec(
                val(tx), val(ty), val(tz),
                val(rx), val(ry), val(rz),
                val(ox), val(oy), val(oz),
                val(scale)
        );
        specs.put(slot, s);
    }

    public JComponent getSlotComponent() { return slotCombo; }
    public JComponent getLivePreviewComponent() { return live3DPreviewCheck; }
    public JComponent getControlsComponent() { return controlsPanel; }

    private void syncPreview() {
        String slot = currentSlot();
        ModStudioContext.getTransformPreview().update(slot, specs.get(slot));
        if (onTransformVisualChanged != null) {
            onTransformVisualChanged.run();
        }
    }

    private void notifyChanged() {
        if (!loading && onModified != null) {
            onModified.run();
        }
    }

    private static double val(JSpinner s) {
        return ((Number) s.getValue()).doubleValue();
    }

    private static JSpinner spinner(double min, double max, double step) {
        double initial = Math.max(min, Math.min(max, 0.0));
        return spinner(initial, min, max, step);
    }

    private static JSpinner spinner(double initial, double min, double max, double step) {
        JSpinner sp = new JSpinner(new SpinnerNumberModel(initial, min, max, step));
        sp.setEditor(new JSpinner.NumberEditor(sp, "0.###"));
        return sp;
    }

    private static void addTripleRow(JPanel panel, GridBagConstraints g, int row, String label, JSpinner a, JSpinner b, JSpinner c) {
        g.gridx = 0; g.gridy = row; g.weightx = 0;
        panel.add(new JLabel(label), g);
        g.gridx = 1; g.weightx = 0.33;
        panel.add(a, g);
        g.gridx = 2; g.weightx = 0.33;
        panel.add(b, g);
        g.gridx = 3; g.weightx = 0.33;
        panel.add(c, g);
    }
}
