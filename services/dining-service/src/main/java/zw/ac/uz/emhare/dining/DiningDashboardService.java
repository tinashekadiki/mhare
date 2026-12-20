package zw.ac.uz.emhare.dining;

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
public class DiningDashboardService {
  private final JdbcTemplate jdbc;

  public DiningDashboardService(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  public record SetupCounts(long activeHalls, long activePlans, long draftPlans) {}

  public record OperationsCounts(
      long activeAssignments,
      long criticalDietaryNeeds,
      long admitted,
      long denied,
      Map<String, Long> sessions) {}

  public SetupCounts setup() {
    return jdbc.queryForObject(
        """
        select (select count(*) from dining_halls where deleted_at is null and active),
         count(*) filter(where status='ACTIVE'),count(*) filter(where status='DRAFT')
        from dining_plans where deleted_at is null
        """,
        (rs, index) -> new SetupCounts(rs.getLong(1), rs.getLong(2), rs.getLong(3)));
  }

  public OperationsCounts operations() {
    Map<String, Long> sessions = new TreeMap<>();
    jdbc.query(
        "select status,count(*) from meal_service_sessions where deleted_at is null group by"
            + " status",
        rs -> {
          sessions.put(rs.getString(1), rs.getLong(2));
        });
    return jdbc.queryForObject(
        """
select (select count(*) from student_dining_assignments where deleted_at is null and status='ACTIVE'),
  (select count(*) from student_dietary_requirements where deleted_at is null and status='ACTIVE' and severity='CRITICAL'),
  count(*) filter(where outcome='ADMITTED'),count(*) filter(where outcome='DENIED')
from meal_attendance_events e where e.deleted_at is null and not exists (
  select 1 from meal_attendance_reversals r where r.meal_attendance_event_id=e.id and r.deleted_at is null)
""",
        (rs, index) ->
            new OperationsCounts(
                rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4), sessions));
  }
}
