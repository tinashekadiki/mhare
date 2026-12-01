package zw.ac.uz.emhare.admissions.application;

import jakarta.transaction.Transactional;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.*;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import zw.ac.uz.emhare.admissions.domain.model.*;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.*;
import zw.ac.uz.emhare.admissions.integration.AcademicSetupCatalogueClient;
import zw.ac.uz.emhare.admissions.integration.AcademicSetupCatalogueClient.AcademicProgrammeOption;
import zw.ac.uz.emhare.admissions.integration.AcademicSetupCatalogueClient.ProgrammeHierarchyResolution;

/** Deterministic, capacity-aware post-rejection routing required by ADR-0020. @author Tinashe K */
@Service
public class ProgrammeReassignmentService {
  private static final Set<ProgrammeChoiceStatus> QUALIFYING_CHOICE_STATUSES =
      Set.of(ProgrammeChoiceStatus.ELIGIBLE, ProgrammeChoiceStatus.CONDITIONALLY_ELIGIBLE);

  private final AdmissionQuotaRepository quotaRepository;
  private final ApplicationProgrammeChoiceRepository choiceRepository;
  private final AdmissionRequirementSetRepository requirementSetRepository;
  private final ApplicationEvaluationRepository evaluationRepository;
  private final ProgrammeReassignmentEventRepository eventRepository;
  private final QualificationEligibilityService eligibilityService;
  private final AcademicSetupCatalogueClient academicSetupCatalogueClient;
  private final ObjectMapper objectMapper;
  private final Clock clock;

  public ProgrammeReassignmentService(
      AdmissionQuotaRepository quotaRepository,
      ApplicationProgrammeChoiceRepository choiceRepository,
      AdmissionRequirementSetRepository requirementSetRepository,
      ApplicationEvaluationRepository evaluationRepository,
      ProgrammeReassignmentEventRepository eventRepository,
      QualificationEligibilityService eligibilityService,
      AcademicSetupCatalogueClient academicSetupCatalogueClient,
      ObjectMapper objectMapper,
      Clock clock) {
    this.quotaRepository = quotaRepository;
    this.choiceRepository = choiceRepository;
    this.requirementSetRepository = requirementSetRepository;
    this.evaluationRepository = evaluationRepository;
    this.eventRepository = eventRepository;
    this.eligibilityService = eligibilityService;
    this.academicSetupCatalogueClient = academicSetupCatalogueClient;
    this.objectMapper = objectMapper;
    this.clock = clock;
  }

  @Transactional
  public RouteResult routeAfterRejection(
      Application application, ApplicationProgrammeChoice rejectedChoice, UUID actorUserId) {
    UUID intakeId = application.getIntakeId();
    List<ApplicationProgrammeChoice> currentChoices =
        choiceRepository.findAllByApplicationIdOrderByChoiceRankAsc(application.getId());
    Map<UUID, AdmissionQuota> capacityByProgramme =
        quotaRepository.lockGeneralCapacityByIntakeId(intakeId).stream()
            .collect(
                java.util.stream.Collectors.toMap(
                    AdmissionQuota::getProgrammeId,
                    quota -> quota,
                    (left, right) -> left,
                    LinkedHashMap::new));
    Map<UUID, Long> occupancyByProgramme =
        choiceRepository.findCapacityOccupancyByIntakeId(intakeId).stream()
            .collect(
                java.util.stream.Collectors.toMap(
                    ProgrammeCapacityOccupancy::programmeId,
                    ProgrammeCapacityOccupancy::occupiedPlaces));

    List<Map<String, Object>> lowerChoiceEvidence = new ArrayList<>();
    Optional<ApplicationProgrammeChoice> lowerChoice =
        currentChoices.stream()
            .filter(choice -> choice.getChoiceRank() > rejectedChoice.getChoiceRank())
            .sorted(Comparator.comparingInt(ApplicationProgrammeChoice::getChoiceRank))
            .filter(
                choice -> {
                  boolean eligible = QUALIFYING_CHOICE_STATUSES.contains(choice.getChoiceStatus());
                  boolean capacityAvailable =
                      hasCapacity(
                          choice.getProgrammeId(), capacityByProgramme, occupancyByProgramme);
                  lowerChoiceEvidence.add(
                      candidateEvidence(
                          choice.getProgrammeId(),
                          choice.getChoiceRank(),
                          eligible,
                          capacityAvailable,
                          capacityByProgramme,
                          occupancyByProgramme));
                  return eligible && capacityAvailable;
                })
            .findFirst();
    if (lowerChoice.isPresent()) {
      ApplicationProgrammeChoice selectedChoice = lowerChoice.orElseThrow();
      Map<String, Object> evidence = baseEvidence(rejectedChoice, lowerChoiceEvidence);
      evidence.put("searchStage", "LOWER_PREFERENCE");
      evidence.put(
          "selectedCapacity",
          capacityEvidence(
              selectedChoice.getProgrammeId(), capacityByProgramme, occupancyByProgramme));
      persistEvent(
          application,
          rejectedChoice,
          selectedChoice,
          ProgrammeReassignmentOutcome.LOWER_PREFERENCE,
          evidence,
          actorUserId);
      return new RouteResult(
          Optional.of(selectedChoice), ProgrammeReassignmentOutcome.LOWER_PREFERENCE);
    }

    Set<UUID> existingProgrammeIds =
        currentChoices.stream()
            .map(ApplicationProgrammeChoice::getProgrammeId)
            .collect(java.util.stream.Collectors.toSet());
    List<AcademicProgrammeOption> catalogueProgrammes =
        Optional.ofNullable(academicSetupCatalogueClient.getAdmissionsIntake(intakeId).programmes())
            .orElse(List.of());
    ProgrammeHierarchyResolution rejectedHierarchy =
        academicSetupCatalogueClient.getProgrammeHierarchy(rejectedChoice.getProgrammeId());
    List<Map<String, Object>> institutionalEvidence = new ArrayList<>();
    List<QualifiedAlternative> alternatives = new ArrayList<>();
    for (AcademicProgrammeOption programme : catalogueProgrammes) {
      if (existingProgrammeIds.contains(programme.programmeId())) continue;
      if (!hasCapacity(programme.programmeId(), capacityByProgramme, occupancyByProgramme)) {
        institutionalEvidence.add(
            institutionalEvidence(
                programme,
                "NO_AVAILABLE_GENERAL_CAPACITY",
                capacityByProgramme,
                occupancyByProgramme));
        continue;
      }
      AdmissionRequirementSet requirementSet =
          applicableRequirementSet(application, programme.programmeId());
      if (requirementSet == null) {
        institutionalEvidence.add(
            institutionalEvidence(
                programme,
                "NO_APPROVED_REQUIREMENT_SET",
                capacityByProgramme,
                occupancyByProgramme));
        continue;
      }
      if (requirementSet.getAdvancedRulesVersion() != null
          || requirementSet.getAdvancedRulesJson() != null) {
        institutionalEvidence.add(
            institutionalEvidence(
                programme,
                "ADVANCED_RULES_REQUIRE_REVIEW",
                capacityByProgramme,
                occupancyByProgramme));
        continue;
      }
      QualificationEligibilityService.RequirementEvaluation evaluation =
          eligibilityService.evaluateRequirements(application, requirementSet);
      if (!evaluation.missingRequirements().isEmpty()) {
        Map<String, Object> candidate =
            institutionalEvidence(
                programme, "NOT_ELIGIBLE", capacityByProgramme, occupancyByProgramme);
        candidate.put("missingRequirements", evaluation.missingRequirements());
        institutionalEvidence.add(candidate);
        continue;
      }
      ProgrammeHierarchyResolution hierarchy =
          academicSetupCatalogueClient.getProgrammeHierarchy(programme.programmeId());
      int academicDistance = hierarchyDistance(rejectedHierarchy, hierarchy);
      alternatives.add(
          new QualifiedAlternative(
              programme, requirementSet, evaluation, hierarchy, academicDistance));
      Map<String, Object> candidate =
          institutionalEvidence(programme, "QUALIFIED", capacityByProgramme, occupancyByProgramme);
      candidate.put("academicDistance", academicDistance);
      candidate.put("minimumTotalPoints", minimumPoints(requirementSet));
      institutionalEvidence.add(candidate);
    }

    Optional<QualifiedAlternative> selectedAlternative =
        alternatives.stream()
            .sorted(
                Comparator.comparingInt(QualifiedAlternative::academicDistance)
                    .thenComparing(
                        alternative -> minimumPoints(alternative.requirementSet()),
                        Comparator.reverseOrder())
                    .thenComparing(
                        alternative -> alternative.programme().programmeCode(),
                        String.CASE_INSENSITIVE_ORDER))
            .findFirst();
    if (selectedAlternative.isPresent()) {
      QualifiedAlternative selected = selectedAlternative.orElseThrow();
      int nextRank =
          currentChoices.stream()
                  .mapToInt(ApplicationProgrammeChoice::getChoiceRank)
                  .max()
                  .orElse(0)
              + 1;
      ApplicationProgrammeChoice generatedChoice =
          ApplicationProgrammeChoice.admissionsReassignment(
              application, snapshot(selected.programme()), nextRank);
      generatedChoice.recordEvaluation(
          EvaluationStatus.ELIGIBLE,
          "Admissions reassignment automatically qualified after all recorded lower choices were exhausted.");
      generatedChoice = choiceRepository.saveAndFlush(generatedChoice);
      evaluationRepository.save(
          new ApplicationEvaluation(
              application,
              generatedChoice,
              selected.requirementSet(),
              EvaluationStatus.ELIGIBLE,
              selected.evaluation().totalPoints(),
              null,
              json(selected.evaluation().missingRequirementEvidence()),
              json(selected.evaluation().ruleEvidence()),
              clock.instant(),
              actorUserId));
      Map<String, Object> evidence = baseEvidence(rejectedChoice, lowerChoiceEvidence);
      evidence.put("searchStage", "INSTITUTION_ALTERNATIVE");
      evidence.put("institutionalCandidates", institutionalEvidence);
      evidence.put(
          "ordering",
          List.of("ACADEMIC_DISTANCE_ASC", "MINIMUM_POINTS_DESC", "PROGRAMME_CODE_ASC"));
      evidence.put("selectedProgrammeId", selected.programme().programmeId());
      evidence.put("selectedAcademicDistance", selected.academicDistance());
      evidence.put("selectedMinimumTotalPoints", minimumPoints(selected.requirementSet()));
      persistEvent(
          application,
          rejectedChoice,
          generatedChoice,
          ProgrammeReassignmentOutcome.INSTITUTION_ALTERNATIVE,
          evidence,
          actorUserId);
      return new RouteResult(
          Optional.of(generatedChoice), ProgrammeReassignmentOutcome.INSTITUTION_ALTERNATIVE);
    }

    Map<String, Object> evidence = baseEvidence(rejectedChoice, lowerChoiceEvidence);
    evidence.put("searchStage", "APPLICATION_REJECTED");
    evidence.put("institutionalCandidates", institutionalEvidence);
    evidence.put(
        "exhaustionReason", "No eligible programme with available GENERAL capacity was found.");
    persistEvent(
        application,
        rejectedChoice,
        null,
        ProgrammeReassignmentOutcome.APPLICATION_REJECTED,
        evidence,
        actorUserId);
    return new RouteResult(Optional.empty(), ProgrammeReassignmentOutcome.APPLICATION_REJECTED);
  }

  private AdmissionRequirementSet applicableRequirementSet(
      Application application, UUID programmeId) {
    LocalDate effectiveDate = LocalDate.now(clock);
    return requirementSetRepository
        .findApprovedForRouteForUpdate(
            programmeId, application.getApplicationType().getId(), application.getIntakeId())
        .stream()
        .filter(
            set ->
                set.isApprovedAndEffectiveFor(
                    programmeId,
                    application.getApplicationType().getId(),
                    application.getIntakeId(),
                    effectiveDate))
        .max(Comparator.comparing(AdmissionRequirementSet::getEffectiveFrom))
        .orElse(null);
  }

  private boolean hasCapacity(
      UUID programmeId,
      Map<UUID, AdmissionQuota> capacityByProgramme,
      Map<UUID, Long> occupancyByProgramme) {
    AdmissionQuota quota = capacityByProgramme.get(programmeId);
    return quota != null
        && occupancyByProgramme.getOrDefault(programmeId, 0L) < quota.getCapacity();
  }

  private int hierarchyDistance(
      ProgrammeHierarchyResolution left, ProgrammeHierarchyResolution right) {
    List<UUID> leftPath = left.ancestorPath().stream().map(node -> node.id()).toList();
    List<UUID> rightPath = right.ancestorPath().stream().map(node -> node.id()).toList();
    int sharedAncestors = 0;
    while (sharedAncestors < leftPath.size()
        && sharedAncestors < rightPath.size()
        && leftPath.get(sharedAncestors).equals(rightPath.get(sharedAncestors))) {
      sharedAncestors++;
    }
    return leftPath.size() - sharedAncestors + rightPath.size() - sharedAncestors;
  }

  private BigDecimal minimumPoints(AdmissionRequirementSet requirementSet) {
    return Optional.ofNullable(requirementSet.getMinimumTotalPoints()).orElse(BigDecimal.ZERO);
  }

  private ProgrammeSelectionSnapshot snapshot(AcademicProgrammeOption programme) {
    return new ProgrammeSelectionSnapshot(
        programme.programmeId(),
        programme.programmeVersionId(),
        programme.programmeCode(),
        programme.programmeName(),
        programme.awardName(),
        programme.owningAcademicUnitId(),
        programme.owningAcademicUnitName(),
        programme.programmeVersionCode());
  }

  private Map<String, Object> baseEvidence(
      ApplicationProgrammeChoice rejectedChoice, List<Map<String, Object>> lowerChoiceEvidence) {
    Map<String, Object> evidence = new LinkedHashMap<>();
    evidence.put("policy", "ADR-0020");
    evidence.put("rejectedProgrammeId", rejectedChoice.getProgrammeId());
    evidence.put("rejectedChoiceRank", rejectedChoice.getChoiceRank());
    evidence.put("lowerChoices", lowerChoiceEvidence);
    return evidence;
  }

  private Map<String, Object> candidateEvidence(
      UUID programmeId,
      int choiceRank,
      boolean eligible,
      boolean capacityAvailable,
      Map<UUID, AdmissionQuota> capacityByProgramme,
      Map<UUID, Long> occupancyByProgramme) {
    Map<String, Object> evidence =
        capacityEvidence(programmeId, capacityByProgramme, occupancyByProgramme);
    evidence.put("choiceRank", choiceRank);
    evidence.put("eligible", eligible);
    evidence.put("capacityAvailable", capacityAvailable);
    return evidence;
  }

  private Map<String, Object> institutionalEvidence(
      AcademicProgrammeOption programme,
      String result,
      Map<UUID, AdmissionQuota> capacityByProgramme,
      Map<UUID, Long> occupancyByProgramme) {
    Map<String, Object> evidence =
        capacityEvidence(programme.programmeId(), capacityByProgramme, occupancyByProgramme);
    evidence.put("programmeCode", programme.programmeCode());
    evidence.put("result", result);
    return evidence;
  }

  private Map<String, Object> capacityEvidence(
      UUID programmeId,
      Map<UUID, AdmissionQuota> capacityByProgramme,
      Map<UUID, Long> occupancyByProgramme) {
    AdmissionQuota quota = capacityByProgramme.get(programmeId);
    long occupied = occupancyByProgramme.getOrDefault(programmeId, 0L);
    Map<String, Object> evidence = new LinkedHashMap<>();
    evidence.put("programmeId", programmeId);
    evidence.put("quotaType", "GENERAL");
    evidence.put("capacityConfigured", quota != null);
    evidence.put("capacity", quota == null ? 0 : quota.getCapacity());
    evidence.put("occupied", occupied);
    evidence.put("available", quota == null ? 0 : Math.max(0, quota.getCapacity() - occupied));
    return evidence;
  }

  private void persistEvent(
      Application application,
      ApplicationProgrammeChoice rejectedChoice,
      ApplicationProgrammeChoice selectedChoice,
      ProgrammeReassignmentOutcome outcome,
      Map<String, Object> evidence,
      UUID actorUserId) {
    eventRepository.save(
        new ProgrammeReassignmentEvent(
            application,
            rejectedChoice,
            selectedChoice,
            outcome,
            json(evidence),
            actorUserId,
            clock.instant()));
  }

  private String json(Object value) {
    try {
      return objectMapper.writeValueAsString(value);
    } catch (JacksonException exception) {
      throw new IllegalStateException(
          "Programme reassignment evidence could not be serialized.", exception);
    }
  }

  public record RouteResult(
      Optional<ApplicationProgrammeChoice> selectedChoice, ProgrammeReassignmentOutcome outcome) {}

  private record QualifiedAlternative(
      AcademicProgrammeOption programme,
      AdmissionRequirementSet requirementSet,
      QualificationEligibilityService.RequirementEvaluation evaluation,
      ProgrammeHierarchyResolution hierarchy,
      int academicDistance) {}
}
