package zw.ac.uz.emhare.admissions.application;

import jakarta.transaction.Transactional;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import zw.ac.uz.emhare.admissions.domain.model.AcademicReviewStatus;
import zw.ac.uz.emhare.admissions.domain.model.Application;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationProgrammeChoice;
import zw.ac.uz.emhare.admissions.domain.model.ProgrammeChoiceSelection;
import zw.ac.uz.emhare.admissions.domain.model.ProgrammeChoiceStatus;
import zw.ac.uz.emhare.admissions.domain.model.ProgrammeReassignmentEvent;
import zw.ac.uz.emhare.admissions.domain.model.ProgrammeReassignmentOutcome;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.AcademicReviewRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.AdmissionOfferRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationProgrammeChoiceRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ProgrammeReassignmentEventRepository;

/**
 * Admissions assigns a programme as the application's only open route (ADR-0034). The applicant's
 * undecided preferences are superseded, not rewritten. @author Tinashe K
 */
@Service
public class AdmissionsProgrammeAssignmentService {
  static final String SUPERSEDED_REASON = "Superseded by Admissions programme assignment.";

  private final ApplicationRepository applicationRepository;
  private final ApplicationProgrammeChoiceRepository choiceRepository;
  private final AcademicReviewRepository reviewRepository;
  private final AdmissionOfferRepository offerRepository;
  private final ProgrammeReassignmentEventRepository eventRepository;
  private final ApplicantApplicationWorkspaceService workspaceService;
  private final AdmissionsRollingWorkflowService workflowService;
  private final ObjectMapper objectMapper;
  private final Clock clock;

  public AdmissionsProgrammeAssignmentService(
      ApplicationRepository applicationRepository,
      ApplicationProgrammeChoiceRepository choiceRepository,
      AcademicReviewRepository reviewRepository,
      AdmissionOfferRepository offerRepository,
      ProgrammeReassignmentEventRepository eventRepository,
      ApplicantApplicationWorkspaceService workspaceService,
      AdmissionsRollingWorkflowService workflowService,
      ObjectMapper objectMapper,
      Clock clock) {
    this.applicationRepository = applicationRepository;
    this.choiceRepository = choiceRepository;
    this.reviewRepository = reviewRepository;
    this.offerRepository = offerRepository;
    this.eventRepository = eventRepository;
    this.workspaceService = workspaceService;
    this.workflowService = workflowService;
    this.objectMapper = objectMapper;
    this.clock = clock;
  }

  @Transactional
  public AssignmentResult assign(
      UUID applicationId,
      UUID programmeId,
      List<UUID> entryOptionIds,
      String reason,
      UUID actorUserId) {
    String assignmentReason = requiredReason(reason);
    if (programmeId == null) throw new IllegalArgumentException("Select a programme to assign.");
    Application application =
        applicationRepository
            .lockActiveApplication(applicationId)
            .orElseThrow(() -> new IllegalArgumentException("Application not found."));
    if (!application.permitsProgrammeAssignment()) {
      throw new IllegalStateException(
          "A programme can only be assigned before an admission decision.");
    }
    if (!offerRepository
        .findAllByApplicationIdAndDeletedAtIsNullOrderByCreatedAtDesc(applicationId)
        .isEmpty()) {
      throw new IllegalStateException("A programme cannot be assigned after an offer exists.");
    }
    List<ApplicationProgrammeChoice> choices =
        choiceRepository.findAllByApplicationIdOrderByChoiceRankAsc(applicationId).stream()
            .filter(choice -> !choice.isDeleted())
            .toList();
    if (choices.stream().anyMatch(choice -> programmeId.equals(choice.getProgrammeId()))) {
      throw new IllegalArgumentException("This programme is already on the application.");
    }
    if (choices.isEmpty()) {
      throw new IllegalStateException("The application has no programme choice to replace.");
    }
    ApplicationProgrammeChoice replaced = replacedChoice(choices);

    reviewRepository
        .findAllByApplicationIdAndDeletedAtIsNullOrderByCreatedAtDesc(applicationId)
        .stream()
        .filter(
            review ->
                review.getStatus() != AcademicReviewStatus.COMPLETED
                    && review.getStatus() != AcademicReviewStatus.CANCELLED)
        .forEach(
            review -> {
              review.cancel(clock.instant());
              reviewRepository.save(review);
            });
    List<ApplicationProgrammeChoice> superseded = new ArrayList<>();
    for (ApplicationProgrammeChoice choice : choices) {
      if (!choice.isUndecided()) continue;
      choice.supersedeByAdmissionsAssignment(SUPERSEDED_REASON);
      superseded.add(choice);
    }
    choiceRepository.saveAllAndFlush(superseded);

    int nextRank =
        choices.stream().mapToInt(ApplicationProgrammeChoice::getChoiceRank).max().orElse(0) + 1;
    ApplicationProgrammeChoice assigned =
        workspaceService.appendAssignedProgramme(
            application,
            new ProgrammeChoiceSelection(
                programmeId, entryOptionIds == null ? List.of() : entryOptionIds),
            nextRank);
    boolean reviewOpened =
        workflowService.openAssignedProgramme(application, assigned, actorUserId);

    Map<String, Object> evidence = new LinkedHashMap<>();
    evidence.put("policy", "ADR-0034");
    evidence.put("reason", assignmentReason);
    evidence.put("applicationStatus", application.getStatus().name());
    evidence.put("replacedProgrammeId", replaced.getProgrammeId());
    evidence.put("replacedChoiceRank", replaced.getChoiceRank());
    evidence.put(
        "supersededChoices",
        superseded.stream()
            .map(
                choice ->
                    Map.of(
                        "programmeChoiceId", choice.getId(),
                        "programmeId", choice.getProgrammeId(),
                        "choiceRank", choice.getChoiceRank()))
            .toList());
    evidence.put("assignedProgrammeId", assigned.getProgrammeId());
    evidence.put("assignedProgrammeCode", assigned.getProgrammeCode());
    evidence.put("assignedChoiceRank", assigned.getChoiceRank());
    evidence.put("facultySelectionOpened", reviewOpened);
    eventRepository.save(
        new ProgrammeReassignmentEvent(
            application,
            replaced,
            assigned,
            ProgrammeReassignmentOutcome.ADMISSIONS_ASSIGNMENT,
            json(evidence),
            actorUserId,
            clock.instant()));
    return new AssignmentResult(assigned.getId(), assigned.getChoiceRank(), reviewOpened);
  }

  /** The choice the assignment replaces: the one under review, else the latest recorded choice. */
  private ApplicationProgrammeChoice replacedChoice(List<ApplicationProgrammeChoice> choices) {
    return choices.stream()
        .filter(choice -> choice.getChoiceStatus() == ProgrammeChoiceStatus.UNDER_ACADEMIC_REVIEW)
        .findFirst()
        .orElseGet(
            () ->
                choices.stream()
                    .filter(ApplicationProgrammeChoice::isUndecided)
                    .min(Comparator.comparingInt(ApplicationProgrammeChoice::getChoiceRank))
                    .orElseGet(
                        () ->
                            choices.stream()
                                .max(
                                    Comparator.comparingInt(
                                        ApplicationProgrammeChoice::getChoiceRank))
                                .orElseThrow()));
  }

  private static String requiredReason(String reason) {
    if (reason == null || reason.isBlank()) {
      throw new IllegalArgumentException("A reason is required to assign a programme.");
    }
    String trimmed = reason.trim();
    if (trimmed.length() > 1000) {
      throw new IllegalArgumentException("The reason must be at most 1000 characters.");
    }
    return trimmed;
  }

  private String json(Object value) {
    try {
      return objectMapper.writeValueAsString(value);
    } catch (JacksonException exception) {
      throw new IllegalStateException(
          "Programme assignment evidence could not be serialized.", exception);
    }
  }

  public record AssignmentResult(
      UUID programmeChoiceId, int choiceRank, boolean facultySelectionOpened) {}
}
