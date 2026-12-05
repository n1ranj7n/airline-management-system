package alms.repository;

import alms.infrastructure.Database;

/** Bundles every repository so services and the seeder share one wiring point. */
public final class Repos {
    public final Database db;
    public final UserRepository users;
    public final NetworkRepository network;
    public final FleetRepository fleet;
    public final FlightRepository flights;
    public final BookingRepository bookings;
    public final FinanceRepository finance;
    public final GroundRepository ground;
    public final AuditRepository audit;

    public Repos(Database db) {
        this.db = db;
        this.users = new UserRepository(db);
        this.network = new NetworkRepository(db);
        this.fleet = new FleetRepository(db);
        this.flights = new FlightRepository(db);
        this.bookings = new BookingRepository(db);
        this.finance = new FinanceRepository(db);
        this.ground = new GroundRepository(db);
        this.audit = new AuditRepository(db);
    }
}
