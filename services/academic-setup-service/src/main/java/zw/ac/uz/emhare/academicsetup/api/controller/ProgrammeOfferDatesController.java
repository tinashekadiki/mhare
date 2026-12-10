package zw.ac.uz.emhare.academicsetup.api.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.academicsetup.application.IntakeProgrammeOfferDateService;
import zw.ac.uz.emhare.common.admissions.ProgrammeOfferDates;
import zw.ac.uz.emhare.common.security.permission.*;

/**
 * @author Tinashe K
 */
@RestController
@RequestMapping("/api/academic/intakes/{intakeId}/programmes/{programmeId}/offer-dates")
@PermissionGroup(code = "ACADEMIC_SETUP", name = "Academic setup")
public class ProgrammeOfferDatesController {
  private final IntakeProgrammeOfferDateService service;

  public ProgrammeOfferDatesController(IntakeProgrammeOfferDateService service) {
    this.service = service;
  }

  public record Change(
      LocalDate registrationDate,
      LocalDate orientationDate,
      LocalDate commencementDate,
      @PositiveOrZero Long expectedVersion,
      @NotBlank @Size(min = 10, max = 1000) String reason) {}

  @RequiresPermission(
      value = "ACADEMIC_SETUP_INTAKE_UPDATE",
      name = "Update intake",
      risk = PermissionRisk.ELEVATED)
  @PutMapping
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void configure(
      @PathVariable UUID intakeId,
      @PathVariable UUID programmeId,
      @RequestBody @Valid Change change) {
    service.configure(
        intakeId,
        new ProgrammeOfferDates(
            programmeId,
            change.registrationDate(),
            change.orientationDate(),
            change.commencementDate(),
            change.expectedVersion()),
        change.reason());
  }
}
