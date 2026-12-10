package zw.ac.uz.emhare.admissions.domain.model;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.envers.Audited;
import org.hibernate.type.SqlTypes;
import zw.ac.uz.emhare.common.persistence.AuditableEntity;

@Audited
@Entity
@Table(name = "application_choice_changes")
@org.hibernate.annotations.SQLRestriction("deleted_at IS NULL")
public class ApplicationChoiceChange extends AuditableEntity {
  private UUID applicationId;
  private UUID requestId;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(columnDefinition = "jsonb")
  private List<ProgrammeChoiceSelection> originalChoices;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(columnDefinition = "jsonb")
  private List<ProgrammeChoiceSelection> requestedChoices;

  private String requestReason;
  private UUID requestedBy;
  private Instant requestedAt;
  private String outcome;
  private String decisionReason;
  private UUID decidedBy;
  private Instant decidedAt;

  protected ApplicationChoiceChange() {}

  public ApplicationChoiceChange(
      UUID applicationId,
      UUID requestId,
      List<ProgrammeChoiceSelection> before,
      List<ProgrammeChoiceSelection> after,
      String reason,
      UUID actor,
      Instant now) {
    if (Objects.equals(before, after))
      throw new IllegalArgumentException("Choose a different programme, rank or entry option.");
    this.applicationId = applicationId;
    this.requestId = Objects.requireNonNull(requestId);
    this.originalChoices = List.copyOf(before);
    this.requestedChoices = List.copyOf(after);
    this.requestReason = reason(reason);
    this.requestedBy = Objects.requireNonNull(actor);
    this.requestedAt = now;
    this.outcome = "PENDING";
  }

  public void decide(boolean approve, String reason, UUID actor, Instant now) {
    if (!outcome.equals("PENDING"))
      throw new IllegalStateException("This request already has a decision.");
    this.decisionReason = reason(reason);
    this.decidedBy = Objects.requireNonNull(actor);
    this.decidedAt = now;
    this.outcome = approve ? "APPROVED" : "REJECTED";
  }

  private static String reason(String text) {
    if (text == null || text.strip().length() < 10 || text.length() > 1000)
      throw new IllegalArgumentException("Give a reason of 10 to 1000 characters.");
    return text.strip();
  }

  public List<ProgrammeChoiceSelection> original() {
    return originalChoices;
  }

  public List<ProgrammeChoiceSelection> requested() {
    return requestedChoices;
  }

  public String outcome() {
    return outcome;
  }

  public String requestReason() {
    return requestReason;
  }

  public String decisionReason() {
    return decisionReason;
  }

  public Instant requestedAt() {
    return requestedAt;
  }

  public Instant decidedAt() {
    return decidedAt;
  }
}
