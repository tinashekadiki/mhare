package zw.ac.uz.emhare.studentrecords.registration.amendment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.ObjectMapper;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProfile;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProgrammeEnrolment;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentType;
import zw.ac.uz.emhare.studentrecords.integration.StudentRecordsIntegrationOutboxService;
import zw.ac.uz.emhare.studentrecords.registration.AcademicRegistrationCatalogueClient;
import zw.ac.uz.emhare.studentrecords.registration.AcademicRegistrationCatalogueClient.RegistrationCatalogue;
import zw.ac.uz.emhare.studentrecords.registration.AcademicRegistrationCatalogueClient.RegistrationModuleOption;
import zw.ac.uz.emhare.studentrecords.registration.amendment.domain.model.RegistrationAmendment;
import zw.ac.uz.emhare.studentrecords.registration.amendment.infrastructure.persistence.RegistrationAmendmentRepository;
import zw.ac.uz.emhare.studentrecords.registration.capacity.ModuleCapacityService;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.ModuleSelectionSource;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationModule;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationSession;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationStatus;
import zw.ac.uz.emhare.studentrecords.registration.eligibility.RegistrationEligibilityService;
import zw.ac.uz.emhare.studentrecords.registration.eligibility.RegistrationEligibilityService.EligibilityValidation;
import zw.ac.uz.emhare.studentrecords.registration.governance.RegistrationWindowPolicyService;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationOverride;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationWindow;
import zw.ac.uz.emhare.studentrecords.registration.infrastructure.persistence.RegistrationModuleRepository;
import zw.ac.uz.emhare.studentrecords.registration.infrastructure.persistence.RegistrationSessionRepository;

/** Branch-level service behavior for governed registration amendments. @author Tinashe K */
class RegistrationAmendmentServiceBranchTest {
  private static final Instant NOW = Instant.parse("2026-09-02T08:00:00Z");

  private RegistrationAmendmentRepository amendments;
  private RegistrationSessionRepository sessions;
  private RegistrationModuleRepository modules;
  private AcademicRegistrationCatalogueClient catalogueClient;
  private RegistrationWindowPolicyService windows;
  private StudentRecordsIntegrationOutboxService outbox;
  private RegistrationAmendmentService service;
  private RegistrationSession registration;
  private RegistrationModuleOption compulsory;
  private RegistrationModuleOption oldElective;
  private RegistrationModuleOption newElective;
  private RegistrationModule currentCompulsory;
  private RegistrationModule currentOldElective;

  @BeforeEach
  void setUp() {
    amendments = mock(RegistrationAmendmentRepository.class);
    sessions = mock(RegistrationSessionRepository.class);
    modules = mock(RegistrationModuleRepository.class);
    catalogueClient = mock(AcademicRegistrationCatalogueClient.class);
    windows = mock(RegistrationWindowPolicyService.class);
    outbox = mock(StudentRecordsIntegrationOutboxService.class);
    registration = registration();
    compulsory = option("CSC101", "COMPULSORY", 1, null, null);
    oldElective = option("CSC102", "ELECTIVE", 2, null, null);
    newElective = option("CSC103", "ELECTIVE", 3, null, null);
    currentCompulsory =
        new RegistrationModule(registration, compulsory, ModuleSelectionSource.AUTO_COMPULSORY);
    currentOldElective =
        new RegistrationModule(registration, oldElective, ModuleSelectionSource.STAFF_ELECTIVE);
    persisted(currentCompulsory);
    persisted(currentOldElective);

    when(sessions.findByIdAndDeletedAtIsNull(registration.getId()))
        .thenReturn(Optional.of(registration));
    when(catalogueClient.getRegistrationCatalogue(any(), any(), anyInt()))
        .thenAnswer(invocation -> catalogue(registration, compulsory, oldElective, newElective));
    when(modules.findAllByRegistrationSessionIdOrderBySortOrderAsc(registration.getId()))
        .thenReturn(List.of(currentCompulsory, currentOldElective));
    when(windows.resolveForWindowType(any(), any())).thenReturn(Optional.empty());
    when(amendments.saveAndFlush(any(RegistrationAmendment.class)))
        .thenAnswer(
            invocation -> {
              RegistrationAmendment amendment = invocation.getArgument(0);
              persisted(amendment);
              return amendment;
            });
    service = service(new ObjectMapper());
  }

  @Test
  void rejectsIneligibleRegistrationsDuplicateRequestsAndInvalidModuleSets() {
    when(registration.getStatus()).thenReturn(RegistrationStatus.DRAFT);
    assertThatThrownBy(() -> request(Set.of(compulsory.curriculumModuleId())))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("confirmed registration");

    when(registration.getStatus()).thenReturn(RegistrationStatus.CONFIRMED);
    when(amendments.existsByRegistrationSessionIdAndStatusAndDeletedAtIsNull(
            registration.getId(), RegistrationAmendment.Status.REQUESTED))
        .thenReturn(true);
    assertThatThrownBy(() -> request(Set.of(compulsory.curriculumModuleId())))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("pending amendment");

    when(amendments.existsByRegistrationSessionIdAndStatusAndDeletedAtIsNull(
            registration.getId(), RegistrationAmendment.Status.REQUESTED))
        .thenReturn(false);
    assertThatThrownBy(() -> request(null)).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> request(Set.of())).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> request(Set.of(UUID.randomUUID())))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> request(Set.of(newElective.curriculumModuleId())))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("Compulsory Modules");
    verify(amendments, never()).saveAndFlush(any());
  }

  @Test
  void requiredAttemptsCannotBeDroppedAndAnAmendmentMustActuallyChangeModules() {
    RegistrationModule carry =
        new RegistrationModule(registration, oldElective, ModuleSelectionSource.CARRY);
    when(modules.findAllByRegistrationSessionIdOrderBySortOrderAsc(registration.getId()))
        .thenReturn(List.of(currentCompulsory, carry));
    assertThatThrownBy(
            () ->
                request(Set.of(compulsory.curriculumModuleId(), newElective.curriculumModuleId())))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("carry and repeat");

    RegistrationModule repeat =
        new RegistrationModule(registration, oldElective, ModuleSelectionSource.REPEAT);
    when(modules.findAllByRegistrationSessionIdOrderBySortOrderAsc(registration.getId()))
        .thenReturn(List.of(currentCompulsory, repeat));
    assertThatThrownBy(
            () ->
                request(Set.of(compulsory.curriculumModuleId(), newElective.curriculumModuleId())))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("carry and repeat");

    when(modules.findAllByRegistrationSessionIdOrderBySortOrderAsc(registration.getId()))
        .thenReturn(List.of(currentCompulsory, currentOldElective));
    assertThatThrownBy(
            () ->
                request(Set.of(compulsory.curriculumModuleId(), oldElective.curriculumModuleId())))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("change at least one");
  }

  @Test
  void openAddDropWindowAppliesValidatedChangesAndGovernsEachCapacityVariant() {
    RegistrationWindow addDropWindow = mock(RegistrationWindow.class);
    when(addDropWindow.getId()).thenReturn(UUID.randomUUID());
    when(windows.resolveForWindowType(any(), any())).thenReturn(Optional.of(addDropWindow));
    RegistrationEligibilityService eligibility = mock(RegistrationEligibilityService.class);
    when(eligibility.validate(any(), any(), any(), any(), any()))
        .thenReturn(new EligibilityValidation("{\"eligible\":true}", NOW));
    ModuleCapacityService capacity = mock(ModuleCapacityService.class);
    service.setRegistrationEligibilityService(eligibility);
    service.setModuleCapacityService(capacity);

    RegistrationModuleOption unrestricted = option("CSC103", "ELECTIVE", 3, null, null);
    RegistrationModuleOption limitedLegacy = option("CSC104", "ELECTIVE", 4, 12, null);
    RegistrationModuleOption limitedVersioned = option("CSC105", "ELECTIVE", 5, 20, 7L);
    RegistrationCatalogue updatedCatalogue =
        catalogue(
            registration, compulsory, oldElective, unrestricted, limitedLegacy, limitedVersioned);
    when(catalogueClient.getRegistrationCatalogue(any(), any(), anyInt()))
        .thenReturn(updatedCatalogue);

    RegistrationAmendmentSummary result =
        request(
            Set.of(
                compulsory.curriculumModuleId(),
                unrestricted.curriculumModuleId(),
                limitedLegacy.curriculumModuleId(),
                limitedVersioned.curriculumModuleId()));

    assertThat(result.status()).isEqualTo(RegistrationAmendment.Status.APPLIED);
    assertThat(result.approvalRequired()).isFalse();
    assertThat(result.eligibilityEvidenceJson()).contains("eligible");
    assertThat(result.registrationWindowId()).isEqualTo(addDropWindow.getId());
    verify(capacity).reserveAmendment(any(), any(), any(), any());
    verify(capacity).confirmAmendment(any());
    verify(capacity)
        .releaseDroppedModules(any(), any(), org.mockito.ArgumentMatchers.contains("amendment"));
    verify(modules).saveAll(any());
    verify(modules).saveAllAndFlush(any());
    verify(outbox).enqueueRegistrationAmendmentApplied(any());
  }

  @Test
  void rejectionReleasesReservationsAndMalformedSnapshotsFailClosed() {
    RegistrationAmendment rejected =
        amendment(
            "[{\"curriculumModuleId\":\"" + compulsory.curriculumModuleId() + "\"}]",
            "[{\"curriculumModuleId\":\"" + newElective.curriculumModuleId() + "\"}]");
    UUID rejectedId = rejected.getId();
    when(amendments.findById(rejectedId)).thenReturn(Optional.of(rejected));
    ModuleCapacityService capacity = mock(ModuleCapacityService.class);
    service.setModuleCapacityService(capacity);

    RegistrationAmendmentSummary result =
        service.decide(
            rejectedId, false, "Capacity evidence independently checked.", UUID.randomUUID());
    assertThat(result.status()).isEqualTo(RegistrationAmendment.Status.REJECTED);
    verify(capacity).releaseAmendment(rejected, "Registration amendment was rejected.");

    assertThatThrownBy(
            () ->
                service.decide(
                    UUID.randomUUID(), true, "Independent review completed.", UUID.randomUUID()))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("not found");

    RegistrationAmendment malformed = amendment("not-json", "not-json");
    when(amendments.findById(malformed.getId())).thenReturn(Optional.of(malformed));
    assertThatThrownBy(
            () ->
                service.decide(
                    malformed.getId(), true, "Independent review completed.", UUID.randomUUID()))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("snapshot is invalid");
  }

  @Test
  void listCapsPageSizeAndProjectsWindowAndOverrideEvidence() {
    RegistrationWindow window = mock(RegistrationWindow.class);
    RegistrationOverride override = mock(RegistrationOverride.class);
    when(window.getId()).thenReturn(UUID.randomUUID());
    when(override.getId()).thenReturn(UUID.randomUUID());
    RegistrationAmendment amendment =
        new RegistrationAmendment(
            registration,
            2,
            "Replace elective after timetable review.",
            "[]",
            "[]",
            window,
            override,
            true,
            UUID.randomUUID(),
            NOW);
    persisted(amendment);
    PageRequest cappedPage = PageRequest.of(1, 100);
    var reader = org.mockito.Mockito.mock(zw.ac.uz.emhare.common.persistence.RegisterReader.class);
    service.setRegisterReader(reader);
    when(reader.read(
            org.mockito.ArgumentMatchers.eq(RegistrationAmendment.class),
            org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.anyMap(),
            org.mockito.ArgumentMatchers.anyMap(),
            org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.anyMap(),
            org.mockito.ArgumentMatchers.eq(PageRequest.of(1, 100))))
        .thenReturn(new PageImpl<>(List.of(amendment), cappedPage, 101));

    RegistrationAmendmentSummary result =
        service.list(1, 100, java.util.Map.of()).getContent().getFirst();

    assertThat(result.registrationWindowId()).isEqualTo(window.getId());
    assertThat(result.registrationOverrideId()).isEqualTo(override.getId());
  }

  private RegistrationAmendmentSummary request(Set<UUID> proposedIds) {
    return service.request(
        registration.getId(),
        proposedIds,
        "Replace the elective after a complete academic review.",
        UUID.randomUUID());
  }

  private RegistrationAmendment amendment(String beforeJson, String proposedJson) {
    RegistrationAmendment amendment =
        new RegistrationAmendment(
            registration,
            1,
            "Replace elective after independent review.",
            beforeJson,
            proposedJson,
            null,
            null,
            true,
            UUID.randomUUID(),
            NOW);
    persisted(amendment);
    return amendment;
  }

  private RegistrationAmendmentService service(ObjectMapper mapper) {
    return new RegistrationAmendmentService(
        amendments,
        sessions,
        modules,
        catalogueClient,
        windows,
        outbox,
        mapper,
        Clock.fixed(NOW, ZoneOffset.UTC));
  }

  private RegistrationSession registration() {
    RegistrationSession value = mock(RegistrationSession.class);
    StudentProfile student = mock(StudentProfile.class);
    StudentProgrammeEnrolment enrolment = mock(StudentProgrammeEnrolment.class);
    when(value.getId()).thenReturn(UUID.randomUUID());
    when(value.getStatus()).thenReturn(RegistrationStatus.CONFIRMED);
    when(value.getRegistrationNumber()).thenReturn("R260001A");
    when(value.getAcademicPeriodId()).thenReturn(UUID.randomUUID());
    when(value.getProgrammeVersionId()).thenReturn(UUID.randomUUID());
    when(value.getProgrammePeriodNumber()).thenReturn(1);
    when(value.getProgrammeLevelId()).thenReturn(UUID.randomUUID());
    when(value.getOwningAcademicUnitId()).thenReturn(UUID.randomUUID());
    when(value.getStudent()).thenReturn(student);
    when(student.getStudentType()).thenReturn(StudentType.REGULAR);
    when(value.getProgrammeEnrolment()).thenReturn(enrolment);
    when(enrolment.getProgrammeId()).thenReturn(UUID.randomUUID());
    return value;
  }

  private RegistrationModuleOption option(
      String code, String type, int order, Integer capacityLimit, Long policyVersion) {
    return new RegistrationModuleOption(
        UUID.randomUUID(),
        UUID.randomUUID(),
        code,
        "Module " + code,
        type,
        new BigDecimal("12.00"),
        new BigDecimal("50.00"),
        order,
        List.of(),
        capacityLimit,
        "[]",
        policyVersion);
  }

  private RegistrationCatalogue catalogue(
      RegistrationSession session, RegistrationModuleOption... options) {
    return new RegistrationCatalogue(
        session.getAcademicPeriodId(),
        "2026-S1",
        "Semester 1",
        LocalDate.parse("2026-08-01"),
        LocalDate.parse("2026-12-31"),
        session.getProgrammeVersionId(),
        session.getProgrammeEnrolment().getProgrammeId(),
        "BSC",
        "Science",
        "2026",
        session.getOwningAcademicUnitId(),
        "SCI",
        "Faculty of Science",
        session.getProgrammeLevelId(),
        "UG",
        "Undergraduate",
        session.getProgrammePeriodNumber(),
        List.of(options));
  }

  private static void persisted(Object entity) {
    ReflectionTestUtils.setField(entity, "id", UUID.randomUUID());
  }
}
