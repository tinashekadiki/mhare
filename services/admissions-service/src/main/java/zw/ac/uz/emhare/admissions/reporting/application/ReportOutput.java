package zw.ac.uz.emhare.admissions.reporting.application;

/** Refuse oversized files, never deliver a partial export. @author Tinashe K */
final class ReportOutput extends java.io.ByteArrayOutputStream {
  private final int maximum;

  ReportOutput() {
    this(16 * 1024 * 1024);
  }

  ReportOutput(int maximum) {
    this.maximum = maximum;
  }

  private void requireSpace(int length) {
    if (length > maximum - count)
      throw new AdmissionsReportJobs.ExportCapacityExceeded(
          "The export exceeds 16 MiB. Narrow the intake or programme and try again.");
  }

  @Override
  public synchronized void write(int value) {
    requireSpace(1);
    super.write(value);
  }

  @Override
  public synchronized void write(byte[] bytes, int offset, int length) {
    requireSpace(length);
    super.write(bytes, offset, length);
  }
}
