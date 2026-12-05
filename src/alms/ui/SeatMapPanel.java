package alms.ui;

import javax.swing.*;
import java.awt.*;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/** R4.2 seat map. Rows of six seats with an aisle between C and D. Taken seats cannot be chosen. */
public class SeatMapPanel extends JPanel {
    private final JPanel grid = new JPanel();
    private final Map<String, JButton> buttons = new HashMap<>();
    private Consumer<String> onPick = s -> { };
    private String selected;
    private Set<String> taken = Set.of();
    private String mine;

    public SeatMapPanel() {
        super(new BorderLayout());
        setBackground(Color.WHITE);
        grid.setBackground(Color.WHITE);
        JScrollPane sp = new JScrollPane(grid);
        sp.setBorder(BorderFactory.createEmptyBorder());
        sp.getVerticalScrollBar().setUnitIncrement(20);
        add(legend(), BorderLayout.NORTH);
        add(sp, BorderLayout.CENTER);
    }

    public void onPick(Consumer<String> l) { this.onPick = l; }
    public String selected() { return selected; }

    private JComponent legend() {
        JPanel p = Ui.flow(chip("Free", Color.WHITE, Ui.BLUE), chip("Taken", new Color(0xCF, 0xD5, 0xDD), Ui.GRAY),
                chip("Selected", Ui.GREEN, Ui.GREEN), chip("Your hold", new Color(0xF6, 0xC3, 0x4B), Ui.AMBER));
        p.setBackground(Color.WHITE);
        p.setOpaque(true);
        return p;
    }

    private JComponent chip(String text, Color fill, Color line) {
        JLabel l = new JLabel(" " + text + " ");
        l.setOpaque(true);
        l.setBackground(fill);
        l.setForeground(fill.equals(Ui.GREEN) ? Color.WHITE : Ui.NAVY);
        l.setFont(Ui.SMALL);
        l.setBorder(BorderFactory.createLineBorder(line));
        return l;
    }

    /** Rebuilds the map. {@code mySeat} is the seat held by the current user and stays marked as a hold. */
    public void show(List<String> seats, Collection<String> takenSeats, String mySeat) {
        this.taken = Set.copyOf(takenSeats);
        this.mine = mySeat;
        if (selected != null && (taken.contains(selected) || !seats.contains(selected))) selected = null;
        grid.removeAll();
        buttons.clear();
        int rows = seats.isEmpty() ? 0 : (seats.size() + 5) / 6;
        grid.setLayout(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(2, 2, 2, 2);
        String[] letters = {"A", "B", "C", "", "D", "E", "F"};
        for (int col = 0; col < 7; col++) {
            c.gridx = col + 1;
            c.gridy = 0;
            JLabel h = new JLabel(letters[col], SwingConstants.CENTER);
            h.setFont(Ui.BOLD);
            h.setForeground(Ui.GRAY);
            grid.add(h, c);
        }
        for (int row = 1; row <= rows; row++) {
            c.gridy = row;
            c.gridx = 0;
            JLabel n = new JLabel(String.valueOf(row), SwingConstants.RIGHT);
            n.setFont(Ui.SMALL);
            n.setForeground(Ui.GRAY);
            grid.add(n, c);
            for (int col = 0; col < 7; col++) {
                c.gridx = col + 1;
                if (col == 3) { grid.add(Box.createHorizontalStrut(18), c); continue; }
                String id = row + letters[col];
                if (!seats.contains(id)) { grid.add(Box.createHorizontalStrut(40), c); continue; }
                JButton b = new JButton(id);
                b.setUI(new javax.swing.plaf.basic.BasicButtonUI());
                b.setFont(Ui.SMALL);
                b.setFocusPainted(false);
                b.setMargin(new Insets(1, 1, 1, 1));
                b.setPreferredSize(new Dimension(42, 26));
                b.addActionListener(e -> pick(id));
                buttons.put(id, b);
                style(b, id);
                grid.add(b, c);
            }
        }
        c.gridx = 9;
        c.gridy = rows + 1;
        c.weightx = 1;
        c.weighty = 1;
        grid.add(Box.createGlue(), c);
        grid.revalidate();
        grid.repaint();
    }

    private void style(JButton b, String id) {
        boolean isMine = id.equals(mine);
        boolean isTaken = taken.contains(id) && !isMine;
        boolean sel = id.equals(selected);
        b.setEnabled(!isTaken);
        b.setOpaque(true);
        if (isMine) { b.setBackground(new Color(0xF6, 0xC3, 0x4B)); b.setForeground(Ui.NAVY); b.setBorder(BorderFactory.createLineBorder(Ui.AMBER, 2)); }
        else if (isTaken) { b.setBackground(new Color(0xCF, 0xD5, 0xDD)); b.setForeground(Ui.GRAY); b.setBorder(BorderFactory.createLineBorder(Ui.LINE)); }
        else if (sel) { b.setBackground(Ui.GREEN); b.setForeground(Color.WHITE); b.setBorder(BorderFactory.createLineBorder(Ui.GREEN.darker(), 2)); }
        else { b.setBackground(Color.WHITE); b.setForeground(Ui.NAVY); b.setBorder(BorderFactory.createLineBorder(Ui.BLUE)); }
        b.setCursor(isTaken ? Cursor.getDefaultCursor() : Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    }

    private void pick(String id) {
        if (taken.contains(id) && !id.equals(mine)) return;
        String old = selected;
        selected = id;
        if (old != null && buttons.containsKey(old)) style(buttons.get(old), old);
        style(buttons.get(id), id);
        onPick.accept(id);
    }

    public void clear() {
        selected = null;
        mine = null;
        taken = Set.of();
        grid.removeAll();
        grid.revalidate();
        grid.repaint();
    }
}
