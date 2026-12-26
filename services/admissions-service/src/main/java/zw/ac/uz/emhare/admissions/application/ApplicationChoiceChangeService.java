package zw.ac.uz.emhare.admissions.application;

import java.time.*;
import java.util.*;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.admissions.application.ApplicantApplicationWorkspaceService.*;
import zw.ac.uz.emhare.admissions.domain.model.*;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.*;
import zw.ac.uz.emhare.admissions.integration.AcademicSetupCatalogueClient;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient.CoreCurrentUserProfile;
import zw.ac.uz.emhare.common.persistence.AuditDescription;

/**
 * Ordered preferences stay in the case until the requested amendment is approved. @author Tinashe K
 */
@Service
@Transactional
public class ApplicationChoiceChangeService {
  public record Window(Instant opensAt, Instant closesAt, Long version) {}

  public record Change(
      UUID id,
      List<ProgrammeChoiceSelection> original,
      List<ProgrammeChoiceSelection> requested,
      String requestReason,
      String outcome,
      String decisionReason,
      Instant requestedAt,
      Instant decidedAt) {}

  public record CaseView(
      boolean canRequest,
      int maximumChoices,
      List<AssistedProgrammeOption> options,
      List<ProgrammeChoiceSelection> current,
      List<Change> history,
      long totalElements) {}

  private final IntakeChoiceChangeWindowRepository windows;
  private final ApplicationChoiceChangeRepository changes;
  private final ApplicationRepository cases;
  private final AcademicSetupCatalogueClient academic;
  private final ApplicantApplicationWorkspaceService workspace;
  private final ProgrammeChoiceDecisionRepository decisions;
  private final AcademicReviewRepository reviews;
  private final ApplicationStatusEventRepository history;
  private final AdmissionsRollingWorkflowService workflow;
  private final Clock clock;
  private final zw.ac.uz.emhare.common.persistence.RegisterReader reader;

  public ApplicationChoiceChangeService(
      IntakeChoiceChangeWindowRepository windows,
      ApplicationChoiceChangeRepository changes,
      ApplicationRepository cases,
      AcademicSetupCatalogueClient academic,
      ApplicantApplicationWorkspaceService workspace,
      ProgrammeChoiceDecisionRepository decisions,
      AcademicReviewRepository reviews,
      ApplicationStatusEventRepository history,
      AdmissionsRollingWorkflowService workflow,
      Clock clock,
      zw.ac.uz.emhare.common.persistence.RegisterReader reader) {
    this.reader = reader;
    this.windows = windows;
    this.changes = changes;
    this.cases = cases;
    this.academic = academic;
    this.workspace = workspace;
    this.decisions = decisions;
    this.reviews = reviews;
    this.history = history;
    this.workflow = workflow;
    this.clock = clock;
  }

  public Window window(UUID id) {
    return windows.findByIntakeId(id).map(this::windowView).orElse(new Window(null, null, null));
  }

  public Window configure(UUID intakeId, Instant from, Instant until, Long version, String reason) {
    if ("ARCHIVED".equals(academic.getAdmissionsIntake(intakeId).status()))
      throw new IllegalStateException("Archived intake settings are locked.");
    var current = windows.findByIntakeId(intakeId);
    if (!Objects.equals(current.map(IntakeChoiceChangeWindow::getVersion).orElse(null), version))
      throw new IllegalStateException("The change period was updated. Refresh the intake.");
    var row = current.orElseGet(() -> new IntakeChoiceChangeWindow(intakeId));
    row.configure(
        from,
        until,
        AuditDescription.change(
            reason, "Programme choice-change period set.", current.isPresent()));
    return windowView(windows.saveAndFlush(row));
  }

  private Window windowView(IntakeChoiceChangeWindow row) {
    return new Window(row.opensAt(), row.closesAt(), row.getVersion());
  }

  public CaseView inspect(
      UUID caseId, CoreCurrentUserProfile profile, boolean staff, Map<String, String> params) {
    var application = load(caseId);
    authorize(application, profile, staff);
    var page =
        reader.read(
            ApplicationChoiceChange.class,
            "from ApplicationChoiceChange r where r.applicationId=:application and r.deletedAt is"
                + " null",
            Map.of("application", caseId),
            Map.of(
                "status",
                List.of("r.outcome"),
                "requestedAt",
                List.of("r.requestedAt"),
                "reason",
                List.of("r.requestReason", "r.decisionReason")),
            "r.requestedAt desc",
            params,
            zw.ac.uz.emhare.common.persistence.RegisterQuery.page(
                Integer.parseInt(params.getOrDefault("page", "0")),
                Integer.parseInt(params.getOrDefault("size", "25"))));
    var previous = page.stream().map(this::changeView).toList();
    var current = workspace.savedPreferenceOrder(caseId);
    var referenced = new LinkedHashSet<UUID>();
    current.forEach(item -> referenced.add(item.programmeId()));
    for (var change : previous) {
      change.original().forEach(item -> referenced.add(item.programmeId()));
      change.requested().forEach(item -> referenced.add(item.programmeId()));
    }
    return new CaseView(
        !staff
            && open(application)
            && undecided(application)
            && !changes.existsByApplicationIdAndOutcome(caseId, "PENDING"),
        application.getMaximumProgrammeChoices(),
        workspace.programmeOptionsForCase(caseId, List.copyOf(referenced)),
        current,
        previous,
        page.getTotalElements());
  }

  public void request(
      UUID caseId,
      CoreCurrentUserProfile profile,
      UUID requestId,
      List<ProgrammeChoiceSelection> proposed,
      String reason) {
    var application = load(caseId);
    authorize(application, profile, false);
    var previous = changes.findByApplicationIdAndRequestId(caseId, requestId);
    if (previous.isPresent()) {
      if (!Objects.equals(previous.get().requested(), proposed)
          || !Objects.equals(previous.get().requestReason(), reason.trim()))
        throw new IllegalStateException(
            "This request identifier was already used for different choices.");
      return;
    }
    if (!open(application) || !undecided(application))
      throw new IllegalStateException(
          "Choice changes require an open period and a confirmed, undecided application.");
    if (changes.existsByApplicationIdAndOutcome(caseId, "PENDING"))
      throw new IllegalStateException("A choice request is already awaiting review.");
    workspace.checkProgrammeSelections(application, proposed);
    changes.save(
        new ApplicationChoiceChange(
            caseId,
            requestId,
            workspace.savedPreferenceOrder(caseId),
            proposed,
            reason,
            profile.user().id(),
            clock.instant()));
  }

  public void decide(
      UUID caseId, UUID changeId, CoreCurrentUserProfile profile, boolean approved, String reason) {
    var application = load(caseId);
    authorize(application, profile, true);
    var row =
        changes
            .findByApplicationIdAndId(caseId, changeId)
            .orElseThrow(() -> new IllegalArgumentException("Choice request not found."));
    if (row.outcome().equals(approved ? "APPROVED" : "REJECTED")) return;
    if (approved
        && (!undecided(application)
            || !workspace.savedPreferenceOrder(caseId).equals(row.original())))
      throw new IllegalStateException(
          "This application has a decision or its original preferences have changed.");
    var actor = profile.user().id();
    var now = clock.instant();
    row.decide(approved, reason, actor, now);
    changes.saveAndFlush(row);
    if (!approved) return;
    var previous = application.getStatus();
    reviews.findAllByApplicationIdAndDeletedAtIsNullOrderByCreatedAtDesc(caseId).stream()
        .filter(
            review ->
                review.getStatus() != AcademicReviewStatus.COMPLETED
                    && review.getStatus() != AcademicReviewStatus.CANCELLED)
        .forEach(
            review -> {
              review.cancel(now);
              review.markDeleted(actor);
            });
    application.returnForChoiceChecks(reason);
    cases.saveAndFlush(application);
    workspace.storeProgrammeChoices(application, actor, row.requested(), row.getId());
    history.save(
        new ApplicationStatusEvent(
            application, previous, application.getStatus(), reason.strip(), actor));
    workflow.recalculateEligibility(caseId, actor);
  }

  private boolean undecided(Application application) {
    return application.permitsUndecidedChoiceChange()
        && decisions
            .findAllByApplicationIdAndDeletedAtIsNullOrderByDecidedAtDesc(application.getId())
            .isEmpty();
  }

  private boolean open(Application application) {
    return windows
        .findByIntakeId(application.getIntakeId())
        .map(w -> w.openAt(clock.instant()))
        .orElse(false);
  }

  private Application load(UUID id) {
    return cases
        .lockActiveApplication(id)
        .orElseThrow(() -> new IllegalArgumentException("Application not found."));
  }

  private void authorize(Application a, CoreCurrentUserProfile p, boolean staff) {
    if (!staff && a.getApplicant().getUserId().equals(p.user().id())) return;
    if (staff
        && p.hasCapability("ADMISSIONS_CHOICE_CHANGE_DECIDE")
        && (p.hasCapability("ADMISSIONS_CASE_READ")
            || p.hasCapability("ADMISSIONS_APPLICATION_REVIEW")
            || a.isResearchCase() && p.hasCapability("ADMISSIONS_RESEARCH_CASE_READ"))) return;
    throw new AccessDeniedException("This choice request is outside your assignment.");
  }

  private Change changeView(ApplicationChoiceChange row) {
    return new Change(
        row.getId(),
        row.original(),
        row.requested(),
        row.requestReason(),
        row.outcome(),
        row.decisionReason(),
        row.requestedAt(),
        row.decidedAt());
  }
}
