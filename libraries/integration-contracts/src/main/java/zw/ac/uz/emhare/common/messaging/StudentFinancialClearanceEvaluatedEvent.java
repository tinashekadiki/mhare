package zw.ac.uz.emhare.common.messaging;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Immutable Finance-owned registration-clearance fact. @author Tinashe K */
public record StudentFinancialClearanceEvaluatedEvent(
    UUID eventId,
    int schemaVersion,
    Instant occurredAt,
    UUID clearanceEvaluationId,
    long sourceVersion,
    UUID requestEventId,
    UUID registrationSessionId,
    UUID studentId,
    UUID programmeEnrolmentId,
    UUID academicPeriodId,
    UUID studentFinanceAccountId,
    UUID policyId,
    String baseCurrencyCode,
    BigDecimal outstandingBaseAmount,
    boolean cleared,
    String clearanceCode,
    String reason,
    Instant evaluatedAt) {
  public static final int CURRENT_SCHEMA_VERSION = 1;
}
