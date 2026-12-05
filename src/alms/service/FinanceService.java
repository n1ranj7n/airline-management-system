package alms.service;

import alms.domain.*;
import alms.domain.Entities.*;
import alms.domain.Enums.*;
import alms.domain.Rules.RefundQuote;
import alms.infrastructure.PaymentGateway;
import alms.infrastructure.PaymentGateway.GatewayResult;
import alms.infrastructure.PaymentGateway.PaymentRequest;
import alms.repository.Repos;
import alms.service.Views.Itinerary;
import alms.service.Views.Receipt;

import java.time.Clock;
import java.time.Duration;
import java.util.List;

/** M6 Payments: R6.2 authorize demo payment, R6.3 receipt, R6.4 refund quote, R6.5 idempotent refund. */
public class FinanceService extends ServiceBase {
    private final PaymentGateway gateway;

    public FinanceService(Repos repos, Clock clock, PaymentGateway gateway) {
        super(repos, clock);
        this.gateway = gateway;
    }

    record ChargeOutcome(Payment payment, GatewayResult result) {}

    /**
     * Validates the input, records a payment attempt, asks the gateway and stores the outcome.
     * Called inside the booking transaction. Card security data is only passed through, never stored.
     */
    ChargeOutcome charge(User actor, Reservation res, FareQuote quote, PaymentRequest req) {
        List<String> errors = gateway.validate(req);
        if (!errors.isEmpty()) throw new ValidationException("Payment details are incomplete or invalid. " + String.join(" ", errors));
        Payment p = new Payment();
        p.reservationId = res.id;
        p.amount = quote.total;
        p.method = req.method().label;
        p.status = PaymentStatus.INITIATED;
        p.createdAt = now();
        r.finance.insertPayment(p);
        String ref = String.format("SIM-%d-%05d", now().getYear(), p.id);
        GatewayResult g = gateway.authorize(req, p.amount, ref);
        p.gatewayReference = ref;
        p.maskedInstrument = g.maskedInstrument();
        if (g.approved()) {
            p.status = PaymentStatus.CAPTURED;
            p.paidAt = now();
            p.invoiceNo = String.format("INV-%d-%06d", now().getYear(), db.s().nextSequence("invoice"));
        } else {
            p.status = PaymentStatus.FAILED;
        }
        audit(actor, "PAYMENT", ref, g.approved() ? "CAPTURED" : "DECLINED", Fmt.moneyPlain(p.amount));
        return new ChargeOutcome(p, g);
    }

    /** R6.3. The receipt shows only the masked instrument and states that the payment is simulated. */
    public Receipt receipt(User caller, String pnr) {
        User u = authorize(caller);
        Reservation res = r.bookings.byPnr(Rules.upper(pnr));
        if (res == null) throw new DomainException("Enter a valid booking reference.");
        requireCanView(u, res);
        Payment p = r.finance.capturedFor(res.id);
        if (p == null) throw new DomainException("No successful payment exists for this booking.");
        Itinerary it = buildItinerary(res);
        return new Receipt(p.invoiceNo, res.pnr, it.passengerName(), it.flight().flightNo, it.route(), it.flight().departureAt,
                res.seatNo, it.ticket() == null ? "" : it.ticket().ticketNo, it.quote().lines, it.quote().total,
                p.maskedInstrument, p.method, p.gatewayReference, p.paidAt, Config.SIMULATOR_DISCLAIMER);
    }

    /** Quote used by the cancellation workflow and by finance. Lead time is measured at cancellation time when known. */
    RefundQuote quoteFor(Reservation res, Payment pay, RefundReason reason) {
        Flight f = r.flights.byId(res.flightId);
        FareQuote q = r.bookings.quote(res.fareQuoteId);
        java.time.LocalDateTime at = res.cancelledAt != null ? res.cancelledAt : now();
        return Rules.quoteRefund(q.baseFare, pay.amount, Duration.between(at, f.departureAt), reason == RefundReason.AIRLINE_CANCELLED);
    }

    /** Finance view of the refund calculation (R6.4). Read only. */
    public RefundQuote quoteRefund(User caller, long paymentId, RefundReason reason) {
        authorize(caller, Role.FINANCE, Role.ADMIN);
        Payment p = r.finance.payment(paymentId);
        if (p == null) throw new DomainException("Payment not found.");
        if (p.status != PaymentStatus.CAPTURED && p.status != PaymentStatus.REFUNDED) {
            throw new DomainException("Only a captured payment has a refund quote.");
        }
        return quoteFor(r.bookings.byId(p.reservationId), p, reason);
    }

    /**
     * R6.5 for approved cancellations. Repeating the call never creates a second ledger entry.
     */
    public Refund recordRefund(User caller, long paymentId, RefundReason reason) {
        User actor = authorize(caller, Role.FINANCE, Role.ADMIN);
        return db.tx(() -> {
            Payment p = r.finance.payment(paymentId);
            if (p == null) throw new DomainException("Payment not found.");
            Refund existing = r.finance.refundByKey("RF-" + p.id);
            if (existing != null) return existing;
            Reservation res = r.bookings.byId(p.reservationId);
            if (res.status != ReservationStatus.CANCELLED) {
                throw new DomainException("Refunds are recorded only for approved cancellations. Cancel the booking first.");
            }
            return refund(actor, p, quoteFor(res, p, reason), reason);
        });
    }

    /** Idempotent ledger write shared by cancellation, airline cancellation and finance. */
    Refund refund(User actor, Payment pay, RefundQuote q, RefundReason reason) {
        String key = "RF-" + pay.id;
        Refund existing = r.finance.refundByKey(key);
        if (existing != null) return existing;
        if (pay.status != PaymentStatus.CAPTURED) throw new DomainException("Only a captured payment can be refunded.");
        if (q.refundable().compareTo(pay.amount) > 0) throw new DomainException("A refund cannot exceed the amount paid.");
        Refund f = new Refund();
        f.paymentId = pay.id;
        f.amount = q.refundable();
        f.retained = q.retained();
        f.reason = reason.label;
        f.operationKey = key;
        f.actorId = actor == null ? 0 : actor.id;
        f.createdAt = now();
        r.finance.insertRefund(f);
        pay.status = PaymentStatus.REFUNDED;
        audit(actor, "REFUND", pay.gatewayReference, "RECORDED", Fmt.moneyPlain(f.amount) + " of " + Fmt.moneyPlain(pay.amount));
        return f;
    }
}
