package zw.ac.uz.emhare.studentrecords.integration.http;

import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;
import zw.ac.uz.emhare.studentrecords.registration.AcademicRegistrationCatalogueClient.ProgrammeHierarchy;
import zw.ac.uz.emhare.studentrecords.registration.AcademicRegistrationCatalogueClient.ProgrammeVersion;
import zw.ac.uz.emhare.studentrecords.registration.AcademicRegistrationCatalogueClient.RegistrationCatalogue;

/** Consumer-owned Student Records view of Academic Setup registration data. @author Tinashe K */
@HttpExchange(accept = "application/json")
public interface AcademicSetupRegistrationHttpService {

  @GetExchange("/api/academic/registration-catalogue")
  RegistrationCatalogue getRegistrationCatalogue(
      @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
      @RequestParam("academicPeriodId") UUID academicPeriodId,
      @RequestParam("programmeVersionId") UUID programmeVersionId,
      @RequestParam("periodNumber") int programmePeriodNumber);

  @GetExchange("/api/academic/registration-catalogue")
  RegistrationCatalogue getRegistrationCatalogueForProgramme(
      @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
      @RequestParam("academicPeriodId") UUID academicPeriodId,
      @RequestParam("programmeId") UUID programmeId,
      @RequestParam("periodNumber") int programmePeriodNumber);

  @GetExchange("/api/academic/programmes/{programmeId}/hierarchy")
  ProgrammeHierarchy getProgrammeHierarchy(
      @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
      @org.springframework.web.bind.annotation.PathVariable("programmeId") UUID programmeId);

  @GetExchange("/api/academic/programmes/{programmeId}/versions")
  List<ProgrammeVersion> getProgrammeVersions(
      @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
      @org.springframework.web.bind.annotation.PathVariable("programmeId") UUID programmeId);
}
