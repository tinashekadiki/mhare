package zw.ac.uz.emhare.studentrecords.conversion.domain.model;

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
import zw.ac.uz.emhare.common.persistence.AuditableEntity;
import zw.ac.uz.emhare.studentrecords.conversion.*;

/**
 * @author Tinashe K
 */
@Audited
@Entity
@SQLRestriction("deleted_at IS NULL")
@Table(name = "student_status_events")
public class StudentStatusEvent extends AuditableEntity {
  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "student_id", nullable = false)
  private StudentProfile student;

  @Enumerated(EnumType.STRING)
  @Column(name = "from_status", length = 30)
  private StudentStatus fromStatus;

  @Enumerated(EnumType.STRING)
  @Column(name = "to_status", nullable = false, length = 30)
  private StudentStatus toStatus;

  @Column(nullable = false, length = 1000)
  private String reason;

  @Column(name = "changed_by_user_id")
  private UUID changedByUserId;

  @Column(name = "changed_at", nullable = false)
  private Instant changedAt;

  @Column(name = "effective_from")
  private LocalDate effectiveFrom;

  @Column(name = "effective_until")
  private LocalDate effectiveUntil;

  @Column(name = "change_request_id")
  private UUID changeRequestId;

  protected StudentStatusEvent() {}

  public StudentStatusEvent(
      StudentProfile student,
      StudentStatus fromStatus,
      StudentStatus toStatus,
      String reason,
      Instant changedAt) {
    this.student = student;
    this.fromStatus = fromStatus;
    this.toStatus = toStatus;
    this.reason = reason;
    this.changedAt = changedAt;
  }

  public StudentStatusEvent(
      StudentProfile student,
      StudentStatus fromStatus,
      StudentStatus toStatus,
      String reason,
      UUID changedByUserId,
      Instant changedAt,
      LocalDate effectiveFrom,
      LocalDate effectiveUntil,
      UUID changeRequestId) {
    this(student, fromStatus, toStatus, reason, changedAt);
    this.changedByUserId = changedByUserId;
    this.effectiveFrom = effectiveFrom;
    this.effectiveUntil = effectiveUntil;
    this.changeRequestId = changeRequestId;
  }
}
