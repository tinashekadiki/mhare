package zw.ac.uz.emhare.studentrecords.registration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProfile;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProgrammeEnrolment;
import zw.ac.uz.emhare.studentrecords.conversion.infrastructure.persistence.StudentProfileRepository;
import zw.ac.uz.emhare.studentrecords.conversion.infrastructure.persistence.StudentProgrammeEnrolmentRepository;
import zw.ac.uz.emhare.studentrecords.integration.StudentRecordsIntegrationOutboxService;
import zw.ac.uz.emhare.studentrecords.registration.AcademicRegistrationCatalogueClient.RegistrationCatalogue;
import zw.ac.uz.emhare.studentrecords.registration.AcademicRegistrationCatalogueClient.RegistrationModuleOption;
import zw.ac.uz.emhare.studentrecords.registration.api.model.RegistrationRequests.CreateOwnRegistration;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.ModuleSelectionSource;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationModule;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationSession;
import zw.ac.uz.emhare.studentrecords.registration.governance.RegistrationOverrideService;
import zw.ac.uz.emhare.studentrecords.registration.governance.RegistrationWindowPolicyService;
import zw.ac.uz.emhare.studentrecords.registration.governance.RegistrationWindowPolicyService.ResolvedRegistrationWindow;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationWindow;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationWindowType;
import zw.ac.uz.emhare.studentrecords.registration.infrastructure.persistence.RegistrationModuleRepository;
import zw.ac.uz.emhare.studentrecords.registration.infrastructure.persistence.RegistrationSessionRepository;
import zw.ac.uz.emhare.studentrecords.registration.infrastructure.persistence.RegistrationStatusEventRepository;

/**
 * @author Tinashe K
 */
class StudentRegistrationSelfServiceTest {

  private StudentProfileRepository studentRepository;
  private StudentProgrammeEnrolmentRepository programmeEnrolmentRepository;
  private RegistrationSessionRepository registrationSessionRepository;
  private RegistrationModuleRepository registrationModuleRepository;
  private RegistrationStatusEventRepository statusEventRepository;
  private AcademicRegistrationCatalogueClient academicCatalogueClient;
  private StudentRecordsIntegrationOutboxService outboxService;
  private RegistrationWindowPolicyService windowPolicyService;
  private RegistrationOverrideService overrideService;
  private StudentRegistrationService registrationService;

  @BeforeEach
  void setUp() {
    studentRepository = mock(StudentProfileRepository.class);
    programmeEnrolmentRepository = mock(StudentProgrammeEnrolmentRepository.class);
    registrationSessionRepository = mock(RegistrationSessionRepository.class);
    registrationModuleRepository = mock(RegistrationModuleRepository.class);
    statusEventRepository = mock(RegistrationStatusEventRepository.class);
    academicCatalogueClient = mock(AcademicRegistrationCatalogueClient.class);
    outboxService = mock(StudentRecordsIntegrationOutboxService.class);
    windowPolicyService = mock(RegistrationWindowPolicyService.class);
    overrideService = mock(RegistrationOverrideService.class);
    RegistrationWindow activeWindow = mock(RegistrationWindow.class);
    when(activeWindow.getId()).thenReturn(UUID.randomUUID());
    when(activeWindow.getCode()).thenReturn("2027-NORMAL");
    when(activeWindow.getWindowType()).thenReturn(RegistrationWindowType.NORMAL);
    when(activeWindow.getOpensAt()).thenReturn(Instant.parse("2027-01-01T00:00:00Z"));
    when(activeWindow.getClosesAt()).thenReturn(Instant.parse("2027-02-01T00:00:00Z"));
    ResolvedRegistrationWindow resolvedWindow = new ResolvedRegistrationWindow(activeWindow, false);
    when(windowPolicyService.resolve(any(), any())).thenReturn(Optional.of(resolvedWindow));
    when(windowPolicyService.resolveExact(any(), any())).thenReturn(Optional.of(resolvedWindow));
    registrationService =
        new StudentRegistrationService(
            studentRepository,
            programmeEnrolmentRepository,
            registrationSessionRepository,
            registrationModuleRepository,
            statusEventRepository,
            academicCatalogueClient,
            outboxService,
            windowPolicyService,
            overrideService,
            Clock.fixed(Instant.parse("2027-01-05T09:00:00Z"), ZoneOffset.UTC));
  }

  @Test
  void studentElectiveSelectionIsRecordedWithoutAcceptingAStudentIdFromTheClient() {
    UUID actorUserId = UUID.randomUUID();
    UUID studentId = UUID.randomUUID();
    UUID enrolmentId = UUID.randomUUID();
    UUID programmeId = UUID.randomUUID();
    UUID programmeVersionId = UUID.randomUUID();
    UUID academicPeriodId = UUID.randomUUID();
    UUID compulsoryCurriculumModuleId = UUID.randomUUID();
    UUID electiveCurriculumModuleId = UUID.randomUUID();
    StudentProfile student = mock(StudentProfile.class);
    StudentProgrammeEnrolment enrolment = mock(StudentProgrammeEnrolment.class);
    when(student.getId()).thenReturn(studentId);
    when(student.isActive()).thenReturn(true);
    when(student.getStudentNumber()).thenReturn("STU-2027-0000123");
    when(student.getFirstName()).thenReturn("Rudo");
    when(student.getLastName()).thenReturn("Moyo");
    when(enrolment.getId()).thenReturn(enrolmentId);
    when(enrolment.getStudent()).thenReturn(student);
    when(enrolment.isActive()).thenReturn(true);
    when(enrolment.getProgrammeId()).thenReturn(programmeId);
    when(enrolment.getProgrammeVersionId()).thenReturn(programmeVersionId);
    when(enrolment.getProgrammeCode()).thenReturn("HCS");
    when(enrolment.getProgrammeName()).thenReturn("Honours Biology");
    when(studentRepository.findByUserIdAndDeletedAtIsNull(actorUserId))
        .thenReturn(Optional.of(student));
    when(programmeEnrolmentRepository.findByIdAndDeletedAtIsNull(enrolmentId))
        .thenReturn(Optional.of(enrolment));
    when(registrationSessionRepository.saveAndFlush(any(RegistrationSession.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    when(registrationModuleRepository.saveAll(any()))
        .thenAnswer(invocation -> invocation.getArgument(0));
    when(academicCatalogueClient.getRegistrationCatalogue(academicPeriodId, programmeVersionId, 4))
        .thenReturn(
            new RegistrationCatalogue(
                academicPeriodId,
                "2027-S2",
                "Semester 2",
                LocalDate.of(2027, 7, 10),
                LocalDate.of(2027, 11, 30),
                programmeVersionId,
                programmeId,
                "HCS",
                "Honours Biology",
                "2027.1",
                UUID.randomUUID(),
                "SCI",
                "Faculty of Science",
                UUID.randomUUID(),
                "UG",
                "Undergraduate",
                4,
                List.of(
                    module(compulsoryCurriculumModuleId, "BIO201", "Cell Biology", "COMPULSORY", 1),
                    module(electiveCurriculumModuleId, "BIO221", "Plant Ecology", "ELECTIVE", 2))));

    registrationService.createForUser(
        new CreateOwnRegistration(
            enrolmentId, academicPeriodId, 4, Set.of(electiveCurriculumModuleId)),
        actorUserId);

    ArgumentCaptor<RegistrationSession> registrationCaptor =
        ArgumentCaptor.forClass(RegistrationSession.class);
    verify(registrationSessionRepository).saveAndFlush(registrationCaptor.capture());
    assertEquals(student.getStudentNumber(), registrationCaptor.getValue().getRegistrationNumber());

    @SuppressWarnings("unchecked")
    ArgumentCaptor<Iterable<RegistrationModule>> modulesCaptor =
        ArgumentCaptor.forClass(Iterable.class);
    verify(registrationModuleRepository).saveAll(modulesCaptor.capture());
    List<RegistrationModule> registeredModules =
        ((List<RegistrationModule>) modulesCaptor.getValue());
    assertEquals(
        List.of(ModuleSelectionSource.AUTO_COMPULSORY, ModuleSelectionSource.STUDENT_ELECTIVE),
        registeredModules.stream().map(RegistrationModule::getSelectionSource).toList());
  }

  @Test
  void studentCannotCompleteAnotherStudentsRegistration() {
    UUID actorUserId = UUID.randomUUID();
    UUID registrationId = UUID.randomUUID();
    StudentProfile authenticatedStudent = mock(StudentProfile.class);
    StudentProfile registrationOwner = mock(StudentProfile.class);
    RegistrationSession registration = mock(RegistrationSession.class);
    when(authenticatedStudent.getId()).thenReturn(UUID.randomUUID());
    when(registrationOwner.getId()).thenReturn(UUID.randomUUID());
    when(registration.getStudent()).thenReturn(registrationOwner);
    when(registrationSessionRepository.findByIdAndDeletedAtIsNull(registrationId))
        .thenReturn(Optional.of(registration));
    when(studentRepository.findByUserIdAndDeletedAtIsNull(actorUserId))
        .thenReturn(Optional.of(authenticatedStudent));

    IllegalArgumentException exception =
        assertThrows(
            IllegalArgumentException.class,
            () -> registrationService.completeForUser(registrationId, 0, actorUserId));

    assertEquals(
        "Registration does not belong to the authenticated student.", exception.getMessage());
  }

  private RegistrationModuleOption module(
      UUID curriculumModuleId,
      String moduleCode,
      String moduleName,
      String moduleType,
      int sortOrder) {
    return new RegistrationModuleOption(
        curriculumModuleId,
        UUID.randomUUID(),
        moduleCode,
        moduleName,
        moduleType,
        BigDecimal.valueOf(12),
        BigDecimal.valueOf(50),
        sortOrder);
  }
}
