package zw.ac.uz.emhare.admissions.reporting.application;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.support.RestClientAdapter;
import org.springframework.web.service.invoker.HttpServiceProxyFactory;
import zw.ac.uz.emhare.admissions.integration.AcademicSetupCatalogueClient.LookupPage;
import zw.ac.uz.emhare.admissions.integration.http.AcademicSetupHttpService;
import zw.ac.uz.emhare.admissions.integration.http.AcademicSetupHttpService.ReportUnit;
import zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence.AdmissionsPipelineReportRepository;
import zw.ac.uz.emhare.common.web.ServiceDependencyUnavailableException;

/**
 * @author Tinashe K
 */
class ReportAcademicUnitsTest {
  private final UUID root = UUID.randomUUID(), branch = UUID.randomUUID(), leaf = UUID.randomUUID();
  private final AcademicSetupHttpService client = mock(AcademicSetupHttpService.class);
  private final ReportAcademicUnits units = new ReportAcademicUnits(client);

  @Test
  void readsAcademicSetupLookupContract() {
    var builder = RestClient.builder().baseUrl("http://academic.test");
    var server = MockRestServiceServer.bindTo(builder).build();
    var http =
        HttpServiceProxyFactory.builderFor(RestClientAdapter.create(builder.build()))
            .build()
            .createClient(AcademicSetupHttpService.class);
    server
        .expect(
            requestTo("http://academic.test/api/academic/lookups/academicUnits?size=100&page=0"))
        .andRespond(
            withSuccess(
                """
          {"items":[{"id":"%s","parentId":null,"code":"SCI","name":"Science","status":"ACTIVE"}],"totalElements":1}
          """
                    .formatted(root),
                MediaType.APPLICATION_JSON));
    assertEquals("Science", new ReportAcademicUnits(http).scope(root).name());
    server.verify();
  }

  @Test
  void followsAllLevelsAndPagesAndRestrictsProgrammeChoices() {
    when(client.reportUnits(0))
        .thenReturn(
            new LookupPage<>(
                List.of(
                    new ReportUnit(root, null, "SCI", "Science"),
                    new ReportUnit(branch, root, "M", "Maths")),
                4));
    when(client.reportUnits(1))
        .thenReturn(
            new LookupPage<>(
                List.of(
                    new ReportUnit(leaf, branch, "S", "Stats"),
                    new ReportUnit(UUID.randomUUID(), null, "A", "Arts")),
                4));
    var repository = mock(AdmissionsPipelineReportRepository.class);
    var service =
        new AdmissionsPipelineReportService(repository, java.time.Clock.systemUTC(), units);
    var roots = service.options("academicUnits", Map.of("size", "1"));
    assertEquals(2, roots.totalElements());
    assertTrue(roots.items().getFirst().hasChildren());
    var params = Map.of("parentId", root.toString(), "search", " MATH ", "ids", branch.toString());
    assertEquals(branch.toString(), units.options(params).items().getFirst().id());
    assertEquals(0, units.options(Map.of("search", "none")).totalElements());
    assertEquals(0, units.options(Map.of("ids", leaf.toString())).totalElements());
    assertEquals(List.of(root, branch, leaf), service.unitScope(root).ids());
    assertTrue(units.scope(branch).hasChildren());
    assertEquals(List.of(root, branch, leaf), units.scope(leaf).path());
    assertFalse(units.scope(leaf).hasChildren());
    var scope = Map.of("academicUnitId", root.toString());
    service.options("programmes", scope);
    verify(repository).options("programmes", scope, units.scope(root));
    service.options("programmes", Map.of());
    service.options("statuses", Map.of());
    verify(repository).options("statuses", Map.of());
    assertThrows(IllegalArgumentException.class, () -> units.scope(UUID.randomUUID()));
  }

  @Test
  void invalidOrIncompleteTreesCannotBroadenResults() {
    assertNull(units.scope(null));
    var cycle = new ReportUnit(root, root, "C", "Cycle");
    when(client.reportUnits(0)).thenReturn(new LookupPage<>(List.of(cycle), 1));
    assertThrows(IllegalArgumentException.class, () -> units.scope(root));
    when(client.reportUnits(0)).thenReturn(new LookupPage<>(List.of(), 0));
    assertEquals(0, units.options(Map.of()).totalElements());
    when(client.reportUnits(0)).thenReturn(new LookupPage<>(List.of(cycle, cycle), 2));
    assertThrows(ServiceDependencyUnavailableException.class, () -> units.scope(root));
    when(client.reportUnits(0)).thenReturn(null);
    assertThrows(ServiceDependencyUnavailableException.class, () -> units.scope(root));
    when(client.reportUnits(0)).thenReturn(new LookupPage<>(null, 1));
    assertThrows(ServiceDependencyUnavailableException.class, () -> units.scope(root));
    when(client.reportUnits(0)).thenReturn(new LookupPage<>(List.of(), 1));
    assertThrows(ServiceDependencyUnavailableException.class, () -> units.scope(root));
  }
}
