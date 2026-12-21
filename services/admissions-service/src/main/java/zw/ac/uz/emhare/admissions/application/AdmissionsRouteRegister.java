package zw.ac.uz.emhare.admissions.application;

import jakarta.persistence.EntityManager;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationType;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationTypeRepository;
import zw.ac.uz.emhare.common.persistence.RegisterQuery;
import zw.ac.uz.emhare.common.persistence.RegisterReader;

/**
 * @author Tinashe K
 */
@Service
@Transactional(readOnly = true)
public class AdmissionsRouteRegister {
  private final RegisterReader reader;
  private final EntityManager manager;
  private final ApplicationTypeRepository types;

  public AdmissionsRouteRegister(
      RegisterReader reader, EntityManager manager, ApplicationTypeRepository types) {
    this.types = types;
    this.reader = reader;
    this.manager = manager;
  }

  public record Counts(long total, long active, long additional) {}

  public record Routes(List<ApplicationTypeSummary> items, long totalElements, Counts counts) {}

  public record Option(UUID id, String code, String name) {}

  public record Options(List<Option> items, long totalElements) {}

  private static final Map<String, List<String>> COLUMNS =
      Map.of(
          "code",
          List.of("r.code"),
          "name",
          List.of("r.name"),
          "feeStructure",
          List.of(
              "case when r.financeFeeStructureCode is null then case when"
                  + " r.feePolicyStatus='FEE_FREE' then 'No fee' else 'Not set' end else"
                  + " concat(r.financeFeeStructureCode,' · ',r.financeFeeStructureName) end"),
          "requirements",
          List.of(
              "case when r.requiresEmploymentHistory and r.requiresReferees then 'Employment"
                  + " history Referees' when r.requiresEmploymentHistory then 'Employment history'"
                  + " when r.requiresReferees then 'Referees' else 'None' end"),
          "active",
          List.of(
              "case when r.archivedAt is not null then 'Archived' when r.active then 'Active' else"
                  + " 'Inactive' end"));

  private org.springframework.data.domain.Page<ApplicationType> read(
      Map<String, String> params, int page, int size, boolean archived) {
    var bindings = new HashMap<String, Object>();
    String scope =
        "from ApplicationType r where r.archivedAt is " + (archived ? "not null" : "null");
    if (params.containsKey("active")) {
      var value = params.get("active");
      if (!Set.of("true", "false").contains(value))
        throw new IllegalArgumentException("Invalid active filter.");
      scope += " and r.active=:active";
      bindings.put("active", Boolean.valueOf(value));
    }
    if (params.containsKey("id") || params.containsKey("ids")) {
      var ids = params.getOrDefault("ids", params.get("id")).split(",");
      if (ids.length > 100) throw new IllegalArgumentException("Provide at most 100 route IDs.");
      scope += " and r.id in :ids";
      bindings.put("ids", Arrays.stream(ids).map(UUID::fromString).toList());
    }
    var fields = new HashMap<>(params);
    if (fields.containsKey("filter.active"))
      fields.put("filter.status", fields.remove("filter.active"));
    var columns = new HashMap<>(COLUMNS);
    columns.put("status", columns.get("active"));
    return reader.read(
        ApplicationType.class,
        scope,
        bindings,
        columns,
        "r.name",
        fields,
        RegisterQuery.page(page, size));
  }

  public Routes routes(Map<String, String> params, int page, int size) {
    var rows = read(params, page, size, "true".equals(params.get("archived")));
    var usage =
        rows.isEmpty()
            ? Set.<UUID>of()
            : types.referencedIds(rows.map(ApplicationType::getId).getContent());
    var counts =
        manager
            .createQuery(
                "select count(r),count(case when r.active then 1 end),count(case when"
                    + " r.requiresEmploymentHistory or r.requiresReferees then 1 end) from"
                    + " ApplicationType r where r.archivedAt is null",
                Object[].class)
            .getSingleResult();
    return new Routes(
        rows.map(t -> ApplicationTypeSummary.from(t, usage.contains(t.getId()))).getContent(),
        rows.getTotalElements(),
        new Counts((Long) counts[0], (Long) counts[1], (Long) counts[2]));
  }

  public Options options(Map<String, String> params, int page, int size) {
    var rows = read(params, page, size, false);
    return new Options(
        rows.map(r -> new Option(r.getId(), r.getCode(), r.getName())).getContent(),
        rows.getTotalElements());
  }
}
