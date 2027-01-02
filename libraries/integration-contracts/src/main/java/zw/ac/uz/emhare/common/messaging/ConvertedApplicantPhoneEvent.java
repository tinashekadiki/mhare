package zw.ac.uz.emhare.common.messaging;

import java.util.UUID;

/**
 * Missing contact handoff for profiles converted before the phone was included. @author Tinashe K
 */
public record ConvertedApplicantPhoneEvent(
    UUID eventId,
    int schemaVersion,
    UUID studentId,
    UUID userId,
    UUID offerId,
    String primaryPhone) {
  public static final String EVENT = "admissions.converted-applicant-phone.v1";
  public static final String QUEUE = "student-records.converted-applicant-phone.v1";
}
