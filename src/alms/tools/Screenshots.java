package alms.tools;

import alms.AppContext;
import alms.domain.Entities.User;
import alms.service.Session;
import alms.ui.LoginFrame;
import alms.ui.MainFrame;
import alms.ui.Ui;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;

/**
 * Development tool that drives the real windows and saves screenshots for the report.
 * Run under a display, for example:  xvfb-run -a java -cp out alms.tools.Screenshots docs/screenshots
 */
public final class Screenshots {
    private static File outDir;
    private static AppContext app;

    public static void main(String[] args) {
        try {
            run(args);
        } catch (Throwable t) {
            t.printStackTrace();
            System.exit(1);
        }
    }

    private static void run(String[] args) throws Exception {
        outDir = new File(args.length > 0 ? args[0] : "docs/screenshots");
        outDir.mkdirs();
        onEdt(() -> { Ui.install(); return null; });
        app = AppContext.inMemory(Clock.systemDefaultZone(), true);

        // ---- login and the generic error message
        LoginFrame lf = onEdt(() -> { LoginFrame f = new LoginFrame(app); f.setVisible(true); return f; });
        pause(600);
        snap(lf, "01_login.png");
        onEdt(() -> {
            setText(lf, JTextField.class, 0, "aarav");
            JPasswordField pw = find(lf, JPasswordField.class).get(0);
            pw.setText("WrongPass1");
            click(lf, "Sign in");
            return null;
        });
        pause(300);
        snap(lf, "02_login_generic_error.png");
        Window reg = dialogAfter(() -> click(lf, "Register as a passenger"));
        pause(300);
        snap(reg, "19_register_dialog.png");
        onEdt(() -> { reg.dispose(); return null; });
        onEdt(() -> { lf.dispose(); return null; });

        // ---- passenger: search, seat map, hold, payment, trips
        MainFrame p = open("diya");
        pause(500);
        onEdt(() -> { click(p, "Search flights"); return null; });
        pause(700);
        onEdt(() -> { click(p, "7B"); return null; });
        onEdt(() -> { click(p, "Hold seat and review fare"); return null; });
        pause(700);
        snap(p, "03_passenger_search_seat_hold.png");
        Window pay = dialogAfter(() -> click(p, "Proceed to payment"));
        onEdt(() -> {
            for (JTextField f : find(pay, JTextField.class)) if (f.getText().isEmpty() && f.getColumns() == 20) { f.setText("Diya Nair"); break; }
            return null;
        });
        pause(300);
        snap(pay, "04_payment_dialog.png");
        Window done = dialogAfterWindow(pay, () -> click(pay, "Pay"));
        snap(done, "05_ticket_issued.png");
        onEdt(() -> { done.dispose(); return null; });
        pause(500);
        onEdt(() -> { p.selectTab(1); return null; });
        pause(600);
        onEdt(() -> { selectRow(find(tab(p), JTable.class).get(0), 0, "K3M9TD"); return null; });
        pause(400);
        snap(p, "06_my_trips.png");
        Window cancel = dialogAfter(() -> click(p, "Cancel booking"));
        snap(cancel, "20_cancel_confirmation.png");
        onEdt(() -> { cancel.dispose(); return null; });
        onEdt(() -> { p.dispose(); return null; });

        // ---- operations manager
        MainFrame ops = open("ops");
        pause(700);
        onEdt(() -> { selectRow(find(tab(ops), JTable.class).get(0), 0, "AL 310"); return null; });
        pause(300);
        snap(ops, "07_operations_board.png");
        Window roster = dialogAfter(() -> click(ops, "Crew roster"));
        pause(500);
        snap(roster, "08_crew_roster_eligibility.png");
        onEdt(() -> { roster.dispose(); return null; });
        Window create = dialogAfter(() -> click(ops, "Create flight"));
        pause(300);
        snap(create, "09_create_flight_dialog.png");
        onEdt(() -> { create.dispose(); return null; });
        onEdt(() -> { ops.selectTab(1); return null; });
        pause(500);
        snap(ops, "10_routes.png");
        onEdt(() -> { ops.selectTab(2); return null; });
        pause(500);
        onEdt(() -> { selectRow(find(tab(ops), JTable.class).get(0), 0, "VT-AL102"); return null; });
        pause(300);
        snap(ops, "11_fleet_and_crew.png");
        onEdt(() -> { ops.selectTab(3); return null; });
        pause(400);
        onEdt(() -> { click(ops, "Show utilization"); return null; });
        pause(500);
        snap(ops, "12_utilization.png");
        onEdt(() -> { ops.dispose(); return null; });

        // ---- ground staff
        MainFrame g = open("ground1");
        pause(500);
        onEdt(() -> {
            setText(g, JTextField.class, 0, "K3M9TD");
            click(g, "Retrieve booking");
            find(g, JCheckBox.class).get(0).doClick();
            return null;
        });
        pause(400);
        snap(g, "13_checkin_eligible.png");
        Window ci = dialogAfter(() -> click(g, "Check in passenger"));
        onEdt(() -> { ci.dispose(); return null; });
        pause(500);
        snap(g, "14_checkin_boarding_pass.png");
        onEdt(() -> { g.selectTab(1); return null; });
        pause(400);
        onEdt(() -> {
            setText(tab(g), JTextField.class, 0, "H8R2WZ");
            click(tab(g), "Load booking");
            return null;
        });
        pause(300);
        onEdt(() -> {
            for (JTextField f : find(tab(g), JTextField.class)) if (f.getColumns() == 12 && f.getText().isEmpty()) { f.setText("BAG0000002"); break; }
            click(tab(g), "Find bag");
            return null;
        });
        pause(400);
        snap(g, "15_baggage.png");
        onEdt(() -> { g.dispose(); return null; });

        // ---- finance
        MainFrame f = open("finance");
        pause(500);
        onEdt(() -> { click(f, "Show overview"); return null; });
        pause(600);
        onEdt(() -> {
            JTable ledger = find(tab(f), JTable.class).get(1);
            for (int r = 0; r < ledger.getRowCount(); r++) if ("REFUND".equals(ledger.getValueAt(r, 1))) { ledger.setRowSelectionInterval(r, r); break; }
            click(f, "Quote refund");
            return null;
        });
        pause(400);
        snap(f, "16_finance_overview.png");
        onEdt(() -> { f.dispose(); return null; });

        // ---- administrator
        MainFrame a = open("admin");
        pause(600);
        snap(a, "17_admin_users.png");
        onEdt(() -> { a.selectTab(5); return null; });
        pause(600);
        snap(a, "18_audit_log.png");
        onEdt(() -> { a.dispose(); return null; });

        System.out.println("Screenshots written to " + outDir.getAbsolutePath());
        System.exit(0);
    }

    // ------------------------------------------------------------------ helpers
    private static Container tab(MainFrame f) { return (Container) f.tabs().getSelectedComponent(); }

    private static MainFrame open(String username) throws Exception {
        String pw = switch (username) {
            case "admin" -> "Admin@123";
            case "ops" -> "Ops@1234";
            case "ground1" -> "Ground@123";
            case "finance" -> "Finance@123";
            case "agent" -> "Agent@123";
            default -> "Pass@1234";
        };
        User u = app.auth.login(username, pw);
        return onEdt(() -> {
            MainFrame m = new MainFrame(app, new Session(u));
            m.setVisible(true);
            return m;
        });
    }

    private static <T> T onEdt(Callable<T> c) throws Exception {
        Object[] box = new Object[1];
        Exception[] err = new Exception[1];
        SwingUtilities.invokeAndWait(() -> {
            try { box[0] = c.call(); } catch (Exception e) { err[0] = e; }
        });
        if (err[0] != null) throw err[0];
        @SuppressWarnings("unchecked") T t = (T) box[0];
        return t;
    }

    private static void pause(long ms) throws InterruptedException { Thread.sleep(ms); }

    private static <T extends Component> List<T> find(Container root, Class<T> type) {
        List<T> out = new ArrayList<>();
        walk(root, type, out);
        return out;
    }

    private static <T extends Component> void walk(Component c, Class<T> type, List<T> out) {
        if (type.isInstance(c)) out.add(type.cast(c));
        if (c instanceof Container k) for (Component child : k.getComponents()) walk(child, type, out);
        if (c instanceof JRootPane rp) walk(rp.getContentPane(), type, out);
    }

    private static void click(Container root, String text) {
        for (JButton b : find(root, JButton.class)) {
            if (b.getText() != null && b.getText().startsWith(text) && b.isShowing()) { b.doClick(); return; }
        }
        for (JButton b : find(root, JButton.class)) {
            if (b.getText() != null && b.getText().startsWith(text)) { b.doClick(); return; }
        }
        throw new IllegalStateException("No button starting with '" + text + "'");
    }

    private static void setText(Container root, Class<? extends JTextField> type, int index, String text) {
        find(root, type).get(index).setText(text);
    }

    private static void selectRow(JTable t, int col, String value) {
        for (int r = 0; r < t.getRowCount(); r++) {
            if (value.equals(t.getValueAt(r, col))) { t.setRowSelectionInterval(r, r); return; }
        }
        throw new IllegalStateException("Row '" + value + "' not found");
    }

    /** Triggers an action that opens a modal dialog and returns that dialog once it is showing. */
    private static Window dialogAfter(Runnable trigger) throws Exception {
        List<Window> before = showingDialogs();
        SwingUtilities.invokeLater(trigger);
        return waitForNew(before);
    }

    private static Window dialogAfterWindow(Window owner, Runnable trigger) throws Exception {
        List<Window> before = showingDialogs();
        SwingUtilities.invokeLater(trigger);
        pause(300);
        Window w = waitForNew(before);
        pause(300);
        return w;
    }

    private static List<Window> showingDialogs() {
        List<Window> out = new ArrayList<>();
        for (Window w : Window.getWindows()) if (w instanceof JDialog && w.isShowing()) out.add(w);
        return out;
    }

    private static Window waitForNew(List<Window> before) throws Exception {
        for (int i = 0; i < 60; i++) {
            pause(100);
            for (Window w : showingDialogs()) if (!before.contains(w)) { pause(250); return w; }
        }
        throw new IllegalStateException("Dialog did not appear");
    }

    private static void snap(Window w, String name) throws Exception {
        pause(200);
        onEdt(() -> {
            try {
                w.validate();
                int width = Math.max(1, w.getWidth()), height = Math.max(1, w.getHeight());
                BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
                Graphics2D g = img.createGraphics();
                g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g.setColor(Color.WHITE);
                g.fillRect(0, 0, width, height);
                w.paint(g);
                g.dispose();
                ImageIO.write(img, "png", new File(outDir, name));
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
            return null;
        });
        System.out.println("saved " + name);
    }
}
