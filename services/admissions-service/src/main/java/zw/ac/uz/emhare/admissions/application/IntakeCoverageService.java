package zw.ac.uz.emhare.admissions.application;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import zw.ac.uz.emhare.admissions.api.model.IntakeCoverageRequest;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationType;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationTypeProgrammeMapping;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationTypeProgrammeMappingRepository;
import zw.ac.uz.emhare.admissions.integration.http.AcademicSetupHttpService;
import zw.ac.uz.emhare.admissions.integration.http.AcademicSetupHttpService.EligibleProgramme;
import zw.ac.uz.emhare.admissions.integration.http.AcademicSetupHttpService.IntakeProgrammePage;

/**
 * Aggregate a draft selection across the two owning services. Process one bounded batch at a time,
 * retaining counts and illustrative programmes per route, never reconstructing the catalogue.
 *
 * @author Tinashe K
 */
@Service
public class IntakeCoverageService {
  private static final int BATCH_SIZE = 100;
  private final AcademicSetupHttpService academic;
  private final ApplicationTypeProgrammeMappingRepository mappings;
  private final ApplicationRouteConfigurationService routes;
  private final AdmissionQuotaConfigurationService quotas;

  public IntakeCoverageService(
      AcademicSetupHttpService academic,
      ApplicationTypeProgrammeMappingRepository mappings,
      ApplicationRouteConfigurationService routes,
      AdmissionQuotaConfigurationService quotas) {
    this.academic = academic;
    this.mappings = mappings;
    this.routes = routes;
    this.quotas = quotas;
  }

  public Summary coverage(IntakeCoverageRequest request) {
    Map<UUID, RouteCount> counts = new LinkedHashMap<>();
    Map<UUID, ApplicationRouteConfigurationSummary> configurations = new LinkedHashMap<>();
    List<ApplicationType> scoped = List.of();
    String unassignedCode = null;
    long total = -1;
    long capacity = 0;
    int page = 0;
    do {
      var selection =
          new IntakeProgrammePage(
              request.programmeLevelIds(), request.programmeIds(), page, BATCH_SIZE, "");
      var batch = academic.eligibleProgrammes(selection);
      if (batch == null
          || batch.items() == null
          || batch.items().size()
              != Math.min(BATCH_SIZE, batch.totalElements() - page * (long) BATCH_SIZE)
          || (page > 0 && batch.totalElements() != total)) {
        throw new IllegalStateException(
            "The academic catalogue changed or is unavailable. Refresh intake coverage.");
      }
      total = batch.totalElements();
      if (total == 0) break;
      if (page == 0) {
        scoped = mappings.scopedTypes();
        for (var type : scoped)
          configurations.put(type.getId(), routes.configuration(type.getId()));
      }
      var ids = batch.items().stream().map(EligibleProgramme::id).toList();
      if (request.intakeId() != null) {
        capacity +=
            quotas.current(request.intakeId(), ids).stream()
                .mapToLong(AdmissionQuotaSummary::capacity)
                .sum();
      }
      var routesByProgramme =
          mappings.findActiveMappings(ids).stream()
              .collect(Collectors.groupingBy(ApplicationTypeProgrammeMapping::getProgrammeId));
      for (var programme : batch.items()) {
        var assigned = new ArrayList<ApplicationType>();
        for (var mapping : routesByProgramme.getOrDefault(programme.id(), List.of())) {
          var type = mapping.getApplicationType();
          if (!configurations.containsKey(type.getId())) assigned.add(type);
        }
        for (var type : scoped) {
          if (configurations.get(type.getId()).eligibleProgrammeIds().contains(programme.id()))
            assigned.add(type);
        }
        if (assigned.isEmpty() && unassignedCode == null) unassignedCode = programme.code();
        boolean active = assigned.stream().anyMatch(ApplicationType::isActive);
        for (var type : assigned) {
          counts
              .computeIfAbsent(
                  type.getId(), key -> new RouteCount(ApplicationTypeSummary.from(type)))
              .add(programme, active);
        }
      }
      page++;
    } while (page * (long) BATCH_SIZE < total);
    if (counts.size() > 100)
      throw new IllegalArgumentException(
          "Select fewer programme levels to review at most 100 application routes.");
    return new Summary(
        total,
        unassignedCode,
        capacity,
        counts.values().stream()
            .map(
                count ->
                    summary(
                        count,
                        configurations.computeIfAbsent(
                            count.applicationType.id(), routes::configuration)))
            .toList());
  }

  private Route summary(RouteCount count, ApplicationRouteConfigurationSummary route) {
    var configuration =
        new RouteDetails(
            route.code(),
            route.active(),
            route.readyForActivation(),
            route.readinessBlockers(),
            route.sections(),
            route.documents(),
            route.feePolicyStatus());
    return new Route(
        count.applicationType, configuration, count.total, count.allCoveredByActive, count.sample);
  }

  private static final class RouteCount {
    final ApplicationTypeSummary applicationType;
    final List<EligibleProgramme> sample = new ArrayList<>();
    long total;
    boolean allCoveredByActive = true;

    RouteCount(ApplicationTypeSummary applicationType) {
      this.applicationType = applicationType;
    }

    void add(EligibleProgramme programme, boolean active) {
      total++;
      allCoveredByActive &= active;
      if (sample.size() < 25) sample.add(programme);
    }
  }

  public record Summary(long total, String unassignedCode, long capacity, List<Route> routes) {}

  public record Route(
      ApplicationTypeSummary applicationType,
      RouteDetails configuration,
      long total,
      boolean allCoveredByActive,
      List<EligibleProgramme> programmes) {}

  public record RouteDetails(
      String code,
      boolean active,
      boolean readyForActivation,
      List<String> readinessBlockers,
      List<ApplicationRouteConfigurationSummary.SectionSummary> sections,
      List<ApplicationRouteConfigurationSummary.DocumentRequirementSummary> documents,
      String feePolicyStatus) {}
}
