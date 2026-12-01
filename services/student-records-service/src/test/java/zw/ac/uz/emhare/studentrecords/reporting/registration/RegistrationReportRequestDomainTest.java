package zw.ac.uz.emhare.studentrecords.reporting.registration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import zw.ac.uz.emhare.studentrecords.reporting.registration.domain.model.RegistrationReportRequest;
import zw.ac.uz.emhare.studentrecords.reporting.registration.domain.model.RegistrationReportType;

/** Registration report request lifecycle invariants. @author Tinashe K */
class RegistrationReportRequestDomainTest {
  private static final Instant NOW = Instant.parse("2026-09-02T10:00:00Z");

  @Test
  void completionIsIdempotentOnlyForTheSameDocumentAndCannotFollowFailure() {
    RegistrationReportRequest request = request(null);
    UUID documentId = UUID.randomUUID();
    request.complete(documentId, NOW);
    request.complete(documentId, NOW.plusSeconds(1));
    assertEquals(RegistrationReportRequest.Status.COMPLETED, request.getStatus());
    assertThrows(IllegalStateException.class, () -> request.complete(UUID.randomUUID(), NOW));
    assertThrows(IllegalStateException.class, () -> request.fail("late failure", NOW));

    RegistrationReportRequest failed = request("{}");
    failed.fail("x".repeat(1100), NOW);
    assertEquals(1000, failed.getFailureReason().length());
    assertThrows(IllegalStateException.class, () -> failed.complete(UUID.randomUUID(), NOW));
  }

  @Test
  void lifecycleRejectsMissingCompletionAndFailureEvidence() {
    RegistrationReportRequest missingDocument = request("{}");
    assertThrows(NullPointerException.class, () -> missingDocument.complete(null, NOW));
    assertEquals(RegistrationReportRequest.Status.REQUESTED, missingDocument.getStatus());
    RegistrationReportRequest missingTime = request("{}");
    assertThrows(NullPointerException.class, () -> missingTime.complete(UUID.randomUUID(), null));
    assertEquals(RegistrationReportRequest.Status.REQUESTED, missingTime.getStatus());
    RegistrationReportRequest missingReason = request("{}");
    assertThrows(IllegalArgumentException.class, () -> missingReason.fail(null, NOW));
    assertEquals(RegistrationReportRequest.Status.REQUESTED, missingReason.getStatus());
    assertThrows(IllegalArgumentException.class, () -> request("{}").fail(" ", NOW));
    assertThrows(NullPointerException.class, () -> request("{}").fail("failure", null));
    assertEquals("{}", request("{}").getScopeJson());
    assertEquals("{}", request(null).getScopeJson());
  }

  private RegistrationReportRequest request(String scope) {
    return new RegistrationReportRequest(
        RegistrationReportType.ENROLMENT,
        RegistrationReportRequest.OutputFormat.PDF,
        scope,
        UUID.randomUUID(),
        NOW.minusSeconds(10));
  }
}
