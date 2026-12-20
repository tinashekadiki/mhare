package zw.ac.uz.emhare.studentrecords.conversion.infrastructure.persistence;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import zw.ac.uz.emhare.studentrecords.conversion.*;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.*;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentConversionRequest;
import zw.ac.uz.emhare.studentrecords.infrastructure.messaging.model.*;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.*;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** @author Tinashe K */
public interface StudentConversionRequestRepository extends JpaRepository<StudentConversionRequest, UUID> {
    Optional<StudentConversionRequest> findBySourceOfferIdAndDeletedAtIsNull(UUID sourceOfferId);
    List<StudentConversionRequest> findAllByDeletedAtIsNullOrderByRequestedAtDesc();

    interface EnrolmentOption {
        UUID getId();

        UUID getStudentId();

        UUID getProgrammeEnrolmentId();

        UUID getProgrammeId();

        UUID getProgrammeVersionId();

        String getCode();

        String getName();
    }

    @Query(
            """
select r.id as id, s.id as studentId, e.id as programmeEnrolmentId, e.programmeId as programmeId,
  e.programmeVersionId as programmeVersionId, s.studentNumber as code,
  concat(e.programmeCode,' · ',e.programmeName) as name
from StudentConversionRequest r join r.student s join r.programmeEnrolment e
where r.status=COMPLETED and e.status=ACTIVE and (:activeStudent=false or s.status=ACTIVE)
  and (:byId=false or r.id in :ids)
  and (lower(s.studentNumber) like :pattern escape '!'
    or lower(e.programmeCode) like :pattern escape '!'
    or lower(e.programmeName) like :pattern escape '!'
    or lower(concat(s.firstName,' ',s.lastName)) like :pattern escape '!')
order by s.studentNumber,e.programmeCode,r.id
""")
    Page<EnrolmentOption> enrolments(
            @Param("pattern") String pattern,
            @Param("activeStudent") boolean activeStudent,
            @Param("byId") boolean byId,
            @Param("ids") List<UUID> ids,
            Pageable page);
}
