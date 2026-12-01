package zw.ac.uz.emhare.studentrecords.integration.http;

import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;
import zw.ac.uz.emhare.studentrecords.integration.DocumentsReportingClient.UploadedDocumentSnapshot;

/** Consumer-owned Student Records view of governed uploaded documents. @author Tinashe K */
@HttpExchange(accept = "application/json")
public interface DocumentsReportingHttpService {
  @GetExchange("/api/documents/uploads/{documentId}")
  UploadedDocumentSnapshot getUploadedDocument(
      @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
      @PathVariable("documentId") UUID documentId);
}
