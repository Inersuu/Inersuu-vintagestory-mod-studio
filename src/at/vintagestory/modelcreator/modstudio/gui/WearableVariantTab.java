package at.vintagestory.modelcreator.modstudio.gui;

import at.vintagestory.modelcreator.modstudio.I18n;
import at.vintagestory.modelcreator.modstudio.items.ItemDocument;
import at.vintagestory.modelcreator.modstudio.items.VariantMatrixHelper;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import javax.swing.*;
import javax.swing.event.TableModelEvent;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Item Editor Tab: Wearable / Armor / Backpack properties and *ByType Variant Matrix editor.
 * Sub-tab 0: Wearable & Armor (behaviors, clothescategory, warmth, protectionModifiers, statModifiers, attachableToEntity, backpack).
 * Sub-tab 1: *ByType Matrix (ordered pattern rules, variant expansion preview, allowedVariants / skipVariants).
 */
public class WearableVariantTab extends JPanel {

    private static final String[] ATTACHABLE_CATEGORIES = {
            "", "armorhead", "armorbody", "armorlegs", "backpack",
            "head", "face", "neck", "shoulder", "upperbody", "upperbodyover",
            "arm", "hand", "waist", "lowerbody", "foot", "emblem"
    };

    private final Runnable onModified;
    private boolean loading;
    private ItemDocument currentDoc;
    private boolean storageFlagsUserTouched;

    private final JTabbedPane subTabs = new JTabbedPane();

    // ===== Sub-tab 0: Wearable & Armor Controls =====
    private JPanel wearablePanel;
    private JPanel armorStatsPanel;

    private final JCheckBox wearableBehaviorCheck = new JCheckBox("Wearable");
    private final JCheckBox heldBagBehaviorCheck = new JCheckBox("HeldBag");
    private final JCheckBox wearableAttachmentCheck = new JCheckBox("wearableAttachment");
    private final JCheckBox visibleDamageEffectCheck = new JCheckBox("visibleDamageEffect");
    private final JCheckBox storageFlags128Check = new JCheckBox("storageFlags = 128");

    private final JComboBox<String> clothesCategoryCombo = new JComboBox<>(
            VariantMatrixHelper.CLOTHES_CATEGORIES.toArray(new String[0])
    );
    private final JCheckBox warmthEnabledCheck = new JCheckBox(I18n.pick("Тепло (warmth):", "Warmth:"));
    private final JSpinner warmthSpinner = createDoubleSpinner(0.0, -5.0, 15.0, 0.5);
    private final JComboBox<String> footStepSoundCombo = new JComboBox<>(
            VariantMatrixHelper.COMMON_FOOTSTEP_SOUNDS.toArray(new String[0])
    );
    private final JSpinner backpackSlotsSpinner = new JSpinner(new SpinnerNumberModel(0, 0, 36, 1));

    // Protection Modifiers
    private final JCheckBox protectionEnabledCheck = new JCheckBox(
            I18n.pick("Включить защиту брони (attributes.protectionModifiers)", "Enable Armor Protection (attributes.protectionModifiers)")
    );
    private final JSpinner relProtectionSpinner = createDoubleSpinner(0.80, 0.0, 1.0, 0.05);
    private final JSpinner flatDamageRedSpinner = createDoubleSpinner(1.0, 0.0, 10.0, 0.1);
    private final JSpinner protectionTierSpinner = new JSpinner(new SpinnerNumberModel(2, 0, 6, 1));
    private final JCheckBox highDamageTierCheck = new JCheckBox("highDamageTierResistant");
    private final JSpinner relLossLowSpinner = createDoubleSpinner(0.03, 0.0, 1.0, 0.005);
    private final JSpinner relLossHighSpinner = createDoubleSpinner(0.15, 0.0, 1.0, 0.01);
    private final JSpinner flatLossLowSpinner = createDoubleSpinner(0.10, 0.0, 5.0, 0.05);
    private final JSpinner flatLossHighSpinner = createDoubleSpinner(0.20, 0.0, 5.0, 0.05);

    // Stat Modifiers
    private final JCheckBox statModEnabledCheck = new JCheckBox(
            I18n.pick("Включить модификаторы статов (attributes.statModifiers)", "Enable Stat Modifiers (attributes.statModifiers)")
    );
    private final JSpinner walkSpeedSpinner = createDoubleSpinner(0.0, -1.0, 1.0, 0.01);
    private final JSpinner rangedAccSpinner = createDoubleSpinner(0.0, -1.0, 1.0, 0.01);
    private final JSpinner rangedSpeedSpinner = createDoubleSpinner(0.0, -1.0, 1.0, 0.01);
    private final JSpinner healingEffSpinner = createDoubleSpinner(0.0, -1.0, 1.0, 0.01);
    private final JSpinner hungerRateSpinner = createDoubleSpinner(0.0, -1.0, 2.0, 0.01);

    // Attachable to Entity
    private final JComboBox<String> attachCategoryCombo = new JComboBox<>(ATTACHABLE_CATEGORIES);
    private final JTextField attachTexPrefixField = new JTextField(24);
    private final JTextField attachDisableElemsField = new JTextField(28);
    private final JTextField attachKeepElemsField = new JTextField(28);

    // ===== Sub-tab 1: *ByType Variant Matrix Controls =====
    private JPanel variantMatrixPanel;
    private final Map<String, Map<String, JsonElement>> byTypeMaps = new LinkedHashMap<>();
    private final Set<String> removedByTypeProps = new LinkedHashSet<>();
    private String activeByTypeProperty = "durabilityByType";
    private boolean switchingProperty;

    private final DefaultComboBoxModel<String> propertyComboModel = new DefaultComboBoxModel<>();
    private final JComboBox<String> propertyCombo = new JComboBox<>(propertyComboModel);

    private final DefaultTableModel rulesModel = new DefaultTableModel(
            new Object[]{
                    I18n.pick("Паттерн варианта (Pattern)", "Variant Pattern"),
                    I18n.pick("Значение (JSON / строка)", "Value (JSON / String)")
            }, 0
    );
    private final JTable rulesTable = new JTable(rulesModel);

    private final DefaultTableModel previewModel = new DefaultTableModel(
            new Object[]{
                    I18n.pick("Код варианта", "Variant Code"),
                    I18n.pick("Совпавшее правило", "Matched Rule"),
                    I18n.pick("Вычисленное значение", "Resolved Value")
            }, 0
    ) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final JTable previewTable = new JTable(previewModel);
    private final JLabel previewCountLabel = new JLabel(" ");

    private final JTextArea allowedVariantsArea = new JTextArea(4, 24);
    private final JTextArea skipVariantsArea = new JTextArea(4, 24);

    public WearableVariantTab(Runnable onModified) {
        this.onModified = onModified;
        setLayout(new BorderLayout(6, 6));
        setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));

        subTabs.addTab(
                I18n.pick("Одежда и Броня", "Wearable & Armor"),
                buildWearableSubTab()
        );
        subTabs.addTab(
                I18n.pick("Матрица *ByType и Варианты", "*ByType Matrix"),
                buildVariantMatrixSubTab()
        );
        subTabs.addChangeListener(e -> {
            if (!loading && subTabs.getSelectedIndex() == 1) {
                refreshVariantPreview();
            }
        });

        add(subTabs, BorderLayout.CENTER);
        updateEnableStates();
        populatePropertyCombo(List.of());
    }

    // =========================================================================
    // Public Integration API
    // =========================================================================

    public void selectSubTab(int index) {
        if (index >= 0 && index < subTabs.getTabCount()) {
            subTabs.setSelectedIndex(index);
        }
    }

    public JComponent getWearablePanel() {
        return wearablePanel;
    }

    public JComponent getArmorStatsPanel() {
        return armorStatsPanel;
    }

    public JComponent getVariantMatrixPanel() {
        return variantMatrixPanel;
    }

    public JComponent getSubTabsComponent() {
        return subTabs;
    }

    public void refreshPreview() {
        refreshVariantPreview();
    }

    public void loadFrom(ItemDocument doc) {
        loading = true;
        try {
            currentDoc = doc;
            JsonObject root = doc != null ? doc.getRoot() : new JsonObject();
            Integer loadedStorageFlags = doc != null ? doc.getStorageFlags() : null;
            storageFlagsUserTouched = false;

            // Sub-tab 0: Wearable & Clothing
            wearableBehaviorCheck.setSelected(VariantMatrixHelper.isWearable(root));
            heldBagBehaviorCheck.setSelected(VariantMatrixHelper.isHeldBag(root));
            wearableAttachmentCheck.setSelected(VariantMatrixHelper.isWearableAttachment(root));
            visibleDamageEffectCheck.setSelected(VariantMatrixHelper.isVisibleDamageEffect(root));
            storageFlags128Check.setSelected(Integer.valueOf(128).equals(loadedStorageFlags));

            clothesCategoryCombo.setSelectedItem(VariantMatrixHelper.getClothesCategory(root));
            Double warmth = VariantMatrixHelper.getWarmth(root);
            warmthEnabledCheck.setSelected(warmth != null);
            setSpinnerClamped(warmthSpinner, warmth != null ? warmth : 0.0);
            footStepSoundCombo.setSelectedItem(VariantMatrixHelper.getFootStepSound(root));
            setIntSpinnerClamped(backpackSlotsSpinner, VariantMatrixHelper.getBackpackQuantitySlots(root));

            // Protection Modifiers
            VariantMatrixHelper.ProtectionModifiers pm = VariantMatrixHelper.getProtectionModifiers(root);
            protectionEnabledCheck.setSelected(pm != null);
            if (pm != null) {
                setSpinnerClamped(relProtectionSpinner, pm.relativeProtection());
                setSpinnerClamped(flatDamageRedSpinner, pm.flatDamageReduction());
                setIntSpinnerClamped(protectionTierSpinner, pm.protectionTier());
                highDamageTierCheck.setSelected(pm.highDamageTierResistant());
                double[] rl = pm.perTierRelativeProtectionLoss();
                double[] fl = pm.perTierFlatDamageReductionLoss();
                setSpinnerClamped(relLossLowSpinner, rl != null && rl.length >= 2 ? rl[0] : 0.03);
                setSpinnerClamped(relLossHighSpinner, rl != null && rl.length >= 2 ? rl[1] : 0.15);
                setSpinnerClamped(flatLossLowSpinner, fl != null && fl.length >= 2 ? fl[0] : 0.10);
                setSpinnerClamped(flatLossHighSpinner, fl != null && fl.length >= 2 ? fl[1] : 0.20);
            } else {
                VariantMatrixHelper.ProtectionModifiers def = VariantMatrixHelper.ProtectionModifiers.defaultArmor();
                setSpinnerClamped(relProtectionSpinner, def.relativeProtection());
                setSpinnerClamped(flatDamageRedSpinner, def.flatDamageReduction());
                setIntSpinnerClamped(protectionTierSpinner, def.protectionTier());
                highDamageTierCheck.setSelected(def.highDamageTierResistant());
                setSpinnerClamped(relLossLowSpinner, def.perTierRelativeProtectionLoss()[0]);
                setSpinnerClamped(relLossHighSpinner, def.perTierRelativeProtectionLoss()[1]);
                setSpinnerClamped(flatLossLowSpinner, def.perTierFlatDamageReductionLoss()[0]);
                setSpinnerClamped(flatLossHighSpinner, def.perTierFlatDamageReductionLoss()[1]);
            }

            // Stat Modifiers
            VariantMatrixHelper.StatModifiers sm = VariantMatrixHelper.getStatModifiers(root);
            statModEnabledCheck.setSelected(sm != null);
            if (sm != null) {
                setSpinnerClamped(walkSpeedSpinner, sm.walkSpeed());
                setSpinnerClamped(rangedAccSpinner, sm.rangedWeaponsAcc());
                setSpinnerClamped(rangedSpeedSpinner, sm.rangedWeaponsSpeed());
                setSpinnerClamped(healingEffSpinner, sm.healingeffectivness());
                setSpinnerClamped(hungerRateSpinner, sm.hungerrate());
            } else {
                setSpinnerClamped(walkSpeedSpinner, 0.0);
                setSpinnerClamped(rangedAccSpinner, 0.0);
                setSpinnerClamped(rangedSpeedSpinner, 0.0);
                setSpinnerClamped(healingEffSpinner, 0.0);
                setSpinnerClamped(hungerRateSpinner, 0.0);
            }

            // Attachable to Entity
            VariantMatrixHelper.AttachableSpec att = VariantMatrixHelper.getAttachableToEntity(root);
            attachCategoryCombo.setSelectedItem(att.categoryCode());
            attachTexPrefixField.setText(att.texturePrefixCode());
            attachDisableElemsField.setText(VariantMatrixHelper.formatCommaList(att.disableElements()));
            attachKeepElemsField.setText(VariantMatrixHelper.formatCommaList(att.keepElements()));

            // Sub-tab 1: *ByType Matrix & Variants
            byTypeMaps.clear();
            removedByTypeProps.clear();
            List<String> existingByType = VariantMatrixHelper.listByTypeProperties(root);
            for (String prop : existingByType) {
                byTypeMaps.put(prop, VariantMatrixHelper.getByTypeMap(root, prop));
            }
            populatePropertyCombo(existingByType);

            String initialProp = !existingByType.isEmpty()
                    ? existingByType.get(0)
                    : (propertyComboModel.getSize() > 0 ? propertyComboModel.getElementAt(0) : "durabilityByType");
            activeByTypeProperty = initialProp;
            switchingProperty = true;
            try {
                propertyCombo.setSelectedItem(activeByTypeProperty);
                loadRulesTableFor(activeByTypeProperty);
            } finally {
                switchingProperty = false;
            }

            allowedVariantsArea.setText(joinLines(VariantMatrixHelper.getAllowedVariants(root)));
            allowedVariantsArea.setCaretPosition(0);
            skipVariantsArea.setText(joinLines(VariantMatrixHelper.getSkipVariants(root)));
            skipVariantsArea.setCaretPosition(0);

            updateEnableStates();
            refreshVariantPreview();
        } finally {
            loading = false;
        }
    }

    public void applyTo(ItemDocument doc) {
        if (doc == null) {
            return;
        }
        commitAllSpinners();
        if (rulesTable.isEditing() && rulesTable.getCellEditor() != null) {
            rulesTable.getCellEditor().stopCellEditing();
        }
        syncActivePropertyFromCombo();
        flushActivePropertyTable();

        currentDoc = doc;
        JsonObject root = doc.getRoot();

        // Behaviors
        VariantMatrixHelper.setWearable(root, wearableBehaviorCheck.isSelected(), false);
        VariantMatrixHelper.setHeldBag(root, heldBagBehaviorCheck.isSelected());

        // storageFlags (respects edits made in ItemGeneralTab unless user explicitly changed it here)
        if (storageFlagsUserTouched) {
            if (storageFlags128Check.isSelected()) {
                doc.setStorageFlags(128);
            } else if (heldBagBehaviorCheck.isSelected() && doc.getStorageFlags() == null) {
                doc.setStorageFlags(2);
            } else if (Integer.valueOf(128).equals(doc.getStorageFlags())) {
                doc.setStorageFlags(null);
            }
        } else if (storageFlags128Check.isSelected() && doc.getStorageFlags() == null) {
            doc.setStorageFlags(128);
        }

        // Wearable attributes
        VariantMatrixHelper.setWearableAttachment(root, wearableAttachmentCheck.isSelected());
        VariantMatrixHelper.setVisibleDamageEffect(root, visibleDamageEffectCheck.isSelected());
        VariantMatrixHelper.setClothesCategory(root, comboText(clothesCategoryCombo));
        VariantMatrixHelper.setWarmth(
                root,
                warmthEnabledCheck.isSelected() ? ((Number) warmthSpinner.getValue()).doubleValue() : null
        );
        VariantMatrixHelper.setFootStepSound(root, comboText(footStepSoundCombo));
        VariantMatrixHelper.setBackpackQuantitySlots(root, ((Number) backpackSlotsSpinner.getValue()).intValue());

        // Protection Modifiers
        if (protectionEnabledCheck.isSelected()) {
            VariantMatrixHelper.ProtectionModifiers pm = new VariantMatrixHelper.ProtectionModifiers(
                    ((Number) relProtectionSpinner.getValue()).doubleValue(),
                    ((Number) flatDamageRedSpinner.getValue()).doubleValue(),
                    ((Number) protectionTierSpinner.getValue()).intValue(),
                    highDamageTierCheck.isSelected(),
                    new double[]{
                            ((Number) relLossLowSpinner.getValue()).doubleValue(),
                            ((Number) relLossHighSpinner.getValue()).doubleValue()
                    },
                    new double[]{
                            ((Number) flatLossLowSpinner.getValue()).doubleValue(),
                            ((Number) flatLossHighSpinner.getValue()).doubleValue()
                    }
            );
            VariantMatrixHelper.setProtectionModifiers(root, pm);
        } else {
            VariantMatrixHelper.setProtectionModifiers(root, null);
        }

        // Stat Modifiers
        if (statModEnabledCheck.isSelected()) {
            VariantMatrixHelper.StatModifiers sm = new VariantMatrixHelper.StatModifiers(
                    ((Number) walkSpeedSpinner.getValue()).doubleValue(),
                    ((Number) rangedAccSpinner.getValue()).doubleValue(),
                    ((Number) rangedSpeedSpinner.getValue()).doubleValue(),
                    ((Number) healingEffSpinner.getValue()).doubleValue(),
                    ((Number) hungerRateSpinner.getValue()).doubleValue()
            );
            VariantMatrixHelper.setStatModifiers(root, sm);
        } else {
            VariantMatrixHelper.setStatModifiers(root, null);
        }

        // Attachable to Entity
        VariantMatrixHelper.AttachableSpec att = new VariantMatrixHelper.AttachableSpec(
                comboText(attachCategoryCombo),
                attachTexPrefixField.getText().trim(),
                VariantMatrixHelper.parseCommaList(attachDisableElemsField.getText()),
                VariantMatrixHelper.parseCommaList(attachKeepElemsField.getText())
        );
        VariantMatrixHelper.setAttachableToEntity(root, att);

        // allowedVariants & skipVariants
        VariantMatrixHelper.setAllowedVariants(root, parseLines(allowedVariantsArea.getText()));
        VariantMatrixHelper.setSkipVariants(root, parseLines(skipVariantsArea.getText()));

        // *ByType maps (apply removals first, then active maps)
        for (String removed : removedByTypeProps) {
            if (!byTypeMaps.containsKey(removed)) {
                VariantMatrixHelper.setByTypeMap(root, removed, Map.of());
            }
        }
        for (Map.Entry<String, Map<String, JsonElement>> entry : byTypeMaps.entrySet()) {
            VariantMatrixHelper.setByTypeMap(root, entry.getKey(), entry.getValue());
        }
    }

    // =========================================================================
    // Sub-tab 0 Builder: Wearable & Armor
    // =========================================================================

    private JComponent buildWearableSubTab() {
        JPanel container = new JPanel();
        container.setLayout(new BoxLayout(container, BoxLayout.Y_AXIS));
        container.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 8));

        // Quick Presets Bar
        JPanel presetBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        presetBar.setBorder(BorderFactory.createTitledBorder(I18n.pick("Быстрые пресеты", "Quick Presets")));
        JButton clothingPresetBtn = new JButton(I18n.pick("Одежда (Рубаха/Плащ)", "Clothing (Shirt/Cloak)"));
        JButton armorPresetBtn = new JButton(I18n.pick("Броня (Кираса/Шлем)", "Armor (Chest/Helm)"));
        JButton backpackPresetBtn = new JButton(I18n.pick("Рюкзак / Сумка", "Backpack / Bag"));
        VsTheme.styleAccentButton(clothingPresetBtn);
        VsTheme.styleAccentButton(armorPresetBtn);
        presetBar.add(clothingPresetBtn);
        presetBar.add(armorPresetBtn);
        presetBar.add(backpackPresetBtn);
        presetBar.setAlignmentX(Component.LEFT_ALIGNMENT);
        container.add(presetBar);
        container.add(Box.createVerticalStrut(6));

        // Section 1: Wearable & Clothing
        wearablePanel = new JPanel(new GridBagLayout());
        wearablePanel.setBorder(BorderFactory.createTitledBorder(I18n.pick("Одежда и ношение (Wearable / Clothing)", "Wearable & Clothing")));
        wearablePanel.setAlignmentX(Component.LEFT_ALIGNMENT);

        clothesCategoryCombo.setEditable(true);
        footStepSoundCombo.setEditable(true);

        GridBagConstraints g = gbc();

        JPanel flagsRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        flagsRow.add(wearableBehaviorCheck);
        flagsRow.add(heldBagBehaviorCheck);
        flagsRow.add(wearableAttachmentCheck);
        flagsRow.add(visibleDamageEffectCheck);
        flagsRow.add(storageFlags128Check);
        g.gridx = 0;
        g.gridy = 0;
        g.gridwidth = 4;
        g.weightx = 1.0;
        wearablePanel.add(flagsRow, g);
        g.gridwidth = 1;

        addPairRow(wearablePanel, g, 1,
                I18n.pick("Слот (clothescategory):", "Clothes Category:"), clothesCategoryCombo,
                I18n.pick("Звук шагов (footStepSound):", "Footstep Sound:"), footStepSoundCombo);

        JPanel warmthPair = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        warmthPair.add(warmthEnabledCheck);
        warmthPair.add(warmthSpinner);
        addPairRow(wearablePanel, g, 2,
                I18n.pick("Утепление:", "Warmth:"), warmthPair,
                I18n.pick("Слоты рюкзака (backpack.quantitySlots, 0 = нет):", "Backpack Slots (0 = off):"), backpackSlotsSpinner);

        container.add(wearablePanel);
        container.add(Box.createVerticalStrut(6));

        // Sections 2-4 wrapped together as armorStatsPanel for tutorial spotlight
        armorStatsPanel = new JPanel();
        armorStatsPanel.setLayout(new BoxLayout(armorStatsPanel, BoxLayout.Y_AXIS));
        armorStatsPanel.setOpaque(false);
        armorStatsPanel.setAlignmentX(Component.LEFT_ALIGNMENT);

        // Section 2: Protection Modifiers
        JPanel protPanel = new JPanel(new GridBagLayout());
        protPanel.setBorder(BorderFactory.createTitledBorder(I18n.pick("Защита брони (protectionModifiers)", "Armor Protection (protectionModifiers)")));
        protPanel.setAlignmentX(Component.LEFT_ALIGNMENT);
        GridBagConstraints pg = gbc();

        pg.gridx = 0;
        pg.gridy = 0;
        pg.gridwidth = 4;
        pg.weightx = 1.0;
        protPanel.add(protectionEnabledCheck, pg);
        pg.gridwidth = 1;

        addPairRow(protPanel, pg, 1,
                "relativeProtection (0..1):", relProtectionSpinner,
                "flatDamageReduction:", flatDamageRedSpinner);
        addPairRow(protPanel, pg, 2,
                "protectionTier (0..6):", protectionTierSpinner,
                "", highDamageTierCheck);

        JPanel relLossPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        relLossPanel.add(new JLabel("low:"));
        relLossPanel.add(relLossLowSpinner);
        relLossPanel.add(new JLabel("high:"));
        relLossPanel.add(relLossHighSpinner);

        JPanel flatLossPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        flatLossPanel.add(new JLabel("low:"));
        flatLossPanel.add(flatLossLowSpinner);
        flatLossPanel.add(new JLabel("high:"));
        flatLossPanel.add(flatLossHighSpinner);

        addPairRow(protPanel, pg, 3,
                "perTierRelativeProtectionLoss:", relLossPanel,
                "perTierFlatDamageReductionLoss:", flatLossPanel);

        armorStatsPanel.add(protPanel);
        armorStatsPanel.add(Box.createVerticalStrut(6));

        // Section 3: Stat Modifiers
        JPanel statPanel = new JPanel(new GridBagLayout());
        statPanel.setBorder(BorderFactory.createTitledBorder(I18n.pick("Штрафы / бонусы брони (statModifiers)", "Armor Stat Modifiers (statModifiers)")));
        statPanel.setAlignmentX(Component.LEFT_ALIGNMENT);
        GridBagConstraints sg = gbc();

        sg.gridx = 0;
        sg.gridy = 0;
        sg.gridwidth = 4;
        sg.weightx = 1.0;
        statPanel.add(statModEnabledCheck, sg);
        sg.gridwidth = 1;

        addPairRow(statPanel, sg, 1,
                "walkSpeed:", walkSpeedSpinner,
                "hungerrate:", hungerRateSpinner);
        addPairRow(statPanel, sg, 2,
                "rangedWeaponsAcc:", rangedAccSpinner,
                "rangedWeaponsSpeed:", rangedSpeedSpinner);
        addSingleRow(statPanel, sg, 3, "healingeffectivness:", healingEffSpinner);

        armorStatsPanel.add(statPanel);
        armorStatsPanel.add(Box.createVerticalStrut(6));

        // Section 4: Attachable to Entity
        JPanel attachPanel = new JPanel(new GridBagLayout());
        attachPanel.setBorder(BorderFactory.createTitledBorder(I18n.pick("Крепление к модели игрока (attachableToEntity)", "Entity Attachment (attachableToEntity)")));
        attachPanel.setAlignmentX(Component.LEFT_ALIGNMENT);
        attachCategoryCombo.setEditable(true);
        GridBagConstraints ag = gbc();

        addPairRow(attachPanel, ag, 0,
                "categoryCode:", attachCategoryCombo,
                "texturePrefixCode:", attachTexPrefixField);
        addSingleRow(attachPanel, ag, 1,
                I18n.pick("disableElements (через запятую):", "disableElements (comma-separated):"), attachDisableElemsField);
        addSingleRow(attachPanel, ag, 2,
                I18n.pick("keepElements (через запятую):", "keepElements (comma-separated):"), attachKeepElemsField);

        armorStatsPanel.add(attachPanel);
        container.add(armorStatsPanel);

        // Wire Presets
        clothingPresetBtn.addActionListener(e -> applyClothingPreset());
        armorPresetBtn.addActionListener(e -> applyArmorPreset());
        backpackPresetBtn.addActionListener(e -> applyBackpackPreset());

        // Wire Wearable Listeners
        wearableBehaviorCheck.addActionListener(e -> {
            if (!loading && wearableBehaviorCheck.isSelected()) {
                if (!storageFlags128Check.isSelected()) {
                    storageFlags128Check.setSelected(true);
                }
                storageFlagsUserTouched = true;
            }
            notifyChanged();
        });
        heldBagBehaviorCheck.addActionListener(e -> notifyChanged());
        wearableAttachmentCheck.addActionListener(e -> notifyChanged());
        visibleDamageEffectCheck.addActionListener(e -> notifyChanged());
        storageFlags128Check.addActionListener(e -> {
            if (!loading) {
                storageFlagsUserTouched = true;
            }
            notifyChanged();
        });

        clothesCategoryCombo.addActionListener(e -> notifyChanged());
        attachEditableComboListener(clothesCategoryCombo, this::notifyChanged);
        footStepSoundCombo.addActionListener(e -> notifyChanged());
        attachEditableComboListener(footStepSoundCombo, this::notifyChanged);

        warmthEnabledCheck.addActionListener(e -> {
            updateEnableStates();
            notifyChanged();
        });
        warmthSpinner.addChangeListener(e -> notifyChanged());
        backpackSlotsSpinner.addChangeListener(e -> notifyChanged());

        protectionEnabledCheck.addActionListener(e -> {
            updateEnableStates();
            notifyChanged();
        });
        relProtectionSpinner.addChangeListener(e -> notifyChanged());
        flatDamageRedSpinner.addChangeListener(e -> notifyChanged());
        protectionTierSpinner.addChangeListener(e -> notifyChanged());
        highDamageTierCheck.addActionListener(e -> notifyChanged());
        relLossLowSpinner.addChangeListener(e -> notifyChanged());
        relLossHighSpinner.addChangeListener(e -> notifyChanged());
        flatLossLowSpinner.addChangeListener(e -> notifyChanged());
        flatLossHighSpinner.addChangeListener(e -> notifyChanged());

        statModEnabledCheck.addActionListener(e -> {
            updateEnableStates();
            notifyChanged();
        });
        walkSpeedSpinner.addChangeListener(e -> notifyChanged());
        rangedAccSpinner.addChangeListener(e -> notifyChanged());
        rangedSpeedSpinner.addChangeListener(e -> notifyChanged());
        healingEffSpinner.addChangeListener(e -> notifyChanged());
        hungerRateSpinner.addChangeListener(e -> notifyChanged());

        attachCategoryCombo.addActionListener(e -> notifyChanged());
        attachEditableComboListener(attachCategoryCombo, this::notifyChanged);
        attachTexPrefixField.getDocument().addDocumentListener(SimpleDocListener.of(this::notifyChanged));
        attachDisableElemsField.getDocument().addDocumentListener(SimpleDocListener.of(this::notifyChanged));
        attachKeepElemsField.getDocument().addDocumentListener(SimpleDocListener.of(this::notifyChanged));

        JScrollPane scroll = new JScrollPane(container);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        return scroll;
    }

    private void applyClothingPreset() {
        loading = true;
        try {
            wearableBehaviorCheck.setSelected(true);
            heldBagBehaviorCheck.setSelected(false);
            storageFlags128Check.setSelected(true);
            storageFlagsUserTouched = true;
            wearableAttachmentCheck.setSelected(true);
            visibleDamageEffectCheck.setSelected(false);
            clothesCategoryCombo.setSelectedItem("upperbody");
            warmthEnabledCheck.setSelected(true);
            setSpinnerClamped(warmthSpinner, 2.0);
            footStepSoundCombo.setSelectedItem("");
            setIntSpinnerClamped(backpackSlotsSpinner, 0);
            protectionEnabledCheck.setSelected(false);
            statModEnabledCheck.setSelected(false);
            attachCategoryCombo.setSelectedItem("");
            updateEnableStates();
        } finally {
            loading = false;
        }
        notifyChanged();
    }

    private void applyArmorPreset() {
        loading = true;
        try {
            wearableBehaviorCheck.setSelected(true);
            heldBagBehaviorCheck.setSelected(false);
            storageFlags128Check.setSelected(true);
            storageFlagsUserTouched = true;
            wearableAttachmentCheck.setSelected(false);
            visibleDamageEffectCheck.setSelected(true);
            clothesCategoryCombo.setSelectedItem("armorbody");
            footStepSoundCombo.setSelectedItem("wearable/plate*");
            setIntSpinnerClamped(backpackSlotsSpinner, 0);

            protectionEnabledCheck.setSelected(true);
            setSpinnerClamped(relProtectionSpinner, 0.84);
            setSpinnerClamped(flatDamageRedSpinner, 1.3);
            setIntSpinnerClamped(protectionTierSpinner, 3);
            highDamageTierCheck.setSelected(true);
            setSpinnerClamped(relLossLowSpinner, 0.03);
            setSpinnerClamped(relLossHighSpinner, 0.15);
            setSpinnerClamped(flatLossLowSpinner, 0.10);
            setSpinnerClamped(flatLossHighSpinner, 0.20);

            statModEnabledCheck.setSelected(true);
            setSpinnerClamped(walkSpeedSpinner, -0.06);
            setSpinnerClamped(rangedAccSpinner, -0.12);
            setSpinnerClamped(rangedSpeedSpinner, -0.15);
            setSpinnerClamped(healingEffSpinner, -0.25);
            setSpinnerClamped(hungerRateSpinner, 0.12);

            attachCategoryCombo.setSelectedItem("armorbody");
            updateEnableStates();
        } finally {
            loading = false;
        }
        notifyChanged();
    }

    private void applyBackpackPreset() {
        loading = true;
        try {
            wearableBehaviorCheck.setSelected(false);
            heldBagBehaviorCheck.setSelected(true);
            storageFlags128Check.setSelected(false);
            storageFlagsUserTouched = true;
            wearableAttachmentCheck.setSelected(true);
            visibleDamageEffectCheck.setSelected(false);
            clothesCategoryCombo.setSelectedItem("");
            warmthEnabledCheck.setSelected(false);
            footStepSoundCombo.setSelectedItem("");
            setIntSpinnerClamped(backpackSlotsSpinner, 6);
            protectionEnabledCheck.setSelected(false);
            statModEnabledCheck.setSelected(false);
            attachCategoryCombo.setSelectedItem("backpack");
            updateEnableStates();
        } finally {
            loading = false;
        }
        notifyChanged();
    }

    private void updateEnableStates() {
        warmthSpinner.setEnabled(warmthEnabledCheck.isSelected());

        boolean protOn = protectionEnabledCheck.isSelected();
        relProtectionSpinner.setEnabled(protOn);
        flatDamageRedSpinner.setEnabled(protOn);
        protectionTierSpinner.setEnabled(protOn);
        highDamageTierCheck.setEnabled(protOn);
        relLossLowSpinner.setEnabled(protOn);
        relLossHighSpinner.setEnabled(protOn);
        flatLossLowSpinner.setEnabled(protOn);
        flatLossHighSpinner.setEnabled(protOn);

        boolean statOn = statModEnabledCheck.isSelected();
        walkSpeedSpinner.setEnabled(statOn);
        rangedAccSpinner.setEnabled(statOn);
        rangedSpeedSpinner.setEnabled(statOn);
        healingEffSpinner.setEnabled(statOn);
        hungerRateSpinner.setEnabled(statOn);
    }

    // =========================================================================
    // Sub-tab 1 Builder: *ByType Matrix & Variants
    // =========================================================================

    private JComponent buildVariantMatrixSubTab() {
        variantMatrixPanel = new JPanel(new BorderLayout(6, 6));
        variantMatrixPanel.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));

        // Top controls bar
        JPanel topBar = new JPanel(new BorderLayout(6, 4));

        JPanel propBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        propBar.add(new JLabel(I18n.pick("Свойство *ByType:", "*ByType Property:")));
        propertyCombo.setEditable(true);
        propertyCombo.setPrototypeDisplayValue("attributes.attachableToEntity.disableElementsByType");
        propBar.add(propertyCombo);

        JButton addRuleBtn = new JButton(I18n.pick("+ Правило", "+ Add Rule"));
        JButton remRuleBtn = new JButton(I18n.pick("- Удалить", "- Remove"));
        JButton upBtn = new JButton("↑");
        JButton downBtn = new JButton("↓");
        JButton genFromVariantsBtn = new JButton(I18n.pick("Сгенерировать из вариантов", "Generate from Variants"));
        JButton deletePropBtn = new JButton(I18n.pick("Удалить свойство *ByType", "Delete *ByType Property"));
        VsTheme.styleAccentButton(genFromVariantsBtn);

        JPanel btnBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        btnBar.add(addRuleBtn);
        btnBar.add(remRuleBtn);
        btnBar.add(upBtn);
        btnBar.add(downBtn);
        btnBar.add(Box.createHorizontalStrut(6));
        btnBar.add(genFromVariantsBtn);
        btnBar.add(deletePropBtn);

        topBar.add(propBar, BorderLayout.NORTH);
        topBar.add(btnBar, BorderLayout.SOUTH);
        variantMatrixPanel.add(topBar, BorderLayout.NORTH);

        // Rules Table
        JPanel rulesSection = new JPanel(new BorderLayout(4, 4));
        rulesSection.setBorder(BorderFactory.createTitledBorder(
                I18n.pick("Правила *ByType (порядок имеет значение — срабатывает первое совпадение!)",
                        "*ByType Rules (Order Matters — First Match Wins!)")
        ));
        rulesTable.setRowHeight(24);
        rulesTable.getColumnModel().getColumn(0).setPreferredWidth(220);
        rulesTable.getColumnModel().getColumn(1).setPreferredWidth(380);
        JScrollPane rulesScroll = new JScrollPane(rulesTable);
        rulesScroll.setPreferredSize(new Dimension(560, 175));
        rulesSection.add(rulesScroll, BorderLayout.CENTER);

        // Bottom: Preview (left) + allowedVariants / skipVariants (right)
        JPanel previewSection = new JPanel(new BorderLayout(4, 4));
        previewSection.setBorder(BorderFactory.createTitledBorder(
                I18n.pick("Превью раскрытых вариантов (expandVariants → resolveByTypeValue)",
                        "Expanded Variants Preview (expandVariants → resolveByTypeValue)")
        ));
        previewTable.setRowHeight(22);
        JScrollPane previewScroll = new JScrollPane(previewTable);
        previewScroll.setPreferredSize(new Dimension(380, 160));
        previewSection.add(previewScroll, BorderLayout.CENTER);
        previewCountLabel.setForeground(VsTheme.TEXT_MUTED);
        previewSection.add(previewCountLabel, BorderLayout.SOUTH);

        JPanel filtersSection = new JPanel(new GridLayout(2, 1, 4, 6));
        filtersSection.setBorder(BorderFactory.createTitledBorder(
                I18n.pick("Фильтры вариантов (по строкам, поддержка * и @regex)",
                        "Variant Filters (one per line, supports * and @regex)")
        ));

        JPanel allowedPanel = new JPanel(new BorderLayout(2, 2));
        allowedPanel.add(new JLabel("allowedVariants:"), BorderLayout.NORTH);
        allowedVariantsArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        allowedPanel.add(new JScrollPane(allowedVariantsArea), BorderLayout.CENTER);

        JPanel skipPanel = new JPanel(new BorderLayout(2, 2));
        skipPanel.add(new JLabel("skipVariants:"), BorderLayout.NORTH);
        skipVariantsArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        skipPanel.add(new JScrollPane(skipVariantsArea), BorderLayout.CENTER);

        filtersSection.add(allowedPanel);
        filtersSection.add(skipPanel);

        JSplitPane bottomSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, previewSection, filtersSection);
        bottomSplit.setResizeWeight(0.62);

        JSplitPane mainSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, rulesSection, bottomSplit);
        mainSplit.setResizeWeight(0.48);
        variantMatrixPanel.add(mainSplit, BorderLayout.CENTER);

        // Wire Matrix Listeners
        propertyCombo.addActionListener(e -> {
            if (loading || switchingProperty) return;
            String selected = comboText(propertyCombo);
            if (!selected.isEmpty() && !selected.equals(activeByTypeProperty)) {
                switchActiveByTypeProperty(selected);
            }
        });

        rulesModel.addTableModelListener(e -> {
            if (loading || switchingProperty || e.getType() == TableModelEvent.HEADER_ROW) {
                return;
            }
            flushActivePropertyTable();
            refreshVariantPreview();
            notifyChanged();
        });

        addRuleBtn.addActionListener(e -> {
            stopEditing(rulesTable);
            syncActivePropertyFromCombo();
            String defaultVal = suggestDefaultValueForProperty(activeByTypeProperty);
            rulesModel.addRow(new Object[]{"*", defaultVal});
            int last = rulesModel.getRowCount() - 1;
            rulesTable.setRowSelectionInterval(last, last);
            flushActivePropertyTable();
            refreshVariantPreview();
            notifyChanged();
        });

        remRuleBtn.addActionListener(e -> {
            stopEditing(rulesTable);
            int row = rulesTable.getSelectedRow();
            if (row >= 0) {
                rulesModel.removeRow(row);
                flushActivePropertyTable();
                refreshVariantPreview();
                notifyChanged();
            }
        });

        upBtn.addActionListener(e -> moveRuleRow(-1));
        downBtn.addActionListener(e -> moveRuleRow(1));

        genFromVariantsBtn.addActionListener(e -> {
            syncActivePropertyFromCombo();
            generateRulesFromExpandedVariants();
        });

        deletePropBtn.addActionListener(e -> {
            stopEditing(rulesTable);
            syncActivePropertyFromCombo();
            String prop = activeByTypeProperty;
            if (prop == null || prop.isBlank()) return;
            switchingProperty = true;
            try {
                rulesModel.setRowCount(0);
                byTypeMaps.remove(prop);
                removedByTypeProps.add(prop);
            } finally {
                switchingProperty = false;
            }
            refreshVariantPreview();
            notifyChanged();
        });

        Runnable onFilterEdited = () -> {
            if (loading) return;
            refreshVariantPreview();
            notifyChanged();
        };
        allowedVariantsArea.getDocument().addDocumentListener(SimpleDocListener.of(onFilterEdited));
        skipVariantsArea.getDocument().addDocumentListener(SimpleDocListener.of(onFilterEdited));

        return variantMatrixPanel;
    }

    private void populatePropertyCombo(List<String> documentProps) {
        switchingProperty = true;
        try {
            Set<String> all = new LinkedHashSet<>();
            all.addAll(documentProps);
            all.addAll(VariantMatrixHelper.getCommonByTypeProperties());
            propertyComboModel.removeAllElements();
            for (String p : all) {
                propertyComboModel.addElement(p);
            }
        } finally {
            switchingProperty = false;
        }
    }

    private void syncActivePropertyFromCombo() {
        String typed = comboText(propertyCombo);
        if (!typed.isEmpty() && !typed.equals(activeByTypeProperty)) {
            switchActiveByTypeProperty(typed);
        }
    }

    private void switchActiveByTypeProperty(String nextProperty) {
        stopEditing(rulesTable);
        flushActivePropertyTable();
        activeByTypeProperty = nextProperty.trim();
        ensurePropertyInCombo(activeByTypeProperty);
        switchingProperty = true;
        try {
            loadRulesTableFor(activeByTypeProperty);
        } finally {
            switchingProperty = false;
        }
        refreshVariantPreview();
    }

    private void ensurePropertyInCombo(String prop) {
        if (prop == null || prop.isBlank()) return;
        for (int i = 0; i < propertyComboModel.getSize(); i++) {
            if (prop.equals(propertyComboModel.getElementAt(i))) {
                return;
            }
        }
        propertyComboModel.addElement(prop);
    }

    private void loadRulesTableFor(String prop) {
        rulesModel.setRowCount(0);
        Map<String, JsonElement> map = byTypeMaps.get(prop);
        if (map != null) {
            for (Map.Entry<String, JsonElement> entry : map.entrySet()) {
                rulesModel.addRow(new Object[]{
                        entry.getKey(),
                        VariantMatrixHelper.formatValueElement(entry.getValue())
                });
            }
        }
    }

    private void flushActivePropertyTable() {
        String prop = activeByTypeProperty;
        if (prop == null || prop.isBlank()) {
            return;
        }
        Map<String, JsonElement> map = new LinkedHashMap<>();
        for (int r = 0; r < rulesModel.getRowCount(); r++) {
            Object pObj = rulesModel.getValueAt(r, 0);
            Object vObj = rulesModel.getValueAt(r, 1);
            String pat = pObj != null ? pObj.toString().trim() : "";
            if (pat.isEmpty()) continue;
            String rawVal = vObj != null ? vObj.toString() : "";
            map.put(pat, VariantMatrixHelper.parseValueElement(rawVal));
        }
        if (map.isEmpty()) {
            byTypeMaps.remove(prop);
            removedByTypeProps.add(prop);
        } else {
            byTypeMaps.put(prop, map);
            removedByTypeProps.remove(prop);
        }
    }

    private void moveRuleRow(int delta) {
        stopEditing(rulesTable);
        int row = rulesTable.getSelectedRow();
        int target = row + delta;
        if (row < 0 || target < 0 || target >= rulesModel.getRowCount()) {
            return;
        }
        switchingProperty = true;
        try {
            rulesModel.moveRow(row, row, target);
            rulesTable.setRowSelectionInterval(target, target);
        } finally {
            switchingProperty = false;
        }
        flushActivePropertyTable();
        refreshVariantPreview();
        notifyChanged();
    }

    private void generateRulesFromExpandedVariants() {
        stopEditing(rulesTable);
        List<String> variants = computePreviewVariants();
        if (variants.isEmpty()) {
            JOptionPane.showMessageDialog(
                    this,
                    I18n.pick("Нет раскрытых вариантов. Задайте code и variantgroups на вкладке «Основное».",
                            "No expanded variants found. Define code and variantgroups in the General tab first."),
                    I18n.pick("Варианты не найдены", "No Variants"),
                    JOptionPane.INFORMATION_MESSAGE
            );
            return;
        }
        Map<String, JsonElement> existing = byTypeMaps.getOrDefault(activeByTypeProperty, Map.of());
        String defaultVal = suggestDefaultValueForProperty(activeByTypeProperty);
        int limit = Math.min(variants.size(), 100);
        switchingProperty = true;
        try {
            for (int i = 0; i < limit; i++) {
                String variant = variants.get(i);
                if (!existing.containsKey(variant)) {
                    rulesModel.addRow(new Object[]{variant, defaultVal});
                }
            }
        } finally {
            switchingProperty = false;
        }
        flushActivePropertyTable();
        refreshVariantPreview();
        notifyChanged();
    }

    private List<String> computePreviewVariants() {
        JsonObject snapshot = currentDoc != null ? currentDoc.getRoot().deepCopy() : new JsonObject();
        VariantMatrixHelper.setAllowedVariants(snapshot, parseLines(allowedVariantsArea.getText()));
        VariantMatrixHelper.setSkipVariants(snapshot, parseLines(skipVariantsArea.getText()));
        return VariantMatrixHelper.expandVariants(snapshot);
    }

    private void refreshVariantPreview() {
        previewModel.setRowCount(0);
        List<String> variants = computePreviewVariants();
        Map<String, JsonElement> activeMap = byTypeMaps.getOrDefault(activeByTypeProperty, Map.of());

        int matchedCount = 0;
        for (String variant : variants) {
            String matchedPattern = VariantMatrixHelper.resolveByTypePattern(activeMap, variant);
            JsonElement resolved = matchedPattern != null ? activeMap.get(matchedPattern) : null;
            if (matchedPattern != null) {
                matchedCount++;
            }
            previewModel.addRow(new Object[]{
                    variant,
                    matchedPattern != null ? matchedPattern : "—",
                    resolved != null ? VariantMatrixHelper.formatValueElement(resolved) : "—"
            });
        }

        previewCountLabel.setText(I18n.pick(
                "Вариантов: " + variants.size() + " | Совпало с правилами (" + activeByTypeProperty + "): " + matchedCount,
                "Variants: " + variants.size() + " | Matched (" + activeByTypeProperty + "): " + matchedCount
        ));
    }

    private static String suggestDefaultValueForProperty(String prop) {
        if (prop == null) return "";
        String lower = prop.toLowerCase();
        if (lower.contains("durability")) return "250";
        if (lower.contains("warmth")) return "1.5";
        if (lower.contains("attackpower")) return "3.5";
        if (lower.contains("shape")) return "{\"base\": \"item/wearable/custom\"}";
        if (lower.contains("textures")) return "{\"material\": {\"base\": \"block/cloth/linen/plain\"}}";
        if (lower.contains("clothescategory")) return "upperbody";
        if (lower.contains("footstepsound")) return "wearable/leather*";
        if (lower.contains("disableelements") || lower.contains("keepelements")) return "[\"hidehat\"]";
        if (lower.contains("protectionmodifiers")) {
            return "{\"relativeProtection\": 0.8, \"flatDamageReduction\": 1.0, \"protectionTier\": 2}";
        }
        if (lower.contains("statmodifiers")) {
            return "{\"walkSpeed\": -0.05, \"hungerrate\": 0.08}";
        }
        if (lower.contains("transform")) {
            return "{\"translation\": {\"x\": 0, \"y\": 0, \"z\": 0}, \"rotation\": {\"x\": 0, \"y\": 0, \"z\": 0}, \"scale\": 1.0}";
        }
        if (lower.contains("miningspeed")) return "{\"stone\": 3.0}";
        return VariantMatrixHelper.formatValueElement(new JsonPrimitive(""));
    }

    // =========================================================================
    // UI Helpers
    // =========================================================================

    private void notifyChanged() {
        if (!loading && onModified != null) {
            onModified.run();
        }
    }

    private static void attachEditableComboListener(JComboBox<String> combo, Runnable onChange) {
        Component editorComp = combo.getEditor().getEditorComponent();
        if (editorComp instanceof JTextField tf) {
            tf.getDocument().addDocumentListener(SimpleDocListener.of(onChange));
        }
    }

    private static String comboText(JComboBox<String> combo) {
        Object val = combo.isEditable() ? combo.getEditor().getItem() : combo.getSelectedItem();
        return val != null ? val.toString().trim() : "";
    }

    private static void stopEditing(JTable table) {
        if (table.isEditing() && table.getCellEditor() != null) {
            table.getCellEditor().stopCellEditing();
        }
    }

    private static List<String> parseLines(String text) {
        List<String> out = new ArrayList<>();
        if (text == null || text.isBlank()) {
            return out;
        }
        for (String line : text.split("\\R")) {
            String t = line.trim();
            if (!t.isEmpty()) {
                out.add(t);
            }
        }
        return out;
    }

    private static String joinLines(List<String> lines) {
        if (lines == null || lines.isEmpty()) {
            return "";
        }
        return String.join("\n", lines);
    }

    private void commitAllSpinners() {
        commitSpinner(warmthSpinner);
        commitSpinner(backpackSlotsSpinner);
        commitSpinner(relProtectionSpinner);
        commitSpinner(flatDamageRedSpinner);
        commitSpinner(protectionTierSpinner);
        commitSpinner(relLossLowSpinner);
        commitSpinner(relLossHighSpinner);
        commitSpinner(flatLossLowSpinner);
        commitSpinner(flatLossHighSpinner);
        commitSpinner(walkSpeedSpinner);
        commitSpinner(rangedAccSpinner);
        commitSpinner(rangedSpeedSpinner);
        commitSpinner(healingEffSpinner);
        commitSpinner(hungerRateSpinner);
    }

    private static void commitSpinner(JSpinner sp) {
        try {
            sp.commitEdit();
        } catch (java.text.ParseException ignored) {
        }
    }

    private static JSpinner createDoubleSpinner(double val, double min, double max, double step) {
        JSpinner sp = new JSpinner(new SpinnerNumberModel(val, min, max, step));
        sp.setPreferredSize(new Dimension(88, sp.getPreferredSize().height));
        return sp;
    }

    private static void setSpinnerClamped(JSpinner spinner, double value) {
        SpinnerNumberModel model = (SpinnerNumberModel) spinner.getModel();
        double min = ((Number) model.getMinimum()).doubleValue();
        double max = ((Number) model.getMaximum()).doubleValue();
        spinner.setValue(Math.max(min, Math.min(max, value)));
    }

    private static void setIntSpinnerClamped(JSpinner spinner, int value) {
        SpinnerNumberModel model = (SpinnerNumberModel) spinner.getModel();
        int min = ((Number) model.getMinimum()).intValue();
        int max = ((Number) model.getMaximum()).intValue();
        spinner.setValue(Math.max(min, Math.min(max, value)));
    }

    private static GridBagConstraints gbc() {
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(3, 5, 3, 5);
        g.fill = GridBagConstraints.HORIZONTAL;
        g.anchor = GridBagConstraints.WEST;
        return g;
    }

    private static void addPairRow(JPanel panel, GridBagConstraints g, int row,
                                   String l1, Component c1, String l2, Component c2) {
        g.gridy = row;
        g.gridwidth = 1;
        g.gridx = 0;
        g.weightx = 0;
        panel.add(new JLabel(l1), g);
        g.gridx = 1;
        g.weightx = 1.0;
        panel.add(c1, g);
        g.gridx = 2;
        g.weightx = 0;
        panel.add(new JLabel(l2), g);
        g.gridx = 3;
        g.weightx = 1.0;
        panel.add(c2, g);
    }

    private static void addSingleRow(JPanel panel, GridBagConstraints g, int row, String label, Component comp) {
        g.gridy = row;
        g.gridx = 0;
        g.gridwidth = 1;
        g.weightx = 0;
        panel.add(new JLabel(label), g);
        g.gridx = 1;
        g.gridwidth = 3;
        g.weightx = 1.0;
        panel.add(comp, g);
        g.gridwidth = 1;
    }
}
