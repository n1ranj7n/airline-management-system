package alms.domain;

import alms.domain.Enums.*;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Domain entities (SRS 4.7 data requirements, report 9.3 class diagram).
 * Entities are plain data holders. Every rule that changes them lives in the service layer.
 */
public final class Entities {
    private Entities() {}

    public abstract static class Entity implements Serializable {
        private static final long serialVersionUID = 1L;
        public long id;
    }

    public static class User extends Entity {
        private static final long serialVersionUID = 1L;
        public String username, passwordHash, salt, fullName, email, phone;
        public Role role;
        public boolean active = true;
        public boolean locked;
        public int failedAttempts;
        public LocalDateTime createdAt;
        @Override public String toString() { return fullName + " (" + username + ")"; }
    }

    public static class Airport extends Entity {
        private static final long serialVersionUID = 1L;
        public String iata, name, city, country;
        public boolean active = true;
        @Override public String toString() { return iata + " - " + city; }
    }

    public static class Route extends Entity {
        private static final long serialVersionUID = 1L;
        public long originId, destinationId;
        public int durationMin;
        public boolean active = true;
    }

    public static class Aircraft extends Entity {
        private static final long serialVersionUID = 1L;
        public String tailNumber, model, typeCode, notes;
        public int seatCapacity;
        public AircraftStatus status = AircraftStatus.ACTIVE;
        @Override public String toString() { return tailNumber + " (" + model + ", " + seatCapacity + " seats)"; }
    }

    public static class MaintenanceBlock extends Entity {
        private static final long serialVersionUID = 1L;
        public long aircraftId;
        public LocalDateTime startAt, endAt;
        public String reason;
    }

    public static class Qualification implements Serializable {
        private static final long serialVersionUID = 1L;
        public String code;
        public LocalDate validUntil;
        public Qualification(String code, LocalDate validUntil) { this.code = code; this.validUntil = validUntil; }
    }

    public static class CrewMember extends Entity {
        private static final long serialVersionUID = 1L;
        public String employeeNo, name, phone;
        public CrewRole role;
        public boolean active = true;
        public LocalDate medicalValidUntil;
        public List<Qualification> qualifications = new ArrayList<>();
        @Override public String toString() { return employeeNo + " " + name + " (" + role.label + ")"; }
    }

    public static class Flight extends Entity {
        private static final long serialVersionUID = 1L;
        public String flightNo, gate, statusChangedBy;
        public long routeId;
        public Long aircraftId;
        public LocalDateTime departureAt, arrivalAt, statusChangedAt;
        public FlightStatus status = FlightStatus.SCHEDULED;
        public BigDecimal baseFare;
        public int capacity;
        public int lastBoardingSequence;
    }

    public static class CrewAssignment extends Entity {
        private static final long serialVersionUID = 1L;
        public long flightId, crewId;
        public CrewRole assignedRole;
        public LocalDateTime dutyStart, dutyEnd;
    }

    public static class FareLine implements Serializable {
        private static final long serialVersionUID = 1L;
        public final String label;
        public final BigDecimal amount;
        public FareLine(String label, BigDecimal amount) { this.label = label; this.amount = amount; }
    }

    /** Immutable snapshot of the fare shown to the customer (R6.1). */
    public static class FareQuote extends Entity {
        private static final long serialVersionUID = 1L;
        public long flightId;
        public BigDecimal baseFare, taxesAndFees, total;
        public String currency = Config.CURRENCY;
        public List<FareLine> lines = new ArrayList<>();
        public LocalDateTime quotedAt;
    }

    public static class Reservation extends Entity {
        private static final long serialVersionUID = 1L;
        public String pnr, seatNo, cancelReason;
        public long passengerId, flightId, fareQuoteId, bookedById;
        public ReservationStatus status = ReservationStatus.HOLD;
        public LocalDateTime createdAt, holdExpiresAt, cancelledAt;
    }

    public static class Ticket extends Entity {
        private static final long serialVersionUID = 1L;
        public long reservationId;
        public String ticketNo;
        public LocalDateTime issuedAt;
        public TicketStatus status = TicketStatus.ISSUED;
    }

    public static class Payment extends Entity {
        private static final long serialVersionUID = 1L;
        public long reservationId;
        public String invoiceNo, method, maskedInstrument, gatewayReference;
        public BigDecimal amount;
        public PaymentStatus status = PaymentStatus.INITIATED;
        public LocalDateTime createdAt, paidAt;
    }

    public static class Refund extends Entity {
        private static final long serialVersionUID = 1L;
        public long paymentId, actorId;
        public BigDecimal amount, retained;
        public String reason, operationKey, status = "COMPLETED";
        public LocalDateTime createdAt;
    }

    public static class CheckIn extends Entity {
        private static final long serialVersionUID = 1L;
        public long reservationId, agentId;
        public LocalDateTime checkedInAt;
        public int boardingSequence;
    }

    public static class Bag extends Entity {
        private static final long serialVersionUID = 1L;
        public long checkinId, reservationId;
        public String tagNo;
        public BigDecimal weightKg, excessCharge = BigDecimal.ZERO;
        public BagStatus status = BagStatus.ACCEPTED;
    }

    public static class BagEvent extends Entity {
        private static final long serialVersionUID = 1L;
        public long bagId, actorId;
        public BagStatus state;
        public LocalDateTime eventTime;
        public String note;
    }

    public static class AuditEvent extends Entity {
        private static final long serialVersionUID = 1L;
        public long actorId;
        public String actorName, eventType, target, outcome, detail;
        public LocalDateTime at;
    }

    public static class Notification extends Entity {
        private static final long serialVersionUID = 1L;
        public long userId;
        public String message;
        public LocalDateTime createdAt;
    }
}
