package alms;

import alms.infrastructure.Database;
import alms.infrastructure.PaymentGateway;
import alms.infrastructure.SimulatorGateway;
import alms.repository.Repos;
import alms.repository.SeedData;
import alms.service.*;

import java.nio.file.Path;
import java.time.Clock;

/** Composition root: creates the database, repositories, adapters and services once and shares them with the GUI. */
public final class AppContext {
    public final Database db;
    public final Clock clock;
    public final Repos repos;
    public final PaymentGateway gateway;
    public final AuthService auth;
    public final FinanceService finance;
    public final OperationsService ops;
    public final ResourceService resources;
    public final ReservationService reservations;
    public final GroundService ground;
    public final ReportService reports;

    public AppContext(Database db, Clock clock, PaymentGateway gateway) {
        this.db = db;
        this.clock = clock;
        this.gateway = gateway;
        this.repos = new Repos(db);
        this.auth = new AuthService(repos, clock);
        this.finance = new FinanceService(repos, clock, gateway);
        this.ops = new OperationsService(repos, clock, finance);
        this.resources = new ResourceService(repos, clock);
        this.reservations = new ReservationService(repos, clock, finance);
        this.ground = new GroundService(repos, clock);
        this.reports = new ReportService(repos, clock);
    }

    /** Opens the file database, seeding the demonstration data on first launch. */
    public static AppContext open(Path file) {
        Clock clock = Clock.systemDefaultZone();
        AppContext ctx = new AppContext(Database.open(file), clock, new SimulatorGateway(clock));
        SeedData.seedIfEmpty(ctx.repos, clock);
        return ctx;
    }

    /** Disposable in-memory context with a caller supplied clock, used by tests and screenshots. */
    public static AppContext inMemory(Clock clock, boolean seed) {
        AppContext ctx = new AppContext(Database.inMemory(), clock, new SimulatorGateway(clock));
        if (seed) SeedData.seedIfEmpty(ctx.repos, clock);
        return ctx;
    }
}
