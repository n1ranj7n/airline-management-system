package alms.infrastructure;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

/**
 * Local payment simulator. No bank is contacted.
 * Approved test input: card 4111 1111 1111 1111, UPI name@okbank, any bank except "Demo Bank (Decline)".
 * Declined test input: card ending 0002 (4000 0000 0000 0002), UPI starting "fail", "Demo Bank (Decline)",
 * or any amount above 200000.
 */
public class SimulatorGateway implements PaymentGateway {
    public static final String DECLINE_BANK = "Demo Bank (Decline)";
    public static final List<String> BANKS = List.of("State Bank", "HDFC Bank", "ICICI Bank", "Axis Bank", DECLINE_BANK);

    private final Clock clock;

    public SimulatorGateway(Clock clock) { this.clock = clock; }

    @Override
    public List<String> validate(PaymentRequest r) {
        List<String> errors = new ArrayList<>();
        if (r == null || r.method() == null) {
            errors.add("Choose a payment method.");
            return errors;
        }
        switch (r.method()) {
            case CARD -> {
                String n = digits(r.cardNumber());
                if (n.length() != 16 || !luhn(n)) errors.add("Card number must be 16 digits and pass the check digit test, for example 4111 1111 1111 1111.");
                if (!validExpiry(r.expiry())) errors.add("Card expiry must be a future month in the format MM/YY, for example 12/29.");
                if (r.cvv() == null || !r.cvv().matches("^\\d{3}$")) errors.add("CVV must be 3 digits.");
                if (r.holderName() == null || r.holderName().trim().length() < 2) errors.add("Enter the card holder name.");
            }
            case UPI -> {
                if (r.upiId() == null || !r.upiId().trim().matches("^[A-Za-z0-9._-]{2,}@[A-Za-z]{2,}$"))
                    errors.add("UPI ID must look like name@okbank.");
            }
            case NETBANKING -> {
                if (r.bank() == null || !BANKS.contains(r.bank())) errors.add("Choose a bank.");
            }
        }
        return errors;
    }

    @Override
    public GatewayResult authorize(PaymentRequest r, BigDecimal amount, String reference) {
        boolean decline = amount.compareTo(new BigDecimal("200000")) > 0;
        String masked;
        switch (r.method()) {
            case CARD -> {
                String n = digits(r.cardNumber());
                masked = "XXXX XXXX XXXX " + n.substring(n.length() - 4);
                if (n.endsWith("0002")) decline = true;
            }
            case UPI -> {
                String id = r.upiId().trim();
                int at = id.indexOf('@');
                masked = id.substring(0, Math.min(2, at)) + "***" + id.substring(at);
                if (id.toLowerCase().startsWith("fail")) decline = true;
            }
            default -> {
                masked = r.bank() + " net banking";
                if (DECLINE_BANK.equals(r.bank())) decline = true;
            }
        }
        return decline
                ? new GatewayResult(false, reference, masked, "Demo authorization was declined; the ticket was not issued.")
                : new GatewayResult(true, reference, masked, "Demo authorization approved.");
    }

    private boolean validExpiry(String s) {
        if (s == null || !s.trim().matches("^(0[1-9]|1[0-2])/\\d{2}$")) return false;
        String[] p = s.trim().split("/");
        YearMonth exp = YearMonth.of(2000 + Integer.parseInt(p[1]), Integer.parseInt(p[0]));
        return !exp.isBefore(YearMonth.now(clock));
    }

    private static String digits(String s) { return s == null ? "" : s.replaceAll("[\\s-]", ""); }

    static boolean luhn(String n) {
        if (!n.matches("^\\d+$")) return false;
        int sum = 0;
        boolean dbl = false;
        for (int i = n.length() - 1; i >= 0; i--) {
            int d = n.charAt(i) - '0';
            if (dbl) { d *= 2; if (d > 9) d -= 9; }
            sum += d;
            dbl = !dbl;
        }
        return sum % 10 == 0;
    }
}
