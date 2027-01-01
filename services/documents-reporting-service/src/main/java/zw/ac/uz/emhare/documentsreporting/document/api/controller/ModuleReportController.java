package zw.ac.uz.emhare.documentsreporting.document.api.controller;

import java.util.*;
import java.util.function.IntConsumer;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.common.report.ReportRuns;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
import zw.ac.uz.emhare.common.security.permission.PublicEndpoint;
import zw.ac.uz.emhare.documentsreporting.document.ModuleReportService;
import zw.ac.uz.emhare.documentsreporting.integration.CoreIdentityClient;

/**
 * @author Tinashe K
 */
@RestController
@RequestMapping("/api/reports/runs")
public class ModuleReportController extends ReportRuns {
  private final ModuleReportService reports;

  private final CoreIdentityClient identity;

  public ModuleReportController(
      JdbcClient database,
      EmhareCurrentUserResolver users,
      ModuleReportService reports,
      CoreIdentityClient identity) {
    super(database, users);
    this.reports = reports;
    this.identity = identity;
  }

  @GetMapping("/tables/catalogue")
  @PreAuthorize("isAuthenticated()")
  @PublicEndpoint("Only the current user's permitted register definitions.")
  public Map<String, ModuleReportService.TableOption> tables(Authentication actor) {
    return reports.tables(actor);
  }

  @Override
  protected String subject(Authentication actor, String code) {
    if (!code.startsWith("table-")) return super.subject(actor, code);
    var access = identity.syncCurrentUser(actor).authorizationAccess();
    if (access == null) return actor.getName() + "/legacy";
    var scopes = access.grants().stream().map(Object::toString).sorted().toList();
    try {
      byte[] scope =
          java.security.MessageDigest.getInstance("SHA-256")
              .digest(scopes.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
      return actor.getName()
          + "/"
          + access.permissionEpoch()
          + "/"
          + HexFormat.of().formatHex(scope);
    } catch (java.security.NoSuchAlgorithmException impossible) {
      throw new IllegalStateException(impossible);
    }
  }

  @Override
  protected Map<String, String> catalogue(Authentication actor) {
    return reports.catalogue(actor);
  }

  @Override
  protected Files render(
      UUID runId,
      Authentication actor,
      String code,
      Map<String, String> parameters,
      IntConsumer progress)
      throws Exception {
    return reports.render(actor, code, parameters, progress);
  }
}
