package zw.ac.uz.emhare.examstimetabling.invigilation.api.model;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

/**
 * @author Tinashe K
 */
class AttendanceSessionAuditTest {

  @Test
  void recordsSessionBoundariesWithoutInventingVerificationEvidence() {
    assertEquals(
        "Automatic: Exam attendance register opened.",
        new ExamInvigilationApiModels.OpenAttendanceSession(null).openingReason());
    assertEquals(
        "Automatic: Exam attendance register closed.",
        new ExamInvigilationApiModels.CloseAttendanceSession(null, 2).closureReason());
    assertEquals(
        "Checklist completed",
        new ExamInvigilationApiModels.CloseAttendanceSession("Checklist completed", 2)
            .closureReason());
  }
}
