package zw.ac.uz.emhare.studentrecords.conversion;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.*;

/** Own academic history for a returning learner. @author Tinashe K */
public record FurtherStudy(
    boolean eligible, String studentNumber, List<PreviousProgramme> completed) {
  public record PreviousProgramme(
      String code, String name, LocalDate startedOn, LocalDate endedOn) {}

  public static final Set<ProgrammeEnrolmentStatus> RUNNING =
      Set.of(
          ProgrammeEnrolmentStatus.PROVISIONING, ProgrammeEnrolmentStatus.ACTIVE,
          ProgrammeEnrolmentStatus.DEFERRED, ProgrammeEnrolmentStatus.SUSPENDED);

  public static boolean eligible(StudentStatus status, List<StudentProgrammeEnrolment> history) {
    return Set.of(StudentStatus.ACTIVE, StudentStatus.GRADUATED, StudentStatus.INACTIVE)
            .contains(status)
        && history.stream().noneMatch(row -> RUNNING.contains(row.getStatus()));
  }

  static FurtherStudy from(StudentProfile student, List<StudentProgrammeEnrolment> history) {
    return new FurtherStudy(
        eligible(student.getStatus(), history),
        student.getStudentNumber(),
        history.stream()
            .filter(row -> row.getStatus() == ProgrammeEnrolmentStatus.COMPLETED)
            .map(
                row ->
                    new PreviousProgramme(
                        row.getProgrammeCode(),
                        row.getProgrammeName(),
                        row.getCommencementDate(),
                        row.completionDate()))
            .toList());
  }
}
