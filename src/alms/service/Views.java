package alms.service;

import alms.domain.Entities.*;
import alms.domain.Enums.CheckInWindow;
import alms.domain.Rules.RefundQuote;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** Read models returned by services. The GUI renders these and never touches repositories. */
public final class Views {
    private Views() {}

    public record FlightRow(Flight flight, String route, String aircraft, int crewAssigned, int crewRequired,
                            String readiness, boolean ready, int booked) {}

    public record FlightOffer(Flight flight, String route, int seatsLeft, BigDecimal totalFare) {}

    public record SeatMap(Flight flight, List<String> seats, Map<String, Long> taken) {}

    public record Itinerary(Reservation reservation, Flight flight, String route, String passengerName, Ticket ticket,
                            FareQuote quote, Payment payment, String bookedBy) {}

    public record BookingRow(Reservation reservation, String flightNo, String route, LocalDateTime departure,
                             BigDecimal total, String passenger) {}

    public record PurchaseResult(boolean approved, String message, Reservation reservation, Ticket ticket, Payment payment) {}

    public record CancellationResult(RefundQuote quote, Refund refund) {}

    public record BoardingPass(String passenger, String pnr, String ticketNo, String flightNo, String origin, String destination,
                               LocalDateTime departure, LocalDateTime boardingTime, String gate, String terminal,
                               String seat, int sequence) {}

    public record Receipt(String invoiceNo, String pnr, String passenger, String flightNo, String route, LocalDateTime departure,
                          String seat, String ticketNo, List<FareLine> lines, BigDecimal total, String maskedInstrument,
                          String method, String gatewayReference, LocalDateTime paidAt, String disclaimer) {}

    public record GroundView(Itinerary itinerary, String blocker, CheckInWindow window, CheckIn checkIn, List<Bag> bags) {}

    public record CrewCandidate(CrewMember member, boolean eligible, String reason) {}

    public record CrewRow(CrewAssignment assignment, CrewMember member) {}

    public record MaintenanceResult(MaintenanceBlock block, List<Flight> flaggedFlights) {}

    public record LedgerRow(LocalDateTime at, String type, long paymentId, String reference, String pnr, String method, String status, BigDecimal amount) {}

    public record MethodSummary(String method, int count, BigDecimal amount) {}

    public record FinanceOverview(LocalDate from, LocalDate to, BigDecimal gross, BigDecimal refunds, BigDecimal net,
                                  int tickets, int failedAttempts, List<MethodSummary> byMethod, boolean reconciled) {}

    public record AircraftUtil(String tail, String model, int flights, double flightHours, double maintenanceHours,
                               double utilisationPercent, double longestIdleHours) {}

    public record CrewUtil(String employeeNo, String name, String role, int duties, double dutyHours) {}

    public record Utilization(LocalDateTime from, LocalDateTime to, List<AircraftUtil> aircraft, List<CrewUtil> crew, List<String> issues) {}
}
