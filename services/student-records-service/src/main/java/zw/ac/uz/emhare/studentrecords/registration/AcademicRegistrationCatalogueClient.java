package zw.ac.uz.emhare.studentrecords.registration;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.cloud.client.circuitbreaker.NoFallbackAvailableException;
import org.springframework.http.ProblemDetail;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import zw.ac.uz.emhare.common.web.ServiceDependencyUnavailableException;
import zw.ac.uz.emhare.studentrecords.integration.http.AcademicSetupRegistrationHttpService;

/**
 * @author Tinashe K
 */
@Component
public class AcademicRegistrationCatalogueClient {

  private final AcademicSetupRegistrationHttpService academicSetupRegistrationHttpService;

  public AcademicRegistrationCatalogueClient(
      AcademicSetupRegistrationHttpService academicSetupRegistrationHttpService) {
    this.academicSetupRegistrationHttpService = academicSetupRegistrationHttpService;
  }

  public RegistrationCatalogue getRegistrationCatalogue(
      UUID academicPeriodId, UUID programmeVersionId, int programmePeriodNumber) {
    return requestCatalogue(
        () ->
            academicSetupRegistrationHttpService.getRegistrationCatalogue(
                bearerAuthorization(),
                academicPeriodId,
                programmeVersionId,
                programmePeriodNumber));
  }

  public RegistrationCatalogue getRegistrationCatalogueForProgramme(
      UUID academicPeriodId, UUID programmeId, int programmePeriodNumber) {
    return requestCatalogue(
        () ->
            academicSetupRegistrationHttpService.getRegistrationCatalogueForProgramme(
                bearerAuthorization(), academicPeriodId, programmeId, programmePeriodNumber));
  }

  private RegistrationCatalogue requestCatalogue(
      java.util.function.Supplier<RegistrationCatalogue> request) {
    try {
      RegistrationCatalogue catalogue = request.get();
      if (catalogue == null) {
        throw new ServiceDependencyUnavailableException(
            "Academic Setup returned an empty registration catalogue.", null);
      }
      return catalogue;
    } catch (NoFallbackAvailableException exception) {
      if (exception.getCause() instanceof RestClientResponseException response) {
        throw catalogueFailure(response);
      }
      throw unavailable(exception);
    } catch (RestClientResponseException exception) {
      throw catalogueFailure(exception);
    } catch (RestClientException exception) {
      throw unavailable(exception);
    }
  }

  private RuntimeException catalogueFailure(RestClientResponseException response) {
    return switch (response.getStatusCode().value()) {
      case 400 -> new IllegalArgumentException(rejectionDetail(response), response);
      case 409 -> new IllegalStateException(rejectionDetail(response), response);
      default -> unavailable(response);
    };
  }

  public ProgrammeTransferRoute getProgrammeTransferRoute(
      UUID sourceProgrammeId, UUID targetProgrammeId, UUID targetProgrammeVersionId) {
    try {
      String authorization = bearerAuthorization();
      ProgrammeHierarchy source =
          academicSetupRegistrationHttpService.getProgrammeHierarchy(
              authorization, sourceProgrammeId);
      ProgrammeHierarchy target =
          academicSetupRegistrationHttpService.getProgrammeHierarchy(
              authorization, targetProgrammeId);
      ProgrammeVersion targetVersion =
          academicSetupRegistrationHttpService
              .getProgrammeVersions(authorization, targetProgrammeId)
              .stream()
              .filter(version -> version.id().equals(targetProgrammeVersionId))
              .findFirst()
              .orElseThrow(
                  () ->
                      new IllegalArgumentException(
                          "Target programme version does not belong to the target programme."));
      if (!"APPROVED".equals(targetVersion.status())) {
        throw new IllegalStateException("Target programme version must be approved.");
      }
      AcademicUnit sourceFaculty = faculty(source);
      AcademicUnit targetFaculty = faculty(target);
      return new ProgrammeTransferRoute(
          source.programmeId(),
          source.owningAcademicUnit(),
          sourceFaculty,
          target.programmeId(),
          target.programmeCode(),
          target.programmeName(),
          targetVersion.id(),
          targetVersion.versionCode(),
          target.owningAcademicUnit(),
          targetFaculty,
          sourceFaculty.id().equals(targetFaculty.id()));
    } catch (IllegalArgumentException | IllegalStateException exception) {
      throw exception;
    } catch (RestClientResponseException exception) {
      String detail = rejectionDetail(exception);
      if (exception.getStatusCode().is4xxClientError()) {
        throw new IllegalArgumentException(detail, exception);
      }
      throw unavailable(exception);
    } catch (RestClientException exception) {
      throw unavailable(exception);
    }
  }

  private AcademicUnit faculty(ProgrammeHierarchy hierarchy) {
    return hierarchy.ancestorPath().stream()
        .filter(unit -> "FACULTY".equalsIgnoreCase(unit.academicUnitTypeCode()))
        .findFirst()
        .orElse(hierarchy.highestAcademicUnit());
  }

  private String bearerAuthorization() {
    Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
    if (!(authentication instanceof JwtAuthenticationToken jwtAuthenticationToken)) {
      throw new IllegalStateException(
          "JWT authentication is required for governed registration catalogue access.");
    }
    return "Bearer " + jwtAuthenticationToken.getToken().getTokenValue();
  }

  private ServiceDependencyUnavailableException unavailable(RuntimeException exception) {
    return new ServiceDependencyUnavailableException(
        "Academic Setup is unavailable, so registration cannot be safely validated.", exception);
  }

  private String rejectionDetail(RestClientResponseException exception) {
    try {
      ProblemDetail problemDetail = exception.getResponseBodyAs(ProblemDetail.class);
      if (problemDetail != null
          && problemDetail.getDetail() != null
          && !problemDetail.getDetail().isBlank()) {
        return problemDetail.getDetail();
      }
    } catch (RestClientException ignored) {
      // Use the stable local message when the dependency returns a non-standard body.
    }
    return "Academic Setup rejected the registration catalogue request.";
  }

  public record RegistrationCatalogue(
      UUID academicPeriodId,
      String academicPeriodCode,
      String academicPeriodName,
      LocalDate academicPeriodStartsOn,
      LocalDate academicPeriodEndsOn,
      UUID programmeVersionId,
      UUID programmeId,
      String programmeCode,
      String programmeName,
      String programmeVersionCode,
      UUID owningAcademicUnitId,
      String owningAcademicUnitCode,
      String owningAcademicUnitName,
      UUID programmeLevelId,
      String programmeLevelCode,
      String programmeLevelName,
      int periodNumber,
      List<RegistrationModuleOption> modules) {}

  public record RegistrationModuleOption(
      UUID curriculumModuleId,
      UUID moduleId,
      String moduleCode,
      String moduleName,
      String moduleType,
      BigDecimal creditValue,
      BigDecimal minimumMarkRequired,
      int sortOrder,
      List<RegistrationModuleRequirement> requirements,
      Integer capacityLimit,
      String timetableSlotsJson,
      Long offeringPolicyVersion) {
    public RegistrationModuleOption(
        UUID curriculumModuleId,
        UUID moduleId,
        String moduleCode,
        String moduleName,
        String moduleType,
        BigDecimal creditValue,
        BigDecimal minimumMarkRequired,
        int sortOrder) {
      this(
          curriculumModuleId,
          moduleId,
          moduleCode,
          moduleName,
          moduleType,
          creditValue,
          minimumMarkRequired,
          sortOrder,
          List.of(),
          null,
          "[]",
          null);
    }
  }

  public record RegistrationModuleRequirement(
      UUID requiredCurriculumModuleId,
      UUID requiredModuleId,
      String requiredModuleCode,
      String requirementType,
      BigDecimal minimumMark) {}

  public record AcademicUnit(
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

  public record ProgrammeHierarchy(
      UUID programmeId,
      String programmeCode,
      String programmeName,
      AcademicUnit owningAcademicUnit,
      AcademicUnit highestAcademicUnit,
      List<AcademicUnit> ancestorPath) {}

  public record ProgrammeVersion(
      UUID id,
      UUID programmeId,
      String programmeCode,
      String versionCode,
      LocalDate effectiveFrom,
      LocalDate effectiveTo,
      String status,
      UUID approvedByUserId,
      java.time.Instant approvedAt,
      long version,
      long curriculumModuleCount,
      BigDecimal totalCredits) {}

  public record ProgrammeTransferRoute(
      UUID sourceProgrammeId,
      AcademicUnit sourceAcademicUnit,
      AcademicUnit sourceFaculty,
      UUID targetProgrammeId,
      String targetProgrammeCode,
      String targetProgrammeName,
      UUID targetProgrammeVersionId,
      String targetProgrammeVersionCode,
      AcademicUnit targetAcademicUnit,
      AcademicUnit targetFaculty,
      boolean sameFaculty) {}
}
