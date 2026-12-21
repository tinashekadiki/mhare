package zw.ac.uz.emhare.admissions.application;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import zw.ac.uz.emhare.admissions.api.controller.IntakeCoverageController;
import zw.ac.uz.emhare.admissions.api.model.IntakeCoverageRequest;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationType;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationTypeProgrammeMapping;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationTypeProgrammeMappingRepository;
import zw.ac.uz.emhare.admissions.integration.AcademicSetupCatalogueClient.LookupPage;
import zw.ac.uz.emhare.admissions.integration.http.AcademicSetupHttpService;
import zw.ac.uz.emhare.admissions.integration.http.AcademicSetupHttpService.EligibleProgramme;

/**
 * @author Tinashe K
 */
class IntakeCoverageServiceTest {
  private final AcademicSetupHttpService academic = mock(AcademicSetupHttpService.class);
  private final ApplicationTypeProgrammeMappingRepository mappings =
      mock(ApplicationTypeProgrammeMappingRepository.class);
  private final ApplicationRouteConfigurationService routes =
      mock(ApplicationRouteConfigurationService.class);
  private final AdmissionQuotaConfigurationService quotas =
      mock(AdmissionQuotaConfigurationService.class);
  private final IntakeCoverageController controller =
      new IntakeCoverageController(new IntakeCoverageService(academic, mappings, routes, quotas));
  private final IntakeCoverageRequest request =
      new IntakeCoverageRequest(UUID.randomUUID(), List.of(UUID.randomUUID()), List.of());

  @Test
  void usesResolvedIdsInsteadOfCountingAnExcludedMapping() {
    var included = new EligibleProgramme(UUID.randomUUID(), "UG", "Undergraduate");
    var excluded = new EligibleProgramme(UUID.randomUUID(), "EX", "Exception");
    var type = mock(ApplicationType.class);
    when(type.getId()).thenReturn(UUID.randomUUID());
    when(type.isActive()).thenReturn(true);
    when(academic.eligibleProgrammes(any()))
        .thenReturn(new LookupPage<>(List.of(included, excluded), 2));
    when(mappings.scopedTypes()).thenReturn(List.of(type));
    when(mappings.findActiveMappings(any()))
        .thenReturn(
            List.of(new ApplicationTypeProgrammeMapping(type, excluded.id(), "EX", "Exception")));
    var configuration = mock(ApplicationRouteConfigurationSummary.class);
    when(routes.configuration(type.getId())).thenReturn(configuration);
    when(configuration.eligibleProgrammeIds()).thenReturn(java.util.Set.of(included.id()));
    var coverage = controller.coverage(request);
    assertThat(coverage.unassignedCode()).isEqualTo("EX");
    assertThat(coverage.routes().getFirst().programmes()).containsExactly(included);
    verify(routes).configuration(type.getId());
  }

  @Test
  void aggregatesOnlyMatchedMappingsAndFindsGapsBeyondFirstPage() {
    var rows =
        IntStream.range(0, 101)
            .mapToObj(
                index ->
                    new EligibleProgramme(UUID.randomUUID(), "P" + index, "Programme " + index))
            .toList();
    when(academic.eligibleProgrammes(any()))
        .thenReturn(
            new LookupPage<>(rows.subList(0, 100), 101),
            new LookupPage<>(rows.subList(100, 101), 101));
    var type = mock(ApplicationType.class);
    UUID id = UUID.randomUUID();
    when(type.getId()).thenReturn(id);
    when(type.isActive()).thenReturn(true);
    var configuration = mock(ApplicationRouteConfigurationSummary.class);
    when(routes.configuration(id)).thenReturn(configuration);
    when(mappings.findActiveMappings(any()))
        .thenAnswer(
            call ->
                rows.stream()
                    .filter(
                        row ->
                            call.<List<UUID>>getArgument(0).contains(row.id())
                                && !row.code().equals("P100"))
                    .map(
                        row ->
                            new ApplicationTypeProgrammeMapping(
                                type, row.id(), row.code(), row.name()))
                    .toList());
    var summary = controller.coverage(request);
    assertThat(summary.total()).isEqualTo(101);
    assertThat(summary.unassignedCode()).isEqualTo("P100");
    assertThat(summary.routes())
        .singleElement()
        .satisfies(
            route -> {
              assertThat(route.total()).isEqualTo(100);
              assertThat(route.programmes()).hasSize(25);
              assertThat(route.allCoveredByActive()).isTrue();
            });
  }

  @Test
  void rejectsMissingOrIncompleteReadResults() {
    when(academic.eligibleProgrammes(any()))
        .thenReturn(null, new LookupPage<>(null, 2), new LookupPage<>(List.of(), 3));
    assertThatThrownBy(() -> controller.coverage(request))
        .isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> controller.coverage(request))
        .isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> controller.coverage(request))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void distinguishesInactiveMappingsAndMissingCoverageForAnUnsavedIntake() {
    var p = new EligibleProgramme(UUID.randomUUID(), "ABC", "Alpha");
    var unassigned = new EligibleProgramme(UUID.randomUUID(), "DEF", "Beta");
    var extra = new EligibleProgramme(UUID.randomUUID(), "GHI", "Gamma");
    var type = mock(ApplicationType.class);
    UUID id = UUID.randomUUID();
    when(type.getId()).thenReturn(id);
    when(routes.configuration(id)).thenReturn(mock(ApplicationRouteConfigurationSummary.class));
    when(mappings.findActiveMappings(any()))
        .thenReturn(List.of(new ApplicationTypeProgrammeMapping(type, p.id(), p.code(), p.name())));
    when(academic.eligibleProgrammes(any()))
        .thenReturn(new LookupPage<>(List.of(p, unassigned, extra), 3));
    var result =
        controller.coverage(
            new IntakeCoverageRequest(null, request.programmeLevelIds(), List.of()));
    assertThat(result.unassignedCode()).isEqualTo("DEF");
    assertThat(result.routes().getFirst().allCoveredByActive()).isFalse();
    verifyNoInteractions(quotas);
  }

  @Test
  void emptyCatalogueDoesNotRequireRouteQueries() {
    when(academic.eligibleProgrammes(any())).thenReturn(new LookupPage<>(List.of(), 0));
    assertThat(controller.coverage(request).routes()).isEmpty();
    verifyNoInteractions(mappings, routes);
  }
}
