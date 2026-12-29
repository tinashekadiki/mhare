package zw.ac.uz.emhare.admissions.integration;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import zw.ac.uz.emhare.admissions.domain.model.ProgrammeScope;
import zw.ac.uz.emhare.admissions.integration.http.AcademicSetupBackgroundHttpService;
import zw.ac.uz.emhare.admissions.integration.http.AcademicSetupHttpService;
import zw.ac.uz.emhare.common.web.ServiceDependencyUnavailableException;

/**
 * @author Tinashe K
 */
@Component
public class AcademicSetupCatalogueClient {

  private final AcademicSetupHttpService academicSetupHttpService;
  private final AcademicSetupBackgroundHttpService academicSetupBackgroundHttpService;

  public AcademicSetupCatalogueClient(AcademicSetupHttpService academicSetupHttpService) {
    this(academicSetupHttpService, null);
  }

  @Autowired
  public AcademicSetupCatalogueClient(
      AcademicSetupHttpService academicSetupHttpService,
      AcademicSetupBackgroundHttpService academicSetupBackgroundHttpService) {
    this.academicSetupHttpService = academicSetupHttpService;
    this.academicSetupBackgroundHttpService = academicSetupBackgroundHttpService;
  }

  public AcademicAdmissionsCatalogue getAdmissionsCatalogue(UUID academicYearId, UUID intakeId) {
    try {
      AcademicAdmissionsCatalogue catalogue =
          academicSetupHttpService.getAdmissionsCatalogue(academicYearId, intakeId);
      if (catalogue == null) {
        throw new ServiceDependencyUnavailableException(
            "Academic Setup returned an empty admissions catalogue.", null);
      }
      return catalogue;
    } catch (ServiceDependencyUnavailableException exception) {
      throw exception;
    } catch (RestClientResponseException exception) {
      String rejectionDetail = catalogueRejectionDetail(exception);
      if (exception.getStatusCode().value() == HttpStatus.BAD_REQUEST.value()) {
        throw new IllegalArgumentException(rejectionDetail, exception);
      }
      if (exception.getStatusCode().value() == HttpStatus.CONFLICT.value()) {
        throw new IllegalStateException(rejectionDetail, exception);
      }
      throw unavailable(exception);
    } catch (RestClientException exception) {
      throw unavailable(exception);
    } catch (RuntimeException exception) {
      throw unavailable(exception);
    }
  }

  public List<UUID> getIntakeIdsForAcademicYear(UUID academicYearId) {
    try {
      List<UUID> intakeIds = new ArrayList<>();
      int page = 0;
      LookupPage<AcademicIntakeReference> calendar;
      do {
        calendar = academicSetupHttpService.getIntakeCalendar(academicYearId, page++);
        if (calendar == null
            || calendar.items() == null
            || (calendar.items().isEmpty() && calendar.totalElements() > 0)) {
          throw new ServiceDependencyUnavailableException(
              "Academic Setup returned no intake calendar.", null);
        }
        calendar.items().stream()
            .filter(intake -> academicYearId.equals(intake.academicYearId()))
            .map(AcademicIntakeReference::id)
            .forEach(intakeIds::add);
      } while (page * 100L < calendar.totalElements());
      return intakeIds;
    } catch (ServiceDependencyUnavailableException exception) {
      throw exception;
    } catch (RuntimeException exception) {
      throw unavailable(exception);
    }
  }

  public Set<UUID> matchingProgrammeIds(ProgrammeScope scope, Set<UUID> included) {
    try {
      var result =
          academicSetupHttpService.routeProgrammes(
              new AcademicSetupHttpService.RouteSelection(
                  scope.programmeLevelIds(),
                  scope.programmeTypeIds(),
                  scope.academicUnitIds(),
                  included,
                  scope.excludedProgrammeIds()));
      if (result == null || result.programmeIds() == null)
        throw new ServiceDependencyUnavailableException(
            "Academic Setup returned no programme selection.", null);
      return result.programmeIds();
    } catch (RestClientException exception) {
      throw unavailable(exception);
    }
  }

  public ProgrammeFeeCatalogue programmeFeeCatalogue(Set<UUID> programmeIds) {
    try {
      var programmes = lookup(programmeIds, academicSetupHttpService::feeProgrammes);
      var levels =
          programmes.stream().map(FeeProgramme::programmeLevelId).collect(Collectors.toSet());
      return new ProgrammeFeeCatalogue(
          programmes, lookup(levels, academicSetupHttpService::feeProgrammeLevels));
    } catch (RestClientException exception) {
      throw unavailable(exception);
    }
  }

  private static <T> List<T> lookup(Set<UUID> identifiers, Function<String, LookupPage<T>> fetch) {
    var ids = List.copyOf(identifiers);
    List<T> rows = new ArrayList<>();
    for (int start = 0; start < ids.size(); start += 100) {
      var chunk = ids.subList(start, Math.min(start + 100, ids.size()));
      var page = fetch.apply(chunk.stream().map(UUID::toString).collect(Collectors.joining(",")));
      if (page == null || page.items() == null || page.items().size() != page.totalElements())
        throw new IllegalStateException(
            "Academic Setup returned an incomplete programme catalogue.");
      rows.addAll(page.items());
    }
    return rows;
  }

  public record ProgrammeFeeCatalogue(
      List<FeeProgramme> programmes, List<FeeProgrammeLevel> programmeLevels) {}

  public record FeeProgramme(UUID id, UUID programmeLevelId, String status) {}

  public record FeeProgrammeLevel(UUID id, String code, String status) {}

  public record LookupPage<T>(List<T> items, long totalElements) {}

  public record AcademicIntakeReference(UUID id, UUID academicYearId) {}

  public List<UUID> openProgrammeIds(int page) {
    try {
      return academicSetupHttpService.openProgrammeIds(page);
    } catch (RestClientException exception) {
      throw unavailable(exception);
    }
  }

  public LookupPage<AcademicSetupHttpService.OpenIntake> startIntakes(
      List<UUID> programmeIds, java.util.Map<String, String> params) {
    try {
      return academicSetupHttpService.startIntakes(
          new AcademicSetupHttpService.IntakeSelection(programmeIds, params));
    } catch (RestClientException exception) {
      throw unavailable(exception);
    }
  }

  public List<AcademicAdmissionsIntake> getOpenAdmissionsIntakes() {
    try {
      List<AcademicAdmissionsIntake> intakes = academicSetupHttpService.getOpenAdmissionsIntakes();
      return intakes == null ? List.of() : intakes;
    } catch (RestClientException exception) {
      throw unavailable(exception);
    } catch (RuntimeException exception) {
      throw unavailable(exception);
    }
  }

  public AcademicAdmissionsIntake getAdmissionsIntake(UUID intakeId) {
    try {
      AcademicAdmissionsIntake intake = academicSetupHttpService.getAdmissionsIntake(intakeId);
      if (intake == null) {
        throw new ServiceDependencyUnavailableException(
            "Academic Setup returned an empty intake record.", null);
      }
      return intake;
    } catch (ServiceDependencyUnavailableException exception) {
      throw exception;
    } catch (RestClientResponseException exception) {
      if (exception.getStatusCode().value() == HttpStatus.BAD_REQUEST.value()) {
        throw new IllegalArgumentException(catalogueRejectionDetail(exception), exception);
      }
      throw unavailable(exception);
    } catch (RestClientException exception) {
      throw unavailable(exception);
    } catch (RuntimeException exception) {
      throw unavailable(exception);
    }
  }

  public ProgrammeHierarchyResolution getProgrammeHierarchy(UUID programmeId) {
    return getProgrammeHierarchy(programmeId, null);
  }

  public ProgrammeHierarchyResolution getProgrammeHierarchy(
      UUID programmeId, String authorization) {
    try {
      ProgrammeHierarchyResolution hierarchy;
      if (authorization != null) {
        hierarchy = academicSetupHttpService.getProgrammeHierarchy(authorization, programmeId);
      } else if (academicSetupBackgroundHttpService != null && !signedInUserPresent()) {
        // Event-driven workflow advances have no user token to relay.
        hierarchy = academicSetupBackgroundHttpService.getProgrammeHierarchy(programmeId);
      } else {
        hierarchy = academicSetupHttpService.getProgrammeHierarchy(programmeId);
      }
      if (hierarchy == null
          || hierarchy.highestAcademicUnit() == null
          || hierarchy.ancestorPath() == null
          || hierarchy.ancestorPath().isEmpty()) {
        throw new ServiceDependencyUnavailableException(
            "Academic Setup returned an incomplete programme hierarchy.", null);
      }
      return hierarchy;
    } catch (ServiceDependencyUnavailableException exception) {
      throw exception;
    } catch (RestClientResponseException exception) {
      if (exception.getStatusCode().value() == HttpStatus.BAD_REQUEST.value()
          || exception.getStatusCode().value() == HttpStatus.CONFLICT.value()) {
        throw new IllegalStateException(catalogueRejectionDetail(exception), exception);
      }
      throw unavailable(exception);
    } catch (RestClientException exception) {
      throw unavailable(exception);
    } catch (RuntimeException exception) {
      throw unavailable(exception);
    }
  }

  private static boolean signedInUserPresent() {
    return SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken;
  }

  private ServiceDependencyUnavailableException unavailable(Throwable exception) {
    return new ServiceDependencyUnavailableException(
        "Academic Setup is unavailable, so programme choices cannot be safely validated.",
        exception);
  }

  private String catalogueRejectionDetail(RestClientResponseException exception) {
    try {
      ProblemDetail problemDetail = exception.getResponseBodyAs(ProblemDetail.class);
      if (problemDetail != null
          && problemDetail.getDetail() != null
          && !problemDetail.getDetail().isBlank()) {
        return problemDetail.getDetail();
      }
    } catch (RestClientException ignored) {
      // Use the stable local message when a dependency returns a non-standard error body.
    }
    return "Academic Setup rejected the admissions catalogue request.";
  }

  public record AcademicAdmissionsCatalogue(
      UUID academicYearId,
      String academicYearName,
      UUID intakeId,
      String intakeCode,
      String intakeName,
      LocalDate intakeStartsOn,
      LocalDate intakeEndsOn,
      List<AcademicProgrammeOption> programmes) {}

  public record AcademicAdmissionsIntake(
      UUID intakeId,
      UUID academicYearId,
      String academicYearName,
      String code,
      String name,
      LocalDate startsOn,
      LocalDate endsOn,
      Instant offerAcceptanceDeadline,
      LocalDate registrationDate,
      LocalDate orientationDate,
      LocalDate commencementDate,
      String status,
      int maximumProgrammeChoices,
      List<AcademicProgrammeOption> programmes,
      List<zw.ac.uz.emhare.common.admissions.ProgrammeOfferDates> programmeOfferDates) {
    public AcademicAdmissionsIntake(
        UUID intakeId,
        UUID academicYearId,
        String academicYearName,
        String code,
        String name,
        LocalDate startsOn,
        LocalDate endsOn,
        Instant offerAcceptanceDeadline,
        LocalDate registrationDate,
        LocalDate orientationDate,
        LocalDate commencementDate,
        String status,
        int maximumProgrammeChoices,
        List<AcademicProgrammeOption> programmes) {
      this(
          intakeId,
          academicYearId,
          academicYearName,
          code,
          name,
          startsOn,
          endsOn,
          offerAcceptanceDeadline,
          registrationDate,
          orientationDate,
          commencementDate,
          status,
          maximumProgrammeChoices,
          programmes,
          List.of());
    }

    public int applicationNumberYear() {
      if (commencementDate != null) return commencementDate.getYear();
      // Older intakes can predate the mandatory commencement field.
      var year =
          java.util.regex.Pattern.compile("(?<![0-9])(?:19|20)[0-9]{2}(?![0-9])")
              .matcher(code + " " + academicYearName);
      if (year.find()) return Integer.parseInt(year.group());
      throw new IllegalStateException(
          "Set the intake commencement date before creating applications.");
    }

    public zw.ac.uz.emhare.common.admissions.ProgrammeOfferDates.Dates offerDatesFor(
        UUID programmeId) {
      if (programmeOfferDates != null)
        for (var exception : programmeOfferDates)
          if (exception.programmeId().equals(programmeId))
            return exception.resolve(registrationDate, orientationDate, commencementDate);
      return new zw.ac.uz.emhare.common.admissions.ProgrammeOfferDates.Dates(
          registrationDate, orientationDate, commencementDate);
    }

    public AcademicAdmissionsIntake(
        UUID intakeId,
        UUID academicYearId,
        String academicYearName,
        String code,
        String name,
        LocalDate startsOn,
        LocalDate endsOn,
        String status,
        int maximumProgrammeChoices,
        List<AcademicProgrammeOption> programmes) {
      this(
          intakeId,
          academicYearId,
          academicYearName,
          code,
          name,
          startsOn,
          endsOn,
          null,
          null,
          null,
          null,
          status,
          maximumProgrammeChoices,
          programmes);
    }
  }

  public record AcademicProgrammeOption(
      UUID programmeId,
      String programmeCode,
      String programmeName,
      String awardName,
      UUID programmeVersionId,
      String programmeVersionCode,
      UUID owningAcademicUnitId,
      String owningAcademicUnitName,
      int minimumDurationPeriods,
      int maximumDurationPeriods,
      UUID programmeTypeId,
      String programmeTypeCode,
      String programmeTypeName,
      UUID programmeLevelId,
      String programmeLevelCode,
      String programmeLevelName,
      int minimumEntryOptionSelections,
      int maximumEntryOptionSelections,
      List<AcademicProgrammeEntryOption> entryOptions) {
    public AcademicProgrammeOption(
        UUID programmeId,
        String programmeCode,
        String programmeName,
        String awardName,
        UUID programmeVersionId,
        String programmeVersionCode,
        UUID owningAcademicUnitId,
        String owningAcademicUnitName,
        int minimumDurationPeriods,
        int maximumDurationPeriods) {
      this(
          programmeId,
          programmeCode,
          programmeName,
          awardName,
          programmeVersionId,
          programmeVersionCode,
          owningAcademicUnitId,
          owningAcademicUnitName,
          minimumDurationPeriods,
          maximumDurationPeriods,
          null,
          null,
          null,
          null,
          null,
          null,
          0,
          0,
          List.of());
    }
  }

  public record AcademicProgrammeEntryOption(
      UUID id, String code, String name, String description, int sortOrder) {}

  public record ProgrammeHierarchyResolution(
      UUID programmeId,
      String programmeCode,
      String programmeName,
      AcademicUnitHierarchyNode owningAcademicUnit,
      AcademicUnitHierarchyNode highestAcademicUnit,
      List<AcademicUnitHierarchyNode> ancestorPath) {}

  public record AcademicUnitHierarchyNode(
      UUID id,
      UUID academicUnitTypeId,
      String academicUnitTypeCode,
      UUID parentId,
      String code,
      String name,
      String status,
      String legacyFacultyCode,
      String legacyDepartmentCode,
      long version) {}
}
