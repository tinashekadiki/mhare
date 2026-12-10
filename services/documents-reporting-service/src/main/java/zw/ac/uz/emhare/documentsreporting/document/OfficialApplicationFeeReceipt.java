package zw.ac.uz.emhare.documentsreporting.document;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.*;
import zw.ac.uz.emhare.documentsreporting.document.infrastructure.persistence.model.GeneratedDocument;

/**
 * @author Tinashe K
 */
final class OfficialApplicationFeeReceipt {
  private OfficialApplicationFeeReceipt() {}

  static OfficialResultSlipPdfRenderer.RenderedPdf render(GeneratedDocument document) {
    var receipt = document.getReceiptSnapshot();
    try (var pdf = new PDDocument();
        var output = new ByteArrayOutputStream()) {
      var page = new PDPage(PDRectangle.A4);
      pdf.addPage(page);
      pdf.getDocumentInformation().setTitle("Application fee receipt " + receipt.receiptNumber());
      pdf.getDocumentInformation().setAuthor("Tinashe K");
      try (var content = new PDPageContentStream(pdf, page)) {
        content.beginText();
        content.newLineAtOffset(48, 760);
        content.setLeading(25);
        content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD), 20);
        content.showText("Application fee receipt");
        content.newLine();
        content.newLine();
        content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
        var paid =
            java.time.format.DateTimeFormatter.ofPattern(
                    "dd MMM uuuu HH:mm 'CAT'", java.util.Locale.ENGLISH)
                .withZone(java.time.ZoneId.of("Africa/Harare"))
                .format(receipt.paidAt());
        for (String line :
            List.of(
                "Receipt number   " + receipt.receiptNumber(),
                "Fee reference   " + receipt.paymentReference(),
                "Amount received   " + receipt.currency() + " " + receipt.amount().toPlainString(),
                "Payment channel   " + receipt.providerCode(),
                "Transaction reference   " + receipt.transactionReference(),
                "Payment date   " + paid)) {
          for (int start = 0; start < line.length(); start += 72) {
            content.showText(
                line.substring(start, Math.min(start + 72, line.length()))
                    .replaceAll("[^ -~]", "?"));
            content.newLine();
          }
        }
        content.endText();
      }
      EmhareDocumentBranding.addProductWatermarks(pdf);
      pdf.save(output);
      return new OfficialResultSlipPdfRenderer.RenderedPdf(output.toByteArray(), 1);
    } catch (IOException ex) {
      throw new IllegalStateException("Application fee receipt could not be generated.", ex);
    }
  }
}
