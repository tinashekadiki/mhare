package zw.ac.uz.emhare.common.report;

import java.time.Instant;
import java.util.List;
import zw.ac.uz.emhare.common.report.ReportHeader.Signatory;

/**
 * Optional service policy. Use the effective office holders for this report and scope. @author
 * Tinashe K
 */
@FunctionalInterface
public interface ReportSignatories<S> {
  List<Signatory> resolve(String reportCode, Instant asAt, S scope);
}
