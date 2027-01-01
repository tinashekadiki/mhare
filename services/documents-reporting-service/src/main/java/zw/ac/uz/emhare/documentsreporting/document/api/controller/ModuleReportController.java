package zw.ac.uz.emhare.documentsreporting.document.api.controller;

import java.util.*;
import java.util.function.IntConsumer;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.common.report.ReportRuns;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
import zw.ac.uz.emhare.documentsreporting.document.ModuleReportService;

/**
 * @author Tinashe K
 */
@RestController
@RequestMapping("/api/reports/runs")
public class ModuleReportController extends ReportRuns {
  private final ModuleReportService reports;

  public ModuleReportController(
      JdbcClient database, EmhareCurrentUserResolver users, ModuleReportService reports) {
    super(database, users);
    this.reports = reports;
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
