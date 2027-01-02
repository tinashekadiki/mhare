package zw.ac.uz.emhare.studentrecords.conversion;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.*;
import org.junit.jupiter.api.Test;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.*;

/**
 * @author Tinashe K
 */
class FurtherStudyTest {
  @Test
  void everyRunningStatusReservesTheOnlyProgrammePlace() {
    var row = mock(StudentProgrammeEnrolment.class);
    for (var state : ProgrammeEnrolmentStatus.values()) {
      when(row.getStatus()).thenReturn(state);
      assertEquals(
          Set.of("COMPLETED", "WITHDRAWN", "TRANSFERRED").contains(state.name()),
          FurtherStudy.eligible(StudentStatus.GRADUATED, List.of(row)));
    }
    for (var status : StudentStatus.values())
      assertEquals(
          Set.of("ACTIVE", "GRADUATED", "INACTIVE").contains(status.name()),
          FurtherStudy.eligible(status, List.of()));
  }

  @Test
  void theAuthenticatedStudentSeesOnlyTheirCompletedProgrammes() {
    var student = mock(StudentProfile.class);
    var user = UUID.randomUUID();
    var id = UUID.randomUUID();
    when(student.getId()).thenReturn(id);
    when(student.getStudentNumber()).thenReturn("R270123A");
    when(student.getStatus()).thenReturn(StudentStatus.GRADUATED);
    var students =
        mock(
            zw.ac.uz.emhare.studentrecords.conversion.infrastructure.persistence
                .StudentProfileRepository.class);
    var enrolments =
        mock(
            zw.ac.uz.emhare.studentrecords.conversion.infrastructure.persistence
                .StudentProgrammeEnrolmentRepository.class);
    when(students.findByUserIdAndDeletedAtIsNull(user)).thenReturn(Optional.of(student));
    var completed = mock(StudentProgrammeEnrolment.class);
    when(completed.getStatus()).thenReturn(ProgrammeEnrolmentStatus.COMPLETED);
    when(completed.getProgrammeName()).thenReturn("Computer Science");
    when(enrolments.findAllByStudentIdAndDeletedAtIsNullOrderByCommencementDateDesc(id))
        .thenReturn(List.of(completed));
    var service = new StudentSelfServiceService(students, null, enrolments, null);
    var view = service.furtherStudy(user);
    assertTrue(view.eligible());
    assertEquals("Computer Science", view.completed().getFirst().name());
    assertEquals("R270123A", view.studentNumber());
    assertThrows(IllegalArgumentException.class, () -> service.furtherStudy(UUID.randomUUID()));
  }
}
