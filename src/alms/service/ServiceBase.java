package alms.service;

import alms.domain.AuthorizationException;
import alms.domain.Entities.AuditEvent;
import alms.domain.Entities.Flight;
import alms.domain.Entities.Reservation;
import alms.domain.Entities.User;
import alms.domain.Enums.Role;
import alms.infrastructure.Database;
import alms.repository.Repos;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Arrays;

/**
 * Shared plumbing for services: injected clock and database (NF8), role checks that do not trust the GUI (NF3)
 * and audit logging (NF11).
 */
abstract class ServiceBase {
    protected final Repos r;
    protected final Database db;
    protected final Clock clock;

    ServiceBase(Repos repos, Clock clock) {
        this.r = repos;
        this.db = repos.db;
        this.clock = clock;
    }

    protected LocalDateTime now() { return LocalDateTime.now(clock).withNano(0); }

    /**
     * Reloads the caller from the database and checks that the account is active and holds one of the allowed roles.
     * Passing no roles only requires a signed in, active user.
     */
    protected User authorize(User caller, Role... allowed) {
        if (caller == null) throw new AuthorizationException("Please sign in to continue.");
        User u = r.users.byId(caller.id);
        if (u == null || !u.active || u.locked) throw new AuthorizationException("Your account is not active.");
        if (allowed.length > 0 && Arrays.stream(allowed).noneMatch(x -> x == u.role)) {
            throw new AuthorizationException("Your role does not permit this operation.");
        }
        return u;
    }

    /** R4.6 and NF10: passengers see only their own bookings; selected staff roles may view any booking. */
    protected void requireCanView(User u, Reservation res) {
        if (u.role == Role.PASSENGER) {
            if (res.passengerId != u.id) throw new AuthorizationException("You can only view your own bookings.");
        } else if (u.role != Role.RESERVATION_AGENT && u.role != Role.GROUND_STAFF
                && u.role != Role.FINANCE && u.role != Role.ADMIN) {
            throw new AuthorizationException("Your role does not permit this operation.");
        }
    }

    protected String routeLabel(Flight f) { return r.network.label(r.network.route(f.routeId)); }

    protected Views.Itinerary buildItinerary(Reservation res) {
        Flight f = r.flights.byId(res.flightId);
        User pax = r.users.byId(res.passengerId);
        User by = r.users.byId(res.bookedById);
        return new Views.Itinerary(res, f, routeLabel(f), pax == null ? "Unknown" : pax.fullName, r.bookings.ticketOf(res.id),
                r.bookings.quote(res.fareQuoteId), r.finance.latestFor(res.id), by == null ? "" : by.fullName);
    }

    protected void audit(User actor, String type, String target, String outcome, String detail) {
        AuditEvent e = new AuditEvent();
        e.actorId = actor == null ? 0 : actor.id;
        e.actorName = actor == null ? "system" : actor.username;
        e.eventType = type;
        e.target = target;
        e.outcome = outcome;
        e.detail = detail;
        e.at = now();
        r.audit.add(e);
    }
}
