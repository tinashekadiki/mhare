package zw.ac.uz.emhare.admissions.application;

import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationTypeRepository;
import zw.ac.uz.emhare.admissions.integration.FinanceCatalogueClient;
import zw.ac.uz.emhare.common.admissions.IntakeOpeningRequest;
import zw.ac.uz.emhare.common.admissions.IntakeOpeningRequest.ProgrammeTarget;

/**
 * Reuses published routes and authoritative Finance pricing without changing either. @author
 * Tinashe K
 */
@Service
public class AdmissionsIntakeReadinessService {
  private final ApplicationTypeRepository types;
  private final ApplicationRouteConfigurationService routes;
  private final FinanceCatalogueClient finance;

  public AdmissionsIntakeReadinessService(
      ApplicationTypeRepository types,
      ApplicationRouteConfigurationService routes,
      FinanceCatalogueClient finance) {
    this.types = types;
    this.routes = routes;
    this.finance = finance;
  }

  @Transactional(readOnly = true)
  public List<String> blockers(IntakeOpeningRequest request, String authorization) {
    if (request.effectiveAt() == null
        || request.programmes() == null
        || request.programmes().isEmpty())
      throw new IllegalArgumentException("Provide the intake programmes and opening date.");
    Set<UUID> covered = new HashSet<>();
    List<String> issues = new ArrayList<>();
    for (var type : types.findAllByDeletedAtIsNullOrderByNameAsc()) {
      if (!type.isActive()) continue;
      var route = routes.configuration(type.getId());
      Set<UUID> mapped = new HashSet<>();
      route.programmes().forEach(programme -> mapped.add(programme.programmeId()));
      var targets =
          request.programmes().stream()
              .filter(programme -> mapped.contains(programme.programmeId()))
              .toList();
      if (targets.isEmpty()) continue;
      targets.forEach(target -> covered.add(target.programmeId()));
      if (!route.readyForActivation()) {
        issues.add(
            "Admissions must complete "
                + route.code()
                + " in Application Types. "
                + String.join(". ", route.readinessBlockers()));
      } else if (!"FEE_FREE".equals(route.feePolicyStatus())) {
        checkFee(issues, route.code(), targets, request, authorization);
      }
    }
    request.programmes().stream()
        .filter(target -> !covered.contains(target.programmeId()))
        .forEach(
            target ->
                issues.add(
                    "Admissions must map "
                        + target.programmeCode()
                        + " to an active route in Application Types."));
    return List.copyOf(issues);
  }

  private void checkFee(
      List<String> issues,
      String routeCode,
      List<ProgrammeTarget> targets,
      IntakeOpeningRequest request,
      String authorization) {
    var target = targets.getFirst();
    if (target.levelId() == null
        || target.levelCode() == null
        || targets.stream().anyMatch(other -> !target.levelId().equals(other.levelId()))) {
      issues.add(
          "Admissions must select one programme level for the "
              + routeCode
              + " fee in this intake.");
      return;
    }
    issues.addAll(
        ApplicationRouteFeeReadiness.categoryBlockers(
            finance,
            routeCode,
            target.levelId(),
            target.levelCode(),
            request.effectiveAt(),
            authorization));
  }
}
