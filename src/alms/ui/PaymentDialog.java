package alms.ui;

import alms.domain.Entities.FareLine;
import alms.domain.Enums.PaymentMethod;
import alms.domain.Fmt;
import alms.infrastructure.PaymentGateway.PaymentRequest;
import alms.infrastructure.SimulatorGateway;

import javax.swing.*;
import java.awt.*;
import java.math.BigDecimal;
import java.util.List;
import java.util.function.Consumer;

/** R6.2 demonstration payment. Collects test data only; the CVV is cleared as soon as the dialog closes. */
public final class PaymentDialog {
    private PaymentDialog() {}

    /**
     * Shows the fare breakdown and payment inputs. {@code submit} performs the purchase and may throw, in which case the
     * message appears inside the dialog and the user can correct the details.
     */
    public static boolean show(Component parent, String summary, List<FareLine> lines, BigDecimal total, Consumer<PaymentRequest> submit) {
        JPanel fare = new JPanel(new GridLayout(0, 2, 6, 3));
        fare.setOpaque(false);
        for (FareLine l : lines) {
            fare.add(new JLabel(l.label));
            JLabel a = new JLabel(Fmt.money(l.amount), SwingConstants.RIGHT);
            fare.add(a);
        }
        JLabel totalLabel = Ui.bold("Total payable");
        JLabel totalAmount = new JLabel(Fmt.money(total), SwingConstants.RIGHT);
        totalAmount.setFont(Ui.BOLD.deriveFont(16f));
        fare.add(totalLabel);
        fare.add(totalAmount);

        JComboBox<PaymentMethod> method = new JComboBox<>(PaymentMethod.values());
        JTextField number = Ui.field("4111 1111 1111 1111", 20);
        JTextField expiry = Ui.field("12/29", 6);
        JPasswordField cvv = new JPasswordField("123", 4);
        JTextField holder = Ui.field("", 20);
        JTextField upi = Ui.field("", 20);
        JComboBox<String> bank = new JComboBox<>(SimulatorGateway.BANKS.toArray(new String[0]));

        JPanel card = Ui.form("Card number", Ui.withHint(number, "16 digits"), "Expiry", Ui.withHint(expiry, "MM/YY"),
                "CVV", Ui.withHint(cvv, "3 digits, not stored"), "Card holder", holder);
        JPanel upiPanel = Ui.form("UPI ID", Ui.withHint(upi, "name@okbank"));
        JPanel netPanel = Ui.form("Bank", bank);
        CardLayout cl = new CardLayout();
        JPanel inputs = new JPanel(cl);
        inputs.setOpaque(false);
        inputs.add(card, PaymentMethod.CARD.name());
        inputs.add(upiPanel, PaymentMethod.UPI.name());
        inputs.add(netPanel, PaymentMethod.NETBANKING.name());
        method.addActionListener(e -> cl.show(inputs, ((PaymentMethod) method.getSelectedItem()).name()));

        JLabel test = Ui.hint("<html>Demonstration gateway. Approved: card 4111 1111 1111 1111, UPI name@okbank.<br>"
                + "Declined: card 4000 0000 0000 0002, UPI starting with fail, bank 'Demo Bank (Decline)'.</html>");

        JPanel content = new JPanel(new BorderLayout(0, 8));
        content.setOpaque(false);
        JPanel top = new JPanel(new BorderLayout(0, 6));
        top.setOpaque(false);
        top.add(Ui.bold(summary), BorderLayout.NORTH);
        top.add(Ui.card("Fare breakdown", fare), BorderLayout.CENTER);
        content.add(top, BorderLayout.NORTH);
        JPanel mid = new JPanel(new BorderLayout(0, 4));
        mid.setOpaque(false);
        mid.add(Ui.form("Pay with", method), BorderLayout.NORTH);
        mid.add(inputs, BorderLayout.CENTER);
        content.add(mid, BorderLayout.CENTER);
        content.add(test, BorderLayout.SOUTH);

        boolean ok = Ui.dialog(parent, "Payment", content, "Pay " + Fmt.money(total), () -> {
            PaymentRequest r = new PaymentRequest((PaymentMethod) method.getSelectedItem(), number.getText(), expiry.getText(),
                    new String(cvv.getPassword()), holder.getText(), upi.getText(), (String) bank.getSelectedItem());
            try {
                submit.accept(r);
            } finally {
                cvv.setText("");
            }
        });
        cvv.setText("");
        return ok;
    }
}
