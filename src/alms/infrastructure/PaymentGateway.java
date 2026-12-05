package alms.infrastructure;

import alms.domain.Enums.PaymentMethod;

import java.math.BigDecimal;
import java.util.List;

/** Adapter boundary for payment authorization (R6.2). The default implementation is a deterministic simulator. */
public interface PaymentGateway {

    /** Transient payment input. It is never persisted, so card security data is never stored (NF10). */
    record PaymentRequest(PaymentMethod method, String cardNumber, String expiry, String cvv,
                          String holderName, String upiId, String bank) {}

    record GatewayResult(boolean approved, String reference, String maskedInstrument, String message) {}

    /** Field level format errors. An empty list means the input is acceptable. */
    List<String> validate(PaymentRequest request);

    GatewayResult authorize(PaymentRequest request, BigDecimal amount, String reference);
}
