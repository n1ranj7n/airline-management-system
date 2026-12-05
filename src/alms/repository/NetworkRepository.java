package alms.repository;

import alms.domain.Entities.Airport;
import alms.domain.Entities.Route;
import alms.infrastructure.Database;

import java.util.Comparator;
import java.util.List;

public class NetworkRepository {
    private final Database db;
    NetworkRepository(Database db) { this.db = db; }

    public Airport insertAirport(Airport a) { return db.s().airports.insert(a); }
    public Airport airport(long id) { return db.s().airports.get(id); }
    public Airport airportByIata(String iata) { return db.s().airports.first(a -> a.iata.equals(iata)); }
    public List<Airport> airports() {
        List<Airport> l = db.s().airports.all();
        l.sort(Comparator.comparing(a -> a.iata));
        return l;
    }

    public Route insertRoute(Route r) { return db.s().routes.insert(r); }
    public Route route(long id) { return db.s().routes.get(id); }
    public List<Route> routes() { return db.s().routes.all(); }
    public Route activeRoute(long originId, long destId) {
        return db.s().routes.first(r -> r.active && r.originId == originId && r.destinationId == destId);
    }
    public Route routeByPair(String origin, String dest) {
        Airport o = airportByIata(origin), d = airportByIata(dest);
        if (o == null || d == null) return null;
        return db.s().routes.first(r -> r.originId == o.id && r.destinationId == d.id);
    }

    /** "DEL" style code for the origin or destination of a route. */
    public String originCode(Route r) { return airport(r.originId).iata; }
    public String destCode(Route r) { return airport(r.destinationId).iata; }
    public String label(Route r) { return originCode(r) + " → " + destCode(r); }
}
