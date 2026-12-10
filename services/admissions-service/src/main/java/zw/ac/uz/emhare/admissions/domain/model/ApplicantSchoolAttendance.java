package zw.ac.uz.emhare.admissions.domain.model;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.util.Locale;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.envers.Audited;
import zw.ac.uz.emhare.common.persistence.AuditableEntity;

/** Attendance can be recorded without an examination or grade. @author Tinashe K */
@Entity
@Audited
@SQLRestriction("deleted_at IS NULL")
@Table(name = "applicant_school_attendance")
public class ApplicantSchoolAttendance extends AuditableEntity {
  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "application_id")
  private Application application;

  @Column(name = "school_name", nullable = false, length = 200)
  private String schoolName;

  @Column(name = "country_code", nullable = false, length = 2)
  private String countryCode;

  @Column(name = "started_on", nullable = false)
  private LocalDate startedOn;

  @Column(name = "ended_on")
  private LocalDate endedOn;

  protected ApplicantSchoolAttendance() {}

  public ApplicantSchoolAttendance(Application application) {
    this.application = application;
  }

  public void update(
      String name, String country, LocalDate start, LocalDate end, long expectedVersion) {
    requireVersion(expectedVersion);
    if (name == null || name.isBlank() || country == null || !country.matches("[A-Za-z]{2}"))
      throw new IllegalArgumentException("Enter the school name and select a country.");
    if (start == null || (end != null && end.isBefore(start)))
      throw new IllegalArgumentException("Enter a valid school attendance period.");
    schoolName = name.trim();
    countryCode = country.toUpperCase(Locale.ROOT);
    startedOn = start;
    endedOn = end;
  }

  public void requireVersion(long expected) {
    if (getVersion() != expected)
      throw new IllegalStateException("School attendance changed. Refresh before retrying.");
  }

  public String getSchoolName() {
    return schoolName;
  }

  public String getCountryCode() {
    return countryCode;
  }

  public LocalDate getStartedOn() {
    return startedOn;
  }

  public LocalDate getEndedOn() {
    return endedOn;
  }
}
