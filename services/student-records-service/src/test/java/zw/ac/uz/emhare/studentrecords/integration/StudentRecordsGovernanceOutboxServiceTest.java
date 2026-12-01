package zw.ac.uz.emhare.studentrecords.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import zw.ac.uz.emhare.common.messaging.EmhareMessagingTopology;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProfile;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProgrammeEnrolment;
import zw.ac.uz.emhare.studentrecords.identitycard.domain.model.StudentIdentityCard;
import zw.ac.uz.emhare.studentrecords.infrastructure.messaging.model.StudentRecordsOutboxEvent;
import zw.ac.uz.emhare.studentrecords.infrastructure.persistence.messaging.StudentRecordsOutboxEventRepository;
import zw.ac.uz.emhare.studentrecords.registration.amendment.domain.model.RegistrationAmendment;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.ModuleSelectionSource;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationModule;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationSession;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationStatus;
import zw.ac.uz.emhare.studentrecords.reporting.registration.domain.model.RegistrationReportRequest;
import zw.ac.uz.emhare.studentrecords.reporting.registration.domain.model.RegistrationReportRequest.OutputFormat;
import zw.ac.uz.emhare.studentrecords.reporting.registration.domain.model.RegistrationReportType;
import zw.ac.uz.emhare.studentrecords.transfer.domain.model.ProgrammeTransferRequest;

/**
 * @author Tinashe K
 */
class StudentRecordsGovernanceOutboxServiceTest {
  private static final Instant NOW = Instant.parse("2027-02-10T08:30:00Z");
  private StudentRecordsOutboxEventRepository repository;
  private ObjectMapper objectMapper;
  private StudentRecordsIntegrationOutboxService service;

  @BeforeEach
  void setUp() {
    repository = mock(StudentRecordsOutboxEventRepository.class);
    objectMapper = new ObjectMapper();
    service =
        new StudentRecordsIntegrationOutboxService(
            repository, objectMapper, Clock.fixed(NOW, ZoneOffset.UTC));
    when(repository.save(any(StudentRecordsOutboxEvent.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
  }

  @Test
  void registrationBillingFacts_shouldIgnoreUnchargeableSelectionsAndPublishChargedAttemptsOnce() {
    RegistrationSession registration = registration();
    RegistrationModule normal = module(ModuleSelectionSource.AUTO_COMPULSORY, "CSC101");
    service.enqueueRegistrationBillingFacts(registration, List.of(normal));
    verify(repository, never()).save(any());

    RegistrationModule repeat = module(ModuleSelectionSource.REPEAT, "CSC201");
    service.enqueueRegistrationBillingFacts(registration, List.of(normal, repeat));

    ArgumentCaptor<StudentRecordsOutboxEvent> eventCaptor =
        ArgumentCaptor.forClass(StudentRecordsOutboxEvent.class);
    verify(repository).save(eventCaptor.capture());
    assertEquals("STUDENT_REGISTRATION_BILLING_FACTS", eventCaptor.getValue().getRoutingKey());
    Map<?, ?> payload = readMap(eventCaptor.getValue());
    assertEquals(false, payload.get("lateRegistration"));
    assertEquals(1, ((List<?>) payload.get("moduleAttempts")).size());

    when(repository.existsById(eventCaptor.getValue().getId())).thenReturn(true);
    service.enqueueRegistrationBillingFacts(registration, List.of(repeat));
    verify(repository).save(any());
  }

  @Test
  void lateRegistration_shouldPublishBillingFactsWithoutRepeatOrCarryModules() {
    RegistrationSession registration = registration();
    when(registration.isLateRegistration()).thenReturn(true);

    service.enqueueRegistrationBillingFacts(registration, List.of());

    StudentRecordsOutboxEvent event = captureSingleEvent();
    assertEquals("STUDENT_REGISTRATION_BILLING_FACTS", event.getRoutingKey());
    assertEquals(true, readMap(event).get("lateRegistration"));
  }

  @Test
  void financeAndReportRequests_shouldPublishVersionedIdempotentContracts() {
    RegistrationSession registration = registration();
    when(registration.getFinancialClearanceRequestSequence()).thenReturn(2);
    RegistrationReportRequest report = mock(RegistrationReportRequest.class);
    when(report.getId()).thenReturn(UUID.randomUUID());
    when(report.getReportType()).thenReturn(RegistrationReportType.CLASS_LIST);
    when(report.getOutputFormat()).thenReturn(OutputFormat.XLSX);
    when(report.getScopeJson()).thenReturn("{}");
    when(report.getRequestedByUserId()).thenReturn(UUID.randomUUID());
    when(report.getRequestedAt()).thenReturn(NOW.minusSeconds(30));

    service.enqueueFinancialClearanceRequested(registration);
    service.enqueueRegistrationReportRequested(
        report, List.of("Module code"), List.of(Map.of("Module code", "CSC101")));

    ArgumentCaptor<StudentRecordsOutboxEvent> events =
        ArgumentCaptor.forClass(StudentRecordsOutboxEvent.class);
    verify(repository, times(2)).save(events.capture());
    assertEquals(
        List.of(
            EmhareMessagingTopology.STUDENT_FINANCIAL_CLEARANCE_REQUESTED_EVENT,
            EmhareMessagingTopology.REGISTRATION_REPORT_REQUESTED_EVENT),
        events.getAllValues().stream().map(StudentRecordsOutboxEvent::getRoutingKey).toList());
  }

  @Test
  void identityCardRequested_shouldPublishAllCardEvidence() {
    StudentIdentityCard card = mock(StudentIdentityCard.class);
    StudentProfile student = student();
    when(card.getId()).thenReturn(UUID.randomUUID());
    when(card.getCardVersion()).thenReturn(3);
    when(card.getStudent()).thenReturn(student);
    when(card.getStudentNumber()).thenReturn("R271234A");
    when(card.getCardholderName()).thenReturn("Nyasha Moyo");
    when(card.getProgrammeId()).thenReturn(UUID.randomUUID());
    when(card.getProgrammeVersionId()).thenReturn(UUID.randomUUID());
    when(card.getProgrammeCode()).thenReturn("BCS");
    when(card.getProgrammeName()).thenReturn("Computer Science");
    when(card.getAcademicUnitCode()).thenReturn("COMP");
    when(card.getAcademicUnitName()).thenReturn("Computer Engineering");
    when(card.getPhotoDocumentId()).thenReturn(UUID.randomUUID());
    when(card.getBarcodePayload()).thenReturn("EMHARE:STUDENT:R271234A:V3");
    when(card.getIssueDate()).thenReturn(LocalDate.of(2027, 2, 10));
    when(card.getExpiryDate()).thenReturn(LocalDate.of(2028, 2, 10));
    when(card.getRequestedByUserId()).thenReturn(UUID.randomUUID());

    service.enqueueIdentityCardRequested(card);

    StudentRecordsOutboxEvent event = captureSingleEvent();
    assertEquals(
        EmhareMessagingTopology.STUDENT_IDENTITY_CARD_REQUESTED_EVENT, event.getRoutingKey());
    assertEquals(3, ((Number) readMap(event).get("cardVersion")).intValue());
  }

  @Test
  void transferAndAmendmentApplied_shouldPublishAuditableBeforeAndAfterFacts() {
    StudentProfile student = student();
    StudentProgrammeEnrolment source = enrolment(student);
    StudentProgrammeEnrolment target = enrolment(student);
    ProgrammeTransferRequest transfer = mock(ProgrammeTransferRequest.class);
    when(transfer.getId()).thenReturn(UUID.randomUUID());
    when(transfer.getStudent()).thenReturn(student);
    when(transfer.getSourceEnrolment()).thenReturn(source);
    when(transfer.getEffectiveDate()).thenReturn(LocalDate.of(2027, 2, 10));
    when(transfer.getTransferKind()).thenReturn(ProgrammeTransferRequest.Kind.INTERNAL_TRANSFER);

    RegistrationAmendment amendment = mock(RegistrationAmendment.class);
    RegistrationSession registration = registration();
    when(amendment.getId()).thenReturn(UUID.randomUUID());
    when(amendment.getRegistrationSession()).thenReturn(registration);
    when(amendment.getAmendmentNumber()).thenReturn(2);
    when(amendment.getBeforeModulesJson()).thenReturn("[{\"code\":\"CSC101\"}]");
    when(amendment.getProposedModulesJson()).thenReturn("[{\"code\":\"CSC201\"}]");

    service.enqueueProgrammeTransferApplied(transfer, target);
    service.enqueueRegistrationAmendmentApplied(amendment);

    ArgumentCaptor<StudentRecordsOutboxEvent> events =
        ArgumentCaptor.forClass(StudentRecordsOutboxEvent.class);
    verify(repository, times(2)).save(events.capture());
    assertEquals(
        List.of("STUDENT_PROGRAMME_TRANSFER_APPLIED", "STUDENT_REGISTRATION_AMENDMENT_APPLIED"),
        events.getAllValues().stream().map(StudentRecordsOutboxEvent::getRoutingKey).toList());
    assertEquals(
        target.getId(),
        UUID.fromString(
            (String) readMap(events.getAllValues().getFirst()).get("targetEnrolmentId")));
    assertEquals(
        2, ((Number) readMap(events.getAllValues().getLast()).get("amendmentNumber")).intValue());
  }

  @Test
  void deterministicEvents_shouldSkipExistingOutboxRows() {
    when(repository.existsById(any(UUID.class))).thenReturn(true);
    RegistrationSession registration = registration();
    StudentIdentityCard card = mock(StudentIdentityCard.class);
    when(card.getId()).thenReturn(UUID.randomUUID());
    when(card.getCardVersion()).thenReturn(1);

    service.enqueueFinancialClearanceRequested(registration);
    service.enqueueIdentityCardRequested(card);
    service.enqueueRegistrationActionNotification(registration, "Review the registration.");

    verify(repository, never()).save(any());
  }

  @Test
  void serializationFailure_shouldFailTheTransaction() throws JacksonException {
    ObjectMapper failingMapper = mock(ObjectMapper.class);
    when(failingMapper.writeValueAsString(any())).thenThrow(mock(JacksonException.class));
    StudentRecordsIntegrationOutboxService failingService =
        new StudentRecordsIntegrationOutboxService(
            repository, failingMapper, Clock.fixed(NOW, ZoneOffset.UTC));

    assertEquals(
        "Student Records integration event could not be serialized.",
        assertThrows(
                IllegalStateException.class,
                () ->
                    failingService.enqueueRegistrationActionNotification(
                        registration(), "Review the registration."))
            .getMessage());
  }

  private StudentRecordsOutboxEvent captureSingleEvent() {
    ArgumentCaptor<StudentRecordsOutboxEvent> event =
        ArgumentCaptor.forClass(StudentRecordsOutboxEvent.class);
    verify(repository).save(event.capture());
    return event.getValue();
  }

  @SuppressWarnings("unchecked")
  private Map<String, Object> readMap(StudentRecordsOutboxEvent event) {
    try {
      return objectMapper.readValue(event.getPayload(), Map.class);
    } catch (JacksonException exception) {
      throw new AssertionError("Outbox payload could not be read.", exception);
    }
  }

  private static RegistrationModule module(ModuleSelectionSource source, String code) {
    RegistrationModule module = mock(RegistrationModule.class);
    when(module.getModuleId()).thenReturn(UUID.randomUUID());
    when(module.getModuleCode()).thenReturn(code);
    when(module.getSelectionSource()).thenReturn(source);
    when(module.getCreditValue()).thenReturn(BigDecimal.valueOf(12));
    return module;
  }

  private static RegistrationSession registration() {
    RegistrationSession registration = mock(RegistrationSession.class);
    StudentProfile student = student();
    StudentProgrammeEnrolment enrolment = enrolment(student);
    when(registration.getId()).thenReturn(UUID.randomUUID());
    when(registration.getStudent()).thenReturn(student);
    when(registration.getProgrammeEnrolment()).thenReturn(enrolment);
    when(registration.getRegistrationNumber()).thenReturn("REG-2027-0001");
    when(registration.getAcademicPeriodId()).thenReturn(UUID.randomUUID());
    when(registration.getStatus()).thenReturn(RegistrationStatus.SUBMITTED);
    return registration;
  }

  private static StudentProgrammeEnrolment enrolment(StudentProfile student) {
    StudentProgrammeEnrolment enrolment = mock(StudentProgrammeEnrolment.class);
    when(enrolment.getId()).thenReturn(UUID.randomUUID());
    when(enrolment.getStudent()).thenReturn(student);
    when(enrolment.getProgrammeId()).thenReturn(UUID.randomUUID());
    when(enrolment.getProgrammeVersionId()).thenReturn(UUID.randomUUID());
    return enrolment;
  }

  private static StudentProfile student() {
    StudentProfile student = mock(StudentProfile.class);
    when(student.getId()).thenReturn(UUID.randomUUID());
    when(student.getUserId()).thenReturn(UUID.randomUUID());
    when(student.getStudentNumber()).thenReturn("R271234A");
    when(student.getFirstName()).thenReturn("Nyasha");
    when(student.getPrimaryEmail()).thenReturn("nyasha@example.test");
    return student;
  }
}
