package zw.ac.uz.emhare.studentrecords.reporting.registration;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import zw.ac.uz.emhare.common.support.SupportEvents;
import zw.ac.uz.emhare.studentrecords.reporting.registration.infrastructure.persistence.RegistrationReportRequestRepository;

/**
 * A transaction locks one snapshot and hands it to the existing document outbox. @author Tinashe K
 */
@Component
public class RegistrationSnapshotWorker {
  private final RegistrationReportRequestRepository requests;
  private final RegistrationReportingService service;

  public RegistrationSnapshotWorker(
      RegistrationReportRequestRepository requests, RegistrationReportingService service) {
    this.requests = requests;
    this.service = service;
  }

  @Scheduled(fixedDelayString = "${emhare.registration.report-snapshot-interval-ms:1500}")
  public void run() {
    requests
        .nextPending()
        .ifPresent(
            pending ->
                zw.ac.uz.emhare.common.persistence.EmhareRevisionContext.runAsBackgroundActor(
                    pending.getActor(),
                    () -> {
                      var id = pending.getId();
                      try {
                        SupportEvents.job("registration.snapshot", id, "RUNNING", null);
                        service.prepare(id);
                        SupportEvents.job("registration.snapshot", id, "PREPARED", null);
                      } catch (RuntimeException failure) {
                        SupportEvents.job("registration.snapshot", id, "FAILED", failure);
                        service.preparationFailed(id);
                      }
                    }));
  }
}
