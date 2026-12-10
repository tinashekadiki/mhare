package zw.ac.uz.emhare.finance.integration;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import zw.ac.uz.emhare.common.messaging.ApplicationPaymentReferenceUpdatedEvent;
import zw.ac.uz.emhare.common.messaging.EmhareMessagingTopology;
import zw.ac.uz.emhare.common.messaging.StudentFinanceAccountProvisionedEvent;
import zw.ac.uz.emhare.common.messaging.StudentFinancialClearanceEvaluatedEvent;
import zw.ac.uz.emhare.finance.clearance.domain.model.StudentFinancialClearanceEvaluation;
import zw.ac.uz.emhare.finance.infrastructure.messaging.model.FinanceOutboxEvent;
import zw.ac.uz.emhare.finance.infrastructure.persistence.messaging.FinanceOutboxEventRepository;
import zw.ac.uz.emhare.finance.payment.domain.model.ApplicationPaymentReference;
import zw.ac.uz.emhare.finance.student.domain.model.StudentFinanceAccount;

/**
 * @author Tinashe K
 */
@Service
public class FinanceIntegrationOutboxService {

  private final FinanceOutboxEventRepository outboxEventRepository;
  private final ObjectMapper objectMapper;
  private final Clock clock;

  public FinanceIntegrationOutboxService(
      FinanceOutboxEventRepository outboxEventRepository, ObjectMapper objectMapper, Clock clock) {
    this.outboxEventRepository = outboxEventRepository;
    this.objectMapper = objectMapper;
    this.clock = clock;
  }

  public void enqueuePaymentReferenceUpdated(ApplicationPaymentReference paymentReference) {
    UUID eventId = UUID.randomUUID();
    Instant occurredAt = clock.instant();
    ApplicationPaymentReferenceUpdatedEvent event =
        new ApplicationPaymentReferenceUpdatedEvent(
            eventId,
            ApplicationPaymentReferenceUpdatedEvent.CURRENT_SCHEMA_VERSION,
            occurredAt,
            paymentReference.getStateSequence(),
            paymentReference.getId(),
            paymentReference.getSourceApplicationId(),
            paymentReference.getReference(),
            paymentReference.getAmountDue(),
            paymentReference.getCurrencyCode(),
            paymentReference.getBaseCurrencyCode(),
            paymentReference.getExchangeRateId(),
            paymentReference.getBaseAmountDue(),
            paymentReference.getRatingStatusCode(),
            paymentReference.getStatusCode(),
            paymentReference.isRequiredForSubmission(),
            paymentReference.isWorkflowCleared(),
            paymentReference.getExpiresAt(),
            paymentReference.getPaidAt());
    outboxEventRepository.save(
        new FinanceOutboxEvent(
            eventId,
            EmhareMessagingTopology.PAYMENT_REFERENCE_UPDATED_EVENT,
            EmhareMessagingTopology.PAYMENT_REFERENCE_UPDATED_EVENT,
            serialize(event),
            occurredAt));
  }

  public void enqueueStudentFinanceAccountProvisioned(
      UUID conversionRequestId, UUID studentId, StudentFinanceAccount account) {
    UUID eventId = UUID.randomUUID();
    Instant occurredAt = clock.instant();
    StudentFinanceAccountProvisionedEvent event =
        new StudentFinanceAccountProvisionedEvent(
            eventId,
            StudentFinanceAccountProvisionedEvent.CURRENT_SCHEMA_VERSION,
            occurredAt,
            conversionRequestId,
            studentId,
            account.getId(),
            true,
            null);
    outboxEventRepository.save(
        new FinanceOutboxEvent(
            eventId,
            EmhareMessagingTopology.STUDENT_FINANCE_ACCOUNT_PROVISIONED_EVENT,
            EmhareMessagingTopology.STUDENT_FINANCE_ACCOUNT_PROVISIONED_EVENT,
            serialize(event),
            occurredAt));
  }

  public void enqueueFinancialClearanceEvaluated(StudentFinancialClearanceEvaluation evaluation) {
    Instant occurredAt = clock.instant();
    UUID eventId =
        UUID.nameUUIDFromBytes(
            ("finance-clearance-evaluated:v1:" + evaluation.getId())
                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
    if (outboxEventRepository.existsById(eventId)) return;
    StudentFinancialClearanceEvaluatedEvent event =
        new StudentFinancialClearanceEvaluatedEvent(
            eventId,
            StudentFinancialClearanceEvaluatedEvent.CURRENT_SCHEMA_VERSION,
            occurredAt,
            evaluation.getId(),
            evaluation.getVersion(),
            evaluation.getRequestEventId(),
            evaluation.getRegistrationSessionId(),
            evaluation.getStudentId(),
            evaluation.getProgrammeEnrolmentId(),
            evaluation.getAcademicPeriodId(),
            evaluation.getStudentFinanceAccount().getId(),
            evaluation.getPolicy() == null ? null : evaluation.getPolicy().getId(),
            evaluation.getBaseCurrencyCode(),
            evaluation.getOutstandingBaseAmount(),
            evaluation.isCleared(),
            evaluation.getClearanceCode(),
            evaluation.getReason(),
            evaluation.getEvaluatedAt());
    outboxEventRepository.save(
        new FinanceOutboxEvent(
            eventId,
            EmhareMessagingTopology.STUDENT_FINANCIAL_CLEARANCE_EVALUATED_EVENT,
            EmhareMessagingTopology.STUDENT_FINANCIAL_CLEARANCE_EVALUATED_EVENT,
            serialize(event),
            occurredAt));
  }

  public void enqueueApplicationFeeReceipt(
      zw.ac.uz.emhare.finance.payment.domain.model.FinanceReceipt receipt) {
    UUID eventId =
        UUID.nameUUIDFromBytes(
            ("application-fee-receipt:" + receipt.getId())
                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
    if (outboxEventRepository.existsById(eventId)) return;
    var payment = receipt.getApplicationPayment();
    var reference = payment.getPaymentReference();
    var now = clock.instant();
    var event =
        new zw.ac.uz.emhare.common.messaging.ApplicationFeeReceiptRequested(
            eventId,
            1,
            now,
            receipt.getId(),
            reference.getApplicantUserId(),
            receipt.getReceiptNumber(),
            reference.getReference(),
            payment.getProviderCode(),
            payment.getProviderTransactionReference(),
            payment.getAmount(),
            payment.getCurrencyCode(),
            payment.getPaidAt());
    var routing = EmhareMessagingTopology.APPLICATION_FEE_RECEIPT_REQUESTED_EVENT;
    outboxEventRepository.save(
        new FinanceOutboxEvent(eventId, routing, routing, serialize(event), now));
  }

  private String serialize(Object event) {
    try {
      return objectMapper.writeValueAsString(event);
    } catch (JacksonException exception) {
      throw new IllegalStateException(
          "Finance integration event could not be serialized.", exception);
    }
  }
}
