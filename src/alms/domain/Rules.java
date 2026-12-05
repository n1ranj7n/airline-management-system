package alms.domain;

import alms.domain.Entities.FareLine;
import alms.domain.Enums.*;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Pure business calculations and transition tables. No database, no GUI, no clock access,
 * so every rule here can be tested with plain inputs (NF6, NF8).
 */
public final class Rules {
    private Rules() {}

    // ------------------------------------------------------------------ validation patterns
    public static final Pattern USERNAME = Pattern.compile("^[a-z0-9._]{3,20}$");
    public static final Pattern EMAIL = Pattern.compile("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");
    public static final Pattern PHONE = Pattern.compile("^(\\+91[- ]?)?[6-9]\\d{9}$");
    public static final Pattern PNR = Pattern.compile("^[A-HJ-NP-Z2-9]{6}$");
    public static final Pattern TICKET_NO = Pattern.compile("^098-\\d{10}$");
    public static final Pattern FLIGHT_NO = Pattern.compile("^[A-Z]{2} \\d{1,4}$");
    public static final Pattern TAIL = Pattern.compile("^[A-Z]{2}-[A-Z0-9]{3,5}$");
    public static final Pattern EMPLOYEE_NO = Pattern.compile("^[A-Z]{2,3}-\\d{3}$");
    public static final Pattern IATA = Pattern.compile("^[A-Z]{3}$");
    public static final Pattern GATE = Pattern.compile("^[A-Z]?\\d{1,2}[A-Z]?$");
    public static final Pattern BAG_TAG = Pattern.compile("^BAG\\d{7}$");

    public static String normalizeUsername(String s) { return s == null ? "" : s.trim().toLowerCase(); }
    public static String normalizeEmail(String s) { return s == null ? "" : s.trim().toLowerCase(); }
    public static String upper(String s) { return s == null ? "" : s.trim().toUpperCase(); }

    /** Flight numbers are stored as two letters, a space and digits, for example AL 204. */
    public static String normalizeFlightNo(String s) {
        String t = upper(s).replaceAll("\\s+", "");
        if (t.length() >= 3) t = t.substring(0, 2) + " " + t.substring(2);
        return t;
    }

    /** Password strength: at least 8 characters with an upper case letter, a lower case letter and a digit. */
    public static boolean strongPassword(String p) {
        if (p == null || p.length() < 8) return false;
        boolean up = false, lo = false, di = false;
        for (char c : p.toCharArray()) {
            if (Character.isUpperCase(c)) up = true;
            else if (Character.isLowerCase(c)) lo = true;
            else if (Character.isDigit(c)) di = true;
        }
        return up && lo && di;
    }

    // ------------------------------------------------------------------ intervals
    /** True when [aStart,aEnd) and [bStart,bEnd) share time. Touching intervals do not intersect. */
    public static boolean intersects(LocalDateTime aStart, LocalDateTime aEnd, LocalDateTime bStart, LocalDateTime bEnd) {
        return aStart.isBefore(bEnd) && bStart.isBefore(aEnd);
    }

    /**
     * Aircraft or crew conflict with a buffer around the existing interval. A gap exactly equal to the
     * buffer is allowed (inclusive rule, test UT-AIRCRAFT-01).
     */
    public static boolean conflictsWithBuffer(LocalDateTime newStart, LocalDateTime newEnd,
                                              LocalDateTime otherStart, LocalDateTime otherEnd, Duration buffer) {
        return newStart.isBefore(otherEnd.plus(buffer)) && otherStart.isBefore(newEnd.plus(buffer));
    }

    // ------------------------------------------------------------------ seats
    public static int rows(int capacity) { return (capacity + Config.SEATS_PER_ROW - 1) / Config.SEATS_PER_ROW; }

    /** Seat identifiers follow rows of six (A to F), for example 12C. The last row may be partial. */
    public static List<String> seatLayout(int capacity) {
        List<String> seats = new ArrayList<>(capacity);
        for (int i = 0; i < capacity; i++) {
            seats.add((i / Config.SEATS_PER_ROW + 1) + String.valueOf((char) ('A' + i % Config.SEATS_PER_ROW)));
        }
        return seats;
    }

    public static boolean seatExists(int capacity, String seat) {
        if (seat == null || !seat.matches("^\\d{1,3}[A-F]$")) return false;
        int row = Integer.parseInt(seat.substring(0, seat.length() - 1));
        int col = seat.charAt(seat.length() - 1) - 'A';
        int idx = (row - 1) * Config.SEATS_PER_ROW + col;
        return row >= 1 && idx >= 0 && idx < capacity;
    }

    // ------------------------------------------------------------------ fares and refunds
    public static BigDecimal money(BigDecimal v) { return v.setScale(2, RoundingMode.HALF_UP); }

    /** Fare breakdown (R6.1): base fare, GST and airport fee. The total equals the sum of the lines. */
    public static List<FareLine> fareLines(BigDecimal baseFare) {
        BigDecimal base = money(baseFare);
        BigDecimal gst = money(base.multiply(Config.GST_RATE));
        List<FareLine> lines = new ArrayList<>();
        lines.add(new FareLine("Base fare", base));
        lines.add(new FareLine("GST (5%)", gst));
        lines.add(new FareLine("Airport user fee", money(Config.AIRPORT_FEE)));
        return lines;
    }

    public static BigDecimal total(List<FareLine> lines) {
        BigDecimal t = BigDecimal.ZERO;
        for (FareLine l : lines) t = t.add(l.amount);
        return money(t);
    }

    public static int refundPercent(Duration untilDeparture) {
        long minutes = untilDeparture.toMinutes();
        for (int i = 0; i < Config.REFUND_TIER_HOURS.length; i++) {
            if (minutes >= Config.REFUND_TIER_HOURS[i] * 60) return Config.REFUND_TIER_PERCENT[i];
        }
        return 0;
    }

    public record RefundQuote(BigDecimal refundable, BigDecimal retained, int percent, String explanation) {}

    /**
     * Refund quote (R6.4). The same inputs always give the same quote and the refund never exceeds the paid amount.
     * Airline initiated cancellations always refund in full.
     */
    public static RefundQuote quoteRefund(BigDecimal baseFare, BigDecimal paid, Duration untilDeparture, boolean airlineInitiated) {
        paid = money(paid);
        if (airlineInitiated) {
            return new RefundQuote(paid, money(BigDecimal.ZERO), 100, "Airline cancelled the flight: full refund.");
        }
        int pct = refundPercent(untilDeparture);
        BigDecimal fareRefund = money(money(baseFare).multiply(BigDecimal.valueOf(pct)).divide(BigDecimal.valueOf(100)));
        BigDecimal taxes = paid.subtract(money(baseFare)).max(BigDecimal.ZERO);
        BigDecimal refundable = fareRefund.add(Config.REFUND_TAXES_IN_FULL ? taxes : BigDecimal.ZERO).min(paid);
        BigDecimal retained = paid.subtract(refundable);
        String why = pct + "% of the base fare is refundable at this lead time"
                + (Config.REFUND_TAXES_IN_FULL ? ", and taxes and fees are returned in full." : ".");
        return new RefundQuote(money(refundable), money(retained), pct, why);
    }

    // ------------------------------------------------------------------ check-in and baggage
    public static CheckInWindow checkInWindow(LocalDateTime now, LocalDateTime departure) {
        if (now.isBefore(departure.minus(Config.CHECKIN_OPENS_BEFORE))) return CheckInWindow.NOT_YET_OPEN;
        if (now.isAfter(departure.minus(Config.CHECKIN_CLOSES_BEFORE))) return CheckInWindow.CLOSED;
        return CheckInWindow.OPEN;
    }

    /** Excess baggage charge added by a new bag, given the weight already checked in by the same passenger. */
    public static BigDecimal excessCharge(BigDecimal alreadyChecked, BigDecimal newBag) {
        BigDecimal before = alreadyChecked.subtract(Config.FREE_BAG_KG).max(BigDecimal.ZERO);
        BigDecimal after = alreadyChecked.add(newBag).subtract(Config.FREE_BAG_KG).max(BigDecimal.ZERO);
        return money(after.subtract(before).multiply(Config.EXCESS_RATE_PER_KG));
    }

    // ------------------------------------------------------------------ state transition tables (Appendix D)
    private static final Map<FlightStatus, Set<FlightStatus>> FLIGHT = new EnumMap<>(FlightStatus.class);
    private static final Map<ReservationStatus, Set<ReservationStatus>> RESERVATION = new EnumMap<>(ReservationStatus.class);
    private static final Map<BagStatus, Set<BagStatus>> BAG = new EnumMap<>(BagStatus.class);
    static {
        for (FlightStatus s : FlightStatus.values()) FLIGHT.put(s, EnumSet.noneOf(FlightStatus.class));
        FLIGHT.get(FlightStatus.DRAFT).add(FlightStatus.SCHEDULED);
        FLIGHT.get(FlightStatus.SCHEDULED).addAll(EnumSet.of(FlightStatus.DELAYED, FlightStatus.BOARDING, FlightStatus.CANCELLED));
        FLIGHT.get(FlightStatus.DELAYED).addAll(EnumSet.of(FlightStatus.BOARDING, FlightStatus.CANCELLED));
        FLIGHT.get(FlightStatus.BOARDING).add(FlightStatus.DEPARTED);

        for (ReservationStatus s : ReservationStatus.values()) RESERVATION.put(s, EnumSet.noneOf(ReservationStatus.class));
        RESERVATION.get(ReservationStatus.HOLD).addAll(EnumSet.of(ReservationStatus.PENDING_PAYMENT, ReservationStatus.EXPIRED, ReservationStatus.CANCELLED));
        RESERVATION.get(ReservationStatus.PENDING_PAYMENT).addAll(EnumSet.of(ReservationStatus.CONFIRMED, ReservationStatus.CANCELLED));
        RESERVATION.get(ReservationStatus.CONFIRMED).addAll(EnumSet.of(ReservationStatus.CHECKED_IN, ReservationStatus.CANCELLED));
        // CHECKED_IN to CANCELLED is reachable only through the airline cancellation workflow (service rule)
        RESERVATION.get(ReservationStatus.CHECKED_IN).addAll(EnumSet.of(ReservationStatus.FLOWN, ReservationStatus.CANCELLED));

        for (BagStatus s : BagStatus.values()) BAG.put(s, EnumSet.noneOf(BagStatus.class));
        BAG.get(BagStatus.ACCEPTED).addAll(EnumSet.of(BagStatus.SCREENED, BagStatus.MISHANDLED));
        BAG.get(BagStatus.SCREENED).addAll(EnumSet.of(BagStatus.LOADED, BagStatus.MISHANDLED));
        BAG.get(BagStatus.LOADED).addAll(EnumSet.of(BagStatus.UNLOADED, BagStatus.MISHANDLED));
        BAG.get(BagStatus.UNLOADED).addAll(EnumSet.of(BagStatus.CLAIMED, BagStatus.MISHANDLED));
        BAG.get(BagStatus.MISHANDLED).add(BagStatus.CLAIMED); // recovery event: bag found and handed over
    }

    public static Set<FlightStatus> nextFlight(FlightStatus s) { return FLIGHT.get(s); }
    public static Set<BagStatus> nextBag(BagStatus s) { return BAG.get(s); }

    public static void requireFlightTransition(FlightStatus from, FlightStatus to) {
        if (!FLIGHT.get(from).contains(to)) {
            throw new DomainException("Illegal flight status change: current " + from + ", requested " + to + ".");
        }
    }

    public static void requireReservationTransition(ReservationStatus from, ReservationStatus to) {
        if (!RESERVATION.get(from).contains(to)) {
            throw new DomainException("Illegal reservation status change: current " + from + ", requested " + to + ".");
        }
    }

    public static void requireBagTransition(BagStatus from, BagStatus to) {
        if (!BAG.get(from).contains(to)) {
            throw new DomainException("Illegal baggage status change: current " + from + ", requested " + to + ".");
        }
    }

    public static boolean saleable(FlightStatus s) { return s == FlightStatus.SCHEDULED || s == FlightStatus.DELAYED; }

    /** Convenience for tests and services that need the current instant at second precision. */
    public static LocalDateTime now(Clock clock) { return LocalDateTime.now(clock).withNano(0); }
}
