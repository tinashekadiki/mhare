package zw.ac.uz.emhare.common.messaging;

import java.time.Instant;
import java.util.UUID;

/**
 * @author Tinashe K
 */
public record ApplicationFeeReceiptStored(
    UUID eventId,
    int schemaVersion,
    UUID receiptId,
    String receiptNumber,
    UUID documentId,
    Instant storedAt) {
  public ApplicationFeeReceiptStored {
    if (eventId == null
        || schemaVersion != 1
        || receiptId == null
        || receiptNumber == null
        || receiptNumber.isBlank()
        || documentId == null
        || storedAt == null)
      throw new IllegalArgumentException("Receipt storage evidence is incomplete.");
  }
}
