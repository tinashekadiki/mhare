package zw.ac.uz.emhare.examstimetabling;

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
public class ExamDashboardService {
  private final JdbcTemplate jdbc;

  public ExamDashboardService(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  public record SetupCounts(long approvedSessions, long activeVenues, long draftRecords) {}

  public record InvigilationCounts(
      long venueOperations, long openSessions, long unresolvedIncidents) {}

  public SetupCounts setup() {
    return jdbc.queryForObject(
        """
select count(*) filter(where status='APPROVED'),
  (select count(*) from exam_venues where active and deleted_at is null),
  count(*) filter(where status='DRAFT') +
    (select count(*) from module_exam_requirements where deleted_at is null and status='DRAFT')
from exam_sessions where deleted_at is null
""",
        (rs, index) -> new SetupCounts(rs.getLong(1), rs.getLong(2), rs.getLong(3)));
  }

  public InvigilationCounts invigilation() {
    return jdbc.queryForObject(
        """
select count(distinct a.id), count(distinct s.id) filter(where s.status='OPEN'),
  count(i.id) filter(where i.status<>'RESOLVED')
from exam_timetable_venue_allocations a
join exam_master_timetable_entries e on e.id=a.master_timetable_entry_id and e.deleted_at is null
join exam_timetable_generation_runs r on r.id=e.generation_run_id and r.status='PUBLISHED' and r.deleted_at is null
left join exam_attendance_sessions s on s.venue_allocation_id=a.id and s.deleted_at is null
left join exam_incident_reports i on i.attendance_session_id=s.id and i.deleted_at is null
where a.deleted_at is null
""",
        (rs, index) -> new InvigilationCounts(rs.getLong(1), rs.getLong(2), rs.getLong(3)));
  }
}
