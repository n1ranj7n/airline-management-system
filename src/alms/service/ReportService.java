package alms.service;

import alms.domain.*;
import alms.domain.Entities.*;
import alms.domain.Enums.*;
import alms.repository.Repos;
import alms.service.Views.*;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

/** Reporting: R3.5 resource utilization (read only) and R6.6 finance overview derived from ledger rows. */
public class ReportService extends ServiceBase {

    public ReportService(Repos repos, Clock clock) { super(repos, clock); }

    // ------------------------------------------------------------------ R6.6 finance
    /** Payments captured in the period (including ones refunded later) and refunds completed in the period. */
    public List<LedgerRow> ledger(User caller, LocalDate from, LocalDate to) {
        authorize(caller, Role.FINANCE, Role.ADMIN);
        requirePeriod(from, to);
        LocalDateTime start = from.atStartOfDay();
        LocalDateTime end = to.plusDays(1).atStartOfDay();
        List<LedgerRow> rows = new ArrayList<>();
        for (Payment p : r.finance.allPayments()) {
            Reservation res = r.bookings.byId(p.reservationId);
            if (p.status == PaymentStatus.FAILED) {
                if (!p.createdAt.isBefore(start) && p.createdAt.isBefore(end)) {
                    rows.add(new LedgerRow(p.createdAt, "PAYMENT", p.id, p.gatewayReference, res.pnr, p.method, "FAILED", BigDecimal.ZERO));
                }
            } else if (p.status != PaymentStatus.INITIATED && p.paidAt != null && !p.paidAt.isBefore(start) && p.paidAt.isBefore(end)) {
                rows.add(new LedgerRow(p.paidAt, "PAYMENT", p.id, p.gatewayReference, res.pnr, p.method, p.status.name(), p.amount));
            }
        }
        for (Refund f : r.finance.allRefunds()) {
            if (f.createdAt.isBefore(start) || !f.createdAt.isBefore(end)) continue;
            Payment p = r.finance.payment(f.paymentId);
            Reservation res = r.bookings.byId(p.reservationId);
            rows.add(new LedgerRow(f.createdAt, "REFUND", p.id, p.gatewayReference, res.pnr, p.method, f.status, f.amount.negate()));
        }
        rows.sort(Comparator.comparing(LedgerRow::at).reversed());
        return rows;
    }

    public FinanceOverview financeOverview(User caller, LocalDate from, LocalDate to) {
        List<LedgerRow> rows = ledger(caller, from, to);
        BigDecimal gross = BigDecimal.ZERO, refunds = BigDecimal.ZERO;
        int tickets = 0, failed = 0;
        Map<String, int[]> counts = new TreeMap<>();
        Map<String, BigDecimal> sums = new TreeMap<>();
        for (LedgerRow row : rows) {
            if (row.type().equals("PAYMENT")) {
                if (row.status().equals("FAILED")) { failed++; continue; }
                gross = gross.add(row.amount());
                tickets++;
                counts.computeIfAbsent(row.method(), k -> new int[1])[0]++;
                sums.merge(row.method(), row.amount(), BigDecimal::add);
            } else {
                refunds = refunds.add(row.amount().negate());
            }
        }
        List<MethodSummary> byMethod = new ArrayList<>();
        for (String m : counts.keySet()) byMethod.add(new MethodSummary(m, counts.get(m)[0], Rules.money(sums.get(m))));
        // Reconciliation: the signed sum of the ledger rows must equal gross minus refunds
        BigDecimal signed = BigDecimal.ZERO;
        for (LedgerRow row : rows) signed = signed.add(row.amount());
        BigDecimal net = Rules.money(gross.subtract(refunds));
        return new FinanceOverview(from, to, Rules.money(gross), Rules.money(refunds), net, tickets, failed, byMethod,
                Rules.money(signed).compareTo(net) == 0);
    }

    // ------------------------------------------------------------------ R3.5 utilization
    public Utilization utilization(User caller, LocalDateTime from, LocalDateTime to) {
        authorize(caller, Role.ADMIN, Role.OPS_MANAGER);
        if (from == null || to == null || !to.isAfter(from)) throw new ValidationException("The period end must be later than its start.");
        double periodHours = Duration.between(from, to).toMinutes() / 60.0;
        List<AircraftUtil> aircraftRows = new ArrayList<>();
        List<String> issues = new ArrayList<>();
        for (Aircraft ac : r.fleet.allAircraft()) {
            List<Flight> flights = new ArrayList<>();
            for (Flight f : r.flights.operatingFlightsOfAircraft(ac.id)) {
                if (Rules.intersects(f.departureAt, f.arrivalAt, from, to)) flights.add(f);
            }
            flights.sort(Comparator.comparing(f -> f.departureAt));
            double flightHours = 0, longestIdle = 0;
            LocalDateTime cursor = from;
            for (Flight f : flights) {
                flightHours += Duration.between(max(f.departureAt, from), min(f.arrivalAt, to)).toMinutes() / 60.0;
                longestIdle = Math.max(longestIdle, Duration.between(cursor, max(f.departureAt, from)).toMinutes() / 60.0);
                cursor = max(cursor, min(f.arrivalAt, to));
            }
            longestIdle = Math.max(longestIdle, Duration.between(cursor, to).toMinutes() / 60.0);
            double maintHours = 0;
            for (MaintenanceBlock b : r.fleet.blocks(ac.id)) {
                if (Rules.intersects(b.startAt, b.endAt, from, to)) {
                    maintHours += Duration.between(max(b.startAt, from), min(b.endAt, to)).toMinutes() / 60.0;
                }
                for (Flight f : flights) {
                    if (Rules.intersects(f.departureAt, f.arrivalAt, b.startAt, b.endAt)) {
                        issues.add("Overlap: " + ac.tailNumber + " is on " + f.flightNo + " during maintenance (" + b.reason + ").");
                    }
                }
            }
            aircraftRows.add(new AircraftUtil(ac.tailNumber, ac.model, flights.size(), round(flightHours), round(maintHours),
                    round(100.0 * flightHours / periodHours), round(longestIdle)));
        }
        List<CrewUtil> crewRows = new ArrayList<>();
        for (CrewMember c : r.fleet.allCrew()) {
            int duties = 0;
            double hours = 0;
            for (CrewAssignment a : r.flights.assignmentsForCrew(c.id)) {
                Flight f = r.flights.byId(a.flightId);
                if (f.status == FlightStatus.CANCELLED || !Rules.intersects(a.dutyStart, a.dutyEnd, from, to)) continue;
                duties++;
                hours += Duration.between(max(a.dutyStart, from), min(a.dutyEnd, to)).toMinutes() / 60.0;
            }
            crewRows.add(new CrewUtil(c.employeeNo, c.name, c.role.label, duties, round(hours)));
        }
        for (Flight f : r.flights.all()) {
            if (f.status == FlightStatus.CANCELLED || f.status == FlightStatus.DEPARTED) continue;
            if (!Rules.intersects(f.departureAt, f.arrivalAt, from, to)) continue;
            if (f.aircraftId == null) issues.add("Unresolved: " + f.flightNo + " on " + Fmt.dt(f.departureAt) + " has no aircraft.");
            int assigned = r.flights.assignmentsForFlight(f.id).size();
            if (assigned < Config.requiredCrewTotal()) {
                issues.add("Unresolved: " + f.flightNo + " on " + Fmt.dt(f.departureAt) + " has " + assigned + " of "
                        + Config.requiredCrewTotal() + " crew.");
            }
        }
        return new Utilization(from, to, aircraftRows, crewRows, issues);
    }

    private static LocalDateTime max(LocalDateTime a, LocalDateTime b) { return a.isAfter(b) ? a : b; }
    private static LocalDateTime min(LocalDateTime a, LocalDateTime b) { return a.isBefore(b) ? a : b; }
    private static double round(double v) { return Math.round(v * 10.0) / 10.0; }

    private void requirePeriod(LocalDate from, LocalDate to) {
        if (from == null || to == null || to.isBefore(from)) throw new ValidationException("The end date must not be before the start date.");
    }

    // ------------------------------------------------------------------ audit view
    public List<AuditEvent> auditTrail(User caller, int limit) {
        authorize(caller, Role.ADMIN);
        return r.audit.latest(limit);
    }
}
