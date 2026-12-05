package alms.infrastructure;

import alms.domain.Entities.*;

import java.io.Serializable;
import java.util.HashMap;
import java.util.Map;

/**
 * The whole persistent state of ALMS. One table per entity of SRS section 4.7, plus the unique indexes
 * that the report asks the database to enforce (NF4): active seat allocation, refund operation keys,
 * and counters for ticket, invoice and baggage numbers.
 */
public class Store implements Serializable {
    private static final long serialVersionUID = 1L;

    public final Table<User> users = new Table<>();
    public final Table<Airport> airports = new Table<>();
    public final Table<Route> routes = new Table<>();
    public final Table<Aircraft> aircraft = new Table<>();
    public final Table<MaintenanceBlock> maintenance = new Table<>();
    public final Table<CrewMember> crew = new Table<>();
    public final Table<Flight> flights = new Table<>();
    public final Table<CrewAssignment> crewAssignments = new Table<>();
    public final Table<FareQuote> fareQuotes = new Table<>();
    public final Table<Reservation> reservations = new Table<>();
    public final Table<Ticket> tickets = new Table<>();
    public final Table<Payment> payments = new Table<>();
    public final Table<Refund> refunds = new Table<>();
    public final Table<CheckIn> checkIns = new Table<>();
    public final Table<Bag> bags = new Table<>();
    public final Table<BagEvent> bagEvents = new Table<>();
    public final Table<AuditEvent> audit = new Table<>();
    public final Table<Notification> notifications = new Table<>();

    /** Unique index: "flightId|seat" to reservation id. At most one active allocation per flight seat. */
    public final Map<String, Long> seatIndex = new HashMap<>();
    /** Unique index of refund operation keys (idempotency, R6.5). */
    public final Map<String, Long> refundKeys = new HashMap<>();
    public final Map<String, Long> sequences = new HashMap<>();

    public long nextSequence(String name) {
        long v = sequences.merge(name, 1L, Long::sum);
        return v;
    }
}
