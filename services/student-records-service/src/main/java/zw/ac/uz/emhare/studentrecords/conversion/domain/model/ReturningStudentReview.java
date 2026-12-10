package zw.ac.uz.emhare.studentrecords.conversion.domain.model;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.*;
import org.hibernate.envers.Audited;
import org.hibernate.type.SqlTypes;
import zw.ac.uz.emhare.common.messaging.AcceptedOfferReadyForConversionEvent;
import zw.ac.uz.emhare.common.persistence.AuditableEntity;

@Audited
@Entity
@Table(name = "returning_student_reviews")
@SQLRestriction("deleted_at IS NULL")
public class ReturningStudentReview extends AuditableEntity {
  @Column(nullable = false, updatable = false)
  private UUID offerId;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(columnDefinition = "jsonb", nullable = false, updatable = false)
  private AcceptedOfferReadyForConversionEvent acceptedOffer;

  private String matchedStudentNumber;
  private String reviewReason;
  private UUID verifiedBy;
  private Instant verifiedAt;

  protected ReturningStudentReview() {}

  public ReturningStudentReview(AcceptedOfferReadyForConversionEvent event) {
    this.offerId = event.offerId();
    this.acceptedOffer = event;
  }

  public AcceptedOfferReadyForConversionEvent event() {
    return acceptedOffer;
  }

  public boolean resolved() {
    return verifiedAt != null;
  }

  public String verifiedNumber() {
    return matchedStudentNumber;
  }

  public void resolve(String number, String reason, UUID actor, Instant now) {
    matchedStudentNumber = number;
    reviewReason = reason;
    verifiedBy = actor;
    verifiedAt = now;
  }
}
