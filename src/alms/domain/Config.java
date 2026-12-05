package alms.domain;

import alms.domain.Enums.CrewRole;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.EnumMap;
import java.util.Map;

/**
 * Business constants (SRS section 4.6). The values are illustrative prototype policies,
 * not airline regulation. They are kept in one place so a policy change is a one line edit.
 */
public final class Config {
    private Config() {}

    public static final String CURRENCY = "INR";

    // Aircraft and crew
    public static final Duration TURNAROUND_BUFFER = Duration.ofMinutes(45);
    public static final Duration CREW_REPORT_BEFORE_DEPARTURE = Duration.ofMinutes(60);
    public static final Duration CREW_RELEASE_AFTER_ARRIVAL = Duration.ofMinutes(30);
    public static final Duration CREW_REST_BUFFER = Duration.ofMinutes(30);
    public static final String CABIN_QUALIFICATION = "CABIN-SAFETY";

    public static final Map<CrewRole, Integer> REQUIRED_CREW = new EnumMap<>(CrewRole.class);
    static {
        REQUIRED_CREW.put(CrewRole.CAPTAIN, 1);
        REQUIRED_CREW.put(CrewRole.FIRST_OFFICER, 1);
        REQUIRED_CREW.put(CrewRole.CABIN_CREW, 2);
    }
    public static int requiredCrewTotal() { return REQUIRED_CREW.values().stream().mapToInt(Integer::intValue).sum(); }

    // Flights
    public static final int DEFAULT_CAPACITY = 180;
    public static final int SEATS_PER_ROW = 6;
    public static final double MIN_DURATION_RATIO = 0.5;   // arrival minus departure vs planned route duration
    public static final double MAX_DURATION_RATIO = 2.0;

    // Reservation
    public static final Duration HOLD_DURATION = Duration.ofMinutes(10);
    public static final String PNR_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    public static final int PNR_LENGTH = 6;

    // Fare
    public static final BigDecimal GST_RATE = new BigDecimal("0.05");
    public static final BigDecimal AIRPORT_FEE = new BigDecimal("300.00");

    // Check-in and baggage
    public static final Duration CHECKIN_OPENS_BEFORE = Duration.ofHours(24);
    public static final Duration CHECKIN_CLOSES_BEFORE = Duration.ofMinutes(60);
    public static final Duration BOARDING_BEFORE_DEPARTURE = Duration.ofMinutes(40);
    public static final int MAX_BAGS = 2;
    public static final BigDecimal MAX_BAG_KG = new BigDecimal("30");
    public static final BigDecimal FREE_BAG_KG = new BigDecimal("20");
    public static final BigDecimal EXCESS_RATE_PER_KG = new BigDecimal("400");

    // Refund tiers: hours before departure -> percent of base fare refunded
    public static final long[] REFUND_TIER_HOURS = {48, 24, 2};
    public static final int[] REFUND_TIER_PERCENT = {90, 70, 40};
    public static final boolean REFUND_TAXES_IN_FULL = true;

    // Security
    public static final int MAX_FAILED_LOGINS = 5;
    public static final int PBKDF2_ITERATIONS = 120_000;
    public static final String SIMULATOR_DISCLAIMER = "Simulated payment: no real funds were moved.";
}
