package zw.ac.uz.emhare.documentsreporting.integration.http;

import java.util.UUID;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.service.annotation.GetExchange;

/** Admissions owns the case classification and current evidence link. @author Tinashe K */
public interface ResearchEvidenceAccessHttpService {
  @GetExchange(
      "/api/admissions/applications/{applicationId}/documents/{documentId}/research-verification-access")
  boolean mayVerify(
      @PathVariable("applicationId") UUID applicationId,
      @PathVariable("documentId") UUID documentId);
}
