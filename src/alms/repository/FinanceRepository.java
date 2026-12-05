package alms.repository;

import alms.domain.Entities.Payment;
import alms.domain.Entities.Refund;
import alms.infrastructure.Database;

import java.util.Comparator;
import java.util.List;

public class FinanceRepository {
    private final Database db;
    FinanceRepository(Database db) { this.db = db; }

    public Payment insertPayment(Payment p) { return db.s().payments.insert(p); }
    public Payment payment(long id) { return db.s().payments.get(id); }
    public List<Payment> allPayments() {
        List<Payment> l = db.s().payments.all();
        l.sort(Comparator.comparing((Payment p) -> p.createdAt).reversed());
        return l;
    }
    /** Latest payment attempt for a reservation, or null. */
    public Payment latestFor(long reservationId) {
        List<Payment> l = db.s().payments.where(p -> p.reservationId == reservationId);
        return l.isEmpty() ? null : l.get(l.size() - 1);
    }
    public Payment capturedFor(long reservationId) {
        return db.s().payments.first(p -> p.reservationId == reservationId
                && (p.status == alms.domain.Enums.PaymentStatus.CAPTURED || p.status == alms.domain.Enums.PaymentStatus.REFUNDED));
    }

    public Refund insertRefund(Refund r) {
        Refund saved = db.s().refunds.insert(r);
        db.s().refundKeys.put(r.operationKey, saved.id);
        return saved;
    }
    public Refund refundByKey(String key) {
        Long id = db.s().refundKeys.get(key);
        return id == null ? null : db.s().refunds.get(id);
    }
    public Refund refundOf(long paymentId) { return db.s().refunds.first(r -> r.paymentId == paymentId); }
    public List<Refund> allRefunds() { return db.s().refunds.all(); }
}
