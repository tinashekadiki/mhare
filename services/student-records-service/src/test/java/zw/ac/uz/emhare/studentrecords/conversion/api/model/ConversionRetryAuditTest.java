package zw.ac.uz.emhare.studentrecords.conversion.api.model;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

/**
 * @author Tinashe K
 */
class ConversionRetryAuditTest {

  @Test
  void automaticOrSuppliedEvidence() {
    assertEquals(
        "Automatic: Student provisioning retried.",
        new RetryStudentConversionRequest(null).reason());
    assertEquals(
        "Restored provider", new RetryStudentConversionRequest(" Restored provider ").reason());
  }
}
