package zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence;

import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import zw.ac.uz.emhare.common.persistence.RegisterQuery;

/** Current accepted offers, including completed conversions. @author Tinashe K */
@Component
public class AcceptedStudentsRegister {
  private final JdbcClient database;

  public AcceptedStudentsRegister(JdbcClient database) {
    this.database = database;
  }

  public record Student(
      UUID applicationId,
      String applicantName,
      String applicationNumber,
      String registrationNumber,
      UUID intakeId,
      String intakeCode,
      String applicationTypeName,
      String programmeCode,
      String programmeName,
      String acceptedAt,
      String outcome,
      String academicUnit) {}

  public record Page(List<Student> content, long totalElements) {}

  public record Option(UUID id, String code, String name, boolean hasChildren) {}

  public record Options(List<Option> items, long totalElements) {}

  // Match the accepted choice, even when an earlier preference had a different review.
  // Older offers can predate academic review or student number reservation.
  private static final String ACCEPTED =
      """
      with accepted as (
        select a.id report_id, a.intake_id, o.programme_id,
          concat_ws(' ',p.first_name,p.middle_names,p.last_name) c0, a.application_number c1,
          coalesce(o.registration_number,o.converted_student_number) c2,
          concat_ws(' ',a.intake_code,t.name) c3, concat_ws(' ',o.programme_code,o.programme_name) c4,
          (r.responded_at at time zone 'Africa/Harare')::date c5, o.status c6,
          a.intake_code, t.name application_type, o.programme_code, o.programme_name,
          c.owning_academic_unit_name unit_name,
          coalesce(nullif(v.hierarchy_path_json,'[]'::jsonb), jsonb_build_array(jsonb_build_object(
            'id',coalesce(v.recommendation_academic_unit_id,c.owning_academic_unit_id),
            'code',v.recommendation_academic_unit_code,
            'name',coalesce(v.recommendation_academic_unit_name,c.owning_academic_unit_name)))) unit_path
        from offers o
        join applications a on a.id=o.application_id and a.deleted_at is null and a.intake_id=o.intake_id
        join applicants p on p.id=a.applicant_id and p.deleted_at is null
        join application_types t on t.id=a.application_type_id
        join application_programme_choices c on c.id=o.programme_choice_id and c.deleted_at is null
        left join academic_reviews v on v.programme_choice_id=c.id and v.deleted_at is null
        left join offer_responses r on r.offer_id=o.id and r.deleted_at is null and r.response='ACCEPTED'
        where o.deleted_at is null and o.status in ('ACCEPTED','CONVERTED')
          and a.status in ('ACCEPTED','CONVERTED')
      )
      """;
  private static final List<String> COLUMNS =
      List.of(
          "applicantName",
          "applicationNumber",
          "registrationNumber",
          "intakeCode",
          "programmeName",
          "acceptedAt",
          "outcome");
  private static final String UNIT_FILTER =
      "unit_path @> jsonb_build_array(jsonb_build_object('id',cast(? as uuid)))";

  public Page students(Map<String, String> params, int limit, long offset) {
    var query = RegisterQuery.sql(COLUMNS, params);
    var args = new ArrayList<Object>();
    String source = " from accepted where true ";
    String unitName = "unit_name";
    if (params.containsKey("academicUnitId")) {
      source += " and " + UNIT_FILTER;
      args.add(UUID.fromString(params.get("academicUnitId")));
      unitName =
          "(select u->>'name' from jsonb_array_elements(unit_path) u where (u->>'id')::uuid=? limit 1)";
    }
    if (params.containsKey("programmeId")) {
      source += " and programme_id=?";
      args.add(UUID.fromString(params.get("programmeId")));
    }
    if (params.containsKey("intakeId")) {
      source += " and intake_id=?";
      args.add(UUID.fromString(params.get("intakeId")));
    }
    source += query.where();
    args.addAll(query.values());
    long total =
        database.sql(ACCEPTED + "select count(*)" + source).params(args).query(Long.class).single();
    if (params.containsKey("academicUnitId"))
      args.addFirst(UUID.fromString(params.get("academicUnitId")));
    args.add(limit);
    args.add(offset);
    var rows =
        database
            .sql(
                ACCEPTED
                    + "select *, "
                    + unitName
                    + " selected_unit"
                    + source
                    + query.order()
                    + " limit ? offset ?")
            .params(args)
            .query(
                (rs, index) ->
                    new Student(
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
                        rs.getString("selected_unit")))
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
          "select programme_id id,programme_code code,programme_name name,false children from accepted";
      if (parent != null) {
        choices += " where " + UNIT_FILTER;
        args.add(parent);
      }
    } else {
      choices =
          """
        select (node->>'id')::uuid id,node->>'code' code,node->>'name' name,
          position_in_path < jsonb_array_length(unit_path) children
        from accepted cross join lateral jsonb_array_elements(unit_path) with ordinality as nodes(node,position_in_path)
        where
        """
              + (parent == null
                  ? " position_in_path=1"
                  : " position_in_path>1 and (unit_path->(position_in_path::int-2)->>'id')::uuid=?");
      if (parent != null) args.add(parent);
    }
    String source =
        ACCEPTED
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
