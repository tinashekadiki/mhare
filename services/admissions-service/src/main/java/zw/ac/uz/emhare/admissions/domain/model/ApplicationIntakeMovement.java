package zw.ac.uz.emhare.admissions.domain.model;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.*;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.envers.Audited;
import zw.ac.uz.emhare.common.persistence.AuditableEntity;

/** The signed origin and destination of one completed move. @author Tinashe K */
@Entity
@Audited
@SQLRestriction("deleted_at IS NULL")
@Table(name = "application_intake_movements")
public class ApplicationIntakeMovement extends AuditableEntity {
  private UUID applicationId, requestId, originIntakeId, destinationIntakeId, actorUserId;

  @Enumerated(EnumType.STRING)
  private ApplicationStatus originalStatus;

  private long applicationVersion;
  private String reason, feeDisposition, paymentReference;
  private Instant movedAt;

  protected ApplicationIntakeMovement() {}

  public ApplicationIntakeMovement(
      UUID applicationId,
      UUID requestId,
      UUID origin,
      UUID destination,
      ApplicationStatus originalStatus,
      long version,
      UUID actor,
      String reason,
      Instant movedAt,
      String feeDisposition,
      String paymentReference) {
    if (!permits(originalStatus) || Objects.equals(origin, destination))
      throw new IllegalStateException(
          "Choose another intake for an undecided or accepted application.");
    if (reason == null || reason.strip().length() < 10 || reason.length() > 1000)
      throw new IllegalArgumentException("Record the move reason in 10 to 1000 characters.");
    this.applicationId = Objects.requireNonNull(applicationId);
    this.requestId = Objects.requireNonNull(requestId);
    this.originIntakeId = Objects.requireNonNull(origin);
    this.destinationIntakeId = Objects.requireNonNull(destination);
    this.originalStatus = originalStatus;
    this.applicationVersion = version;
    this.actorUserId = Objects.requireNonNull(actor);
    this.reason = reason.strip();
    this.movedAt = Objects.requireNonNull(movedAt);
    this.feeDisposition = Objects.requireNonNull(feeDisposition);
    this.paymentReference = paymentReference;
  }

  public static boolean permits(ApplicationStatus status) {
    return switch (status) {
      case DRAFT,
              SUBMITTED,
              PAYMENT_PENDING,
              INCOMPLETE,
              UNDER_REVIEW,
              ELIGIBLE,
              NOT_ELIGIBLE,
              UNDER_ACADEMIC_REVIEW,
              ACCEPTED ->
          true;
      default -> false;
    };
  }

  public boolean matches(UUID origin, UUID destination, UUID actor, String evidence) {
    return originIntakeId.equals(origin)
        && destinationIntakeId.equals(destination)
        && actorUserId.equals(actor)
        && reason.equals(evidence.strip());
  }

  public UUID origin() {
    return originIntakeId;
  }

  public UUID destination() {
    return destinationIntakeId;
  }

  public Instant movedAt() {
    return movedAt;
  }

  public String feeDisposition() {
    return feeDisposition;
  }

  public String reason() {
    return reason;
  }
}
