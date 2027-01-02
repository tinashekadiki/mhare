package zw.ac.uz.emhare.admissions.reporting.application;

import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.*;
import java.io.IOException;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.admissions.application.*;
import zw.ac.uz.emhare.admissions.domain.model.*;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.AcademicReviewRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.AdmissionsRegisterColumns;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient.CoreCurrentUserProfile;
import zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence.AdmissionsReportSnapshots;
import zw.ac.uz.emhare.common.report.ReportSignatories;

/** Scoped academic unit lookups and the printable manual selection record. @author Tinashe K */
@Service
public class FacultySelectionSheet {
  private final EntityManager entities;
  private final AdmissionsWorkItemService cases;
  private final AcademicReviewRepository reviews;
  private final JdbcClient database;
  private final AdmissionsReportSnapshots snapshots;

  private final ReportSignatories<UUID> signatories;

  private record Qualifications(String ordinary, String advanced, String other) {
    static final Qualifications EMPTY = new Qualifications("", "", "");
  }

  public FacultySelectionSheet(
      EntityManager entities,
      AdmissionsWorkItemService cases,
      AcademicReviewRepository reviews,
      JdbcClient database,
      AdmissionsReportSnapshots snapshots,
      FacultySelectionSignatories signatories) {
    this.signatories = signatories;
    this.entities = entities;
    this.cases = cases;
    this.reviews = reviews;
    this.database = database;
    this.snapshots = snapshots;
  }

  public record Option(UUID id, String code, String name, boolean hasChildren) {}

  public record Options(List<Option> items, int totalElements) {}

  @Transactional(readOnly = true)
  public Options options(
      CoreCurrentUserProfile profile,
      boolean programmes,
      UUID parent,
      String search,
      List<UUID> ids,
      int page,
      int size) {
    var builder = entities.getCriteriaBuilder();
    var query = builder.createTupleQuery();
    var application = query.from(Application.class);
    var review = query.from(AcademicReview.class);
    var choice = review.get("programmeChoice");
    query
        .select(
            builder.tuple(
                review.get("hierarchyPathJson"),
                review.get("recommendationAcademicUnitId"),
                review.get("recommendationAcademicUnitCode"),
                review.get("recommendationAcademicUnitName"),
                choice.get("programmeId"),
                choice.get("programmeCode"),
                choice.get("programmeName")))
        .distinct(true);
    query.where(
        builder.equal(review.get("application"), application),
        builder.equal(choice.get("choiceStatus"), ProgrammeChoiceStatus.UNDER_ACADEMIC_REVIEW),
        builder.isNull(application.get("deletedAt")),
        FacultySelection.matches(profile, parent, null, builder, review));
    var options = new LinkedHashMap<UUID, Option>();
    var assigned = profile.academicUnitScopes("ADMISSIONS_ACADEMIC_UNIT_RECOMMEND");
    for (var row : entities.createQuery(query).getResultList()) {
      var path =
          FacultySelection.path(
              row.get(0, String.class),
              new FacultySelection.Unit(
                  row.get(1, UUID.class), row.get(2, String.class), row.get(3, String.class)));
      if (!FacultySelection.central(profile))
        path = path.stream().dropWhile(node -> !assigned.contains(node.id())).toList();
      if (path.isEmpty()) continue;
      if (parent != null) {
        path = path.stream().dropWhile(node -> !node.id().equals(parent)).toList();
        if (path.isEmpty()) continue;
        path = path.subList(1, path.size());
      }
      if (programmes) {
        var id = row.get(4, UUID.class);
        options.put(id, new Option(id, row.get(5, String.class), row.get(6, String.class), false));
      } else if (!path.isEmpty()) {
        var next = path.getFirst();
        var item = new Option(next.id(), next.code(), next.name(), path.size() > 1);
        options.merge(next.id(), item, (a, b) -> a.hasChildren() ? a : b);
      }
    }
    var matching =
        options.values().stream()
            .filter(o -> ids == null || ids.contains(o.id()))
            .filter(
                o ->
                    (o.code() + " " + o.name())
                        .toLowerCase(Locale.ROOT)
                        .contains(search.strip().toLowerCase(Locale.ROOT)))
            .sorted(Comparator.comparing(Option::name).thenComparing(Option::id))
            .toList();
    int limit = Math.clamp(size, 1, 100);
    return new Options(
        matching.stream().skip((long) Math.max(page, 0) * limit).limit(limit).toList(),
        matching.size());
  }

  public record ChoiceOption(int value, String label, long applications) {}

  /**
   * The preference ranks present among the applications in the caller's current selection list,
   * narrowed by the chosen academic unit, programme and intake.
   */
  @Transactional(readOnly = true)
  public List<ChoiceOption> choices(
      CoreCurrentUserProfile profile, UUID unit, UUID programme, UUID intake) {
    var builder = entities.getCriteriaBuilder();
    var query = builder.createTupleQuery();
    var review = query.from(AcademicReview.class);
    var application = review.get("application");
    var rank = review.get("programmeChoice").<Integer>get("choiceRank");
    var predicates = new ArrayList<Predicate>();
    predicates.add(FacultySelection.matches(profile, unit, programme, builder, review));
    predicates.add(builder.isNull(application.get("deletedAt")));
    if (intake != null) predicates.add(builder.equal(application.get("intakeId"), intake));
    query
        .multiselect(rank, builder.countDistinct(application.get("id")))
        .where(predicates.toArray(Predicate[]::new))
        .groupBy(rank)
        .orderBy(builder.asc(rank));
    return entities.createQuery(query).getResultList().stream()
        .map(
            row -> {
              int value = row.get(0, Integer.class);
              return new ChoiceOption(value, "Choice " + value, row.get(1, Long.class));
            })
        .toList();
  }

  /** The printed list and the file name that names its programme, department and faculty. */
  private static FacultySelectionPdf.Preference preference(AcademicReview review) {
    var path = FacultySelection.path(review);
    var choice = review.getProgrammeChoice();
    return new FacultySelectionPdf.Preference(
        path.getFirst().name(),
        String.join(" > ", path.stream().skip(1).map(FacultySelection.Unit::name).toList()),
        choice.getProgrammeCode(),
        choice.getProgrammeName(),
        choice.getChoiceRank());
  }

  @Transactional(isolation = Isolation.REPEATABLE_READ)
  public AdmissionsDetailedExport export(
      CoreCurrentUserProfile profile,
      Map<String, String> params,
      AdmissionsDetailedExportFormat format) {
    var file = prepare(profile, params).write(format);
    var job =
        snapshots.create(
            "faculty-selection/" + profile.user().id(),
            AdmissionsReportCode.SELECTION_SCHEDULES,
            format.name());
    snapshots.running(job.id());
    snapshots.saveFile(job.id(), file);
    return file;
  }

  AdmissionsRunRenderer.Writer prepare(CoreCurrentUserProfile profile, Map<String, String> params) {
    var filter =
        cases.filtered(
            params.get("search"),
            params.get("stage"),
            id(params, "academicYearId"),
            id(params, "intakeId"),
            id(params, "applicationTypeId"),
            params.get("outcome"));
    var columns = AdmissionsRegisterColumns.cases(params, false);
    var ranks = FacultySelection.ranks(params.get("choiceRanks"));
    var unit = id(params, "academicUnitId");
    var selection =
        new FacultySelection.Scope(
            profile, unit, id(params, "programmeId"), ranks, columns.takeProgrammeFilter());
    var builder = entities.getCriteriaBuilder();
    var query = builder.createQuery(Application.class);
    var application = query.from(Application.class);
    application.fetch("applicant");
    query
        .select(application)
        .where(
            filter
                .and(selection.applications())
                .and(columns)
                .toPredicate(application, query, builder));
    if (query.getOrderList().isEmpty())
      query.orderBy(
          builder.desc(application.get("updatedAt")), builder.desc(application.get("id")));
    var applications =
        entities
            .createQuery(query)
            .setMaxResults(AdmissionsReportJobs.LIST_LIMIT + 1)
            .getResultList();
    if (applications.isEmpty())
      throw new IllegalArgumentException("No applications match the selection list.");
    AdmissionsReportJobs.checkLimit(AdmissionsReportJobs.LIST_LIMIT, applications.size());
    var ids = applications.stream().map(Application::getId).toList();
    var byApplication = selection.reviews(reviews, ids);
    var qualifications =
        database
            .sql(
                """
with sittings as (
  select s.application_id, s.id, s.level, s.year_written, s.created_at,
    concat_ws(chr(10),
      nullif(concat_ws(' · ',
          case when s.level not in ('O_LEVEL','A_LEVEL') then
            initcap(replace(coalesce(s.award_type_code,s.level),'_',' ')) end,
          s.year_written::text, b.code,
          case when s.verification_status='REJECTED' then 'Rejected' end), ''),
      nullif(s.qualification_name, ''), nullif(s.institution_name,''),
      string_agg(concat_ws(' ',r.subject_name_snapshot, r.grade,
                          '(' || trim_scale(r.mark)::text || ')',
                          case when r.result_status='REJECTED' then '[Rejected]' end),
                 chr(10) order by r.subject_name_snapshot,r.created_at,r.id)
        filter (where r.id is not null)) as results
  from applicant_qualification_sittings s
  left join exam_bodies b on b.id=s.exam_body_id and b.deleted_at is null
  left join applicant_qualification_results r
    on r.qualification_sitting_id=s.id and r.deleted_at is null
  where s.deleted_at is null and s.application_id in (:ids)
  group by s.id,b.code
)
select application_id,
  string_agg(results, chr(10) order by year_written,created_at,id) filter(where level='O_LEVEL') as ordinary,
  string_agg(results, chr(10) order by year_written,created_at,id) filter(where level='A_LEVEL') as advanced,
  string_agg(results, chr(10) order by year_written,created_at,id) filter(where level not in ('O_LEVEL','A_LEVEL')) as other
from sittings group by application_id
""")
            .param("ids", ids)
            .query(
                rs -> {
                  var evidence = new HashMap<UUID, Qualifications>();
                  while (rs.next())
                    evidence.put(
                        rs.getObject(1, UUID.class),
                        new Qualifications(
                            Objects.toString(rs.getString(2), ""),
                            Objects.toString(rs.getString(3), ""),
                            Objects.toString(rs.getString(4), "")));
                  return evidence;
                });
    var rows = new ArrayList<FacultySelectionPdf.Row>();
    var units = new HashSet<UUID>();
    for (var app : applications) {
      var applicant = app.getApplicant();
      var matching = byApplication.get(app.getId());
      for (var review : matching) units.add(review.getOwningAcademicUnitId());
      var evidence = qualifications.getOrDefault(app.getId(), Qualifications.EMPTY);
      var gender = Objects.toString(applicant.getGenderCode(), "").strip();
      String person = applicant.getDisplayName();
      if (!gender.isBlank())
        person += "\n" + gender.charAt(0) + gender.substring(1).toLowerCase(Locale.ENGLISH);
      var points = app.getCalculatedTotalPoints();
      rows.add(
          new FacultySelectionPdf.Row(
              app.getApplicationNumber(),
              person,
              Objects.requireNonNullElse(app.getIntakeName(), app.getIntakeCode()),
              matching.stream().map(FacultySelectionSheet::preference).toList(),
              evidence.ordinary(),
              evidence.advanced(),
              evidence.other(),
              points == null ? "—" : points.stripTrailingZeros().toPlainString()));
    }
    var code = AdmissionsReportCode.SELECTION_SCHEDULES;
    var now = Instant.now();
    if (unit == null && units.size() == 1) unit = units.iterator().next();
    var signers = List.copyOf(signatories.resolve(code.name(), now, unit));
    var sheet = new FacultySelectionPdf(rows, ranks);
    return format -> {
      try {
        var fileName = sheet.fileName();
        return format == AdmissionsDetailedExportFormat.PDF
            ? new AdmissionsDetailedExport(sheet.render(now, signers), "application/pdf", fileName)
            : spreadsheet(rows)
                .generate(
                    fileName.substring(0, fileName.lastIndexOf('.')),
                    format,
                    sheet.header(now).withSignatories(signers));
      } catch (IOException failure) {
        throw new IllegalStateException("Could not generate the selection sheet.", failure);
      }
    };
  }

  private static AdmissionsSpreadsheet<FacultySelectionPdf.Row> spreadsheet(
      List<FacultySelectionPdf.Row> rows) {
    return new AdmissionsSpreadsheet<>(
        "Faculty selection",
        List.of(
            "Application number",
            "Applicant",
            "Intake",
            "Programmes",
            "O Level",
            "A Level",
            "Other qualifications",
            "Points",
            "Decision (Y/N)"),
        rows,
        row ->
            List.of(
                row.number(),
                row.applicant(),
                row.intake(),
                String.join(
                    "\n",
                    row.preferences().stream().map(FacultySelectionSheet::programmeLabel).toList()),
                row.ordinary(),
                row.advanced(),
                row.other(),
                row.points(),
                ""));
  }

  private static String programmeLabel(FacultySelectionPdf.Preference preference) {
    String unit =
        preference.department().isBlank()
            ? preference.faculty()
            : preference.department() + " · " + preference.faculty();
    return preference.rank() + ". " + preference.programme() + " · " + unit;
  }

  private static UUID id(Map<String, String> params, String key) {
    return params.containsKey(key) ? UUID.fromString(params.get(key)) : null;
  }
}
