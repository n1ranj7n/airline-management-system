package alms.ui;

import alms.domain.Config;
import alms.domain.Fmt;
import alms.service.Views.CrewCandidate;
import alms.service.Views.CrewRow;

import javax.swing.*;
import java.awt.*;
import java.util.List;

/** R3.4 Assign operating crew. Candidates show why they are ineligible; a failed batch saves nothing. */
public final class CrewRosterDialog {
    private CrewRosterDialog() {}

    public static void show(Ctx ctx, Component parent, long flightId, String title) {
        DataTable<CrewRow> assigned = new DataTable<>(
                DataTable.Col.<CrewRow>of("Role", 90, r -> r.assignment().assignedRole.label),
                DataTable.Col.<CrewRow>of("Employee", 90, r -> r.member().employeeNo),
                DataTable.Col.<CrewRow>of("Name", 140, r -> r.member().name),
                DataTable.Col.<CrewRow>of("Duty", 150, r -> Fmt.time(r.assignment().dutyStart) + " to " + Fmt.time(r.assignment().dutyEnd)));
        DataTable<CrewCandidate> pool = new DataTable<>(
                DataTable.Col.<CrewCandidate>of("Employee", 90, c -> c.member().employeeNo),
                DataTable.Col.<CrewCandidate>of("Name", 170, c -> c.member().name),
                DataTable.Col.<CrewCandidate>of("Role", 90, c -> c.member().role.label),
                DataTable.Col.<CrewCandidate>of("Eligible", 80, c -> c.eligible() ? "Eligible" : "No"),
                DataTable.Col.<CrewCandidate>of("Reason", 250, CrewCandidate::reason));
        pool.allowMultiple();
        JLabel summary = Ui.bold(" ");

        Runnable reload = () -> {
            List<CrewRow> rows = ctx.app.resources.crewForFlight(flightId);
            assigned.setRows(rows);
            pool.setRows(ctx.app.resources.candidates(ctx.user(), flightId));
            summary.setText("Roster: " + rows.size() + " of " + Config.requiredCrewTotal() + " required   (1 captain, 1 first officer, 2 cabin crew)");
            summary.setForeground(rows.size() >= Config.requiredCrewTotal() ? Ui.GREEN : Ui.AMBER);
        };
        reload.run();

        JButton add = Ui.success("Assign selected crew", () -> Ui.guard(parent, () -> {
            List<Long> ids = pool.selectedAll().stream().map(c -> c.member().id).toList();
            ctx.app.resources.assignCrew(ctx.user(), flightId, ids);
            reload.run();
        }));
        JButton remove = Ui.danger("Remove selected", () -> Ui.guard(parent, () -> {
            CrewRow r = assigned.selected();
            if (r == null) throw new alms.domain.ValidationException("Select an assigned crew member to remove.");
            ctx.app.resources.removeCrew(ctx.user(), r.assignment().id);
            reload.run();
        }));

        JPanel left = new JPanel(new BorderLayout(0, 4));
        left.setOpaque(false);
        left.add(assigned, BorderLayout.CENTER);
        left.add(Ui.flow(remove), BorderLayout.SOUTH);
        JPanel right = new JPanel(new BorderLayout(0, 4));
        right.setOpaque(false);
        right.add(pool, BorderLayout.CENTER);
        right.add(Ui.flow(add, Ui.hint("Hold Ctrl to select several. If one is ineligible, none are saved.")), BorderLayout.SOUTH);

        JPanel content = new JPanel(new BorderLayout(0, 8));
        content.setOpaque(false);
        content.add(summary, BorderLayout.NORTH);
        JSplitPane grid = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, Ui.card("Assigned to this flight", left),
                Ui.card("Available crew and eligibility", right));
        grid.setResizeWeight(0.38);
        grid.setDividerLocation(440);
        grid.setBorder(null);
        grid.setOpaque(false);
        grid.setPreferredSize(new Dimension(1180, 340));
        content.add(grid, BorderLayout.CENTER);
        Ui.dialog(parent, "Crew roster: " + title, content, null, null);
    }
}
