package zw.ac.uz.emhare.admissions.domain.model;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.envers.Audited;
import zw.ac.uz.emhare.common.persistence.AuditableEntity;

@Audited
@Entity
@Table(name = "intake_choice_change_windows")
@org.hibernate.annotations.SQLRestriction("deleted_at IS NULL")
public class IntakeChoiceChangeWindow extends AuditableEntity {
  @Column(nullable = false, updatable = false)
  private UUID intakeId;

  private Instant opensAt;
  private Instant closesAt;
  private String reason;

  protected IntakeChoiceChangeWindow() {}

  public IntakeChoiceChangeWindow(UUID intakeId) {
    this.intakeId = intakeId;
  }

  public void configure(Instant start, Instant end, String reason) {
    if (reason == null
        || reason.strip().length() < 10
        || reason.length() > 1000
        || (start == null) != (end == null)
        || start != null && !start.isBefore(end))
      throw new IllegalArgumentException(
          "Supply an ordered choice-change period and its reason. Clear both dates to close the period.");
    this.opensAt = start;
    this.closesAt = end;
    this.reason = reason.strip();
  }

  public boolean openAt(Instant now) {
    return opensAt != null && !now.isBefore(opensAt) && now.isBefore(closesAt);
  }

  public Instant opensAt() {
    return opensAt;
  }

  public Instant closesAt() {
    return closesAt;
  }
}
