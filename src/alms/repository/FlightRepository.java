package alms.repository;

import alms.domain.Entities.CrewAssignment;
import alms.domain.Entities.Flight;
import alms.domain.Enums.FlightStatus;
import alms.infrastructure.Database;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;

public class FlightRepository {
    private final Database db;
    FlightRepository(Database db) { this.db = db; }

    public Flight insert(Flight f) { return db.s().flights.insert(f); }
    public Flight byId(long id) { return db.s().flights.get(id); }
    public List<Flight> all() {
        List<Flight> l = db.s().flights.all();
        l.sort(Comparator.comparing((Flight f) -> f.departureAt).thenComparing(f -> f.flightNo));
        return l;
    }
    public Flight byNumberOnDate(String flightNo, LocalDate date) {
        return db.s().flights.first(f -> f.flightNo.equals(flightNo) && f.departureAt.toLocalDate().equals(date)
                && f.status != FlightStatus.CANCELLED);
    }
    /** Flights of an aircraft that still operate (cancelled flights free the aircraft). */
    public List<Flight> operatingFlightsOfAircraft(long aircraftId) {
        return db.s().flights.where(f -> f.aircraftId != null && f.aircraftId == aircraftId && f.status != FlightStatus.CANCELLED);
    }

    public CrewAssignment insertAssignment(CrewAssignment a) { return db.s().crewAssignments.insert(a); }
    public CrewAssignment assignment(long id) { return db.s().crewAssignments.get(id); }
    public void removeAssignment(long id) { db.s().crewAssignments.remove(id); }
    public List<CrewAssignment> assignmentsForFlight(long flightId) {
        return db.s().crewAssignments.where(a -> a.flightId == flightId);
    }
    public List<CrewAssignment> assignmentsForCrew(long crewId) {
        return db.s().crewAssignments.where(a -> a.crewId == crewId);
    }
    public List<CrewAssignment> allAssignments() { return db.s().crewAssignments.all(); }
}
