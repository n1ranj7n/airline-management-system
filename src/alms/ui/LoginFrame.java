package alms.ui;

import alms.AppContext;
import alms.domain.DomainException;
import alms.domain.Entities.User;
import alms.service.Session;

import javax.swing.*;
import java.awt.*;

/** UC01 Authenticate user. Shows a generic error for any bad credential (R1.1). */
public class LoginFrame extends JFrame {
    private final AppContext app;
    private final JTextField username = Ui.field("", 18);
    private final JPasswordField password = new JPasswordField(18);
    private final JLabel error = new JLabel(" ");

    private record Demo(String role, String user, String pass) {}

    public LoginFrame(AppContext app) {
        super("Airline Management System | Sign in");
        this.app = app;
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(Ui.BG);

        JPanel banner = new JPanel(new GridLayout(2, 1));
        banner.setBackground(Ui.NAVY);
        banner.setBorder(BorderFactory.createEmptyBorder(18, 20, 16, 20));
        JLabel title = new JLabel("AIRLINE MANAGEMENT SYSTEM", SwingConstants.CENTER);
        title.setFont(Ui.TITLE.deriveFont(30f));
        title.setForeground(Color.WHITE);
        JLabel sub = new JLabel("Routes, fleet and crew, reservations, check-in and baggage, payments and reporting", SwingConstants.CENTER);
        sub.setForeground(new Color(0xBF, 0xCF, 0xE3));
        banner.add(title);
        banner.add(sub);
        root.add(banner, BorderLayout.NORTH);

        // sign in card
        password.setMargin(new Insets(3, 5, 3, 5));
        error.setForeground(Ui.RED);
        error.setFont(Ui.BOLD);
        JPanel form = Ui.form("Username", username, "Password", password);
        JButton signIn = Ui.primary("Sign in", this::login);
        JButton register = Ui.secondary("Register as a passenger", () -> RegistrationDialog.show(this, app));
        JPanel actions = Ui.flow(signIn, register);
        JPanel box = new JPanel();
        box.setOpaque(false);
        box.setLayout(new BoxLayout(box, BoxLayout.Y_AXIS));
        box.add(form);
        box.add(actions);
        box.add(Box.createVerticalStrut(6));
        box.add(error);
        box.add(Ui.hint("Username: lower case letters, digits, dot or underscore (3 to 20 characters)."));
        box.add(Ui.hint("The same message is shown for an unknown user and a wrong password."));
        JPanel left = Ui.card("Sign in", box);

        // demo accounts card
        DataTable<Demo> demo = new DataTable<>(
                DataTable.Col.<Demo>of("Role", 140, Demo::role),
                DataTable.Col.<Demo>of("Username", 80, Demo::user),
                DataTable.Col.<Demo>of("Password", 90, Demo::pass));
        demo.setRows(java.util.List.of(
                new Demo("Administrator", "admin", "Admin@123"),
                new Demo("Operations manager", "ops", "Ops@1234"),
                new Demo("Reservation agent", "agent", "Agent@123"),
                new Demo("Ground staff", "ground1", "Ground@123"),
                new Demo("Finance officer", "finance", "Finance@123"),
                new Demo("Passenger", "aarav", "Pass@1234"),
                new Demo("Passenger", "diya", "Pass@1234"),
                new Demo("Passenger", "kabir", "Pass@1234")));
        demo.onSelect(d -> {
            if (d != null) { username.setText(d.user()); password.setText(d.pass()); }
        });
        demo.setPreferredSize(new Dimension(340, 214));
        JPanel right = Ui.card("Demonstration accounts (select a row to fill the form)", demo);

        JPanel center = new JPanel(new GridBagLayout());
        center.setOpaque(false);
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(20, 12, 20, 12);
        c.fill = GridBagConstraints.BOTH;
        c.weighty = 1;
        c.gridx = 0;
        center.add(left, c);
        c.gridx = 1;
        center.add(right, c);
        root.add(center, BorderLayout.CENTER);

        JLabel foot = Ui.hint("Single airline teaching prototype. Payments are simulated and no real funds are moved.");
        foot.setBorder(BorderFactory.createEmptyBorder(0, 16, 10, 0));
        root.add(foot, BorderLayout.SOUTH);

        setContentPane(root);
        getRootPane().setDefaultButton(signIn);
        pack();
        setMinimumSize(new Dimension(820, 460));
        setLocationRelativeTo(null);
    }

    private void login() {
        try {
            User u = app.auth.login(username.getText(), new String(password.getPassword()));
            password.setText("");
            error.setText(" ");
            new MainFrame(app, new Session(u)).setVisible(true);
            dispose();
        } catch (DomainException e) {
            error.setText(e.getMessage());
            password.setText("");
        }
    }
}
