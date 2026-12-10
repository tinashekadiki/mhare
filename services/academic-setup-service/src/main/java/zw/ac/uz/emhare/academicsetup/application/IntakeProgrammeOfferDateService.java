package zw.ac.uz.emhare.academicsetup.application;

import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.academicsetup.domain.model.*;
import zw.ac.uz.emhare.academicsetup.infrastructure.persistence.*;
import zw.ac.uz.emhare.common.admissions.ProgrammeOfferDates;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;

/**
 * Maintains optional exceptions without changing the intake's programme targets. @author Tinashe K
 */
@Service
public class IntakeProgrammeOfferDateService {
  private final IntakeRepository intakes;
  private final IntakeProgrammeOfferDatesRepository dates;
  private final AcademicCatalogueQueryService catalogue;
  private final EmhareCurrentUserResolver users;

  public IntakeProgrammeOfferDateService(
      IntakeRepository intakes,
      IntakeProgrammeOfferDatesRepository dates,
      AcademicCatalogueQueryService catalogue,
      EmhareCurrentUserResolver users) {
    this.intakes = intakes;
    this.dates = dates;
    this.catalogue = catalogue;
    this.users = users;
  }

  @Transactional
  public void configure(UUID intakeId, ProgrammeOfferDates proposed, String reason) {
    var intake =
        intakes
            .lockForOfferDateChange(intakeId)
            .orElseThrow(() -> new IllegalArgumentException("Intake not found."));
    if (intake.getStatus() == CalendarStatus.ARCHIVED)
      throw new IllegalStateException("Archived intake dates are locked.");
    var stored = dates.findByIntakeIdAndProgrammeId(intakeId, proposed.programmeId()).orElse(null);
    if (!java.util.Objects.equals(
        stored == null ? null : java.lang.Long.valueOf(stored.getVersion()), proposed.version()))
      throw new IllegalStateException("The programme dates changed. Refresh the intake.");
    if (proposed.inheritsEveryDate()) {
      if (stored != null)
        stored.restoreIntakeDates(users.requireCurrentUser().auditUserId(), reason.trim());
      return;
    }
    var scope = catalogue.admissionsIntake(intakeId);
    if (scope.programmes().stream()
        .noneMatch(programme -> programme.programmeId().equals(proposed.programmeId())))
      throw new IllegalArgumentException("Select a programme offered in this intake.");
    proposed.resolve(
        intake.getRegistrationDate(), intake.getOrientationDate(), intake.getCommencementDate());
    if (stored == null)
      dates.save(new IntakeProgrammeOfferDates(intakeId, proposed, reason.trim()));
    else stored.configure(proposed, reason.trim());
  }
}
