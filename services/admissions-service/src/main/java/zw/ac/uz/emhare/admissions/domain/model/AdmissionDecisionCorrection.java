package zw.ac.uz.emhare.admissions.domain.model;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.*;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.envers.Audited;
import zw.ac.uz.emhare.common.persistence.MakerCheckerEntity;

/** Records the original decision and its independent review. @author Tinashe K */
@Entity
@Audited
@SQLRestriction("deleted_at IS NULL")
@Table(name = "admission_decision_corrections")
public class AdmissionDecisionCorrection extends MakerCheckerEntity {
  private UUID applicationId, requestId, requestedBy, decidedBy;

  @Enumerated(EnumType.STRING)
  private ApplicationStatus originalStatus;

  private long applicationVersion;
  private Instant requestedAt, decidedAt;
  private String evidence, decisionReason, state;
  private UUID confirmedOfferId,
      confirmedStudentId,
      registryRecordId,
      registryActor,
      financeRecordId,
      financeActor;
  private Instant registryAt, financeAt;
  private String registryAction, registryReason, financeAction, financeReason;

  public void acknowledgeRegistry(
      UUID offer,
      UUID student,
      String action,
      UUID recordId,
      String basis,
      UUID actor,
      Instant at) {
    if (!"AWAITING_REGISTRY".equals(state))
      throw new IllegalStateException("Registry has already decided this case.");
    registryReason = reason(basis);
    confirmedOfferId = Objects.requireNonNull(offer);
    confirmedStudentId = Objects.requireNonNull(student);
    registryAction = Objects.requireNonNull(action);
    registryRecordId = recordId;
    registryActor = Objects.requireNonNull(actor);
    registryAt = Objects.requireNonNull(at);
    state = "AWAITING_FINANCE";
  }

  public void acknowledgeFinance(
      String action, UUID recordId, String basis, UUID actor, Instant at) {
    if (!"AWAITING_FINANCE".equals(state))
      throw new IllegalStateException("Registry must decide before Finance.");
    financeReason = reason(basis);
    financeAction = Objects.requireNonNull(action);
    financeRecordId = recordId;
    financeActor = Objects.requireNonNull(actor);
    financeAt = Objects.requireNonNull(at);
    state = "RECONCILED";
  }

  public UUID applicationId() {
    return applicationId;
  }

  public UUID confirmedOfferId() {
    return confirmedOfferId;
  }

  public UUID confirmedStudentId() {
    return confirmedStudentId;
  }

  public record Acknowledgement(
      String action, UUID recordId, String reason, UUID actor, Instant confirmedAt) {}

  public Acknowledgement acknowledgement(boolean registry) {
    if (registry)
      return registryAt == null
          ? null
          : new Acknowledgement(
              registryAction, registryRecordId, registryReason, registryActor, registryAt);
    return financeAt == null
        ? null
        : new Acknowledgement(
            financeAction, financeRecordId, financeReason, financeActor, financeAt);
  }

  protected AdmissionDecisionCorrection() {}

  public AdmissionDecisionCorrection(
      UUID applicationId,
      UUID requestId,
      ApplicationStatus status,
      long version,
      String evidence,
      UUID requester,
      Instant now) {
    if (!correctable(status))
      throw new IllegalStateException("There is no admissions decision to correct at this stage.");
    this.applicationId = Objects.requireNonNull(applicationId);
    this.requestId = Objects.requireNonNull(requestId);
    this.originalStatus = status;
    this.applicationVersion = version;
    this.evidence = reason(evidence);
    this.requestedBy = Objects.requireNonNull(requester);
    this.requestedAt = now;
    this.state = "PENDING";
  }

  public static boolean correctable(ApplicationStatus status) {
    return switch (status) {
      case UNDER_REVIEW,
              ELIGIBLE,
              NOT_ELIGIBLE,
              UNDER_ACADEMIC_REVIEW,
              ADMITTED,
              REJECTED,
              OFFERED,
              ACCEPTED,
              DECLINED,
              CONVERTED ->
          true;
      default -> false;
    };
  }

  public void decide(
      boolean approve, String basis, UUID actor, Instant now, boolean handedToRegistry) {
    if (!"PENDING".equals(state)) throw new IllegalStateException("A decision already exists.");
    requireDecisionActor(
        "decision", actor, "The maker cannot decide this correction.", requestedBy);
    decisionReason = reason(basis);
    decidedBy = actor;
    decidedAt = now;
    state = approve ? (handedToRegistry ? "AWAITING_REGISTRY" : "APPLIED") : "REJECTED";
  }

  private static String reason(String text) {
    if (text == null || text.strip().length() < 10 || text.length() > 1000)
      throw new IllegalArgumentException(
          "Record the supporting evidence in 10 to 1000 characters.");
    return text.strip();
  }

  public UUID requestedBy() {
    return requestedBy;
  }

  public UUID decidedBy() {
    return decidedBy;
  }

  public Instant requestedAt() {
    return requestedAt;
  }

  public Instant decidedAt() {
    return decidedAt;
  }

  public long applicationVersion() {
    return applicationVersion;
  }

  public String evidence() {
    return evidence;
  }

  public String decisionReason() {
    return decisionReason;
  }

  public String state() {
    return state;
  }

  public ApplicationStatus originalStatus() {
    return originalStatus;
  }
}
