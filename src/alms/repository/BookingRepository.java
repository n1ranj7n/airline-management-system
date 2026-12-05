package alms.repository;

import alms.domain.DomainException;
import alms.domain.Entities.FareQuote;
import alms.domain.Entities.Reservation;
import alms.domain.Entities.Ticket;
import alms.infrastructure.Database;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class BookingRepository {
    private final Database db;
    BookingRepository(Database db) { this.db = db; }

    public Reservation insert(Reservation r) { return db.s().reservations.insert(r); }
    public Reservation byId(long id) { return db.s().reservations.get(id); }
    public Reservation byPnr(String pnr) { return db.s().reservations.first(r -> r.pnr.equals(pnr)); }
    public boolean pnrExists(String pnr) { return byPnr(pnr) != null; }
    public List<Reservation> all() {
        List<Reservation> l = db.s().reservations.all();
        l.sort(Comparator.comparing((Reservation r) -> r.createdAt).reversed());
        return l;
    }
    public List<Reservation> forFlight(long flightId) { return db.s().reservations.where(r -> r.flightId == flightId); }
    public List<Reservation> forPassenger(long userId) {
        List<Reservation> l = db.s().reservations.where(r -> r.passengerId == userId);
        l.sort(Comparator.comparing((Reservation r) -> r.createdAt).reversed());
        return l;
    }

    public FareQuote insertQuote(FareQuote q) { return db.s().fareQuotes.insert(q); }
    public FareQuote quote(long id) { return db.s().fareQuotes.get(id); }

    public Ticket insertTicket(Ticket t) { return db.s().tickets.insert(t); }
    public Ticket ticketOf(long reservationId) { return db.s().tickets.first(t -> t.reservationId == reservationId); }
    public Ticket ticketByNo(String no) { return db.s().tickets.first(t -> t.ticketNo.equals(no)); }

    // Unique seat allocation index (SEAT-02: at most one active allocation per flight and seat)
    private static String key(long flightId, String seat) { return flightId + "|" + seat; }

    public void claimSeat(long flightId, String seat, long reservationId) {
        Long prev = db.s().seatIndex.putIfAbsent(key(flightId, seat), reservationId);
        if (prev != null) throw new DomainException("Seat is no longer available. Refresh the seat map.");
    }
    public void releaseSeat(long flightId, String seat) { db.s().seatIndex.remove(key(flightId, seat)); }
    public boolean seatTaken(long flightId, String seat) { return db.s().seatIndex.containsKey(key(flightId, seat)); }

    /** Seat to reservation id for all active seats on a flight. */
    public Map<String, Long> activeSeats(long flightId) {
        String prefix = flightId + "|";
        Map<String, Long> out = new HashMap<>();
        for (Map.Entry<String, Long> e : db.s().seatIndex.entrySet()) {
            if (e.getKey().startsWith(prefix)) out.put(e.getKey().substring(prefix.length()), e.getValue());
        }
        return out;
    }
}
