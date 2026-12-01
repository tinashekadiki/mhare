package zw.ac.uz.emhare.documentsreporting.document;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.format.DateTimeFormatter;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentInformation;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.springframework.stereotype.Component;
import zw.ac.uz.emhare.documentsreporting.document.OfficialResultSlipPdfRenderer.RenderedPdf;
import zw.ac.uz.emhare.documentsreporting.document.infrastructure.persistence.model.GeneratedDocument;

/** Renders the governed duplex CR80 University of Zimbabwe student card. @author Tinashe K */
@Component
public class OfficialStudentIdentityCardPdfRenderer {
  private static final PDRectangle CARD_SIZE = new PDRectangle(242.65f, 153.07f);
  private static final PDType1Font REGULAR = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
  private static final PDType1Font BOLD = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
  private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd MMM uuuu");
  private static final float UZ_GREEN_RED = 0f;
  private static final float UZ_GREEN_GREEN = 91f / 255f;
  private static final float UZ_GREEN_BLUE = 65f / 255f;

  private final StudentIdentityCardPhotoLoader photoLoader;

  public OfficialStudentIdentityCardPdfRenderer(StudentIdentityCardPhotoLoader photoLoader) {
    this.photoLoader = photoLoader;
  }

  public RenderedPdf render(GeneratedDocument document) {
    if (document.getDocumentType() != GeneratedDocument.DocumentType.STUDENT_ID_CARD) {
      throw new IllegalArgumentException(
          "Only student identity-card documents can use this renderer.");
    }
    byte[] portrait = photoLoader.load(document.getPhotoDocumentId(), document.getStudentId());
    try (PDDocument pdf = new PDDocument();
        ByteArrayOutputStream output = new ByteArrayOutputStream()) {
      PDDocumentInformation information = new PDDocumentInformation();
      information.setTitle("Student Identity Card - " + document.getStudentNumber());
      information.setAuthor("Tinashe K");
      information.setSubject("University of Zimbabwe official student identity card");
      information.setKeywords(document.getDocumentNumber());
      pdf.setDocumentInformation(information);
      renderFront(pdf, document, portrait);
      renderBack(pdf, document);
      pdf.save(output);
      return new RenderedPdf(output.toByteArray(), 2);
    } catch (IOException | WriterException exception) {
      throw new IllegalStateException(
          "Official student identity-card PDF could not be rendered.", exception);
    }
  }

  private void renderFront(PDDocument pdf, GeneratedDocument document, byte[] portrait)
      throws IOException {
    PDPage page = new PDPage(CARD_SIZE);
    pdf.addPage(page);
    try (PDPageContentStream content = new PDPageContentStream(pdf, page)) {
      fill(content, 0, 0, CARD_SIZE.getWidth(), CARD_SIZE.getHeight(), Color.WHITE);
      fill(content, 0, CARD_SIZE.getHeight() - 37, CARD_SIZE.getWidth(), 37, uzGreen());
      drawLogo(pdf, content, 9, CARD_SIZE.getHeight() - 32, 26, 26);
      content.setNonStrokingColor(Color.WHITE);
      text(content, BOLD, 10, 41, CARD_SIZE.getHeight() - 17, "UNIVERSITY OF ZIMBABWE");
      text(content, REGULAR, 6, 41, CARD_SIZE.getHeight() - 28, "OFFICIAL STUDENT IDENTITY CARD");

      PDImageXObject photo = PDImageXObject.createFromByteArray(pdf, portrait, "student-portrait");
      fill(content, 9, 36, 64, 78, new Color(238, 242, 240));
      fitImage(content, photo, 11, 38, 60, 74);

      content.setNonStrokingColor(new Color(28, 37, 42));
      text(content, BOLD, 11, 82, 104, limited(document.getCardholderName(), 27));
      text(content, REGULAR, 6, 82, 91, "STUDENT NUMBER");
      text(content, BOLD, 10, 82, 80, document.getStudentNumber());
      text(content, REGULAR, 6, 82, 66, "PROGRAMME");
      text(content, BOLD, 7, 82, 56, limited(programme(document), 37));
      text(content, REGULAR, 6, 82, 43, "ACADEMIC UNIT");
      text(content, REGULAR, 7, 82, 33, limited(document.getAcademicUnitName(), 41));

      fill(content, 0, 0, CARD_SIZE.getWidth(), 22, new Color(244, 247, 246));
      content.setNonStrokingColor(uzGreen());
      text(content, BOLD, 6, 9, 12, "VALID UNTIL " + DATE.format(document.getExpiryDate()));
      text(content, REGULAR, 5, 128, 12, limited(document.getDocumentNumber(), 36));
    }
  }

  private void renderBack(PDDocument pdf, GeneratedDocument document)
      throws IOException, WriterException {
    PDPage page = new PDPage(CARD_SIZE);
    pdf.addPage(page);
    try (PDPageContentStream content = new PDPageContentStream(pdf, page)) {
      fill(content, 0, 0, CARD_SIZE.getWidth(), CARD_SIZE.getHeight(), Color.WHITE);
      fill(content, 0, CARD_SIZE.getHeight() - 24, CARD_SIZE.getWidth(), 24, uzGreen());
      content.setNonStrokingColor(Color.WHITE);
      text(content, BOLD, 8, 10, CARD_SIZE.getHeight() - 15, "eMhare VERIFIED STUDENT CREDENTIAL");

      PDImageXObject qr =
          LosslessFactory.createFromImage(pdf, qrCode(document.getBarcodePayload()));
      content.drawImage(qr, 12, 37, 82, 82);
      content.setNonStrokingColor(new Color(28, 37, 42));
      text(content, BOLD, 7, 105, 111, "CARD NUMBER");
      text(content, REGULAR, 8, 105, 100, document.getDocumentNumber());
      text(content, BOLD, 7, 105, 83, "ISSUED");
      text(content, REGULAR, 8, 105, 72, DATE.format(document.getIssueDate()));
      text(content, BOLD, 7, 105, 55, "EXPIRES");
      text(content, REGULAR, 8, 105, 44, DATE.format(document.getExpiryDate()));
      text(content, REGULAR, 5, 12, 25, limited(document.getBarcodePayload(), 72));
      text(
          content,
          REGULAR,
          5,
          12,
          13,
          "If found, return to the University of Zimbabwe. Alteration invalidates this card.");
    }
  }

  private void drawLogo(
      PDDocument pdf, PDPageContentStream content, float x, float y, float width, float height)
      throws IOException {
    try (InputStream input =
        OfficialStudentIdentityCardPdfRenderer.class.getResourceAsStream(
            "/documents/emhare-emblem-blue.png")) {
      if (input == null) {
        throw new IllegalStateException("The eMhare identity-card emblem is missing.");
      }
      PDImageXObject logo =
          PDImageXObject.createFromByteArray(pdf, input.readAllBytes(), "eMhare-emblem");
      fitImage(content, logo, x, y, width, height);
    }
  }

  private BufferedImage qrCode(String payload) throws WriterException {
    BitMatrix matrix = new QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, 220, 220);
    BufferedImage image =
        new BufferedImage(matrix.getWidth(), matrix.getHeight(), BufferedImage.TYPE_INT_RGB);
    for (int y = 0; y < matrix.getHeight(); y++) {
      for (int x = 0; x < matrix.getWidth(); x++) {
        image.setRGB(x, y, matrix.get(x, y) ? Color.BLACK.getRGB() : Color.WHITE.getRGB());
      }
    }
    return image;
  }

  private void fitImage(
      PDPageContentStream content,
      PDImageXObject image,
      float x,
      float y,
      float width,
      float height)
      throws IOException {
    float scale = Math.min(width / image.getWidth(), height / image.getHeight());
    float renderedWidth = image.getWidth() * scale;
    float renderedHeight = image.getHeight() * scale;
    content.drawImage(
        image,
        x + (width - renderedWidth) / 2,
        y + (height - renderedHeight) / 2,
        renderedWidth,
        renderedHeight);
  }

  private void fill(
      PDPageContentStream content, float x, float y, float width, float height, Color color)
      throws IOException {
    content.setNonStrokingColor(color);
    content.addRect(x, y, width, height);
    content.fill();
  }

  private void text(
      PDPageContentStream content, PDType1Font font, float size, float x, float y, String value)
      throws IOException {
    content.beginText();
    content.setFont(font, size);
    content.newLineAtOffset(x, y);
    content.showText(asWinAnsi(value));
    content.endText();
  }

  private String programme(GeneratedDocument document) {
    String code = document.getProgrammeCode();
    return (code == null || code.isBlank() ? "" : code + " - ")
        + (document.getProgrammeName() == null ? "" : document.getProgrammeName());
  }

  private String limited(String value, int maximumLength) {
    if (value == null) return "";
    String normalized = value.trim();
    return normalized.length() <= maximumLength
        ? normalized
        : normalized.substring(0, maximumLength - 1) + ".";
  }

  private String asWinAnsi(String value) {
    return value == null ? "" : value.replaceAll("[^\\x20-\\x7E]", "?");
  }

  private Color uzGreen() {
    return new Color(UZ_GREEN_RED, UZ_GREEN_GREEN, UZ_GREEN_BLUE);
  }
}
