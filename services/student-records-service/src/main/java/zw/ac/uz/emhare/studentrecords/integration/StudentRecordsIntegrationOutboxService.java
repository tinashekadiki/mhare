package zw.ac.uz.emhare.studentrecords.integration;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import zw.ac.uz.emhare.common.messaging.EmhareMessagingTopology;
import zw.ac.uz.emhare.common.messaging.NotificationRequestedEvent;
import zw.ac.uz.emhare.common.messaging.RegistrationReportRequestedEvent;
import zw.ac.uz.emhare.common.messaging.StudentConversionCompletedEvent;
import zw.ac.uz.emhare.common.messaging.StudentFinanceAccountProvisioningRequestedEvent;
import zw.ac.uz.emhare.common.messaging.StudentFinancialClearanceRequestedEvent;
import zw.ac.uz.emhare.common.messaging.StudentIdentityCardRequestedEvent;
import zw.ac.uz.emhare.common.messaging.StudentPortalAccessProvisioningRequestedEvent;
import zw.ac.uz.emhare.common.messaging.StudentRegistrationConfirmedEvent;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentConversionRequest;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProgrammeEnrolment;
import zw.ac.uz.emhare.studentrecords.identitycard.domain.model.StudentIdentityCard;
import zw.ac.uz.emhare.studentrecords.infrastructure.messaging.model.StudentRecordsOutboxEvent;
import zw.ac.uz.emhare.studentrecords.infrastructure.persistence.messaging.StudentRecordsOutboxEventRepository;
import zw.ac.uz.emhare.studentrecords.registration.amendment.domain.model.RegistrationAmendment;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationModule;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationSession;
import zw.ac.uz.emhare.studentrecords.reporting.registration.domain.model.RegistrationReportRequest;
import zw.ac.uz.emhare.studentrecords.transfer.domain.model.ProgrammeTransferRequest;

/**
 * @author Tinashe K
 */
@Service
public class StudentRecordsIntegrationOutboxService {
  private final StudentRecordsOutboxEventRepository repository;
  private final ObjectMapper objectMapper;
  private final Clock clock;

  public StudentRecordsIntegrationOutboxService(
      StudentRecordsOutboxEventRepository repository, ObjectMapper objectMapper, Clock clock) {
    this.repository = repository;
    this.objectMapper = objectMapper;
    this.clock = clock;
  }

  public void enqueueProvisioningRequests(StudentConversionRequest conversion) {
    Instant occurredAt = clock.instant();
    var student = conversion.getStudent();
    if (conversion.needsFinanceProvisioning()) {
      UUID financeEventId = UUID.randomUUID();
      save(
          financeEventId,
          EmhareMessagingTopology.STUDENT_FINANCE_ACCOUNT_PROVISIONING_REQUESTED_EVENT,
          new StudentFinanceAccountProvisioningRequestedEvent(
              financeEventId,
              StudentFinanceAccountProvisioningRequestedEvent.CURRENT_SCHEMA_VERSION,
              occurredAt,
              conversion.getId(),
              student.getId(),
              student.getStudentNumber(),
              student.getUserId(),
              conversion.getSourceOfferId(),
              student.getPrimaryEmail(),
              java.util.Objects.equals(student.getSourceOfferId(), conversion.getSourceOfferId())
                  ? null
                  : student.getSourceOfferId()),
          occurredAt);
    }
    if (conversion.needsPortalProvisioning()) {
      UUID portalEventId = UUID.randomUUID();
      save(
          portalEventId,
          EmhareMessagingTopology.STUDENT_PORTAL_ACCESS_PROVISIONING_REQUESTED_EVENT,
          new StudentPortalAccessProvisioningRequestedEvent(
              portalEventId,
              StudentPortalAccessProvisioningRequestedEvent.CURRENT_SCHEMA_VERSION,
              occurredAt,
              conversion.getId(),
              student.getId(),
              student.getStudentNumber(),
              student.getUserId()),
          occurredAt);
    }
  }

  public void enqueueConversionCompleted(StudentConversionRequest conversion) {
    Instant occurredAt = clock.instant();
    UUID eventId = UUID.randomUUID();
    save(
        eventId,
        EmhareMessagingTopology.STUDENT_CONVERSION_COMPLETED_EVENT,
        new StudentConversionCompletedEvent(
            eventId,
            StudentConversionCompletedEvent.CURRENT_SCHEMA_VERSION,
            occurredAt,
            conversion.getId(),
            conversion.getStudent().getId(),
            conversion.getStudent().getStudentNumber(),
            conversion.getStudent().getUserId(),
            conversion.getSourceApplicationId(),
            conversion.getSourceOfferId(),
            conversion.getProgrammeEnrolment().getId()),
        occurredAt);
  }

  public void enqueueRegistrationConfirmed(
      RegistrationSession registration, List<RegistrationModule> modules) {
    Instant occurredAt = clock.instant();
    UUID eventId = UUID.randomUUID();
    var student = registration.getStudent();
    var enrolment = registration.getProgrammeEnrolment();
    save(
        eventId,
        EmhareMessagingTopology.STUDENT_REGISTRATION_CONFIRMED_EVENT,
        new StudentRegistrationConfirmedEvent(
            eventId,
            StudentRegistrationConfirmedEvent.CURRENT_SCHEMA_VERSION,
            occurredAt,
            registration.getId(),
            student.getId(),
            student.getStudentNumber(),
            enrolment.getId(),
            enrolment.getProgrammeId(),
            enrolment.getProgrammeVersionId(),
            registration.getOwningAcademicUnitId(),
            registration.getOwningAcademicUnitCode(),
            registration.getOwningAcademicUnitName(),
            registration.getProgrammeLevelId(),
            registration.getProgrammeLevelCode(),
            registration.getProgrammeLevelName(),
            registration.getAcademicPeriodId(),
            registration.getAcademicPeriodCode(),
            registration.getAcademicPeriodName(),
            registration.getAcademicPeriodStartsOn(),
            registration.getAcademicPeriodEndsOn(),
            registration.getProgrammePeriodNumber(),
            modules.stream()
                .map(
                    module ->
                        new StudentRegistrationConfirmedEvent.RegisteredModule(
                            module.getId(),
                            module.getCurriculumModuleId(),
                            module.getModuleId(),
                            module.getModuleCode(),
                            module.getModuleName(),
                            module.getCurriculumModuleType(),
                            module.getCreditValue(),
                            module.getMinimumMarkRequired()))
                .toList()),
        occurredAt);
  }

  public void enqueueRegistrationBillingFacts(
      RegistrationSession registration, List<RegistrationModule> modules) {
    List<RegistrationModule> chargedAttempts =
        modules.stream()
            .filter(
                module ->
                    module.getSelectionSource()
                            == zw.ac.uz.emhare.studentrecords.registration.domain.model
                                .ModuleSelectionSource.REPEAT
                        || module.getSelectionSource()
                            == zw.ac.uz.emhare.studentrecords.registration.domain.model
                                .ModuleSelectionSource.CARRY)
            .toList();
    if (!registration.isLateRegistration() && chargedAttempts.isEmpty()) return;
    Instant occurredAt = clock.instant();
    UUID eventId =
        UUID.nameUUIDFromBytes(
            ("registration-billing-facts:v1:" + registration.getId())
                .getBytes(StandardCharsets.UTF_8));
    if (repository.existsById(eventId)) return;
    Map<String, Object> payload = new java.util.LinkedHashMap<>();
    payload.put("eventId", eventId);
    payload.put("schemaVersion", 1);
    payload.put("occurredAt", occurredAt);
    payload.put("registrationSessionId", registration.getId());
    payload.put("studentId", registration.getStudent().getId());
    payload.put("studentNumber", registration.getRegistrationNumber());
    payload.put("academicPeriodId", registration.getAcademicPeriodId());
    payload.put("lateRegistration", registration.isLateRegistration());
    payload.put(
        "moduleAttempts",
        chargedAttempts.stream()
            .map(
                module ->
                    Map.of(
                        "moduleId", module.getModuleId(),
                        "moduleCode", module.getModuleCode(),
                        "selectionSource", module.getSelectionSource().name(),
                        "creditValue", module.getCreditValue()))
            .toList());
    save(eventId, "STUDENT_REGISTRATION_BILLING_FACTS", payload, occurredAt);
  }

  public void enqueueFinancialClearanceRequested(RegistrationSession registration) {
    Instant occurredAt = clock.instant();
    String identity =
        "financial-clearance-requested:v1:"
            + registration.getId()
            + ":"
            + registration.getFinancialClearanceRequestSequence();
    UUID eventId = UUID.nameUUIDFromBytes(identity.getBytes(StandardCharsets.UTF_8));
    if (repository.existsById(eventId)) return;
    StudentFinancialClearanceRequestedEvent event =
        new StudentFinancialClearanceRequestedEvent(
            eventId,
            StudentFinancialClearanceRequestedEvent.CURRENT_SCHEMA_VERSION,
            occurredAt,
            registration.getId(),
            registration.getStudent().getId(),
            registration.getStudent().getStudentNumber(),
            registration.getProgrammeEnrolment().getId(),
            registration.getAcademicPeriodId());
    save(
        eventId,
        EmhareMessagingTopology.STUDENT_FINANCIAL_CLEARANCE_REQUESTED_EVENT,
        event,
        occurredAt);
  }

  public void enqueueRegistrationReportRequested(
      RegistrationReportRequest request,
      java.util.List<String> columns,
      java.util.List<java.util.Map<String, String>> rows) {
    Instant occurredAt = clock.instant();
    UUID eventId =
        UUID.nameUUIDFromBytes(
            ("registration-report-requested:v1:" + request.getId())
                .getBytes(StandardCharsets.UTF_8));
    if (repository.existsById(eventId)) return;
    RegistrationReportRequestedEvent event =
        new RegistrationReportRequestedEvent(
            eventId,
            RegistrationReportRequestedEvent.CURRENT_SCHEMA_VERSION,
            occurredAt,
            request.getId(),
            request.getReportType().name(),
            request.getOutputFormat().name(),
            request.getScopeJson(),
            columns,
            rows,
            request.getRequestedByUserId(),
            request.getRequestedAt());
    save(eventId, EmhareMessagingTopology.REGISTRATION_REPORT_REQUESTED_EVENT, event, occurredAt);
  }

  public void enqueueIdentityCardRequested(StudentIdentityCard card) {
    Instant occurredAt = clock.instant();
    String identity =
        "student-identity-card-requested:v"
            + StudentIdentityCardRequestedEvent.CURRENT_SCHEMA_VERSION
            + ":"
            + card.getId()
            + ":"
            + card.getCardVersion();
    UUID eventId = UUID.nameUUIDFromBytes(identity.getBytes(StandardCharsets.UTF_8));
    if (repository.existsById(eventId)) {
      return;
    }
    StudentIdentityCardRequestedEvent event =
        new StudentIdentityCardRequestedEvent(
            eventId,
            StudentIdentityCardRequestedEvent.CURRENT_SCHEMA_VERSION,
            occurredAt,
            card.getId(),
            card.getCardVersion(),
            card.getStudent().getId(),
            card.getStudent().getUserId(),
            card.getStudentNumber(),
            card.getCardholderName(),
            card.getProgrammeId(),
            card.getProgrammeVersionId(),
            card.getProgrammeCode(),
            card.getProgrammeName(),
            card.getAcademicUnitCode(),
            card.getAcademicUnitName(),
            card.getPhotoDocumentId(),
            card.getBarcodePayload(),
            card.getIssueDate(),
            card.getExpiryDate(),
            card.getRequestedByUserId());
    save(eventId, EmhareMessagingTopology.STUDENT_IDENTITY_CARD_REQUESTED_EVENT, event, occurredAt);
  }

  public void enqueueProgrammeTransferApplied(
      ProgrammeTransferRequest transfer, StudentProgrammeEnrolment targetEnrolment) {
    Instant occurredAt = clock.instant();
    String identity = "programme-transfer-applied:v1:" + transfer.getId();
    UUID eventId = UUID.nameUUIDFromBytes(identity.getBytes(StandardCharsets.UTF_8));
    if (repository.existsById(eventId)) return;
    Map<String, Object> payload = new java.util.LinkedHashMap<>();
    payload.put("eventId", eventId);
    payload.put("schemaVersion", 1);
    payload.put("occurredAt", occurredAt);
    payload.put("transferRequestId", transfer.getId());
    payload.put("studentId", transfer.getStudent().getId());
    payload.put("studentNumber", transfer.getStudent().getStudentNumber());
    payload.put("sourceEnrolmentId", transfer.getSourceEnrolment().getId());
    payload.put("targetEnrolmentId", targetEnrolment.getId());
    payload.put("targetProgrammeId", targetEnrolment.getProgrammeId());
    payload.put("targetProgrammeVersionId", targetEnrolment.getProgrammeVersionId());
    payload.put("effectiveDate", transfer.getEffectiveDate());
    payload.put("transferKind", transfer.getTransferKind().name());
    save(eventId, "STUDENT_PROGRAMME_TRANSFER_APPLIED", payload, occurredAt);
  }

  public void enqueueRegistrationAmendmentApplied(RegistrationAmendment amendment) {
    Instant occurredAt = clock.instant();
    String identity = "registration-amendment-applied:v1:" + amendment.getId();
    UUID eventId = UUID.nameUUIDFromBytes(identity.getBytes(StandardCharsets.UTF_8));
    if (repository.existsById(eventId)) return;
    Map<String, Object> payload = new java.util.LinkedHashMap<>();
    payload.put("eventId", eventId);
    payload.put("schemaVersion", 1);
    payload.put("occurredAt", occurredAt);
    payload.put("amendmentId", amendment.getId());
    payload.put("registrationSessionId", amendment.getRegistrationSession().getId());
    payload.put("registrationNumber", amendment.getRegistrationSession().getRegistrationNumber());
    payload.put("studentId", amendment.getRegistrationSession().getStudent().getId());
    payload.put("academicPeriodId", amendment.getRegistrationSession().getAcademicPeriodId());
    payload.put("amendmentNumber", amendment.getAmendmentNumber());
    payload.put("beforeModules", amendment.getBeforeModulesJson());
    payload.put("proposedModules", amendment.getProposedModulesJson());
    save(eventId, "STUDENT_REGISTRATION_AMENDMENT_APPLIED", payload, occurredAt);
  }

  public void enqueueRegistrationActionNotification(
      RegistrationSession registration, String requiredAction) {
    var student = registration.getStudent();
    Map<String, String> variables =
        Map.of(
            "firstName", student.getFirstName(),
            "studentNumber", student.getStudentNumber(),
            "requiredAction", requiredAction);
    enqueueNotification(
        registration, "REGISTRATION_ACTION_EMAIL", "EMAIL", student.getPrimaryEmail(), variables);
    enqueueNotification(
        registration,
        "REGISTRATION_ACTION_IN_APP",
        "IN_APP",
        student.getUserId().toString(),
        variables);
  }

  private void enqueueNotification(
      RegistrationSession registration,
      String templateCode,
      String channel,
      String recipientAddress,
      Map<String, String> variables) {
    var student = registration.getStudent();
    String idempotencyKey =
        "student-records:registration-action:"
            + registration.getId()
            + ":"
            + registration.getStatus()
            + ":"
            + channel.toLowerCase();
    UUID eventId = UUID.nameUUIDFromBytes(idempotencyKey.getBytes(StandardCharsets.UTF_8));
    if (repository.existsById(eventId)) {
      return;
    }
    Instant occurredAt = clock.instant();
    NotificationRequestedEvent notification =
        new NotificationRequestedEvent(
            eventId,
            NotificationRequestedEvent.CURRENT_SCHEMA_VERSION,
            occurredAt,
            "student-records-service",
            eventId,
            idempotencyKey,
            "REGISTRATION_ACTION",
            templateCode,
            channel,
            "en-ZW",
            student.getUserId(),
            student.getUserId().toString(),
            recipientAddress,
            "HIGH",
            null,
            8,
            variables);
    save(eventId, EmhareMessagingTopology.NOTIFICATION_REQUESTED_EVENT, notification, occurredAt);
  }

  private void save(UUID eventId, String eventType, Object event, Instant occurredAt) {
    repository.save(
        new StudentRecordsOutboxEvent(eventId, eventType, eventType, serialize(event), occurredAt));
  }

  private String serialize(Object event) {
    try {
      return objectMapper.writeValueAsString(event);
    } catch (JacksonException exception) {
      throw new IllegalStateException(
          "Student Records integration event could not be serialized.", exception);
    }
  }
}
