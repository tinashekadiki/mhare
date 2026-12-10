package zw.ac.uz.emhare.finance.payment.domain.model;

import static org.assertj.core.api.Assertions.*;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** Document confirmation is immutable and safe to replay. @author Tinashe K */
class FinanceReceiptIssuanceTest {
  final FinanceReceipt receipt = new FinanceReceipt(null, "R-1");
  final UUID document = UUID.randomUUID();
  final Instant now = Instant.parse("2026-12-09T08:00:00Z");

  @Test
  void onlyTheOriginalStorageEvidenceMayBeReplayed() {
    receipt.issue("R-1", document, now);
    receipt.issue("R-1", document, now.plusSeconds(3));
    assertThatIllegalStateException()
        .isThrownBy(() -> receipt.issue("R-1", UUID.randomUUID(), now));
    assertThat(receipt.getStatus()).isEqualTo(FinanceReceiptStatus.ISSUED);
    assertThat(receipt.getDocumentId()).isEqualTo(document);
    assertThat(ReflectionTestUtils.getField(receipt, "issuedAt")).isEqualTo(now);
  }

  @Test
  void wrongIncompleteAndVoidedReceiptsCannotBeIssued() {
    assertThatIllegalStateException().isThrownBy(() -> receipt.issue("R-2", document, now));
    assertThatIllegalStateException().isThrownBy(() -> receipt.issue("R-1", null, now));
    assertThatIllegalStateException().isThrownBy(() -> receipt.issue("R-1", document, null));
    assertThat(receipt.getStatus()).isEqualTo(FinanceReceiptStatus.PENDING_GENERATION);
    ReflectionTestUtils.setField(receipt, "status", FinanceReceiptStatus.VOIDED);
    assertThatIllegalStateException().isThrownBy(() -> receipt.issue("R-1", document, now));
    assertThat(receipt.getDocumentId()).isNull();
  }
}
