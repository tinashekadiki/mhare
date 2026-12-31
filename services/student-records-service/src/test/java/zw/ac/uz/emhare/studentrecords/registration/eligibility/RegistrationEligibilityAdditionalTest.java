package zw.ac.uz.emhare.studentrecords.registration.eligibility;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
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
import zw.ac.uz.emhare.studentrecords.registration.eligibility.domain.model.StudentFinancialClearanceProjection;
import zw.ac.uz.emhare.studentrecords.registration.eligibility.domain.model.StudentModuleResultProjection;
import zw.ac.uz.emhare.studentrecords.registration.eligibility.domain.model.StudentProgressionProjection;
import zw.ac.uz.emhare.studentrecords.registration.governance.RegistrationOverrideService;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationOverride;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationWindow;

/**
 * @author Tinashe K
 */
class RegistrationEligibilityAdditionalTest {
  private static final Instant NOW = Instant.parse("2026-08-30T10:00:00Z");

  @Test
  void recordsPassedPrerequisiteAndDefaultPolicyEvidence() {
    Fixture fixture = fixture(List.of(prerequisite()), "[]");
    StudentModuleResultProjection result = passedResult(BigDecimal.valueOf(65));
    UUID sourceResultId = UUID.randomUUID();
    when(result.getSourceResultId()).thenReturn(sourceResultId);
    when(result.getSourceVersion()).thenReturn(4L);
    when(fixture.projections().passedResults(fixture.studentId(), fixture.requiredModuleId()))
        .thenReturn(List.of(result));

    var validation =
        fixture
            .service()
            .validate(
                fixture.registration(),
                List.of(fixture.module()),
                fixture.catalogue(),
                null,
                UUID.randomUUID());

    assertTrue(validation.evidenceJson().contains(sourceResultId.toString()));
    assertTrue(validation.evidenceJson().contains("NOT_REQUIRED"));
    assertTrue(validation.evidenceJson().contains("NOT_CONFIGURED"));
  }

  @Test
  void acceptsSelectedCorequisiteAndConsumesAnOverrideWhenItIsAbsent() {
    RegistrationModuleRequirement corequisite =
        new RegistrationModuleRequirement(
            requiredCurriculumId(), requiredModuleId(), "CSC101", "COREQUISITE", null);
    Fixture selected = fixture(List.of(corequisite), "[]");
    RegistrationModule companion =
        module(
            selected.requiredCurriculumId(),
            selected.requiredModuleId(),
            "CSC101",
            UUID.randomUUID());

    var passed =
        selected
            .service()
            .validate(
                selected.registration(),
                List.of(selected.module(), companion),
                selected.catalogue(),
                null,
                UUID.randomUUID());
    assertTrue(passed.evidenceJson().contains("COREQUISITE"));
    assertTrue(passed.evidenceJson().contains("PASSED"));

    Fixture overridden = fixture(List.of(corequisite), "[]");
    UUID actor = UUID.randomUUID();
    UUID overrideId =
        permit(
            overridden,
            RegistrationEligibilityService.COREQUISITE_RULE,
            overridden.moduleId(),
            actor);
    var validation =
        overridden
            .service()
            .validate(
                overridden.registration(),
                List.of(overridden.module()),
                overridden.catalogue(),
                null,
                actor);
    assertTrue(validation.evidenceJson().contains("OVERRIDDEN:" + overrideId));
  }

  @Test
  void rejectsUnsupportedRequirementAndInsufficientMarks() {
    Fixture unsupported =
        fixture(
            List.of(
                new RegistrationModuleRequirement(
                    requiredCurriculumId(), requiredModuleId(), "CSC101", "EXCLUSION", null)),
            "[]");
    IllegalStateException unsupportedFailure =
        assertThrows(
            IllegalStateException.class,
            () ->
                unsupported
                    .service()
                    .validate(
                        unsupported.registration(),
                        List.of(unsupported.module()),
                        unsupported.catalogue(),
                        null,
                        UUID.randomUUID()));
    assertTrue(unsupportedFailure.getMessage().contains("unsupported Module requirement type"));

    Fixture insufficient = fixture(List.of(prerequisite()), "[]");
    StudentModuleResultProjection insufficientResult = passedResult(BigDecimal.valueOf(49));
    when(insufficient
            .projections()
            .passedResults(insufficient.studentId(), insufficient.requiredModuleId()))
        .thenReturn(List.of(insufficientResult));
    IllegalStateException markFailure =
        assertThrows(
            IllegalStateException.class,
            () ->
                insufficient
                    .service()
                    .validate(
                        insufficient.registration(),
                        List.of(insufficient.module()),
                        insufficient.catalogue(),
                        null,
                        UUID.randomUUID()));
    assertTrue(markFailure.getMessage().contains("at least 50%"));
  }

  @Test
  void handlesAbsentBlankNullAndInvalidTimetablePayloads() {
    for (String slots : new String[] {null, "   ", "null"}) {
      Fixture fixture = fixture(List.of(), slots);
      assertDoesNotThrow(
          () ->
              fixture
                  .service()
                  .validate(
                      fixture.registration(),
                      List.of(fixture.module()),
                      fixture.catalogue(),
                      null,
                      UUID.randomUUID()));
    }

    for (String invalid :
        new String[] {
          "not-json",
          "[{\"dayOfWeek\":\"MONDAY\",\"startsAt\":\"10:00\",\"endsAt\":\"09:00\"}]",
          "[{\"dayOfWeek\":\"\",\"startsAt\":\"09:00\",\"endsAt\":\"10:00\"}]"
        }) {
      Fixture fixture = fixture(List.of(), invalid);
      IllegalStateException failure =
          assertThrows(
              IllegalStateException.class,
              () ->
                  fixture
                      .service()
                      .validate(
                          fixture.registration(),
                          List.of(fixture.module()),
                          fixture.catalogue(),
                          null,
                          UUID.randomUUID()));
      assertTrue(failure.getMessage().contains("invalid Module timetable slots"));
    }
  }

  @Test
  void acceptsNonOverlappingTimetableAndIgnoresTwoSlotsOnTheSameRegistrationModule() {
    Fixture fixture =
        fixture(
            List.of(), "[{\"dayOfWeek\":\"MONDAY\",\"startsAt\":\"08:00\",\"endsAt\":\"09:00\"}]");
    UUID secondCurriculumId = UUID.randomUUID();
    UUID secondModuleId = UUID.randomUUID();
    RegistrationModule second =
        module(secondCurriculumId, secondModuleId, "CSC202", fixture.module().getId());
    RegistrationModuleOption secondOption =
        option(
            secondCurriculumId,
            secondModuleId,
            "CSC202",
            List.of(),
            "[{\"dayOfWeek\":\"MONDAY\",\"startsAt\":\"08:30\",\"endsAt\":\"09:30\"},"
                + "{\"dayOfWeek\":\"TUESDAY\",\"startsAt\":\"08:00\",\"endsAt\":\"09:00\"}]");
    RegistrationCatalogue catalogue =
        withModules(fixture.catalogue(), List.of(fixture.option(), secondOption));

    var validation =
        fixture
            .service()
            .validate(
                fixture.registration(),
                List.of(fixture.module(), second),
                catalogue,
                null,
                UUID.randomUUID());

    assertTrue(validation.evidenceJson().contains("\"timetable\":{\"status\":\"PASSED\"}"));
  }

  @Test
  void blocksPreviouslyClearedRegistrationWhileWaitingForFreshFinanceEvidence() {
    Fixture fixture = fixture(List.of(), "[]");
    when(fixture.registration().getFinancialClearanceRequestedAt()).thenReturn(NOW);
    var previous = mock(StudentFinancialClearanceProjection.class);
    when(previous.isCleared()).thenReturn(true);
    when(previous.getClearanceCode()).thenReturn("CLEARED");
    when(previous.getSourceClearanceId()).thenReturn(UUID.randomUUID());
    when(previous.getCheckedAt()).thenReturn(NOW.plusSeconds(1));
    var registrationId = UUID.randomUUID();
    when(fixture.registration().getId()).thenReturn(registrationId);
    when(fixture.registration().getFinancialClearanceRequestSequence()).thenReturn(2);
    UUID requestId =
        UUID.nameUUIDFromBytes(
            ("financial-clearance-requested:v1:" + registrationId + ":2")
                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
    when(fixture
            .projections()
            .latestClearance(fixture.studentId(), fixture.enrolmentId(), fixture.periodId()))
        .thenReturn(previous);
    when(fixture
            .projections()
            .clearanceForRequest(
                fixture.studentId(), fixture.enrolmentId(), fixture.periodId(), requestId))
        .thenReturn(null, previous);
    var window = window("{\"requireFinancialClearance\":true}");
    var actor = UUID.randomUUID();
    var failure =
        assertThrows(
            IllegalStateException.class,
            () ->
                fixture
                    .service()
                    .validate(
                        fixture.registration(),
                        List.of(fixture.module()),
                        fixture.catalogue(),
                        window,
                        actor));
    assertTrue(failure.getMessage().contains("latest Finance clearance"));
    assertDoesNotThrow(
        () ->
            fixture
                .service()
                .validate(
                    fixture.registration(),
                    List.of(fixture.module()),
                    fixture.catalogue(),
                    window,
                    actor));
  }

  @Test
  void recordsPublishedProgressionFinancialClearanceAndValidLimits() {
    Fixture fixture = fixture(List.of(), "[]");
    when(fixture.registration().getProgrammePeriodNumber()).thenReturn(2);
    StudentProgressionProjection progression = mock(StudentProgressionProjection.class);
    UUID decisionId = UUID.randomUUID();
    when(progression.isProgressionAllowed()).thenReturn(true);
    when(progression.getAllowedStage()).thenReturn(2);
    when(progression.getDecisionCode()).thenReturn("PROCEED");
    when(progression.getSourceDecisionId()).thenReturn(decisionId);
    when(progression.getSourceVersion()).thenReturn(3L);
    when(fixture.projections().latestProgression(fixture.studentId(), fixture.enrolmentId()))
        .thenReturn(progression);
    StudentFinancialClearanceProjection clearance = mock(StudentFinancialClearanceProjection.class);
    UUID clearanceId = UUID.randomUUID();
    when(clearance.isCleared()).thenReturn(true);
    when(clearance.getClearanceCode()).thenReturn("CLEARED");
    when(clearance.getSourceClearanceId()).thenReturn(clearanceId);
    when(clearance.getSourceVersion()).thenReturn(5L);
    when(clearance.getCheckedAt()).thenReturn(NOW.minusSeconds(60));
    when(fixture
            .projections()
            .latestClearance(fixture.studentId(), fixture.enrolmentId(), fixture.periodId()))
        .thenReturn(clearance);
    RegistrationWindow window =
        window("{\"requireProgression\":true,\"requireFinancialClearance\":true}");

    var validation =
        fixture
            .service()
            .validate(
                fixture.registration(),
                List.of(fixture.module()),
                fixture.catalogue(),
                window,
                UUID.randomUUID());

    assertTrue(validation.evidenceJson().contains(decisionId.toString()));
    assertTrue(validation.evidenceJson().contains(clearanceId.toString()));
    assertTrue(fixture.service().requiresFinancialClearance(window));
  }

  @Test
  void consumesOverridesForInsufficientProgressionClearanceAndLimits() {
    Fixture fixture = fixture(List.of(), "[]");
    when(fixture.registration().getProgrammePeriodNumber()).thenReturn(3);
    StudentProgressionProjection progression = mock(StudentProgressionProjection.class);
    when(progression.isProgressionAllowed()).thenReturn(true);
    when(progression.getAllowedStage()).thenReturn(2);
    when(fixture.projections().latestProgression(fixture.studentId(), fixture.enrolmentId()))
        .thenReturn(progression);
    StudentFinancialClearanceProjection clearance = mock(StudentFinancialClearanceProjection.class);
    when(clearance.isCleared()).thenReturn(false);
    when(fixture
            .projections()
            .latestClearance(fixture.studentId(), fixture.enrolmentId(), fixture.periodId()))
        .thenReturn(clearance);
    UUID actor = UUID.randomUUID();
    UUID progressionOverride =
        permit(fixture, RegistrationEligibilityService.PROGRESSION_RULE, null, actor);
    UUID clearanceOverride =
        permit(fixture, RegistrationEligibilityService.FINANCIAL_CLEARANCE_RULE, null, actor);
    UUID limitsOverride =
        permit(fixture, RegistrationEligibilityService.REGISTRATION_LIMITS_RULE, null, actor);
    RegistrationWindow window =
        window("{\"requireProgression\":true,\"requireFinancialClearance\":true}");
    doThrow(new IllegalStateException("Too many Modules"))
        .when(window)
        .validateLimits(1, BigDecimal.valueOf(12));

    var validation =
        fixture
            .service()
            .validate(
                fixture.registration(),
                List.of(fixture.module()),
                fixture.catalogue(),
                window,
                actor);

    assertTrue(validation.evidenceJson().contains(progressionOverride.toString()));
    assertTrue(validation.evidenceJson().contains(clearanceOverride.toString()));
    assertTrue(validation.evidenceJson().contains(limitsOverride.toString()));
  }

  @Test
  void rejectsInvalidWindowConfigurationAndDefaultsWhenItIsMissing() {
    Fixture fixture = fixture(List.of(), "[]");
    IllegalStateException failure =
        assertThrows(
            IllegalStateException.class,
            () -> fixture.service().requiresFinancialClearance(window("not-json")));
    assertTrue(failure.getMessage().contains("rule configuration is invalid"));
    assertFalse(fixture.service().requiresFinancialClearance(null));
    RegistrationWindow window = mock(RegistrationWindow.class);
    when(window.getRuleConfigurationJson()).thenReturn(null);
    assertFalse(fixture.service().requiresFinancialClearance(window));
  }

  private Fixture fixture(
      List<RegistrationModuleRequirement> requirements, String timetableSlotsJson) {
    UUID studentId = UUID.randomUUID();
    UUID enrolmentId = UUID.randomUUID();
    UUID periodId = UUID.randomUUID();
    UUID curriculumId = UUID.randomUUID();
    UUID moduleId = UUID.randomUUID();
    UUID requiredCurriculumId = requiredCurriculumId();
    UUID requiredModuleId = requiredModuleId();
    RegistrationEligibilityProjectionService projections =
        mock(RegistrationEligibilityProjectionService.class);
    RegistrationOverrideService overrides = mock(RegistrationOverrideService.class);
    RegistrationSession registration = mock(RegistrationSession.class);
    StudentProfile student = mock(StudentProfile.class);
    StudentProgrammeEnrolment enrolment = mock(StudentProgrammeEnrolment.class);
    when(student.getId()).thenReturn(studentId);
    when(enrolment.getId()).thenReturn(enrolmentId);
    when(registration.getStudent()).thenReturn(student);
    when(registration.getProgrammeEnrolment()).thenReturn(enrolment);
    when(registration.getAcademicPeriodId()).thenReturn(periodId);
    when(registration.getProgrammePeriodNumber()).thenReturn(1);
    RegistrationModule module = module(curriculumId, moduleId, "CSC201", UUID.randomUUID());
    RegistrationModuleOption option =
        option(curriculumId, moduleId, "CSC201", requirements, timetableSlotsJson);
    RegistrationCatalogue catalogue =
        new RegistrationCatalogue(
            periodId,
            "2026-S1",
            "Semester 1",
            LocalDate.parse("2026-08-01"),
            LocalDate.parse("2026-12-20"),
            UUID.randomUUID(),
            UUID.randomUUID(),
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
    RegistrationEligibilityService service =
        new RegistrationEligibilityService(
            projections, overrides, new ObjectMapper(), Clock.fixed(NOW, ZoneOffset.UTC));
    return new Fixture(
        service,
        projections,
        overrides,
        registration,
        module,
        option,
        catalogue,
        studentId,
        enrolmentId,
        periodId,
        moduleId,
        requiredCurriculumId,
        requiredModuleId);
  }

  private static RegistrationModuleRequirement prerequisite() {
    return new RegistrationModuleRequirement(
        requiredCurriculumId(),
        requiredModuleId(),
        "CSC101",
        "PREREQUISITE",
        BigDecimal.valueOf(50));
  }

  private static UUID requiredCurriculumId() {
    return UUID.nameUUIDFromBytes(
        "required-curriculum".getBytes(java.nio.charset.StandardCharsets.UTF_8));
  }

  private static UUID requiredModuleId() {
    return UUID.nameUUIDFromBytes(
        "required-module".getBytes(java.nio.charset.StandardCharsets.UTF_8));
  }

  private RegistrationModule module(UUID curriculumId, UUID moduleId, String code, UUID id) {
    RegistrationModule module = mock(RegistrationModule.class);
    when(module.getId()).thenReturn(id);
    when(module.getCurriculumModuleId()).thenReturn(curriculumId);
    when(module.getModuleId()).thenReturn(moduleId);
    when(module.getModuleCode()).thenReturn(code);
    when(module.getCreditValue()).thenReturn(BigDecimal.valueOf(12));
    return module;
  }

  private RegistrationModuleOption option(
      UUID curriculumId,
      UUID moduleId,
      String code,
      List<RegistrationModuleRequirement> requirements,
      String timetableSlotsJson) {
    return new RegistrationModuleOption(
        curriculumId,
        moduleId,
        code,
        code + " name",
        "COMPULSORY",
        BigDecimal.valueOf(12),
        BigDecimal.valueOf(50),
        1,
        requirements,
        null,
        timetableSlotsJson,
        null);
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

  private StudentModuleResultProjection passedResult(BigDecimal mark) {
    StudentModuleResultProjection result = mock(StudentModuleResultProjection.class);
    when(result.isPassed()).thenReturn(true);
    when(result.getMark()).thenReturn(mark);
    return result;
  }

  private RegistrationWindow window(String configurationJson) {
    RegistrationWindow window = mock(RegistrationWindow.class);
    when(window.getRuleConfigurationJson()).thenReturn(configurationJson);
    return window;
  }

  private UUID permit(Fixture fixture, String ruleCode, UUID moduleId, UUID actor) {
    UUID overrideId = UUID.randomUUID();
    RegistrationOverride override = mock(RegistrationOverride.class);
    when(override.getId()).thenReturn(overrideId);
    when(fixture
            .overrides()
            .findUsable(
                fixture.studentId(), fixture.enrolmentId(), fixture.periodId(), ruleCode, moduleId))
        .thenReturn(Optional.of(override));
    when(fixture.overrides().consume(overrideId, ruleCode, moduleId, actor)).thenReturn(override);
    return overrideId;
  }

  private record Fixture(
      RegistrationEligibilityService service,
      RegistrationEligibilityProjectionService projections,
      RegistrationOverrideService overrides,
      RegistrationSession registration,
      RegistrationModule module,
      RegistrationModuleOption option,
      RegistrationCatalogue catalogue,
      UUID studentId,
      UUID enrolmentId,
      UUID periodId,
      UUID moduleId,
      UUID requiredCurriculumId,
      UUID requiredModuleId) {}
}
