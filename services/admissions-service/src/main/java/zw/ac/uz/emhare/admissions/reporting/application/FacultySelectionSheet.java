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
import zw.ac.uz.emhare.admissions.infrastructure.persistence.AdmissionsRegisterColumns;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient.CoreCurrentUserProfile;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsOperationalReport.Column;
import zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence.AdmissionsReportSnapshots;
import zw.ac.uz.emhare.common.report.ReportHeader;
import zw.ac.uz.emhare.common.report.ReportHeader.*;

/** Scoped academic unit lookups and the printable manual selection record. @author Tinashe K */
@Service
public class FacultySelectionSheet {
  private final EntityManager entities;
  private final AdmissionsWorkItemService cases;
  private final JdbcClient database;
  private final AdmissionsReportSnapshots snapshots;

  public FacultySelectionSheet(
      EntityManager entities,
      AdmissionsWorkItemService cases,
      JdbcClient database,
      AdmissionsReportSnapshots snapshots) {
    this.entities = entities;
    this.cases = cases;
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

  private record Entry(
      Application application, AcademicReview review, ApplicationProgrammeChoice choice) {}

  @Transactional(isolation = Isolation.REPEATABLE_READ)
  public byte[] pdf(CoreCurrentUserProfile profile, Map<String, String> params) {
    var filter =
        cases.filtered(
            params.get("search"),
            params.get("stage"),
            id(params, "academicYearId"),
            id(params, "intakeId"),
            id(params, "applicationTypeId"),
            params.get("outcome"));
    var columns = AdmissionsRegisterColumns.cases(params, false);
    var builder = entities.getCriteriaBuilder();
    var query = builder.createQuery(Entry.class);
    var application = query.from(Application.class);
    application.fetch("applicant");
    var review = query.from(AcademicReview.class);
    var choice = review.get("programmeChoice");
    query.select(builder.construct(Entry.class, application, review, choice));
    query.where(
        builder.equal(review.get("application"), application),
        FacultySelection.matches(
            profile, id(params, "academicUnitId"), id(params, "programmeId"), builder, review),
        filter.toPredicate(application, query, builder),
        columns.toPredicate(application, query, builder));
    if (query.getOrderList().isEmpty())
      query.orderBy(
          builder.desc(application.get("updatedAt")), builder.desc(application.get("id")));
    var entries = entities.createQuery(query).setMaxResults(5001).getResultList();
    if (entries.isEmpty())
      throw new IllegalArgumentException("No applications match the selection list.");
    AdmissionsReportJobs.checkLimit(AdmissionsDetailedExportFormat.PDF, entries.size());
    var evidence = new HashMap<UUID, String>();
    database
        .sql(
            """
select s.application_id,string_agg(concat_ws(' ',replace(s.level,'_',' '),s.qualification_name,s.year_written,r.subject_name_snapshot,r.grade),
    ', ' order by s.year_written desc,s.level,r.subject_name_snapshot) results
from applicant_qualification_sittings s left join applicant_qualification_results r
on r.qualification_sitting_id=s.id and r.deleted_at is null
where s.deleted_at is null and s.application_id in (:ids) group by s.application_id
""")
        .param("ids", entries.stream().map(e -> e.application.getId()).toList())
        .query(
            rs -> {
              while (rs.next()) evidence.put(rs.getObject(1, UUID.class), rs.getString(2));
              return evidence.size();
            });
    var rows = new ArrayList<List<String>>();
    var units = new LinkedHashSet<String>();
    var programmes = new LinkedHashSet<String>();
    var intakes = new LinkedHashSet<String>();
    for (var entry : entries) {
      var app = entry.application;
      var applicant = app.getApplicant();
      var preference = entry.choice;
      var unit = entry.review.getOwningAcademicUnitName();
      var programme = preference.getProgrammeCode() + " · " + preference.getProgrammeName();
      units.add(unit);
      programmes.add(programme);
      intakes.add(app.getIntakeCode());
      int rank = preference.getChoiceRank();
      rows.add(
          List.of(
              Integer.toString(rows.size() + 1),
              app.getApplicationNumber(),
              applicant.getDisplayName(),
              Objects.toString(applicant.getGenderCode(), "-"),
              app.getIntakeCode(),
              unit,
              programme,
              Integer.toString(rank),
              evidence.getOrDefault(app.getId(), "-"),
              Objects.toString(app.getCalculatedTotalPoints(), "-"),
              rank == 1
                  ? "-"
                  : rank == 2 ? "Choice 1 rejected" : "Choices 1 to " + (rank - 1) + " rejected",
              ""));
    }
    var code = AdmissionsReportCode.SELECTION_SCHEDULES;
    var definition =
        new AdmissionsReportDefinition(
            code,
            "Admissions",
            "Faculty selection list",
            heading(units, "academic units")
                + " · "
                + heading(programmes, "programmes")
                + " · "
                + heading(intakes, "intakes"),
            List.of("PDF"),
            List.of());
    var report =
        new AdmissionsOperationalReport(
            definition,
            Instant.now(),
            List.of(),
            List.of(
                new Column("sequence", "No."),
                new Column("applicationNumber", "Application no."),
                new Column("applicant", "Applicant"),
                new Column("gender", "Gender"),
                new Column("intake", "Intake"),
                new Column("academicUnit", "Academic unit"),
                new Column("programme", "Programme"),
                new Column("choice", "Choice"),
                new Column("subjects", "Qualifications, subjects and grades"),
                new Column("points", "Points"),
                new Column("previous", "Previous outcome"),
                new Column("manualDecision", "Decision (Y/N)")),
            rows,
            List.of(),
            List.of());
    try {
      // Faculty decisions are completed by hand, with two blank sign-off spaces.
      var signer =
          new Signatory(
              "Name ____________________________________",
              "",
              "Designation __________________________________");
      var header =
          ReportHeader.snapshot(
                  definition.title(),
                  Orientation.LANDSCAPE,
                  report.generatedAt(),
                  report.generatedAt(),
                  List.of(
                      new Field("Academic unit", heading(units, "academic units")),
                      new Field("Programme", heading(programmes, "programmes")),
                      new Field("Intake", heading(intakes, "intakes"))))
              .withSignatories(List.of(signer, signer));
      byte[] pdf = AdmissionsOperationalReportPdfRenderer.render(report, header);
      var job = snapshots.create("faculty-selection/" + profile.user().id(), code, "PDF");
      snapshots.running(job.id());
      snapshots.saveFile(
          job.id(), new AdmissionsDetailedExport(pdf, "application/pdf", "faculty-selection.pdf"));
      return pdf;
    } catch (IOException failure) {
      throw new IllegalStateException("Could not generate the selection sheet.", failure);
    }
  }

  private static String heading(Set<String> labels, String kind) {
    return labels.size() == 1 ? labels.iterator().next() : labels.size() + " " + kind;
  }

  private static UUID id(Map<String, String> params, String key) {
    return params.containsKey(key) ? UUID.fromString(params.get(key)) : null;
  }
}
