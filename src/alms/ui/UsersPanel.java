package alms.ui;

import alms.domain.Entities.User;
import alms.domain.Enums.Role;
import alms.domain.Fmt;

import javax.swing.*;
import java.awt.*;

/** UC12 Administer users and R1.3 Manage staff roles. The last active administrator is protected. */
public class UsersPanel extends JPanel implements Refreshable {
    private final Ctx ctx;
    private final DataTable<User> table = new DataTable<>(
            DataTable.Col.<User>of("Username", 90, u -> u.username),
            DataTable.Col.<User>of("Name", 150, u -> u.fullName),
            DataTable.Col.<User>of("Role", 130, u -> u.role.label),
            DataTable.Col.<User>of("Account", 80, u -> u.locked ? "Locked" : u.active ? "Active" : "Disabled"),
            DataTable.Col.<User>of("Email", 200, u -> u.email),
            DataTable.Col.<User>of("Mobile", 100, u -> u.phone),
            DataTable.Col.<User>of("Created", 120, u -> Fmt.dt(u.createdAt)));

    public UsersPanel(Ctx ctx) {
        super(new BorderLayout(8, 8));
        this.ctx = ctx;
        setOpaque(false);
        add(Ui.card("User accounts", table), BorderLayout.CENTER);
        add(Ui.flow(Ui.success("Create internal account", this::create), Ui.secondary("Change role", this::changeRole),
                Ui.secondary("Enable or disable", this::toggle),
                Ui.hint("Passwords are stored only as salted PBKDF2 hashes. An account locks after 5 failed sign-ins; enabling it clears the lock.")),
                BorderLayout.SOUTH);
    }

    @Override public void refresh() { Ui.guard(this, () -> table.setRows(ctx.app.auth.listUsers(ctx.user()))); }

    private void create() {
        JTextField name = Ui.field("", 20), email = Ui.field("", 20), phone = Ui.field("", 12), user = Ui.field("", 14);
        JPasswordField pass = new JPasswordField(14);
        JComboBox<Role> role = new JComboBox<>(Role.values());
        role.setSelectedItem(Role.OPS_MANAGER);
        JPanel form = Ui.form("Full name", name, "Email", email, "Mobile", Ui.withHint(phone, "10 digits"), "Username", user,
                "Initial password", Ui.withHint(pass, "8+ chars, upper, lower, digit"), "Role", role);
        Ui.dialog(this, "Create internal account", form, "Create", () ->
                ctx.app.auth.createUser(ctx.user(), name.getText(), email.getText(), phone.getText(), user.getText(),
                        new String(pass.getPassword()), (Role) role.getSelectedItem()));
        refresh();
    }

    private void changeRole() {
        User u = table.selected();
        if (u == null) { Ui.info(this, "Select a user first."); return; }
        JComboBox<Role> role = new JComboBox<>(Role.values());
        role.setSelectedItem(u.role);
        long id = u.id;
        Ui.dialog(this, "Change role of " + u.username, Ui.form("New role", role), "Change", () ->
                ctx.app.auth.changeRole(ctx.user(), id, (Role) role.getSelectedItem()));
        refresh();
    }

    private void toggle() {
        User u = table.selected();
        if (u == null) { Ui.info(this, "Select a user first."); return; }
        boolean enable = !u.active || u.locked;
        if (!Ui.confirm(this, (enable ? "Enable " : "Disable ") + u.username + "?", "Confirm")) return;
        Ui.guard(this, () -> {
            ctx.app.auth.setActive(ctx.user(), u.id, enable);
            refresh();
        });
    }
}
