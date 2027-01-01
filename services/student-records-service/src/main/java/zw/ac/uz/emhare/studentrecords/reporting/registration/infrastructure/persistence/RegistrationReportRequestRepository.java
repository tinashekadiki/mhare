package zw.ac.uz.emhare.studentrecords.reporting.registration.infrastructure.persistence;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import zw.ac.uz.emhare.studentrecords.reporting.registration.domain.model.RegistrationReportRequest;

/**
 * @author Tinashe K
 */
public interface RegistrationReportRequestRepository
    extends JpaRepository<RegistrationReportRequest, UUID> {
  Optional<RegistrationReportRequest> findByIdAndRequestedByUserId(UUID id, UUID requestedByUserId);

  interface PendingSnapshot {
    UUID getId();

    UUID getActor();
  }

  @Query(
      value =
          "select id, requested_by_user_id as actor from registration_report_requests where"
              + " snapshot_pending and status='REQUESTED' and deleted_at is null order by"
              + " requested_at,id limit 1 for update skip locked",
      nativeQuery = true)
  Optional<PendingSnapshot> nextPending();

  @Query(
      value =
          "select * from registration_report_requests where id=:id and snapshot_pending and"
              + " status='REQUESTED' and deleted_at is null for update skip locked",
      nativeQuery = true)
  Optional<RegistrationReportRequest> lockPending(UUID id);

  @Query(
      value =
          "select count(*) from registration_report_requests where requested_by_user_id=:actor and"
              + " status in ('REQUESTED','GENERATING') and deleted_at is null",
      nativeQuery = true)
  long activeCount(UUID actor);
}
