package zw.ac.uz.emhare.admissions.infrastructure.persistence;

import jakarta.persistence.criteria.*;
import java.util.*;
import org.hibernate.query.criteria.HibernateCriteriaBuilder;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import zw.ac.uz.emhare.admissions.domain.model.Applicant;
import zw.ac.uz.emhare.admissions.domain.model.Application;

/** Fixed query expressions for the values shown in Admissions. @author Tinashe K */
public final class AdmissionsRegisterColumns<T> implements Specification<T> {
  private record Column(String order, String text) {
    Column(String expression) {
      this("lower(" + expression + ")", expression);
    }
  }

  private static final String NAME = "concat_ws(' ',p.first_name,p.middle_names,p.last_name)";
  private static final String UPDATED =
      "to_char(p.updated_at at time zone 'Africa/Harare','YYYY-MM-DD DD Mon YYYY DD/MM/YYYY')";
  // Same ten required fields as ApplicantProfileAssembler, including either identity number.
  private static final String COMPLETENESS =
      """
      (10 * num_nonnulls(nullif(trim(p.title_code),''),nullif(trim(p.first_name),''),
       nullif(trim(p.last_name),''),p.date_of_birth,nullif(trim(p.gender_code),''),
       coalesce(nullif(trim(p.national_id_number),''),nullif(trim(p.passport_number),'')),
       p.nationality_country_id,nullif(trim(p.primary_email),''),nullif(trim(p.primary_phone),''),
       nullif(trim(p.residential_address),'')))
      """;
  private static final String LATEST =
      """
      (select concat_ws(' ',a.application_number,replace(a.status,'_',' '),a.intake_code)
       from applications a where a.applicant_id=p.id and a.deleted_at is null
       order by a.created_at desc,a.id desc limit 1)
      """;
  private static final Map<String, Column> APPLICANTS =
      Map.of(
          "displayName", new Column("lower(" + NAME + ")", NAME),
          "applicantCategoryCode",
              new Column(
                  "lower(p.applicant_category_code)",
                  "concat_ws(' ',p.applicant_category_code,replace(p.applicant_category_code,'_','"
                      + " '))"),
          "primaryEmail",
              new Column(
                  "lower(p.primary_email)", "concat_ws(' ',p.primary_email,p.primary_phone)"),
          "profileCompletenessPercentage",
              new Column(COMPLETENESS, "concat(" + COMPLETENESS + ",'% complete')"),
          "latestApplicationNumber", new Column("coalesce(" + LATEST + ",'No applications yet')"),
          "updatedAt", new Column("p.updated_at", UPDATED));

  // Select the same highest priority non-rejected choice as AdmissionsWorkItemService.activeChoice.
  private static final String PROGRAMME =
      """
(select concat_ws(' ',c.programme_name,c.programme_code) from application_programme_choices c
 where c.application_id=p.id and c.deleted_at is null and c.choice_status <> 'REJECTED'
 order by (c.choice_status in ('ADMITTED','OFFERED','CONVERTED','UNDER_ACADEMIC_REVIEW')) desc,
 c.choice_rank limit 1)
""";
  // First current or last completed step in AdmissionsApplicationWorkflowProgressService.
  private static final String STAGE =
      """
(select case
  when not cleared and p.status in ('DRAFT','SUBMITTED') then 'Verification'
  when p.status in ('UNDER_REVIEW','ELIGIBLE','NOT_ELIGIBLE') then 'Verification'
  when recommended is not true and (reviewed or eligible) then 'Academic review'
  when recommended and (not decided or p.status='UNDER_ACADEMIC_REVIEW') and p.status <> 'REJECTED' then 'Admission decision'
  when offered then case when published then 'Response' else 'Offer' end
  when p.status='REJECTED' then 'Admission decision'
  when decided then 'Offer'
  when pending then 'Verification'
  else 'Verification' end
 from (select exists(select from application_clearances where application_id=p.id and deleted_at is null and outcome='CONFIRMED') cleared,
              exists(select from programme_choice_decisions where application_id=p.id and deleted_at is null) decided) checks
 cross join lateral (
   select coalesce(bool_or(choice_status='REQUIRES_REVIEW'),false) requires_review,
          coalesce(bool_or(choice_status='PENDING'),false) pending,
          bool_or(choice_status in ('ELIGIBLE','CONDITIONALLY_ELIGIBLE','UNDER_ACADEMIC_REVIEW','ADMITTED','OFFERED','CONVERTED')) eligible
   from application_programme_choices where application_id=p.id and deleted_at is null) choices
 left join lateral (
   select v.status <> 'CANCELLED' reviewed, v.status in ('RECOMMENDED','COMPLETED') recommended
   from academic_reviews v where v.application_id=p.id and v.deleted_at is null
   order by v.created_at desc,v.id desc limit 1) review on true
 left join lateral (
   select true offered, current_publication_id is not null and not amendment_pending published from offers
   where application_id=p.id and deleted_at is null order by created_at desc,id desc limit 1) offer on true)
""";
  private static final Map<String, Column> CASES =
      Map.of(
          "applicantName",
              new Column(
                  "(select concat_ws(' ',a.first_name,a.middle_names,a.last_name) from applicants a"
                      + " where a.id=p.applicant_id)"),
          "applicationNumber",
              new Column(
                  "lower(p.application_number)",
                  "concat_ws(' ',p.application_number,replace(coalesce((select status from offers"
                      + " where application_id=p.id and deleted_at is null order by created_at"
                      + " desc,id desc limit 1),p.status),'_',' '))"),
          "programmeName", new Column(PROGRAMME),
          "stage", new Column(STAGE),
          "intakeCode",
              new Column(
                  "concat_ws(' ',p.intake_code,(select name from application_types where"
                      + " id=p.application_type_id))"),
          "points",
              new Column(
                  "p.calculated_total_points", "trim_scale(p.calculated_total_points)::text"),
          "paymentState",
              new Column(
                  "case when not p.payment_required then 'Not required' when p.payment_confirmed_at"
                      + " is not null then 'Paid' when p.payment_override_by_user_id is not null"
                      + " then 'Waived' else 'Pending' end"),
          "lastActivityAt", new Column("p.updated_at", UPDATED));

  private final String table;
  private final Column order;
  private final boolean descending;
  private final Map<Column, String> filters = new LinkedHashMap<>();

  public static AdmissionsRegisterColumns<Applicant> applicants(Map<String, String> params) {
    return new AdmissionsRegisterColumns<>("applicants", APPLICANTS, params);
  }

  public static AdmissionsRegisterColumns<Application> cases(
      Map<String, String> params, boolean tasks) {
    return new AdmissionsRegisterColumns<>(
        "applications",
        tasks
            ? Map.of(
                "applicationNumber",
                CASES.get("applicationNumber"),
                "applicantName",
                CASES.get("applicantName"),
                "programmeName",
                CASES.get("programmeName"),
                "stage",
                CASES.get("stage"))
            : CASES,
        params);
  }

  private AdmissionsRegisterColumns(
      String table, Map<String, Column> columns, Map<String, String> params) {
    this.table = table;
    order = params.containsKey("sort") ? require(columns, params.get("sort")) : null;
    descending =
        switch (params.getOrDefault("direction", "asc")) {
          case "asc" -> false;
          case "desc" -> true;
          default -> throw new IllegalArgumentException("Unsupported sort direction.");
        };
    params.forEach(
        (key, value) -> {
          if (key.startsWith("filter.") && !value.isBlank()) {
            if (value.length() > 200)
              throw new IllegalArgumentException("Column filters must be at most 200 characters.");
            filters.put(require(columns, key.substring(7)), value.strip().toLowerCase(Locale.ROOT));
          }
        });
  }

  private static Column require(Map<String, Column> columns, String key) {
    var column = columns.get(key);
    if (column == null) throw new IllegalArgumentException("Unsupported register column.");
    return column;
  }

  /** Faculty selection matches this field against scoped reviews instead of the primary choice. */
  public String takeProgrammeFilter() {
    return filters.remove(CASES.get("programmeName"));
  }

  public Sort defaultUnlessOrdered(Sort fallback) {
    return order == null ? fallback : Sort.unsorted();
  }

  // Only application-owned constants enter SQL. User text is bound as a literal substring.
  private Expression<String> expression(Root<T> root, CriteriaBuilder builder, String fragment) {
    return ((HibernateCriteriaBuilder) builder)
        .sql(
            "(select " + fragment + " from " + table + " p where p.id=?)",
            String.class,
            root.get("id"));
  }

  @Override
  public Predicate toPredicate(Root<T> root, CriteriaQuery<?> query, CriteriaBuilder builder) {
    if (order != null && query.getResultType() != Long.class) {
      var key = expression(root, builder, order.order());
      query.orderBy(descending ? builder.desc(key) : builder.asc(key), builder.asc(root.get("id")));
    }
    var predicates = new ArrayList<Predicate>();
    filters.forEach(
        (column, value) ->
            predicates.add(
                builder.gt(
                    builder.locate(builder.lower(expression(root, builder, column.text())), value),
                    0)));
    return builder.and(predicates);
  }
}
