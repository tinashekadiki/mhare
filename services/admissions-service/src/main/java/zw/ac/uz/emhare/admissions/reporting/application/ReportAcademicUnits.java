package zw.ac.uz.emhare.admissions.reporting.application;

import java.util.*;
import org.springframework.stereotype.Component;
import zw.ac.uz.emhare.admissions.integration.http.AcademicSetupHttpService;
import zw.ac.uz.emhare.admissions.integration.http.AcademicSetupHttpService.ReportUnit;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsPipelineReportQuery.AcademicUnitScope;
import zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence.AdmissionsPipelineReportRepository.Option;
import zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence.AdmissionsPipelineReportRepository.Options;
import zw.ac.uz.emhare.common.persistence.RegisterQuery;
import zw.ac.uz.emhare.common.web.ServiceDependencyUnavailableException;

/**
 * Resolve the current tree before queuing a register, including choices awaiting review. @author
 * Tinashe K
 */
@Component
public class ReportAcademicUnits {
  private final AcademicSetupHttpService academic;

  public ReportAcademicUnits(AcademicSetupHttpService academic) {
    this.academic = academic;
  }

  private Map<UUID, ReportUnit> units() {
    var units = new LinkedHashMap<UUID, ReportUnit>();
    for (int page = 0; ; page++) {
      var result = academic.reportUnits(page);
      if (result == null
          || result.items() == null
          || result.items().isEmpty() && result.totalElements() > 0)
        throw new ServiceDependencyUnavailableException("Academic unit list is incomplete.", null);
      for (var unit : result.items())
        if (units.put(unit.id(), unit) != null)
          throw new ServiceDependencyUnavailableException(
              "Academic unit list changed. Retry.", null);
      if (units.size() >= result.totalElements()) return units;
    }
  }

  public Options options(Map<String, String> params) {
    var page =
        RegisterQuery.page(
            Integer.parseInt(params.getOrDefault("page", "0")),
            Integer.parseInt(params.getOrDefault("size", "25")));
    var parent = params.get("parentId");
    var search = params.getOrDefault("search", "").strip().toLowerCase(Locale.ROOT);
    var ids = Arrays.asList(params.getOrDefault("ids", "").split(","));
    var units = units().values();
    var parents = new HashSet<UUID>();
    units.forEach(u -> parents.add(u.parentId()));
    var matches =
        units.stream()
            .filter(u -> Objects.equals(Objects.toString(u.parentId(), null), parent))
            .filter(u -> !params.containsKey("ids") || ids.contains(u.id().toString()))
            .filter(u -> (u.code() + " " + u.name()).toLowerCase(Locale.ROOT).contains(search))
            .map(u -> new Option(u.id().toString(), u.code(), u.name(), parents.contains(u.id())))
            .toList();
    return new Options(
        matches.stream().skip(page.getOffset()).limit(page.getPageSize()).toList(), matches.size());
  }

  public AcademicUnitScope scope(UUID selected) {
    if (selected == null) return null;
    var units = units();
    var path = new ArrayList<UUID>();
    for (UUID id = selected; id != null; id = units.get(id).parentId()) {
      if (!units.containsKey(id) || path.contains(id))
        throw new IllegalArgumentException("Select a valid academic unit.");
      path.addFirst(id);
    }
    var children = new HashMap<UUID, List<UUID>>();
    units
        .values()
        .forEach(u -> children.computeIfAbsent(u.parentId(), key -> new ArrayList<>()).add(u.id()));
    var ids = new ArrayList<UUID>();
    ids.add(selected);
    for (int i = 0; i < ids.size(); i++) ids.addAll(children.getOrDefault(ids.get(i), List.of()));
    return new AcademicUnitScope(
        path,
        ids.size() > 1,
        String.join(" > ", path.stream().map(id -> units.get(id).name()).toList()),
        ids);
  }
}
