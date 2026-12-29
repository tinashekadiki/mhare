package zw.ac.uz.emhare.documentsreporting.document;

import jakarta.annotation.PreDestroy;
import java.util.concurrent.*;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.*;
import org.springframework.stereotype.Component;

/** One renderer per process, independent of the outbox and HTTP workers. @author Tinashe K */
@Component
class OfferLetterExportWorker {
  private final OfferLetterExportJobs jobs;
  private final ScheduledExecutorService worker =
      Executors.newSingleThreadScheduledExecutor(
          Thread.ofPlatform().daemon().name("offer-letter-export").factory());

  OfferLetterExportWorker(OfferLetterExportJobs jobs) {
    this.jobs = jobs;
  }

  @EventListener(ApplicationReadyEvent.class)
  public void start() {
    worker.scheduleWithFixedDelay(
        () -> {
          try {
            jobs.process();
          } catch (RuntimeException failure) {
            org.slf4j.LoggerFactory.getLogger(getClass())
                .error("Offer letter queue unavailable ({})", failure.getClass().getSimpleName());
          }
        },
        0,
        1,
        TimeUnit.SECONDS);
  }

  @EventListener(ContextClosedEvent.class)
  public void stop() {
    worker.shutdown();
  }

  @PreDestroy
  public void close() {
    stop();
    try {
      if (worker.awaitTermination(90, TimeUnit.SECONDS)) return;
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
    }
    worker.shutdownNow();
  }
}
