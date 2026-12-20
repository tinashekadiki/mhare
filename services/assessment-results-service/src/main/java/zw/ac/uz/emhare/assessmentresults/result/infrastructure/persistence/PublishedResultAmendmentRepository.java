package zw.ac.uz.emhare.assessmentresults.result.infrastructure.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import zw.ac.uz.emhare.assessmentresults.assessment.domain.model.*;
import zw.ac.uz.emhare.assessmentresults.infrastructure.messaging.model.*;
import zw.ac.uz.emhare.assessmentresults.progression.domain.model.*;
import zw.ac.uz.emhare.assessmentresults.result.*;
import zw.ac.uz.emhare.assessmentresults.result.domain.model.*;
import zw.ac.uz.emhare.assessmentresults.result.domain.model.PublishedResultAmendment;
import zw.ac.uz.emhare.assessmentresults.roster.domain.model.*;

/** Spring Data persistence adapter. @author Tinashe K */
public interface PublishedResultAmendmentRepository
    extends JpaRepository<PublishedResultAmendment, UUID> {
  Optional<PublishedResultAmendment> findByIdAndDeletedAtIsNull(UUID id);

  interface StatusCount {
    PublishedResultAmendment.Status getStatus();

    long getTotal();
  }

  @Query(
      """
      select r.status as status, count(r) as total
      from PublishedResultAmendment r join r.originalPublishedResult p
      where (:periodId is null or p.academicPeriodId=:periodId)
      group by r.status
      """)
  List<StatusCount> countsByPeriod(@Param("periodId") UUID periodId);
}
