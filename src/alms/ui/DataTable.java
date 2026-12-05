package alms.ui;

import javax.swing.*;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;

/** Read only data grid with typed rows, status colouring and selection helpers. */
public class DataTable<T> extends JScrollPane {

    public record Col<T>(String name, int width, Function<T, Object> get) {
        public static <T> Col<T> of(String name, Function<T, Object> get) { return new Col<>(name, 0, get); }
        public static <T> Col<T> of(String name, int width, Function<T, Object> get) { return new Col<>(name, width, get); }
    }

    private final List<Col<T>> cols;
    private List<T> rows = new ArrayList<>();
    private final JTable table;

    @SafeVarargs
    public DataTable(Col<T>... columns) {
        this.cols = List.of(columns);
        AbstractTableModel model = new AbstractTableModel() {
            @Override public int getRowCount() { return rows.size(); }
            @Override public int getColumnCount() { return cols.size(); }
            @Override public String getColumnName(int c) { return cols.get(c).name(); }
            @Override public Object getValueAt(int r, int c) { return Objects.toString(cols.get(c).get().apply(rows.get(r)), ""); }
        };
        table = new JTable(model);
        table.setRowHeight(26);
        table.setFillsViewportHeight(true);
        table.setAutoCreateRowSorter(false);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.getTableHeader().setFont(Ui.BOLD);
        table.getTableHeader().setReorderingAllowed(false);
        table.setGridColor(Ui.LINE);
        table.setShowVerticalLines(false);
        DefaultTableCellRenderer statusRenderer = new DefaultTableCellRenderer() {
            @Override public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean foc, int r, int c) {
                super.getTableCellRendererComponent(t, v, sel, foc, r, c);
                if (!sel) {
                    setForeground(Ui.statusColor(String.valueOf(v)));
                    setFont(Ui.BOLD);
                }
                return this;
            }
        };
        for (int i = 0; i < cols.size(); i++) {
            String n = cols.get(i).name();
            if (n.equals("Status") || n.equals("Readiness") || n.equals("State") || n.equals("Eligible") || n.equals("Account")) {
                table.getColumnModel().getColumn(i).setCellRenderer(statusRenderer);
            }
            if (cols.get(i).width() > 0) table.getColumnModel().getColumn(i).setPreferredWidth(cols.get(i).width());
        }
        setViewportView(table);
        setBorder(BorderFactory.createLineBorder(Ui.LINE));
        getViewport().setBackground(Color.WHITE);
    }

    public JTable table() { return table; }

    public void setRows(List<T> newRows) {
        int keep = table.getSelectedRow();
        rows = new ArrayList<>(newRows);
        ((AbstractTableModel) table.getModel()).fireTableDataChanged();
        if (keep >= 0 && keep < rows.size()) table.setRowSelectionInterval(keep, keep);
    }

    public List<T> rows() { return rows; }

    public T selected() {
        int r = table.getSelectedRow();
        return r < 0 || r >= rows.size() ? null : rows.get(r);
    }

    public List<T> selectedAll() {
        List<T> out = new ArrayList<>();
        for (int r : table.getSelectedRows()) if (r >= 0 && r < rows.size()) out.add(rows.get(r));
        return out;
    }

    public void allowMultiple() { table.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION); }

    public void select(int index) {
        if (index >= 0 && index < rows.size()) table.setRowSelectionInterval(index, index);
    }

    public void clearSelection() { table.clearSelection(); }

    public void onSelect(Consumer<T> listener) {
        table.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) listener.accept(selected());
        });
    }

    public void onDoubleClick(Consumer<T> listener) {
        table.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseClicked(java.awt.event.MouseEvent e) {
                if (e.getClickCount() == 2 && selected() != null) listener.accept(selected());
            }
        });
    }
}
