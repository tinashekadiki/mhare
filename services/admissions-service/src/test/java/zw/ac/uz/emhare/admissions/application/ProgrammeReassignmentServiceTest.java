package zw.ac.uz.emhare.admissions.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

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
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.ObjectMapper;
import zw.ac.uz.emhare.admissions.domain.model.*;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.*;
import zw.ac.uz.emhare.admissions.integration.AcademicSetupCatalogueClient;
import zw.ac.uz.emhare.admissions.integration.AcademicSetupCatalogueClient.*;
import zw.ac.uz.emhare.common.persistence.AuditableEntity;

/** Capacity and ordering rules for ADR-0020 reassignment. @author Tinashe K */
@ExtendWith(MockitoExtension.class)
class ProgrammeReassignmentServiceTest {
  private static final Instant NOW = Instant.parse("2026-09-01T10:00:00Z");
  @Mock private AdmissionQuotaRepository quotas;
  @Mock private ApplicationProgrammeChoiceRepository choices;
  @Mock private AdmissionRequirementSetRepository requirements;
  @Mock private ApplicationEvaluationRepository evaluations;
  @Mock private ProgrammeReassignmentEventRepository events;
  @Mock private QualificationEligibilityService eligibility;
  @Mock private AcademicSetupCatalogueClient academic;
  private ProgrammeReassignmentService service;
  private Application application;
  private ApplicationType applicationType;
  private ApplicationProgrammeChoice rejectedChoice;
  private UUID intakeId;
  private UUID currentProgrammeId;
  private UUID currentUnitId;

  @BeforeEach
  void setUp() {
    service =
        new ProgrammeReassignmentService(
            quotas,
            choices,
            requirements,
            evaluations,
            events,
            eligibility,
            academic,
            new ObjectMapper(),
            Clock.fixed(NOW, ZoneOffset.UTC));
    application = mock(Application.class);
    applicationType = mock(ApplicationType.class);
    rejectedChoice = mock(ApplicationProgrammeChoice.class);
    intakeId = UUID.randomUUID();
    currentProgrammeId = UUID.randomUUID();
    currentUnitId = UUID.randomUUID();
    lenient().when(application.getId()).thenReturn(UUID.randomUUID());
    lenient().when(application.getIntakeId()).thenReturn(intakeId);
    lenient().when(application.getApplicationType()).thenReturn(applicationType);
    lenient().when(applicationType.getId()).thenReturn(UUID.randomUUID());
    lenient().when(rejectedChoice.getProgrammeId()).thenReturn(currentProgrammeId);
    lenient().when(rejectedChoice.getChoiceRank()).thenReturn(1);
    lenient().when(events.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
  }

  @Test
  void routeAfterRejectionSelectsFirstEligibleLowerChoiceWithCapacityBeforeCatalogueSearch() {
    ApplicationProgrammeChoice fullLower = lowerChoice(2, ProgrammeChoiceStatus.ELIGIBLE);
    ApplicationProgrammeChoice availableLower =
        lowerChoice(3, ProgrammeChoiceStatus.CONDITIONALLY_ELIGIBLE);
    UUID fullProgrammeId = fullLower.getProgrammeId();
    UUID availableProgrammeId = availableLower.getProgrammeId();
    when(choices.findAllByApplicationIdOrderByChoiceRankAsc(application.getId()))
        .thenReturn(List.of(rejectedChoice, fullLower, availableLower));
    when(quotas.lockGeneralCapacityByIntakeId(intakeId))
        .thenReturn(List.of(quota(fullProgrammeId, 1), quota(availableProgrammeId, 2)));
    when(choices.findCapacityOccupancyByIntakeId(intakeId))
        .thenReturn(
            List.of(
                new ProgrammeCapacityOccupancy(fullProgrammeId, 1),
                new ProgrammeCapacityOccupancy(availableProgrammeId, 1)));

    ProgrammeReassignmentService.RouteResult result =
        service.routeAfterRejection(application, rejectedChoice, UUID.randomUUID());

    assertThat(result.outcome()).isEqualTo(ProgrammeReassignmentOutcome.LOWER_PREFERENCE);
    assertThat(result.selectedChoice()).contains(availableLower);
    verifyNoInteractions(academic, requirements, eligibility);
    verify(events).save(any(ProgrammeReassignmentEvent.class));
  }

  @Test
  void routeAfterRejectionPrefersSameUnitBeforeHigherPointsElsewhereAndPersistsGeneratedChoice() {
    UUID sameUnitProgramme = UUID.randomUUID();
    UUID siblingProgramme = UUID.randomUUID();
    AcademicProgrammeOption sameUnit = programme(sameUnitProgramme, "LOCAL", currentUnitId);
    AcademicProgrammeOption sibling = programme(siblingProgramme, "HIGH", UUID.randomUUID());
    when(choices.findAllByApplicationIdOrderByChoiceRankAsc(application.getId()))
        .thenReturn(List.of(rejectedChoice));
    when(quotas.lockGeneralCapacityByIntakeId(intakeId))
        .thenReturn(List.of(quota(sameUnitProgramme, 1), quota(siblingProgramme, 1)));
    when(choices.findCapacityOccupancyByIntakeId(intakeId)).thenReturn(List.of());
    when(academic.getAdmissionsIntake(intakeId)).thenReturn(intake(List.of(sibling, sameUnit)));
    hierarchy(currentProgrammeId, currentUnitId, currentUnitId, "CURRENT");
    hierarchy(sameUnitProgramme, currentUnitId, currentUnitId, "LOCAL");
    hierarchy(siblingProgramme, sibling.owningAcademicUnitId(), UUID.randomUUID(), "HIGH");
    eligibleRequirement(sameUnitProgramme, new BigDecimal("10"));
    eligibleRequirement(siblingProgramme, new BigDecimal("20"));
    when(choices.saveAndFlush(any()))
        .thenAnswer(invocation -> identified(invocation.getArgument(0)));

    ProgrammeReassignmentService.RouteResult result =
        service.routeAfterRejection(application, rejectedChoice, UUID.randomUUID());

    assertThat(result.outcome()).isEqualTo(ProgrammeReassignmentOutcome.INSTITUTION_ALTERNATIVE);
    ApplicationProgrammeChoice selected = result.selectedChoice().orElseThrow();
    assertThat(selected.getProgrammeId()).isEqualTo(sameUnitProgramme);
    assertThat(selected.getChoiceRank()).isEqualTo(2);
    assertThat(selected.getChoiceSource()).isEqualTo(ProgrammeChoiceSource.ADMISSIONS_REASSIGNMENT);
    assertThat(selected.getChoiceStatus()).isEqualTo(ProgrammeChoiceStatus.ELIGIBLE);
    verify(evaluations).save(any(ApplicationEvaluation.class));
    verify(events).save(any(ProgrammeReassignmentEvent.class));
  }

  @Test
  void routeAfterRejectionUsesHigherMinimumPointsWithinEqualAcademicDistance() {
    UUID lowerPointsProgramme = UUID.randomUUID();
    UUID higherPointsProgramme = UUID.randomUUID();
    UUID siblingParent = UUID.randomUUID();
    AcademicProgrammeOption lower = programme(lowerPointsProgramme, "LOW", UUID.randomUUID());
    AcademicProgrammeOption higher = programme(higherPointsProgramme, "HIGH", UUID.randomUUID());
    when(choices.findAllByApplicationIdOrderByChoiceRankAsc(application.getId()))
        .thenReturn(List.of(rejectedChoice));
    when(quotas.lockGeneralCapacityByIntakeId(intakeId))
        .thenReturn(List.of(quota(lowerPointsProgramme, 2), quota(higherPointsProgramme, 2)));
    when(choices.findCapacityOccupancyByIntakeId(intakeId)).thenReturn(List.of());
    when(academic.getAdmissionsIntake(intakeId)).thenReturn(intake(List.of(lower, higher)));
    hierarchy(currentProgrammeId, currentUnitId, siblingParent, "CURRENT");
    hierarchy(lowerPointsProgramme, lower.owningAcademicUnitId(), siblingParent, "LOW");
    hierarchy(higherPointsProgramme, higher.owningAcademicUnitId(), siblingParent, "HIGH");
    eligibleRequirement(lowerPointsProgramme, new BigDecimal("10"));
    eligibleRequirement(higherPointsProgramme, new BigDecimal("15"));
    when(choices.saveAndFlush(any()))
        .thenAnswer(invocation -> identified(invocation.getArgument(0)));

    var result = service.routeAfterRejection(application, rejectedChoice, UUID.randomUUID());

    assertThat(result.selectedChoice().orElseThrow().getProgrammeId())
        .isEqualTo(higherPointsProgramme);
  }

  @Test
  void
      routeAfterRejectionRejectsApplicationWhenCapacityAndAutomaticallyEligibleAlternativesAreExhausted() {
    UUID noCapacityProgramme = UUID.randomUUID();
    UUID advancedProgramme = UUID.randomUUID();
    AcademicProgrammeOption noCapacity = programme(noCapacityProgramme, "FULL", UUID.randomUUID());
    AcademicProgrammeOption advanced = programme(advancedProgramme, "ADV", UUID.randomUUID());
    when(choices.findAllByApplicationIdOrderByChoiceRankAsc(application.getId()))
        .thenReturn(List.of(rejectedChoice));
    when(quotas.lockGeneralCapacityByIntakeId(intakeId))
        .thenReturn(List.of(quota(noCapacityProgramme, 1), quota(advancedProgramme, 1)));
    when(choices.findCapacityOccupancyByIntakeId(intakeId))
        .thenReturn(List.of(new ProgrammeCapacityOccupancy(noCapacityProgramme, 1)));
    when(academic.getAdmissionsIntake(intakeId)).thenReturn(intake(List.of(noCapacity, advanced)));
    AdmissionRequirementSet advancedRequirement = mock(AdmissionRequirementSet.class);
    when(requirements.findApprovedForRouteForUpdate(
            advancedProgramme, applicationType.getId(), intakeId))
        .thenReturn(List.of(advancedRequirement));
    when(advancedRequirement.isApprovedAndEffectiveFor(
            advancedProgramme, applicationType.getId(), intakeId, LocalDate.of(2026, 9, 1)))
        .thenReturn(true);
    lenient().when(advancedRequirement.getEffectiveFrom()).thenReturn(LocalDate.of(2026, 1, 1));
    when(advancedRequirement.getAdvancedRulesVersion()).thenReturn("v1");

    var result = service.routeAfterRejection(application, rejectedChoice, UUID.randomUUID());

    assertThat(result.outcome()).isEqualTo(ProgrammeReassignmentOutcome.APPLICATION_REJECTED);
    assertThat(result.selectedChoice()).isEmpty();
    verify(events).save(any(ProgrammeReassignmentEvent.class));
    verifyNoInteractions(eligibility);
  }

  @Test
  void routeAfterRejectionRecordsEveryInstitutionalExclusionAndUsesCodeAsStableTieBreaker() {
    UUID missingQuotaProgramme = UUID.randomUUID();
    UUID missingRequirementProgramme = UUID.randomUUID();
    UUID advancedRuleProgramme = UUID.randomUUID();
    UUID ineligibleProgramme = UUID.randomUUID();
    UUID programmeB = UUID.randomUUID();
    UUID programmeA = UUID.randomUUID();
    UUID sharedParent = UUID.randomUUID();
    List<AcademicProgrammeOption> catalogue =
        List.of(
            programme(currentProgrammeId, "CURRENT", currentUnitId),
            programme(missingQuotaProgramme, "NO-QUOTA", UUID.randomUUID()),
            programme(missingRequirementProgramme, "NO-RULES", UUID.randomUUID()),
            programme(advancedRuleProgramme, "ADVANCED", UUID.randomUUID()),
            programme(ineligibleProgramme, "INELIGIBLE", UUID.randomUUID()),
            programme(programmeB, "B-PROGRAMME", UUID.randomUUID()),
            programme(programmeA, "A-PROGRAMME", UUID.randomUUID()));
    when(choices.findAllByApplicationIdOrderByChoiceRankAsc(application.getId()))
        .thenReturn(List.of(rejectedChoice));
    when(quotas.lockGeneralCapacityByIntakeId(intakeId))
        .thenReturn(
            List.of(
                quota(missingRequirementProgramme, 1),
                quota(advancedRuleProgramme, 1),
                quota(ineligibleProgramme, 1),
                quota(programmeB, 1),
                quota(programmeA, 1)));
    when(choices.findCapacityOccupancyByIntakeId(intakeId)).thenReturn(List.of());
    when(academic.getAdmissionsIntake(intakeId)).thenReturn(intake(catalogue));
    when(requirements.findApprovedForRouteForUpdate(
            missingRequirementProgramme, applicationType.getId(), intakeId))
        .thenReturn(List.of());
    hierarchy(currentProgrammeId, currentUnitId, sharedParent, "CURRENT");
    hierarchy(programmeB, catalogue.get(5).owningAcademicUnitId(), sharedParent, "B-PROGRAMME");
    hierarchy(programmeA, catalogue.get(6).owningAcademicUnitId(), sharedParent, "A-PROGRAMME");

    AdmissionRequirementSet advancedRequirement = requirement(advancedRuleProgramme);
    when(advancedRequirement.getAdvancedRulesJson()).thenReturn("{\"requiresReview\":true}");
    AdmissionRequirementSet ineligibleRequirement = requirement(ineligibleProgramme);
    when(eligibility.evaluateRequirements(application, ineligibleRequirement))
        .thenReturn(
            new QualificationEligibilityService.RequirementEvaluation(
                BigDecimal.ZERO,
                List.of("Minimum points not met"),
                List.of(Map.of("requirement", "points")),
                Map.of()));
    eligibleRequirement(programmeB, null);
    eligibleRequirement(programmeA, null);
    when(choices.saveAndFlush(any()))
        .thenAnswer(invocation -> identified(invocation.getArgument(0)));

    ProgrammeReassignmentService.RouteResult result =
        service.routeAfterRejection(application, rejectedChoice, UUID.randomUUID());

    assertThat(result.outcome()).isEqualTo(ProgrammeReassignmentOutcome.INSTITUTION_ALTERNATIVE);
    assertThat(result.selectedChoice().orElseThrow().getProgrammeId()).isEqualTo(programmeA);
    verify(requirements, never())
        .findApprovedForRouteForUpdate(missingQuotaProgramme, applicationType.getId(), intakeId);
    verify(events)
        .save(
            argThat(
                event ->
                    event.getEvidenceJson().contains("NO_AVAILABLE_GENERAL_CAPACITY")
                        && event.getEvidenceJson().contains("NO_APPROVED_REQUIREMENT_SET")
                        && event.getEvidenceJson().contains("ADVANCED_RULES_REQUIRE_REVIEW")
                        && event.getEvidenceJson().contains("NOT_ELIGIBLE")));
  }

  @Test
  void programmeReassignmentEventEnforcesOutcomeEvidenceAndExposesAuditFields() {
    UUID actor = UUID.randomUUID();
    ProgrammeReassignmentEvent successful =
        new ProgrammeReassignmentEvent(
            application,
            rejectedChoice,
            rejectedChoice,
            ProgrammeReassignmentOutcome.LOWER_PREFERENCE,
            "{\"policy\":\"ADR-0020\"}",
            actor,
            NOW);

    assertThat(successful.getApplication()).isSameAs(application);
    assertThat(successful.getRejectedProgrammeChoice()).isSameAs(rejectedChoice);
    assertThat(successful.getSelectedProgrammeChoice()).isSameAs(rejectedChoice);
    assertThat(successful.getOutcome()).isEqualTo(ProgrammeReassignmentOutcome.LOWER_PREFERENCE);
    assertThat(successful.getEvidenceJson()).contains("ADR-0020");
    assertThat(successful.getRoutedByUserId()).isEqualTo(actor);
    assertThat(successful.getRoutedAt()).isEqualTo(NOW);
    assertThatThrownBy(
            () ->
                new ProgrammeReassignmentEvent(
                    application,
                    rejectedChoice,
                    null,
                    ProgrammeReassignmentOutcome.LOWER_PREFERENCE,
                    "{}",
                    actor,
                    NOW))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("selected programme choice");
    assertThatThrownBy(
            () ->
                new ProgrammeReassignmentEvent(
                    application,
                    rejectedChoice,
                    rejectedChoice,
                    ProgrammeReassignmentOutcome.APPLICATION_REJECTED,
                    "{}",
                    actor,
                    NOW))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(
            () ->
                new ProgrammeReassignmentEvent(
                    application,
                    rejectedChoice,
                    null,
                    ProgrammeReassignmentOutcome.APPLICATION_REJECTED,
                    null,
                    actor,
                    NOW))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("evidence");
    assertThatThrownBy(
            () ->
                new ProgrammeReassignmentEvent(
                    application,
                    rejectedChoice,
                    null,
                    ProgrammeReassignmentOutcome.APPLICATION_REJECTED,
                    " ",
                    actor,
                    NOW))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("evidence");
  }

  private ApplicationProgrammeChoice lowerChoice(int rank, ProgrammeChoiceStatus status) {
    ApplicationProgrammeChoice choice = mock(ApplicationProgrammeChoice.class);
    when(choice.getChoiceRank()).thenReturn(rank);
    when(choice.getChoiceStatus()).thenReturn(status);
    when(choice.getProgrammeId()).thenReturn(UUID.randomUUID());
    return choice;
  }

  private AdmissionQuota quota(UUID programmeId, int capacity) {
    return new AdmissionQuota(intakeId, programmeId, "PRG", "Programme", "GENERAL", capacity, 0);
  }

  private AcademicAdmissionsIntake intake(List<AcademicProgrammeOption> programmes) {
    return new AcademicAdmissionsIntake(
        intakeId,
        UUID.randomUUID(),
        "2026",
        "AUG-2026",
        "August 2026",
        LocalDate.of(2026, 8, 1),
        LocalDate.of(2026, 8, 31),
        "OPEN",
        3,
        programmes);
  }

  private AcademicProgrammeOption programme(UUID id, String code, UUID unitId) {
    return new AcademicProgrammeOption(
        id,
        code,
        code + " Programme",
        code + " Award",
        UUID.randomUUID(),
        "2026",
        unitId,
        code + " Unit",
        6,
        12);
  }

  private void eligibleRequirement(UUID programmeId, BigDecimal minimumPoints) {
    AdmissionRequirementSet requirement = requirement(programmeId);
    lenient().when(requirement.getMinimumTotalPoints()).thenReturn(minimumPoints);
    when(eligibility.evaluateRequirements(application, requirement))
        .thenReturn(
            new QualificationEligibilityService.RequirementEvaluation(
                new BigDecimal("20"), List.of(), List.of(), Map.of("qualified", true)));
  }

  private AdmissionRequirementSet requirement(UUID programmeId) {
    AdmissionRequirementSet requirement = mock(AdmissionRequirementSet.class);
    when(requirements.findApprovedForRouteForUpdate(programmeId, applicationType.getId(), intakeId))
        .thenReturn(List.of(requirement));
    when(requirement.isApprovedAndEffectiveFor(
            programmeId, applicationType.getId(), intakeId, LocalDate.of(2026, 9, 1)))
        .thenReturn(true);
    lenient().when(requirement.getEffectiveFrom()).thenReturn(LocalDate.of(2026, 1, 1));
    return requirement;
  }

  private void hierarchy(UUID programmeId, UUID ownerId, UUID rootId, String code) {
    AcademicUnitHierarchyNode root = unit(rootId, null, "ROOT");
    AcademicUnitHierarchyNode owner = ownerId.equals(rootId) ? root : unit(ownerId, rootId, code);
    when(academic.getProgrammeHierarchy(programmeId))
        .thenReturn(
            new ProgrammeHierarchyResolution(
                programmeId,
                code,
                code,
                owner,
                root,
                ownerId.equals(rootId) ? List.of(root) : List.of(root, owner)));
  }

  private AcademicUnitHierarchyNode unit(UUID id, UUID parentId, String code) {
    return new AcademicUnitHierarchyNode(
        id,
        UUID.randomUUID(),
        parentId == null ? "FACULTY" : "DEPARTMENT",
        parentId,
        code,
        code,
        "ACTIVE",
        null,
        null,
        0);
  }

  private <T extends AuditableEntity> T identified(T entity) {
    org.springframework.test.util.ReflectionTestUtils.setField(entity, "id", UUID.randomUUID());
    return entity;
  }
}
