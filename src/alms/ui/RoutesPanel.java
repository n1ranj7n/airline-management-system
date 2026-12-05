package alms.ui;

import alms.domain.Entities.Airport;
import alms.domain.Entities.Route;
import alms.domain.Enums.Role;

import javax.swing.*;
import java.awt.*;

/** R2.1 Maintain route, plus airport reference data for administrators. */
public class RoutesPanel extends JPanel implements Refreshable {
    private final Ctx ctx;
    private final DataTable<Airport> airports = new DataTable<>(
            DataTable.Col.<Airport>of("Code", 50, a -> a.iata),
            DataTable.Col.<Airport>of("Airport", 230, a -> a.name),
            DataTable.Col.<Airport>of("City", 100, a -> a.city),
            DataTable.Col.<Airport>of("Status", 60, a -> a.active ? "Active" : "Inactive"));
    private final DataTable<Route> routes;

    public RoutesPanel(Ctx ctx) {
        super(new BorderLayout(8, 8));
        this.ctx = ctx;
        setOpaque(false);
        routes = new DataTable<>(
                DataTable.Col.<Route>of("Route", 120, r -> ctx.app.ops.routeLabel(r)),
                DataTable.Col.<Route>of("Planned duration", 110, r -> r.durationMin + " min"),
                DataTable.Col.<Route>of("Status", 80, r -> r.active ? "Active" : "Inactive"));

        boolean admin = ctx.user().role == Role.ADMIN;
        JPanel airportButtons = Ui.flow();
        if (admin) airportButtons.add(Ui.success("Add airport", this::addAirport));
        JPanel left = new JPanel(new BorderLayout(0, 4));
        left.setOpaque(false);
        left.add(airports, BorderLayout.CENTER);
        left.add(airportButtons, BorderLayout.SOUTH);

        JPanel right = new JPanel(new BorderLayout(0, 4));
        right.setOpaque(false);
        right.add(routes, BorderLayout.CENTER);
        right.add(Ui.flow(Ui.success("Add route", this::addRoute), Ui.secondary("Edit selected route", this::editRoute),
                Ui.hint("Origin and destination must differ; an active pair cannot be duplicated.")), BorderLayout.SOUTH);

        JPanel grid = new JPanel(new GridLayout(1, 2, 10, 0));
        grid.setOpaque(false);
        grid.add(Ui.card("Airports (reference data)", left));
        grid.add(Ui.card("Routes", right));
        add(grid, BorderLayout.CENTER);
    }

    @Override public void refresh() {
        airports.setRows(ctx.app.ops.airports());
        routes.setRows(ctx.app.ops.routes());
    }

    private void addAirport() {
        JTextField code = Ui.field("", 5), name = Ui.field("", 22), city = Ui.field("", 14), country = Ui.field("India", 14);
        JPanel form = Ui.form("IATA code", Ui.withHint(code, "3 letters, e.g. PNQ"), "Airport name", name, "City", city, "Country", country);
        Ui.dialog(this, "Add airport", form, "Add", () ->
                ctx.app.ops.addAirport(ctx.user(), code.getText(), name.getText(), city.getText(), country.getText()));
        refresh();
    }

    private void addRoute() {
        JComboBox<Airport> o = new JComboBox<>(), d = new JComboBox<>();
        for (Airport a : ctx.app.ops.airports()) { o.addItem(a); d.addItem(a); }
        if (d.getItemCount() > 1) d.setSelectedIndex(1);
        JTextField minutes = Ui.field("120", 6);
        JPanel form = Ui.form("Origin", o, "Destination", d, "Planned duration", Ui.withHint(minutes, "minutes"));
        Ui.dialog(this, "Add route", form, "Add", () ->
                ctx.app.ops.saveRoute(ctx.user(), ((Airport) o.getSelectedItem()).iata, ((Airport) d.getSelectedItem()).iata,
                        Ui.integer(minutes.getText(), "Planned duration")));
        refresh();
    }

    private void editRoute() {
        Route r = routes.selected();
        if (r == null) { Ui.info(this, "Select a route first."); return; }
        JTextField minutes = Ui.field(String.valueOf(r.durationMin), 6);
        JCheckBox active = new JCheckBox("Route is active", r.active);
        active.setOpaque(false);
        JPanel form = Ui.form("Route", Ui.bold(ctx.app.ops.routeLabel(r)), "Planned duration", Ui.withHint(minutes, "minutes"), "", active);
        long id = r.id;
        Ui.dialog(this, "Edit route", form, "Save", () ->
                ctx.app.ops.updateRoute(ctx.user(), id, Ui.integer(minutes.getText(), "Planned duration"), active.isSelected()));
        refresh();
    }
}
