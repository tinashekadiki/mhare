package zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence;

import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import zw.ac.uz.emhare.common.persistence.RegisterQuery;

/** Final application outcomes and individual programme decisions. @author Tinashe K */
@Component
public class AdmissionsOutcomesRegister {
  private final JdbcClient database;

  public AdmissionsOutcomesRegister(JdbcClient database) {
    this.database = database;
  }

  public record Outcome(
      UUID applicationId,
      String applicantName,
      String applicationNumber,
      String registrationNumber,
      UUID intakeId,
      String intakeCode,
      String applicationTypeName,
      String programmeCode,
      String programmeName,
      String outcomeDate,
      String outcome,
      String academicUnit,
      String programmes) {
    // Existing clients still read the acceptance date from the original register.
    public String getAcceptedAt() {
      return "REJECTED".equals(outcome) ? null : outcomeDate;
    }
  }

  public record Page(List<Outcome> content, long totalElements) {}

  public record Option(UUID id, String code, String name, boolean hasChildren) {}

  public record Options(List<Option> items, long totalElements) {}

  // A different programme's admission also closes pending choices as REJECTED.
  // Require an active rejection decision so those closures and reversals are excluded.
  private static final String OUTCOMES =
      """
with outcomes as (
  select a.id report_id, a.intake_id, a.status application_status, c.programme_id, c.choice_rank,
    concat_ws(' ',p.first_name,p.middle_names,p.last_name) c0, a.application_number c1,
    coalesce(o.registration_number,o.converted_student_number) c2,
    concat_ws(' ',a.intake_code,t.name) c3, concat_ws(' · ',c.programme_code,c.programme_name) c4,
    (coalesce(r.responded_at,d.decided_at) at time zone 'Africa/Harare')::date c5,
    coalesce(o.status,'REJECTED') c6,
    a.intake_code, t.name application_type, c.programme_code, c.programme_name,
    c.owning_academic_unit_name unit_name,
    coalesce(nullif(v.hierarchy_path_json,'[]'::jsonb), jsonb_build_array(jsonb_build_object(
      'id',coalesce(v.recommendation_academic_unit_id,c.owning_academic_unit_id),
      'code',v.recommendation_academic_unit_code,
      'name',coalesce(v.recommendation_academic_unit_name,c.owning_academic_unit_name)))) unit_path
  from applications a
  join applicants p on p.id=a.applicant_id and p.deleted_at is null
  join application_types t on t.id=a.application_type_id
  join application_programme_choices c on c.application_id=a.id and c.deleted_at is null
  left join academic_reviews v on v.programme_choice_id=c.id and v.deleted_at is null
  left join programme_choice_decisions d on d.programme_choice_id=c.id and d.deleted_at is null
    and d.decision='REJECT' and c.choice_status='REJECTED'
  left join offers o on o.programme_choice_id=c.id and o.deleted_at is null
    and o.application_id=a.id and o.intake_id=a.intake_id
    and o.status in ('ACCEPTED','CONVERTED') and a.status in ('ACCEPTED','CONVERTED')
  left join offer_responses r on r.offer_id=o.id and r.deleted_at is null and r.response='ACCEPTED'
  where a.deleted_at is null and (o.id is not null or d.id is not null)
)
""";
  private static final List<String> COLUMNS =
      List.of(
          "applicantName",
          "applicationNumber",
          "registrationNumber",
          "intakeCode",
          "programmeName",
          "outcomeDate",
          "outcome");
  private static final String UNIT_FILTER =
      "unit_path @> jsonb_build_array(jsonb_build_object('id',cast(? as uuid)))";

  public Page outcomes(Map<String, String> params, int limit, long offset) {
    // Older accepted-students clients sort and filter on the previous date field.
    var columns = new HashMap<>(params);
    if ("acceptedAt".equals(columns.get("sort"))) columns.put("sort", "outcomeDate");
    if (columns.containsKey("filter.acceptedAt"))
      columns.put("filter.outcomeDate", columns.remove("filter.acceptedAt"));
    var query = RegisterQuery.sql(COLUMNS, columns);
    var args = new ArrayList<Object>();
    String source = " from outcomes where true ";
    if (!params.containsKey("programmeId"))
      source += " and (c6 <> 'REJECTED' or application_status='REJECTED')";
    source +=
        switch (params.getOrDefault("outcome", "ALL")) {
          case "ALL" -> "";
          case "ACCEPTED" -> " and c6 in ('ACCEPTED','CONVERTED')";
          case "REJECTED" -> " and c6='REJECTED'";
          default -> throw new IllegalArgumentException("Select Accepted or Rejected.");
        };
    String unitName = "unit_name";
    if (params.containsKey("academicUnitId")) {
      source += " and " + UNIT_FILTER;
      args.add(UUID.fromString(params.get("academicUnitId")));
      unitName =
          """
(select string_agg(n->>'name',' > ' order by ord)
 from jsonb_array_elements(unit_path) with ordinality as nodes(n,ord)
 where ord <= (select pos from jsonb_array_elements(unit_path) with ordinality as selected(u,pos) where (u->>'id')::uuid=? limit 1))
""";
    }
    if (params.containsKey("programmeId")) {
      source += " and programme_id=?";
      args.add(UUID.fromString(params.get("programmeId")));
    }
    if (params.containsKey("intakeId")) {
      source += " and intake_id=?";
      args.add(UUID.fromString(params.get("intakeId")));
    }
    if (params.containsKey("academicUnitId"))
      args.addFirst(UUID.fromString(params.get("academicUnitId")));
    // Group only matching programmes before counting, paging or exporting applications.
    String grouped =
        OUTCOMES
            + """
            , scoped as (select *,
            """
            + unitName
            + " selected_unit"
            + source
            + """
            ), applications_by_outcome as (
              select report_id, intake_id, intake_code, application_type, c0, c1, c2, c3, c6,
                max(c5) c5,
                string_agg(c4,chr(10) order by choice_rank) c4,
                string_agg(programme_code,chr(10) order by choice_rank) programme_code,
                string_agg(programme_name,chr(10) order by choice_rank) programme_name,
                string_agg(distinct selected_unit,', ' order by selected_unit) selected_unit
              from scoped
              group by report_id, intake_id, intake_code, application_type, c0, c1, c2, c3, c6
            )
            """;
    String filtered = " from applications_by_outcome where true " + query.where();
    args.addAll(query.values());
    long total =
        database
            .sql(grouped + "select count(*)" + filtered)
            .params(args)
            .query(Long.class)
            .single();
    args.add(limit);
    args.add(offset);
    var rows =
        database
            .sql(grouped + "select *" + filtered + query.order() + " limit ? offset ?")
            .params(args)
            .query(
                (rs, index) ->
                    new Outcome(
                        rs.getObject("report_id", UUID.class),
                        rs.getString("c0"),
                        rs.getString("c1"),
                        rs.getString("c2"),
                        rs.getObject("intake_id", UUID.class),
                        rs.getString("intake_code"),
                        rs.getString("application_type"),
                        rs.getString("programme_code"),
                        rs.getString("programme_name"),
                        rs.getString("c5"),
                        rs.getString("c6"),
                        rs.getString("selected_unit"),
                        rs.getString("c4")))
            .list();
    return new Page(rows, total);
  }

  public Options options(
      boolean programmes, UUID parent, String search, List<UUID> ids, int page, int size) {
    var paging = RegisterQuery.page(page, size);
    var args = new ArrayList<Object>();
    String choices;
    if (programmes) {
      choices =
          "select programme_id id,programme_code code,programme_name name,false children from"
              + " outcomes";
      if (parent != null) {
        choices += " where " + UNIT_FILTER;
        args.add(parent);
      }
    } else {
      choices =
          """
select (node->>'id')::uuid id,node->>'code' code,node->>'name' name,
  position_in_path < jsonb_array_length(unit_path) children
from outcomes cross join lateral jsonb_array_elements(unit_path) with ordinality as nodes(node,position_in_path)
where
"""
              + (parent == null
                  ? " position_in_path=1"
                  : " position_in_path>1 and"
                      + " (unit_path->(position_in_path::int-2)->>'id')::uuid=?");
      if (parent != null) args.add(parent);
    }
    String source =
        OUTCOMES
            + ", options as ("
            + choices
            + """
            ) select id,min(code) code,min(name) name,bool_or(children) children from options
            where lower(concat_ws(' ',code,name)) like ? escape '!'
            """;
    args.add(RegisterQuery.pattern(search.strip(), false));
    if (ids != null) {
      source += " and id=any(?)";
      args.add(ids.toArray(UUID[]::new));
    }
    source += " group by id";
    long total =
        database
            .sql("select count(*) from (" + source + ") matches")
            .params(args)
            .query(Long.class)
            .single();
    args.add(paging.getPageSize());
    args.add(paging.getOffset());
    var rows =
        database
            .sql(source + " order by name,id limit ? offset ?")
            .params(args)
            .query(
                (rs, index) ->
                    new Option(
                        rs.getObject("id", UUID.class),
                        rs.getString("code"),
                        rs.getString("name"),
                        rs.getBoolean("children")))
            .list();
    return new Options(rows, total);
  }
}
