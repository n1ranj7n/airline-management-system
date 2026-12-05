package alms.service;

import alms.domain.*;
import alms.domain.Entities.*;
import alms.domain.Enums.*;
import alms.repository.Repos;
import alms.service.Views.CrewCandidate;
import alms.service.Views.CrewRow;
import alms.service.Views.MaintenanceResult;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

/** M3 Fleet and Crew plus aircraft allocation (R2.3, R3.1 to R3.4). Allocation is all or nothing. */
public class ResourceService extends ServiceBase {

    public ResourceService(Repos repos, Clock clock) { super(repos, clock); }

    // ------------------------------------------------------------------ reads
    public List<Aircraft> aircraft() { return r.fleet.allAircraft(); }
    public List<CrewMember> crew() { return r.fleet.allCrew(); }
    public List<MaintenanceBlock> blocks(long aircraftId) { return r.fleet.blocks(aircraftId); }

    public List<CrewRow> crewForFlight(long flightId) {
        List<CrewRow> rows = new ArrayList<>();
        for (CrewAssignment a : r.flights.assignmentsForFlight(flightId)) rows.add(new CrewRow(a, r.fleet.crew(a.crewId)));
        rows.sort(Comparator.comparing((CrewRow x) -> x.assignment().assignedRole).thenComparing(x -> x.member().employeeNo));
        return rows;
    }

    // ------------------------------------------------------------------ R3.1 aircraft
    public Aircraft registerAircraft(User caller, String tail, String model, String typeCode, int seats,
                                     AircraftStatus status, String notes) {
        User actor = authorize(caller, Role.ADMIN);
        String t = Rules.upper(tail);
        if (!Rules.TAIL.matcher(t).matches()) throw new ValidationException("Tail number must look like VT-AL101.");
        if (model == null || model.isBlank()) throw new ValidationException("Aircraft model is required.");
        String type = Rules.upper(typeCode);
        if (type.isEmpty()) throw new ValidationException("Type code is required, for example A320.");
        if (seats <= 0 || seats > 600) throw new ValidationException("Seat capacity must be a positive number up to 600.");
        return db.tx(() -> {
            if (r.fleet.aircraftByTail(t) != null) throw new ValidationException("Tail number " + t + " is already registered.");
            Aircraft a = new Aircraft();
            a.tailNumber = t;
            a.model = model.trim();
            a.typeCode = type;
            a.seatCapacity = seats;
            a.status = status == null ? AircraftStatus.ACTIVE : status;
            a.notes = notes == null ? "" : notes.trim();
            r.fleet.insertAircraft(a);
            audit(actor, "AIRCRAFT_REGISTER", t, "OK", model);
            return a;
        });
    }

    public void setAircraftStatus(User caller, long aircraftId, AircraftStatus status) {
        User actor = authorize(caller, Role.ADMIN, Role.OPS_MANAGER);
        db.tx(() -> {
            Aircraft a = requireAircraft(aircraftId);
            a.status = status;
            audit(actor, "AIRCRAFT_STATUS", a.tailNumber, "OK", status.name());
        });
    }

    // ------------------------------------------------------------------ R3.2 maintenance
    public MaintenanceResult addMaintenance(User caller, long aircraftId, LocalDateTime start, LocalDateTime end, String reason) {
        User actor = authorize(caller, Role.ADMIN, Role.OPS_MANAGER);
        if (start == null || end == null || !end.isAfter(start)) throw new ValidationException("Maintenance end must be later than its start.");
        if (reason == null || reason.isBlank()) throw new ValidationException("Maintenance reason is required.");
        return db.tx(() -> {
            Aircraft a = requireAircraft(aircraftId);
            for (MaintenanceBlock b : r.fleet.blocks(aircraftId)) {
                if (Rules.intersects(start, end, b.startAt, b.endAt)) {
                    throw new DomainException("This interval overlaps an existing maintenance block (" + Fmt.dt(b.startAt) + " to " + Fmt.dt(b.endAt) + ").");
                }
            }
            MaintenanceBlock b = new MaintenanceBlock();
            b.aircraftId = aircraftId;
            b.startAt = start;
            b.endAt = end;
            b.reason = reason.trim();
            r.fleet.insertBlock(b);
            List<Flight> flagged = new ArrayList<>();
            for (Flight f : r.flights.operatingFlightsOfAircraft(aircraftId)) {
                if (f.status != FlightStatus.DEPARTED && Rules.intersects(f.departureAt, f.arrivalAt, start, end)) flagged.add(f);
            }
            audit(actor, "MAINTENANCE_ADD", a.tailNumber, "OK", flagged.size() + " flight(s) flagged for review");
            return new MaintenanceResult(b, flagged);
        });
    }

    // ------------------------------------------------------------------ R3.3 crew
    public CrewMember registerCrew(User caller, String employeeNo, String name, String phone, CrewRole role,
                                   LocalDate medicalValidUntil, List<Qualification> qualifications, boolean active) {
        User actor = authorize(caller, Role.ADMIN);
        String no = Rules.upper(employeeNo);
        if (!Rules.EMPLOYEE_NO.matcher(no).matches()) throw new ValidationException("Employee number must look like CAP-001.");
        if (name == null || name.trim().length() < 2) throw new ValidationException("Crew name is required.");
        if (role == null) throw new ValidationException("Choose a crew role.");
        if (medicalValidUntil == null) throw new ValidationException("Medical validity date is required.");
        if (qualifications == null || qualifications.isEmpty()) throw new ValidationException("At least one qualification is required.");
        return db.tx(() -> {
            if (r.fleet.crewByEmployeeNo(no) != null) throw new ValidationException("Employee number " + no + " already exists.");
            CrewMember c = new CrewMember();
            c.employeeNo = no;
            c.name = name.trim();
            c.phone = phone == null ? "" : phone.trim();
            c.role = role;
            c.active = active;
            c.medicalValidUntil = medicalValidUntil;
            c.qualifications = new ArrayList<>(qualifications);
            r.fleet.insertCrew(c);
            audit(actor, "CREW_REGISTER", no, "OK", role.name());
            return c;
        });
    }

    // ------------------------------------------------------------------ R2.3 allocate aircraft
    /** Assigns an aircraft, or clears the assignment when aircraftId is null. A conflict leaves the prior assignment unchanged. */
    public Flight allocateAircraft(User caller, long flightId, Long aircraftId) {
        User actor = authorize(caller, Role.ADMIN, Role.OPS_MANAGER);
        return db.tx(() -> {
            Flight f = requireFlight(flightId);
            requireEditable(f, "Aircraft can only be changed before boarding.");
            if (aircraftId == null) {
                f.aircraftId = null;
                audit(actor, "AIRCRAFT_ALLOCATE", f.flightNo, "CLEARED", "");
                return f;
            }
            Aircraft ac = r.fleet.aircraft(aircraftId);
            if (ac == null) throw new ValidationException("Select a valid aircraft.");
            if (ac.status != AircraftStatus.ACTIVE) throw new DomainException("Aircraft " + ac.tailNumber + " is not serviceable (" + ac.status + ").");
            for (String seat : r.bookings.activeSeats(f.id).keySet()) {
                if (!Rules.seatExists(ac.seatCapacity, seat)) {
                    throw new DomainException("Aircraft capacity does not cover the sold seats: seat " + seat + " does not exist on " + ac.tailNumber + ".");
                }
            }
            for (MaintenanceBlock b : r.fleet.blocks(ac.id)) {
                if (Rules.intersects(f.departureAt, f.arrivalAt, b.startAt, b.endAt)) {
                    throw new DomainException("Aircraft is unavailable for this flight interval: maintenance from " + Fmt.dt(b.startAt) + " to " + Fmt.dt(b.endAt) + ".");
                }
            }
            for (Flight g : r.flights.operatingFlightsOfAircraft(ac.id)) {
                if (g.id != f.id && Rules.conflictsWithBuffer(f.departureAt, f.arrivalAt, g.departureAt, g.arrivalAt, Config.TURNAROUND_BUFFER)) {
                    throw new DomainException("Aircraft is unavailable for this flight interval: it is assigned to " + g.flightNo + " ("
                            + Fmt.dt(g.departureAt) + " to " + Fmt.dt(g.arrivalAt) + ") and needs a " + Config.TURNAROUND_BUFFER.toMinutes() + " minute turnaround.");
                }
            }
            for (CrewAssignment a : r.flights.assignmentsForFlight(f.id)) {
                CrewMember c = r.fleet.crew(a.crewId);
                String why = ineligibility(c, f, ac);
                if (why != null) throw new DomainException("Assigned crew member " + c.employeeNo + " would not be eligible on " + ac.tailNumber + ": " + why + ".");
            }
            f.aircraftId = ac.id;
            f.capacity = ac.seatCapacity;
            audit(actor, "AIRCRAFT_ALLOCATE", f.flightNo, "OK", ac.tailNumber);
            return f;
        });
    }

    // ------------------------------------------------------------------ R3.4 crew roster
    /** Adds the selected crew to the flight. If any one is ineligible nothing is saved (UC04). */
    public List<CrewRow> assignCrew(User caller, long flightId, List<Long> crewIds) {
        User actor = authorize(caller, Role.ADMIN, Role.OPS_MANAGER);
        if (crewIds == null || crewIds.isEmpty()) throw new ValidationException("Select at least one crew member.");
        return db.tx(() -> {
            Flight f = requireFlight(flightId);
            requireEditable(f, "The roster can only be changed before boarding.");
            Aircraft ac = f.aircraftId == null ? null : r.fleet.aircraft(f.aircraftId);
            Map<CrewRole, Integer> counts = new EnumMap<>(CrewRole.class);
            Set<Long> already = new HashSet<>();
            for (CrewAssignment a : r.flights.assignmentsForFlight(f.id)) {
                counts.merge(a.assignedRole, 1, Integer::sum);
                already.add(a.crewId);
            }
            for (Long id : crewIds) {
                CrewMember c = r.fleet.crew(id);
                if (c == null) throw new ValidationException("Select a valid crew member.");
                if (!already.add(c.id)) throw new DomainException(c.employeeNo + " is already assigned to this flight.");
                String why = ineligibility(c, f, ac);
                if (why != null) throw new DomainException("Crew member " + c.employeeNo + " is not eligible for this duty interval: " + why + ".");
                int n = counts.merge(c.role, 1, Integer::sum);
                if (n > Config.REQUIRED_CREW.get(c.role)) {
                    throw new DomainException("The roster already has the required number of " + c.role.label.toLowerCase() + " (" + Config.REQUIRED_CREW.get(c.role) + ").");
                }
                CrewAssignment a = new CrewAssignment();
                a.flightId = f.id;
                a.crewId = c.id;
                a.assignedRole = c.role;
                a.dutyStart = dutyStart(f);
                a.dutyEnd = dutyEnd(f);
                r.flights.insertAssignment(a);
            }
            audit(actor, "CREW_ASSIGN", f.flightNo, "OK", crewIds.size() + " crew member(s)");
            return crewForFlight(f.id);
        });
    }

    public void removeCrew(User caller, long assignmentId) {
        User actor = authorize(caller, Role.ADMIN, Role.OPS_MANAGER);
        db.tx(() -> {
            CrewAssignment a = r.flights.assignment(assignmentId);
            if (a == null) throw new DomainException("Assignment not found.");
            Flight f = requireFlight(a.flightId);
            requireEditable(f, "The roster can only be changed before boarding.");
            r.flights.removeAssignment(assignmentId);
            audit(actor, "CREW_REMOVE", f.flightNo, "OK", r.fleet.crew(a.crewId).employeeNo);
        });
    }

    /** Candidates for a flight with the reason when a crew member is not eligible. */
    public List<CrewCandidate> candidates(User caller, long flightId) {
        authorize(caller, Role.ADMIN, Role.OPS_MANAGER);
        Flight f = requireFlight(flightId);
        Aircraft ac = f.aircraftId == null ? null : r.fleet.aircraft(f.aircraftId);
        Set<Long> assigned = new HashSet<>();
        for (CrewAssignment a : r.flights.assignmentsForFlight(flightId)) assigned.add(a.crewId);
        List<CrewCandidate> out = new ArrayList<>();
        for (CrewMember c : r.fleet.allCrew()) {
            if (assigned.contains(c.id)) continue;
            String why = ineligibility(c, f, ac);
            out.add(new CrewCandidate(c, why == null, why == null ? "Eligible" : why));
        }
        return out;
    }

    /**
     * Returns null when the crew member may fly this flight, otherwise the reason.
     * Checks: active employment, medical validity, role qualification, aircraft type rating and overlapping duty.
     */
    String ineligibility(CrewMember c, Flight f, Aircraft ac) {
        if (!c.active) return "employee is inactive";
        LocalDate arrival = f.arrivalAt.toLocalDate();
        if (c.medicalValidUntil == null || c.medicalValidUntil.isBefore(arrival)) return "medical certificate expires before the duty ends";
        String need = c.role.pilot ? (ac == null ? null : ac.typeCode) : Config.CABIN_QUALIFICATION;
        boolean matchedCode = false, valid = false;
        for (Qualification q : c.qualifications) {
            boolean codeOk = need == null ? !Config.CABIN_QUALIFICATION.equals(q.code) : q.code.equals(need);
            if (codeOk) {
                matchedCode = true;
                if (!q.validUntil.isBefore(arrival)) valid = true;
            }
        }
        if (!matchedCode) return "not qualified for " + (need == null ? "pilot duty" : need);
        if (!valid) return "qualification expired before the duty ends";
        for (CrewAssignment a : r.flights.assignmentsForCrew(c.id)) {
            Flight g = r.flights.byId(a.flightId);
            if (g.id == f.id || g.status == FlightStatus.CANCELLED) continue;
            if (Rules.conflictsWithBuffer(dutyStart(f), dutyEnd(f), a.dutyStart, a.dutyEnd, Config.CREW_REST_BUFFER)) {
                return "overlapping duty on " + g.flightNo;
            }
        }
        return null;
    }

    private LocalDateTime dutyStart(Flight f) { return f.departureAt.minus(Config.CREW_REPORT_BEFORE_DEPARTURE); }
    private LocalDateTime dutyEnd(Flight f) { return f.arrivalAt.plus(Config.CREW_RELEASE_AFTER_ARRIVAL); }

    private Aircraft requireAircraft(long id) {
        Aircraft a = r.fleet.aircraft(id);
        if (a == null) throw new DomainException("Aircraft not found.");
        return a;
    }

    private Flight requireFlight(long id) {
        Flight f = r.flights.byId(id);
        if (f == null) throw new DomainException("Flight not found.");
        return f;
    }

    private void requireEditable(Flight f, String message) {
        if (f.status != FlightStatus.DRAFT && f.status != FlightStatus.SCHEDULED && f.status != FlightStatus.DELAYED) {
            throw new DomainException(message + " Current status: " + f.status + ".");
        }
    }
}
