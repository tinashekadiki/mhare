package zw.ac.uz.emhare.common.messaging;

import java.time.Instant;
import java.util.UUID;

/** Request for a Finance-owned registration-clearance decision. @author Tinashe K */
public record StudentFinancialClearanceRequestedEvent(
    UUID eventId,
    int schemaVersion,
    Instant occurredAt,
    UUID registrationSessionId,
    UUID studentId,
    String studentNumber,
    UUID programmeEnrolmentId,
    UUID academicPeriodId) {
  public static final int CURRENT_SCHEMA_VERSION = 1;
}
