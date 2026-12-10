package zw.ac.uz.emhare.academicsetup.domain.model;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.util.UUID;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.envers.Audited;
import zw.ac.uz.emhare.common.admissions.ProgrammeOfferDates;
import zw.ac.uz.emhare.common.persistence.AuditableEntity;

/** Programme-specific exceptions to intake-owned offer dates. @author Tinashe K */
@Entity
@Audited
@Table(name = "intake_programme_offer_dates")
@SQLRestriction("deleted_at IS NULL")
public class IntakeProgrammeOfferDates extends AuditableEntity {
  @Column(name = "intake_id", nullable = false)
  private UUID intakeId;

  @Column(name = "programme_id", nullable = false)
  private UUID programmeId;

  @Column(name = "registration_date")
  private LocalDate registrationDate;

  @Column(name = "orientation_date")
  private LocalDate orientationDate;

  @Column(name = "commencement_date")
  private LocalDate commencementDate;

  @Column(name = "change_reason", nullable = false, length = 1000)
  private String changeReason;

  protected IntakeProgrammeOfferDates() {}

  public IntakeProgrammeOfferDates(UUID intakeId, ProgrammeOfferDates dates, String reason) {
    this.intakeId = intakeId;
    programmeId = dates.programmeId();
    configure(dates, reason);
  }

  public void configure(ProgrammeOfferDates dates, String reason) {
    registrationDate = dates.registrationDate();
    orientationDate = dates.orientationDate();
    commencementDate = dates.commencementDate();
    changeReason = reason;
  }

  public void restoreIntakeDates(UUID actor, String reason) {
    changeReason = reason;
    markDeleted(actor);
  }

  public ProgrammeOfferDates summary() {
    return new ProgrammeOfferDates(
        programmeId, registrationDate, orientationDate, commencementDate, getVersion());
  }
}
