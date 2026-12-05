package alms.ui;

import alms.domain.Fmt;
import alms.service.Views.AircraftUtil;
import alms.service.Views.CrewUtil;
import alms.service.Views.Utilization;

import javax.swing.*;
import java.awt.*;
import java.time.LocalDateTime;

/** R3.5 View resource utilization. Read only: it never changes assignments. */
public class UtilizationPanel extends JPanel implements Refreshable {
    private final Ctx ctx;
    private final JTextField from = Ui.field("", 14), to = Ui.field("", 14);
    private final DataTable<AircraftUtil> aircraft = new DataTable<>(
            DataTable.Col.<AircraftUtil>of("Tail", 80, AircraftUtil::tail),
            DataTable.Col.<AircraftUtil>of("Model", 120, AircraftUtil::model),
            DataTable.Col.<AircraftUtil>of("Flights", 60, AircraftUtil::flights),
            DataTable.Col.<AircraftUtil>of("Flight hrs", 75, AircraftUtil::flightHours),
            DataTable.Col.<AircraftUtil>of("Maint. hrs", 75, AircraftUtil::maintenanceHours),
            DataTable.Col.<AircraftUtil>of("Util. %", 65, AircraftUtil::utilisationPercent),
            DataTable.Col.<AircraftUtil>of("Longest idle (h)", 110, AircraftUtil::longestIdleHours));
    private final DataTable<CrewUtil> crew = new DataTable<>(
            DataTable.Col.<CrewUtil>of("Employee", 75, CrewUtil::employeeNo),
            DataTable.Col.<CrewUtil>of("Name", 150, CrewUtil::name),
            DataTable.Col.<CrewUtil>of("Role", 100, CrewUtil::role),
            DataTable.Col.<CrewUtil>of("Duties", 55, CrewUtil::duties),
            DataTable.Col.<CrewUtil>of("Duty hours", 80, CrewUtil::dutyHours));
    private final JTextArea issues = Ui.textArea(5, 40);

    public UtilizationPanel(Ctx ctx) {
        super(new BorderLayout(8, 8));
        this.ctx = ctx;
        setOpaque(false);
        LocalDateTime now = LocalDateTime.now().withSecond(0).withNano(0);
        from.setText(now.format(Fmt.INPUT_DT));
        to.setText(now.plusDays(7).format(Fmt.INPUT_DT));
        JPanel bar = Ui.flow(Ui.bold("From"), Ui.withHint(from, "yyyy-MM-dd HH:mm"), Ui.bold("To"), Ui.withHint(to, "yyyy-MM-dd HH:mm"),
                Ui.primary("Show utilization", this::refresh));
        add(Ui.card("Period", bar), BorderLayout.NORTH);
        JPanel grid = new JPanel(new GridLayout(1, 2, 10, 0));
        grid.setOpaque(false);
        grid.add(Ui.card("Aircraft rotations and maintenance", aircraft));
        grid.add(Ui.card("Crew duties", crew));
        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, grid, Ui.card("Overlaps and unresolved flights", new JScrollPane(issues)));
        split.setResizeWeight(0.7);
        split.setBorder(null);
        split.setOpaque(false);
        add(split, BorderLayout.CENTER);
    }

    @Override public void refresh() {
        Ui.guard(this, () -> {
            Utilization u = ctx.app.reports.utilization(ctx.user(), Fmt.parseDateTime(from.getText(), "From"), Fmt.parseDateTime(to.getText(), "To"));
            aircraft.setRows(u.aircraft());
            crew.setRows(u.crew());
            issues.setText(u.issues().isEmpty() ? "No overlaps and no unresolved flights in this period." : String.join("\n", u.issues()));
            issues.setCaretPosition(0);
        });
    }
}
