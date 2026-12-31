package zw.ac.uz.emhare.common.report;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Presentation facts supplied by the report owner. @author Tinashe K */
public record ReportHeader(
    String title,
    Orientation orientation,
    Instant generatedAt,
    PeriodLabel period,
    List<Field> filters,
    List<Signatory> signatories) {
  static final ZoneId HARARE = ZoneId.of("Africa/Harare");
  private static final DateTimeFormatter DATE =
      DateTimeFormatter.ofPattern("d MMM uuuu", Locale.ENGLISH);

  public enum Orientation {
    PORTRAIT,
    LANDSCAPE
  }

  public record Field(String label, String value) {}

  public record Signatory(String role, String name, String office) {}

  public record PeriodLabel(String label, String value) {
    public static PeriodLabel range(LocalDate start, LocalDate end) {
      if (end.isBefore(start)) throw new IllegalArgumentException("Report end precedes start");
      return new PeriodLabel("REPORTING PERIOD", DATE.format(start) + " – " + DATE.format(end));
    }
  }

  public ReportHeader {
    filters = List.copyOf(filters);
    signatories = List.copyOf(signatories);
    if (signatories.size() > 3)
      throw new IllegalArgumentException("At most three report signatories");
  }

  public ReportHeader withSignatories(List<Signatory> people) {
    return new ReportHeader(title, orientation, generatedAt, period, filters, people);
  }

  public static ReportHeader snapshot(
      String title,
      Orientation orientation,
      Instant asAt,
      Instant generatedAt,
      List<Field> filters) {
    return new ReportHeader(
        title,
        orientation,
        generatedAt,
        new PeriodLabel("AS AT", DATE.format(asAt.atZone(HARARE))),
        filters,
        List.of());
  }
}
