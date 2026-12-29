package zw.ac.uz.emhare.admissions.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.envers.Audited;
import zw.ac.uz.emhare.common.persistence.AuditableEntity;

/**
 * @author Tinashe K
 */
@Entity
@Audited
@Table(name = "application_number_defaults")
@SQLRestriction("deleted_at IS NULL")
public class ApplicationNumberDefaults extends AuditableEntity {
  @Column(nullable = false, length = 6)
  private String prefix;

  @Column(name = "sequence_digits", nullable = false)
  private int sequenceDigits;

  public void configure(String prefix, int sequenceDigits, long expectedVersion) {
    if (getVersion() != expectedVersion) {
      throw new IllegalStateException("Application numbering changed. Refresh before retrying.");
    }
    this.prefix = prefix;
    this.sequenceDigits = sequenceDigits;
  }

  public String getPrefix() {
    return prefix;
  }

  public int getSequenceDigits() {
    return sequenceDigits;
  }
}
