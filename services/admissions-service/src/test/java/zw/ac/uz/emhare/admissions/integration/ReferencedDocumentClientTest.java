package zw.ac.uz.emhare.admissions.integration;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import zw.ac.uz.emhare.admissions.integration.http.DocumentsReportingHttpService;
import zw.ac.uz.emhare.common.web.ServiceDependencyUnavailableException;

/**
 * @author Tinashe K
 */
class ReferencedDocumentClientTest {
  @Test
  void limitsEvidenceToExplicitBatchesAndRequiresAPaymentProofResponse() {
    var http = mock(DocumentsReportingHttpService.class);
    var client = new DocumentsReportingClient(http);
    var id = UUID.randomUUID();
    var references = java.util.stream.Stream.generate(UUID::randomUUID).limit(102).toList();
    assertTrue(client.getUploadedDocuments("APPLICATION", id, references).isEmpty());
    verify(http).getUploadedDocuments("APPLICATION", id, references.subList(0, 100));
    verify(http).getUploadedDocuments("APPLICATION", id, references.subList(100, 102));
    when(http.paymentProofs(id))
        .thenReturn(new DocumentsReportingClient.UploadPage(List.of(), 0))
        .thenThrow(new IllegalArgumentException());
    assertTrue(client.paymentProofs(id).isEmpty());
    assertThrows(ServiceDependencyUnavailableException.class, () -> client.paymentProofs(id));
    when(http.getUploadedDocuments("APPLICATION", id, List.of(id)))
        .thenThrow(new IllegalArgumentException());
    assertThrows(
        ServiceDependencyUnavailableException.class,
        () -> client.getUploadedDocuments("APPLICATION", id, List.of(id)));
  }
}
