package zw.ac.uz.emhare.academicsetup.catalogueimport;

import java.util.function.BiConsumer;

/** One counter per operation, with bounded checkpoint traffic. @author Tinashe K */
final class CatalogueProgress {
  private final BiConsumer<Integer, Integer> report;
  private int total;
  private int completed;

  CatalogueProgress(BiConsumer<Integer, Integer> report) {
    this.report = report;
  }

  static CatalogueProgress unobserved() {
    return new CatalogueProgress((current, total) -> {});
  }

  void start(int rows, int invalid) {
    total = rows + invalid;
    completed = invalid;
    report.accept(completed, total);
  }

  void reviewed() {
    completed++;
    if (completed % 50 == 0 && completed < total) report.accept(completed, total);
  }
}
