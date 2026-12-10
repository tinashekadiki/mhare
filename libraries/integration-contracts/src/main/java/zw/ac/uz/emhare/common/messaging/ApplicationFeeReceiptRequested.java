package zw.ac.uz.emhare.common.messaging;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Immutable Finance evidence for a stored application fee receipt. @author Tinashe K */
public record ApplicationFeeReceiptRequested(
    UUID eventId,
    int schemaVersion,
    Instant occurredAt,
    UUID receiptId,
    UUID ownerUserId,
    String receiptNumber,
    String paymentReference,
    String providerCode,
    String transactionReference,
    BigDecimal amount,
    String currency,
    Instant paidAt) {
  public ApplicationFeeReceiptRequested {
    if (schemaVersion != 1
        || eventId == null
        || occurredAt == null
        || receiptId == null
        || ownerUserId == null
        || paidAt == null
        || amount == null
        || amount.signum() <= 0
        || receiptNumber == null
        || !receiptNumber.matches("[A-Za-z0-9_-]{1,80}")
        || paymentReference == null
        || paymentReference.isBlank()
        || providerCode == null
        || providerCode.isBlank()
        || transactionReference == null
        || transactionReference.isBlank()
        || currency == null
        || !currency.matches("[A-Z]{3}"))
      throw new IllegalArgumentException("A complete confirmed Finance receipt is required.");
  }
}
