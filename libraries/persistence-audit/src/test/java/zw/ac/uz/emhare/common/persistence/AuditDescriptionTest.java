package zw.ac.uz.emhare.common.persistence;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

/**
 * @author Tinashe K
 */
class AuditDescriptionTest {

  @Test
  void onlyRoutineChangesReceiveAutomaticDescriptions() {
    assertEquals("Automatic: New draft.", AuditDescription.change(null, "New draft.", false));
    assertEquals("Automatic: New draft.", AuditDescription.change("  ", "New draft.", false));
    assertEquals("Provided note", AuditDescription.change(" Provided note ", "Update", false));
    assertEquals(
        "Approved exemption", AuditDescription.change(" Approved exemption ", "Change", true));
    assertThrows(
        IllegalArgumentException.class, () -> AuditDescription.change(null, "Change", true));
    assertThrows(
        IllegalArgumentException.class,
        () -> AuditDescription.change("     short   ", "Change", true));
  }
}
