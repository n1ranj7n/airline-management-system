package alms.ui;

import alms.AppContext;

import javax.swing.*;
import java.awt.*;

/** R1.2 Register passenger. Public registration always creates a PASSENGER account. */
public final class RegistrationDialog {
    private RegistrationDialog() {}

    public static void show(Component parent, AppContext app) {
        JTextField name = Ui.field("", 22), email = Ui.field("", 22), phone = Ui.field("", 22), user = Ui.field("", 22);
        JPasswordField pass = new JPasswordField(22), confirm = new JPasswordField(22);
        JPanel form = Ui.form(
                "Full name", Ui.withHint(name, "e.g. Aarav Sharma"),
                "Email", Ui.withHint(email, "name@example.com"),
                "Mobile number", Ui.withHint(phone, "10 digits, e.g. 9876543210"),
                "Username", Ui.withHint(user, "3 to 20 chars: a-z 0-9 . _"),
                "Password", Ui.withHint(pass, "8+ chars, upper, lower, digit"),
                "Confirm password", confirm);
        JPanel content = new JPanel(new BorderLayout());
        content.setOpaque(false);
        content.add(form, BorderLayout.CENTER);
        content.add(Ui.hint("New public accounts always receive the Passenger role."), BorderLayout.SOUTH);
        boolean ok = Ui.dialog(parent, "Register as a passenger", content, "Create account", () ->
                app.auth.register(name.getText(), email.getText(), phone.getText(), user.getText(),
                        new String(pass.getPassword()), new String(confirm.getPassword())));
        if (ok) Ui.info(parent, "Account created. You can now sign in as " + user.getText().trim().toLowerCase() + ".");
    }
}
