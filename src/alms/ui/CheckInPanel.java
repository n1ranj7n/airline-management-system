package alms.ui;

import alms.domain.Entities.*;
import alms.domain.Enums.FlightStatus;
import alms.domain.Fmt;
import alms.service.Documents;
import alms.service.Views.BoardingPass;
import alms.service.Views.GroundView;
import alms.service.Views.Itinerary;

import javax.swing.*;
import java.awt.*;

/** UC08 Check in passenger: R5.1 retrieve booking, R5.2 check in, R5.3 boarding pass. */
public class CheckInPanel extends JPanel implements Refreshable {
    private final Ctx ctx;
    private final JTextField ref = Ui.field("", 16);
    private final JLabel message = new JLabel(" ");
    private final JTextArea info = Ui.textArea(12, 36);
    private final JLabel window = Ui.bold(" ");
    private final JLabel eligibility = new JLabel(" ");
    private final JCheckBox identity = new JCheckBox("Passenger identity confirmed against the demonstration policy");
    private final JButton checkBtn, passBtn, saveBtn, boardBtn, departBtn;
    private final JTextArea passView = Ui.textArea(12, 40);

    private GroundView current;
    private BoardingPass lastPass;

    public CheckInPanel(Ctx ctx) {
        super(new BorderLayout(8, 8));
        this.ctx = ctx;
        setOpaque(false);
        identity.setOpaque(false);

        JPanel bar = Ui.flow(Ui.bold("PNR or ticket number"), Ui.withHint(ref, "e.g. K3M9TD or 098-0000000001"),
                Ui.primary("Retrieve booking", this::retrieve), Ui.secondary("Clear", this::clear));
        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        top.add(Ui.card("Retrieve booking", bar), BorderLayout.CENTER);
        message.setForeground(Ui.RED);
        message.setFont(Ui.BOLD);
        top.add(message, BorderLayout.SOUTH);
        add(top, BorderLayout.NORTH);

        checkBtn = Ui.success("Check in passenger", this::checkIn);
        passBtn = Ui.secondary("Generate boarding pass", this::boardingPass);
        saveBtn = Ui.secondary("Save boarding pass (PDF)", this::savePass);
        boardBtn = Ui.secondary("Open boarding for this flight", () -> flight(FlightStatus.BOARDING));
        departBtn = Ui.secondary("Record departure", () -> flight(FlightStatus.DEPARTED));

        JPanel left = new JPanel(new BorderLayout(0, 6));
        left.setOpaque(false);
        JPanel head = new JPanel(new GridLayout(2, 1));
        head.setOpaque(false);
        head.add(window);
        head.add(eligibility);
        left.add(head, BorderLayout.NORTH);
        left.add(new JScrollPane(info), BorderLayout.CENTER);
        JPanel actions = new JPanel(new GridLayout(3, 1));
        actions.setOpaque(false);
        actions.add(identity);
        actions.add(Ui.flow(checkBtn, passBtn));
        actions.add(Ui.flow(boardBtn, departBtn));
        left.add(actions, BorderLayout.SOUTH);

        JPanel right = new JPanel(new BorderLayout(0, 6));
        right.setOpaque(false);
        right.add(new JScrollPane(passView), BorderLayout.CENTER);
        right.add(Ui.flow(saveBtn), BorderLayout.SOUTH);

        JPanel grid = new JPanel(new GridLayout(1, 2, 10, 0));
        grid.setOpaque(false);
        grid.add(Ui.card("Booking and eligibility", left));
        grid.add(Ui.card("Boarding pass", right));
        add(grid, BorderLayout.CENTER);
        identity.addActionListener(e -> updateButtons());
        clear();
    }

    @Override public void refresh() { /* nothing to preload */ }

    private void clear() {
        current = null;
        lastPass = null;
        ref.setText("");
        message.setText(" ");
        info.setText("Enter a PNR or ticket number to retrieve a booking.");
        passView.setText("");
        window.setText(" ");
        eligibility.setText(" ");
        identity.setSelected(false);
        updateButtons();
    }

    /** A failed lookup clears the previous passenger details so stale data is never shown (R5.1). */
    private void retrieve() {
        try {
            current = ctx.app.ground.retrieve(ctx.user(), ref.getText());
            lastPass = null;
            passView.setText("");
            message.setText(" ");
            render();
        } catch (RuntimeException e) {
            current = null;
            lastPass = null;
            info.setText("");
            passView.setText("");
            window.setText(" ");
            eligibility.setText(" ");
            message.setText(Ui.describe(e));
            updateButtons();
        }
    }

    private void render() {
        Itinerary it = current.itinerary();
        StringBuilder b = new StringBuilder();
        b.append("PNR              ").append(it.reservation().pnr).append('\n');
        b.append("Passenger        ").append(it.passengerName()).append('\n');
        b.append("Flight           ").append(it.flight().flightNo).append("  ").append(it.route()).append("  [").append(it.flight().status).append("]\n");
        b.append("Departure        ").append(Fmt.dt(it.flight().departureAt)).append('\n');
        b.append("Seat             ").append(it.reservation().seatNo).append('\n');
        b.append("E-ticket         ").append(it.ticket().ticketNo).append("  (").append(it.ticket().status).append(")\n");
        b.append("Booking status   ").append(it.reservation().status).append('\n');
        b.append("Payment          ").append(it.payment() == null ? "none" : it.payment().status + "  " + Fmt.money(it.payment().amount)).append('\n');
        if (current.checkIn() != null) b.append("Boarding seq.    ").append(current.checkIn().boardingSequence).append('\n');
        b.append("Checked bags     ").append(current.bags().size()).append('\n');
        info.setText(b.toString());
        info.setCaretPosition(0);
        window.setText("Check-in window: " + current.window() + "   (opens 24 h and closes 60 min before departure)");
        if (current.blocker() == null) {
            eligibility.setText("Eligible: ticket, payment, flight status and window are all valid.");
            eligibility.setForeground(Ui.GREEN);
        } else {
            eligibility.setText("<html>" + current.blocker() + "</html>");
            eligibility.setForeground(Ui.RED);
        }
        eligibility.setFont(Ui.BOLD);
        updateButtons();
    }

    private void updateButtons() {
        boolean has = current != null;
        checkBtn.setEnabled(has && current.blocker() == null && identity.isSelected());
        passBtn.setEnabled(has && current.checkIn() != null);
        saveBtn.setEnabled(lastPass != null);
        boardBtn.setEnabled(has);
        departBtn.setEnabled(has);
    }

    private void checkIn() {
        Ui.guard(this, () -> {
            CheckIn c = ctx.app.ground.checkIn(ctx.user(), current.itinerary().reservation().id, identity.isSelected());
            ref.setText(current.itinerary().reservation().pnr);
            current = ctx.app.ground.retrieve(ctx.user(), current.itinerary().reservation().pnr);
            render();
            boardingPass();
            Ui.info(this, "Checked in. Boarding sequence " + c.boardingSequence + ".");
        });
    }

    private void boardingPass() {
        Ui.guard(this, () -> {
            lastPass = ctx.app.ground.boardingPass(ctx.user(), current.itinerary().reservation().id);
            passView.setText(render(lastPass));
            updateButtons();
        });
    }

    private static String render(BoardingPass b) {
        String bar = "+" + "-".repeat(50) + "+\n";
        StringBuilder s = new StringBuilder(bar);
        String[] lines = {
                "AIRLINE MANAGEMENT SYSTEM         BOARDING PASS",
                "",
                "Passenger : " + b.passenger().toUpperCase(),
                "Flight    : " + b.flightNo() + "      " + b.origin() + " to " + b.destination(),
                "Departure : " + Fmt.dt(b.departure()),
                "Boarding  : " + Fmt.dt(b.boardingTime()),
                "Gate      : " + b.gate() + "     Terminal: " + b.terminal(),
                "Seat      : " + b.seat() + "     Sequence: " + b.sequence(),
                "PNR       : " + b.pnr() + "   Ticket " + b.ticketNo()};
        for (String l : lines) s.append(String.format("| %-48s |%n", l));
        s.append(bar);
        return s.toString();
    }

    private void savePass() {
        if (lastPass == null) return;
        Ui.savePdf(this, "boarding-pass-" + lastPass.pnr() + ".pdf", "ALMS boarding pass " + lastPass.flightNo(), Documents.boardingPassLines(lastPass));
    }

    private void flight(FlightStatus target) {
        if (current == null) return;
        Ui.guard(this, () -> {
            ctx.app.ops.updateStatus(ctx.user(), current.itinerary().flight().id, target);
            Ui.info(this, "Flight " + current.itinerary().flight().flightNo + " is now " + target + ".");
            retrieve();
        });
    }
}
