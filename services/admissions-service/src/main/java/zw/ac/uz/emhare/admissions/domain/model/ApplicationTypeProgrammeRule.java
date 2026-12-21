package zw.ac.uz.emhare.admissions.domain.model;

import jakarta.persistence.*;
import java.util.UUID;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.envers.Audited;
import zw.ac.uz.emhare.common.persistence.AuditableEntity;

/** One audited Academic Setup selector or exclusion. @author Tinashe K */
@Entity
@Audited
@Table(name = "application_type_programme_rules")
@SQLRestriction("deleted_at IS NULL")
public class ApplicationTypeProgrammeRule extends AuditableEntity {
  enum Kind {
    PROGRAMME_LEVEL,
    PROGRAMME_TYPE,
    ACADEMIC_UNIT,
    EXCLUDE_PROGRAMME
  }

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "application_type_id", nullable = false)
  private ApplicationType applicationType;

  @Enumerated(EnumType.STRING)
  @Column(name = "rule_kind", nullable = false, length = 32)
  private Kind kind;

  @Column(name = "target_id", nullable = false)
  private UUID targetId;

  protected ApplicationTypeProgrammeRule() {}

  ApplicationTypeProgrammeRule(ApplicationType applicationType, Kind kind, UUID targetId) {
    this.applicationType = applicationType;
    this.kind = kind;
    this.targetId = targetId;
  }

  Kind kind() {
    return kind;
  }

  UUID targetId() {
    return targetId;
  }
}
