package zw.ac.uz.emhare.finance.payment.domain.model;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.util.UUID;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.envers.Audited;
import zw.ac.uz.emhare.common.persistence.AuditableEntity;

@Entity
@Audited
@Table(name = "ecocash_payment_attempts")
@SQLRestriction("deleted_at IS NULL")
public class EcoCashAttempt extends AuditableEntity {
  @Column(nullable = false, updatable = false)
  private UUID paymentReferenceId;

  @Column(nullable = false, updatable = false)
  private UUID requestId;

  @Column(nullable = false, updatable = false)
  private String correlator;

  @Column(nullable = false, updatable = false)
  private String referenceCode;

  @Column(nullable = false, updatable = false, precision = 12, scale = 2)
  private BigDecimal amount;

  @Column(nullable = false, updatable = false, length = 3)
  private String currency;

  @Column(nullable = false, updatable = false, length = 9)
  private String subscriber;

  @Column(nullable = false)
  private String state;

  private String providerReference;

  protected EcoCashAttempt() {}

  public EcoCashAttempt(
      UUID paymentReferenceId,
      UUID requestId,
      String referenceCode,
      BigDecimal amount,
      String currency,
      String subscriber) {
    this.paymentReferenceId = paymentReferenceId;
    this.requestId = requestId;
    this.correlator = UUID.randomUUID().toString();
    this.referenceCode = referenceCode;
    this.amount = amount;
    this.currency = currency;
    this.subscriber = phone(subscriber);
    this.state = "PENDING";
  }

  public static String phone(String raw) {
    String number =
        raw == null ? "" : raw.replaceAll("[\\s()-]", "").replaceFirst("^(?:\\+?263|0)", "");
    if (!number.matches("7[0-9]{8}"))
      throw new IllegalArgumentException("Enter a Zimbabwean mobile number.");
    return number;
  }

  public UUID paymentReferenceId() {
    return paymentReferenceId;
  }

  public String providerReference() {
    return providerReference;
  }

  public String phoneEnding() {
    return subscriber.substring(subscriber.length() - 4);
  }

  public String correlator() {
    return correlator;
  }

  public String referenceCode() {
    return referenceCode;
  }

  public BigDecimal amount() {
    return amount;
  }

  public String currency() {
    return currency;
  }

  public String subscriber() {
    return subscriber;
  }

  public String state() {
    return state;
  }

  public static final java.time.Duration PROMPT_WINDOW = java.time.Duration.ofSeconds(70);

  public long remainingMillis(java.time.Instant now) {
    return Math.max(
        0, java.time.Duration.between(now, getCreatedAt().plus(PROMPT_WINDOW)).toMillis());
  }

  public boolean timedOut(java.time.Instant now) {
    return "TIMEOUT".equals(state) || ("PENDING".equals(state) && remainingMillis(now) == 0);
  }

  public boolean unresolved() {
    return "TIMEOUT".equals(state)
        || "PENDING".equals(state)
        || "RECONCILIATION_REQUIRED".equals(state);
  }

  public boolean acceptsProviderEvidence() {
    return unresolved() || "PAID_ELSEWHERE".equals(state);
  }

  public void record(String state, String providerReference) {
    this.state = state;
    if (providerReference != null) this.providerReference = providerReference;
  }
}
