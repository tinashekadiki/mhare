package zw.ac.uz.emhare.studentrecords.conversion.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.envers.Audited;
import zw.ac.uz.emhare.common.persistence.AuditableEntity;

/**
 * Permanent assignment, independent of offer response or subsequent enrolments. @author Tinashe K
 */
@Audited
@Entity
@Table(name = "student_number_reservations")
@SQLRestriction("deleted_at IS NULL")
public class StudentNumberReservation extends AuditableEntity {
  @Column(nullable = false, updatable = false)
  private UUID userId;

  @Column(nullable = false, updatable = false)
  private UUID sourceOfferId;

  @Column(nullable = false, length = 40, updatable = false)
  private String studentNumber;

  @Column(updatable = false, length = 12)
  private String numberPrefix;

  @Column(updatable = false)
  private Integer cohortYear;

  @Column(updatable = false)
  private Long allocationSequence;

  protected StudentNumberReservation() {}

  public StudentNumberReservation(
      UUID userId,
      UUID sourceOfferId,
      String studentNumber,
      String numberPrefix,
      int cohortYear,
      long allocationSequence) {
    this.userId = userId;
    this.sourceOfferId = sourceOfferId;
    this.studentNumber = studentNumber;
    this.numberPrefix = numberPrefix;
    this.cohortYear = cohortYear;
    this.allocationSequence = allocationSequence;
  }

  public String getStudentNumber() {
    return studentNumber;
  }
}
