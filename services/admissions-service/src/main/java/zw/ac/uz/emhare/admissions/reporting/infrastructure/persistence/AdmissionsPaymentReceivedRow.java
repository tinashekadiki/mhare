package zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * One application fee payment confirmed by Finance, attributed to the 1st-choice Programme.
 *
 * @author Tinashe K
 */
public record AdmissionsPaymentReceivedRow(
    UUID paymentId,
    String paymentReference,
    Instant paidAt,
    BigDecimal amount,
    String currencyCode,
    BigDecimal baseAmount,
    String baseCurrencyCode,
    UUID applicationId,
    String applicationNumber,
    String applicantName,
    String intakeCode,
    String applicationTypeCode,
    String applicantCategoryCode,
    String genderCode,
    String programmeCode,
    String programmeName,
    String academicUnitName) {}
