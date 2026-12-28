package at.vintagestory.modelcreator.modstudio.gui;

import com.formdev.flatlaf.FlatDarkLaf;

import javax.swing.*;
import java.awt.*;

/**
 * Vintage Story-inspired warm charcoal, aged wood & antique brass theme for FlatLaf.
 */
public final class VsTheme {

    public static final Color BG_WINDOW = new Color(0x24, 0x20, 0x1C);
    public static final Color BG_PANEL = new Color(0x2C, 0x27, 0x22);
    public static final Color BG_INPUT = new Color(0x1C, 0x19, 0x16);
    public static final Color BG_BUTTON = new Color(0x38, 0x31, 0x2A);
    public static final Color BG_BUTTON_HOVER = new Color(0x46, 0x3D, 0x34);
    public static final Color BG_SELECTION = new Color(0x5A, 0x43, 0x28);

    public static final Color BORDER = new Color(0x4E, 0x43, 0x38);
    public static final Color ACCENT = new Color(0xCC, 0x93, 0x44);
    public static final Color ACCENT_BRIGHT = new Color(0xE6, 0xB5, 0x67);
    public static final Color ACCENT_BTN_BG = new Color(0x8C, 0x61, 0x29);
    public static final Color ACCENT_BTN_FG = new Color(0xFF, 0xF7, 0xEA);

    public static final Color TEXT_PRIMARY = new Color(0xEF, 0xE6, 0xD8);
    public static final Color TEXT_MUTED = new Color(0xB5, 0xA7, 0x94);

    private VsTheme() {
    }

    public static void install() {
        UIManager.put("Component.arc", 6);
        UIManager.put("Button.arc", 6);
        UIManager.put("TextComponent.arc", 6);
        UIManager.put("TabbedPane.showTabSeparators", true);
        UIManager.put("TabbedPane.tabSeparatorsFullHeight", false);

        // Warm Vintage Story color overrides
        UIManager.put("@background", BG_WINDOW);
        UIManager.put("@foreground", TEXT_PRIMARY);
        UIManager.put("@accentColor", ACCENT);
        UIManager.put("@selectionBackground", BG_SELECTION);
        UIManager.put("@selectionForeground", TEXT_PRIMARY);

        UIManager.put("Panel.background", BG_WINDOW);
        UIManager.put("Panel.foreground", TEXT_PRIMARY);
        UIManager.put("Label.foreground", TEXT_PRIMARY);
        UIManager.put("CheckBox.background", BG_WINDOW);
        UIManager.put("CheckBox.foreground", TEXT_PRIMARY);
        UIManager.put("CheckBox.icon.selectedBackground", ACCENT);
        UIManager.put("CheckBox.icon.checkmarkColor", BG_INPUT);

        UIManager.put("MenuBar.background", BG_PANEL);
        UIManager.put("Menu.background", BG_PANEL);
        UIManager.put("Menu.foreground", TEXT_PRIMARY);
        UIManager.put("MenuItem.background", BG_PANEL);
        UIManager.put("MenuItem.foreground", TEXT_PRIMARY);
        UIManager.put("MenuItem.selectionBackground", BG_SELECTION);
        UIManager.put("PopupMenu.background", BG_PANEL);
        UIManager.put("PopupMenu.borderColor", BORDER);

        UIManager.put("ToolBar.background", BG_PANEL);
        UIManager.put("ToolBar.borderColor", BORDER);

        UIManager.put("Button.background", BG_BUTTON);
        UIManager.put("Button.foreground", TEXT_PRIMARY);
        UIManager.put("Button.hoverBackground", BG_BUTTON_HOVER);
        UIManager.put("Button.focusedBorderColor", ACCENT);
        UIManager.put("Button.borderColor", BORDER);
        UIManager.put("Button.default.background", ACCENT_BTN_BG);
        UIManager.put("Button.default.foreground", ACCENT_BTN_FG);
        UIManager.put("Button.default.borderColor", ACCENT);

        UIManager.put("TextField.background", BG_INPUT);
        UIManager.put("TextField.foreground", TEXT_PRIMARY);
        UIManager.put("TextField.caretForeground", ACCENT_BRIGHT);
        UIManager.put("TextArea.background", BG_INPUT);
        UIManager.put("TextArea.foreground", TEXT_PRIMARY);
        UIManager.put("TextArea.caretForeground", ACCENT_BRIGHT);
        UIManager.put("Spinner.background", BG_INPUT);
        UIManager.put("Spinner.foreground", TEXT_PRIMARY);
        UIManager.put("ComboBox.background", BG_INPUT);
        UIManager.put("ComboBox.foreground", TEXT_PRIMARY);
        UIManager.put("ComboBox.buttonBackground", BG_BUTTON);
        UIManager.put("ComboBox.selectionBackground", BG_SELECTION);

        UIManager.put("Table.background", BG_INPUT);
        UIManager.put("Table.foreground", TEXT_PRIMARY);
        UIManager.put("Table.selectionBackground", BG_SELECTION);
        UIManager.put("Table.selectionForeground", TEXT_PRIMARY);
        UIManager.put("Table.gridColor", new Color(0x36, 0x2F, 0x28));
        UIManager.put("TableHeader.background", BG_PANEL);
        UIManager.put("TableHeader.foreground", ACCENT_BRIGHT);

        UIManager.put("Tree.background", BG_INPUT);
        UIManager.put("Tree.foreground", TEXT_PRIMARY);
        UIManager.put("Tree.selectionBackground", BG_SELECTION);
        UIManager.put("Tree.selectionForeground", TEXT_PRIMARY);

        UIManager.put("TabbedPane.background", BG_PANEL);
        UIManager.put("TabbedPane.foreground", TEXT_MUTED);
        UIManager.put("TabbedPane.selectedForeground", ACCENT_BRIGHT);
        UIManager.put("TabbedPane.underlineColor", ACCENT);
        UIManager.put("TabbedPane.hoverColor", BG_BUTTON);
        UIManager.put("TabbedPane.focusColor", BG_SELECTION);
        UIManager.put("TabbedPane.contentSeparatorColor", BORDER);

        UIManager.put("TitledBorder.titleColor", ACCENT_BRIGHT);
        UIManager.put("Component.borderColor", BORDER);
        UIManager.put("Component.focusedBorderColor", ACCENT);
        UIManager.put("Component.focusColor", new Color(0xCC, 0x93, 0x44, 90));
        UIManager.put("SplitPane.background", BG_WINDOW);
        UIManager.put("ScrollBar.thumb", new Color(0x52, 0x47, 0x3C));
        UIManager.put("ScrollBar.hoverThumbColor", new Color(0x70, 0x5E, 0x4C));
        UIManager.put("ScrollBar.track", BG_INPUT);
        UIManager.put("Slider.thumbColor", ACCENT);
        UIManager.put("Slider.trackValueColor", ACCENT);

        FlatDarkLaf.setup();
    }

    public static void styleAccentButton(JButton btn) {
        btn.setBackground(ACCENT_BTN_BG);
        btn.setForeground(ACCENT_BTN_FG);
        btn.putClientProperty("JButton.buttonType", "roundRect");
    }
}
