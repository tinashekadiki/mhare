package zw.ac.uz.emhare.studentrecords.identitycard;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import zw.ac.uz.emhare.studentrecords.identitycard.domain.model.StudentIdentityCard;
import zw.ac.uz.emhare.studentrecords.identitycard.domain.model.StudentIdentityCardStatus;

/**
 * @author Tinashe K
 */
public record StudentIdentityCardSummary(
    UUID id,
    UUID studentId,
    String studentNumber,
    String cardholderName,
    String cardNumber,
    int cardVersion,
    StudentIdentityCardStatus status,
    String programmeCode,
    String programmeName,
    String academicUnitCode,
    String academicUnitName,
    UUID photoDocumentId,
    String barcodePayload,
    LocalDate issueDate,
    LocalDate expiryDate,
    UUID generatedDocumentId,
    Instant requestedAt,
    Instant issuedAt,
    String statusReason,
    long version) {

  public static StudentIdentityCardSummary from(StudentIdentityCard card) {
    return new StudentIdentityCardSummary(
        card.getId(),
        card.getStudent().getId(),
        card.getStudentNumber(),
        card.getCardholderName(),
        card.getCardNumber(),
        card.getCardVersion(),
        card.getStatus(),
        card.getProgrammeCode(),
        card.getProgrammeName(),
        card.getAcademicUnitCode(),
        card.getAcademicUnitName(),
        card.getPhotoDocumentId(),
        card.getBarcodePayload(),
        card.getIssueDate(),
        card.getExpiryDate(),
        card.getGeneratedDocumentId(),
        card.getRequestedAt(),
        card.getIssuedAt(),
        card.getStatusReason(),
        card.getVersion());
  }
}
