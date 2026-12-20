package zw.ac.uz.emhare.studentrecords.registration.infrastructure.persistence;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationSession;

/** Confirmed registrations for campus services. @author Tinashe K */
public interface ServiceRegistrationLookupRepository extends Repository<RegistrationSession, UUID> {
  interface ServiceRegistration {
    UUID getId();

    String getCode();

    String getName();

    UUID getStudentId();

    String getStudentNumber();

    String getStudentName();

    UUID getProgrammeId();

    String getProgrammeCode();

    String getProgrammeName();

    UUID getAcademicPeriodId();

    String getAcademicPeriodCode();

    LocalDate getAcademicPeriodStartsOn();

    LocalDate getAcademicPeriodEndsOn();

    int getProgrammePeriodNumber();
  }

  @Query(
      """
select r.id as id,s.studentNumber as code,
  concat(s.firstName,' ',s.lastName,' · ',r.academicPeriodCode) as name,
  s.id as studentId,s.studentNumber as studentNumber,
  concat(s.firstName,' ',s.lastName) as studentName,
  e.programmeId as programmeId,e.programmeCode as programmeCode,e.programmeName as programmeName,
  r.academicPeriodId as academicPeriodId,r.academicPeriodCode as academicPeriodCode,
  r.academicPeriodStartsOn as academicPeriodStartsOn,r.academicPeriodEndsOn as academicPeriodEndsOn,
  r.programmePeriodNumber as programmePeriodNumber
from RegistrationSession r join r.student s join r.programmeEnrolment e
where r.status=CONFIRMED and (:periodId is null or r.academicPeriodId=:periodId)
  and (:byId=false or r.id in :ids)
  and (lower(s.studentNumber) like :pattern escape '!'
    or lower(concat(s.firstName,' ',s.lastName)) like :pattern escape '!'
    or lower(r.registrationNumber) like :pattern escape '!'
    or lower(e.programmeCode) like :pattern escape '!'
    or lower(r.academicPeriodCode) like :pattern escape '!')
order by s.studentNumber,r.initiatedAt desc,r.id
""")
  Page<ServiceRegistration> confirmed(
      @Param("pattern") String pattern,
      @Param("periodId") UUID periodId,
      @Param("byId") boolean byId,
      @Param("ids") List<UUID> ids,
      Pageable page);
}
