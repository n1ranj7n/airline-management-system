package alms.ui;

import alms.domain.DomainException;
import alms.infrastructure.PdfWriter;

import javax.swing.*;
import javax.swing.border.Border;
import javax.swing.border.TitledBorder;
import javax.swing.plaf.FontUIResource;
import javax.swing.plaf.basic.BasicButtonUI;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.nio.file.Path;
import java.util.Enumeration;
import java.util.List;

/** Theme and small widget factories shared by all screens. The GUI holds no SQL and no business policy. */
public final class Ui {
    private Ui() {}

    public static final Color NAVY = new Color(0x17, 0x32, 0x4F);
    public static final Color BLUE = new Color(0x1F, 0x6F, 0xEB);
    public static final Color GREEN = new Color(0x1E, 0x8E, 0x3E);
    public static final Color RED = new Color(0xC6, 0x28, 0x28);
    public static final Color AMBER = new Color(0xB2, 0x6A, 0x00);
    public static final Color GRAY = new Color(0x5F, 0x6B, 0x7A);
    public static final Color LIGHT = new Color(0xE3, 0xE8, 0xEF);
    public static final Color BG = new Color(0xEE, 0xF1, 0xF6);
    public static final Color LINE = new Color(0xC9, 0xD2, 0xDF);

    private static final String FAMILY = pickFamily();
    public static final Font BASE = new Font(FAMILY, Font.PLAIN, 13);
    public static final Font BOLD = new Font(FAMILY, Font.BOLD, 13);
    public static final Font SMALL = new Font(FAMILY, Font.PLAIN, 11);
    public static final Font TITLE = new Font(FAMILY, Font.BOLD, 22);
    public static final Font MONO = new Font(Font.MONOSPACED, Font.PLAIN, 13);

    private static String pickFamily() {
        for (String f : GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()) {
            if (f.equals("Segoe UI")) return f;
        }
        return Font.SANS_SERIF;
    }

    public static void install() {
        try {
            for (UIManager.LookAndFeelInfo info : UIManager.getInstalledLookAndFeels()) {
                if ("Nimbus".equals(info.getName())) UIManager.setLookAndFeel(info.getClassName());
            }
        } catch (Exception ignored) { /* falls back to the default look and feel */ }
        UIManager.put("nimbusSelectionBackground", new Color(0x2F, 0x6D, 0xB5));
        UIManager.put("nimbusBase", new Color(0x2B, 0x4A, 0x6E));
        UIManager.put("control", new Color(0xF4, 0xF6, 0xFA));
        UIManager.put("OptionPane.background", Color.WHITE);
        Enumeration<Object> keys = UIManager.getDefaults().keys();
        while (keys.hasMoreElements()) {
            Object k = keys.nextElement();
            if (UIManager.get(k) instanceof FontUIResource) UIManager.put(k, new FontUIResource(BASE));
        }
    }

    // ------------------------------------------------------------------ status colours
    public static Color statusColor(String s) {
        String t = s == null ? "" : s.toUpperCase();
        if (t.startsWith("READY") || t.equals("CONFIRMED") || t.equals("CAPTURED") || t.equals("SCHEDULED") || t.equals("ACTIVE")
                || t.equals("ELIGIBLE") || t.equals("ISSUED") || t.equals("COMPLETED") || t.equals("OK") || t.equals("CLAIMED")) return GREEN;
        if (t.startsWith("CREW INCOMPLETE") || t.startsWith("REVIEW") || t.equals("DELAYED") || t.equals("HOLD")
                || t.equals("PENDING_PAYMENT") || t.equals("DRAFT") || t.equals("SCREENED") || t.equals("ACCEPTED")) return AMBER;
        if (t.startsWith("AIRCRAFT MISSING") || t.equals("CANCELLED") || t.equals("FAILED") || t.equals("EXPIRED")
                || t.equals("MISHANDLED") || t.equals("UNAVAILABLE") || t.equals("DISABLED") || t.equals("LOCKED") || t.equals("REFUNDED")
                || t.equals("REFUND")) return RED;
        if (t.equals("BOARDING") || t.equals("CHECKED_IN") || t.equals("LOADED") || t.equals("UNLOADED")) return BLUE;
        return GRAY;
    }

    // ------------------------------------------------------------------ widgets
    public static class FlatButton extends JButton {
        private final Color base, fg;
        private boolean hover;

        FlatButton(String text, Color base, Color fg) {
            super(text);
            this.base = base;
            this.fg = fg;
            setUI(new BasicButtonUI());
            setOpaque(false);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setForeground(fg);
            setFont(BOLD);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setBorder(BorderFactory.createEmptyBorder(7, 16, 7, 16));
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
                @Override public void mouseExited(MouseEvent e) { hover = false; repaint(); }
            });
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            boolean on = isEnabled();
            g2.setColor(!on ? new Color(0xE1, 0xE5, 0xEB) : hover ? base.darker() : base);
            g2.fillRoundRect(0, 0, getWidth(), getHeight(), 10, 10);
            g2.setFont(getFont());
            FontMetrics fm = g2.getFontMetrics();
            String t = getText() == null ? "" : getText();
            int x = (getWidth() - fm.stringWidth(t)) / 2;
            int y = (getHeight() - fm.getHeight()) / 2 + fm.getAscent();
            g2.setColor(on ? fg : new Color(0x8E, 0x97, 0xA4));
            g2.drawString(t, x, y);
            g2.dispose();
        }
    }

    public static JButton button(String text, Color bg, Runnable action) {
        JButton b = new FlatButton(text, bg, Color.WHITE);
        b.addActionListener(e -> action.run());
        return b;
    }

    public static JButton primary(String text, Runnable action) { return button(text, BLUE, action); }
    public static JButton success(String text, Runnable action) { return button(text, GREEN, action); }
    public static JButton danger(String text, Runnable action) { return button(text, RED, action); }

    public static JButton secondary(String text, Runnable action) {
        JButton b = new FlatButton(text, LIGHT, NAVY);
        b.addActionListener(e -> action.run());
        return b;
    }

    public static JLabel label(String text) { return new JLabel(text); }

    public static JLabel bold(String text) {
        JLabel l = new JLabel(text);
        l.setFont(BOLD);
        return l;
    }

    public static JLabel hint(String text) {
        JLabel l = new JLabel(text);
        l.setFont(SMALL);
        l.setForeground(GRAY);
        return l;
    }

    public static JTextField field(String text, int columns) {
        JTextField f = new JTextField(text, columns);
        f.setMargin(new Insets(3, 5, 3, 5));
        return f;
    }

    public static JPanel panel(LayoutManager lm) {
        JPanel p = new JPanel(lm);
        p.setOpaque(false);
        return p;
    }

    public static JPanel flow(Component... items) {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        p.setOpaque(false);
        for (Component c : items) p.add(c);
        return p;
    }

    /** A white panel with a titled border. */
    public static JPanel card(String title, JComponent content) {
        JPanel p = new JPanel(new BorderLayout());
        p.setBackground(Color.WHITE);
        TitledBorder tb = BorderFactory.createTitledBorder(BorderFactory.createLineBorder(LINE), " " + title + " ");
        tb.setTitleFont(BOLD);
        tb.setTitleColor(NAVY);
        Border pad = BorderFactory.createEmptyBorder(4, 8, 8, 8);
        p.setBorder(BorderFactory.createCompoundBorder(tb, pad));
        p.add(content, BorderLayout.CENTER);
        return p;
    }

    /** Two column label and field form. Arguments alternate between a label text and a component. */
    public static JPanel form(Object... pairs) {
        JPanel p = new JPanel(new GridBagLayout());
        p.setOpaque(false);
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(4, 4, 4, 8);
        c.anchor = GridBagConstraints.WEST;
        for (int i = 0; i < pairs.length; i += 2) {
            c.gridy = i / 2;
            c.gridx = 0;
            c.weightx = 0;
            c.fill = GridBagConstraints.NONE;
            p.add(new JLabel(String.valueOf(pairs[i])), c);
            c.gridx = 1;
            c.weightx = 1;
            c.fill = GridBagConstraints.HORIZONTAL;
            p.add((Component) pairs[i + 1], c);
        }
        return p;
    }

    public static JComponent withHint(JComponent field, String hint) {
        JPanel p = new JPanel(new BorderLayout(6, 0));
        p.setOpaque(false);
        p.add(field, BorderLayout.CENTER);
        p.add(hint(hint), BorderLayout.EAST);
        return p;
    }

    public static JTextArea textArea(int rows, int cols) {
        JTextArea a = new JTextArea(rows, cols);
        a.setEditable(false);
        a.setFont(MONO);
        a.setMargin(new Insets(6, 8, 6, 8));
        a.setLineWrap(true);
        a.setWrapStyleWord(true);
        return a;
    }

    // ------------------------------------------------------------------ input parsing
    public static java.math.BigDecimal decimal(String text, String field) {
        try {
            return new java.math.BigDecimal(text.trim());
        } catch (RuntimeException e) {
            throw new alms.domain.ValidationException(field + " must be a number, for example 4500.");
        }
    }

    public static int integer(String text, String field) {
        try {
            return Integer.parseInt(text.trim());
        } catch (RuntimeException e) {
            throw new alms.domain.ValidationException(field + " must be a whole number.");
        }
    }

    // ------------------------------------------------------------------ messages
    public static String describe(Throwable t) {
        if (t instanceof DomainException) return t.getMessage();
        t.printStackTrace();
        return "Unexpected problem: " + t + ". The change was not saved.";
    }

    public static void error(Component parent, String message) {
        JOptionPane.showMessageDialog(parent, wrap(message), "Cannot complete this action", JOptionPane.WARNING_MESSAGE);
    }

    public static void info(Component parent, String message) {
        JOptionPane.showMessageDialog(parent, wrap(message), "Airline Management System", JOptionPane.INFORMATION_MESSAGE);
    }

    public static boolean confirm(Component parent, String message, String title) {
        return JOptionPane.showConfirmDialog(parent, wrap(message), title, JOptionPane.OK_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE)
                == JOptionPane.OK_OPTION;
    }

    private static Component wrap(String text) {
        JTextArea a = new JTextArea(text);
        a.setEditable(false);
        a.setOpaque(false);
        a.setLineWrap(true);
        a.setWrapStyleWord(true);
        a.setFont(BASE);
        a.setColumns(46);
        a.setRows(Math.min(14, Math.max(2, text.length() / 46 + 1 + (int) text.chars().filter(c -> c == '\n').count())));
        return a;
    }

    /** Runs an action and shows domain errors in a dialog instead of letting them escape into the event queue. */
    public static void guard(Component parent, Runnable action) {
        try {
            action.run();
        } catch (RuntimeException e) {
            error(parent, describe(e));
        }
    }

    /**
     * Modal form dialog. The OK action may throw; the message is shown inside the dialog so the user can correct the form.
     * Returns true when the action completed.
     */
    public static boolean dialog(Component parent, String title, JComponent content, String okText, Runnable ok) {
        Window owner = parent == null ? null : SwingUtilities.getWindowAncestor(parent);
        JDialog dlg = new JDialog(owner, title, Dialog.ModalityType.APPLICATION_MODAL);
        boolean[] done = {false};
        JLabel err = new JLabel(" ");
        err.setForeground(RED);
        err.setFont(BOLD);
        JTextArea errText = new JTextArea(" ");
        errText.setEditable(false);
        errText.setOpaque(false);
        errText.setForeground(RED);
        errText.setFont(BOLD);
        errText.setLineWrap(true);
        errText.setWrapStyleWord(true);
        errText.setRows(2);
        errText.setBorder(null);
        JButton okBtn = ok == null ? null : primary(okText, () -> {
            try {
                ok.run();
                done[0] = true;
                dlg.dispose();
            } catch (RuntimeException e) {
                errText.setText(describe(e));
            }
        });
        JPanel buttons = ok == null ? flow(secondary("Close", dlg::dispose)) : flow(okBtn, secondary("Cancel", dlg::dispose));
        buttons.setBorder(BorderFactory.createEmptyBorder(0, 0, 4, 4));
        JPanel south = new JPanel(new BorderLayout());
        south.setOpaque(false);
        south.setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 12));
        south.add(errText, BorderLayout.CENTER);
        south.add(buttons, BorderLayout.SOUTH);
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(Color.WHITE);
        content.setBorder(BorderFactory.createEmptyBorder(12, 14, 6, 14));
        root.add(content, BorderLayout.CENTER);
        root.add(south, BorderLayout.SOUTH);
        dlg.setContentPane(root);
        if (okBtn != null) dlg.getRootPane().setDefaultButton(okBtn);
        dlg.pack();
        dlg.setMinimumSize(new Dimension(Math.max(420, dlg.getWidth()), dlg.getHeight()));
        dlg.setLocationRelativeTo(parent);
        dlg.setVisible(true);
        return done[0];
    }

    /** Save as PDF using the standard file chooser, starting in the exports folder. */
    public static void savePdf(Component parent, String defaultName, String title, List<String> lines) {
        File dir = new File("exports");
        dir.mkdirs();
        JFileChooser fc = new JFileChooser(dir);
        fc.setSelectedFile(new File(dir, defaultName));
        if (fc.showSaveDialog(parent) != JFileChooser.APPROVE_OPTION) return;
        try {
            Path target = fc.getSelectedFile().toPath();
            PdfWriter.write(target, title, lines);
            info(parent, "Saved " + target.toAbsolutePath());
        } catch (Exception e) {
            error(parent, "The file could not be saved: " + e.getMessage());
        }
    }
}
