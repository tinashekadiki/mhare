package zw.ac.uz.emhare.studentrecords.registration;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;
import zw.ac.uz.emhare.common.messaging.AcceptedOfferReadyForConversionEvent;
import zw.ac.uz.emhare.studentrecords.conversion.StudentSelfServiceService;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.ProgrammeEnrolmentStatus;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProfile;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProgrammeEnrolment;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentStatus;
import zw.ac.uz.emhare.studentrecords.conversion.infrastructure.persistence.StudentProfileRepository;
import zw.ac.uz.emhare.studentrecords.conversion.infrastructure.persistence.StudentProgrammeEnrolmentRepository;
import zw.ac.uz.emhare.studentrecords.integration.StudentRecordsIntegrationOutboxService;
import zw.ac.uz.emhare.studentrecords.registration.AcademicRegistrationCatalogueClient.RegistrationCatalogue;
import zw.ac.uz.emhare.studentrecords.registration.AcademicRegistrationCatalogueClient.RegistrationModuleOption;
import zw.ac.uz.emhare.studentrecords.registration.api.model.RegistrationRequests.CreateOwnRegistration;
import zw.ac.uz.emhare.studentrecords.registration.api.model.RegistrationRequests.CreateRegistration;
import zw.ac.uz.emhare.studentrecords.registration.attempt.ModuleAttemptRequirementService;
import zw.ac.uz.emhare.studentrecords.registration.capacity.ModuleCapacityService;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.*;
import zw.ac.uz.emhare.studentrecords.registration.eligibility.RegistrationEligibilityService;
import zw.ac.uz.emhare.studentrecords.registration.eligibility.RegistrationEligibilityService.EligibilityValidation;
import zw.ac.uz.emhare.studentrecords.registration.governance.RegistrationOverrideService;
import zw.ac.uz.emhare.studentrecords.registration.governance.RegistrationWindowPolicyService;
import zw.ac.uz.emhare.studentrecords.registration.governance.RegistrationWindowPolicyService.ResolvedRegistrationWindow;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationOverride;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationWindow;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationWindowType;
import zw.ac.uz.emhare.studentrecords.registration.infrastructure.persistence.*;

/**
 * @author Tinashe K
 */
class StudentRegistrationGovernanceTest {
  private static final Instant NOW = Instant.parse("2026-08-30T10:00:00Z");
  private final UUID actor = UUID.randomUUID(), periodId = UUID.randomUUID();
  private StudentProfileRepository students;
  private StudentProgrammeEnrolmentRepository enrolments;
  private RegistrationSessionRepository registrations;
  private RegistrationModuleRepository modules;
  private RegistrationStatusEventRepository events;
  private AcademicRegistrationCatalogueClient academic;
  private StudentRecordsIntegrationOutboxService outbox;
  private RegistrationWindowPolicyService windowPolicy;
  private RegistrationOverrideService overrides;
  private StudentRegistrationService service;
  private StudentProfile student;
  private StudentProgrammeEnrolment enrolment;
  private RegistrationSession registration;
  private RegistrationCatalogue catalogue;
  private RegistrationModuleOption compulsory, elective;

  @BeforeEach
  void setUp() {
    students = mock(StudentProfileRepository.class);
    enrolments = mock(StudentProgrammeEnrolmentRepository.class);
    registrations = mock(RegistrationSessionRepository.class);
    modules = mock(RegistrationModuleRepository.class);
    events = mock(RegistrationStatusEventRepository.class);
    academic = mock(AcademicRegistrationCatalogueClient.class);
    outbox = mock(StudentRecordsIntegrationOutboxService.class);
    windowPolicy = mock(RegistrationWindowPolicyService.class);
    overrides = mock(RegistrationOverrideService.class);
    RegistrationWindow activeWindow = mock(RegistrationWindow.class);
    when(activeWindow.getId()).thenReturn(UUID.randomUUID());
    when(activeWindow.getCode()).thenReturn("2026-NORMAL");
    when(activeWindow.getWindowType()).thenReturn(RegistrationWindowType.NORMAL);
    when(activeWindow.getOpensAt()).thenReturn(NOW.minusSeconds(3600));
    when(activeWindow.getClosesAt()).thenReturn(NOW.plusSeconds(3600));
    ResolvedRegistrationWindow resolvedWindow = new ResolvedRegistrationWindow(activeWindow, false);
    when(windowPolicy.resolve(any(), any())).thenReturn(Optional.of(resolvedWindow));
    when(windowPolicy.resolveExact(any(), any())).thenReturn(Optional.of(resolvedWindow));
    service =
        new StudentRegistrationService(
            students,
            enrolments,
            registrations,
            modules,
            events,
            academic,
            outbox,
            windowPolicy,
            overrides,
            Clock.fixed(NOW, ZoneOffset.UTC));
    AcceptedOfferReadyForConversionEvent offer = offer(actor);
    student = new StudentProfile("R260001", offer);
    persisted(student);
    student.activate(NOW);
    enrolment = new StudentProgrammeEnrolment(student, offer);
    persisted(enrolment);
    enrolment.activate(NOW);
    compulsory = module("CSC101", "COMPULSORY", 1, BigDecimal.valueOf(12));
    elective = module("CSC201", "ELECTIVE", 2, BigDecimal.valueOf(18));
    catalogue =
        catalogue(
            enrolment.getProgrammeVersionId(),
            enrolment.getProgrammeId(),
            List.of(compulsory, elective));
    registration =
        new RegistrationSession(
            student.getStudentNumber(),
            student,
            enrolment,
            catalogue,
            RegistrationType.NORMAL,
            NOW);
    persisted(registration);
    when(students.findByIdAndDeletedAtIsNull(student.getId())).thenReturn(Optional.of(student));
    when(students.findByUserIdAndDeletedAtIsNull(actor)).thenReturn(Optional.of(student));
    when(enrolments.findByIdAndDeletedAtIsNull(enrolment.getId()))
        .thenReturn(Optional.of(enrolment));
    when(registrations.findByIdAndDeletedAtIsNull(registration.getId()))
        .thenReturn(Optional.of(registration));
    when(registrations.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));
    when(academic.getRegistrationCatalogue(periodId, enrolment.getProgrammeVersionId(), 1))
        .thenAnswer(invocation -> catalogue);
    when(modules.findAllByRegistrationSessionIdOrderBySortOrderAsc(registration.getId()))
        .thenReturn(
            List.of(
                new RegistrationModule(
                    registration, compulsory, ModuleSelectionSource.AUTO_COMPULSORY)));
  }

  @Test
  void firstRegistrationAssignsTheApprovedVersionOnlyWhenTheDraftIsSaved() {
    ReflectionTestUtils.setField(enrolment, "programmeVersionId", null);
    when(academic.getRegistrationCatalogueForProgramme(periodId, enrolment.getProgrammeId(), 1))
        .thenReturn(catalogue);
    assertTrue(service.registrationAccessForUser(enrolment.getId(), periodId, 1, actor).allowed());
    assertNull(enrolment.getProgrammeVersionId());
    var result = service.create(command(Set.of()), actor);
    assertEquals(catalogue.programmeVersionId(), result.programmeVersionId());
    assertEquals(catalogue.programmeVersionId(), enrolment.getProgrammeVersionId());
    var order = inOrder(enrolments, registrations);
    order.verify(enrolments).saveAndFlush(enrolment);
    order.verify(registrations).saveAndFlush(any());
    assertThrows(
        IllegalStateException.class,
        () -> enrolment.assignRegistrationCurriculum(UUID.randomUUID()));
  }

  @Test
  void rejectsMissingOrMismatchedCurriculumBeforeBindingAnEnrolment() {
    ReflectionTestUtils.setField(enrolment, "programmeVersionId", null);
    when(academic.getRegistrationCatalogueForProgramme(periodId, enrolment.getProgrammeId(), 1))
        .thenReturn(catalogue(null, enrolment.getProgrammeId(), List.of(compulsory)))
        .thenReturn(catalogue(UUID.randomUUID(), UUID.randomUUID(), List.of(compulsory)))
        .thenThrow(new IllegalStateException("No approved curriculum"));
    for (int attempt = 0; attempt < 3; attempt++) {
      assertThrows(IllegalStateException.class, () -> service.create(command(Set.of()), actor));
    }
    assertNull(enrolment.getProgrammeVersionId());
    verify(enrolments, never()).saveAndFlush(any());
    verify(registrations, never()).saveAndFlush(any());
  }

  @Test
  void staffRegistrationUsesAuthoritativeCurriculumAndCapturesSelectionProvenance() {
    RegistrationSummary result =
        service.create(command(Set.of(elective.curriculumModuleId())), actor);
    assertEquals(RegistrationStatus.DRAFT, result.status());
    assertEquals("R260001", result.registrationNumber());
    assertEquals(new BigDecimal("30"), result.totalCredits());
    assertEquals(
        List.of(ModuleSelectionSource.AUTO_COMPULSORY, ModuleSelectionSource.STAFF_ELECTIVE),
        result.modules().stream()
            .map(RegistrationSummary.RegisteredModuleSummary::selectionSource)
            .toList());
    assertEquals(
        List.of(compulsory.curriculumModuleId(), elective.curriculumModuleId()),
        result.modules().stream()
            .map(RegistrationSummary.RegisteredModuleSummary::curriculumModuleId)
            .toList());
    verify(events).save(any(RegistrationStatusEvent.class));
    verifyNoInteractions(outbox);
  }

  @Test
  void studentRegistrationResolvesIdentityFromActorAndDoesNotSelectUnrequestedElectives() {
    RegistrationSummary result =
        service.createForUser(
            new CreateOwnRegistration(enrolment.getId(), periodId, 1, Set.of()), actor);
    assertEquals(student.getId(), result.studentId());
    assertEquals(1, result.modules().size());
    assertEquals(
        ModuleSelectionSource.AUTO_COMPULSORY, result.modules().getFirst().selectionSource());
    verify(students).findByUserIdAndDeletedAtIsNull(actor);
    verify(students, never()).findByIdAndDeletedAtIsNull(any());
  }

  @Test
  void registrationFailsClosedWithoutAnOpenWindowOrApprovedOverride() {
    when(windowPolicy.resolve(any(), any())).thenReturn(Optional.empty());
    when(overrides.findUsable(any(), any(), any(), any(), isNull())).thenReturn(Optional.empty());

    IllegalStateException exception =
        assertThrows(IllegalStateException.class, () -> service.create(command(Set.of()), actor));

    assertTrue(exception.getMessage().contains("No applicable registration window is open"));
    verify(registrations, never()).saveAndFlush(any());
  }

  @Test
  void lateRegistrationIncludesRequiredAttemptsAndRequestsPolicyDrivenFinancialClearance() {
    RegistrationWindow lateWindow = mock(RegistrationWindow.class);
    when(lateWindow.getId()).thenReturn(UUID.randomUUID());
    when(lateWindow.getWindowType()).thenReturn(RegistrationWindowType.LATE);
    when(windowPolicy.resolve(any(), any()))
        .thenReturn(Optional.of(new ResolvedRegistrationWindow(lateWindow, true)));
    ModuleAttemptRequirementService attempts = mock(ModuleAttemptRequirementService.class);
    RegistrationEligibilityService eligibility = mock(RegistrationEligibilityService.class);
    service.setModuleAttemptRequirementService(attempts);
    service.setRegistrationEligibilityService(eligibility);

    when(attempts.requiredSources(student.getId(), enrolment.getId(), periodId))
        .thenReturn(Map.of(UUID.randomUUID(), ModuleSelectionSource.REPEAT));
    assertThrows(IllegalStateException.class, () -> service.create(command(Set.of()), actor));

    when(attempts.requiredSources(student.getId(), enrolment.getId(), periodId))
        .thenReturn(Map.of(elective.curriculumModuleId(), ModuleSelectionSource.CARRY));
    when(eligibility.requiresFinancialClearance(lateWindow)).thenReturn(true);
    RegistrationSummary result = service.create(command(Set.of()), actor);

    assertEquals(RegistrationType.LATE, result.registrationType());
    assertEquals(2, result.modules().size());
    assertEquals(ModuleSelectionSource.CARRY, result.modules().get(1).selectionSource());
    assertEquals(1, result.financialClearanceRequestSequence());
    verify(outbox).enqueueFinancialClearanceRequested(any());
  }

  @Test
  void financialClearanceRefreshAndRegistrationAccessExposeEveryGovernedOutcome() {
    assertThrows(
        IllegalStateException.class, () -> service.refreshFinancialClearance(registration.getId()));
    registration.requestFinancialClearance(NOW.minusSeconds(60));
    RegistrationSummary refreshed = service.refreshFinancialClearance(registration.getId());
    assertEquals(2, refreshed.financialClearanceRequestSequence());

    RegistrationAccessSummary normal =
        service.registrationAccessForUser(enrolment.getId(), periodId, 1, actor);
    assertTrue(normal.allowed());
    assertEquals(RegistrationType.NORMAL, normal.registrationType());

    RegistrationWindow lateWindow = mock(RegistrationWindow.class);
    when(lateWindow.getId()).thenReturn(UUID.randomUUID());
    when(lateWindow.getCode()).thenReturn("2026-LATE");
    when(lateWindow.getClosesAt()).thenReturn(NOW.plusSeconds(300));
    when(windowPolicy.resolve(any(), any()))
        .thenReturn(Optional.of(new ResolvedRegistrationWindow(lateWindow, true)));
    RegistrationAccessSummary late =
        service.registrationAccessForUser(enrolment.getId(), periodId, 1, actor);
    assertEquals(RegistrationType.LATE, late.registrationType());
    assertTrue(late.explanation().contains("classified as late"));

    RegistrationOverride override = mock(RegistrationOverride.class);
    when(override.getId()).thenReturn(UUID.randomUUID());
    when(override.getValidUntil()).thenReturn(NOW.plusSeconds(600));
    when(windowPolicy.resolve(any(), any())).thenReturn(Optional.empty());
    when(overrides.findUsable(any(), any(), any(), any(), isNull()))
        .thenReturn(Optional.of(override));
    RegistrationAccessSummary exceptional =
        service.registrationAccessForUser(enrolment.getId(), periodId, 1, actor);
    assertTrue(exceptional.allowed());
    assertEquals(override.getId(), exceptional.overrideId());

    when(overrides.findUsable(any(), any(), any(), any(), isNull())).thenReturn(Optional.empty());
    assertFalse(service.registrationAccessForUser(enrolment.getId(), periodId, 1, actor).allowed());

    when(windowPolicy.resolve(any(), any()))
        .thenThrow(new IllegalStateException("Ambiguous registration windows."));
    RegistrationAccessSummary ambiguous =
        service.registrationAccessForUser(enrolment.getId(), periodId, 1, actor);
    assertFalse(ambiguous.allowed());
    assertEquals("Ambiguous registration windows.", ambiguous.explanation());
  }

  @Test
  void completionCoordinatesEligibilityAttemptAndCapacityPolicies() {
    RegistrationModuleOption capacityCompulsory =
        optionWithPolicy(compulsory, 25, null, BigDecimal.valueOf(50));
    RegistrationModuleOption unrestrictedElective =
        optionWithPolicy(elective, null, 7L, BigDecimal.valueOf(50));
    catalogue =
        catalogueWith(
            periodId,
            1,
            registration.getOwningAcademicUnitId(),
            registration.getProgrammeLevelId(),
            List.of(capacityCompulsory, unrestrictedElective));
    RegistrationModule compulsoryModule =
        new RegistrationModule(
            registration, capacityCompulsory, ModuleSelectionSource.AUTO_COMPULSORY);
    RegistrationModule electiveModule =
        new RegistrationModule(
            registration, unrestrictedElective, ModuleSelectionSource.STAFF_ELECTIVE);
    when(modules.findAllByRegistrationSessionIdOrderBySortOrderAsc(registration.getId()))
        .thenReturn(List.of(compulsoryModule, electiveModule));
    ModuleCapacityService capacity = mock(ModuleCapacityService.class);
    ModuleAttemptRequirementService attempts = mock(ModuleAttemptRequirementService.class);
    RegistrationEligibilityService eligibility = mock(RegistrationEligibilityService.class);
    when(eligibility.validate(any(), any(), any(), any(), any()))
        .thenReturn(new EligibilityValidation("{\"eligible\":true}", NOW));
    service.setModuleCapacityService(capacity);
    service.setModuleAttemptRequirementService(attempts);
    service.setRegistrationEligibilityService(eligibility);

    RegistrationSummary result =
        service.complete(registration.getId(), 0, "All governed checks passed.", actor);

    assertTrue(result.eligibilityEvidenceJson().contains("eligible"));
    verify(capacity)
        .project(
            periodId,
            capacityCompulsory.curriculumModuleId(),
            capacityCompulsory.moduleId(),
            25,
            "ACADEMIC_SETUP",
            0);
    verify(capacity).reserve(eq(registration), any(), eq(actor));
    verify(capacity).confirm(registration);
    verify(attempts).fulfill(eq(registration), any());
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "student-missing",
        "enrolment-missing",
        "wrong-student",
        "inactive-student",
        "inactive-enrolment",
        "duplicate",
        "wrong-programme",
        "wrong-version",
        "foreign-elective",
        "no-modules"
      })
  void invalidRegistrationCannotCreatePartialRecordsOrEvents(String failure) {
    Set<UUID> selected = Set.of();
    switch (failure) {
      case "student-missing" ->
          when(students.findByIdAndDeletedAtIsNull(student.getId())).thenReturn(Optional.empty());
      case "enrolment-missing" ->
          when(enrolments.findByIdAndDeletedAtIsNull(enrolment.getId()))
              .thenReturn(Optional.empty());
      case "wrong-student" -> {
        StudentProfile other = new StudentProfile("R260002", offer(UUID.randomUUID()));
        persisted(other);
        when(enrolments.findByIdAndDeletedAtIsNull(enrolment.getId()))
            .thenReturn(Optional.of(new StudentProgrammeEnrolment(other, offer(actor))));
      }
      case "inactive-student" -> {
        StudentProfile pending = new StudentProfile("R260003", offer(actor));
        when(students.findByIdAndDeletedAtIsNull(student.getId())).thenReturn(Optional.of(pending));
      }
      case "inactive-enrolment" ->
          when(enrolments.findByIdAndDeletedAtIsNull(enrolment.getId()))
              .thenReturn(Optional.of(new StudentProgrammeEnrolment(student, offer(actor))));
      case "duplicate" ->
          when(registrations.existsByStudentIdAndAcademicPeriodIdAndStatusNotAndDeletedAtIsNull(
                  student.getId(), periodId, RegistrationStatus.CANCELLED))
              .thenReturn(true);
      case "wrong-programme" ->
          catalogue =
              catalogue(enrolment.getProgrammeVersionId(), UUID.randomUUID(), List.of(compulsory));
      case "wrong-version" ->
          catalogue = catalogue(UUID.randomUUID(), enrolment.getProgrammeId(), List.of(compulsory));
      case "foreign-elective" -> selected = Set.of(UUID.randomUUID());
      case "no-modules" ->
          catalogue =
              catalogue(
                  enrolment.getProgrammeVersionId(), enrolment.getProgrammeId(), List.of(elective));
      default -> throw new AssertionError(failure);
    }
    CreateRegistration request = command(selected);
    RuntimeException exception =
        assertThrows(RuntimeException.class, () -> service.create(request, actor));
    String expectedMessage =
        switch (failure) {
          case "student-missing" -> "Student was not found.";
          case "enrolment-missing" -> "Student programme enrolment was not found.";
          case "wrong-student" -> "Programme enrolment does not belong to the selected student.";
          case "inactive-student" -> "Only an active student can start registration.";
          case "inactive-enrolment" -> "Only an active programme enrolment can be registered.";
          case "duplicate" -> "The student already has a registration for this academic period.";
          case "wrong-programme", "wrong-version" ->
              "Academic catalogue does not match the student's programme enrolment.";
          case "foreign-elective" ->
              "One or more selected electives are not in the approved curriculum period.";
          case "no-modules" -> "Registration must contain at least one approved curriculum Module.";
          default -> throw new AssertionError(failure);
        };
    assertEquals(expectedMessage, exception.getMessage());
    verify(registrations, never()).saveAndFlush(any());
    verifyNoInteractions(modules, events, outbox);
  }

  @Test
  void completionAutomaticallyConfirmsAndPublishesTheDownstreamAcademicRoster() {
    RegistrationSummary confirmed =
        service.complete(registration.getId(), 0, "Staff-assisted completion", actor);
    assertEquals(RegistrationStatus.CONFIRMED, confirmed.status());
    assertEquals(NOW, confirmed.submittedAt());
    assertNull(confirmed.academicApprovedAt());
    assertEquals(NOW, confirmed.confirmedAt());
    verify(outbox)
        .enqueueRegistrationConfirmed(
            eq(registration),
            argThat(
                list ->
                    list.size() == 1
                        && list.getFirst()
                            .getCurriculumModuleId()
                            .equals(compulsory.curriculumModuleId())));
    verify(events).save(any(RegistrationStatusEvent.class));
    verify(outbox)
        .enqueueRegistrationActionNotification(
            registration,
            "Registration for Semester one is complete and was confirmed automatically. No staff"
                + " approval is required.");
  }

  @Test
  void completionConsumesAnApprovedDeadlineOverrideWhenTheWindowIsClosed() {
    RegistrationOverride approvedOverride = mock(RegistrationOverride.class);
    UUID overrideId = UUID.randomUUID();
    when(approvedOverride.getId()).thenReturn(overrideId);
    when(windowPolicy.resolveExact(any(), any())).thenReturn(Optional.empty());
    when(overrides.findUsable(
            student.getId(),
            enrolment.getId(),
            periodId,
            RegistrationOverrideService.REGISTRATION_WINDOW_RULE,
            null))
        .thenReturn(Optional.of(approvedOverride));
    when(overrides.consume(
            overrideId, RegistrationOverrideService.REGISTRATION_WINDOW_RULE, null, actor))
        .thenReturn(approvedOverride);

    RegistrationSummary confirmed = service.completeForUser(registration.getId(), 0, actor);

    assertEquals(overrideId, confirmed.windowOverrideId());
    assertEquals(NOW, confirmed.completionPolicyCheckedAt());
    verify(overrides)
        .consume(overrideId, RegistrationOverrideService.REGISTRATION_WINDOW_RULE, null, actor);
  }

  @Test
  void studentCompletionIsAutomaticallyConfirmedAndRetriesDoNotRepublish() {
    RegistrationSummary first = service.completeForUser(registration.getId(), 0, actor);
    // A retried browser request still carries the version before the successful write.
    ReflectionTestUtils.setField(registration, "version", 1L);
    RegistrationSummary retry = service.completeForUser(registration.getId(), 0, actor);
    assertEquals(RegistrationStatus.CONFIRMED, first.status());
    assertTrue(first.automaticallyConfirmed());
    assertTrue(retry.automaticallyConfirmed());
    assertEquals(actor, registration.getConfirmedByUserId());
    assertNull(registration.getAcademicApprovedByUserId());
    verify(outbox, times(1)).enqueueRegistrationConfirmed(any(), any());
    verify(events, times(1)).save(any());
    verify(registrations, times(1)).saveAndFlush(any());
    verify(academic, times(1)).getRegistrationCatalogue(any(), any(), anyInt());
  }

  @ParameterizedTest
  @ValueSource(strings = {"SUBMITTED", "ACADEMIC_APPROVED"})
  void legacyPendingSessionsCompleteWithoutLosingHistoricalAcademicEvidence(String status) {
    Instant submittedAt = NOW.minusSeconds(600);
    ReflectionTestUtils.setField(registration, "status", RegistrationStatus.valueOf(status));
    ReflectionTestUtils.setField(registration, "submittedAt", submittedAt);
    if (status.equals("ACADEMIC_APPROVED")) {
      ReflectionTestUtils.setField(registration, "academicApprovedAt", NOW.minusSeconds(300));
      ReflectionTestUtils.setField(registration, "academicApprovedByUserId", actor);
    }
    Instant academicApprovedAt = registration.getAcademicApprovedAt();
    RegistrationSummary result = service.completeForUser(registration.getId(), 0, actor);
    assertEquals(RegistrationStatus.CONFIRMED, result.status());
    assertEquals(submittedAt, result.submittedAt());
    assertEquals(academicApprovedAt, result.academicApprovedAt());
    assertTrue(result.automaticallyConfirmed());
  }

  @ParameterizedTest
  @ValueSource(strings = {"REJECTED", "CANCELLED", "CONFIRMED"})
  void terminalOrHistoricallyConfirmedSessionsCannotBeCompletedAgain(String status) {
    ReflectionTestUtils.setField(registration, "status", RegistrationStatus.valueOf(status));
    assertThrows(
        IllegalStateException.class, () -> service.completeForUser(registration.getId(), 0, actor));
    verifyNoInteractions(events, outbox);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "inactive-student",
        "inactive-enrolment",
        "wrong-enrolment-student",
        "unavailable-catalogue",
        "changed-version",
        "changed-period",
        "changed-period-number",
        "changed-owning-unit",
        "changed-programme-level",
        "missing-compulsory",
        "foreign-module",
        "duplicate-module",
        "changed-module-id",
        "changed-module-type",
        "changed-credits",
        "changed-mark",
        "registered-null-mark",
        "current-null-mark"
      })
  void completionRevalidatesEligibilityAndCurriculumBeforeWriting(String failure) {
    switch (failure) {
      case "inactive-student" ->
          ReflectionTestUtils.setField(student, "status", StudentStatus.SUSPENDED);
      case "inactive-enrolment" ->
          ReflectionTestUtils.setField(enrolment, "status", ProgrammeEnrolmentStatus.WITHDRAWN);
      case "wrong-enrolment-student" -> {
        StudentProfile other = new StudentProfile("R260099", offer(UUID.randomUUID()));
        persisted(other);
        other.activate(NOW);
        ReflectionTestUtils.setField(enrolment, "student", other);
      }
      case "unavailable-catalogue" ->
          when(academic.getRegistrationCatalogue(any(), any(), anyInt()))
              .thenThrow(new IllegalStateException("Academic Setup unavailable"));
      case "changed-version" ->
          ReflectionTestUtils.setField(enrolment, "programmeVersionId", UUID.randomUUID());
      case "changed-period" ->
          catalogue =
              catalogueWith(
                  UUID.randomUUID(),
                  1,
                  registration.getOwningAcademicUnitId(),
                  registration.getProgrammeLevelId(),
                  List.of(compulsory, elective));
      case "changed-period-number" ->
          catalogue =
              catalogueWith(
                  periodId,
                  2,
                  registration.getOwningAcademicUnitId(),
                  registration.getProgrammeLevelId(),
                  List.of(compulsory, elective));
      case "changed-owning-unit" ->
          catalogue =
              catalogueWith(
                  periodId,
                  1,
                  UUID.randomUUID(),
                  registration.getProgrammeLevelId(),
                  List.of(compulsory, elective));
      case "changed-programme-level" ->
          catalogue =
              catalogueWith(
                  periodId,
                  1,
                  registration.getOwningAcademicUnitId(),
                  UUID.randomUUID(),
                  List.of(compulsory, elective));
      case "missing-compulsory" ->
          when(modules.findAllByRegistrationSessionIdOrderBySortOrderAsc(registration.getId()))
              .thenReturn(
                  List.of(
                      new RegistrationModule(
                          registration, elective, ModuleSelectionSource.STUDENT_ELECTIVE)));
      case "foreign-module" ->
          when(modules.findAllByRegistrationSessionIdOrderBySortOrderAsc(registration.getId()))
              .thenReturn(
                  List.of(
                      new RegistrationModule(
                          registration,
                          module("OTHER", "ELECTIVE", 1, BigDecimal.TEN),
                          ModuleSelectionSource.STUDENT_ELECTIVE)));
      case "duplicate-module" -> {
        RegistrationModule selected =
            new RegistrationModule(registration, compulsory, ModuleSelectionSource.AUTO_COMPULSORY);
        when(modules.findAllByRegistrationSessionIdOrderBySortOrderAsc(registration.getId()))
            .thenReturn(List.of(selected, selected));
      }
      case "changed-module-id" -> {
        RegistrationModule changed =
            new RegistrationModule(registration, compulsory, ModuleSelectionSource.AUTO_COMPULSORY);
        ReflectionTestUtils.setField(changed, "moduleId", UUID.randomUUID());
        when(modules.findAllByRegistrationSessionIdOrderBySortOrderAsc(registration.getId()))
            .thenReturn(List.of(changed));
      }
      case "changed-module-type" -> {
        RegistrationModule changed =
            new RegistrationModule(registration, compulsory, ModuleSelectionSource.AUTO_COMPULSORY);
        ReflectionTestUtils.setField(changed, "curriculumModuleType", "ELECTIVE");
        when(modules.findAllByRegistrationSessionIdOrderBySortOrderAsc(registration.getId()))
            .thenReturn(List.of(changed));
      }
      case "changed-credits" -> {
        RegistrationModule changed =
            new RegistrationModule(registration, compulsory, ModuleSelectionSource.AUTO_COMPULSORY);
        ReflectionTestUtils.setField(changed, "creditValue", BigDecimal.ONE);
        when(modules.findAllByRegistrationSessionIdOrderBySortOrderAsc(registration.getId()))
            .thenReturn(List.of(changed));
      }
      case "changed-mark" -> {
        RegistrationModule changed =
            new RegistrationModule(registration, compulsory, ModuleSelectionSource.AUTO_COMPULSORY);
        ReflectionTestUtils.setField(changed, "minimumMarkRequired", BigDecimal.ONE);
        when(modules.findAllByRegistrationSessionIdOrderBySortOrderAsc(registration.getId()))
            .thenReturn(List.of(changed));
      }
      case "registered-null-mark" -> {
        RegistrationModule changed =
            new RegistrationModule(registration, compulsory, ModuleSelectionSource.AUTO_COMPULSORY);
        ReflectionTestUtils.setField(changed, "minimumMarkRequired", null);
        when(modules.findAllByRegistrationSessionIdOrderBySortOrderAsc(registration.getId()))
            .thenReturn(List.of(changed));
      }
      case "current-null-mark" ->
          catalogue =
              catalogueWith(
                  periodId,
                  1,
                  registration.getOwningAcademicUnitId(),
                  registration.getProgrammeLevelId(),
                  List.of(optionWithPolicy(compulsory, null, null, null), elective));
      default -> throw new AssertionError(failure);
    }
    assertThrows(
        IllegalStateException.class, () -> service.completeForUser(registration.getId(), 0, actor));
    assertEquals(RegistrationStatus.DRAFT, registration.getStatus());
    assertNull(registration.getConfirmedAt());
    verifyNoInteractions(events, outbox);
    verify(registrations, never()).saveAndFlush(any());
  }

  @Test
  void completionRequiresModulesAndCannotLeaveAPartialState() {
    when(modules.findAllByRegistrationSessionIdOrderBySortOrderAsc(registration.getId()))
        .thenReturn(List.of());
    assertThrows(
        IllegalStateException.class, () -> service.completeForUser(registration.getId(), 0, actor));
    assertEquals(RegistrationStatus.DRAFT, registration.getStatus());
    verify(outbox, never()).enqueueRegistrationConfirmed(any(), any());
    verifyNoInteractions(events);
  }

  @Test
  void staleCompletionVersionsDoNotProduceAuditOrIntegrationWrites() {
    RegistrationStatus previousStatus = registration.getStatus();
    String previousReason = registration.getStatusReason();
    IllegalStateException error =
        assertThrows(
            IllegalStateException.class,
            () -> service.complete(registration.getId(), 99, "Staff-assisted completion", actor));
    assertEquals(
        "Registration was changed by another user. Refresh before retrying.", error.getMessage());
    assertEquals(previousStatus, registration.getStatus());
    assertEquals(previousReason, registration.getStatusReason());
    assertNull(registration.getConfirmedAt());
    verifyNoInteractions(events, outbox);
    verify(registrations, never()).saveAndFlush(any());
  }

  @Test
  void missingIdentitiesAndRegistrationsFailClosed() {
    when(students.findByUserIdAndDeletedAtIsNull(actor)).thenReturn(Optional.empty());
    assertThrows(
        IllegalArgumentException.class,
        () ->
            service.createForUser(
                new CreateOwnRegistration(enrolment.getId(), periodId, 1, Set.of()), actor));
    assertThrows(IllegalArgumentException.class, () -> service.studentIdForUser(actor));
    assertThrows(
        IllegalArgumentException.class,
        () -> service.complete(UUID.randomUUID(), 0, "Staff-assisted completion", actor));
    verifyNoInteractions(outbox, events);
  }

  @Test
  void authenticatedStudentCannotCompleteAnotherStudentsRegistration() {
    StudentProfile other = new StudentProfile("R260002", offer(actor));
    persisted(other);
    when(students.findByUserIdAndDeletedAtIsNull(actor)).thenReturn(Optional.of(other));
    assertThrows(
        IllegalArgumentException.class,
        () -> service.completeForUser(registration.getId(), 0, actor));
    assertEquals(RegistrationStatus.DRAFT, registration.getStatus());
    verifyNoInteractions(outbox, events);
  }

  @Test
  void registrationQueueUsesLinkedStudentIdentity() {
    assertEquals(student.getId(), service.studentIdForUser(actor));
  }

  @Test
  void selfServiceWorkspaceProjectsLinkedStudentAndEnrolmentWithoutCrossStudentLookup() {
    var reader = mock(zw.ac.uz.emhare.common.persistence.RegisterReader.class);
    when(reader.read(
            eq(StudentProgrammeEnrolment.class),
            anyString(),
            eq(java.util.Map.of("student", student.getId())),
            anyMap(),
            anyString(),
            anyMap(),
            any()))
        .thenReturn(new org.springframework.data.domain.PageImpl<>(List.of(enrolment)));
    var workspace =
        new StudentSelfServiceService(
                students,
                reader,
                mock(
                    zw.ac.uz.emhare.studentrecords.conversion.infrastructure.persistence
                        .StudentProgrammeEnrolmentRepository.class),
                mock(zw.ac.uz.emhare.studentrecords.integration.DocumentsReportingClient.class))
            .workspaceForUser(actor);
    assertEquals(student.getStudentNumber(), workspace.studentNumber());
    assertEquals(1, workspace.programmeEnrolments().size());
    assertEquals(1, workspace.programmeEnrolmentCount());
    assertEquals(1, workspace.activeProgrammeEnrolmentCount());
    assertEquals(workspace.programmeEnrolments().getFirst(), workspace.defaultProgrammeEnrolment());
    assertEquals(
        enrolment.getProgrammeVersionId(),
        workspace.programmeEnrolments().getFirst().programmeVersionId());
    when(students.findByUserIdAndDeletedAtIsNull(actor)).thenReturn(Optional.empty());
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new StudentSelfServiceService(
                    students,
                    reader,
                    mock(
                        zw.ac.uz.emhare.studentrecords.conversion.infrastructure.persistence
                            .StudentProgrammeEnrolmentRepository.class),
                    mock(zw.ac.uz.emhare.studentrecords.integration.DocumentsReportingClient.class))
                .workspaceForUser(actor));
  }

  private CreateRegistration command(Set<UUID> selected) {
    return new CreateRegistration(
        student.getId(), enrolment.getId(), periodId, 1, RegistrationType.NORMAL, selected);
  }

  private RegistrationCatalogue catalogue(
      UUID versionId, UUID programmeId, List<RegistrationModuleOption> options) {
    return new RegistrationCatalogue(
        periodId,
        "2026-S1",
        "Semester one",
        LocalDate.of(2026, 8, 1),
        LocalDate.of(2026, 12, 31),
        versionId,
        programmeId,
        "BSC",
        "Computing",
        "2026.1",
        UUID.randomUUID(),
        "SCI",
        "Science",
        UUID.randomUUID(),
        "UG",
        "Undergraduate",
        1,
        options);
  }

  private RegistrationCatalogue catalogueWith(
      UUID academicPeriodId,
      int periodNumber,
      UUID owningAcademicUnitId,
      UUID programmeLevelId,
      List<RegistrationModuleOption> options) {
    return new RegistrationCatalogue(
        academicPeriodId,
        "2026-S1",
        "Semester one",
        LocalDate.of(2026, 8, 1),
        LocalDate.of(2026, 12, 31),
        enrolment.getProgrammeVersionId(),
        enrolment.getProgrammeId(),
        "BSC",
        "Computing",
        "2026.1",
        owningAcademicUnitId,
        "SCI",
        "Science",
        programmeLevelId,
        "UG",
        "Undergraduate",
        periodNumber,
        options);
  }

  private RegistrationModuleOption optionWithPolicy(
      RegistrationModuleOption source,
      Integer capacityLimit,
      Long policyVersion,
      BigDecimal minimumMark) {
    return new RegistrationModuleOption(
        source.curriculumModuleId(),
        source.moduleId(),
        source.moduleCode(),
        source.moduleName(),
        source.moduleType(),
        source.creditValue(),
        minimumMark,
        source.sortOrder(),
        List.of(),
        capacityLimit,
        "[]",
        policyVersion);
  }

  private RegistrationModuleOption module(String code, String type, int order, BigDecimal credits) {
    return new RegistrationModuleOption(
        UUID.randomUUID(),
        UUID.randomUUID(),
        code,
        code + " module",
        type,
        credits,
        BigDecimal.valueOf(50),
        order);
  }

  private static void persisted(Object entity) {
    ReflectionTestUtils.setField(entity, "id", UUID.randomUUID());
  }

  private static AcceptedOfferReadyForConversionEvent offer(UUID userId) {
    return new AcceptedOfferReadyForConversionEvent(
        UUID.randomUUID(),
        AcceptedOfferReadyForConversionEvent.CURRENT_SCHEMA_VERSION,
        NOW,
        UUID.randomUUID(),
        "APP-2026-1",
        UUID.randomUUID(),
        "OFR-2026-1",
        UUID.randomUUID(),
        userId,
        "APL-2026-1",
        "LOCAL",
        "Tariro",
        "Moyo",
        "tariro@example.test",
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        "BSC",
        "Computing",
        UUID.randomUUID(),
        LocalDate.of(2026, 8, 1));
  }
}
