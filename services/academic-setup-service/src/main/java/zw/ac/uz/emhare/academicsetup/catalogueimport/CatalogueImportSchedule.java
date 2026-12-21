package zw.ac.uz.emhare.academicsetup.catalogueimport;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** One import at a time on each service instance. @author Tinashe K */
@Component
@EnableScheduling
@ConditionalOnProperty(name = "emhare.imports.automatic", matchIfMissing = true)
class CatalogueImportSchedule {
  private final CatalogueImportWorker worker;

  CatalogueImportSchedule(CatalogueImportWorker worker) {
    this.worker = worker;
  }

  @Scheduled(fixedDelay = 1000)
  void process() {
    worker.runNext();
  }

  @Scheduled(fixedDelay = 60000)
  void expire() {
    worker.prune();
  }
}
