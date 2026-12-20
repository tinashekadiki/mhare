package zw.ac.uz.emhare.studentrecords.registration.infrastructure.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationSession;

/** Small read projections for amendment and transfer selections. @author Tinashe K */
public interface RegistrationChangeLookupRepository extends Repository<RegistrationSession, UUID> {
  interface RegistrationOption {
    UUID getId();

    String getCode();

    String getName();

    UUID getAcademicPeriodId();

    UUID getProgrammeVersionId();

    int getProgrammePeriodNumber();
  }

  interface EnrolmentOption {
    UUID getId();

    UUID getStudentId();

    String getCode();

    String getName();
  }

  @Query(
      """
        select r.id as id, r.registrationNumber as code,
          concat(e.programmeCode,' · ',r.academicPeriodCode) as name,
          r.academicPeriodId as academicPeriodId, r.programmeVersionId as programmeVersionId,
          r.programmePeriodNumber as programmePeriodNumber
        from RegistrationSession r join r.programmeEnrolment e join r.student s
        where r.status=CONFIRMED and (:byId=false or r.id in :ids)
          and (lower(r.registrationNumber) like :pattern escape '!'
            or lower(s.studentNumber) like :pattern escape '!'
            or lower(e.programmeCode) like :pattern escape '!'
            or lower(r.academicPeriodCode) like :pattern escape '!')
        order by r.initiatedAt desc, r.id
      """)
  Page<RegistrationOption> confirmed(
      @Param("pattern") String pattern,
      @Param("byId") boolean byId,
      @Param("ids") List<UUID> ids,
      Pageable page);

  @Query(
      """
         select e.id as id, s.id as studentId, s.studentNumber as code, e.programmeCode as name
         from StudentProgrammeEnrolment e join e.student s
         where e.status=ACTIVE and (:byId=false or e.id in :ids)
           and (lower(s.studentNumber) like :pattern escape '!'
             or lower(e.programmeCode) like :pattern escape '!'
             or lower(e.programmeName) like :pattern escape '!'
             or lower(concat(s.firstName,' ',s.lastName)) like :pattern escape '!')
         order by e.commencementDate desc,e.id
      """)
  Page<EnrolmentOption> active(
      @Param("pattern") String pattern,
      @Param("byId") boolean byId,
      @Param("ids") List<UUID> ids,
      Pageable page);

  @Query(
      """
         select m.curriculumModuleId from RegistrationModule m join m.registrationSession r
         where r.id=:registrationId and r.status=CONFIRMED
         order by m.sortOrder,m.id
      """)
  List<UUID> moduleIds(@Param("registrationId") UUID registrationId);
}
