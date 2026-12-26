package zw.ac.uz.emhare.studentrecords.conversion.api.model;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import zw.ac.uz.emhare.common.persistence.AuditDescription;
import zw.ac.uz.emhare.studentrecords.conversion.*;

/**
 * @author Tinashe K
 */
public record RetryStudentConversionRequest(@NotBlank @Size(max = 1000) String reason) {
  public RetryStudentConversionRequest {
    reason = AuditDescription.routine(reason, "Student provisioning retried.");
  }
}
