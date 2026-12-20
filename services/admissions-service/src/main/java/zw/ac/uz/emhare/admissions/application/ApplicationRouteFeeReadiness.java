package zw.ac.uz.emhare.admissions.application;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import zw.ac.uz.emhare.admissions.domain.model.ApplicantCategoryCode;
import zw.ac.uz.emhare.admissions.integration.AcademicSetupCatalogueClient;
import zw.ac.uz.emhare.admissions.integration.FinanceCatalogueClient;

/**
 * Uses the same category prices when Admissions activates a route and Academic Setup opens an
 * intake. @author Tinashe K
 */
@Service
public class ApplicationRouteFeeReadiness {
  private final AcademicSetupCatalogueClient academic;
  private final FinanceCatalogueClient finance;

  public ApplicationRouteFeeReadiness(
      AcademicSetupCatalogueClient academic, FinanceCatalogueClient finance) {
    this.academic = academic;
    this.finance = finance;
  }

  public void requirePricedRoute(
      String routeCode, UUID linkedFeeId, Set<UUID> programmes, Instant now, String authorization) {
    var fee =
        finance
            .applicationFeeStructureOptions(
                authorization, java.util.Map.of("id", linkedFeeId.toString(), "size", "1"))
            .items()
            .stream()
            .filter(price -> linkedFeeId.equals(price.id()) && "ACTIVE".equals(price.status()))
            .findFirst()
            .orElseThrow(
                () ->
                    new IllegalStateException(
                        "Select an active application fee structure in Finance."));
    Instant effectiveAt =
        fee.effectiveFrom() != null && fee.effectiveFrom().isAfter(now) ? fee.effectiveFrom() : now;
    if (fee.effectiveUntil() != null && !fee.effectiveUntil().isAfter(effectiveAt))
      throw new IllegalStateException("The linked application fee structure has expired.");
    var catalogue = academic.programmeFeeCatalogue(programmes);
    var targets =
        catalogue.programmes().stream()
            .filter(p -> programmes.contains(p.id()) && "ACTIVE".equals(p.status()))
            .toList();
    if (targets.size() != programmes.size())
      throw new IllegalStateException("Select active programmes from Academic Setup.");
    var requiredLevels =
        targets.stream()
            .map(AcademicSetupCatalogueClient.FeeProgramme::programmeLevelId)
            .collect(Collectors.toSet());
    if (requiredLevels.size() != 1)
      throw new IllegalStateException(
          "Select one programme level for this priced application route.");
    var levels =
        catalogue.programmeLevels().stream()
            .filter(level -> requiredLevels.contains(level.id()) && "ACTIVE".equals(level.status()))
            .toList();
    if (levels.size() != requiredLevels.size())
      throw new IllegalStateException(
          "Each mapped programme needs an active programme level in Academic Setup.");
    var issues = new ArrayList<String>();
    for (var level : levels)
      issues.addAll(
          categoryBlockers(
              finance, routeCode, level.id(), level.code(), effectiveAt, authorization));
    if (!issues.isEmpty()) throw new IllegalStateException(String.join(". ", issues));
  }

  static List<String> categoryBlockers(
      FinanceCatalogueClient finance,
      String routeCode,
      UUID levelId,
      String levelCode,
      Instant effectiveAt,
      String authorization) {
    var issues = new ArrayList<String>();
    for (var category : ApplicantCategoryCode.values()) {
      try {
        finance.resolveApplicationFeeStructure(
            authorization,
            new FinanceCatalogueClient.ResolveApplicationFeeStructureRequest(
                "APPLICATION", effectiveAt, levelId, levelCode, category.name()));
      } catch (IllegalStateException exception) {
        issues.add(
            "Finance must resolve the "
                + routeCode
                + " fee for "
                + levelCode
                + " and "
                + category.label()
                + ". "
                + exception.getMessage());
      }
    }
    return issues;
  }
}
