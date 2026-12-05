package alms.service;

import alms.domain.Entities.FareLine;
import alms.domain.Fmt;
import alms.service.Views.BoardingPass;
import alms.service.Views.Receipt;

import java.util.ArrayList;
import java.util.List;

/** Builds the plain text lines for PDF exports of receipts and boarding passes (R5.3, R6.3). */
public final class Documents {
    private Documents() {}

    public static List<String> receiptLines(Receipt r) {
        List<String> l = new ArrayList<>();
        l.add("Invoice no   : " + r.invoiceNo());
        l.add("Paid on      : " + Fmt.dt(r.paidAt()));
        l.add("");
        l.add("PNR          : " + r.pnr());
        l.add("Ticket no    : " + r.ticketNo());
        l.add("Passenger    : " + r.passenger());
        l.add("Flight       : " + r.flightNo() + "  " + r.route());
        l.add("Departure    : " + Fmt.dt(r.departure()));
        l.add("Seat         : " + r.seat());
        l.add("");
        l.add("Fare breakdown");
        for (FareLine fl : r.lines()) l.add(String.format("  %-22s %16s", fl.label, Fmt.moneyPlain(fl.amount)));
        l.add("  ----------------------------------------");
        l.add(String.format("  %-22s %16s", "Total paid", Fmt.moneyPlain(r.total())));
        l.add("");
        l.add("Payment      : " + r.method() + " " + r.maskedInstrument());
        l.add("Reference    : " + r.gatewayReference());
        l.add("");
        l.add(r.disclaimer());
        return l;
    }

    public static List<String> boardingPassLines(BoardingPass b) {
        List<String> l = new ArrayList<>();
        l.add("Passenger : " + b.passenger());
        l.add("PNR       : " + b.pnr() + "     Ticket: " + b.ticketNo());
        l.add("Flight    : " + b.flightNo() + "     " + b.origin() + " to " + b.destination());
        l.add("Departure : " + Fmt.dt(b.departure()));
        l.add("Boarding  : " + Fmt.dt(b.boardingTime()));
        l.add("Gate      : " + b.gate() + "     Terminal: " + b.terminal());
        l.add("Seat      : " + b.seat() + "     Boarding sequence: " + b.sequence());
        l.add("");
        l.add("Gate and terminal show 'Pending' until they are assigned by operations.");
        return l;
    }
}
