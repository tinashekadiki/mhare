package zw.ac.uz.emhare.finance.collections.api.controller;

import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.common.admissions.AdmissionCorrectionEvidence;
import zw.ac.uz.emhare.common.security.permission.*;
import zw.ac.uz.emhare.finance.collections.infrastructure.persistence.AdmissionCorrectionFinanceEvidenceRepository;

/** Confirms Finance evidence for a reviewed correction. @author Tinashe K */
@RestController
@PermissionGroup(code = "FINANCE_COLLECTIONS", name = "Collections")
public class AdmissionCorrectionFinanceController {
  private final AdmissionCorrectionFinanceEvidenceRepository evidence;

  public AdmissionCorrectionFinanceController(
      AdmissionCorrectionFinanceEvidenceRepository evidence) {
    this.evidence = evidence;
  }

  @PostMapping("/api/finance/collections/verify-admission-correction")
  @RequiresPermission(
      value = "FINANCE_ADMISSION_CORRECTION_CONFIRM",
      name = "Confirm Finance evidence for an admissions correction",
      risk = PermissionRisk.CRITICAL)
  public AdmissionCorrectionEvidence.Verification verify(
      @RequestBody AdmissionCorrectionEvidence request) {
    return evidence.verify(request);
  }
}
