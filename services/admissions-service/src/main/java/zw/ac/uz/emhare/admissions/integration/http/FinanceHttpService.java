package zw.ac.uz.emhare.admissions.integration.http;

import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;
import org.springframework.web.service.annotation.PostExchange;
import zw.ac.uz.emhare.admissions.integration.FinanceCatalogueClient.ApplicationFeeStructureOptions;
import zw.ac.uz.emhare.admissions.integration.FinanceCatalogueClient.ResolveAcademicFeeStructureRequest;
import zw.ac.uz.emhare.admissions.integration.FinanceCatalogueClient.ResolveApplicationFeeStructureRequest;
import zw.ac.uz.emhare.admissions.integration.FinanceCatalogueClient.ResolvedAcademicFeeStructure;
import zw.ac.uz.emhare.admissions.integration.FinanceCatalogueClient.ResolvedApplicationFeeStructure;

/** Consumer-owned Admissions view of Finance fee pricing. @author Tinashe K */
@HttpExchange(accept = "application/json")
public interface FinanceHttpService {
  @org.springframework.web.service.annotation.PostExchange(
      "/api/finance/collections/verify-admission-correction")
  zw.ac.uz.emhare.common.admissions.AdmissionCorrectionEvidence.Verification
      verifyAdmissionCorrection(
          @org.springframework.web.bind.annotation.RequestBody
              zw.ac.uz.emhare.common.admissions.AdmissionCorrectionEvidence evidence);

  @PostExchange("/api/finance/fee-structures/resolve")
  ResolvedAcademicFeeStructure resolveAcademicFeeStructure(
      @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
      @RequestBody ResolveAcademicFeeStructureRequest request);

  @PostExchange("/api/finance/fee-structures/resolve")
  ResolvedApplicationFeeStructure resolveApplicationFeeStructure(
      @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
      @RequestBody ResolveApplicationFeeStructureRequest request);

  @GetExchange("/api/finance/fee-structures/application-options")
  ApplicationFeeStructureOptions applicationFeeStructureOptions(
      @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
      @org.springframework.web.bind.annotation.RequestParam
          java.util.Map<String, String> parameters);
}
