package zw.ac.uz.emhare.accommodation;

import java.util.Map;
import java.util.TreeMap;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Dashboard projections are grouped by the existing permissions for the underlying registers.
 *
 * @author Tinashe K
 */
@Service
@Transactional(readOnly = true)
public class AccommodationDashboardService {
  private final JdbcTemplate jdbc;

  public AccommodationDashboardService(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  public record SetupCounts(long availableRooms, long usableBeds) {}

  public record OperationsCounts(
      long applications,
      long pendingApplications,
      long activeWaitlist,
      long ratesNeedingAttention,
      long billingFailures,
      Map<String, Long> allocations) {}

  public SetupCounts setup() {
    return jdbc.queryForObject(
        """
select count(*),coalesce(sum(capacity),0)
from accommodation_rooms where deleted_at is null and active and condition_status='AVAILABLE'
""",
        (rs, index) -> new SetupCounts(rs.getLong(1), rs.getLong(2)));
  }

  public OperationsCounts operations() {
    Map<String, Long> allocations = new TreeMap<>();
    jdbc.query(
        "select status,count(*) from room_allocations where deleted_at is null group by status",
        rs -> {
          allocations.put(rs.getString(1), rs.getLong(2));
        });
    return jdbc.queryForObject(
        """
select count(*),count(*) filter (where status in ('SUBMITTED','ELIGIBLE')),
  (select count(*) from accommodation_waitlist_entries where deleted_at is null and status='ACTIVE'),
  (select count(*) from accommodation_rates where deleted_at is null and (status='DRAFT' or rating_status='UNRATED')),
  (select count(*) from room_allocations where deleted_at is null and billing_status='FAILED')
from accommodation_applications where deleted_at is null
""",
        (rs, index) ->
            new OperationsCounts(
                rs.getLong(1),
                rs.getLong(2),
                rs.getLong(3),
                rs.getLong(4),
                rs.getLong(5),
                allocations));
  }
}
