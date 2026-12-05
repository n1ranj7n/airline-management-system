package alms;

import alms.ui.LoginFrame;
import alms.ui.Ui;

import javax.swing.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Entry point. Opens (or creates and seeds) data/airline.dat and shows the sign-in window.
 * Options: --reset deletes the local database first (development only), --db FILE uses another file.
 */
public final class Main {
    private Main() {}

    public static void main(String[] args) throws Exception {
        Path db = Paths.get("data", "airline.dat");
        boolean reset = false;
        for (int i = 0; i < args.length; i++) {
            if (args[i].equals("--reset")) reset = true;
            else if (args[i].equals("--db") && i + 1 < args.length) db = Paths.get(args[++i]);
        }
        if (reset) Files.deleteIfExists(db);
        Path file = db;
        System.setProperty("awt.useSystemAAFontSettings", "on");
        SwingUtilities.invokeLater(() -> {
            Ui.install();
            try {
                AppContext ctx = AppContext.open(file);
                new LoginFrame(ctx).setVisible(true);
            } catch (RuntimeException e) {
                e.printStackTrace();
                JOptionPane.showMessageDialog(null, "The application could not start: " + e.getMessage(), "Airline Management System", JOptionPane.ERROR_MESSAGE);
            }
        });
    }
}
