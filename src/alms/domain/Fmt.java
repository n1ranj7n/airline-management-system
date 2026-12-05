package alms.domain;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

/** Display and parsing formats shared by the GUI and document builders. */
public final class Fmt {
    private Fmt() {}

    public static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd MMM yyyy HH:mm");
    public static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd MMM yyyy");
    public static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    public static final DateTimeFormatter INPUT_DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    public static final DateTimeFormatter INPUT_D = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    public static String dt(LocalDateTime t) { return t == null ? "" : DATE_TIME.format(t); }
    public static String d(LocalDate t) { return t == null ? "" : DATE.format(t); }
    public static String time(LocalDateTime t) { return t == null ? "" : TIME.format(t); }

    public static String money(BigDecimal v) {
        if (v == null) return "";
        return "₹" + new DecimalFormat("#,##0.00").format(v);
    }

    /** Plain ASCII money for PDF exports, whose standard fonts have no rupee glyph. */
    public static String moneyPlain(BigDecimal v) {
        return v == null ? "" : "INR " + new DecimalFormat("#,##0.00").format(v);
    }

    public static String duration(Duration d) {
        long m = d.toMinutes();
        return (m / 60) + "h " + String.format("%02d", m % 60) + "m";
    }

    public static LocalDateTime parseDateTime(String text, String field) {
        try {
            return LocalDateTime.parse(text.trim(), INPUT_DT);
        } catch (DateTimeParseException | NullPointerException e) {
            throw new ValidationException(field + " must use the format yyyy-MM-dd HH:mm, for example 2026-11-10 09:30.");
        }
    }

    public static LocalDate parseDate(String text, String field) {
        try {
            return LocalDate.parse(text.trim(), INPUT_D);
        } catch (DateTimeParseException | NullPointerException e) {
            throw new ValidationException(field + " must use the format yyyy-MM-dd, for example 2026-11-10.");
        }
    }
}
