package zw.ac.uz.emhare.admissions.application;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationType;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationTypeRepository;
import zw.ac.uz.emhare.admissions.integration.FinanceCatalogueClient;
import zw.ac.uz.emhare.common.admissions.IntakeOpeningRequest;
import zw.ac.uz.emhare.common.admissions.IntakeOpeningRequest.ProgrammeTarget;

class AdmissionsIntakeReadinessServiceTest {
  private final ApplicationTypeRepository types = mock(ApplicationTypeRepository.class);
  private final ApplicationRouteConfigurationService routes =
      mock(ApplicationRouteConfigurationService.class);
  private final FinanceCatalogueClient finance = mock(FinanceCatalogueClient.class);
  private final AdmissionsIntakeReadinessService service =
      new AdmissionsIntakeReadinessService(types, routes, finance);
  private final ProgrammeTarget target =
      new ProgrammeTarget(UUID.randomUUID(), "MATH", UUID.randomUUID(), "UG");
  private final IntakeOpeningRequest request =
      new IntakeOpeningRequest(Instant.parse("2027-08-01T00:00:00Z"), List.of(target));

  private ApplicationRouteConfigurationSummary mappedRoute() {
    var type = mock(ApplicationType.class);
    var id = UUID.randomUUID();
    when(type.getId()).thenReturn(id);
    when(type.isActive()).thenReturn(true);
    when(types.findAllByDeletedAtIsNullOrderByNameAsc())
        .thenReturn(List.of(mock(ApplicationType.class), type));
    var route = mock(ApplicationRouteConfigurationSummary.class);
    when(routes.configuration(id)).thenReturn(route);
    when(route.code()).thenReturn("UNDERGRAD");
    when(route.programmes())
        .thenReturn(
            List.of(
                new ApplicationRouteConfigurationSummary.ProgrammeMappingSummary(
                    target.programmeId(), "MATH", "Mathematics")));
    return route;
  }

  @Test
  void authorisedFeeFreeRouteNeedsNoFinanceCallOrQuota() {
    var route = mappedRoute();
    when(route.readyForActivation()).thenReturn(true);
    when(route.feePolicyStatus()).thenReturn("FEE_FREE");
    assertThat(service.blockers(request, "Bearer fixture")).isEmpty();
    verifyNoInteractions(finance);
  }

  @Test
  void everyApplicantCategoryMustResolveAtTheOpeningInstant() {
    var route = mappedRoute();
    when(route.readyForActivation()).thenReturn(true);
    when(route.feePolicyStatus()).thenReturn("FEE_STRUCTURE");
    var missing =
        new FinanceCatalogueClient.ResolveApplicationFeeStructureRequest(
            "APPLICATION", request.effectiveAt(), target.levelId(), "UG", "SADC");
    when(finance.resolveApplicationFeeStructure("Bearer fixture", missing))
        .thenThrow(new IllegalStateException("No applicable fee"));
    assertThat(service.blockers(request, "Bearer fixture"))
        .singleElement()
        .asString()
        .contains("UG", "SADC", "Finance");
    verify(finance, times(4)).resolveApplicationFeeStructure(eq("Bearer fixture"), any());
  }

  @Test
  void missingMappingsIncompleteEvidenceAndAmbiguousProgrammeLevelsIdentifyTheOwner() {
    var route = mappedRoute();
    when(route.readinessBlockers()).thenReturn(List.of("Missing references"));
    var other = new ProgrammeTarget(UUID.randomUUID(), "MBA", UUID.randomUUID(), "PG");
    var mixed = new IntakeOpeningRequest(request.effectiveAt(), List.of(target, other));
    assertThat(service.blockers(mixed, "Bearer fixture"))
        .hasSize(2)
        .anyMatch(issue -> issue.contains("Missing references"))
        .anyMatch(issue -> issue.contains("map MBA"));
    when(route.readyForActivation()).thenReturn(true);
    when(route.programmes())
        .thenReturn(
            List.of(
                new ApplicationRouteConfigurationSummary.ProgrammeMappingSummary(
                    target.programmeId(), "MATH", "Math"),
                new ApplicationRouteConfigurationSummary.ProgrammeMappingSummary(
                    other.programmeId(), "MBA", "Business")));
    assertThat(service.blockers(mixed, "Bearer fixture"))
        .singleElement()
        .asString()
        .contains("one programme level");
    verifyNoInteractions(finance);
  }

  @Test
  void refusesMissingIntakePrerequisites() {
    assertThatThrownBy(
            () ->
                service.blockers(new IntakeOpeningRequest(null, List.of(target)), "Bearer fixture"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(
            () ->
                service.blockers(
                    new IntakeOpeningRequest(request.effectiveAt(), List.of()), "Bearer fixture"))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
