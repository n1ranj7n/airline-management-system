package alms.ui;

import alms.domain.Entities.*;
import alms.domain.Enums.AircraftStatus;
import alms.domain.Enums.CrewRole;
import alms.domain.Enums.Role;
import alms.domain.Fmt;
import alms.service.Views.MaintenanceResult;

import javax.swing.*;
import java.awt.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/** M3 Fleet and Crew: R3.1 register aircraft, R3.2 maintenance blocks, R3.3 register crew. */
public class FleetCrewPanel extends JPanel implements Refreshable {
    private final Ctx ctx;
    private final boolean admin;
    private final DataTable<Aircraft> aircraft = new DataTable<>(
            DataTable.Col.<Aircraft>of("Tail", 80, a -> a.tailNumber),
            DataTable.Col.<Aircraft>of("Model", 130, a -> a.model),
            DataTable.Col.<Aircraft>of("Type", 60, a -> a.typeCode),
            DataTable.Col.<Aircraft>of("Seats", 50, a -> a.seatCapacity),
            DataTable.Col.<Aircraft>of("Status", 120, a -> a.status.name()),
            DataTable.Col.<Aircraft>of("Notes", 180, a -> a.notes));
    private final DataTable<MaintenanceBlock> blocks = new DataTable<>(
            DataTable.Col.<MaintenanceBlock>of("From", 130, b -> Fmt.dt(b.startAt)),
            DataTable.Col.<MaintenanceBlock>of("To", 130, b -> Fmt.dt(b.endAt)),
            DataTable.Col.<MaintenanceBlock>of("Reason", 140, b -> b.reason));
    private final DataTable<CrewMember> crew = new DataTable<>(
            DataTable.Col.<CrewMember>of("Employee", 75, c -> c.employeeNo),
            DataTable.Col.<CrewMember>of("Name", 160, c -> c.name),
            DataTable.Col.<CrewMember>of("Role", 100, c -> c.role.label),
            DataTable.Col.<CrewMember>of("Account", 75, c -> c.active ? "Active" : "Inactive"),
            DataTable.Col.<CrewMember>of("Medical until", 100, c -> Fmt.d(c.medicalValidUntil)),
            DataTable.Col.<CrewMember>of("Qualifications", 300, c -> c.qualifications.stream()
                    .map(q -> q.code + " until " + Fmt.d(q.validUntil)).collect(Collectors.joining(";  "))));

    public FleetCrewPanel(Ctx ctx) {
        super(new BorderLayout(8, 8));
        this.ctx = ctx;
        this.admin = ctx.user().role == Role.ADMIN;
        setOpaque(false);

        JPanel fleetButtons = Ui.flow();
        if (admin) fleetButtons.add(Ui.success("Register aircraft", this::registerAircraft));
        fleetButtons.add(Ui.secondary("Toggle serviceable", this::toggleStatus));
        fleetButtons.add(Ui.secondary("Add maintenance block", this::addBlock));
        JPanel fleet = new JPanel(new BorderLayout(0, 4));
        fleet.setOpaque(false);
        fleet.add(aircraft, BorderLayout.CENTER);
        fleet.add(fleetButtons, BorderLayout.SOUTH);
        JPanel maint = new JPanel(new BorderLayout());
        maint.setOpaque(false);
        maint.add(blocks, BorderLayout.CENTER);
        JPanel top = new JPanel(new GridLayout(1, 2, 10, 0));
        top.setOpaque(false);
        top.add(Ui.card("Fleet", fleet));
        top.add(Ui.card("Maintenance blocks of the selected aircraft", maint));

        JPanel crewPanel = new JPanel(new BorderLayout(0, 4));
        crewPanel.setOpaque(false);
        crewPanel.add(crew, BorderLayout.CENTER);
        if (admin) crewPanel.add(Ui.flow(Ui.success("Register crew member", this::registerCrew),
                Ui.hint("Expired or inactive credentials stay visible and cannot be assigned.")), BorderLayout.SOUTH);

        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, top, Ui.card("Crew", crewPanel));
        split.setResizeWeight(0.5);
        split.setBorder(null);
        split.setOpaque(false);
        add(split, BorderLayout.CENTER);
        aircraft.onSelect(a -> blocks.setRows(a == null ? List.of() : ctx.app.resources.blocks(a.id)));
    }

    @Override public void refresh() {
        aircraft.setRows(ctx.app.resources.aircraft());
        Aircraft a = aircraft.selected();
        blocks.setRows(a == null ? List.of() : ctx.app.resources.blocks(a.id));
        crew.setRows(ctx.app.resources.crew());
    }

    private void registerAircraft() {
        JTextField tail = Ui.field("VT-", 8), model = Ui.field("", 16), type = Ui.field("", 8), seats = Ui.field("180", 5), notes = Ui.field("", 20);
        JComboBox<AircraftStatus> st = new JComboBox<>(AircraftStatus.values());
        JPanel form = Ui.form("Tail number", Ui.withHint(tail, "e.g. VT-AL105"), "Model", model, "Type code", Ui.withHint(type, "e.g. A320, used for crew type ratings"),
                "Seat capacity", seats, "Status", st, "Notes", notes);
        Ui.dialog(this, "Register aircraft", form, "Register", () ->
                ctx.app.resources.registerAircraft(ctx.user(), tail.getText(), model.getText(), type.getText(),
                        Ui.integer(seats.getText(), "Seat capacity"), (AircraftStatus) st.getSelectedItem(), notes.getText()));
        refresh();
    }

    private void toggleStatus() {
        Aircraft a = aircraft.selected();
        if (a == null) { Ui.info(this, "Select an aircraft first."); return; }
        Ui.guard(this, () -> {
            ctx.app.resources.setAircraftStatus(ctx.user(), a.id, a.status == AircraftStatus.ACTIVE ? AircraftStatus.UNAVAILABLE : AircraftStatus.ACTIVE);
            refresh();
        });
    }

    private void addBlock() {
        Aircraft sel = aircraft.selected();
        JComboBox<Aircraft> box = new JComboBox<>();
        for (Aircraft a : ctx.app.resources.aircraft()) box.addItem(a);
        if (sel != null) for (int i = 0; i < box.getItemCount(); i++) if (box.getItemAt(i).id == sel.id) box.setSelectedIndex(i);
        LocalDateTime s0 = LocalDateTime.now().plusDays(10).withHour(6).withMinute(0).withSecond(0).withNano(0);
        JTextField from = Ui.field(s0.format(Fmt.INPUT_DT), 14), to = Ui.field(s0.plusHours(8).format(Fmt.INPUT_DT), 14), reason = Ui.field("", 18);
        JPanel form = Ui.form("Aircraft", box, "Unavailable from", Ui.withHint(from, "yyyy-MM-dd HH:mm"),
                "Unavailable to", Ui.withHint(to, "yyyy-MM-dd HH:mm"), "Reason", reason);
        MaintenanceResult[] result = new MaintenanceResult[1];
        if (Ui.dialog(this, "Record maintenance block", form, "Record", () ->
                result[0] = ctx.app.resources.addMaintenance(ctx.user(), ((Aircraft) box.getSelectedItem()).id,
                        Fmt.parseDateTime(from.getText(), "Start"), Fmt.parseDateTime(to.getText(), "End"), reason.getText()))) {
            if (!result[0].flaggedFlights().isEmpty()) {
                Ui.info(this, "Maintenance recorded. These flights overlap the block and need review: "
                        + result[0].flaggedFlights().stream().map(f -> f.flightNo + " (" + Fmt.dt(f.departureAt) + ")").collect(Collectors.joining(", ")));
            }
        }
        refresh();
    }

    private void registerCrew() {
        JTextField no = Ui.field("", 8), name = Ui.field("", 18), phone = Ui.field("9833000000", 12);
        JComboBox<CrewRole> role = new JComboBox<>(CrewRole.values());
        JTextField medical = Ui.field(LocalDate.now().plusYears(1).format(Fmt.INPUT_D), 10);
        JTextField quals = Ui.field("A320:" + LocalDate.now().plusYears(1).format(Fmt.INPUT_D), 26);
        JCheckBox active = new JCheckBox("Active employee", true);
        active.setOpaque(false);
        JPanel form = Ui.form("Employee number", Ui.withHint(no, "e.g. CAP-004"), "Name", name, "Phone", phone, "Role", role,
                "Medical valid until", Ui.withHint(medical, "yyyy-MM-dd"),
                "Qualifications", Ui.withHint(quals, "CODE:yyyy-MM-dd; pilots use aircraft type, cabin uses CABIN-SAFETY"), "", active);
        Ui.dialog(this, "Register crew member", form, "Register", () -> {
            List<Qualification> list = new ArrayList<>();
            for (String part : quals.getText().split("[;,]")) {
                if (part.isBlank()) continue;
                String[] kv = part.trim().split(":");
                if (kv.length != 2) throw new alms.domain.ValidationException("Qualifications must look like A320:2027-12-31.");
                list.add(new Qualification(kv[0].trim().toUpperCase(), Fmt.parseDate(kv[1], "Qualification date")));
            }
            ctx.app.resources.registerCrew(ctx.user(), no.getText(), name.getText(), phone.getText(), (CrewRole) role.getSelectedItem(),
                    Fmt.parseDate(medical.getText(), "Medical validity"), list, active.isSelected());
        });
        refresh();
    }
}
