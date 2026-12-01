package zw.ac.uz.emhare.admissions.domain.model;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.envers.Audited;
import org.hibernate.type.SqlTypes;
import zw.ac.uz.emhare.common.persistence.AuditableEntity;

/** Immutable evidence of one capacity-aware post-rejection routing search. @author Tinashe K */
@Audited
@Entity
@Table(name = "programme_reassignment_events")
@SQLRestriction("deleted_at IS NULL")
public class ProgrammeReassignmentEvent extends AuditableEntity {
  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "application_id", nullable = false)
  private Application application;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "rejected_programme_choice_id", nullable = false)
  private ApplicationProgrammeChoice rejectedProgrammeChoice;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "selected_programme_choice_id")
  private ApplicationProgrammeChoice selectedProgrammeChoice;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 40)
  private ProgrammeReassignmentOutcome outcome;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "evidence_json", nullable = false, columnDefinition = "jsonb")
  private String evidenceJson;

  @Column(name = "routed_by_user_id", nullable = false)
  private UUID routedByUserId;

  @Column(name = "routed_at", nullable = false)
  private Instant routedAt;

  protected ProgrammeReassignmentEvent() {}

  public ProgrammeReassignmentEvent(
      Application application,
      ApplicationProgrammeChoice rejectedProgrammeChoice,
      ApplicationProgrammeChoice selectedProgrammeChoice,
      ProgrammeReassignmentOutcome outcome,
      String evidenceJson,
      UUID routedByUserId,
      Instant routedAt) {
    this.application = Objects.requireNonNull(application, "Application is required.");
    this.rejectedProgrammeChoice =
        Objects.requireNonNull(rejectedProgrammeChoice, "Rejected programme choice is required.");
    this.outcome = Objects.requireNonNull(outcome, "Reassignment outcome is required.");
    this.selectedProgrammeChoice = selectedProgrammeChoice;
    if ((outcome == ProgrammeReassignmentOutcome.APPLICATION_REJECTED)
        != (selectedProgrammeChoice == null)) {
      throw new IllegalArgumentException(
          "A selected programme choice is required exactly when reassignment succeeds.");
    }
    if (evidenceJson == null || evidenceJson.isBlank()) {
      throw new IllegalArgumentException("Reassignment evidence is required.");
    }
    this.evidenceJson = evidenceJson;
    this.routedByUserId = Objects.requireNonNull(routedByUserId, "Routing actor is required.");
    this.routedAt = Objects.requireNonNull(routedAt, "Routing time is required.");
  }

  public Application getApplication() {
    return application;
  }

  public ApplicationProgrammeChoice getRejectedProgrammeChoice() {
    return rejectedProgrammeChoice;
  }

  public ApplicationProgrammeChoice getSelectedProgrammeChoice() {
    return selectedProgrammeChoice;
  }

  public ProgrammeReassignmentOutcome getOutcome() {
    return outcome;
  }

  public String getEvidenceJson() {
    return evidenceJson;
  }

  public UUID getRoutedByUserId() {
    return routedByUserId;
  }

  public Instant getRoutedAt() {
    return routedAt;
  }
}
