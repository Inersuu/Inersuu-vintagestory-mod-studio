package at.vintagestory.modelcreator.modstudio.gui;

import at.vintagestory.modelcreator.modstudio.I18n;
import at.vintagestory.modelcreator.modstudio.catalog.ModAssetCatalog;
import at.vintagestory.modelcreator.modstudio.items.ItemDocument;
import at.vintagestory.modelcreator.modstudio.json.VsJson;
import com.google.gson.JsonObject;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Tab 5: Food & Nutrition, Storage & Transitions (Perish/Dry/Cure/Melt),
 * Combustible / Cooking / Smelting / Firing, and Grinding / Crushing.
 */
public class ItemSurvivalTab extends JPanel {

    private static final String[] FOOD_CATEGORIES = {
            "Vegetable", "Fruit", "Protein", "Grain", "Dairy", "NoNutrition"
    };

    private static final String[] SMELTING_TYPES = {
            "", "smelt", "cook", "bake", "fire", "convert"
    };

    private final Runnable onModified;
    private Consumer<ModAssetCatalog.CatalogEntry> onExternalAssetPicked;
    private boolean loading;

    // Nutrition
    private final JCheckBox enableNutrition = new JCheckBox(I18n.pick("Съедобный предмет (nutritionProps)", "Edible Item (nutritionProps)"));
    private final JSpinner satietySpinner = new JSpinner(new SpinnerNumberModel(150.0, 0.0, 5000.0, 10.0));
    private final JComboBox<String> foodCatCombo = new JComboBox<>(FOOD_CATEGORIES);
    private final JSpinner healthSpinner = new JSpinner(new SpinnerNumberModel(0.0, -20.0, 20.0, 0.5));
    private final JSpinner intoxSpinner = new JSpinner(new SpinnerNumberModel(0.0, 0.0, 2.0, 0.05));

    // Transitions
    private final DefaultTableModel transModel = new DefaultTableModel(
            new Object[]{"Type", "Fresh Hours", "Transition Hours", "Out Type", "Out Code", "Ratio"}, 0
    );
    private final JTable transTable = new JTable(transModel);

    // Combustible / Smelting / Cooking
    private final JCheckBox enableCombustible = new JCheckBox(I18n.pick("Горение / Плавка / Готовка / Обжиг (combustibleProps)", "Fuel / Smelt / Cook / Fire (combustibleProps)"));
    private final JSpinner burnTemp = new JSpinner(new SpinnerNumberModel(0, 0, 3000, 50));
    private final JSpinner burnDur = new JSpinner(new SpinnerNumberModel(0.0, 0.0, 1000.0, 5.0));
    private final JSpinner meltPoint = new JSpinner(new SpinnerNumberModel(0, 0, 3000, 50));
    private final JSpinner meltDur = new JSpinner(new SpinnerNumberModel(0.0, 0.0, 1000.0, 5.0));
    private final JSpinner smeltRatio = new JSpinner(new SpinnerNumberModel(1, 0, 64, 1));
    private final JComboBox<String> smeltTypeCombo = new JComboBox<>(SMELTING_TYPES);
    private final JComboBox<String> smeltOutType = new JComboBox<>(new String[]{"item", "block"});
    private final JTextField smeltOutCode = new JTextField(18);
    private final JCheckBox requiresContainer = new JCheckBox("requiresContainer");

    // Grinding / Crushing
    private final JComboBox<String> grindOutType = new JComboBox<>(new String[]{"item", "block"});
    private final JTextField grindOutCode = new JTextField(16);
    private final JComboBox<String> crushOutType = new JComboBox<>(new String[]{"item", "block"});
    private final JTextField crushOutCode = new JTextField(16);
    private final JSpinner crushHardness = new JSpinner(new SpinnerNumberModel(1, 0, 5, 1));
    private final JSpinner crushQty = new JSpinner(new SpinnerNumberModel(1.0, 0.1, 64.0, 0.5));
    private final JPanel nutPanel;
    private final JPanel transPanel;
    private final JPanel combPanel;
    private final JPanel millPanel;

    public ItemSurvivalTab(Runnable onModified) {
        this.onModified = onModified;
        setLayout(new BorderLayout());

        JPanel content = new JPanel();
        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
        content.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        // 1. Nutrition panel
        nutPanel = new JPanel(new GridBagLayout());
        nutPanel.setBorder(BorderFactory.createTitledBorder(I18n.pick("Питательность (nutritionProps)", "Nutrition")));
        GridBagConstraints g = gbc();
        g.gridwidth = 4;
        nutPanel.add(enableNutrition, g);
        g.gridwidth = 1;
        g.gridy = 1;
        g.gridx = 0; nutPanel.add(new JLabel("Satiety:"), g);
        g.gridx = 1; nutPanel.add(satietySpinner, g);
        g.gridx = 2; nutPanel.add(new JLabel("Category:"), g);
        g.gridx = 3; nutPanel.add(foodCatCombo, g);
        g.gridy = 2;
        g.gridx = 0; nutPanel.add(new JLabel("Health:"), g);
        g.gridx = 1; nutPanel.add(healthSpinner, g);
        g.gridx = 2; nutPanel.add(new JLabel("Intoxication:"), g);
        g.gridx = 3; nutPanel.add(intoxSpinner, g);
        content.add(nutPanel);
        content.add(Box.createVerticalStrut(6));

        // 2. Transitions panel
        transPanel = new JPanel(new BorderLayout(4, 4));
        transPanel.setBorder(BorderFactory.createTitledBorder(I18n.pick("Порча / Сушка / Превращения (transitionableProps)", "Storage Transitions (Perish / Dry / Cure / Melt)")));
        transTable.setRowHeight(24);
        transTable.setPreferredScrollableViewportSize(new Dimension(480, 90));
        transModel.addTableModelListener(e -> notifyChanged());
        transPanel.add(new JScrollPane(transTable), BorderLayout.CENTER);

        JPanel transBtns = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        JButton addPerish = new JButton(I18n.pick("+ Порча (Perish)", "+ Perish"));
        JButton addDry = new JButton(I18n.pick("+ Сушка (Dry)", "+ Dry"));
        JButton addCure = new JButton(I18n.pick("+ Засолка (Cure)", "+ Cure"));
        JButton delTrans = new JButton(I18n.pick("Удалить", "Remove"));
        addPerish.addActionListener(e -> { transModel.addRow(new Object[]{"Perish", 72.0, 24.0, "item", "game:rot", 0.5}); notifyChanged(); });
        addDry.addActionListener(e -> { transModel.addRow(new Object[]{"Dry", 24.0, 48.0, "item", "mymod:dried-item", 1.0}); notifyChanged(); });
        addCure.addActionListener(e -> { transModel.addRow(new Object[]{"Cure", 48.0, 96.0, "item", "mymod:cured-item", 1.0}); notifyChanged(); });
        delTrans.addActionListener(e -> {
            int row = transTable.getSelectedRow();
            if (row >= 0) { transModel.removeRow(row); notifyChanged(); }
        });
        transBtns.add(addPerish);
        transBtns.add(addDry);
        transBtns.add(addCure);
        transBtns.add(delTrans);
        transPanel.add(transBtns, BorderLayout.SOUTH);
        content.add(transPanel);
        content.add(Box.createVerticalStrut(6));

        // 3. Combustible panel
        combPanel = new JPanel(new GridBagLayout());
        combPanel.setBorder(BorderFactory.createTitledBorder(I18n.pick("Термообработка / Печь / Топливо (combustibleProps)", "Combustible / Smelting / Cooking / Firing")));
        GridBagConstraints c = gbc();
        c.gridwidth = 4;
        combPanel.add(enableCombustible, c);
        c.gridwidth = 1;
        c.gridy = 1;
        c.gridx = 0; combPanel.add(new JLabel("Burn Temp (°C):"), c);
        c.gridx = 1; combPanel.add(burnTemp, c);
        c.gridx = 2; combPanel.add(new JLabel("Burn Duration (s):"), c);
        c.gridx = 3; combPanel.add(burnDur, c);
        c.gridy = 2;
        c.gridx = 0; combPanel.add(new JLabel("Melting Point (°C):"), c);
        c.gridx = 1; combPanel.add(meltPoint, c);
        c.gridx = 2; combPanel.add(new JLabel("Melting Duration (s):"), c);
        c.gridx = 3; combPanel.add(meltDur, c);
        c.gridy = 3;
        c.gridx = 0; combPanel.add(new JLabel("Smelting Type:"), c);
        c.gridx = 1; combPanel.add(smeltTypeCombo, c);
        c.gridx = 2; combPanel.add(new JLabel("Smelted Ratio:"), c);
        c.gridx = 3; combPanel.add(smeltRatio, c);
        c.gridy = 4;
        c.gridx = 0; combPanel.add(new JLabel("Result Type:"), c);
        c.gridx = 1; combPanel.add(smeltOutType, c);
        c.gridx = 2; combPanel.add(new JLabel("Result Code:"), c);
        c.gridx = 3; combPanel.add(smeltOutCode, c);
        c.gridy = 5;
        c.gridx = 0; c.gridwidth = 4; combPanel.add(requiresContainer, c);
        content.add(combPanel);
        content.add(Box.createVerticalStrut(6));

        // 4. Grinding & Crushing
        millPanel = new JPanel(new GridBagLayout());
        millPanel.setBorder(BorderFactory.createTitledBorder(I18n.pick("Помол (Жернова) и Дробление (Толчея)", "Grinding (Quern) & Crushing (Pulverizer)")));
        GridBagConstraints m = gbc();
        m.gridy = 0;
        m.gridx = 0; millPanel.add(new JLabel("Quern Output:"), m);
        m.gridx = 1; millPanel.add(grindOutType, m);
        m.gridx = 2; m.gridwidth = 2; millPanel.add(grindOutCode, m);
        m.gridwidth = 1;
        m.gridy = 1;
        m.gridx = 0; millPanel.add(new JLabel("Crushed Output:"), m);
        m.gridx = 1; millPanel.add(crushOutType, m);
        m.gridx = 2; m.gridwidth = 2; millPanel.add(crushOutCode, m);
        m.gridwidth = 1;
        m.gridy = 2;
        m.gridx = 0; millPanel.add(new JLabel("Hardness Tier:"), m);
        m.gridx = 1; millPanel.add(crushHardness, m);
        m.gridx = 2; millPanel.add(new JLabel("Crushed Qty:"), m);
        m.gridx = 3; millPanel.add(crushQty, m);
        content.add(millPanel);

        JScrollPane scroll = new JScrollPane(content);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        add(scroll, BorderLayout.CENTER);

        // Listeners
        enableNutrition.addActionListener(e -> notifyChanged());
        satietySpinner.addChangeListener(e -> notifyChanged());
        foodCatCombo.addActionListener(e -> notifyChanged());
        healthSpinner.addChangeListener(e -> notifyChanged());
        intoxSpinner.addChangeListener(e -> notifyChanged());

        enableCombustible.addActionListener(e -> notifyChanged());
        burnTemp.addChangeListener(e -> notifyChanged());
        burnDur.addChangeListener(e -> notifyChanged());
        meltPoint.addChangeListener(e -> notifyChanged());
        meltDur.addChangeListener(e -> notifyChanged());
        smeltRatio.addChangeListener(e -> notifyChanged());
        smeltTypeCombo.addActionListener(e -> notifyChanged());
        smeltOutType.addActionListener(e -> notifyChanged());
        smeltOutCode.getDocument().addDocumentListener(SimpleDocListener.of(this::notifyChanged));
        requiresContainer.addActionListener(e -> notifyChanged());

        grindOutType.addActionListener(e -> notifyChanged());
        grindOutCode.getDocument().addDocumentListener(SimpleDocListener.of(this::notifyChanged));
        crushOutType.addActionListener(e -> notifyChanged());
        crushOutCode.getDocument().addDocumentListener(SimpleDocListener.of(this::notifyChanged));
        crushHardness.addChangeListener(e -> notifyChanged());
        crushQty.addChangeListener(e -> notifyChanged());

        AssetAutoComplete.attach(smeltOutCode, false, entry -> {
            smeltOutType.setSelectedItem(entry.type());
            notifyChanged();
            if (onExternalAssetPicked != null) onExternalAssetPicked.accept(entry);
        });
        AssetAutoComplete.attach(grindOutCode, false, entry -> {
            grindOutType.setSelectedItem(entry.type());
            notifyChanged();
            if (onExternalAssetPicked != null) onExternalAssetPicked.accept(entry);
        });
        AssetAutoComplete.attach(crushOutCode, false, entry -> {
            crushOutType.setSelectedItem(entry.type());
            notifyChanged();
            if (onExternalAssetPicked != null) onExternalAssetPicked.accept(entry);
        });
    }

    public void setOnExternalAssetPicked(Consumer<ModAssetCatalog.CatalogEntry> callback) {
        this.onExternalAssetPicked = callback;
    }

    public void loadFrom(ItemDocument doc) {
        loading = true;
        try {
            enableNutrition.setSelected(doc.hasNutritionProps());
            satietySpinner.setValue(doc.getSatiety());
            foodCatCombo.setSelectedItem(doc.getFoodCategory());
            healthSpinner.setValue(doc.getNutritionHealth());
            intoxSpinner.setValue(doc.getIntoxication());

            transModel.setRowCount(0);
            for (ItemDocument.TransitionEntry t : doc.getTransitionableProps()) {
                transModel.addRow(new Object[]{
                        t.type(), t.freshHoursAvg(), t.transitionHoursAvg(),
                        t.transitionedType(), t.transitionedCode(), t.transitionRatio()
                });
            }

            JsonObject cp = doc.getCombustibleProps();
            enableCombustible.setSelected(cp != null);
            burnTemp.setValue(VsJson.getInt(cp, "burnTemperature", 0));
            burnDur.setValue(VsJson.getDouble(cp, "burnDuration", 0.0));
            meltPoint.setValue(VsJson.getInt(cp, "meltingPoint", 0));
            meltDur.setValue(VsJson.getDouble(cp, "meltingDuration", 0.0));
            smeltRatio.setValue(VsJson.getInt(cp, "smeltedRatio", 1));
            smeltTypeCombo.setSelectedItem(VsJson.getString(cp, "smeltingType", ""));
            JsonObject smeltedStack = VsJson.getObject(cp, "smeltedStack");
            smeltOutType.setSelectedItem(VsJson.getString(smeltedStack, "type", "item"));
            smeltOutCode.setText(VsJson.getString(smeltedStack, "code", ""));
            requiresContainer.setSelected(VsJson.getBoolean(cp, "requiresContainer", false));

            grindOutType.setSelectedItem(doc.getGrindingOutputType());
            grindOutCode.setText(doc.getGrindingOutputCode());
            crushOutType.setSelectedItem(doc.getCrushingOutputType());
            crushOutCode.setText(doc.getCrushingOutputCode());
            crushHardness.setValue(doc.getCrushingHardnessTier());
            crushQty.setValue(doc.getCrushingQuantity());
        } finally {
            loading = false;
        }
    }

    public void applyTo(ItemDocument doc) {
        if (transTable.isEditing()) {
            transTable.getCellEditor().stopCellEditing();
        }
        doc.setNutritionProps(
                enableNutrition.isSelected(),
                ((Number) satietySpinner.getValue()).doubleValue(),
                String.valueOf(foodCatCombo.getSelectedItem()),
                ((Number) healthSpinner.getValue()).doubleValue(),
                ((Number) intoxSpinner.getValue()).doubleValue()
        );

        List<ItemDocument.TransitionEntry> transitions = new ArrayList<>();
        for (int i = 0; i < transModel.getRowCount(); i++) {
            String type = str(transModel.getValueAt(i, 0));
            double fresh = dbl(transModel.getValueAt(i, 1), 48.0);
            double trans = dbl(transModel.getValueAt(i, 2), 12.0);
            String outType = str(transModel.getValueAt(i, 3));
            String outCode = str(transModel.getValueAt(i, 4));
            double ratio = dbl(transModel.getValueAt(i, 5), 1.0);
            if (!type.isBlank()) {
                transitions.add(new ItemDocument.TransitionEntry(type, fresh, trans, outType, outCode, ratio));
            }
        }
        doc.setTransitionableProps(transitions);

        doc.setCombustibleProps(
                enableCombustible.isSelected(),
                ((Number) burnTemp.getValue()).intValue(),
                ((Number) burnDur.getValue()).doubleValue(),
                ((Number) meltPoint.getValue()).intValue(),
                ((Number) meltDur.getValue()).doubleValue(),
                ((Number) smeltRatio.getValue()).intValue(),
                String.valueOf(smeltTypeCombo.getSelectedItem()),
                String.valueOf(smeltOutType.getSelectedItem()),
                smeltOutCode.getText(),
                requiresContainer.isSelected()
        );

        doc.setGrindingProps(String.valueOf(grindOutType.getSelectedItem()), grindOutCode.getText());
        doc.setCrushingProps(
                String.valueOf(crushOutType.getSelectedItem()),
                crushOutCode.getText(),
                ((Number) crushHardness.getValue()).intValue(),
                ((Number) crushQty.getValue()).doubleValue()
        );
    }

    public JComponent getNutritionComponent() { return nutPanel; }
    public JComponent getTransitionsComponent() { return transPanel; }
    public JComponent getCombustibleComponent() { return combPanel; }
    public JComponent getMillComponent() { return millPanel; }

    private void notifyChanged() {
        if (!loading && onModified != null) {
            onModified.run();
        }
    }

    private static GridBagConstraints gbc() {
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(3, 4, 3, 4);
        g.fill = GridBagConstraints.HORIZONTAL;
        g.anchor = GridBagConstraints.WEST;
        g.weightx = 0.25;
        return g;
    }

    private static String str(Object o) {
        return o == null ? "" : o.toString().trim();
    }

    private static double dbl(Object o, double fallback) {
        if (o == null) return fallback;
        try {
            return Double.parseDouble(o.toString().trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
