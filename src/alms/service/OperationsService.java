package alms.service;

import alms.domain.*;
import alms.domain.Entities.*;
import alms.domain.Enums.*;
import alms.repository.Repos;
import alms.service.Views.FlightRow;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** M2 Routes and Flight Operations: R2.1, R2.2, R2.4, R2.5 and the airline initiated cancellation workflow. */
public class OperationsService extends ServiceBase {
    private final FinanceService finance;

    public OperationsService(Repos repos, Clock clock, FinanceService finance) {
        super(repos, clock);
        this.finance = finance;
    }

    // ------------------------------------------------------------------ reference data and routes (R2.1)
    public List<Airport> airports() { return r.network.airports(); }
    public List<Route> routes() { return r.network.routes(); }
    public String routeLabel(Route rt) { return r.network.label(rt); }

    public Airport addAirport(User caller, String iata, String name, String city, String country) {
        User actor = authorize(caller, Role.ADMIN);
        String code = Rules.upper(iata);
        if (!Rules.IATA.matcher(code).matches()) throw new ValidationException("Airport code must be three letters, for example DEL.");
        if (name == null || name.isBlank() || city == null || city.isBlank()) throw new ValidationException("Airport name and city are required.");
        return db.tx(() -> {
            if (r.network.airportByIata(code) != null) throw new ValidationException("Airport " + code + " already exists.");
            Airport a = new Airport();
            a.iata = code;
            a.name = name.trim();
            a.city = city.trim();
            a.country = country == null || country.isBlank() ? "India" : country.trim();
            r.network.insertAirport(a);
            audit(actor, "AIRPORT_ADD", code, "OK", a.city);
            return a;
        });
    }

    public Route saveRoute(User caller, String originIata, String destIata, int durationMin) {
        User actor = authorize(caller, Role.ADMIN, Role.OPS_MANAGER);
        return db.tx(() -> {
            Airport o = r.network.airportByIata(Rules.upper(originIata));
            Airport d = r.network.airportByIata(Rules.upper(destIata));
            if (o == null || d == null || !o.active || !d.active) throw new ValidationException("Select a valid origin and destination.");
            if (o.id == d.id) throw new ValidationException("Origin and destination must be different.");
            if (durationMin < 20 || durationMin > 1440) throw new ValidationException("Planned duration must be between 20 and 1440 minutes.");
            if (r.network.activeRoute(o.id, d.id) != null) throw new ValidationException("An active route " + o.iata + " to " + d.iata + " already exists.");
            Route rt = new Route();
            rt.originId = o.id;
            rt.destinationId = d.id;
            rt.durationMin = durationMin;
            r.network.insertRoute(rt);
            audit(actor, "ROUTE_SAVE", r.network.label(rt), "OK", durationMin + " min");
            return rt;
        });
    }

    public void updateRoute(User caller, long routeId, int durationMin, boolean active) {
        User actor = authorize(caller, Role.ADMIN, Role.OPS_MANAGER);
        db.tx(() -> {
            Route rt = r.network.route(routeId);
            if (rt == null) throw new DomainException("Route not found.");
            if (durationMin < 20 || durationMin > 1440) throw new ValidationException("Planned duration must be between 20 and 1440 minutes.");
            if (active && !rt.active) {
                Route dup = r.network.activeRoute(rt.originId, rt.destinationId);
                if (dup != null && dup.id != rt.id) throw new ValidationException("Another active route already uses this airport pair.");
            }
            rt.durationMin = durationMin;
            rt.active = active;
            audit(actor, "ROUTE_UPDATE", r.network.label(rt), "OK", (active ? "active, " : "inactive, ") + durationMin + " min");
        });
    }

    // ------------------------------------------------------------------ flights (R2.2, R2.4)
    public Flight createFlight(User caller, String flightNo, long routeId, LocalDateTime dep, LocalDateTime arr,
                               BigDecimal baseFare, int capacity, boolean publish) {
        User actor = authorize(caller, Role.ADMIN, Role.OPS_MANAGER);
        String no = Rules.normalizeFlightNo(flightNo);
        if (!Rules.FLIGHT_NO.matcher(no).matches()) throw new ValidationException("Flight number must look like AL 204.");
        if (dep == null || arr == null) throw new ValidationException("Departure and arrival are required.");
        if (!arr.isAfter(dep)) throw new ValidationException("Arrival must be later than departure.");
        if (!dep.isAfter(now())) throw new ValidationException("Departure must be in the future.");
        if (dep.isAfter(now().plusDays(365))) throw new ValidationException("Departure is beyond the supported operating period of 365 days.");
        if (baseFare == null || baseFare.signum() <= 0 || baseFare.compareTo(new BigDecimal("500000")) > 0) {
            throw new ValidationException("Base fare must be a positive amount up to 500000.");
        }
        if (capacity < 1 || capacity > 600) throw new ValidationException("Capacity must be between 1 and 600 seats.");
        return db.tx(() -> {
            Route rt = r.network.route(routeId);
            if (rt == null || !rt.active) throw new ValidationException("Select a valid origin and destination. The route must be active.");
            long minutes = Duration.between(dep, arr).toMinutes();
            if (minutes < rt.durationMin * Config.MIN_DURATION_RATIO || minutes > rt.durationMin * Config.MAX_DURATION_RATIO) {
                throw new ValidationException("Flight duration of " + minutes + " minutes is not valid for a route planned at " + rt.durationMin + " minutes.");
            }
            if (r.flights.byNumberOnDate(no, dep.toLocalDate()) != null) throw new ValidationException("Flight " + no + " is already scheduled on that date.");
            Flight f = new Flight();
            f.flightNo = no;
            f.routeId = routeId;
            f.departureAt = dep;
            f.arrivalAt = arr;
            f.baseFare = Rules.money(baseFare);
            f.capacity = capacity;
            f.status = publish ? FlightStatus.SCHEDULED : FlightStatus.DRAFT;
            f.statusChangedAt = now();
            f.statusChangedBy = actor.username;
            r.flights.insert(f);
            audit(actor, "FLIGHT_CREATE", no, "OK", f.status + " " + r.network.label(rt));
            return f;
        });
    }

    public Flight updateFlight(User caller, long flightId, String gate, BigDecimal baseFare) {
        User actor = authorize(caller, Role.ADMIN, Role.OPS_MANAGER);
        String g = gate == null ? "" : Rules.upper(gate);
        if (!g.isEmpty() && !Rules.GATE.matcher(g).matches()) throw new ValidationException("Gate must look like B12.");
        return db.tx(() -> {
            Flight f = requireFlight(flightId);
            if (f.status == FlightStatus.DEPARTED || f.status == FlightStatus.CANCELLED) {
                throw new DomainException("A " + f.status + " flight can no longer be edited.");
            }
            if (baseFare != null && baseFare.compareTo(f.baseFare) != 0) {
                if (f.status == FlightStatus.BOARDING) throw new DomainException("The fare cannot change during boarding.");
                if (baseFare.signum() <= 0) throw new ValidationException("Base fare must be a positive amount.");
                f.baseFare = Rules.money(baseFare);
            }
            f.gate = g.isEmpty() ? null : g;
            audit(actor, "FLIGHT_UPDATE", f.flightNo, "OK", "gate " + (f.gate == null ? "pending" : f.gate));
            return f;
        });
    }

    /** R2.4. Cancellation is not available here; it has its own workflow because it affects passengers and refunds. */
    public Flight updateStatus(User caller, long flightId, FlightStatus target) {
        User actor = authorize(caller, Role.ADMIN, Role.OPS_MANAGER, Role.GROUND_STAFF);
        if (target == FlightStatus.CANCELLED) throw new DomainException("Cancellation is a separate controlled process. Use Cancel flight.");
        if (actor.role == Role.GROUND_STAFF && target != FlightStatus.BOARDING && target != FlightStatus.DEPARTED) {
            throw new AuthorizationException("Your role does not permit this operation.");
        }
        return db.tx(() -> {
            Flight f = requireFlight(flightId);
            Rules.requireFlightTransition(f.status, target);
            if (target == FlightStatus.SCHEDULED && !f.departureAt.isAfter(now())) {
                throw new DomainException("A draft flight can only be published while its departure is in the future.");
            }
            if (target == FlightStatus.BOARDING) {
                FlightRow row = row(f);
                if (!row.ready()) throw new DomainException("Flight is not ready for boarding: " + row.readiness() + ".");
            }
            if (target == FlightStatus.DEPARTED) {
                for (Reservation res : r.bookings.forFlight(f.id)) {
                    if (res.status == ReservationStatus.CHECKED_IN) {
                        res.status = ReservationStatus.FLOWN;
                        Ticket t = r.bookings.ticketOf(res.id);
                        if (t != null) t.status = TicketStatus.USED;
                    }
                }
            }
            FlightStatus old = f.status;
            f.status = target;
            f.statusChangedAt = now();
            f.statusChangedBy = actor.username;
            audit(actor, "FLIGHT_STATUS", f.flightNo, "OK", old + " to " + target);
            return f;
        });
    }

    /**
     * Airline initiated cancellation. Every paid booking is cancelled with a full refund, seats are released
     * and a notification is queued for each passenger. Returns the number of refunded bookings.
     */
    public int cancelFlight(User caller, long flightId, String reason) {
        User actor = authorize(caller, Role.ADMIN, Role.OPS_MANAGER);
        if (reason == null || reason.isBlank()) throw new ValidationException("A cancellation reason is required.");
        return db.tx(() -> {
            Flight f = requireFlight(flightId);
            Rules.requireFlightTransition(f.status, FlightStatus.CANCELLED);
            f.status = FlightStatus.CANCELLED;
            f.statusChangedAt = now();
            f.statusChangedBy = actor.username;
            int refunded = 0;
            for (Reservation res : r.bookings.forFlight(f.id)) {
                ReservationStatus s = res.status;
                if (s == ReservationStatus.HOLD || s == ReservationStatus.PENDING_PAYMENT) {
                    Rules.requireReservationTransition(s, ReservationStatus.CANCELLED);
                    res.status = ReservationStatus.CANCELLED;
                    res.cancelledAt = now();
                    res.cancelReason = "Flight cancelled by the airline";
                    r.bookings.releaseSeat(f.id, res.seatNo);
                } else if (s == ReservationStatus.CONFIRMED || s == ReservationStatus.CHECKED_IN) {
                    Rules.requireReservationTransition(s, ReservationStatus.CANCELLED);
                    Payment p = r.finance.capturedFor(res.id);
                    res.status = ReservationStatus.CANCELLED;
                    res.cancelledAt = now();
                    res.cancelReason = "Flight cancelled by the airline: " + reason.trim();
                    r.bookings.releaseSeat(f.id, res.seatNo);
                    Ticket t = r.bookings.ticketOf(res.id);
                    if (t != null) t.status = TicketStatus.CANCELLED;
                    String amount = "";
                    if (p != null) {
                        Refund rf = finance.refund(actor, p, finance.quoteFor(res, p, RefundReason.AIRLINE_CANCELLED), RefundReason.AIRLINE_CANCELLED);
                        amount = " A full refund of " + Fmt.money(rf.amount) + " has been recorded to your original payment.";
                    }
                    Notification n = new Notification();
                    n.userId = res.passengerId;
                    n.createdAt = now();
                    n.message = "Flight " + f.flightNo + " on " + Fmt.dt(f.departureAt) + " was cancelled by the airline (PNR " + res.pnr + ")." + amount;
                    r.audit.addNotification(n);
                    refunded++;
                }
            }
            audit(actor, "FLIGHT_CANCEL", f.flightNo, "OK", refunded + " booking(s) refunded: " + reason.trim());
            return refunded;
        });
    }

    // ------------------------------------------------------------------ operations board (R2.5)
    public List<FlightRow> board(User caller, LocalDate date, String origin, String dest, FlightStatus status,
                                 String flightText, String tailText) {
        authorize(caller, Role.ADMIN, Role.OPS_MANAGER);
        String ft = flightText == null ? "" : Rules.upper(flightText).replace(" ", "");
        String tt = tailText == null ? "" : Rules.upper(tailText);
        List<FlightRow> out = new ArrayList<>();
        for (Flight f : r.flights.all()) {
            if (date != null && !f.departureAt.toLocalDate().equals(date)) continue;
            if (status != null && f.status != status) continue;
            Route rt = r.network.route(f.routeId);
            if (origin != null && !origin.isBlank() && !r.network.originCode(rt).equals(Rules.upper(origin))) continue;
            if (dest != null && !dest.isBlank() && !r.network.destCode(rt).equals(Rules.upper(dest))) continue;
            if (!ft.isEmpty() && !f.flightNo.replace(" ", "").contains(ft)) continue;
            if (!tt.isEmpty()) {
                Aircraft ac = f.aircraftId == null ? null : r.fleet.aircraft(f.aircraftId);
                if (ac == null || !ac.tailNumber.contains(tt)) continue;
            }
            out.add(row(f));
        }
        return out;
    }

    FlightRow row(Flight f) {
        Aircraft ac = f.aircraftId == null ? null : r.fleet.aircraft(f.aircraftId);
        int assigned = r.flights.assignmentsForFlight(f.id).size();
        int required = Config.requiredCrewTotal();
        String readiness;
        boolean ready = false;
        if (f.status == FlightStatus.CANCELLED) readiness = "Cancelled";
        else if (f.status == FlightStatus.DEPARTED) readiness = "Operated";
        else if (ac == null) readiness = "Aircraft missing";
        else if (maintenanceOverlap(f, ac)) readiness = "Review: maintenance overlap";
        else if (assigned < required) readiness = "Crew incomplete (" + assigned + "/" + required + ")";
        else { readiness = "Ready"; ready = true; }
        return new FlightRow(f, routeLabel(f), ac == null ? "Unassigned" : ac.tailNumber, assigned, required,
                readiness, ready, r.bookings.activeSeats(f.id).size());
    }

    private boolean maintenanceOverlap(Flight f, Aircraft ac) {
        for (MaintenanceBlock b : r.fleet.blocks(ac.id)) if (Rules.intersects(f.departureAt, f.arrivalAt, b.startAt, b.endAt)) return true;
        return false;
    }

    private Flight requireFlight(long id) {
        Flight f = r.flights.byId(id);
        if (f == null) throw new DomainException("Flight not found.");
        return f;
    }
}
