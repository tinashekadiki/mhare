package zw.ac.uz.emhare.studentrecords.lifecycle.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.envers.Audited;
import zw.ac.uz.emhare.common.persistence.MakerCheckerEntity;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProfile;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentStatus;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentType;

/**
 * @author Tinashe K
 */
@Audited
@Entity
@SQLRestriction("deleted_at IS NULL")
@Table(name = "student_lifecycle_change_requests")
public class StudentLifecycleChangeRequest extends MakerCheckerEntity {

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "student_id", nullable = false)
  private StudentProfile student;

  @Enumerated(EnumType.STRING)
  @Column(name = "request_type", nullable = false, length = 30)
  private StudentLifecycleRequestType requestType;

  @Enumerated(EnumType.STRING)
  @Column(name = "requested_status", length = 30)
  private StudentStatus requestedStatus;

  @Enumerated(EnumType.STRING)
  @Column(name = "requested_student_type_code", length = 30)
  private StudentType requestedStudentType;

  @Column(name = "effective_from")
  private LocalDate effectiveFrom;

  @Column(name = "effective_until")
  private LocalDate effectiveUntil;

  @Column(nullable = false, length = 1000)
  private String reason;

  @Enumerated(EnumType.STRING)
  @Column(name = "request_status", nullable = false, length = 30)
  private StudentLifecycleRequestStatus requestStatus;

  @Column(name = "requested_by_user_id", nullable = false)
  private UUID requestedByUserId;

  @Column(name = "requested_at", nullable = false)
  private Instant requestedAt;

  @Column(name = "decided_by_user_id")
  private UUID decidedByUserId;

  @Column(name = "decided_at")
  private Instant decidedAt;

  @Column(name = "decision_reason", length = 1000)
  private String decisionReason;

  @Column(name = "applied_at")
  private Instant appliedAt;

  protected StudentLifecycleChangeRequest() {}

  public static StudentLifecycleChangeRequest statusChange(
      StudentProfile student,
      StudentStatus requestedStatus,
      LocalDate effectiveFrom,
      LocalDate effectiveUntil,
      String reason,
      UUID requestedByUserId,
      Instant requestedAt) {
    if (requestedStatus == null || requestedStatus == StudentStatus.PROVISIONING) {
      throw new IllegalArgumentException("A governed student status is required.");
    }
    StudentLifecycleChangeRequest request =
        pending(student, reason, requestedByUserId, requestedAt);
    request.requestType = StudentLifecycleRequestType.STATUS_CHANGE;
    request.requestedStatus = requestedStatus;
    request.effectiveFrom = effectiveFrom;
    request.effectiveUntil = effectiveUntil;
    request.validateEffectivity();
    return request;
  }

  public static StudentLifecycleChangeRequest studentTypeChange(
      StudentProfile student,
      StudentType requestedStudentType,
      String reason,
      UUID requestedByUserId,
      Instant requestedAt) {
    if (requestedStudentType == null) {
      throw new IllegalArgumentException("Student type is required.");
    }
    StudentLifecycleChangeRequest request =
        pending(student, reason, requestedByUserId, requestedAt);
    request.requestType = StudentLifecycleRequestType.STUDENT_TYPE_CHANGE;
    request.requestedStudentType = requestedStudentType;
    return request;
  }

  private static StudentLifecycleChangeRequest pending(
      StudentProfile student, String reason, UUID requestedByUserId, Instant requestedAt) {
    if (student == null || requestedByUserId == null || requestedAt == null) {
      throw new IllegalArgumentException("Student, requester, and request time are required.");
    }
    StudentLifecycleChangeRequest request = new StudentLifecycleChangeRequest();
    request.student = student;
    request.reason = requireText(reason, "Reason");
    request.requestedByUserId = requestedByUserId;
    request.requestedAt = requestedAt;
    request.requestStatus = StudentLifecycleRequestStatus.PENDING;
    return request;
  }

  public void approveAndApply(UUID decisionUserId, String decisionReason, Instant decidedAt) {
    requirePendingDecision(decisionUserId, decidedAt);
    this.decidedByUserId = decisionUserId;
    this.decidedAt = decidedAt;
    this.decisionReason = requireText(decisionReason, "Decision reason");
    this.appliedAt = decidedAt;
    this.requestStatus = StudentLifecycleRequestStatus.APPLIED;
  }

  public void reject(UUID decisionUserId, String decisionReason, Instant decidedAt) {
    requirePendingDecision(decisionUserId, decidedAt);
    this.decidedByUserId = decisionUserId;
    this.decidedAt = decidedAt;
    this.decisionReason = requireText(decisionReason, "Decision reason");
    this.requestStatus = StudentLifecycleRequestStatus.REJECTED;
  }

  private void requirePendingDecision(UUID decisionUserId, Instant decidedAt) {
    if (requestStatus != StudentLifecycleRequestStatus.PENDING) {
      throw new IllegalStateException("Only a pending lifecycle request can be decided.");
    }
    if (decisionUserId == null || decidedAt == null) {
      throw new IllegalArgumentException("Decision maker and decision time are required.");
    }
    if (!recordDecisionIfAllowed("decision", decisionUserId, requestedByUserId)) {
      throw new IllegalStateException("The requester cannot decide the same lifecycle change.");
    }
  }

  private void validateEffectivity() {
    if (effectiveFrom != null && effectiveUntil != null && effectiveUntil.isBefore(effectiveFrom)) {
      throw new IllegalArgumentException("Effective end date cannot precede the start date.");
    }
  }

  private static String requireText(String value, String label) {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException(label + " is required.");
    }
    return value.trim();
  }

  public StudentProfile getStudent() {
    return student;
  }

  public StudentLifecycleRequestType getRequestType() {
    return requestType;
  }

  public StudentStatus getRequestedStatus() {
    return requestedStatus;
  }

  public StudentType getRequestedStudentType() {
    return requestedStudentType;
  }

  public LocalDate getEffectiveFrom() {
    return effectiveFrom;
  }

  public LocalDate getEffectiveUntil() {
    return effectiveUntil;
  }

  public String getReason() {
    return reason;
  }

  public StudentLifecycleRequestStatus getRequestStatus() {
    return requestStatus;
  }

  public UUID getRequestedByUserId() {
    return requestedByUserId;
  }

  public Instant getRequestedAt() {
    return requestedAt;
  }

  public UUID getDecidedByUserId() {
    return decidedByUserId;
  }

  public Instant getDecidedAt() {
    return decidedAt;
  }

  public String getDecisionReason() {
    return decisionReason;
  }

  public Instant getAppliedAt() {
    return appliedAt;
  }
}
