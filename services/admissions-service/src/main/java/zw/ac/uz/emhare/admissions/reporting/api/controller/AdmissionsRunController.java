package zw.ac.uz.emhare.admissions.reporting.api.controller;

import java.util.*;
import java.util.function.IntConsumer;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient;
import zw.ac.uz.emhare.admissions.reporting.application.*;
import zw.ac.uz.emhare.common.report.ReportRuns;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;

/**
 * @author Tinashe K
 */
@RestController
@RequestMapping("/api/admissions/reports/runs")
public class AdmissionsRunController extends ReportRuns {
  private final AdmissionsReportCatalogueService reports;
  private final AdmissionsRunRenderer renderer;
  private final CoreIdentityClient identity;

  public AdmissionsRunController(
      JdbcClient database,
      EmhareCurrentUserResolver users,
      AdmissionsReportCatalogueService reports,
      AdmissionsRunRenderer renderer,
      CoreIdentityClient identity) {
    super(database, users);
    this.reports = reports;
    this.renderer = renderer;
    this.identity = identity;
  }

  @Override
  protected String subject(Authentication actor, String code) {
    if (!code.equals("selection")) return actor.getName();
    var profile = identity.syncCurrentUser(actor);
    return actor.getName()
        + "/"
        + (profile.authorizationAccess() == null
            ? ""
            : profile.authorizationAccess().permissionEpoch())
        + "/"
        + profile.academicUnitScopes("ADMISSIONS_ACADEMIC_UNIT_RECOMMEND").stream()
            .sorted()
            .toList();
  }

  @Override
  protected Map<String, String> catalogue(Authentication actor) {
    var result = new LinkedHashMap<String, String>();
    var grants = actor.getAuthorities().stream().map(a -> a.getAuthority()).toList();
    boolean review = grants.contains("PERM_ADMISSIONS_APPLICATION_REVIEW");
    boolean cases = grants.contains("PERM_ADMISSIONS_CASE_READ");
    boolean export = grants.contains("PERM_ADMISSIONS_REPORT_EXPORT");
    if (review || export)
      for (var definition : reports.catalogueFor(actor))
        result.put(definition.code().name(), definition.title());
    if (review) result.put("detailed", "Detailed application register");
    if (review || cases && export) result.put("outcomes", "Outcomes report");
    if (review || cases || grants.contains("PERM_ADMISSIONS_ACADEMIC_UNIT_RECOMMEND"))
      result.put("selection", "Faculty selection");
    return result;
  }

  @Override
  protected Files render(
      UUID runId,
      Authentication actor,
      String code,
      Map<String, String> parameters,
      IntConsumer progress)
      throws Exception {
    return renderer.render(runId, actor, code, parameters, progress);
  }
}
