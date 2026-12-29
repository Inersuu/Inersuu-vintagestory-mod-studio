package at.vintagestory.modelcreator.modstudio.gui;

import at.vintagestory.modelcreator.modstudio.I18n;
import at.vintagestory.modelcreator.modstudio.catalog.ModAssetCatalog;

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
import java.util.List;
import java.util.function.Consumer;

/**
 * Reusable live autocomplete popup for Vintage Story item/block codes (vanilla + active mod + installed Mods).
 * Supports typing, Up/Down arrows, Enter/Tab selection, and automatic mod dependency callbacks.
 */
public final class AssetAutoComplete {

    private static final int MAX_RESULTS = 0; // 0 = show ALL matching entries via virtualized JList

    private static final class FastCatalogListModel extends AbstractListModel<ModAssetCatalog.CatalogEntry> {
        private List<ModAssetCatalog.CatalogEntry> items = List.of();

        void setItems(List<ModAssetCatalog.CatalogEntry> next) {
            int oldSize = items.size();
            items = next != null ? next : List.of();
            int max = Math.max(oldSize, items.size());
            if (max > 0) {
                fireContentsChanged(this, 0, max - 1);
            }
        }

        @Override
        public int getSize() {
            return items.size();
        }

        @Override
        public ModAssetCatalog.CatalogEntry getElementAt(int index) {
            return items.get(index);
        }
    }

    private AssetAutoComplete() {
    }

    public static void attach(
            JTextField field,
            boolean allowBlockPrefix,
            Consumer<ModAssetCatalog.CatalogEntry> onSelected
    ) {
        JPopupMenu popup = new JPopupMenu();
        popup.setFocusable(false);
        popup.setLayout(new BorderLayout());
        popup.setBorder(BorderFactory.createLineBorder(VsTheme.ACCENT, 1));

        FastCatalogListModel listModel = new FastCatalogListModel();
        JList<ModAssetCatalog.CatalogEntry> list = new JList<>(listModel);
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
            public Component getListCellRendererComponent(JList<?> l, Object value, int index, boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(l, value, index, isSelected, cellHasFocus);
                if (value instanceof ModAssetCatalog.CatalogEntry entry) {
                    setText(entry.formatPopupLabel());
                    setBorder(BorderFactory.createEmptyBorder(2, 8, 2, 8));
                    if (!isSelected) {
                        setBackground(VsTheme.BG_PANEL);
                        setForeground("game".equals(entry.modId()) ? VsTheme.TEXT_PRIMARY : VsTheme.ACCENT_BRIGHT);
                    }
                }
                return this;
            }
        });

        JScrollPane scroll = new JScrollPane(list);
        scroll.setFocusable(false);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setPreferredSize(new Dimension(520, 260));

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
            ModAssetCatalog.CatalogEntry chosen = list.getSelectedValue();
            if (chosen == null) return;
            suppressing[0] = true;
            try {
                field.setText(chosen.formatForField(allowBlockPrefix));
                field.setCaretPosition(field.getText().length());
            } finally {
                suppressing[0] = false;
            }
            popup.setVisible(false);
            if (onSelected != null) {
                onSelected.accept(chosen);
            }
        };

        Runnable refreshPopup = () -> {
            if (suppressing[0] || !field.isShowing() || !field.hasFocus()) {
                return;
            }
            ModAssetCatalog catalog = ModAssetCatalog.getInstance();
            if (!catalog.isLoaded()) {
                catalog.ensureLoadedAsync();
                return;
            }
            String text = field.getText();
            List<ModAssetCatalog.CatalogEntry> hits = catalog.search(text, MAX_RESULTS);
            if (hits.isEmpty()) {
                popup.setVisible(false);
                return;
            }
            listModel.setItems(hits);
            list.setSelectedIndex(0);
            list.ensureIndexIsVisible(0);
            countFooter.setText(I18n.pick("Найдено: ", "Found: ") + hits.size() + " / " + catalog.size());

            int rows = Math.min(11, hits.size());
            int popupW = Math.max(480, Math.min(640, field.getWidth() + 250));
            scroll.setPreferredSize(new Dimension(popupW, rows * 24 + 4));
            popup.pack();
            if (!popup.isVisible()) {
                popup.show(field, 0, field.getHeight());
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
            @Override
            public void insertUpdate(DocumentEvent e) {
                SwingUtilities.invokeLater(refreshPopup);
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                SwingUtilities.invokeLater(refreshPopup);
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                SwingUtilities.invokeLater(refreshPopup);
            }
        });

        field.addFocusListener(new FocusAdapter() {
            @Override
            public void focusGained(FocusEvent e) {
                ModAssetCatalog.getInstance().ensureLoadedAsync();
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
