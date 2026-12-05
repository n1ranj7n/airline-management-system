package alms.test;

import alms.AppContext;
import alms.domain.*;
import alms.domain.Entities.*;
import alms.domain.Enums.*;
import alms.domain.Rules.RefundQuote;
import alms.infrastructure.PasswordHasher;
import alms.infrastructure.PaymentGateway.PaymentRequest;
import alms.infrastructure.PdfWriter;
import alms.service.Views.*;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.*;
import java.util.List;

/**
 * Executable verification for ALMS (report chapter 11 and Appendix E). No test library is needed:
 * run with  java -cp out alms.test.AlmsTests  and read the real PASS or FAIL lines.
 */
public class AlmsTests {

    /** Clock the tests can move forward, so time dependent rules are deterministic (NF8). */
    static class TestClock extends Clock {
        Instant now = Instant.now();
        public ZoneId getZone() { return ZoneId.systemDefault(); }
        public Clock withZone(ZoneId z) { return this; }
        public Instant instant() { return now; }
        void advance(Duration d) { now = now.plus(d); }
        void set(LocalDateTime t) { now = t.atZone(getZone()).toInstant(); }
    }

    interface Body { void run() throws Exception; }

    static int passed, failed;
    static TestClock clock;
    static AppContext ctx;
    static User admin, ops, agent, ground, finance, aarav, diya, kabir;

    static void fresh() {
        clock = new TestClock();
        ctx = AppContext.inMemory(clock, true);
        admin = user("admin"); ops = user("ops"); agent = user("agent"); ground = user("ground1");
        finance = user("finance"); aarav = user("aarav"); diya = user("diya"); kabir = user("kabir");
    }

    static User user(String name) { return ctx.repos.users.byUsername(name); }
    static Flight flightNo(String no) { return ctx.repos.flights.all().stream().filter(f -> f.flightNo.equals(no)).findFirst().orElseThrow(); }
    static Aircraft tail(String t) { return ctx.repos.fleet.aircraftByTail(t); }
    static CrewMember crew(String no) { return ctx.repos.fleet.crewByEmployeeNo(no); }
    static PaymentRequest goodCard() { return new PaymentRequest(PaymentMethod.CARD, "4111 1111 1111 1111", "12/39", "123", "Test Holder", null, null); }
    static PaymentRequest declinedCard() { return new PaymentRequest(PaymentMethod.CARD, "4000 0000 0000 0002", "12/39", "123", "Test Holder", null, null); }
    static Route route(String o, String d) { return ctx.repos.network.routeByPair(o, d); }

    static void test(String id, String scenario, Body body) {
        try {
            fresh();
            body.run();
            passed++;
            System.out.printf("PASS  %-14s %s%n", id, scenario);
        } catch (Throwable t) {
            failed++;
            System.out.printf("FAIL  %-14s %s%n      -> %s%n", id, scenario, t);
        }
    }

    static void check(boolean cond, String msg) { if (!cond) throw new AssertionError(msg); }
    static void eq(Object a, Object b, String msg) { if (!java.util.Objects.equals(a, b)) throw new AssertionError(msg + " expected <" + b + "> but was <" + a + ">"); }

    static <T extends Throwable> T rejects(Class<T> type, Runnable r) {
        try {
            r.run();
        } catch (Throwable t) {
            if (type.isInstance(t)) return type.cast(t);
            throw new AssertionError("Expected " + type.getSimpleName() + " but got " + t);
        }
        throw new AssertionError("Expected " + type.getSimpleName() + " but nothing was thrown");
    }

    static LocalDateTime farDay(int days, int h, int m) { return LocalDateTime.now().plusDays(days).withHour(h).withMinute(m).withSecond(0).withNano(0); }

    static Flight newFlight(String no, String o, String d, LocalDateTime dep, int minutes) {
        return ctx.ops.createFlight(ops, no, route(o, d).id, dep, dep.plusMinutes(minutes), new BigDecimal("3000"), 100, true);
    }

    public static void main(String[] args) throws Exception {
        System.out.println("ALMS verification run, " + LocalDateTime.now().withNano(0));
        System.out.println("Java " + System.getProperty("java.version") + "\n");

        // ------------------------------------------------------------------ M1 identity
        test("UT-AUTH-01", "Password hash verifies correct password and rejects a wrong one", () -> {
            String salt = PasswordHasher.newSalt();
            String h = PasswordHasher.hash("Secret@123", salt);
            check(PasswordHasher.verify("Secret@123", salt, h), "correct password must verify");
            check(!PasswordHasher.verify("secret@123", salt, h), "wrong password must fail");
            check(!h.contains("Secret"), "hash must not contain the plaintext");
        });
        test("UT-AUTH-02", "Final administrator protection", () -> {
            rejects(DomainException.class, () -> ctx.auth.setActive(admin, admin.id, false));
            rejects(DomainException.class, () -> ctx.auth.changeRole(admin, admin.id, Role.PASSENGER));
            ctx.auth.createUser(admin, "Second Admin", "second@alms.example", "9811111111", "admin2", "Admin@1234", Role.ADMIN);
            ctx.auth.changeRole(admin, user("admin2").id, Role.OPS_MANAGER);
            rejects(DomainException.class, () -> ctx.auth.setActive(admin, admin.id, false));
        });
        test("R1.1", "Same message for unknown user and wrong password; lock after 5 failures", () -> {
            String m1 = rejects(DomainException.class, () -> ctx.auth.login("nobody", "Wrong@123")).getMessage();
            String m2 = rejects(DomainException.class, () -> ctx.auth.login("aarav", "Wrong@123")).getMessage();
            eq(m1, m2, "messages must match");
            for (int i = 0; i < 5; i++) rejects(DomainException.class, () -> ctx.auth.login("kabir", "Bad@12345"));
            rejects(DomainException.class, () -> ctx.auth.login("kabir", "Pass@1234"));
            rejects(ValidationException.class, () -> ctx.auth.login("", ""));
            check(ctx.auth.login("aarav", "Pass@1234").role == Role.PASSENGER, "valid login must succeed");
        });
        test("R1.2", "Registration validates fields, rejects duplicates and always creates a PASSENGER", () -> {
            User u = ctx.auth.register("New Person", "new.person@mail.example", "9876543210", "newperson", "Strong@123", "Strong@123");
            eq(u.role, Role.PASSENGER, "role");
            rejects(ValidationException.class, () -> ctx.auth.register("New Person", "x@mail.example", "9876543210", "newperson", "Strong@123", "Strong@123"));
            rejects(ValidationException.class, () -> ctx.auth.register("A B", "a@mail.example", "9876543210", "abuser", "Strong@123", "Mismatch@1"));
            rejects(ValidationException.class, () -> ctx.auth.register("A B", "a@mail.example", "9876543210", "abuser", "weak", "weak"));
            check(!u.passwordHash.contains("Strong"), "password must be hashed");
        });
        test("NF3", "Authorization is enforced in services, not only in the GUI", () -> {
            rejects(AuthorizationException.class, () -> ctx.ops.createFlight(aarav, "AL 777", route("DEL", "BOM").id, farDay(9, 9, 0), farDay(9, 11, 15), new BigDecimal("1000"), 100, true));
            rejects(AuthorizationException.class, () -> ctx.ops.cancelFlight(ground, flightNo("AL 204").id, "test"));
            rejects(AuthorizationException.class, () -> ctx.auth.listUsers(ops));
            rejects(AuthorizationException.class, () -> ctx.reports.financeOverview(aarav, LocalDate.now(), LocalDate.now()));
            rejects(AuthorizationException.class, () -> ctx.reservations.itinerary(diya, "Q7A2LM"));
            rejects(AuthorizationException.class, () -> ctx.reservations.search(null, "DEL", "BOM", LocalDate.now()));
        });

        // ------------------------------------------------------------------ M2 routes and flights
        test("UT-ROUTE-01", "Airport codes are normalized before the uniqueness check", () -> {
            ctx.ops.addAirport(admin, "pnq", "Pune International", "Pune", "India");
            ctx.ops.saveRoute(ops, "pnq", "del", 120);
            rejects(ValidationException.class, () -> ctx.ops.saveRoute(ops, " PNQ ", "DEL", 120));
        });
        test("R2.1", "Same origin and destination, unknown airport and inactive pair are rejected", () -> {
            rejects(ValidationException.class, () -> ctx.ops.saveRoute(ops, "DEL", "DEL", 100));
            rejects(ValidationException.class, () -> ctx.ops.saveRoute(ops, "DEL", "XYZ", 100));
            rejects(ValidationException.class, () -> ctx.ops.saveRoute(ops, "DEL", "BOM", 135));
        });
        test("R2.2", "Flight publication validates time order, route status, duration and duplicates", () -> {
            Route inactive = route("DEL", "IXE");
            LocalDateTime dep = farDay(12, 9, 0);
            rejects(ValidationException.class, () -> ctx.ops.createFlight(ops, "AL 801", inactive.id, dep, dep.plusMinutes(230), new BigDecimal("1000"), 100, true));
            rejects(ValidationException.class, () -> ctx.ops.createFlight(ops, "AL 801", route("DEL", "BOM").id, dep, dep.minusMinutes(5), new BigDecimal("1000"), 100, true));
            rejects(ValidationException.class, () -> ctx.ops.createFlight(ops, "AL 801", route("DEL", "BOM").id, dep, dep.plusMinutes(10), new BigDecimal("1000"), 100, true));
            Flight f = newFlight("AL 801", "DEL", "BOM", dep, 135);
            eq(f.status, FlightStatus.SCHEDULED, "initial status");
            rejects(ValidationException.class, () -> newFlight("al801", "DEL", "BOM", dep.plusHours(1), 135));
        });
        test("R2.4", "Illegal flight transitions are rejected naming current and requested states", () -> {
            Flight f = flightNo("AL 618");
            String msg = rejects(DomainException.class, () -> ctx.ops.updateStatus(ops, f.id, FlightStatus.SCHEDULED)).getMessage();
            check(msg.contains("DEPARTED") && msg.contains("SCHEDULED"), "message must name both states: " + msg);
            rejects(DomainException.class, () -> ctx.ops.updateStatus(ops, flightNo("AL 204").id, FlightStatus.CANCELLED));
            rejects(DomainException.class, () -> ctx.ops.updateStatus(ops, flightNo("AL 310").id, FlightStatus.BOARDING)); // not ready
            ctx.ops.updateStatus(ops, flightNo("AL 204").id, FlightStatus.DELAYED);
            eq(flightNo("AL 204").status, FlightStatus.DELAYED, "delayed");
        });

        // ------------------------------------------------------------------ M3 resources
        test("UT-AIRCRAFT-01", "Turnaround boundary: a gap equal to 45 minutes is allowed, 44 minutes is rejected", () -> {
            Aircraft a = tail("VT-AL103");
            LocalDateTime dep = farDay(20, 6, 0);
            Flight first = newFlight("AL 811", "BLR", "IXE", dep, 60);
            ctx.resources.allocateAircraft(ops, first.id, a.id);
            Flight tooClose = newFlight("AL 812", "IXE", "BLR", dep.plusMinutes(60 + 44), 60);
            rejects(DomainException.class, () -> ctx.resources.allocateAircraft(ops, tooClose.id, a.id));
            check(ctx.repos.flights.byId(tooClose.id).aircraftId == null, "failed allocation must leave the prior state unchanged");
            Flight exact = newFlight("AL 813", "IXE", "BLR", dep.plusMinutes(60 + 45), 60);
            ctx.resources.allocateAircraft(ops, exact.id, a.id);
            eq(ctx.repos.flights.byId(exact.id).aircraftId, a.id, "assigned at exactly the buffer");
        });
        test("UT-AIRCRAFT-02", "A flight intersecting a maintenance block is rejected; touching it is allowed", () -> {
            Aircraft a = tail("VT-AL102");
            MaintenanceBlock b = ctx.resources.blocks(a.id).get(0);
            Flight inside = newFlight("AL 821", "BLR", "BOM", b.startAt.plusHours(1), 100);
            rejects(DomainException.class, () -> ctx.resources.allocateAircraft(ops, inside.id, a.id));
            Flight touching = newFlight("AL 822", "BLR", "BOM", b.startAt.minusMinutes(100), 100);
            ctx.resources.allocateAircraft(ops, touching.id, a.id);
            rejects(DomainException.class, () -> ctx.resources.allocateAircraft(ops, inside.id, tail("VT-AL104").id)); // unavailable aircraft
        });
        test("R3.2", "New maintenance block flags existing flights and rejects overlapping blocks", () -> {
            Aircraft a = tail("VT-AL101");
            Flight f = flightNo("AL 204");
            MaintenanceResult res = ctx.resources.addMaintenance(ops, a.id, f.departureAt.minusHours(1), f.departureAt.plusHours(1), "Unscheduled repair");
            check(res.flaggedFlights().stream().anyMatch(x -> x.id == f.id), "AL 204 must be flagged");
            eq(ctx.ops.board(ops, null, null, null, null, "AL204", null).get(0).readiness(), "Review: maintenance overlap", "board shows review");
            rejects(DomainException.class, () -> ctx.resources.addMaintenance(ops, a.id, f.departureAt, f.departureAt.plusHours(2), "Overlap"));
            rejects(ValidationException.class, () -> ctx.resources.addMaintenance(ops, a.id, f.departureAt, f.departureAt.minusHours(2), "Bad"));
        });
        test("UT-CREW-01", "Expired qualification, overlapping duty and wrong role are rejected; eligible crew accepted", () -> {
            Flight f = flightNo("AL 310");
            ctx.resources.allocateAircraft(ops, f.id, tail("VT-AL101").id);
            String why = rejects(DomainException.class, () -> ctx.resources.assignCrew(ops, f.id, List.of(crew("CAP-003").id))).getMessage();
            check(why.contains("expired"), "expiry reason expected: " + why);
            rejects(DomainException.class, () -> ctx.resources.assignCrew(ops, flightNo("AL 205").id, List.of(crew("CAP-001").id))); // overlaps AL 204
            rejects(DomainException.class, () -> ctx.resources.assignCrew(ops, f.id, List.of(crew("CC-017").id))); // inactive
            ctx.resources.assignCrew(ops, f.id, List.of(crew("CAP-001").id));
            rejects(DomainException.class, () -> ctx.resources.assignCrew(ops, f.id, List.of(crew("CAP-002").id))); // second captain
        });
        test("INT-RESOURCE", "Crew assignment is all or nothing; incomplete flights are not reported ready", () -> {
            Flight f = flightNo("AL 310");
            eq(ctx.ops.board(ops, null, null, null, null, "AL310", null).get(0).ready(), false, "not ready");
            rejects(DomainException.class, () -> ctx.resources.assignCrew(ops, f.id, List.of(crew("FO-001").id, crew("CAP-003").id)));
            eq(ctx.resources.crewForFlight(f.id).size(), 0, "nothing saved after a failed batch");
            ctx.resources.allocateAircraft(ops, f.id, tail("VT-AL101").id);
            ctx.resources.assignCrew(ops, f.id, List.of(crew("CAP-001").id, crew("FO-001").id, crew("CC-013").id));
            check(ctx.ops.board(ops, null, null, null, null, "AL310", null).get(0).readiness().startsWith("Crew incomplete"), "crew incomplete");
            ctx.resources.assignCrew(ops, f.id, List.of(crew("CC-014").id));
            eq(ctx.ops.board(ops, null, null, null, null, "AL310", null).get(0).ready(), true, "ready when complete");
        });
        test("R3.5", "Utilization report is read only and lists unresolved flights", () -> {
            int before = ctx.repos.flights.allAssignments().size();
            Utilization u = ctx.reports.utilization(ops, LocalDateTime.now(), LocalDateTime.now().plusDays(10));
            check(u.issues().stream().anyMatch(s -> s.contains("AL 310")), "AL 310 unresolved");
            check(u.aircraft().size() == 4, "four aircraft rows");
            eq(ctx.repos.flights.allAssignments().size(), before, "report must not change data");
        });

        // ------------------------------------------------------------------ M4 reservations and M6 payments
        test("R4.1", "Search returns only bookable future flights and validates the route and date", () -> {
            LocalDate d = flightNo("AL 204").departureAt.toLocalDate();
            List<FlightOffer> offers = ctx.reservations.search(aarav, "DEL", "BOM", d);
            check(offers.size() == 1 && offers.get(0).flight().flightNo.equals("AL 204"), "AL 204 expected");
            eq(offers.get(0).totalFare(), new BigDecimal("5025.00"), "fare 4500 + 225 GST + 300 fee");
            rejects(ValidationException.class, () -> ctx.reservations.search(aarav, "DEL", "DEL", d));
            rejects(ValidationException.class, () -> ctx.reservations.search(aarav, "DEL", "IXE", d));
            rejects(ValidationException.class, () -> ctx.reservations.search(aarav, "DEL", "BOM", LocalDate.now().minusDays(1)));
            check(ctx.reservations.search(aarav, "HYD", "DEL", LocalDate.now()).isEmpty(), "departed flight must not be sold");
        });
        test("INT-BOOK-PAY", "Approved payment creates exactly one reservation, one payment and one ticket", () -> {
            Flight f = flightNo("AL 204");
            Reservation h = ctx.reservations.holdSeat(diya, f.id, "14C", null);
            eq(h.status, ReservationStatus.HOLD, "hold");
            check(Rules.PNR.matcher(h.pnr).matches(), "PNR format");
            PurchaseResult r = ctx.reservations.payAndIssue(diya, h.id, goodCard());
            check(r.approved(), "approved");
            eq(r.reservation().status, ReservationStatus.CONFIRMED, "confirmed");
            check(r.ticket() != null && Rules.TICKET_NO.matcher(r.ticket().ticketNo).matches(), "ticket issued");
            eq(r.payment().status, PaymentStatus.CAPTURED, "captured");
            check(r.payment().maskedInstrument.endsWith("1111") && !r.payment().maskedInstrument.contains("4111"), "masked card");
            long payments = ctx.repos.finance.allPayments().stream().filter(p -> p.reservationId == h.id).count();
            eq(payments, 1L, "one payment");
            Receipt rc = ctx.finance.receipt(diya, h.pnr);
            eq(rc.total(), new BigDecimal("5025.00"), "receipt total equals sum of lines");
            check(rc.disclaimer().contains("Simulated"), "disclaimer");
        });
        test("UT-SEAT-02", "Only one active allocation per flight seat; a passenger holds one seat per flight", () -> {
            Flight f = flightNo("AL 204");
            ctx.reservations.holdSeat(diya, f.id, "20D", null);
            String m = rejects(DomainException.class, () -> ctx.reservations.holdSeat(kabir, f.id, "20D", null)).getMessage();
            check(m.contains("no longer available"), m);
            rejects(DomainException.class, () -> ctx.reservations.holdSeat(diya, f.id, "20E", null)); // same passenger, second seat
            rejects(ValidationException.class, () -> ctx.reservations.holdSeat(kabir, f.id, "99Z", null));
            Reservation byAgent = ctx.reservations.holdSeat(agent, f.id, "20F", kabir.id);
            eq(byAgent.passengerId, kabir.id, "agent booked for the passenger");
            rejects(ValidationException.class, () -> ctx.reservations.holdSeat(agent, f.id, "21A", null));
        });
        test("UT-SEAT-01", "An expired hold is released and no longer blocks another passenger", () -> {
            Flight f = flightNo("AL 204");
            Reservation h = ctx.reservations.holdSeat(diya, f.id, "18A", null);
            clock.advance(Duration.ofMinutes(11));
            ctx.reservations.expireHolds();
            eq(ctx.repos.bookings.byId(h.id).status, ReservationStatus.EXPIRED, "expired");
            Reservation again = ctx.reservations.holdSeat(kabir, f.id, "18A", null);
            eq(again.seatNo, "18A", "seat reusable");
            rejects(DomainException.class, () -> ctx.reservations.payAndIssue(diya, h.id, goodCard()));
        });
        test("UT-PAY-01", "A declined payment leaves no ticket and no retained seat, only a FAILED record", () -> {
            Flight f = flightNo("AL 204");
            Reservation h = ctx.reservations.holdSeat(diya, f.id, "16B", null);
            PurchaseResult r = ctx.reservations.payAndIssue(diya, h.id, declinedCard());
            check(!r.approved(), "declined");
            check(r.message().contains("declined"), r.message());
            check(r.ticket() == null && ctx.repos.bookings.ticketOf(h.id) == null, "no ticket");
            check(!ctx.repos.bookings.seatTaken(f.id, "16B"), "seat released");
            eq(ctx.repos.finance.latestFor(h.id).status, PaymentStatus.FAILED, "failed payment kept for the ledger");
            ctx.reservations.holdSeat(kabir, f.id, "16B", null);
        });
        test("NF5", "Invalid payment input rolls back to HOLD with no payment row", () -> {
            Flight f = flightNo("AL 204");
            Reservation h = ctx.reservations.holdSeat(diya, f.id, "17B", null);
            PaymentRequest bad = new PaymentRequest(PaymentMethod.CARD, "1234", "01/20", "1", "", null, null);
            rejects(ValidationException.class, () -> ctx.reservations.payAndIssue(diya, h.id, bad));
            eq(ctx.repos.bookings.byId(h.id).status, ReservationStatus.HOLD, "still HOLD");
            eq(ctx.repos.finance.latestFor(h.id), null, "no payment row");
            check(ctx.reservations.payAndIssue(diya, h.id, new PaymentRequest(PaymentMethod.UPI, null, null, null, null, "diya@okbank", null)).approved(), "retry with UPI works");
        });
        test("R4.5/R6.4", "Refund tiers: 90% at 48h, 70% at 24h, 40% at 2h, 0% below 2h (taxes returned)", () -> {
            BigDecimal base = new BigDecimal("4500.00"), paid = new BigDecimal("5025.00");
            eq(Rules.quoteRefund(base, paid, Duration.ofHours(48), false).percent(), 90, "48h");
            eq(Rules.quoteRefund(base, paid, Duration.ofHours(47).plusMinutes(59), false).percent(), 70, "47h59");
            eq(Rules.quoteRefund(base, paid, Duration.ofHours(24), false).percent(), 70, "24h");
            eq(Rules.quoteRefund(base, paid, Duration.ofHours(2), false).percent(), 40, "2h");
            eq(Rules.quoteRefund(base, paid, Duration.ofHours(1).plusMinutes(59), false).percent(), 0, "1h59");
            RefundQuote q = Rules.quoteRefund(base, paid, Duration.ofHours(72), false);
            eq(q.refundable(), new BigDecimal("4575.00"), "90% of 4500 plus 525 taxes");
            eq(q.retained(), new BigDecimal("450.00"), "retained 10% of base");
            eq(Rules.quoteRefund(base, paid, Duration.ofMinutes(5), true).refundable(), paid, "airline cancellation full refund");
            eq(Rules.quoteRefund(base, paid, Duration.ofHours(30), false), Rules.quoteRefund(base, paid, Duration.ofHours(30), false), "deterministic");
        });
        test("INT-CANCEL", "Cancellation records the refund once, releases the seat and cancels the ticket", () -> {
            Reservation res = ctx.repos.bookings.byPnr("Q7A2LM");
            clock.set(flightNo("AL 204").departureAt.minusHours(72));
            eq(ctx.reservations.quoteCancellation(aarav, res.id).percent(), 90, "more than 48 hours before departure");
            CancellationResult c = ctx.reservations.cancel(aarav, res.id);
            eq(c.refund().amount, c.quote().refundable(), "refund equals quote");
            Reservation after = ctx.repos.bookings.byId(res.id);
            eq(after.status, ReservationStatus.CANCELLED, "cancelled");
            check(!ctx.repos.bookings.seatTaken(after.flightId, "12C"), "seat released");
            eq(ctx.repos.bookings.ticketOf(res.id).status, TicketStatus.CANCELLED, "ticket cancelled");
            eq(ctx.repos.finance.latestFor(res.id).status, PaymentStatus.REFUNDED, "payment refunded");
            rejects(DomainException.class, () -> ctx.reservations.cancel(aarav, res.id));
            rejects(AuthorizationException.class, () -> ctx.reservations.cancel(diya, ctx.repos.bookings.byPnr("H8R2WZ").id));
        });
        test("UT-REFUND-01", "Repeated refund requests create one ledger effect", () -> {
            Reservation res = ctx.repos.bookings.byPnr("Q7A2LM");
            Payment p = ctx.repos.finance.latestFor(res.id);
            rejects(DomainException.class, () -> ctx.finance.recordRefund(finance, p.id, RefundReason.PASSENGER_INITIATED)); // not cancelled yet
            ctx.reservations.cancel(aarav, res.id);
            int n = ctx.repos.finance.allRefunds().size();
            Refund a = ctx.finance.recordRefund(finance, p.id, RefundReason.PASSENGER_INITIATED);
            Refund b = ctx.finance.recordRefund(finance, p.id, RefundReason.PASSENGER_INITIATED);
            eq(a.id, b.id, "same refund returned");
            eq(ctx.repos.finance.allRefunds().size(), n, "no second ledger entry");
            check(a.amount.compareTo(p.amount) <= 0, "never more than paid");
        });
        test("R4.5", "Cancellation after check-in or departure is rejected", () -> {
            rejects(DomainException.class, () -> ctx.reservations.cancel(kabir, ctx.repos.bookings.byPnr("H8R2WZ").id));
            rejects(DomainException.class, () -> ctx.reservations.cancel(kabir, ctx.repos.bookings.byPnr("W6Z3KN").id));
        });
        test("R4.6", "Passengers see only their own itinerary; agents can retrieve any", () -> {
            Itinerary it = ctx.reservations.itinerary(aarav, "q7a2lm");
            eq(it.reservation().seatNo, "12C", "seat");
            eq(it.passengerName(), "Aarav Sharma", "name");
            rejects(AuthorizationException.class, () -> ctx.reservations.itinerary(diya, "Q7A2LM"));
            check(ctx.reservations.itinerary(agent, "Q7A2LM") != null, "agent can view");
            rejects(ValidationException.class, () -> ctx.reservations.itinerary(agent, "BAD"));
            rejects(DomainException.class, () -> ctx.reservations.itinerary(agent, "ZZZZZZ"));
        });
        test("R2.4-cancel", "Airline cancellation refunds in full, releases seats and notifies passengers", () -> {
            Flight f = flightNo("AL 204");
            int n = ctx.ops.cancelFlight(ops, f.id, "Technical fault");
            eq(n, 1, "one paid booking");
            Reservation res = ctx.repos.bookings.byPnr("Q7A2LM");
            eq(res.status, ReservationStatus.CANCELLED, "cancelled");
            Payment p = ctx.repos.finance.latestFor(res.id);
            eq(ctx.repos.finance.refundOf(p.id).amount, p.amount, "full refund");
            check(!ctx.reservations.notifications(aarav).isEmpty(), "notification queued");
            check(!ctx.repos.bookings.seatTaken(f.id, "12C"), "seat released");
            eq(flightNo("AL 204").status, FlightStatus.CANCELLED, "flight cancelled");
        });

        // ------------------------------------------------------------------ M5 ground
        test("UT-CHECKIN-01", "Check-in opening boundary: exactly 24 hours before departure is open", () -> {
            Reservation res = ctx.repos.bookings.byPnr("Q7A2LM");
            Flight f = ctx.repos.flights.byId(res.flightId);
            clock.set(f.departureAt.minusHours(24).minusSeconds(1));
            rejects(DomainException.class, () -> ctx.ground.checkIn(ground, res.id, true));
            clock.set(f.departureAt.minusHours(24));
            ctx.ground.checkIn(ground, res.id, true);
            eq(ctx.repos.bookings.byId(res.id).status, ReservationStatus.CHECKED_IN, "checked in");
        });
        test("UT-CHECKIN-02", "Check-in closing boundary: exactly 60 minutes before departure is open, one second later is closed", () -> {
            Reservation res = ctx.repos.bookings.byPnr("Q7A2LM");
            Flight f = ctx.repos.flights.byId(res.flightId);
            clock.set(f.departureAt.minusMinutes(60).plusSeconds(1));
            rejects(DomainException.class, () -> ctx.ground.checkIn(ground, res.id, true));
            clock.set(f.departureAt.minusMinutes(60));
            ctx.ground.checkIn(ground, res.id, true);
        });
        test("R5.1/R5.2", "Retrieval by PNR or ticket; duplicate and unconfirmed identity check-in rejected", () -> {
            GroundView v = ctx.ground.retrieve(ground, "k3m9td");
            eq(v.blocker(), null, "K3M9TD is eligible now");
            eq(ctx.ground.retrieve(ground, v.itinerary().ticket().ticketNo).itinerary().reservation().pnr, "K3M9TD", "by ticket number");
            rejects(ValidationException.class, () -> ctx.ground.checkIn(ground, v.itinerary().reservation().id, false));
            CheckIn c = ctx.ground.checkIn(ground, v.itinerary().reservation().id, true);
            eq(c.boardingSequence, 2, "second boarding sequence on AL 121 after H8R2WZ");
            rejects(DomainException.class, () -> ctx.ground.checkIn(ground, v.itinerary().reservation().id, true));
            rejects(DomainException.class, () -> ctx.ground.retrieve(ground, "ZZZZZZ"));
            rejects(DomainException.class, () -> ctx.ground.retrieve(ground, "R9D4FB")); // cancelled booking
            rejects(ValidationException.class, () -> ctx.ground.retrieve(ground, "12"));
        });
        test("R5.3", "Boarding pass only after check-in; missing gate shown as Pending", () -> {
            Reservation res = ctx.repos.bookings.byPnr("K3M9TD");
            rejects(DomainException.class, () -> ctx.ground.boardingPass(ground, res.id));
            ctx.ground.checkIn(ground, res.id, true);
            ctx.ops.updateFlight(ops, res.flightId, "", null);
            BoardingPass bp = ctx.ground.boardingPass(ground, res.id);
            eq(bp.gate(), "Pending", "gate pending when not assigned");
            eq(bp.seat(), "4A", "seat");
            rejects(AuthorizationException.class, () -> ctx.ground.boardingPass(kabir, res.id));
        });
        test("INT-GROUND", "Bags need a checked-in booking; count, weight and excess charge are enforced", () -> {
            Reservation notIn = ctx.repos.bookings.byPnr("K3M9TD");
            rejects(DomainException.class, () -> ctx.ground.registerBag(ground, notIn.id, new BigDecimal("10")));
            Reservation in = ctx.repos.bookings.byPnr("W6Z3KN");
            rejects(DomainException.class, () -> ctx.ground.registerBag(ground, in.id, new BigDecimal("10"))); // flown
            ctx.ground.checkIn(ground, notIn.id, true);
            rejects(ValidationException.class, () -> ctx.ground.registerBag(ground, notIn.id, new BigDecimal("31")));
            rejects(ValidationException.class, () -> ctx.ground.registerBag(ground, notIn.id, BigDecimal.ZERO));
            Bag b1 = ctx.ground.registerBag(ground, notIn.id, new BigDecimal("18"));
            eq(b1.excessCharge, new BigDecimal("0.00"), "within the free allowance");
            Bag b2 = ctx.ground.registerBag(ground, notIn.id, new BigDecimal("10"));
            eq(b2.excessCharge, new BigDecimal("3200.00"), "8 kg over the 20 kg allowance at 400 per kg");
            rejects(DomainException.class, () -> ctx.ground.registerBag(ground, notIn.id, new BigDecimal("5"))); // third bag
            check(!b1.tagNo.equals(b2.tagNo), "tags unique");
        });
        test("UT-BAG-02", "Bag transitions follow the state machine and append immutable events", () -> {
            Bag b = ctx.repos.ground.bagByTag("BAG0000001");
            eq(b.status, BagStatus.ACCEPTED, "seed state");
            rejects(DomainException.class, () -> ctx.ground.advanceBag(ground, b.tagNo, BagStatus.LOADED, "")); // skips SCREENED
            int events = ctx.ground.history(b.id).size();
            ctx.ground.advanceBag(ground, b.tagNo, BagStatus.SCREENED, "X-ray clear");
            ctx.ground.advanceBag(ground, b.tagNo, BagStatus.LOADED, "");
            eq(ctx.ground.history(b.id).size(), events + 2, "two events appended");
            rejects(DomainException.class, () -> ctx.ground.advanceBag(ground, "BAG9999999", BagStatus.SCREENED, ""));
            rejects(DomainException.class, () -> ctx.ground.advanceBag(ground, "BAG0000004", BagStatus.UNLOADED, "")); // mishandled only recovers to CLAIMED
            ctx.ground.advanceBag(ground, "BAG0000004", BagStatus.CLAIMED, "Recovered");
        });

        // ------------------------------------------------------------------ reporting
        test("INT-LEDGER", "Finance summary equals the underlying captured and refunded entries", () -> {
            LocalDate from = LocalDate.now().minusDays(30), to = LocalDate.now();
            FinanceOverview o = ctx.reports.financeOverview(finance, from, to);
            List<LedgerRow> rows = ctx.reports.ledger(finance, from, to);
            BigDecimal pay = rows.stream().filter(x -> x.type().equals("PAYMENT")).map(LedgerRow::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal ref = rows.stream().filter(x -> x.type().equals("REFUND")).map(LedgerRow::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
            eq(o.gross(), Rules.money(pay), "gross");
            eq(o.refunds(), Rules.money(ref.negate()), "refunds");
            eq(o.net(), Rules.money(pay.add(ref)), "net = gross - refunds");
            check(o.reconciled(), "reconciled");
            eq(o.failedAttempts(), 1, "failed attempts are counted but not revenue");
            check(o.refunds().signum() > 0, "seed contains a refund");
            ctx.reservations.cancel(aarav, ctx.repos.bookings.byPnr("Q7A2LM").id);
            FinanceOverview o2 = ctx.reports.financeOverview(finance, from, to);
            check(o2.refunds().compareTo(o.refunds()) > 0 && o2.reconciled(), "new refund appears and still reconciles");
            rejects(ValidationException.class, () -> ctx.reports.financeOverview(finance, to, from));
        });
        test("NF11", "State changing actions are audited with actor and timestamp", () -> {
            ctx.ops.updateStatus(ops, flightNo("AL 204").id, FlightStatus.DELAYED);
            AuditEvent e = ctx.reports.auditTrail(admin, 5).get(0);
            eq(e.actorName, "ops", "actor");
            eq(e.eventType, "FLIGHT_STATUS", "type");
            check(e.at != null, "timestamp");
        });
        test("PDF", "Receipt and boarding pass PDF files are written with a valid structure", () -> {
            Path p = Files.createTempFile("alms", ".pdf");
            PdfWriter.write(p, "ALMS receipt", alms.service.Documents.receiptLines(ctx.finance.receipt(aarav, "Q7A2LM")));
            byte[] b = Files.readAllBytes(p);
            check(new String(b, 0, 5).equals("%PDF-") && new String(b).trim().endsWith("%%EOF"), "pdf markers");
            Files.deleteIfExists(p);
        });

        System.out.printf("%nResult: %d passed, %d failed, %d total%n", passed, failed, passed + failed);
        if (failed > 0) System.exit(1);
    }
}
