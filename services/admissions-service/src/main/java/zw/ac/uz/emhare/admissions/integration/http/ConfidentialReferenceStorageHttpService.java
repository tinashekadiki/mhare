package zw.ac.uz.emhare.admissions.integration.http;

import java.util.UUID;
import org.springframework.core.io.Resource;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.service.annotation.PostExchange;
import zw.ac.uz.emhare.admissions.integration.DocumentsReportingClient.UploadedDocumentSnapshot;

/**
 * Stores scanned letters under an invitation using the Admissions service account. @author Tinashe
 * K
 */
public interface ConfidentialReferenceStorageHttpService {
  @PostExchange(
      url = "/api/documents/referee-invitations/{invitationId}/letters",
      contentType = "multipart/form-data",
      accept = "application/json")
  UploadedDocumentSnapshot upload(
      @PathVariable UUID invitationId, @RequestPart("file") Resource file);
}
