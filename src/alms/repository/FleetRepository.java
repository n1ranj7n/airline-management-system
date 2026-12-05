package alms.repository;

import alms.domain.Entities.Aircraft;
import alms.domain.Entities.CrewMember;
import alms.domain.Entities.MaintenanceBlock;
import alms.infrastructure.Database;

import java.util.Comparator;
import java.util.List;

public class FleetRepository {
    private final Database db;
    FleetRepository(Database db) { this.db = db; }

    public Aircraft insertAircraft(Aircraft a) { return db.s().aircraft.insert(a); }
    public Aircraft aircraft(long id) { return db.s().aircraft.get(id); }
    public Aircraft aircraftByTail(String tail) { return db.s().aircraft.first(a -> a.tailNumber.equals(tail)); }
    public List<Aircraft> allAircraft() {
        List<Aircraft> l = db.s().aircraft.all();
        l.sort(Comparator.comparing(a -> a.tailNumber));
        return l;
    }

    public MaintenanceBlock insertBlock(MaintenanceBlock b) { return db.s().maintenance.insert(b); }
    public List<MaintenanceBlock> blocks(long aircraftId) {
        List<MaintenanceBlock> l = db.s().maintenance.where(b -> b.aircraftId == aircraftId);
        l.sort(Comparator.comparing(b -> b.startAt));
        return l;
    }
    public List<MaintenanceBlock> allBlocks() { return db.s().maintenance.all(); }

    public CrewMember insertCrew(CrewMember c) { return db.s().crew.insert(c); }
    public CrewMember crew(long id) { return db.s().crew.get(id); }
    public CrewMember crewByEmployeeNo(String no) { return db.s().crew.first(c -> c.employeeNo.equals(no)); }
    public List<CrewMember> allCrew() {
        List<CrewMember> l = db.s().crew.all();
        l.sort(Comparator.comparing(c -> c.employeeNo));
        return l;
    }
}
