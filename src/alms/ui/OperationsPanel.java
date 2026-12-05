package alms.ui;

import alms.domain.Entities.*;
import alms.domain.Enums.FlightStatus;
import alms.domain.Enums.Role;
import alms.domain.Fmt;
import alms.service.Views.FlightRow;

import javax.swing.*;
import java.awt.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Operations board (R2.5) with flight creation (R2.2), status changes (R2.4), aircraft and crew allocation (R2.3, R3.4). */
public class OperationsPanel extends JPanel implements Refreshable {
    private final Ctx ctx;
    private final JTextField date = Ui.field("", 9), flightText = Ui.field("", 7), tailText = Ui.field("", 8);
    private final JComboBox<String> origin = new JComboBox<>(), dest = new JComboBox<>();
    private final JComboBox<Object> status = new JComboBox<>();
    private final DataTable<FlightRow> table = new DataTable<>(
            DataTable.Col.<FlightRow>of("Flight", 65, r -> r.flight().flightNo),
            DataTable.Col.<FlightRow>of("Route", 85, FlightRow::route),
            DataTable.Col.<FlightRow>of("Departure", 125, r -> Fmt.dt(r.flight().departureAt)),
            DataTable.Col.<FlightRow>of("Arrival", 60, r -> Fmt.time(r.flight().arrivalAt)),
            DataTable.Col.<FlightRow>of("Aircraft", 80, FlightRow::aircraft),
            DataTable.Col.<FlightRow>of("Crew", 45, r -> r.crewAssigned() + "/" + r.crewRequired()),
            DataTable.Col.<FlightRow>of("Booked", 70, r -> r.booked() + "/" + r.flight().capacity),
            DataTable.Col.<FlightRow>of("Gate", 45, r -> r.flight().gate == null ? "Pending" : r.flight().gate),
            DataTable.Col.<FlightRow>of("Status", 85, r -> r.flight().status.name()),
            DataTable.Col.<FlightRow>of("Readiness", 170, FlightRow::readiness));

    public OperationsPanel(Ctx ctx) {
        super(new BorderLayout(8, 8));
        this.ctx = ctx;
        setOpaque(false);
        origin.setPreferredSize(new Dimension(80, 28));
        dest.setPreferredSize(new Dimension(80, 28));

        JPanel filters = Ui.flow(Ui.bold("Date"), Ui.withHint(date, "yyyy-MM-dd"), Ui.bold("From"), origin, Ui.bold("To"), dest,
                Ui.bold("Status"), status, Ui.bold("Flight"), flightText, Ui.bold("Tail"), tailText,
                Ui.primary("Search", this::refresh), Ui.secondary("Clear", this::clear));
        add(Ui.card("Operations board filters (a search never changes data)", filters), BorderLayout.NORTH);
        add(Ui.card("Flights", table), BorderLayout.CENTER);

        JPanel row1 = Ui.flow(
                Ui.success("Create flight", this::createFlight),
                Ui.secondary("Edit gate or fare", this::edit),
                Ui.secondary("Assign aircraft", this::assignAircraft),
                Ui.secondary("Crew roster", this::roster));
        JPanel row2 = Ui.flow(
                Ui.secondary("Publish draft", () -> setStatus(FlightStatus.SCHEDULED)),
                Ui.secondary("Record delay", () -> setStatus(FlightStatus.DELAYED)),
                Ui.secondary("Open boarding", () -> setStatus(FlightStatus.BOARDING)),
                Ui.secondary("Record departure", () -> setStatus(FlightStatus.DEPARTED)),
                Ui.danger("Cancel flight", this::cancelFlight));
        JPanel south = new JPanel(new GridLayout(2, 1));
        south.setOpaque(false);
        south.add(row1);
        south.add(row2);
        add(south, BorderLayout.SOUTH);
    }

    @Override public void refresh() {
        if (origin.getItemCount() == 0) {
            origin.addItem("");
            dest.addItem("");
            for (Airport a : ctx.app.ops.airports()) { origin.addItem(a.iata); dest.addItem(a.iata); }
            status.addItem("All");
            for (FlightStatus s : FlightStatus.values()) status.addItem(s);
        }
        Ui.guard(this, () -> {
            LocalDate d = date.getText().isBlank() ? null : Fmt.parseDate(date.getText(), "Date");
            FlightStatus st = status.getSelectedItem() instanceof FlightStatus s ? s : null;
            table.setRows(ctx.app.ops.board(ctx.user(), d, (String) origin.getSelectedItem(), (String) dest.getSelectedItem(), st,
                    flightText.getText(), tailText.getText()));
        });
    }

    private void clear() {
        date.setText("");
        flightText.setText("");
        tailText.setText("");
        origin.setSelectedIndex(0);
        dest.setSelectedIndex(0);
        status.setSelectedIndex(0);
        refresh();
    }

    private FlightRow need() {
        FlightRow r = table.selected();
        if (r == null) Ui.info(this, "Select a flight in the table first.");
        return r;
    }

    private record RouteItem(Route route, String label) {
        @Override public String toString() { return label + "  (" + route.durationMin + " min)"; }
    }

    private void createFlight() {
        Ui.guard(this, () -> {
            JComboBox<RouteItem> routes = new JComboBox<>();
            for (Route r : ctx.app.ops.routes()) if (r.active) routes.addItem(new RouteItem(r, ctx.app.ops.routeLabel(r)));
            JTextField no = Ui.field("AL ", 8);
            LocalDateTime dep0 = LocalDateTime.now().plusDays(1).withHour(9).withMinute(0).withSecond(0).withNano(0);
            JTextField dep = Ui.field(dep0.format(Fmt.INPUT_DT), 14), arr = Ui.field("", 14);
            JTextField fare = Ui.field("4500", 8), cap = Ui.field("180", 5);
            JCheckBox publish = new JCheckBox("Publish now (otherwise save as DRAFT)", true);
            publish.setOpaque(false);
            Runnable suggest = () -> {
                try {
                    RouteItem ri = (RouteItem) routes.getSelectedItem();
                    arr.setText(Fmt.parseDateTime(dep.getText(), "Departure").plusMinutes(ri.route().durationMin).format(Fmt.INPUT_DT));
                } catch (RuntimeException ignored) { /* leave the field for the user to correct */ }
            };
            suggest.run();
            routes.addActionListener(e -> suggest.run());
            JPanel arrRow = new JPanel(new BorderLayout(6, 0));
            arrRow.setOpaque(false);
            arrRow.add(arr, BorderLayout.CENTER);
            arrRow.add(Ui.secondary("Suggest", suggest), BorderLayout.EAST);
            JPanel form = Ui.form("Flight number", Ui.withHint(no, "e.g. AL 204"), "Route", routes,
                    "Departure", Ui.withHint(dep, "yyyy-MM-dd HH:mm"), "Arrival", arrRow,
                    "Base fare", Ui.withHint(fare, "INR, before tax"), "Capacity", Ui.withHint(cap, "seats; set by aircraft later"), "", publish);
            Ui.dialog(this, "Create flight", form, "Create flight", () -> {
                RouteItem ri = (RouteItem) routes.getSelectedItem();
                if (ri == null) throw new alms.domain.ValidationException("Select a valid origin and destination.");
                ctx.app.ops.createFlight(ctx.user(), no.getText(), ri.route().id, Fmt.parseDateTime(dep.getText(), "Departure"),
                        Fmt.parseDateTime(arr.getText(), "Arrival"), Ui.decimal(fare.getText(), "Base fare"),
                        Ui.integer(cap.getText(), "Capacity"), publish.isSelected());
            });
            refresh();
        });
    }

    private void edit() {
        FlightRow r = need();
        if (r == null) return;
        JTextField gate = Ui.field(r.flight().gate == null ? "" : r.flight().gate, 6);
        JTextField fare = Ui.field(r.flight().baseFare.toPlainString(), 8);
        JPanel form = Ui.form("Gate", Ui.withHint(gate, "e.g. B12, blank = pending"), "Base fare", Ui.withHint(fare, "applies to new quotes only"));
        long id = r.flight().id;
        Ui.dialog(this, "Edit " + r.flight().flightNo, form, "Save", () ->
                ctx.app.ops.updateFlight(ctx.user(), id, gate.getText(), Ui.decimal(fare.getText(), "Base fare")));
        refresh();
    }

    private void assignAircraft() {
        FlightRow r = need();
        if (r == null) return;
        JComboBox<Object> box = new JComboBox<>();
        box.addItem("None (clear assignment)");
        for (Aircraft a : ctx.app.resources.aircraft()) box.addItem(a);
        for (int i = 0; i < box.getItemCount(); i++) {
            if (box.getItemAt(i) instanceof Aircraft a && r.flight().aircraftId != null && a.id == r.flight().aircraftId) box.setSelectedIndex(i);
        }
        JPanel p = new JPanel(new BorderLayout(0, 6));
        p.setOpaque(false);
        p.add(Ui.bold("Flight " + r.flight().flightNo + "  " + r.route() + "  " + Fmt.dt(r.flight().departureAt)), BorderLayout.NORTH);
        p.add(Ui.form("Aircraft", box), BorderLayout.CENTER);
        p.add(Ui.hint("<html>Checked: serviceability, seat capacity, maintenance blocks, overlapping flights and the "
                + alms.domain.Config.TURNAROUND_BUFFER.toMinutes() + " minute turnaround. A conflict leaves the old assignment unchanged.</html>"), BorderLayout.SOUTH);
        long id = r.flight().id;
        Ui.dialog(this, "Assign aircraft", p, "Assign", () ->
                ctx.app.resources.allocateAircraft(ctx.user(), id, box.getSelectedItem() instanceof Aircraft a ? a.id : null));
        refresh();
    }

    private void roster() {
        FlightRow r = need();
        if (r == null) return;
        CrewRosterDialog.show(ctx, this, r.flight().id, r.flight().flightNo + "  " + r.route());
        refresh();
    }

    private void setStatus(FlightStatus target) {
        FlightRow r = need();
        if (r == null) return;
        Ui.guard(this, () -> {
            ctx.app.ops.updateStatus(ctx.user(), r.flight().id, target);
            refresh();
        });
    }

    private void cancelFlight() {
        FlightRow r = need();
        if (r == null) return;
        JTextField reason = Ui.field("", 28);
        JPanel p = new JPanel(new BorderLayout(0, 6));
        p.setOpaque(false);
        p.add(Ui.bold("Cancel flight " + r.flight().flightNo + " (" + r.booked() + " seats booked)"), BorderLayout.NORTH);
        p.add(Ui.form("Reason", reason), BorderLayout.CENTER);
        p.add(Ui.hint("<html>Every paid booking is cancelled with a full refund, seats are released and each passenger is notified. This cannot be undone.</html>"), BorderLayout.SOUTH);
        long id = r.flight().id;
        int[] refunded = {-1};
        if (Ui.dialog(this, "Cancel flight", p, "Cancel flight", () -> refunded[0] = ctx.app.ops.cancelFlight(ctx.user(), id, reason.getText()))) {
            Ui.info(this, "Flight cancelled. " + refunded[0] + " booking(s) were refunded in full and the passengers were notified.");
        }
        refresh();
    }
}
