package zw.ac.uz.emhare.documentsreporting.document;

import static org.assertj.core.api.Assertions.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import zw.ac.uz.emhare.common.messaging.ApplicationFeeReceiptRequested;
import zw.ac.uz.emhare.documentsreporting.document.infrastructure.persistence.model.GeneratedDocument;

class ApplicationFeeReceiptTest {
  @Test
  void immutableReceiptContainsFinanceReferencesAndTransactionCurrency() throws Exception {
    var request =
        new ApplicationFeeReceiptRequested(
            UUID.randomUUID(),
            1,
            Instant.now(),
            UUID.randomUUID(),
            UUID.randomUUID(),
            "EMH-RCT-0001",
            "EMH-PAY-0001",
            "ECOCASH",
            "TRANS123",
            new BigDecimal("35.00"),
            "ZWG",
            Instant.now());
    var document = new GeneratedDocument(request, Instant.now());
    assertThat(document.getOwnerUserId()).isEqualTo(request.ownerUserId());
    assertThat(document.storageKey()).endsWith("/EMH-RCT-0001.pdf");
    try (var pdf = Loader.loadPDF(OfficialApplicationFeeReceipt.render(document).content())) {
      assertThat(pdf.getNumberOfPages()).isOne();
      assertThat(new PDFTextStripper().getText(pdf))
          .contains("EMH-RCT-0001", "EMH-PAY-0001", "ECOCASH", "TRANS123", "ZWG 35.00");
    }
  }
}
