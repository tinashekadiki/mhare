package zw.ac.uz.emhare.academicsetup.catalogueimport;

import java.sql.*;
import java.time.Instant;
import java.util.*;
import java.util.stream.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.*;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;
import zw.ac.uz.emhare.academicsetup.catalogueimport.CatalogueImportService.Mode;
import zw.ac.uz.emhare.common.persistence.RegisterQuery;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
import zw.ac.uz.emhare.common.support.SupportEvents;

/** Owner-scoped operations on transient import snapshots. @author Tinashe K */
@Service
public class CatalogueImportJobs {
  static final String CORRECTIONS = "programme-duration-corrections";
  static final Map<String, CatalogueDataset> DATASETS =
      Arrays.stream(CatalogueDataset.values())
          .collect(Collectors.toUnmodifiableMap(d -> d.template.path(), d -> d));
  private static final List<String> PATHS =
      Stream.concat(DATASETS.keySet().stream(), Stream.of(CORRECTIONS)).toList();
  private static final String COLUMNS =
      """
      id,dataset,filename,scope_id,programme_id,root_only,skip_existing_codes,mode,state,
      completed,total,detail,created_at,updated_at,digest,row_count,error_count,skipped_count,
      sample_count,can_skip,applied_job_id
      """;
  private static final String ACCESS =
      """
       from catalogue_import_jobs where created_by_user_id=:actor and dataset in (:allowed)
         and deleted_at is null and (expires_at is null or expires_at>now())
      """;

  public record Job(
      UUID id,
      String dataset,
      String label,
      String filename,
      UUID scopeId,
      UUID programmeId,
      boolean rootOnly,
      boolean skipExistingCodes,
      Mode mode,
      String state,
      int completed,
      int total,
      String detail,
      Instant createdAt,
      Instant updatedAt,
      String digest,
      int rowCount,
      int errorCount,
      int skippedCount,
      int sampleCount,
      boolean canSkip,
      UUID appliedJobId) {}

  public record Page(List<?> items, long totalElements, long activeCount) {}

  private final NamedParameterJdbcTemplate db;
  private final EmhareCurrentUserResolver users;
  private final ObjectMapper json;
  private final String datasetLabels;

  public CatalogueImportJobs(
      NamedParameterJdbcTemplate db, EmhareCurrentUserResolver users, ObjectMapper json) {
    this.db = db;
    this.users = users;
    this.datasetLabels =
        json.writeValueAsString(
            PATHS.stream().collect(Collectors.toMap(path -> path, path -> template(path).label())));
    this.json = json;
  }

  private static CatalogueDataset.Template template(String path) {
    if (CORRECTIONS.equals(path))
      return new CatalogueDataset.Template(
          CORRECTIONS,
          "Programme durations",
          "ACADEMIC_SETUP_PROGRAMME_UPDATE",
          List.of(
              "code",
              "name",
              "ownerCode",
              "previousMinimumYears",
              "previousMaximumYears",
              "minimumDurationYears",
              "maximumDurationYears"),
          "");
    var dataset = DATASETS.get(path);
    if (dataset == null) throw new IllegalArgumentException("Unsupported import dataset.");
    return dataset.template;
  }

  public static String permission(String dataset) {
    return template(dataset).permission();
  }

  private MapSqlParameterSource access(Authentication auth) {
    var user =
        users
            .fromAuthentication(auth)
            .map(u -> u.auditUserId())
            .orElseThrow(() -> new AccessDeniedException("Sign in to view imports."));
    var authorities =
        auth.getAuthorities().stream().map(a -> a.getAuthority()).collect(Collectors.toSet());
    var allowed =
        PATHS.stream().filter(path -> authorities.contains("PERM_" + permission(path))).toList();
    if (allowed.isEmpty()) throw new AccessDeniedException("Import permission required.");
    return new MapSqlParameterSource("actor", user).addValue("allowed", allowed);
  }

  private Job read(ResultSet row, int index) throws SQLException {
    String path = row.getString("dataset");
    return new Job(
        row.getObject("id", UUID.class),
        path,
        template(path).label(),
        row.getString("filename"),
        row.getObject("scope_id", UUID.class),
        row.getObject("programme_id", UUID.class),
        row.getBoolean("root_only"),
        row.getBoolean("skip_existing_codes"),
        Mode.valueOf(row.getString("mode")),
        row.getString("state"),
        row.getInt("completed"),
        row.getInt("total"),
        row.getString("detail"),
        row.getTimestamp("created_at").toInstant(),
        row.getTimestamp("updated_at").toInstant(),
        row.getString("digest"),
        row.getInt("row_count"),
        row.getInt("error_count"),
        row.getInt("skipped_count"),
        row.getInt("sample_count"),
        row.getBoolean("can_skip"),
        row.getObject("applied_job_id", UUID.class));
  }

  public Job preview(
      Authentication auth,
      String dataset,
      String filename,
      byte[] file,
      UUID scopeId,
      UUID programmeId,
      boolean rootOnly,
      boolean skipExistingCodes) {
    var params = access(auth);
    if (!((List<?>) params.getValue("allowed")).contains(dataset))
      throw new AccessDeniedException("Import permission required.");
    if (dataset.equals("curriculum-modules") && scopeId != null) {
      var parent =
          db.queryForList(
              "select programme_id from programme_versions where id=:scope and deleted_at is null",
              Map.of("scope", scopeId),
              UUID.class);
      if (parent.isEmpty() || !parent.getFirst().equals(programmeId))
        throw new IllegalArgumentException(
            "Select the curriculum version under its own programme.");
    }
    var queued =
        db.queryForObject(
            """
insert into catalogue_import_jobs (id,dataset,filename,contents,scope_id,programme_id,
  root_only,skip_existing_codes,mode,created_by_user_id,modified_by_user_id)
values (:id,:dataset,:filename,:contents,:scope,:programme,:root,:skip,'PREVIEW',:actor,:actor) returning
"""
                + COLUMNS,
            params
                .addValue("id", UUID.randomUUID())
                .addValue("dataset", dataset)
                .addValue("filename", filename)
                .addValue("contents", file)
                .addValue("scope", scopeId)
                .addValue("programme", programmeId)
                .addValue("root", rootOnly)
                .addValue("skip", skipExistingCodes),
            this::read);
    SupportEvents.job("catalogue.import", queued.id(), "QUEUED", null);
    return queued;
  }

  public Job status(Authentication auth, UUID id) {
    return find(access(auth), id, false);
  }

  private Job find(MapSqlParameterSource params, UUID id, boolean lock) {
    return db
        .query(
            "select " + COLUMNS + ACCESS + " and id=:id" + (lock ? " for update" : ""),
            params.addValue("id", id),
            this::read)
        .stream()
        .findFirst()
        .orElseThrow(
            () ->
                new ResponseStatusException(
                    HttpStatus.NOT_FOUND, "Import unavailable or expired."));
  }

  @Transactional
  public Job skip(Authentication auth, UUID id) {
    return followUp(auth, id, Mode.PREVIEW, "");
  }

  @Transactional
  public Job apply(Authentication auth, UUID id, String expectedDigest) {
    return followUp(auth, id, Mode.APPLY, expectedDigest);
  }

  private Job followUp(Authentication auth, UUID id, Mode mode, String digest) {
    var params = access(auth);
    var source = find(params, id, true);
    if (source.mode() != Mode.PREVIEW || !source.state().equals("SUCCEEDED"))
      throw new IllegalArgumentException("Wait for a completed preview.");
    if (mode == Mode.PREVIEW) {
      if (!source.canSkip())
        throw new IllegalArgumentException("No existing codes or allocations to skip.");
    } else if (source.rowCount() == 0
        || source.errorCount() != 0
        || !source.digest().equals(digest))
      throw new IllegalArgumentException("Review a valid preview before confirming.");
    params.addValue("mode", mode.name()).addValue("next", UUID.randomUUID());
    var child =
        db.queryForList(
            "select id from catalogue_import_jobs where source_job_id=:id and mode=:mode",
            params,
            UUID.class);
    if (!child.isEmpty()) return status(auth, child.getFirst());
    var queued =
        db.queryForObject(
            """
insert into catalogue_import_jobs (id,source_job_id,dataset,filename,contents,scope_id,programme_id,
  root_only,skip_existing_codes,mode,digest,created_by_user_id,modified_by_user_id)
select :next,id,dataset,filename,contents,scope_id,programme_id,
  root_only,skip_existing_codes or :mode='PREVIEW',:mode,digest,:actor,:actor
from catalogue_import_jobs where id=:id returning
"""
                + COLUMNS,
            params,
            this::read);
    if (mode == Mode.APPLY)
      db.update(
          "update catalogue_import_jobs set applied_job_id=:next, contents=null,"
              + " version=version+1,updated_at=now() where id=:id",
          params);
    SupportEvents.job("catalogue.import", queued.id(), "QUEUED", null);
    return queued;
  }

  public Page list(Authentication auth, int page, int size, String search) {
    var paging = RegisterQuery.page(page, size);
    var params = access(auth).addValue("size", size).addValue("offset", paging.getOffset());
    long active =
        db.queryForObject(
            "select count(*)" + ACCESS + " and state in ('QUEUED','RUNNING')", params, Long.class);
    String where = ACCESS;
    if (!search.isBlank()) {
      params.addValue("labels", datasetLabels);
      params.addValue("pattern", RegisterQuery.pattern(search.trim(), false));
      where +=
          " and lower(concat_ws(' ',filename,replace(dataset,'-',' '),cast(:labels as"
              + " jsonb)->>dataset,mode,state)) like :pattern escape '!'";
    }
    long total = db.queryForObject("select count(*)" + where, params, Long.class);
    return new Page(
        db.query(
            "select " + COLUMNS + where + " order by created_at desc,id limit :size offset :offset",
            params,
            this::read),
        total,
        active);
  }

  public Page rows(
      Authentication auth,
      UUID id,
      String section,
      int page,
      int size,
      Map<String, String> parameters) {
    var job = status(auth, id);
    var paging = RegisterQuery.page(page, size);
    var fields = new ArrayList<String>();
    switch (section) {
      case "sample" -> {
        fields.add("rowNumber");
        fields.addAll(template(job.dataset()).columns());
      }
      case "errors", "skipped" -> fields.addAll(List.of("row", "code", "message", "existingCode"));
      default -> throw new IllegalArgumentException("Unknown result section.");
    }
    var criteria = RegisterQuery.sql(fields, parameters);
    var columns = new StringBuilder();
    for (int i = 0; i < fields.size(); i++) {
      // Only fixed template column names appear in this projection.
      columns.append(",entry->>'").append(fields.get(i)).append("' as c").append(i);
    }
    String from =
        " from (select id as report_id,entry"
            + columns
            + " from catalogue_import_rows where job_id=? and section=?) rows where true"
            + criteria.where();
    var args = new ArrayList<Object>(List.of(id, section));
    args.addAll(criteria.values());
    var sql = db.getJdbcTemplate();
    long count = sql.queryForObject("select count(*)" + from, Long.class, args.toArray());
    String order =
        parameters.containsKey("sort")
            ? criteria.order().replace("by c0 ", "by cast(c0 as integer) ")
            : " order by report_id";
    args.add(size);
    args.add(paging.getOffset());
    var items =
        sql.query(
            "select entry" + from + order + " limit ? offset ?",
            (rs, n) -> json.readTree(rs.getString(1)),
            args.toArray());
    return new Page(items, count, 0);
  }
}
