package zw.ac.uz.emhare.admissions.application;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import zw.ac.uz.emhare.admissions.integration.AcademicSetupCatalogueClient;
import zw.ac.uz.emhare.admissions.integration.FinanceCatalogueClient;
import zw.ac.uz.emhare.common.web.ApplicantCategoryLookup;

/**
 * Uses the same category prices when Admissions activates a route and Academic Setup opens an
 * intake. @author Tinashe K
 */
@Service
public class ApplicationRouteFeeReadiness {
  private final ApplicantCategoryLookup categories;
  private final AcademicSetupCatalogueClient academic;
  private final FinanceCatalogueClient finance;

  public ApplicationRouteFeeReadiness(
      ApplicantCategoryLookup categories,
      AcademicSetupCatalogueClient academic,
      FinanceCatalogueClient finance) {
    this.categories = categories;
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
          categoryBlockers(routeCode, level.id(), level.code(), effectiveAt, authorization));
    if (!issues.isEmpty()) throw new IllegalStateException(String.join(". ", issues));
  }

  List<String> categoryBlockers(
      String routeCode, UUID levelId, String levelCode, Instant effectiveAt, String authorization) {
    var issues = new ArrayList<String>();
    var active = categories.active();
    if (active.isEmpty()) return List.of("No active applicant categories are configured in Core.");
    for (var category : active) {
      try {
        finance.resolveApplicationFeeStructure(
            authorization,
            new FinanceCatalogueClient.ResolveApplicationFeeStructureRequest(
                "APPLICATION", effectiveAt, levelId, levelCode, category.id()));
      } catch (IllegalStateException exception) {
        issues.add(
            "Finance must resolve the "
                + routeCode
                + " fee for "
                + levelCode
                + " and "
                + category.name()
                + ". "
                + exception.getMessage());
      }
    }
    return issues;
  }
}
