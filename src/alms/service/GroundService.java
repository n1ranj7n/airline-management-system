package alms.service;

import alms.domain.*;
import alms.domain.Entities.*;
import alms.domain.Enums.*;
import alms.repository.Repos;
import alms.service.Views.BoardingPass;
import alms.service.Views.GroundView;
import alms.service.Views.Itinerary;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;

/** M5 Check-in and Baggage: R5.1 to R5.5. */
public class GroundService extends ServiceBase {

    public GroundService(Repos repos, Clock clock) { super(repos, clock); }

    /** R5.1. Accepts a PNR or a ticket number. A failed lookup throws, so the screen clears old passenger details. */
    public GroundView retrieve(User caller, String reference) {
        authorize(caller, Role.GROUND_STAFF, Role.ADMIN);
        String ref = reference == null ? "" : Rules.upper(reference);
        Reservation res;
        if (Rules.PNR.matcher(ref).matches()) {
            res = r.bookings.byPnr(ref);
        } else if (Rules.TICKET_NO.matcher(ref).matches()) {
            Ticket t = r.bookings.ticketByNo(ref);
            res = t == null ? null : r.bookings.byId(t.reservationId);
        } else {
            throw new ValidationException("Enter a valid booking reference: a 6 character PNR or a ticket number like 098-0000000001.");
        }
        if (res == null) throw new DomainException("No booking found for this reference.");
        Ticket t = r.bookings.ticketOf(res.id);
        if (t == null || t.status == TicketStatus.CANCELLED) throw new DomainException("This booking has no active ticket.");
        return view(res);
    }

    private GroundView view(Reservation res) {
        Flight f = r.flights.byId(res.flightId);
        Itinerary it = buildItinerary(res);
        return new GroundView(it, blocker(res, f), Rules.checkInWindow(now(), f.departureAt),
                r.ground.checkInOf(res.id), r.ground.bagsOf(res.id));
    }

    /** Returns null when the traveller may check in now, otherwise the reason (R5.2). */
    private String blocker(Reservation res, Flight f) {
        if (res.status == ReservationStatus.CHECKED_IN) return "Passenger is already checked in.";
        if (res.status == ReservationStatus.FLOWN) return "This ticket has already been used.";
        if (res.status != ReservationStatus.CONFIRMED) return "The booking is not confirmed (" + res.status + ").";
        Payment p = r.finance.capturedFor(res.id);
        if (p == null) return "Payment has not been captured for this ticket.";
        if (f.status != FlightStatus.SCHEDULED && f.status != FlightStatus.DELAYED) return "Check-in is closed because the flight is " + f.status + ".";
        CheckInWindow w = Rules.checkInWindow(now(), f.departureAt);
        if (w == CheckInWindow.NOT_YET_OPEN) {
            return "Online check-in is unavailable outside the specified time window. It opens "
                    + Fmt.dt(f.departureAt.minus(Config.CHECKIN_OPENS_BEFORE)) + ".";
        }
        if (w == CheckInWindow.CLOSED) {
            return "Online check-in is unavailable outside the specified time window. It closed "
                    + Fmt.dt(f.departureAt.minus(Config.CHECKIN_CLOSES_BEFORE)) + ".";
        }
        return null;
    }

    /** R5.2. Marks the reservation CHECKED_IN once, assigning the next boarding sequence for the flight. */
    public CheckIn checkIn(User caller, long reservationId, boolean identityConfirmed) {
        User actor = authorize(caller, Role.GROUND_STAFF, Role.ADMIN);
        if (!identityConfirmed) throw new ValidationException("Confirm the passenger's identity before checking in.");
        return db.tx(() -> {
            Reservation res = requireReservation(reservationId);
            Flight f = r.flights.byId(res.flightId);
            String why = blocker(res, f);
            if (why != null) throw new DomainException(why);
            Rules.requireReservationTransition(ReservationStatus.CONFIRMED, ReservationStatus.CHECKED_IN);
            f.lastBoardingSequence++;
            CheckIn c = new CheckIn();
            c.reservationId = res.id;
            c.checkedInAt = now();
            c.boardingSequence = f.lastBoardingSequence;
            c.agentId = actor.id;
            r.ground.insertCheckIn(c);
            res.status = ReservationStatus.CHECKED_IN;
            audit(actor, "CHECK_IN", res.pnr, "OK", "sequence " + c.boardingSequence);
            return c;
        });
    }

    /** R5.3. Boarding pass data for a checked in reservation. A missing gate is shown as pending, never invented. */
    public BoardingPass boardingPass(User caller, long reservationId) {
        User u = authorize(caller, Role.GROUND_STAFF, Role.ADMIN, Role.PASSENGER, Role.RESERVATION_AGENT);
        Reservation res = requireReservation(reservationId);
        if (u.role == Role.PASSENGER && res.passengerId != u.id) throw new AuthorizationException("You can only view your own bookings.");
        if (res.status != ReservationStatus.CHECKED_IN && res.status != ReservationStatus.FLOWN) {
            throw new DomainException("No boarding pass is available until the passenger has checked in.");
        }
        Flight f = r.flights.byId(res.flightId);
        Route rt = r.network.route(f.routeId);
        CheckIn c = r.ground.checkInOf(res.id);
        Ticket t = r.bookings.ticketOf(res.id);
        return new BoardingPass(r.users.byId(res.passengerId).fullName, res.pnr, t == null ? "" : t.ticketNo, f.flightNo,
                r.network.originCode(rt), r.network.destCode(rt), f.departureAt, f.departureAt.minus(Config.BOARDING_BEFORE_DEPARTURE),
                f.gate == null ? "Pending" : f.gate, "Pending", res.seatNo, c == null ? 0 : c.boardingSequence);
    }

    /** R5.4. Registers a checked bag against a checked in passenger, enforcing count and weight limits. */
    public Bag registerBag(User caller, long reservationId, BigDecimal weightKg) {
        User actor = authorize(caller, Role.GROUND_STAFF, Role.ADMIN);
        if (weightKg == null || weightKg.signum() <= 0 || weightKg.compareTo(Config.MAX_BAG_KG) > 0) {
            throw new ValidationException("Enter a valid checked-bag weight: more than 0 and at most " + Config.MAX_BAG_KG + " kg.");
        }
        return db.tx(() -> {
            Reservation res = requireReservation(reservationId);
            if (res.status != ReservationStatus.CHECKED_IN) throw new DomainException("Baggage can only be accepted for a checked in passenger.");
            List<Bag> existing = r.ground.bagsOf(res.id);
            if (existing.size() >= Config.MAX_BAGS) throw new DomainException("The limit of " + Config.MAX_BAGS + " checked bags per passenger has been reached.");
            BigDecimal already = BigDecimal.ZERO;
            for (Bag b : existing) already = already.add(b.weightKg);
            CheckIn c = r.ground.checkInOf(res.id);
            Bag bag = new Bag();
            bag.reservationId = res.id;
            bag.checkinId = c.id;
            bag.weightKg = weightKg.setScale(1, java.math.RoundingMode.HALF_UP);
            bag.excessCharge = Rules.excessCharge(already, bag.weightKg);
            bag.tagNo = String.format("BAG%07d", r.ground.nextTagNumber());
            bag.status = BagStatus.ACCEPTED;
            r.ground.insertBag(bag);
            addEvent(bag, BagStatus.ACCEPTED, actor, "Accepted at check-in desk");
            audit(actor, "BAG_REGISTER", bag.tagNo, "OK", bag.weightKg + " kg, excess " + Fmt.moneyPlain(bag.excessCharge));
            return bag;
        });
    }

    /** R5.5. Moves a bag to its next permitted state and appends an immutable event. */
    public Bag advanceBag(User caller, String tag, BagStatus next, String note) {
        User actor = authorize(caller, Role.GROUND_STAFF, Role.ADMIN);
        String t = Rules.upper(tag);
        if (!Rules.BAG_TAG.matcher(t).matches()) throw new ValidationException("Enter a valid bag tag, for example BAG0000001.");
        return db.tx(() -> {
            Bag bag = r.ground.bagByTag(t);
            if (bag == null) throw new DomainException("Unknown bag tag.");
            Rules.requireBagTransition(bag.status, next);
            bag.status = next;
            addEvent(bag, next, actor, note == null || note.isBlank() ? "" : note.trim());
            audit(actor, "BAG_STATE", bag.tagNo, "OK", next.name());
            return bag;
        });
    }

    public Bag findBag(String tag) {
        String t = Rules.upper(tag);
        if (!Rules.BAG_TAG.matcher(t).matches()) throw new ValidationException("Enter a valid bag tag, for example BAG0000001.");
        Bag b = r.ground.bagByTag(t);
        if (b == null) throw new DomainException("Unknown bag tag.");
        return b;
    }

    public List<BagEvent> history(long bagId) { return r.ground.eventsOf(bagId); }
    public List<Bag> bagsOf(long reservationId) { return r.ground.bagsOf(reservationId); }
    public String operatorName(long userId) { User u = r.users.byId(userId); return u == null ? "system" : u.username; }

    private void addEvent(Bag bag, BagStatus state, User actor, String note) {
        BagEvent e = new BagEvent();
        e.bagId = bag.id;
        e.state = state;
        e.actorId = actor.id;
        e.eventTime = now();
        e.note = note;
        r.ground.insertEvent(e);
    }

    private Reservation requireReservation(long id) {
        Reservation res = r.bookings.byId(id);
        if (res == null) throw new DomainException("Reservation not found.");
        return res;
    }
}
