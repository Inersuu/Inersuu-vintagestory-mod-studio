package at.vintagestory.modelcreator.modstudio.gui;

import at.vintagestory.modelcreator.modstudio.I18n;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Keyboard-first Quick Jump / Command Palette (Ctrl+K) for VS Mod Studio.
 * Lets users instantly search and jump to any workspace section, tab, sub-tab, or studio action.
 */
public final class CommandPaletteDialog extends JDialog {

    public record CommandItem(String category, String title, String keywords, Runnable action) {
        String searchBlob() {
            return (category + " " + title + " " + keywords).toLowerCase(Locale.ROOT);
        }
    }

    private final List<CommandItem> allItems;
    private final DefaultListModel<CommandItem> listModel = new DefaultListModel<>();
    private final JList<CommandItem> resultList = new JList<>(listModel);
    private final JTextField searchField = new JTextField();

    private CommandPaletteDialog(Window owner, List<CommandItem> items) {
        super(owner, I18n.pick("Быстрый переход (Ctrl+K)", "Quick Jump (Ctrl+K)"), ModalityType.APPLICATION_MODAL);
        this.allItems = items != null ? List.copyOf(items) : List.of();

        setUndecorated(false);
        setSize(520, 400);
        setLocationRelativeTo(owner);

        JPanel root = new JPanel(new BorderLayout(0, 8));
        root.setBackground(VsTheme.BG_WINDOW);
        root.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(VsTheme.ACCENT, 1),
                BorderFactory.createEmptyBorder(10, 10, 10, 10)
        ));

        searchField.setFont(searchField.getFont().deriveFont(14f));
        searchField.putClientProperty("JTextField.placeholderText",
                I18n.pick("Введите вкладку, редактор или действие… (Enter — открыть, Esc — закрыть)",
                        "Type a tab, editor, or action… (Enter to open, Esc to close)"));
        searchField.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(VsTheme.ACCENT, 1),
                BorderFactory.createEmptyBorder(6, 10, 6, 10)
        ));
        root.add(searchField, BorderLayout.NORTH);

        resultList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        resultList.setFixedCellHeight(30);
        resultList.setBackground(VsTheme.BG_INPUT);
        resultList.setForeground(VsTheme.TEXT_PRIMARY);
        resultList.setSelectionBackground(VsTheme.BG_SELECTION);
        resultList.setSelectionForeground(VsTheme.ACCENT_BRIGHT);
        resultList.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(
                    JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus
            ) {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                if (value instanceof CommandItem item) {
                    setText("[" + item.category() + "]  " + item.title());
                    setBorder(BorderFactory.createEmptyBorder(3, 10, 3, 10));
                    if (!isSelected) {
                        setBackground(VsTheme.BG_INPUT);
                        setForeground(VsTheme.TEXT_PRIMARY);
                    }
                }
                return this;
            }
        });

        JScrollPane scroll = new JScrollPane(resultList);
        scroll.setBorder(BorderFactory.createLineBorder(VsTheme.BORDER));
        root.add(scroll, BorderLayout.CENTER);

        JLabel hint = new JLabel(I18n.pick(
                "↑↓ выбор  •  Enter открыть  •  Esc закрыть",
                "↑↓ select  •  Enter open  •  Esc close"
        ));
        hint.setForeground(VsTheme.TEXT_MUTED);
        hint.setFont(hint.getFont().deriveFont(11f));
        root.add(hint, BorderLayout.SOUTH);

        setContentPane(root);

        searchField.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { applyFilter(); }
            @Override public void removeUpdate(DocumentEvent e) { applyFilter(); }
            @Override public void changedUpdate(DocumentEvent e) { applyFilter(); }
        });

        KeyAdapter navKeys = new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                int size = listModel.getSize();
                switch (e.getKeyCode()) {
                    case KeyEvent.VK_DOWN -> {
                        if (size > 0) {
                            int next = Math.min(size - 1, resultList.getSelectedIndex() + 1);
                            resultList.setSelectedIndex(next);
                            resultList.ensureIndexIsVisible(next);
                        }
                        e.consume();
                    }
                    case KeyEvent.VK_UP -> {
                        if (size > 0) {
                            int prev = Math.max(0, resultList.getSelectedIndex() - 1);
                            resultList.setSelectedIndex(prev);
                            resultList.ensureIndexIsVisible(prev);
                        }
                        e.consume();
                    }
                    case KeyEvent.VK_ENTER -> {
                        executeSelected();
                        e.consume();
                    }
                    case KeyEvent.VK_ESCAPE -> {
                        dispose();
                        e.consume();
                    }
                }
            }
        };
        searchField.addKeyListener(navKeys);
        resultList.addKeyListener(navKeys);
        resultList.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() >= 1 && SwingUtilities.isLeftMouseButton(e)) {
                    int idx = resultList.locationToIndex(e.getPoint());
                    if (idx >= 0) {
                        resultList.setSelectedIndex(idx);
                        executeSelected();
                    }
                }
            }
        });

        root.registerKeyboardAction(e -> dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW);

        applyFilter();
    }

    private void applyFilter() {
        String q = searchField.getText() == null ? "" : searchField.getText().trim().toLowerCase(Locale.ROOT);
        String[] tokens = q.isEmpty() ? new String[0] : q.split("\\s+");

        List<CommandItem> matches = new ArrayList<>();
        for (CommandItem item : allItems) {
            if (tokens.length == 0) {
                matches.add(item);
                continue;
            }
            String blob = item.searchBlob();
            boolean ok = true;
            for (String tok : tokens) {
                if (!blob.contains(tok)) {
                    ok = false;
                    break;
                }
            }
            if (ok) {
                matches.add(item);
            }
        }

        listModel.clear();
        for (CommandItem m : matches) {
            listModel.addElement(m);
        }
        if (!matches.isEmpty()) {
            resultList.setSelectedIndex(0);
            resultList.ensureIndexIsVisible(0);
        }
    }

    private void executeSelected() {
        CommandItem chosen = resultList.getSelectedValue();
        dispose();
        if (chosen != null && chosen.action() != null) {
            SwingUtilities.invokeLater(chosen.action());
        }
    }

    public static void showDialog(Component owner, List<CommandItem> items) {
        Window win = owner instanceof Window w ? w : SwingUtilities.getWindowAncestor(owner);
        CommandPaletteDialog dlg = new CommandPaletteDialog(win, items);
        SwingUtilities.invokeLater(dlg.searchField::requestFocusInWindow);
        dlg.setVisible(true);
    }
}
