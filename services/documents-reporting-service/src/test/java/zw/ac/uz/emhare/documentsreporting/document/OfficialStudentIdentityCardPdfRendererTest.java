package zw.ac.uz.emhare.documentsreporting.document;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import zw.ac.uz.emhare.common.messaging.StudentIdentityCardRequestedEvent;
import zw.ac.uz.emhare.documentsreporting.document.infrastructure.persistence.model.GeneratedDocument;

/** Verifies the duplex, photo-bearing, scannable card artifact. @author Tinashe K */
class OfficialStudentIdentityCardPdfRendererTest {
  @Test
  void rendersTwoCardSizedPagesWithImmutableIdentityEvidence() throws Exception {
    UUID portraitId = UUID.randomUUID();
    StudentIdentityCardRequestedEvent request = request(portraitId);
    GeneratedDocument document =
        new GeneratedDocument(request, Instant.parse("2026-09-02T08:00:00Z"));
    OfficialStudentIdentityCardPdfRenderer renderer =
        new OfficialStudentIdentityCardPdfRenderer(
            (documentId, studentId) -> {
              assertThat(documentId).isEqualTo(portraitId);
              assertThat(studentId).isEqualTo(request.studentId());
              return portrait();
            });

    var rendered = renderer.render(document);

    assertThat(rendered.pageCount()).isEqualTo(2);
    try (var pdf = Loader.loadPDF(rendered.content())) {
      assertThat(pdf.getNumberOfPages()).isEqualTo(2);
      assertThat(pdf.getPage(0).getMediaBox().getWidth()).isCloseTo(242.65f, within(0.1f));
      String text = new PDFTextStripper().getText(pdf);
      assertThat(text)
          .contains("UNIVERSITY OF ZIMBABWE")
          .contains("Tariro Moyo")
          .contains("R260001A")
          .contains("BSc Computer Science")
          .contains("eMhare VERIFIED STUDENT CREDENTIAL")
          .contains(document.getDocumentNumber());
    }
  }

  private static org.assertj.core.data.Offset<Float> within(float value) {
    return org.assertj.core.data.Offset.offset(value);
  }

  private static byte[] portrait() {
    try {
      BufferedImage image = new BufferedImage(120, 160, BufferedImage.TYPE_INT_RGB);
      var graphics = image.createGraphics();
      graphics.setColor(new Color(226, 232, 230));
      graphics.fillRect(0, 0, 120, 160);
      graphics.setColor(new Color(0, 91, 65));
      graphics.fillOval(30, 18, 60, 60);
      graphics.fillRect(24, 84, 72, 60);
      graphics.dispose();
      ByteArrayOutputStream output = new ByteArrayOutputStream();
      ImageIO.write(image, "png", output);
      return output.toByteArray();
    } catch (Exception exception) {
      throw new IllegalStateException(exception);
    }
  }

  private static StudentIdentityCardRequestedEvent request(UUID portraitId) {
    return new StudentIdentityCardRequestedEvent(
        UUID.randomUUID(),
        StudentIdentityCardRequestedEvent.CURRENT_SCHEMA_VERSION,
        Instant.parse("2026-09-02T08:00:00Z"),
        UUID.randomUUID(),
        1,
        UUID.randomUUID(),
        UUID.randomUUID(),
        "R260001A",
        "Tariro Moyo",
        UUID.randomUUID(),
        UUID.randomUUID(),
        "BSC-COMP",
        "BSc Computer Science",
        "SCI",
        "Faculty of Science",
        portraitId,
        "EMHARE:STUDENT:R260001A:V1",
        LocalDate.of(2026, 9, 2),
        LocalDate.of(2030, 9, 2),
        UUID.randomUUID());
  }
}
