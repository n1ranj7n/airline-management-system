package alms.ui;

import alms.domain.Entities.*;
import alms.domain.Enums.ReservationStatus;
import alms.domain.Enums.Role;
import alms.domain.Fmt;
import alms.domain.Rules.RefundQuote;
import alms.service.Documents;
import alms.service.Views.*;

import javax.swing.*;
import java.awt.*;
import java.util.List;

/**
 * R4.5 and R4.6. Passengers see their own bookings and notifications; agents see all bookings.
 * Cancellation shows the refund quote first and asks for confirmation (NF6).
 */
public class TripsPanel extends JPanel implements Refreshable {
    private final Ctx ctx;
    private final boolean staff;
    private final JTextField filter = Ui.field("", 16);
    private final DataTable<BookingRow> table;
    private final JTextArea detail = Ui.textArea(10, 40);
    private final JTextArea notes = Ui.textArea(10, 30);
    private final JButton cancelBtn, receiptBtn, passBtn;

    public TripsPanel(Ctx ctx) {
        super(new BorderLayout(8, 8));
        this.ctx = ctx;
        this.staff = ctx.user().role != Role.PASSENGER;
        setOpaque(false);

        table = new DataTable<>(
                DataTable.Col.<BookingRow>of("PNR", 80, b -> b.reservation().pnr),
                DataTable.Col.<BookingRow>of("Passenger", 130, BookingRow::passenger),
                DataTable.Col.<BookingRow>of("Flight", 70, BookingRow::flightNo),
                DataTable.Col.<BookingRow>of("Route", 90, BookingRow::route),
                DataTable.Col.<BookingRow>of("Departure", 130, b -> Fmt.dt(b.departure())),
                DataTable.Col.<BookingRow>of("Seat", 50, b -> b.reservation().seatNo),
                DataTable.Col.<BookingRow>of("Total", 90, b -> Fmt.money(b.total())),
                DataTable.Col.<BookingRow>of("Status", 120, b -> b.reservation().status.name()));

        JPanel bar = Ui.flow(Ui.bold(staff ? "Find by PNR, passenger or flight" : "Filter"), filter, Ui.primary("Search", this::refresh),
                Ui.secondary("Clear", () -> { filter.setText(""); refresh(); }));
        add(bar, BorderLayout.NORTH);

        cancelBtn = Ui.danger("Cancel booking", this::cancel);
        receiptBtn = Ui.secondary("Save receipt (PDF)", this::receipt);
        passBtn = Ui.secondary("Save boarding pass (PDF)", this::boardingPass);
        JPanel detailCard = new JPanel(new BorderLayout(0, 4));
        detailCard.setOpaque(false);
        detailCard.add(new JScrollPane(detail), BorderLayout.CENTER);
        detailCard.add(Ui.flow(cancelBtn, receiptBtn, passBtn), BorderLayout.SOUTH);

        JPanel bottom = new JPanel(new GridLayout(1, staff ? 1 : 2, 8, 0));
        bottom.setOpaque(false);
        bottom.add(Ui.card("Itinerary and ticket", detailCard));
        if (!staff) bottom.add(Ui.card("Notifications", new JScrollPane(notes)));
        bottom.setPreferredSize(new Dimension(100, 280));

        add(Ui.card(staff ? "All bookings" : "My bookings", table), BorderLayout.CENTER);
        add(bottom, BorderLayout.SOUTH);
        table.onSelect(b -> showDetail());
        detail.setText("Select a booking to see its itinerary.");
        setButtons(null);
    }

    @Override public void refresh() {
        Ui.guard(this, () -> {
            List<BookingRow> rows = ctx.app.reservations.bookings(ctx.user(), filter.getText());
            table.setRows(rows);
            if (!staff) {
                StringBuilder b = new StringBuilder();
                for (Notification n : ctx.app.reservations.notifications(ctx.user())) {
                    b.append(Fmt.dt(n.createdAt)).append('\n').append(n.message).append("\n\n");
                }
                notes.setText(b.length() == 0 ? "No notifications." : b.toString());
                notes.setCaretPosition(0);
            }
            showDetail();
        });
    }

    private void showDetail() {
        BookingRow row = table.selected();
        if (row == null) { setButtons(null); return; }
        Ui.guard(this, () -> {
            Itinerary it = ctx.app.reservations.itinerary(ctx.user(), row.reservation().pnr);
            StringBuilder b = new StringBuilder();
            b.append("PNR            ").append(it.reservation().pnr).append("   [").append(it.reservation().status).append("]\n");
            b.append("Passenger      ").append(it.passengerName()).append('\n');
            b.append("Flight         ").append(it.flight().flightNo).append("   ").append(it.route()).append('\n');
            b.append("Departure      ").append(Fmt.dt(it.flight().departureAt)).append("   Arrival ").append(Fmt.time(it.flight().arrivalAt)).append('\n');
            b.append("Seat           ").append(it.reservation().seatNo).append('\n');
            b.append("E-ticket       ").append(it.ticket() == null ? "not issued" : it.ticket().ticketNo + " (" + it.ticket().status + ")").append('\n');
            Payment p = it.payment();
            b.append("Payment        ").append(p == null ? "none" : p.status + "  " + Fmt.money(p.amount) + "  " + (p.maskedInstrument == null ? "" : p.maskedInstrument)).append('\n');
            if (it.reservation().cancelReason != null) b.append("Cancellation   ").append(it.reservation().cancelReason).append('\n');
            b.append("Fare total     ").append(Fmt.money(it.quote().total)).append('\n');
            detail.setText(b.toString());
            detail.setCaretPosition(0);
            setButtons(it);
        });
    }

    private void setButtons(Itinerary it) {
        ReservationStatus s = it == null ? null : it.reservation().status;
        boolean cancellable = s == ReservationStatus.CONFIRMED || s == ReservationStatus.HOLD || s == ReservationStatus.PENDING_PAYMENT;
        cancelBtn.setEnabled(cancellable);
        receiptBtn.setEnabled(it != null && it.payment() != null && it.ticket() != null);
        passBtn.setEnabled(s == ReservationStatus.CHECKED_IN || s == ReservationStatus.FLOWN);
    }

    private void cancel() {
        BookingRow row = table.selected();
        if (row == null) return;
        Ui.guard(this, () -> {
            long id = row.reservation().id;
            RefundQuote q = ctx.app.reservations.quoteCancellation(ctx.user(), id);
            String msg = "Cancel booking " + row.reservation().pnr + " on " + row.flightNo() + "?\n\n"
                    + "Refundable: " + Fmt.money(q.refundable()) + "\nRetained: " + Fmt.money(q.retained()) + "\n" + q.explanation()
                    + "\n\nThe seat will be released. This cannot be undone.";
            if (!Ui.confirm(this, msg, "Confirm cancellation")) return;
            CancellationResult r = ctx.app.reservations.cancel(ctx.user(), id);
            Ui.info(this, "Booking cancelled. " + (r.refund() == null ? "No payment had been taken." : "Refund of " + Fmt.money(r.refund().amount) + " recorded once against the original payment."));
            refresh();
        });
    }

    private void receipt() {
        BookingRow row = table.selected();
        if (row == null) return;
        Ui.guard(this, () -> {
            Receipt rc = ctx.app.finance.receipt(ctx.user(), row.reservation().pnr);
            Ui.savePdf(this, "receipt-" + rc.pnr() + ".pdf", "ALMS payment receipt", Documents.receiptLines(rc));
        });
    }

    private void boardingPass() {
        BookingRow row = table.selected();
        if (row == null) return;
        Ui.guard(this, () -> {
            BoardingPass bp = ctx.app.ground.boardingPass(ctx.user(), row.reservation().id);
            Ui.savePdf(this, "boarding-pass-" + bp.pnr() + ".pdf", "ALMS boarding pass " + bp.flightNo(), Documents.boardingPassLines(bp));
        });
    }
}
