package zw.ac.uz.emhare.coreidentity.authorization.infrastructure.persistence;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationKeycloakSyncEvent;

/**
 * @author Tinashe K
 */
public interface AuthorizationKeycloakSyncEventRepository
    extends JpaRepository<AuthorizationKeycloakSyncEvent, UUID> {

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query(
      """
      select event from AuthorizationKeycloakSyncEvent event
      where event.deletedAt is null
        and event.status in ('PENDING', 'FAILED', 'DRIFTED')
        and event.nextAttemptAt <= :asOf
      order by case when event.status = 'PENDING' then 0 else 1 end,
        event.nextAttemptAt,
        event.createdAt
      """)
  List<AuthorizationKeycloakSyncEvent> lockPending(@Param("asOf") Instant asOf, Pageable pageable);

  Optional<AuthorizationKeycloakSyncEvent>
      findByAggregateTypeAndAggregateIdAndActionCodeAndExpectedChecksum(
          String aggregateType, UUID aggregateId, String actionCode, String expectedChecksum);

  List<AuthorizationKeycloakSyncEvent> findTop200ByDeletedAtIsNullOrderByCreatedAtDesc();

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query(
      """
      select event from AuthorizationKeycloakSyncEvent event
      where event.deletedAt is null
        and event.status = :status
        and event.aggregateType = 'ASSIGNMENT'
      order by event.processedAt asc, event.createdAt asc
      """)
  List<AuthorizationKeycloakSyncEvent> lockAssignmentsForReconciliation(
      @Param("status") String status, Pageable pageable);
}
