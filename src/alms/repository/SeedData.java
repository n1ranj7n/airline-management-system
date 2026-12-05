package alms.repository;

import alms.domain.Entities.*;
import alms.domain.Enums.*;
import alms.domain.Rules;
import alms.infrastructure.PasswordHasher;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Reproducible demonstration data (report section 10.4). Dates are relative to the launch time so every state is
 * demonstrable on any day. The data covers every status of flights, reservations, payments and bags.
 * All names, numbers and payment references are synthetic.
 */
public final class SeedData {
    private final Repos r;
    private final LocalDateTime now;

    private SeedData(Repos r, Clock clock) {
        this.r = r;
        this.now = LocalDateTime.now(clock).withSecond(0).withNano(0);
    }

    public static void seedIfEmpty(Repos repos, Clock clock) {
        if (repos.users.all().isEmpty()) {
            repos.db.tx(() -> new SeedData(repos, clock).run());
        }
    }

    private void run() {
        // ---- users: one per role, plus extra ground staff and three passengers
        user("admin", "Meera Iyer", "meera.iyer@alms.example", "9811000001", Role.ADMIN, "Admin@123");
        user("ops", "Rohan Kulkarni", "rohan.kulkarni@alms.example", "9811000002", Role.OPS_MANAGER, "Ops@1234");
        User agent = user("agent", "Sana Qureshi", "sana.qureshi@alms.example", "9811000003", Role.RESERVATION_AGENT, "Agent@123");
        User g1 = user("ground1", "Vikram Shetty", "vikram.shetty@alms.example", "9811000004", Role.GROUND_STAFF, "Ground@123");
        user("ground2", "Latha Pai", "latha.pai@alms.example", "9811000005", Role.GROUND_STAFF, "Ground@123");
        user("finance", "Naveen Bhat", "naveen.bhat@alms.example", "9811000006", Role.FINANCE, "Finance@123");
        User aarav = user("aarav", "Aarav Sharma", "aarav.sharma@mail.example", "9822000001", Role.PASSENGER, "Pass@1234");
        User diya = user("diya", "Diya Nair", "diya.nair@mail.example", "9822000002", Role.PASSENGER, "Pass@1234");
        User kabir = user("kabir", "Kabir Rao", "kabir.rao@mail.example", "9822000003", Role.PASSENGER, "Pass@1234");

        // ---- airports and routes
        Airport del = airport("DEL", "Indira Gandhi International", "New Delhi");
        Airport bom = airport("BOM", "Chhatrapati Shivaji Maharaj International", "Mumbai");
        Airport blr = airport("BLR", "Kempegowda International", "Bengaluru");
        Airport ixe = airport("IXE", "Mangaluru International", "Mangaluru");
        Airport hyd = airport("HYD", "Rajiv Gandhi International", "Hyderabad");
        Route delBom = pair(del, bom, 135), bomBlr = pair(bom, blr, 100), delBlr = pair(del, blr, 165);
        Route blrIxe = pair(blr, ixe, 60), bomIxe = pair(bom, ixe, 80), delHyd = pair(del, hyd, 150);
        Route bomDel = r.network.routeByPair("BOM", "DEL"), blrBom = r.network.routeByPair("BLR", "BOM");
        Route hydDel = r.network.routeByPair("HYD", "DEL");
        route(del, ixe, 230, false); // inactive route, used to show publication being rejected

        // ---- aircraft: three serviceable, one marked unavailable, one maintenance block
        Aircraft a101 = aircraft("VT-AL101", "Airbus A320", "A320", 180, AircraftStatus.ACTIVE, "Narrowbody, 180 seats");
        Aircraft a102 = aircraft("VT-AL102", "Boeing 737-800", "B737", 156, AircraftStatus.ACTIVE, "Narrowbody");
        Aircraft a103 = aircraft("VT-AL103", "ATR 72-600", "ATR72", 78, AircraftStatus.ACTIVE, "Regional turboprop");
        aircraft("VT-AL104", "Airbus A320", "A320", 180, AircraftStatus.UNAVAILABLE, "Grounded for inspection");
        block(a102, now.plusDays(3).withHour(6).withMinute(0), now.plusDays(3).withHour(14).withMinute(0), "A check");

        // ---- crew: active pilots and cabin crew, one expired qualification, one inactive employee
        LocalDate ok = now.toLocalDate().plusYears(1);
        CrewMember cap1 = crew("CAP-001", "Capt. Arjun Menon", CrewRole.CAPTAIN, ok, q("A320", ok), q("B737", ok));
        CrewMember cap2 = crew("CAP-002", "Capt. Fatima Siddiqui", CrewRole.CAPTAIN, ok, q("A320", ok), q("B737", ok), q("ATR72", ok));
        crew("CAP-003", "Capt. Harish Gowda", CrewRole.CAPTAIN, ok, q("A320", now.toLocalDate().minusMonths(2)));
        CrewMember fo1 = crew("FO-001", "F/O Ishaan Verma", CrewRole.FIRST_OFFICER, ok, q("A320", ok), q("B737", ok));
        CrewMember fo2 = crew("FO-002", "F/O Priyanka Das", CrewRole.FIRST_OFFICER, ok, q("A320", ok), q("B737", ok), q("ATR72", ok));
        CrewMember fo3 = crew("FO-003", "F/O Tarun Joshi", CrewRole.FIRST_OFFICER, ok, q("A320", ok));
        CrewMember[] cc = new CrewMember[7];
        String[] ccNames = {"Anjali Roy", "Bhavna Kamath", "Chetan Pillai", "Deepa Hegde", "Esha Fernandes", "Farhan Ali"};
        for (int i = 0; i < 6; i++) cc[i + 1] = crew("CC-01" + (i + 1), ccNames[i], CrewRole.CABIN_CREW, ok, q("CABIN-SAFETY", ok));
        CrewMember inactive = crew("CC-017", "Gauri Naik", CrewRole.CABIN_CREW, ok, q("CABIN-SAFETY", ok));
        inactive.active = false;

        // ---- flights in every status
        Flight al204 = flight("AL 204", delBom, day(2, 9, 0), 135, a101, FlightStatus.SCHEDULED, "4500", "B12");
        Flight al205 = flight("AL 205", bomDel, day(2, 13, 0), 135, a101, FlightStatus.SCHEDULED, "4400", null);
        Flight al310 = flight("AL 310", delBlr, day(3, 6, 30), 165, null, FlightStatus.SCHEDULED, "5200", null);
        LocalDateTime soon = now.plusHours(20).withMinute((now.getMinute() / 5) * 5);
        Flight al121 = flight("AL 121", blrIxe, soon, 60, a103, FlightStatus.DELAYED, "2800", "A3");
        Flight al530 = flight("AL 530", blrBom, now.plusMinutes(35), 100, a102, FlightStatus.BOARDING, "3900", "C4");
        Flight al618 = flight("AL 618", hydDel, now.minusHours(4), 150, a101, FlightStatus.DEPARTED, "4800", "D7");
        Flight al702 = flight("AL 702", delHyd, day(5, 11, 0), 150, null, FlightStatus.CANCELLED, "4700", null);
        flight("AL 900", bomIxe, day(7, 8, 30), 80, null, FlightStatus.DRAFT, "4100", null);

        // ---- crew assignments: AL 204 and AL 121 and AL 530 fully crewed, AL 205 partly, AL 310 none
        roster(al204, cap1, fo1, cc[1], cc[2]);
        roster(al205, cap2, fo2, cc[3]);
        roster(al121, cap2, fo2, cc[4], cc[5]);
        roster(al530, cap1, fo1, cc[1], cc[2]);
        roster(al618, cap1, fo3, cc[5], cc[6]);

        // ---- reservations (the first payment becomes SIM-<year>-00001 and belongs to the demo PNR Q7A2LM)
        book(al204, aarav, agent, "Q7A2LM", "12C", ReservationStatus.CONFIRMED, 3, PaymentStatus.CAPTURED, PaymentMethod.CARD, "XXXX XXXX XXXX 1111");
        book(al121, diya, null, "K3M9TD", "4A", ReservationStatus.CONFIRMED, 2, PaymentStatus.CAPTURED, PaymentMethod.UPI, "di***@okbank");
        Reservation checked = book(al121, kabir, null, "H8R2WZ", "5B", ReservationStatus.CHECKED_IN, 2, PaymentStatus.CAPTURED, PaymentMethod.CARD, "XXXX XXXX XXXX 4242");
        CheckIn ci = checkIn(checked, g1, al121, 1);
        bag(checked, ci, new BigDecimal("18.5"), BagStatus.ACCEPTED, g1);
        bag(checked, ci, new BigDecimal("14.0"), BagStatus.LOADED, g1);
        book(al310, aarav, null, "M4T6VX", "9D", ReservationStatus.HOLD, 0, null, null, null);
        book(al310, diya, null, "P5N8CJ", "14A", ReservationStatus.EXPIRED, 0, null, null, null);
        Reservation cancelled = book(al702, diya, null, "R9D4FB", "7F", ReservationStatus.CANCELLED, 4, PaymentStatus.REFUNDED, PaymentMethod.NETBANKING, "HDFC Bank net banking");
        refundFull(cancelled);
        book(al205, kabir, null, "S2G7HL", "20A", ReservationStatus.CANCELLED, 1, PaymentStatus.FAILED, PaymentMethod.CARD, "XXXX XXXX XXXX 0002");
        Reservation flown = book(al618, kabir, null, "W6Z3KN", "2A", ReservationStatus.FLOWN, 6, PaymentStatus.CAPTURED, PaymentMethod.CARD, "XXXX XXXX XXXX 1111");
        CheckIn ci2 = checkIn(flown, g1, al618, 1);
        bag(flown, ci2, new BigDecimal("16.0"), BagStatus.CLAIMED, g1);
        bag(flown, ci2, new BigDecimal("12.5"), BagStatus.MISHANDLED, g1);

        Notification n = new Notification();
        n.userId = diya.id;
        n.createdAt = now.minusDays(1);
        n.message = "Flight AL 702 was cancelled by the airline (PNR R9D4FB). A full refund has been recorded to your original payment.";
        r.audit.addNotification(n);
    }

    // ------------------------------------------------------------------ builders
    private LocalDateTime day(int plusDays, int h, int m) {
        return LocalDateTime.of(now.toLocalDate().plusDays(plusDays), LocalTime.of(h, m));
    }

    private User user(String username, String name, String email, String phone, Role role, String password) {
        User u = new User();
        u.username = username;
        u.fullName = name;
        u.email = email;
        u.phone = phone;
        u.role = role;
        u.salt = PasswordHasher.newSalt();
        u.passwordHash = PasswordHasher.hash(password, u.salt);
        u.createdAt = now.minusDays(30);
        return r.users.insert(u);
    }

    private Airport airport(String iata, String name, String city) {
        Airport a = new Airport();
        a.iata = iata; a.name = name; a.city = city; a.country = "India";
        return r.network.insertAirport(a);
    }

    private Route route(Airport o, Airport d, int minutes, boolean active) {
        Route x = new Route();
        x.originId = o.id; x.destinationId = d.id; x.durationMin = minutes; x.active = active;
        return r.network.insertRoute(x);
    }

    /** Creates the route in both directions and returns the outbound one. */
    private Route pair(Airport o, Airport d, int minutes) {
        Route out = route(o, d, minutes, true);
        route(d, o, minutes, true);
        return out;
    }

    private Aircraft aircraft(String tail, String model, String type, int seats, AircraftStatus st, String notes) {
        Aircraft a = new Aircraft();
        a.tailNumber = tail; a.model = model; a.typeCode = type; a.seatCapacity = seats; a.status = st; a.notes = notes;
        return r.fleet.insertAircraft(a);
    }

    private void block(Aircraft a, LocalDateTime s, LocalDateTime e, String reason) {
        MaintenanceBlock b = new MaintenanceBlock();
        b.aircraftId = a.id; b.startAt = s; b.endAt = e; b.reason = reason;
        r.fleet.insertBlock(b);
    }

    private Qualification q(String code, LocalDate until) { return new Qualification(code, until); }

    private CrewMember crew(String no, String name, CrewRole role, LocalDate medical, Qualification... quals) {
        CrewMember c = new CrewMember();
        c.employeeNo = no; c.name = name; c.role = role; c.medicalValidUntil = medical; c.phone = "9833000000";
        c.qualifications = new ArrayList<>(List.of(quals));
        return r.fleet.insertCrew(c);
    }

    private Flight flight(String no, Route rt, LocalDateTime dep, int minutes, Aircraft ac, FlightStatus st, String fare, String gate) {
        Flight f = new Flight();
        f.flightNo = no; f.routeId = rt.id; f.departureAt = dep; f.arrivalAt = dep.plusMinutes(minutes);
        f.aircraftId = ac == null ? null : ac.id;
        f.capacity = ac == null ? 180 : ac.seatCapacity;
        f.status = st; f.baseFare = Rules.money(new BigDecimal(fare)); f.gate = gate;
        f.statusChangedAt = now; f.statusChangedBy = "seed";
        return r.flights.insert(f);
    }

    private void roster(Flight f, CrewMember... members) {
        for (CrewMember c : members) {
            CrewAssignment a = new CrewAssignment();
            a.flightId = f.id; a.crewId = c.id; a.assignedRole = c.role;
            a.dutyStart = f.departureAt.minusMinutes(60); a.dutyEnd = f.arrivalAt.plusMinutes(30);
            r.flights.insertAssignment(a);
        }
    }

    private Reservation book(Flight f, User pax, User by, String pnr, String seat, ReservationStatus status, int daysAgo,
                             PaymentStatus payStatus, PaymentMethod method, String masked) {
        LocalDateTime created = now.minusDays(daysAgo).minusMinutes(status == ReservationStatus.HOLD ? 2 : 30);
        FareQuote quote = new FareQuote();
        quote.flightId = f.id;
        quote.lines = Rules.fareLines(f.baseFare);
        quote.baseFare = quote.lines.get(0).amount;
        quote.total = Rules.total(quote.lines);
        quote.taxesAndFees = quote.total.subtract(quote.baseFare);
        quote.quotedAt = created;
        r.bookings.insertQuote(quote);

        Reservation res = new Reservation();
        res.pnr = pnr; res.passengerId = pax.id; res.bookedById = by == null ? pax.id : by.id; res.flightId = f.id;
        res.seatNo = seat; res.fareQuoteId = quote.id; res.status = status; res.createdAt = created;
        res.holdExpiresAt = status == ReservationStatus.HOLD ? now.plusMinutes(8) : created.plusMinutes(10);
        if (status == ReservationStatus.CANCELLED) {
            res.cancelledAt = created.plusHours(1);
            res.cancelReason = payStatus == PaymentStatus.FAILED ? "Payment declined" : "Flight cancelled by the airline";
        }
        r.bookings.insert(res);
        if (status.occupiesSeat()) r.bookings.claimSeat(f.id, seat, res.id);

        if (payStatus != null) {
            Payment p = new Payment();
            p.reservationId = res.id; p.amount = quote.total; p.method = method.label; p.maskedInstrument = masked;
            p.status = payStatus; p.createdAt = created;
            r.finance.insertPayment(p);
            p.gatewayReference = String.format("SIM-%d-%05d", now.getYear(), p.id);
            if (payStatus != PaymentStatus.FAILED) {
                p.paidAt = created.plusMinutes(2);
                p.invoiceNo = String.format("INV-%d-%06d", now.getYear(), r.db.s().nextSequence("invoice"));
            }
        }
        boolean ticketed = status == ReservationStatus.CONFIRMED || status == ReservationStatus.CHECKED_IN
                || status == ReservationStatus.FLOWN || payStatus == PaymentStatus.REFUNDED;
        if (ticketed) {
            Ticket t = new Ticket();
            t.reservationId = res.id;
            t.ticketNo = String.format("098-%010d", r.db.s().nextSequence("ticket"));
            t.issuedAt = created.plusMinutes(2);
            t.status = status == ReservationStatus.FLOWN ? TicketStatus.USED
                    : status == ReservationStatus.CANCELLED ? TicketStatus.CANCELLED : TicketStatus.ISSUED;
            r.bookings.insertTicket(t);
        }
        return res;
    }

    private void refundFull(Reservation res) {
        Payment p = r.finance.latestFor(res.id);
        Refund f = new Refund();
        f.paymentId = p.id; f.amount = p.amount; f.retained = Rules.money(BigDecimal.ZERO);
        f.reason = RefundReason.AIRLINE_CANCELLED.label; f.operationKey = "RF-" + p.id; f.createdAt = res.cancelledAt.plusMinutes(5);
        r.finance.insertRefund(f);
    }

    private CheckIn checkIn(Reservation res, User agent, Flight f, int seq) {
        CheckIn c = new CheckIn();
        c.reservationId = res.id; c.agentId = agent.id; c.boardingSequence = seq;
        c.checkedInAt = res.createdAt.plusHours(1);
        f.lastBoardingSequence = Math.max(f.lastBoardingSequence, seq);
        return r.ground.insertCheckIn(c);
    }

    private void bag(Reservation res, CheckIn ci, BigDecimal kg, BagStatus finalState, User by) {
        List<Bag> existing = r.ground.bagsOf(res.id);
        BigDecimal already = BigDecimal.ZERO;
        for (Bag b : existing) already = already.add(b.weightKg);
        Bag b = new Bag();
        b.reservationId = res.id; b.checkinId = ci.id; b.weightKg = kg; b.excessCharge = Rules.excessCharge(already, kg);
        b.tagNo = String.format("BAG%07d", r.ground.nextTagNumber());
        b.status = finalState;
        r.ground.insertBag(b);
        List<BagStatus> path = switch (finalState) {
            case ACCEPTED -> List.of(BagStatus.ACCEPTED);
            case LOADED -> List.of(BagStatus.ACCEPTED, BagStatus.SCREENED, BagStatus.LOADED);
            case CLAIMED -> List.of(BagStatus.ACCEPTED, BagStatus.SCREENED, BagStatus.LOADED, BagStatus.UNLOADED, BagStatus.CLAIMED);
            case MISHANDLED -> List.of(BagStatus.ACCEPTED, BagStatus.SCREENED, BagStatus.LOADED, BagStatus.MISHANDLED);
            default -> List.of(BagStatus.ACCEPTED);
        };
        LocalDateTime t = ci.checkedInAt;
        for (BagStatus s : path) {
            BagEvent e = new BagEvent();
            e.bagId = b.id; e.state = s; e.actorId = by.id; e.eventTime = t = t.plusMinutes(10);
            e.note = s == BagStatus.MISHANDLED ? "Bag not found at the carousel; recovery started" : "";
            r.ground.insertEvent(e);
        }
    }
}
