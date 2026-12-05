package alms.ui;

import alms.AppContext;
import alms.domain.Entities.User;
import alms.domain.Enums.Role;
import alms.service.Session;

import javax.swing.*;
import java.awt.*;

/** Role scoped dashboard. Each role sees only the tabs it may use; the services check permissions again (NF3). */
public class MainFrame extends JFrame {
    private final AppContext app;
    private final Session session;
    private final JTabbedPane tabs = new JTabbedPane();

    public MainFrame(AppContext app, Session session) {
        super("Airline Management System");
        this.app = app;
        this.session = session;
        User u = session.user();
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        Ctx ctx = new Ctx(app, session, this);

        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(Ui.BG);

        JPanel header = new JPanel(new BorderLayout());
        header.setBackground(Ui.NAVY);
        header.setBorder(BorderFactory.createEmptyBorder(10, 18, 10, 18));
        JLabel title = new JLabel("AIRLINE MANAGEMENT SYSTEM");
        title.setFont(Ui.TITLE);
        title.setForeground(Color.WHITE);
        JLabel who = new JLabel(u.fullName + "   |   " + u.role.label);
        who.setForeground(new Color(0xD7, 0xE3, 0xF3));
        who.setFont(Ui.BOLD);
        JButton logout = Ui.button("Log out", Ui.RED, this::logout);
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 14, 2));
        right.setOpaque(false);
        right.add(who);
        right.add(logout);
        header.add(title, BorderLayout.WEST);
        header.add(right, BorderLayout.EAST);
        root.add(header, BorderLayout.NORTH);

        buildTabs(ctx, u.role);
        tabs.setFont(Ui.BOLD);
        tabs.addChangeListener(e -> refreshSelected());
        root.add(tabs, BorderLayout.CENTER);

        JLabel status = Ui.hint("Signed in as " + u.username + ". Payments are simulated; no real funds are moved. All changes are audited.");
        status.setBorder(BorderFactory.createEmptyBorder(3, 12, 4, 0));
        root.add(status, BorderLayout.SOUTH);

        setContentPane(root);
        setSize(1280, 780);
        setMinimumSize(new Dimension(1100, 680));
        setLocationRelativeTo(null);
        refreshSelected();
    }

    private void buildTabs(Ctx ctx, Role role) {
        switch (role) {
            case PASSENGER -> {
                add("Search and book", new BookingPanel(ctx));
                add("My trips", new TripsPanel(ctx));
            }
            case RESERVATION_AGENT -> {
                add("Assisted booking", new BookingPanel(ctx));
                add("All bookings", new TripsPanel(ctx));
            }
            case OPS_MANAGER -> {
                add("Operations board", new OperationsPanel(ctx));
                add("Routes", new RoutesPanel(ctx));
                add("Fleet and crew", new FleetCrewPanel(ctx));
                add("Utilization", new UtilizationPanel(ctx));
            }
            case ADMIN -> {
                add("Users", new UsersPanel(ctx));
                add("Operations board", new OperationsPanel(ctx));
                add("Routes and airports", new RoutesPanel(ctx));
                add("Fleet and crew", new FleetCrewPanel(ctx));
                add("Utilization", new UtilizationPanel(ctx));
                add("Audit log", new AuditPanel(ctx));
            }
            case GROUND_STAFF -> {
                add("Check-in", new CheckInPanel(ctx));
                add("Baggage", new BaggagePanel(ctx));
            }
            case FINANCE -> add("Finance", new FinancePanel(ctx));
        }
    }

    private void add(String title, JComponent panel) {
        panel.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
        tabs.addTab(title, panel);
    }

    public void selectTab(int index) {
        tabs.setSelectedIndex(index);
    }

    public JTabbedPane tabs() { return tabs; }

    private void refreshSelected() {
        Component c = tabs.getSelectedComponent();
        if (c instanceof Refreshable r) r.refresh();
    }

    /** R1.4: clears the session and every screen, then returns to the login window. */
    private void logout() {
        session.clear();
        dispose();
        new LoginFrame(app).setVisible(true);
    }
}
