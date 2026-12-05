package alms.domain;

/** Central enumerations for the ALMS domain (NF7: constants and enumerations are centralized). */
public final class Enums {
    private Enums() {}

    public enum Role {
        ADMIN("Administrator"), OPS_MANAGER("Operations manager"), RESERVATION_AGENT("Reservation agent"),
        GROUND_STAFF("Ground staff"), FINANCE("Finance officer"), PASSENGER("Passenger");
        public final String label;
        Role(String label) { this.label = label; }
        @Override public String toString() { return label; }
    }

    public enum FlightStatus { DRAFT, SCHEDULED, DELAYED, BOARDING, DEPARTED, CANCELLED }

    public enum ReservationStatus {
        HOLD, PENDING_PAYMENT, CONFIRMED, CHECKED_IN, FLOWN, CANCELLED, EXPIRED;
        /** Statuses that occupy a physical seat on the flight. */
        public boolean occupiesSeat() {
            return this == HOLD || this == PENDING_PAYMENT || this == CONFIRMED || this == CHECKED_IN || this == FLOWN;
        }
    }

    public enum TicketStatus { ISSUED, CANCELLED, USED }

    public enum PaymentStatus { INITIATED, CAPTURED, FAILED, REFUNDED }

    public enum PaymentMethod {
        CARD("Card"), UPI("UPI"), NETBANKING("Net banking");
        public final String label;
        PaymentMethod(String label) { this.label = label; }
        @Override public String toString() { return label; }
    }

    public enum RefundReason {
        PASSENGER_INITIATED("Passenger initiated"), AIRLINE_CANCELLED("Airline cancelled the flight");
        public final String label;
        RefundReason(String label) { this.label = label; }
        @Override public String toString() { return label; }
    }

    public enum BagStatus { ACCEPTED, SCREENED, LOADED, UNLOADED, CLAIMED, MISHANDLED }

    public enum AircraftStatus { ACTIVE, UNAVAILABLE }

    public enum CrewRole {
        CAPTAIN("Captain", true), FIRST_OFFICER("First officer", true), CABIN_CREW("Cabin crew", false);
        public final String label;
        public final boolean pilot;
        CrewRole(String label, boolean pilot) { this.label = label; this.pilot = pilot; }
        @Override public String toString() { return label; }
    }

    public enum CheckInWindow { NOT_YET_OPEN, OPEN, CLOSED }
}
