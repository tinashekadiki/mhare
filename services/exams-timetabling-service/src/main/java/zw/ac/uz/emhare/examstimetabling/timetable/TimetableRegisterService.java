package zw.ac.uz.emhare.examstimetabling.timetable;

import java.sql.Timestamp;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import zw.ac.uz.emhare.common.persistence.RegisterQuery;
import zw.ac.uz.emhare.examstimetabling.timetable.api.model.ExamTimetableApiModels.*;
import zw.ac.uz.emhare.examstimetabling.timetable.domain.model.ExamTimetableGenerationRun;

/**
 * Run lists exclude the individual timetable entries. Only an opened run reads allocation evidence.
 *
 * @author Tinashe K
 */
@Service
@Transactional(readOnly = true)
public class TimetableRegisterService {
  private final JdbcTemplate jdbc;
  private final ObjectMapper json;
  private static final String RUN_SCOPE =
      """
      from exam_timetable_generation_runs r
      join exam_sessions s on s.id=r.exam_session_id and s.deleted_at is null
      where r.deleted_at is null and (?::uuid is null or s.academic_period_id=?)
      """;

  public TimetableRegisterService(JdbcTemplate jdbc, ObjectMapper json) {
    this.jdbc = jdbc;
    this.json = json;
  }

  public record RegisterPage<T>(List<T> items, long totalElements) {}

  public record SessionChoice(UUID id, String code, String name) {}

  public Map<String, Long> summary(UUID period) {
    Map<String, Long> counts = new TreeMap<>();
    jdbc.query(
        "select r.status,count(*) " + RUN_SCOPE + " group by r.status",
        rs -> {
          counts.put(rs.getString(1), rs.getLong(2));
        },
        period,
        period);
    return counts;
  }

  public RegisterPage<RunSummary> runs(
      int page, int size, UUID period, UUID id, String status, Map<String, String> parameters) {
    String sql =
        """
        select r.id report_id, r.*,s.code session_code,s.name session_name,
         r.run_number c0, r.status c1, s.code c2, s.name c3, r.generated_at c4
        """
            + RUN_SCOPE
            + """
              and (?::uuid is null or r.id=?) and (?='ALL' or r.status=?)
            """;
    return read(
        sql,
        List.of("runNumber", "status", "sessionCode", "sessionName", "generatedAt"),
        Arrays.asList(period, period, id, id, status, status),
        parameters,
        page,
        size,
        "generated_at desc",
        (rs, index) -> {
          Timestamp publishedAt = rs.getTimestamp("published_at");
          return new RunSummary(
              rs.getObject("id", UUID.class),
              rs.getObject("exam_session_id", UUID.class),
              rs.getString("session_code"),
              rs.getString("session_name"),
              rs.getString("run_number"),
              ExamTimetableGenerationRun.Status.valueOf(rs.getString("status")),
              rs.getInt("candidate_count"),
              rs.getInt("module_count"),
              rs.getInt("timetable_entry_count"),
              rs.getInt("conflict_count"),
              json.readValue(
                  rs.getString("generation_policy"), new TypeReference<Map<String, Object>>() {}),
              rs.getObject("generated_by_user_id", UUID.class),
              rs.getTimestamp("generated_at").toInstant(),
              rs.getObject("reviewed_by_user_id", UUID.class),
              rs.getObject("approved_by_user_id", UUID.class),
              rs.getObject("published_by_user_id", UUID.class),
              publishedAt == null ? null : publishedAt.toInstant(),
              rs.getLong("version"),
              List.of());
        });
  }

  public RegisterPage<SessionChoice> sessions(
      int page, int size, UUID period, String ids, Map<String, String> parameters) {
    String sql =
        """
        select id report_id, code c0,name c1,academic_period_code c2
        from exam_sessions where deleted_at is null and status='APPROVED'
          and (?::uuid is null or academic_period_id=?)
          and (?::text is null or id=any(string_to_array(?,',')::uuid[]))
        """;
    return read(
        sql,
        List.of("code", "name", "academicPeriodCode"),
        Arrays.asList(period, period, ids, ids),
        parameters,
        page,
        size,
        "c0",
        (rs, index) ->
            new SessionChoice(
                rs.getObject("report_id", UUID.class),
                rs.getString("c2") + " · " + rs.getString("c0"),
                rs.getString("c1")));
  }

  public RegisterPage<MasterEntrySummary> entries(
      UUID runId, int page, int size, Map<String, String> parameters) {
    String sql =
        """
select e.id report_id,e.*,s.code slot_code,e.module_code || ' ' || e.module_name c0,
  e.candidate_count c1, concat_ws(' ',s.code,e.scheduled_starts_at,e.scheduled_ends_at) c2,
  allocations.labels c3,coalesce(allocations.venues,'[]'::jsonb) as venues
from exam_master_timetable_entries e
join exam_timetable_generation_runs r on r.id=e.generation_run_id and r.deleted_at is null
join exam_session_slots s on s.id=e.exam_session_slot_id and s.deleted_at is null
left join lateral (
  select string_agg(concat_ws(' ',v.code,v.name,a.allocated_capacity),', ' order by v.code) labels,
    jsonb_agg(jsonb_build_object('id',a.id,'venueId',v.id,'venueCode',v.code,'venueName',v.name,
      'allocatedCapacity',a.allocated_capacity) order by v.code) venues
  from exam_timetable_venue_allocations a join exam_venues v on v.id=a.venue_id and v.deleted_at is null
  where a.master_timetable_entry_id=e.id and a.deleted_at is null
) allocations on true
where e.deleted_at is null and e.generation_run_id=?
""";
    return read(
        sql,
        List.of("moduleCode", "candidateCount", "slotCode", "venues"),
        List.of(runId),
        parameters,
        page,
        size,
        "scheduled_starts_at, module_code",
        (rs, index) ->
            new MasterEntrySummary(
                rs.getObject("id", UUID.class),
                rs.getObject("module_id", UUID.class),
                rs.getString("module_code"),
                rs.getString("module_name"),
                rs.getInt("candidate_count"),
                rs.getObject("exam_session_slot_id", UUID.class),
                rs.getString("slot_code"),
                rs.getTimestamp("scheduled_starts_at").toInstant(),
                rs.getTimestamp("scheduled_ends_at").toInstant(),
                json.readValue(
                    rs.getString("venues"), new TypeReference<List<VenueAllocationSummary>>() {})));
  }

  private <T> RegisterPage<T> read(
      String sql,
      List<String> columns,
      List<?> scope,
      Map<String, String> parameters,
      int page,
      int size,
      String defaultSort,
      RowMapper<T> mapper) {
    var paging = RegisterQuery.page(page, size);
    var query = RegisterQuery.sql(columns, parameters);
    String from = " from (" + sql + ") scoped where true" + query.where();
    List<Object> values = new ArrayList<>(scope);
    values.addAll(query.values());
    long total = jdbc.queryForObject("select count(*)" + from, Long.class, values.toArray());
    String order =
        parameters.containsKey("sort") ? query.order() : " order by " + defaultSort + ",report_id";
    values.add(size);
    values.add(paging.getOffset());
    return new RegisterPage<>(
        jdbc.query("select *" + from + order + " limit ? offset ?", mapper, values.toArray()),
        total);
  }
}
