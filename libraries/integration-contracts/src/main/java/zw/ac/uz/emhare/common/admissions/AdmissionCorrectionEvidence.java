package zw.ac.uz.emhare.common.admissions;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Read-only proof returned by the owner of an already reviewed enrolment or financial
 * record. @author Tinashe K
 */
public record AdmissionCorrectionEvidence(
    UUID applicationId,
    UUID offerId,
    UUID studentId,
    String action,
    UUID recordId,
    Instant reviewStartedAt) {
  public AdmissionCorrectionEvidence {
    Objects.requireNonNull(applicationId);
    Objects.requireNonNull(offerId);
    Objects.requireNonNull(reviewStartedAt);
    if (action == null || action.isBlank() || ("NO_CHANGE".equals(action) != (recordId == null)))
      throw new IllegalArgumentException(
          "Choose an outcome and supply the matching record for a change.");
  }

  public record Verification(
      UUID applicationId, UUID offerId, UUID studentId, String action, UUID recordId) {}

  public Verification verified(UUID verifiedStudentId) {
    return new Verification(
        applicationId, offerId, Objects.requireNonNull(verifiedStudentId), action, recordId);
  }
}
