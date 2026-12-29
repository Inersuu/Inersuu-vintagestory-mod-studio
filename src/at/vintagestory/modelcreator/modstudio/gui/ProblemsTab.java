package at.vintagestory.modelcreator.modstudio.gui;

import at.vintagestory.modelcreator.modstudio.I18n;
import at.vintagestory.modelcreator.modstudio.items.ModValidator;

import javax.swing.*;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.util.List;

/**
 * Tab 11: Displays validation errors, warnings, and missing translations across the mod workspace.
 */
public class ProblemsTab extends JPanel {

    private final DefaultTableModel model = new DefaultTableModel(
            new Object[]{
                    I18n.pick("Уровень", "Severity"),
                    I18n.pick("Категория", "Category"),
                    I18n.pick("Файл", "File"),
                    I18n.pick("Сообщение", "Message")
            }, 0
    ) {
        @Override
        public boolean isCellEditable(int row, int col) {
            return false;
        }
    };

    private final JLabel summaryLabel = new JLabel(I18n.pick("Нажмите «Проверить мод» для валидации.", "Click 'Validate Mod' to check the workspace."));
    private final JScrollPane problemsScroll;

    public ProblemsTab(Runnable onRunValidation) {
        setLayout(new BorderLayout(8, 8));
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        JPanel top = new JPanel(new BorderLayout(8, 0));
        JButton runBtn = new JButton(I18n.t("btn.validate"));
        runBtn.addActionListener(e -> onRunValidation.run());
        top.add(summaryLabel, BorderLayout.CENTER);
        top.add(runBtn, BorderLayout.EAST);
        add(top, BorderLayout.NORTH);

        JTable table = new JTable(model);
        table.setRowHeight(24);
        table.getColumnModel().getColumn(0).setMaxWidth(90);
        table.getColumnModel().getColumn(1).setPreferredWidth(110);
        table.getColumnModel().getColumn(2).setPreferredWidth(220);
        table.getColumnModel().getColumn(3).setPreferredWidth(420);

        table.getColumnModel().getColumn(0).setCellRenderer(new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean foc, int r, int c) {
                Component comp = super.getTableCellRendererComponent(t, v, sel, foc, r, c);
                if (!sel && v != null) {
                    String s = v.toString();
                    if ("ERROR".equals(s)) comp.setForeground(new Color(255, 105, 97));
                    else if ("WARNING".equals(s)) comp.setForeground(new Color(255, 195, 77));
                    else comp.setForeground(new Color(120, 190, 255));
                }
                return comp;
            }
        });

        problemsScroll = new JScrollPane(table);
        add(problemsScroll, BorderLayout.CENTER);
    }

    public JComponent getProblemsTableComponent() {
        return problemsScroll;
    }

    public void setIssues(List<ModValidator.ValidationIssue> issues) {
        model.setRowCount(0);
        int errors = 0, warnings = 0, infos = 0;
        for (ModValidator.ValidationIssue issue : issues) {
            model.addRow(new Object[]{issue.severity().name(), issue.category(), issue.file(), issue.message()});
            switch (issue.severity()) {
                case ERROR -> errors++;
                case WARNING -> warnings++;
                case INFO -> infos++;
            }
        }
        if (issues.isEmpty()) {
            summaryLabel.setText(I18n.pick("Отлично! Ошибок и предупреждений не найдено.", "All good! No errors or warnings found."));
        } else {
            summaryLabel.setText(String.format("Errors: %d | Warnings: %d | Info: %d", errors, warnings, infos));
        }
    }
}
