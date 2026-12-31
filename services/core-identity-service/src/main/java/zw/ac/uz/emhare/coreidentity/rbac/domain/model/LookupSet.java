package zw.ac.uz.emhare.coreidentity.rbac.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.util.Set;
import org.hibernate.annotations.Filter;
import org.hibernate.envers.Audited;
import zw.ac.uz.emhare.common.persistence.AuditableEntity;
import zw.ac.uz.emhare.common.persistence.DeletedRecords;
import zw.ac.uz.emhare.coreidentity.rbac.*;

@Audited
@Entity
@Filter(name = DeletedRecords.FILTER)
@Table(
    name = "lookup_sets",
    uniqueConstraints = @UniqueConstraint(name = "uk_lookup_sets_code", columnNames = "code"))
public class LookupSet extends AuditableEntity {

  public static final Set<String> STANDARD_CODES =
      Set.of(
          "APPLICANT_CATEGORIES",
          "DISABILITY_STATUSES",
          "DOCUMENT_TYPES",
          "GENDERS",
          "MARITAL_STATUSES",
          "NEXT_OF_KIN_RELATIONSHIPS",
          "TITLES");

  @Column(nullable = false, length = 80)
  private String code;

  @Column(nullable = false, length = 150)
  private String name;

  @Column(length = 500)
  private String description;

  protected LookupSet() {}

  public LookupSet(String code, String name, String description) {
    this.code = code;
    this.name = name;
    this.description = description;
  }

  public void update(String newName, String newDescription) {
    name = newName;
    description = newDescription;
  }

  public String getCode() {
    return code;
  }

  public String getName() {
    return name;
  }

  public String getDescription() {
    return description;
  }
}
