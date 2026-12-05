package alms.service;

import alms.domain.*;
import alms.domain.Entities.*;
import alms.domain.Enums.*;
import alms.domain.Rules.RefundQuote;
import alms.infrastructure.PaymentGateway.PaymentRequest;
import alms.repository.Repos;
import alms.service.FinanceService.ChargeOutcome;
import alms.service.Views.*;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** M4 Reservations and Ticketing: R4.1 to R4.6, with the booking and payment steps inside one transaction. */
public class ReservationService extends ServiceBase {
    private final FinanceService finance;
    private final SecureRandom random = new SecureRandom();

    public ReservationService(Repos repos, Clock clock, FinanceService finance) {
        super(repos, clock);
        this.finance = finance;
    }

    /** UT-SEAT-01: expired holds are released so they no longer block another passenger. */
    public int expireHolds() {
        return db.tx(() -> {
            int n = 0;
            for (Reservation res : r.bookings.all()) {
                if (res.status == ReservationStatus.HOLD && res.holdExpiresAt != null && !res.holdExpiresAt.isAfter(now())) {
                    Rules.requireReservationTransition(ReservationStatus.HOLD, ReservationStatus.EXPIRED);
                    res.status = ReservationStatus.EXPIRED;
                    r.bookings.releaseSeat(res.flightId, res.seatNo);
                    audit(null, "HOLD_EXPIRE", res.pnr, "OK", res.seatNo);
                    n++;
                }
            }
            return n;
        });
    }

    // ------------------------------------------------------------------ R4.1 search
    public List<FlightOffer> search(User caller, String origin, String dest, LocalDate date) {
        authorize(caller, Role.PASSENGER, Role.RESERVATION_AGENT);
        expireHolds();
        if (origin == null || dest == null || origin.isBlank() || dest.isBlank()) throw new ValidationException("Select a valid origin and destination.");
        if (Rules.upper(origin).equals(Rules.upper(dest))) throw new ValidationException("Origin and destination must be different.");
        Route rt = r.network.routeByPair(Rules.upper(origin), Rules.upper(dest));
        if (rt == null || !rt.active) throw new ValidationException("Select a valid origin and destination. No active route exists for this pair.");
        if (date == null || date.isBefore(now().toLocalDate())) throw new ValidationException("Travel date must be today or later.");
        List<FlightOffer> out = new ArrayList<>();
        for (Flight f : r.flights.all()) {
            if (f.routeId != rt.id || !f.departureAt.toLocalDate().equals(date)) continue;
            if (!Rules.saleable(f.status) || !f.departureAt.isAfter(now())) continue;
            int left = f.capacity - r.bookings.activeSeats(f.id).size();
            if (left <= 0) continue;
            out.add(new FlightOffer(f, routeLabel(f), left, Rules.total(Rules.fareLines(f.baseFare))));
        }
        return out;
    }

    // ------------------------------------------------------------------ R4.2 seat map
    public SeatMap seatMap(User caller, long flightId) {
        authorize(caller, Role.PASSENGER, Role.RESERVATION_AGENT);
        expireHolds();
        Flight f = r.flights.byId(flightId);
        if (f == null) throw new DomainException("Flight not found.");
        return new SeatMap(f, Rules.seatLayout(f.capacity), r.bookings.activeSeats(f.id));
    }

    /**
     * R4.2 and R4.3. Creates a pending reservation with a unique PNR, a frozen fare quote and a timed seat hold.
     * The seat is re-checked at commit time; a failure leaves no partial reservation.
     */
    public Reservation holdSeat(User caller, long flightId, String seat, Long passengerId) {
        expireHolds();
        User actor = authorize(caller, Role.PASSENGER, Role.RESERVATION_AGENT);
        String seatNo = Rules.upper(seat);
        return db.tx(() -> {
            Flight f = r.flights.byId(flightId);
            if (f == null) throw new DomainException("Flight not found.");
            if (!Rules.saleable(f.status) || !f.departureAt.isAfter(now())) throw new DomainException("This flight is not open for sale.");
            long paxId;
            if (actor.role == Role.PASSENGER) {
                paxId = actor.id;
            } else {
                User pax = passengerId == null ? null : r.users.byId(passengerId);
                if (pax == null || pax.role != Role.PASSENGER || !pax.active) throw new ValidationException("Select a passenger account for the booking.");
                paxId = pax.id;
            }
            if (!Rules.seatExists(f.capacity, seatNo)) throw new ValidationException("Select a seat from the seat map.");
            for (Reservation other : r.bookings.forPassenger(paxId)) {
                if (other.flightId == f.id && other.status.occupiesSeat()) {
                    throw new DomainException("This passenger already holds seat " + other.seatNo + " on this flight (PNR " + other.pnr + ").");
                }
            }
            List<FareLine> lines = Rules.fareLines(f.baseFare);
            FareQuote q = new FareQuote();
            q.flightId = f.id;
            q.lines = lines;
            q.baseFare = lines.get(0).amount;
            q.total = Rules.total(lines);
            q.taxesAndFees = q.total.subtract(q.baseFare);
            q.quotedAt = now();
            r.bookings.insertQuote(q);

            Reservation res = new Reservation();
            res.pnr = newPnr();
            res.passengerId = paxId;
            res.bookedById = actor.id;
            res.flightId = f.id;
            res.seatNo = seatNo;
            res.fareQuoteId = q.id;
            res.status = ReservationStatus.HOLD;
            res.createdAt = now();
            res.holdExpiresAt = now().plus(Config.HOLD_DURATION);
            r.bookings.insert(res);
            r.bookings.claimSeat(f.id, seatNo, res.id);
            audit(actor, "SEAT_HOLD", res.pnr, "OK", f.flightNo + " " + seatNo);
            return res;
        });
    }

    /** The passenger or agent abandons a hold, for example to pick a different seat. */
    public void releaseHold(User caller, long reservationId) {
        User actor = authorize(caller, Role.PASSENGER, Role.RESERVATION_AGENT);
        db.tx(() -> {
            Reservation res = requireReservation(reservationId);
            requireOwnerOrAgent(actor, res);
            if (res.status != ReservationStatus.HOLD) return;
            Rules.requireReservationTransition(ReservationStatus.HOLD, ReservationStatus.CANCELLED);
            res.status = ReservationStatus.CANCELLED;
            res.cancelledAt = now();
            res.cancelReason = "Hold released";
            r.bookings.releaseSeat(res.flightId, res.seatNo);
            audit(actor, "HOLD_RELEASE", res.pnr, "OK", res.seatNo);
        });
    }

    // ------------------------------------------------------------------ R4.4 payment and e-ticket
    /**
     * Charges the demo gateway and issues the ticket atomically. An approved payment creates exactly one payment and
     * one ticket. A decline cancels the reservation, releases the seat and leaves a FAILED payment record, no ticket.
     */
    public PurchaseResult payAndIssue(User caller, long reservationId, PaymentRequest request) {
        expireHolds();
        User actor = authorize(caller, Role.PASSENGER, Role.RESERVATION_AGENT);
        return db.tx(() -> {
            Reservation res = requireReservation(reservationId);
            requireOwnerOrAgent(actor, res);
            if (res.status != ReservationStatus.HOLD) {
                throw new DomainException("This seat hold has expired or is no longer payable. Search again and reselect a seat.");
            }
            Flight f = r.flights.byId(res.flightId);
            if (!Rules.saleable(f.status)) throw new DomainException("This flight is not open for sale.");
            FareQuote q = r.bookings.quote(res.fareQuoteId);
            Rules.requireReservationTransition(ReservationStatus.HOLD, ReservationStatus.PENDING_PAYMENT);
            res.status = ReservationStatus.PENDING_PAYMENT;

            ChargeOutcome outcome = finance.charge(actor, res, q, request);
            Payment p = outcome.payment();
            if (outcome.result().approved()) {
                Rules.requireReservationTransition(ReservationStatus.PENDING_PAYMENT, ReservationStatus.CONFIRMED);
                res.status = ReservationStatus.CONFIRMED;
                Ticket t = new Ticket();
                t.reservationId = res.id;
                t.ticketNo = String.format("098-%010d", db.s().nextSequence("ticket"));
                t.issuedAt = now();
                r.bookings.insertTicket(t);
                audit(actor, "TICKET_ISSUE", res.pnr, "OK", t.ticketNo);
                return new PurchaseResult(true, "Payment approved. E-ticket " + t.ticketNo + " issued.", res, t, p);
            }
            Rules.requireReservationTransition(ReservationStatus.PENDING_PAYMENT, ReservationStatus.CANCELLED);
            res.status = ReservationStatus.CANCELLED;
            res.cancelledAt = now();
            res.cancelReason = "Payment declined";
            r.bookings.releaseSeat(res.flightId, res.seatNo);
            audit(actor, "BOOKING_RELEASE", res.pnr, "PAYMENT_DECLINED", res.seatNo);
            return new PurchaseResult(false, outcome.result().message(), res, null, p);
        });
    }

    // ------------------------------------------------------------------ R4.5 cancellation
    public RefundQuote quoteCancellation(User caller, long reservationId) {
        User actor = authorize(caller, Role.PASSENGER, Role.RESERVATION_AGENT);
        Reservation res = requireReservation(reservationId);
        requireOwnerOrAgent(actor, res);
        requireCancellable(res);
        Payment p = r.finance.capturedFor(res.id);
        if (p == null) return Rules.quoteRefund(java.math.BigDecimal.ZERO, java.math.BigDecimal.ZERO, Duration.ZERO, false);
        return finance.quoteFor(res, p, RefundReason.PASSENGER_INITIATED);
    }

    /** Cancels an eligible booking, records the refund once and releases the seat. */
    public CancellationResult cancel(User caller, long reservationId) {
        User actor = authorize(caller, Role.PASSENGER, Role.RESERVATION_AGENT);
        return db.tx(() -> {
            Reservation res = requireReservation(reservationId);
            requireOwnerOrAgent(actor, res);
            requireCancellable(res);
            res.cancelledAt = now();
            res.cancelReason = actor.role == Role.PASSENGER ? "Cancelled by passenger" : "Cancelled by agent " + actor.username;
            Payment p = r.finance.capturedFor(res.id);
            RefundQuote q;
            Refund rf = null;
            if (p == null) {
                q = Rules.quoteRefund(java.math.BigDecimal.ZERO, java.math.BigDecimal.ZERO, Duration.ZERO, false);
            } else {
                q = finance.quoteFor(res, p, RefundReason.PASSENGER_INITIATED);
                rf = finance.refund(actor, p, q, RefundReason.PASSENGER_INITIATED);
            }
            Rules.requireReservationTransition(res.status, ReservationStatus.CANCELLED);
            res.status = ReservationStatus.CANCELLED;
            Ticket t = r.bookings.ticketOf(res.id);
            if (t != null) t.status = TicketStatus.CANCELLED;
            r.bookings.releaseSeat(res.flightId, res.seatNo);
            audit(actor, "BOOKING_CANCEL", res.pnr, "OK", rf == null ? "no payment" : "refund " + Fmt.moneyPlain(rf.amount));
            return new CancellationResult(q, rf);
        });
    }

    private void requireCancellable(Reservation res) {
        switch (res.status) {
            case HOLD, PENDING_PAYMENT -> { }
            case CONFIRMED -> {
                Flight f = r.flights.byId(res.flightId);
                if (f.status == FlightStatus.DEPARTED || !f.departureAt.isAfter(now())) {
                    throw new DomainException("Cancellation after departure is not allowed.");
                }
            }
            case CHECKED_IN -> throw new DomainException("Cancellation after check-in is not allowed.");
            default -> throw new DomainException("This booking can no longer be cancelled. Current status: " + res.status + ".");
        }
    }

    // ------------------------------------------------------------------ R4.6 itinerary and listings
    public Itinerary itinerary(User caller, String pnr) {
        User u = authorize(caller);
        String ref = Rules.upper(pnr);
        if (!Rules.PNR.matcher(ref).matches()) throw new ValidationException("Enter a valid booking reference.");
        Reservation res = r.bookings.byPnr(ref);
        if (res == null) throw new DomainException("No booking found for this reference.");
        requireCanView(u, res);
        return buildItinerary(res);
    }

    /** Passengers see their own bookings; agents, finance and administrators can search all bookings. */
    public List<BookingRow> bookings(User caller, String filter) {
        User u = authorize(caller, Role.PASSENGER, Role.RESERVATION_AGENT, Role.FINANCE, Role.ADMIN);
        expireHolds();
        String text = filter == null ? "" : filter.trim().toLowerCase();
        List<BookingRow> out = new ArrayList<>();
        List<Reservation> source = u.role == Role.PASSENGER ? r.bookings.forPassenger(u.id) : r.bookings.all();
        for (Reservation res : source) {
            Flight f = r.flights.byId(res.flightId);
            User pax = r.users.byId(res.passengerId);
            FareQuote q = r.bookings.quote(res.fareQuoteId);
            BookingRow row = new BookingRow(res, f.flightNo, routeLabel(f), f.departureAt, q.total, pax.fullName);
            if (!text.isEmpty() && !(res.pnr.toLowerCase().contains(text) || f.flightNo.toLowerCase().contains(text)
                    || pax.fullName.toLowerCase().contains(text))) continue;
            out.add(row);
        }
        return out;
    }

    public List<Notification> notifications(User caller) {
        User u = authorize(caller);
        return r.audit.notificationsFor(u.id);
    }

    // ------------------------------------------------------------------ helpers
    private String newPnr() {
        String pnr;
        do {
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < Config.PNR_LENGTH; i++) b.append(Config.PNR_ALPHABET.charAt(random.nextInt(Config.PNR_ALPHABET.length())));
            pnr = b.toString();
        } while (r.bookings.pnrExists(pnr));
        return pnr;
    }

    private Reservation requireReservation(long id) {
        Reservation res = r.bookings.byId(id);
        if (res == null) throw new DomainException("Reservation not found.");
        return res;
    }

    private void requireOwnerOrAgent(User actor, Reservation res) {
        if (actor.role == Role.PASSENGER && res.passengerId != actor.id) {
            throw new AuthorizationException("You can only act on your own bookings.");
        }
    }
}
