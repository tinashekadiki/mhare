package zw.ac.uz.emhare.academicsetup.application;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupResponses.*;
import zw.ac.uz.emhare.academicsetup.domain.model.*;
import zw.ac.uz.emhare.academicsetup.infrastructure.persistence.*;
import zw.ac.uz.emhare.common.admissions.ProgrammeOfferDates;
import zw.ac.uz.emhare.common.security.*;

/**
 * @author Tinashe K
 */
class IntakeProgrammeOfferDateServiceTest {
  @Test
  void exceptionInheritsOtherDatesAndRestoresIntakeDatesWithoutChangingProgrammeScope() {
    var intakes = mock(IntakeRepository.class);
    var storedDates = mock(IntakeProgrammeOfferDatesRepository.class);
    var catalogue = mock(AcademicCatalogueQueryService.class);
    var users = mock(EmhareCurrentUserResolver.class);
    var service = new IntakeProgrammeOfferDateService(intakes, storedDates, catalogue, users);
    var intakeId = UUID.randomUUID();
    var programmeId = UUID.randomUUID();
    var intake = mock(Intake.class);
    var start = LocalDate.of(2027, 3, 1);
    var orientation = start.minusDays(1);
    when(intakes.lockForOfferDateChange(intakeId)).thenReturn(Optional.of(intake));
    when(intake.getCommencementDate()).thenReturn(start);
    var scope = mock(AdmissionsIntakeOption.class);
    when(catalogue.admissionsIntake(intakeId)).thenReturn(scope);
    var programme = mock(AdmissionsProgrammeOption.class);
    when(programme.programmeId()).thenReturn(programmeId);
    when(scope.programmes()).thenReturn(List.of(programme));
    var due = new ProgrammeOfferDates(programmeId, null, orientation, null, null);
    service.configure(intakeId, due, "Approved orientation timetable");
    var record = ArgumentCaptor.forClass(IntakeProgrammeOfferDates.class);
    verify(storedDates).save(record.capture());
    assertThat(record.getValue().summary().resolve(start.minusDays(3), start, start))
        .isEqualTo(new ProgrammeOfferDates.Dates(start.minusDays(3), orientation, start));
    when(storedDates.findByIntakeIdAndProgrammeId(intakeId, programmeId))
        .thenReturn(Optional.of(record.getValue()));
    assertThatThrownBy(() -> service.configure(intakeId, due, "Stale configuration"))
        .isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(
            () ->
                service.configure(
                    intakeId,
                    new ProgrammeOfferDates(programmeId, null, start.plusDays(3), null, 0L),
                    "Invalid orientation"))
        .isInstanceOf(IllegalArgumentException.class);
    service.configure(
        intakeId,
        new ProgrammeOfferDates(programmeId, start.minusDays(2), null, null, 0L),
        "Approved registration correction");
    assertThat(record.getValue().summary().orientationDate()).isNull();
    var user = mock(EmhareCurrentUser.class);
    when(users.requireCurrentUser()).thenReturn(user);
    when(user.auditUserId()).thenReturn(UUID.randomUUID());
    service.configure(
        intakeId,
        new ProgrammeOfferDates(programmeId, null, null, null, 0L),
        "Return to ordinary dates");
    assertThat(record.getValue().isDeleted()).isTrue();
    when(intake.getStatus()).thenReturn(CalendarStatus.ARCHIVED);
    assertThatThrownBy(() -> service.configure(intakeId, due, "Archived intake"))
        .isInstanceOf(IllegalStateException.class);
  }
}
