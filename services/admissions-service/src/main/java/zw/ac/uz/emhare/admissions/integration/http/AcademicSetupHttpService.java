package zw.ac.uz.emhare.admissions.integration.http;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;
import org.springframework.web.service.annotation.PostExchange;
import zw.ac.uz.emhare.admissions.integration.AcademicSetupCatalogueClient.AcademicAdmissionsCatalogue;
import zw.ac.uz.emhare.admissions.integration.AcademicSetupCatalogueClient.AcademicAdmissionsIntake;
import zw.ac.uz.emhare.admissions.integration.AcademicSetupCatalogueClient.AcademicIntakeReference;
import zw.ac.uz.emhare.admissions.integration.AcademicSetupCatalogueClient.FeeProgramme;
import zw.ac.uz.emhare.admissions.integration.AcademicSetupCatalogueClient.FeeProgrammeLevel;
import zw.ac.uz.emhare.admissions.integration.AcademicSetupCatalogueClient.LookupPage;
import zw.ac.uz.emhare.admissions.integration.AcademicSetupCatalogueClient.ProgrammeHierarchyResolution;

/** Consumer-owned Admissions view of Academic Setup. @author Tinashe K */
@HttpExchange(accept = "application/json")
public interface AcademicSetupHttpService {

  record ReportUnit(UUID id, UUID parentId, String code, String name) {}

  @GetExchange("/api/academic/lookups/academicUnits?size=100")
  LookupPage<ReportUnit> reportUnits(@RequestParam("page") int page);

  record RouteSelection(
      Set<UUID> programmeLevelIds,
      Set<UUID> programmeTypeIds,
      Set<UUID> academicUnitIds,
      Set<UUID> includedProgrammeIds,
      Set<UUID> excludedProgrammeIds) {}

  record ProgrammeMatches(Set<UUID> programmeIds) {}

  @PostExchange("/api/academic/lookups/route-programmes")
  ProgrammeMatches routeProgrammes(@RequestBody RouteSelection selection);

  record OpenIntake(
      UUID id, String code, String name, java.time.LocalDate endsOn, int maximumProgrammeChoices) {}

  record IntakeSelection(List<UUID> programmeIds, java.util.Map<String, String> params) {}

  @PostExchange("/api/academic/lookups/start-intakes")
  LookupPage<OpenIntake> startIntakes(@RequestBody IntakeSelection request);

  @GetExchange("/api/academic/lookups/open-programme-ids")
  List<UUID> openProgrammeIds(@RequestParam("page") int page);

  record EligibleProgramme(UUID id, String code, String name) {}

  record IntakeProgrammePage(
      List<UUID> programmeLevelIds, List<UUID> programmeIds, int page, int size, String search) {}

  @PostExchange("/api/academic/lookups/intake-programmes")
  LookupPage<EligibleProgramme> eligibleProgrammes(@RequestBody IntakeProgrammePage selection);

  @GetExchange("/api/academic/lookups/intakes?size=100")
  LookupPage<AcademicIntakeReference> getIntakeCalendar(
      @RequestParam("academicYearId") UUID academicYearId, @RequestParam("page") int page);

  @GetExchange("/api/academic/lookups/programmes?size=100")
  LookupPage<FeeProgramme> feeProgrammes(@RequestParam("ids") String ids);

  @GetExchange("/api/academic/lookups/programmeLevels?size=100")
  LookupPage<FeeProgrammeLevel> feeProgrammeLevels(@RequestParam("ids") String ids);

  @GetExchange("/api/academic/admissions-catalogue")
  AcademicAdmissionsCatalogue getAdmissionsCatalogue(
      @RequestParam("academicYearId") UUID academicYearId, @RequestParam("intakeId") UUID intakeId);

  @GetExchange("/api/academic/admissions-intakes")
  List<AcademicAdmissionsIntake> getOpenAdmissionsIntakes();

  @GetExchange("/api/academic/admissions-intakes/{intakeId}")
  AcademicAdmissionsIntake getAdmissionsIntake(@PathVariable("intakeId") UUID intakeId);

  @GetExchange("/api/academic/programmes/{programmeId}/hierarchy")
  ProgrammeHierarchyResolution getProgrammeHierarchy(@PathVariable("programmeId") UUID programmeId);

  @GetExchange("/api/academic/programmes/{programmeId}/hierarchy")
  ProgrammeHierarchyResolution getProgrammeHierarchy(
      @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
      @PathVariable("programmeId") UUID programmeId);
}
