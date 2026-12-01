package zw.ac.uz.emhare.studentrecords.registration.capacity.domain.model;

import jakarta.persistence.*;
import java.time.Instant;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.envers.Audited;
import zw.ac.uz.emhare.common.persistence.AuditableEntity;
import zw.ac.uz.emhare.studentrecords.registration.amendment.domain.model.RegistrationAmendment;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.*;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationOverride;

/**
 * @author Tinashe K
 */
@Audited
@Entity
@Table(name = "module_capacity_allocations")
@SQLRestriction("deleted_at IS NULL")
public class ModuleCapacityAllocation extends AuditableEntity {
  public enum Status {
    RESERVED,
    CONFIRMED,
    RELEASED
  }

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "capacity_projection_id")
  private ModuleCapacityProjection projection;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "registration_session_id")
  private RegistrationSession registrationSession;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "registration_module_id")
  private RegistrationModule registrationModule;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "registration_amendment_id")
  private RegistrationAmendment registrationAmendment;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 20)
  private Status status;

  @Column(name = "reserved_at", nullable = false)
  private Instant reservedAt;

  @Column(name = "confirmed_at")
  private Instant confirmedAt;

  @Column(name = "released_at")
  private Instant releasedAt;

  @Column(name = "release_reason", length = 1000)
  private String releaseReason;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "registration_override_id")
  private RegistrationOverride registrationOverride;

  protected ModuleCapacityAllocation() {}

  public ModuleCapacityAllocation(
      ModuleCapacityProjection projection,
      RegistrationSession session,
      RegistrationModule module,
      Instant at) {
    this.projection = projection;
    this.registrationSession = session;
    this.registrationModule = module;
    this.status = Status.RESERVED;
    this.reservedAt = at;
  }

  public ModuleCapacityAllocation(
      ModuleCapacityProjection projection,
      RegistrationSession session,
      RegistrationModule module,
      RegistrationOverride override,
      Instant at) {
    this(projection, session, module, at);
    this.registrationOverride = override;
  }

  public ModuleCapacityAllocation(
      ModuleCapacityProjection projection,
      RegistrationSession session,
      RegistrationAmendment amendment,
      RegistrationOverride override,
      Instant at) {
    this.projection = java.util.Objects.requireNonNull(projection);
    this.registrationSession = java.util.Objects.requireNonNull(session);
    this.registrationAmendment = java.util.Objects.requireNonNull(amendment);
    this.registrationOverride = override;
    this.status = Status.RESERVED;
    this.reservedAt = java.util.Objects.requireNonNull(at);
  }

  public void confirm(Instant at) {
    if (status != Status.RESERVED)
      throw new IllegalStateException("Only reserved Module capacity can be confirmed.");
    status = Status.CONFIRMED;
    confirmedAt = at;
  }

  public void release(String reason, Instant at) {
    if (status == Status.RELEASED) return;
    if (status != Status.RESERVED && status != Status.CONFIRMED)
      throw new IllegalStateException("Only occupied Module capacity can be released.");
    String validatedReason = required(reason);
    Instant validatedReleaseTime = java.util.Objects.requireNonNull(at);
    status = Status.RELEASED;
    releasedAt = validatedReleaseTime;
    releaseReason = validatedReason;
  }

  private static String required(String value) {
    if (value == null || value.isBlank())
      throw new IllegalArgumentException("Capacity release reason is required.");
    return value.trim();
  }

  public ModuleCapacityProjection getProjection() {
    return projection;
  }

  public RegistrationSession getRegistrationSession() {
    return registrationSession;
  }

  public RegistrationModule getRegistrationModule() {
    return registrationModule;
  }

  public RegistrationAmendment getRegistrationAmendment() {
    return registrationAmendment;
  }

  public Status getStatus() {
    return status;
  }

  public Instant getReservedAt() {
    return reservedAt;
  }

  public Instant getConfirmedAt() {
    return confirmedAt;
  }

  public RegistrationOverride getRegistrationOverride() {
    return registrationOverride;
  }
}
