package zw.ac.uz.emhare.studentrecords.registration.amendment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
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
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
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
import zw.ac.uz.emhare.studentrecords.registration.domain.model.ModuleSelectionSource;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationModule;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationSession;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationStatus;
import zw.ac.uz.emhare.studentrecords.registration.governance.RegistrationWindowPolicyService;
import zw.ac.uz.emhare.studentrecords.registration.infrastructure.persistence.RegistrationModuleRepository;
import zw.ac.uz.emhare.studentrecords.registration.infrastructure.persistence.RegistrationSessionRepository;

/**
 * Applied amendments mutate the current Module set while preserving soft-deleted history. @author
 * Tinashe K
 */
class RegistrationAmendmentServiceTest {
  private static final Instant NOW = Instant.parse("2026-09-02T08:00:00Z");

  @Test
  void independentApprovalDropsAndAddsModulesFromTheImmutableSnapshot() {
    var amendments = mock(RegistrationAmendmentRepository.class);
    var sessions = mock(RegistrationSessionRepository.class);
    var modules = mock(RegistrationModuleRepository.class);
    var catalogueClient = mock(AcademicRegistrationCatalogueClient.class);
    var windows = mock(RegistrationWindowPolicyService.class);
    var outbox = mock(StudentRecordsIntegrationOutboxService.class);
    RegistrationSession registration = registration();
    UUID registrationId = registration.getId();
    RegistrationModuleOption compulsory = option("CSC101", "COMPULSORY", 1);
    RegistrationModuleOption oldElective = option("CSC102", "ELECTIVE", 2);
    RegistrationModuleOption newElective = option("CSC103", "ELECTIVE", 3);
    RegistrationModule currentCompulsory =
        new RegistrationModule(registration, compulsory, ModuleSelectionSource.AUTO_COMPULSORY);
    RegistrationModule currentOldElective =
        new RegistrationModule(registration, oldElective, ModuleSelectionSource.STAFF_ELECTIVE);
    ReflectionTestUtils.setField(currentCompulsory, "id", UUID.randomUUID());
    ReflectionTestUtils.setField(currentOldElective, "id", UUID.randomUUID());
    RegistrationCatalogue catalogue = catalogue(registration, compulsory, oldElective, newElective);
    when(sessions.findByIdAndDeletedAtIsNull(registrationId)).thenReturn(Optional.of(registration));
    when(amendments.existsByRegistrationSessionIdAndStatusAndDeletedAtIsNull(
            registrationId, RegistrationAmendment.Status.REQUESTED))
        .thenReturn(false);
    when(catalogueClient.getRegistrationCatalogue(any(), any(), any(Integer.class)))
        .thenReturn(catalogue);
    when(modules.findAllByRegistrationSessionIdOrderBySortOrderAsc(registrationId))
        .thenReturn(List.of(currentCompulsory, currentOldElective));
    when(windows.resolveForWindowType(any(), any())).thenReturn(Optional.empty());
    when(amendments.countByRegistrationSessionIdAndDeletedAtIsNull(registrationId)).thenReturn(0L);
    UUID amendmentId = UUID.randomUUID();
    when(amendments.saveAndFlush(any(RegistrationAmendment.class)))
        .thenAnswer(
            invocation -> {
              RegistrationAmendment amendment = invocation.getArgument(0);
              ReflectionTestUtils.setField(amendment, "id", amendmentId);
              return amendment;
            });
    RegistrationAmendmentService service =
        new RegistrationAmendmentService(
            amendments,
            sessions,
            modules,
            catalogueClient,
            windows,
            outbox,
            new ObjectMapper(),
            Clock.fixed(NOW, ZoneOffset.UTC));
    UUID requester = UUID.randomUUID();
    service.request(
        registrationId,
        Set.of(compulsory.curriculumModuleId(), newElective.curriculumModuleId()),
        "Replace the elective with the approved alternative.",
        requester);
    ArgumentCaptor<RegistrationAmendment> requested =
        ArgumentCaptor.forClass(RegistrationAmendment.class);
    verify(amendments).saveAndFlush(requested.capture());
    when(amendments.findById(amendmentId)).thenReturn(Optional.of(requested.getValue()));
    UUID checker = UUID.randomUUID();

    service.decide(amendmentId, true, "Curriculum and student evidence verified.", checker);

    assertThat(currentOldElective.isDeleted()).isTrue();
    ArgumentCaptor<List<RegistrationModule>> added = ArgumentCaptor.forClass(List.class);
    verify(modules).saveAllAndFlush(added.capture());
    assertThat(added.getValue())
        .singleElement()
        .satisfies(
            module -> {
              assertThat(module.getCurriculumModuleId())
                  .isEqualTo(newElective.curriculumModuleId());
              assertThat(module.getSelectionSource())
                  .isEqualTo(ModuleSelectionSource.STAFF_ELECTIVE);
            });
    verify(outbox).enqueueRegistrationAmendmentApplied(requested.getValue());
  }

  private RegistrationSession registration() {
    RegistrationSession registration = mock(RegistrationSession.class);
    StudentProfile student = mock(StudentProfile.class);
    StudentProgrammeEnrolment enrolment = mock(StudentProgrammeEnrolment.class);
    UUID registrationId = UUID.randomUUID();
    when(registration.getId()).thenReturn(registrationId);
    when(registration.getStatus()).thenReturn(RegistrationStatus.CONFIRMED);
    when(registration.getRegistrationNumber()).thenReturn("R260001A");
    when(registration.getAcademicPeriodId()).thenReturn(UUID.randomUUID());
    when(registration.getProgrammeVersionId()).thenReturn(UUID.randomUUID());
    when(registration.getProgrammePeriodNumber()).thenReturn(1);
    when(registration.getProgrammeLevelId()).thenReturn(UUID.randomUUID());
    when(registration.getOwningAcademicUnitId()).thenReturn(UUID.randomUUID());
    when(registration.getStudent()).thenReturn(student);
    when(student.getStudentType()).thenReturn(StudentType.REGULAR);
    when(registration.getProgrammeEnrolment()).thenReturn(enrolment);
    when(enrolment.getProgrammeId()).thenReturn(UUID.randomUUID());
    return registration;
  }

  private RegistrationModuleOption option(String code, String type, int order) {
    return new RegistrationModuleOption(
        UUID.randomUUID(),
        UUID.randomUUID(),
        code,
        "Module " + code,
        type,
        new BigDecimal("12.00"),
        new BigDecimal("50.00"),
        order);
  }

  private RegistrationCatalogue catalogue(
      RegistrationSession registration, RegistrationModuleOption... options) {
    return new RegistrationCatalogue(
        registration.getAcademicPeriodId(),
        "2026-S1",
        "Semester 1",
        LocalDate.parse("2026-08-01"),
        LocalDate.parse("2026-12-31"),
        registration.getProgrammeVersionId(),
        registration.getProgrammeEnrolment().getProgrammeId(),
        "BSC",
        "Science",
        "2026",
        registration.getOwningAcademicUnitId(),
        "SCI",
        "Faculty of Science",
        registration.getProgrammeLevelId(),
        "UG",
        "Undergraduate",
        registration.getProgrammePeriodNumber(),
        List.of(options));
  }
}
