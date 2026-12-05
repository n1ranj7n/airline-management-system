package alms.ui;

import alms.domain.Entities.*;
import alms.domain.Enums.Role;
import alms.domain.Fmt;
import alms.service.Documents;
import alms.service.Views.*;

import javax.swing.*;
import java.awt.*;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * UC05 and UC06 Search and reserve, then purchase. The seat is held for a fixed time with a frozen fare quote,
 * then paid through the demo gateway. Passengers book for themselves; agents choose a passenger account.
 */
public class BookingPanel extends JPanel implements Refreshable {
    private final Ctx ctx;
    private final boolean agent;
    private final JComboBox<Airport> origin = new JComboBox<>();
    private final JComboBox<Airport> dest = new JComboBox<>();
    private final JTextField date = Ui.field("", 10);
    private final JComboBox<User> passenger = new JComboBox<>();
    private final JLabel searchMsg = Ui.hint(" ");
    private final DataTable<FlightOffer> results = new DataTable<>(
            DataTable.Col.<FlightOffer>of("Flight", 70, o -> o.flight().flightNo),
            DataTable.Col.<FlightOffer>of("Route", 90, FlightOffer::route),
            DataTable.Col.<FlightOffer>of("Departs", 130, o -> Fmt.dt(o.flight().departureAt)),
            DataTable.Col.<FlightOffer>of("Arrives", 70, o -> Fmt.time(o.flight().arrivalAt)),
            DataTable.Col.<FlightOffer>of("Seats left", 70, FlightOffer::seatsLeft),
            DataTable.Col.<FlightOffer>of("Fare", 90, o -> Fmt.money(o.totalFare())),
            DataTable.Col.<FlightOffer>of("Status", 80, o -> o.flight().status.name()));
    private final SeatMapPanel seatMap = new SeatMapPanel();
    private final JLabel pickLabel = Ui.bold("Select a flight, then a seat.");
    private final JTextArea holdInfo = Ui.textArea(8, 30);
    private final JLabel countdown = new JLabel(" ");
    private final JButton holdBtn, payBtn, releaseBtn;
    private final javax.swing.Timer ticker;

    private long flightId = -1;
    private Reservation hold;           // current hold, if any
    private Itinerary holdDetail;

    public BookingPanel(Ctx ctx) {
        super(new BorderLayout(8, 8));
        this.ctx = ctx;
        this.agent = ctx.user().role == Role.RESERVATION_AGENT;
        setOpaque(false);

        origin.setPreferredSize(new Dimension(190, 28));
        dest.setPreferredSize(new Dimension(190, 28));
        passenger.setPreferredSize(new Dimension(190, 28));
        // search form
        JPanel search = Ui.flow(Ui.bold("From"), origin, Ui.bold("To"), dest, Ui.bold("Date"), Ui.withHint(date, "yyyy-MM-dd"));
        if (agent) { search.add(Ui.bold("Passenger")); search.add(passenger); }
        search.add(Ui.primary("Search flights", this::search));
        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        top.add(Ui.card(agent ? "Assisted booking: search inventory" : "Search flights", search), BorderLayout.CENTER);
        top.add(searchMsg, BorderLayout.SOUTH);
        add(top, BorderLayout.NORTH);

        // left: results and hold summary
        holdBtn = Ui.success("Hold seat and review fare", this::holdSeat);
        payBtn = Ui.primary("Proceed to payment", this::pay);
        releaseBtn = Ui.secondary("Release seat", this::release);
        holdInfo.setText("No seat held yet.");
        JPanel holdButtons = Ui.flow(holdBtn, payBtn, releaseBtn);
        JPanel holdCard = new JPanel(new BorderLayout(0, 4));
        holdCard.setOpaque(false);
        holdCard.add(pickLabel, BorderLayout.NORTH);
        holdCard.add(new JScrollPane(holdInfo), BorderLayout.CENTER);
        JPanel south = new JPanel(new BorderLayout());
        south.setOpaque(false);
        south.add(countdown, BorderLayout.NORTH);
        south.add(holdButtons, BorderLayout.CENTER);
        holdCard.add(south, BorderLayout.SOUTH);

        JSplitPane left = new JSplitPane(JSplitPane.VERTICAL_SPLIT, Ui.card("Available flights", results), Ui.card("Seat hold and fare", holdCard));
        left.setResizeWeight(0.42);
        left.setBorder(null);
        left.setOpaque(false);

        JSplitPane center = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, left, Ui.card("Seat map", seatMap));
        center.setResizeWeight(0.62);
        center.setBorder(null);
        center.setOpaque(false);
        add(center, BorderLayout.CENTER);

        results.onSelect(o -> {
            if (o != null) selectFlight(o.flight().id);
        });
        seatMap.onPick(s -> updateButtons());
        ticker = new javax.swing.Timer(1000, e -> tick());
        updateButtons();
    }

    @Override public void refresh() {
        Airport o = (Airport) origin.getSelectedItem(), d = (Airport) dest.getSelectedItem();
        origin.removeAllItems();
        dest.removeAllItems();
        for (Airport a : ctx.app.ops.airports()) { origin.addItem(a); dest.addItem(a); }
        selectAirport(origin, o == null ? "DEL" : o.iata);
        selectAirport(dest, d == null ? "BOM" : d.iata);
        if (date.getText().isBlank()) date.setText(LocalDate.now().plusDays(2).format(Fmt.INPUT_D));
        if (agent) {
            passenger.removeAllItems();
            for (User u : ctx.app.auth.passengers(ctx.user())) passenger.addItem(u);
        }
    }

    private void selectAirport(JComboBox<Airport> box, String iata) {
        for (int i = 0; i < box.getItemCount(); i++) if (box.getItemAt(i).iata.equals(iata)) box.setSelectedIndex(i);
    }

    private void search() {
        Ui.guard(this, () -> {
            clearHold(true);
            Airport o = (Airport) origin.getSelectedItem(), d = (Airport) dest.getSelectedItem();
            LocalDate day = Fmt.parseDate(date.getText(), "Travel date");
            List<FlightOffer> offers = ctx.app.reservations.search(ctx.user(), o == null ? null : o.iata, d == null ? null : d.iata, day);
            seatMap.clear();
            flightId = -1;   // reset first, so the re-selected row below reloads its seat map
            results.setRows(offers);
            searchMsg.setText(offers.isEmpty() ? "No bookable flights for this route and date. Try another date." : offers.size() + " flight(s) found. Select one to see its seat map.");
            if (!offers.isEmpty()) results.select(0);
        });
    }

    private void selectFlight(long id) {
        if (id == flightId) return;
        if (hold != null) release();
        flightId = id;
        loadSeatMap();
    }

    private void loadSeatMap() {
        Ui.guard(this, () -> {
            if (flightId < 0) return;
            SeatMap sm = ctx.app.reservations.seatMap(ctx.user(), flightId);
            seatMap.show(sm.seats(), sm.taken().keySet(), hold == null ? null : hold.seatNo);
            pickLabel.setText("Flight " + sm.flight().flightNo + ": " + (sm.seats().size() - sm.taken().size()) + " of " + sm.seats().size() + " seats free");
            updateButtons();
        });
    }

    private void holdSeat() {
        Ui.guard(this, () -> {
            String seat = seatMap.selected();
            if (seat == null) throw new alms.domain.ValidationException("Select a seat from the seat map.");
            Long pax = agent ? (passenger.getSelectedItem() == null ? null : ((User) passenger.getSelectedItem()).id) : null;
            try {
                hold = ctx.app.reservations.holdSeat(ctx.user(), flightId, seat, pax);
            } catch (RuntimeException e) {
                loadSeatMap(); // another buyer may have taken the seat: show the fresh map
                throw e;
            }
            holdDetail = ctx.app.reservations.itinerary(ctx.user(), hold.pnr);
            showHold();
            ticker.start();
            loadSeatMap();
        });
    }

    private void showHold() {
        FareQuote q = holdDetail.quote();
        StringBuilder b = new StringBuilder();
        b.append("PNR          ").append(hold.pnr).append('\n');
        b.append("Passenger    ").append(holdDetail.passengerName()).append('\n');
        b.append("Flight       ").append(holdDetail.flight().flightNo).append("  ").append(holdDetail.route()).append('\n');
        b.append("Departure    ").append(Fmt.dt(holdDetail.flight().departureAt)).append('\n');
        b.append("Seat         ").append(hold.seatNo).append("\n\n");
        for (FareLine l : q.lines) b.append(String.format("%-18s %12s%n", l.label, Fmt.money(l.amount)));
        b.append(String.format("%-18s %12s%n", "Total", Fmt.money(q.total)));
        holdInfo.setText(b.toString());
        holdInfo.setCaretPosition(0);
        updateButtons();
    }

    private void tick() {
        if (hold == null) { ticker.stop(); return; }
        Duration left = Duration.between(LocalDateTime.now(ctx.app.clock), hold.holdExpiresAt);
        if (left.isNegative() || left.isZero()) {
            ticker.stop();
            countdown.setText("The seat hold has expired and the seat was released.");
            countdown.setForeground(Ui.RED);
            clearHold(false);
            loadSeatMap();
        } else {
            countdown.setText("Fare frozen. Seat held for " + Fmt.duration(left).replaceAll("^0h ", "") + " more. Complete payment before it expires.");
            countdown.setForeground(Ui.AMBER);
        }
    }

    private void pay() {
        if (hold == null) return;
        Reservation current = hold;
        FareQuote q = holdDetail.quote();
        PurchaseResult[] out = new PurchaseResult[1];
        String summary = "Flight " + holdDetail.flight().flightNo + "  " + holdDetail.route() + "  seat " + hold.seatNo + "  PNR " + hold.pnr;
        boolean done;
        try {
            done = PaymentDialog.show(this, summary, q.lines, q.total, req -> out[0] = ctx.app.reservations.payAndIssue(ctx.user(), current.id, req));
        } catch (RuntimeException e) {
            Ui.error(this, Ui.describe(e));
            return;
        }
        if (!done || out[0] == null) return;
        ticker.stop();
        PurchaseResult r = out[0];
        String pnr = current.pnr;
        clearHold(true);
        if (r.approved()) {
            Object[] options = {"Save receipt as PDF", "Close"};
            int choice = JOptionPane.showOptionDialog(this,
                    "Booking confirmed.\n\nPNR: " + pnr + "\nE-ticket: " + r.ticket().ticketNo + "\nSeat: " + r.reservation().seatNo
                            + "\nAmount paid: " + Fmt.money(r.payment().amount) + "\nReference: " + r.payment().gatewayReference
                            + "\n\n" + alms.domain.Config.SIMULATOR_DISCLAIMER,
                    "Ticket issued", JOptionPane.DEFAULT_OPTION, JOptionPane.INFORMATION_MESSAGE, null, options, options[1]);
            if (choice == 0) {
                Ui.guard(this, () -> {
                    Receipt rc = ctx.app.finance.receipt(ctx.user(), pnr);
                    Ui.savePdf(this, "receipt-" + pnr + ".pdf", "ALMS payment receipt", Documents.receiptLines(rc));
                });
            }
        } else {
            Ui.error(this, r.message() + "\nThe seat was released. You can choose a seat and try again.");
        }
        loadSeatMap();
        search();
    }

    private void release() {
        if (hold == null) return;
        Ui.guard(this, () -> {
            ctx.app.reservations.releaseHold(ctx.user(), hold.id);
            clearHold(true);
            loadSeatMap();
        });
    }

    private void clearHold(boolean resetText) {
        hold = null;
        holdDetail = null;
        ticker.stop();
        if (resetText) {
            holdInfo.setText("No seat held yet.");
            countdown.setText(" ");
        }
        updateButtons();
    }

    private void updateButtons() {
        boolean holding = hold != null;
        holdBtn.setEnabled(!holding && seatMap.selected() != null && flightId >= 0);
        payBtn.setEnabled(holding);
        releaseBtn.setEnabled(holding);
    }
}
