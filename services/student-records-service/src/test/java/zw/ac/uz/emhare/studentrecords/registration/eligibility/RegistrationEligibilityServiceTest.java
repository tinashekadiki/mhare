package zw.ac.uz.emhare.studentrecords.registration.eligibility;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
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
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProfile;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProgrammeEnrolment;
import zw.ac.uz.emhare.studentrecords.registration.AcademicRegistrationCatalogueClient.RegistrationCatalogue;
import zw.ac.uz.emhare.studentrecords.registration.AcademicRegistrationCatalogueClient.RegistrationModuleOption;
import zw.ac.uz.emhare.studentrecords.registration.AcademicRegistrationCatalogueClient.RegistrationModuleRequirement;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationModule;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationSession;
import zw.ac.uz.emhare.studentrecords.registration.governance.RegistrationOverrideService;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationOverride;

/**
 * @author Tinashe K
 */
class RegistrationEligibilityServiceTest {
  private static final Instant NOW = Instant.parse("2026-08-30T10:00:00Z");

  @Test
  void failsClosedWhenPublishedPrerequisiteEvidenceIsMissing() {
    RegistrationEligibilityProjectionService projections =
        mock(RegistrationEligibilityProjectionService.class);
    RegistrationOverrideService overrides = mock(RegistrationOverrideService.class);
    RegistrationEligibilityService service = service(projections, overrides);
    Fixture fixture = fixture("[]");
    when(projections.passedResults(fixture.studentId(), fixture.requiredModuleId()))
        .thenReturn(List.of());
    when(overrides.findUsable(any(), any(), any(), any(), any())).thenReturn(Optional.empty());

    IllegalStateException failure =
        assertThrows(
            IllegalStateException.class,
            () ->
                service.validate(
                    fixture.registration(),
                    List.of(fixture.module()),
                    fixture.catalogue(),
                    null,
                    UUID.randomUUID()));

    assertTrue(failure.getMessage().contains("requires a passed result"));
    assertTrue(failure.getMessage().contains("PREREQUISITE override"));
  }

  @Test
  void consumesAnIndependentScopedOverrideAndRetainsItInEvidence() {
    RegistrationEligibilityProjectionService projections =
        mock(RegistrationEligibilityProjectionService.class);
    RegistrationOverrideService overrides = mock(RegistrationOverrideService.class);
    RegistrationEligibilityService service = service(projections, overrides);
    Fixture fixture = fixture("[]");
    UUID actor = UUID.randomUUID();
    UUID overrideId = UUID.randomUUID();
    RegistrationOverride override = mock(RegistrationOverride.class);
    when(override.getId()).thenReturn(overrideId);
    when(projections.passedResults(fixture.studentId(), fixture.requiredModuleId()))
        .thenReturn(List.of());
    when(overrides.findUsable(
            fixture.studentId(),
            fixture.enrolmentId(),
            fixture.periodId(),
            RegistrationEligibilityService.PREREQUISITE_RULE,
            fixture.moduleId()))
        .thenReturn(Optional.of(override));
    when(overrides.consume(
            overrideId,
            RegistrationEligibilityService.PREREQUISITE_RULE,
            fixture.moduleId(),
            actor))
        .thenReturn(override);

    var validation =
        service.validate(
            fixture.registration(), List.of(fixture.module()), fixture.catalogue(), null, actor);

    assertTrue(validation.evidenceJson().contains("OVERRIDDEN:" + overrideId));
    verify(overrides)
        .consume(
            overrideId,
            RegistrationEligibilityService.PREREQUISITE_RULE,
            fixture.moduleId(),
            actor);
  }

  @Test
  void failsClosedOnAnOverlappingPublishedTimetable() {
    RegistrationEligibilityProjectionService projections =
        mock(RegistrationEligibilityProjectionService.class);
    RegistrationOverrideService overrides = mock(RegistrationOverrideService.class);
    RegistrationEligibilityService service = service(projections, overrides);
    Fixture first =
        fixture("[{\"dayOfWeek\":\"MONDAY\",\"startsAt\":\"08:00\",\"endsAt\":\"10:00\"}]");
    RegistrationModule secondModule = mock(RegistrationModule.class);
    UUID secondRegistrationModuleId = UUID.randomUUID();
    UUID secondCurriculumId = UUID.randomUUID();
    UUID secondModuleId = UUID.randomUUID();
    when(secondModule.getId()).thenReturn(secondRegistrationModuleId);
    when(secondModule.getCurriculumModuleId()).thenReturn(secondCurriculumId);
    when(secondModule.getModuleId()).thenReturn(secondModuleId);
    when(secondModule.getModuleCode()).thenReturn("CSC202");
    when(secondModule.getCreditValue()).thenReturn(BigDecimal.valueOf(12));
    RegistrationModuleOption secondOption =
        new RegistrationModuleOption(
            secondCurriculumId,
            secondModuleId,
            "CSC202",
            "Systems",
            "ELECTIVE",
            BigDecimal.valueOf(12),
            BigDecimal.valueOf(50),
            2,
            List.of(),
            null,
            "[{\"dayOfWeek\":\"MONDAY\",\"startsAt\":\"09:00\",\"endsAt\":\"11:00\"}]",
            null);
    RegistrationCatalogue catalogue =
        withModules(first.catalogue(), List.of(first.option(), secondOption));
    var passedResult =
        mock(
            zw.ac.uz.emhare.studentrecords.registration.eligibility.domain.model
                .StudentModuleResultProjection.class);
    when(passedResult.isPassed()).thenReturn(true);
    when(passedResult.getMark()).thenReturn(BigDecimal.valueOf(60));
    when(projections.passedResults(first.studentId(), first.requiredModuleId()))
        .thenReturn(List.of(passedResult));
    when(overrides.findUsable(any(), any(), any(), any(), any())).thenReturn(Optional.empty());

    IllegalStateException failure =
        assertThrows(
            IllegalStateException.class,
            () ->
                service.validate(
                    first.registration(),
                    List.of(first.module(), secondModule),
                    catalogue,
                    null,
                    UUID.randomUUID()));

    assertTrue(failure.getMessage().contains("overlapping timetable slot"));
  }

  private RegistrationEligibilityService service(
      RegistrationEligibilityProjectionService projections, RegistrationOverrideService overrides) {
    return new RegistrationEligibilityService(
        projections, overrides, new ObjectMapper(), Clock.fixed(NOW, ZoneOffset.UTC));
  }

  private Fixture fixture(String timetableSlotsJson) {
    UUID studentId = UUID.randomUUID();
    UUID enrolmentId = UUID.randomUUID();
    UUID periodId = UUID.randomUUID();
    UUID programmeVersionId = UUID.randomUUID();
    UUID programmeId = UUID.randomUUID();
    UUID curriculumId = UUID.randomUUID();
    UUID moduleId = UUID.randomUUID();
    UUID requiredCurriculumId = UUID.randomUUID();
    UUID requiredModuleId = UUID.randomUUID();
    RegistrationSession registration = mock(RegistrationSession.class);
    StudentProfile student = mock(StudentProfile.class);
    StudentProgrammeEnrolment enrolment = mock(StudentProgrammeEnrolment.class);
    when(student.getId()).thenReturn(studentId);
    when(enrolment.getId()).thenReturn(enrolmentId);
    when(registration.getStudent()).thenReturn(student);
    when(registration.getProgrammeEnrolment()).thenReturn(enrolment);
    when(registration.getAcademicPeriodId()).thenReturn(periodId);
    when(registration.getProgrammePeriodNumber()).thenReturn(1);
    RegistrationModule module = mock(RegistrationModule.class);
    when(module.getId()).thenReturn(UUID.randomUUID());
    when(module.getCurriculumModuleId()).thenReturn(curriculumId);
    when(module.getModuleId()).thenReturn(moduleId);
    when(module.getModuleCode()).thenReturn("CSC201");
    when(module.getCreditValue()).thenReturn(BigDecimal.valueOf(12));
    RegistrationModuleOption option =
        new RegistrationModuleOption(
            curriculumId,
            moduleId,
            "CSC201",
            "Algorithms",
            "COMPULSORY",
            BigDecimal.valueOf(12),
            BigDecimal.valueOf(50),
            1,
            List.of(
                new RegistrationModuleRequirement(
                    requiredCurriculumId,
                    requiredModuleId,
                    "CSC101",
                    "PREREQUISITE",
                    BigDecimal.valueOf(50))),
            null,
            timetableSlotsJson,
            null);
    RegistrationCatalogue catalogue =
        new RegistrationCatalogue(
            periodId,
            "2026-S1",
            "Semester 1",
            LocalDate.parse("2026-08-01"),
            LocalDate.parse("2026-12-20"),
            programmeVersionId,
            programmeId,
            "BCS",
            "Computer Science",
            "2026",
            UUID.randomUUID(),
            "CMP",
            "Computing",
            UUID.randomUUID(),
            "UG",
            "Undergraduate",
            1,
            List.of(option));
    return new Fixture(
        registration,
        module,
        option,
        catalogue,
        studentId,
        enrolmentId,
        periodId,
        moduleId,
        requiredModuleId);
  }

  private RegistrationCatalogue withModules(
      RegistrationCatalogue source, List<RegistrationModuleOption> modules) {
    return new RegistrationCatalogue(
        source.academicPeriodId(),
        source.academicPeriodCode(),
        source.academicPeriodName(),
        source.academicPeriodStartsOn(),
        source.academicPeriodEndsOn(),
        source.programmeVersionId(),
        source.programmeId(),
        source.programmeCode(),
        source.programmeName(),
        source.programmeVersionCode(),
        source.owningAcademicUnitId(),
        source.owningAcademicUnitCode(),
        source.owningAcademicUnitName(),
        source.programmeLevelId(),
        source.programmeLevelCode(),
        source.programmeLevelName(),
        source.periodNumber(),
        modules);
  }

  private record Fixture(
      RegistrationSession registration,
      RegistrationModule module,
      RegistrationModuleOption option,
      RegistrationCatalogue catalogue,
      UUID studentId,
      UUID enrolmentId,
      UUID periodId,
      UUID moduleId,
      UUID requiredModuleId) {}
}
