package at.vintagestory.modelcreator.modstudio.gui;

import at.vintagestory.modelcreator.modstudio.I18n;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/**
 * Reusable live autocomplete popup for structured Vintage Story keys/codes
 * (trait attribute keys, trait codes, character class codes, etc.).
 * Opens on focus (even when empty so users can browse) and flips above the field
 * when near the bottom of the screen.
 */
public final class SuggestionAutoComplete {

    public record Suggestion(String value, String labelRu, String labelEn, String tag, boolean isModEntry) {
        public String displayLabel() {
            StringBuilder sb = new StringBuilder(value);
            String desc = I18n.pick(labelRu == null ? "" : labelRu, labelEn == null ? "" : labelEn);
            if (!desc.isBlank()) {
                sb.append("  —  ").append(desc);
            }
            if (tag != null && !tag.isBlank()) {
                sb.append("  [").append(tag).append("]");
            }
            return sb.toString();
        }

        public String searchBlob() {
            return (value + " " + (labelRu == null ? "" : labelRu) + " "
                    + (labelEn == null ? "" : labelEn) + " " + (tag == null ? "" : tag)).toLowerCase(Locale.ROOT);
        }
    }

    private SuggestionAutoComplete() {
    }

    public static List<Suggestion> filter(List<Suggestion> all, String query) {
        if (all == null || all.isEmpty()) {
            return List.of();
        }
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) {
            return List.copyOf(all);
        }
        String[] tokens = q.split("\\s+");
        List<Suggestion> prefixMatches = new ArrayList<>();
        List<Suggestion> containsMatches = new ArrayList<>();
        for (Suggestion s : all) {
            String blob = s.searchBlob();
            boolean ok = true;
            for (String tok : tokens) {
                if (!blob.contains(tok)) {
                    ok = false;
                    break;
                }
            }
            if (!ok) continue;
            if (s.value().toLowerCase(Locale.ROOT).startsWith(q)) {
                prefixMatches.add(s);
            } else {
                containsMatches.add(s);
            }
        }
        prefixMatches.addAll(containsMatches);
        return prefixMatches;
    }

    public static void attach(JTextField field, Supplier<List<Suggestion>> provider) {
        if (field == null || provider == null) return;

        JPopupMenu popup = new JPopupMenu();
        popup.setFocusable(false);
        popup.setLayout(new BorderLayout());
        popup.setBorder(BorderFactory.createLineBorder(VsTheme.ACCENT, 1));

        DefaultListModel<Suggestion> listModel = new DefaultListModel<>();
        JList<Suggestion> list = new JList<>(listModel);
        list.setFocusable(false);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setFixedCellHeight(24);
        list.setBackground(VsTheme.BG_PANEL);
        list.setForeground(VsTheme.TEXT_PRIMARY);
        list.setSelectionBackground(VsTheme.BG_SELECTION);
        list.setSelectionForeground(VsTheme.ACCENT_BRIGHT);
        list.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        list.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(
                    JList<?> l, Object value, int index, boolean isSelected, boolean cellHasFocus
            ) {
                super.getListCellRendererComponent(l, value, index, isSelected, cellHasFocus);
                if (value instanceof Suggestion s) {
                    setText(s.displayLabel());
                    setBorder(BorderFactory.createEmptyBorder(2, 8, 2, 8));
                    if (!isSelected) {
                        setBackground(VsTheme.BG_PANEL);
                        setForeground(s.isModEntry() ? VsTheme.ACCENT_BRIGHT : VsTheme.TEXT_PRIMARY);
                    }
                }
                return this;
            }
        });

        JScrollPane scroll = new JScrollPane(list);
        scroll.setFocusable(false);
        scroll.setBorder(BorderFactory.createEmptyBorder());

        JLabel countFooter = new JLabel(" ");
        countFooter.setOpaque(true);
        countFooter.setBackground(VsTheme.BG_WINDOW);
        countFooter.setForeground(VsTheme.TEXT_MUTED);
        countFooter.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
        countFooter.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, VsTheme.BORDER),
                BorderFactory.createEmptyBorder(3, 8, 3, 8)
        ));

        popup.add(scroll, BorderLayout.CENTER);
        popup.add(countFooter, BorderLayout.SOUTH);

        final boolean[] suppressing = {false};

        Runnable commitSelection = () -> {
            Suggestion chosen = list.getSelectedValue();
            if (chosen == null) return;
            suppressing[0] = true;
            try {
                field.setText(chosen.value());
                field.setCaretPosition(field.getText().length());
            } finally {
                suppressing[0] = false;
            }
            popup.setVisible(false);
        };

        Runnable refreshPopup = () -> {
            if (suppressing[0] || !field.isShowing() || !field.hasFocus()) {
                return;
            }
            List<Suggestion> all = provider.get();
            List<Suggestion> hits = filter(all, field.getText());
            if (hits.isEmpty()) {
                popup.setVisible(false);
                return;
            }
            listModel.clear();
            for (Suggestion s : hits) {
                listModel.addElement(s);
            }
            list.setSelectedIndex(0);
            list.ensureIndexIsVisible(0);
            countFooter.setText(I18n.pick("Подсказок: ", "Suggestions: ") + hits.size() + " / " + all.size()
                    + I18n.pick("   (↑↓ выбор, Enter применить)", "   (↑↓ select, Enter apply)"));

            int rows = Math.min(10, hits.size());
            int popupW = Math.max(420, Math.min(620, field.getWidth() + 260));
            int listH = rows * 24 + 4;
            scroll.setPreferredSize(new Dimension(popupW, listH));
            popup.pack();

            // Place above field when near the bottom of the screen so it stays fully visible
            int showY = field.getHeight();
            try {
                Point screenPt = field.getLocationOnScreen();
                Rectangle screenBounds = field.getGraphicsConfiguration() != null
                        ? field.getGraphicsConfiguration().getBounds()
                        : new Rectangle(Toolkit.getDefaultToolkit().getScreenSize());
                int popupH = popup.getPreferredSize().height;
                int spaceBelow = (screenBounds.y + screenBounds.height) - (screenPt.y + field.getHeight());
                if (spaceBelow < popupH + 16 && (screenPt.y - screenBounds.y) > popupH + 16) {
                    showY = -popupH;
                }
            } catch (IllegalComponentStateException ignored) {
            }

            if (!popup.isVisible()) {
                popup.show(field, 0, showY);
            } else {
                popup.setVisible(false);
                popup.show(field, 0, showY);
            }
        };

        list.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                int idx = list.locationToIndex(e.getPoint());
                if (idx >= 0) {
                    list.setSelectedIndex(idx);
                    commitSelection.run();
                }
            }
        });

        field.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { SwingUtilities.invokeLater(refreshPopup); }
            @Override public void removeUpdate(DocumentEvent e) { SwingUtilities.invokeLater(refreshPopup); }
            @Override public void changedUpdate(DocumentEvent e) { SwingUtilities.invokeLater(refreshPopup); }
        });

        field.addFocusListener(new FocusAdapter() {
            @Override
            public void focusGained(FocusEvent e) {
                SwingUtilities.invokeLater(refreshPopup);
            }

            @Override
            public void focusLost(FocusEvent e) {
                popup.setVisible(false);
            }
        });

        field.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (!popup.isVisible()) {
                    if (e.getKeyCode() == KeyEvent.VK_DOWN) {
                        refreshPopup.run();
                        e.consume();
                    }
                    return;
                }
                int size = listModel.getSize();
                if (size == 0) return;

                switch (e.getKeyCode()) {
                    case KeyEvent.VK_DOWN -> {
                        int next = Math.min(size - 1, list.getSelectedIndex() + 1);
                        list.setSelectedIndex(next);
                        list.ensureIndexIsVisible(next);
                        e.consume();
                    }
                    case KeyEvent.VK_UP -> {
                        int prev = Math.max(0, list.getSelectedIndex() - 1);
                        list.setSelectedIndex(prev);
                        list.ensureIndexIsVisible(prev);
                        e.consume();
                    }
                    case KeyEvent.VK_ENTER, KeyEvent.VK_TAB -> {
                        commitSelection.run();
                        e.consume();
                    }
                    case KeyEvent.VK_ESCAPE -> {
                        popup.setVisible(false);
                        e.consume();
                    }
                }
            }
        });
    }
}
