package zw.ac.uz.emhare.admissions.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.support.RestClientAdapter;
import org.springframework.web.service.invoker.HttpServiceProxyFactory;
import zw.ac.uz.emhare.admissions.domain.model.ProgrammeScope;
import zw.ac.uz.emhare.admissions.integration.http.AcademicSetupBackgroundHttpService;
import zw.ac.uz.emhare.admissions.integration.http.AcademicSetupHttpService;
import zw.ac.uz.emhare.common.web.ServiceDependencyUnavailableException;

/**
 * @author Tinashe K
 */
class AcademicSetupCatalogueClientTest {
  @Test
  void applicationNumbersUseCommencementEvenWhenTheApplicationWindowWasLastYear() {
    var closing = java.time.LocalDate.of(2026, 12, 15);
    var intake =
        new AcademicSetupCatalogueClient.AcademicAdmissionsIntake(
            UUID.randomUUID(),
            UUID.randomUUID(),
            "2026/2027",
            "AUG",
            "August intake",
            closing.minusMonths(2),
            closing,
            null,
            null,
            null,
            java.time.LocalDate.of(2027, 8, 1),
            "OPEN",
            3,
            java.util.List.of());
    assertEquals(2027, intake.applicationNumberYear());
    var legacy =
        new AcademicSetupCatalogueClient.AcademicAdmissionsIntake(
            UUID.randomUUID(),
            UUID.randomUUID(),
            "2026/2027",
            "AUG2027",
            "August intake",
            closing.minusMonths(2),
            closing,
            "OPEN",
            3,
            java.util.List.of());
    assertEquals(2027, legacy.applicationNumberYear());
    var undated =
        new AcademicSetupCatalogueClient.AcademicAdmissionsIntake(
            UUID.randomUUID(),
            UUID.randomUUID(),
            "Autumn",
            "AUG",
            "August intake",
            closing.minusMonths(2),
            closing,
            "OPEN",
            3,
            java.util.List.of());
    assertThrows(IllegalStateException.class, undated::applicationNumberYear);
  }

  private static final UUID ACADEMIC_YEAR_ID =
      UUID.fromString("10000000-0000-0000-0000-000000000001");
  private static final UUID INTAKE_ID = UUID.fromString("20000000-0000-0000-0000-000000000002");

  private MockRestServiceServer server;
  private AcademicSetupCatalogueClient client;

  @Test
  void feeCatalogueMustProvideBothProgrammeAndLevelCollections() {
    var academic = org.mockito.Mockito.mock(AcademicSetupHttpService.class);
    var catalogueClient = new AcademicSetupCatalogueClient(academic);
    var id = UUID.randomUUID();
    var ids = java.util.Set.of(id);
    var empty = java.util.Set.<UUID>of();
    assertEquals(java.util.List.of(), catalogueClient.programmeFeeCatalogue(empty).programmes());
    org.mockito.Mockito.verifyNoInteractions(academic);
    org.mockito.Mockito.when(academic.feeProgrammes(id.toString()))
        .thenReturn(null)
        .thenReturn(new AcademicSetupCatalogueClient.LookupPage<>(null, 0))
        .thenReturn(new AcademicSetupCatalogueClient.LookupPage<>(java.util.List.of(), 1))
        .thenThrow(new org.springframework.web.client.ResourceAccessException("offline"));
    for (int invalidResponse = 0; invalidResponse < 3; invalidResponse++) {
      org.assertj.core.api.Assertions.assertThatIllegalStateException()
          .isThrownBy(() -> catalogueClient.programmeFeeCatalogue(ids))
          .withMessageContaining("incomplete");
    }
    assertThrows(
        ServiceDependencyUnavailableException.class,
        () -> catalogueClient.programmeFeeCatalogue(ids));
  }

  @Test
  void feeReadinessRequestsOnlyMappedProgrammesAndTheirLevels() {
    UUID programme = UUID.randomUUID();
    UUID level = UUID.randomUUID();
    server
        .expect(
            requestTo(
                "http://academic-setup.test/api/academic/lookups/programmes?size=100&ids="
                    + programme))
        .andRespond(
            withSuccess(
                """
                {"items":[{"id":"%s","status":"ACTIVE","programmeLevelId":"%s"}],"totalElements":1}
                """
                    .formatted(programme, level),
                MediaType.APPLICATION_JSON));
    server
        .expect(
            requestTo(
                "http://academic-setup.test/api/academic/lookups/programmeLevels?size=100&ids="
                    + level))
        .andRespond(
            withSuccess(
                """
                {"items":[{"id":"%s","status":"ACTIVE","code":"UG"}],"totalElements":1}
                """
                    .formatted(level),
                MediaType.APPLICATION_JSON));
    var catalogue = client.programmeFeeCatalogue(java.util.Set.of(programme));
    assertEquals(programme, catalogue.programmes().getFirst().id());
    assertEquals("UG", catalogue.programmeLevels().getFirst().code());
  }

  @Test
  void scopedIntakeDiscoveryUsesPageKeysAndPropagatesOutages() {
    String url = "http://academic-setup.test/api/academic/lookups/";
    server
        .expect(requestTo(url + "open-programme-ids?page=2"))
        .andRespond(withSuccess("[\"" + INTAKE_ID + "\"]", MediaType.APPLICATION_JSON));
    server
        .expect(requestTo(url + "start-intakes"))
        .andRespond(withSuccess("{\"items\":[],\"totalElements\":0}", MediaType.APPLICATION_JSON));
    server
        .expect(requestTo(url + "open-programme-ids?page=0"))
        .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
    server
        .expect(requestTo(url + "start-intakes"))
        .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
    var ids = java.util.List.of(INTAKE_ID);
    assertEquals(ids, client.openProgrammeIds(2));
    assertEquals(0L, client.startIntakes(ids, Map.of()).totalElements());
    assertThrows(ServiceDependencyUnavailableException.class, () -> client.openProgrammeIds(0));
    assertThrows(
        ServiceDependencyUnavailableException.class, () -> client.startIntakes(ids, Map.of()));
  }

  @Test
  void resolvesRouteSelectionAndFailsClosedOnMissingResults() {
    String url = "http://academic-setup.test/api/academic/lookups/route-programmes";
    var scope = new ProgrammeScope(Set.of(INTAKE_ID), Set.of(), Set.of(), Set.of());
    server
        .expect(requestTo(url))
        .andExpect(
            org.springframework.test.web.client.match.MockRestRequestMatchers.content()
                .json(
                    "{\"programmeLevelIds\":[\""
                        + INTAKE_ID
                        + "\"],\"programmeTypeIds\":[],\"academicUnitIds\":[],\"includedProgrammeIds\":[],\"excludedProgrammeIds\":[]}"))
        .andRespond(
            withSuccess(
                "{\"programmeIds\":[\"" + INTAKE_ID + "\"],\"programmeLevelIds\":[]}",
                MediaType.APPLICATION_JSON));
    server.expect(requestTo(url)).andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));
    server.expect(requestTo(url)).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
    assertEquals(Set.of(INTAKE_ID), client.matchingProgrammeIds(scope, Set.of()));
    for (int attempt = 0; attempt < 2; attempt++)
      assertThrows(
          ServiceDependencyUnavailableException.class,
          () -> client.matchingProgrammeIds(scope, Set.of()));
  }

  @BeforeEach
  void setUp() {
    RestClient.Builder restClientBuilder = RestClient.builder();
    server = MockRestServiceServer.bindTo(restClientBuilder).build();
    RestClient restClient =
        restClientBuilder
            .baseUrl("http://academic-setup.test")
            .requestInterceptor(
                (request, body, execution) -> {
                  request.getHeaders().setBearerAuth("forwarded-jwt");
                  return execution.execute(request, body);
                })
            .build();
    AcademicSetupHttpService httpService =
        HttpServiceProxyFactory.builderFor(RestClientAdapter.create(restClient))
            .build()
            .createClient(AcademicSetupHttpService.class);
    client = new AcademicSetupCatalogueClient(httpService);

    Instant now = Instant.now();
    Jwt jwt =
        new Jwt(
            "forwarded-jwt",
            now,
            now.plusSeconds(300),
            Map.of("alg", "none"),
            Map.of("sub", UUID.randomUUID().toString()));
    SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
  }

  @AfterEach
  void tearDown() {
    SecurityContextHolder.clearContext();
    server.verify();
  }

  @Test
  void calendarContractIncludesClosedIntakesAndFiltersByAcademicYear() {
    server
        .expect(
            requestTo(
                "http://academic-setup.test/api/academic/lookups/intakes?size=100&academicYearId="
                    + ACADEMIC_YEAR_ID
                    + "&page=0"))
        .andRespond(
            withSuccess(
                """
{"items":[
  {"id":"20000000-0000-0000-0000-000000000002","academicYearId":"10000000-0000-0000-0000-000000000001","status":"CLOSED"},
  {"id":"20000000-0000-0000-0000-000000000003","academicYearId":"10000000-0000-0000-0000-000000000004","status":"OPEN"}
],"totalElements":2}
""",
                MediaType.APPLICATION_JSON));
    assertEquals(
        java.util.List.of(INTAKE_ID), client.getIntakeIdsForAcademicYear(ACADEMIC_YEAR_ID));
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(strings = {"null", "{}"})
  void absentIntakeCalendarFailsClosed(String response) {
    server
        .expect(
            requestTo(
                "http://academic-setup.test/api/academic/lookups/intakes?size=100&academicYearId="
                    + ACADEMIC_YEAR_ID
                    + "&page=0"))
        .andRespond(withSuccess(response, MediaType.APPLICATION_JSON));
    assertThrows(
        ServiceDependencyUnavailableException.class,
        () -> client.getIntakeIdsForAcademicYear(ACADEMIC_YEAR_ID));
  }

  @Test
  void unavailableIntakeCalendarDoesNotSilentlyRemoveTheYearFilter() {
    server
        .expect(
            requestTo(
                "http://academic-setup.test/api/academic/lookups/intakes?size=100&academicYearId="
                    + ACADEMIC_YEAR_ID
                    + "&page=0"))
        .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
    assertThrows(
        ServiceDependencyUnavailableException.class,
        () -> client.getIntakeIdsForAcademicYear(ACADEMIC_YEAR_ID));
  }

  @Test
  void getAdmissionsCatalogue_shouldPreserveAcademicBusinessConflict() {
    expectCatalogueRequest(
        HttpStatus.CONFLICT, "The intake must be open before applications can start.");

    IllegalStateException exception =
        assertThrows(
            IllegalStateException.class,
            () -> client.getAdmissionsCatalogue(ACADEMIC_YEAR_ID, INTAKE_ID));

    assertEquals("The intake must be open before applications can start.", exception.getMessage());
  }

  @Test
  void getAdmissionsCatalogue_shouldPreserveInvalidAcademicSelection() {
    expectCatalogueRequest(
        HttpStatus.BAD_REQUEST, "The selected intake does not belong to the academic year.");

    IllegalArgumentException exception =
        assertThrows(
            IllegalArgumentException.class,
            () -> client.getAdmissionsCatalogue(ACADEMIC_YEAR_ID, INTAKE_ID));

    assertEquals(
        "The selected intake does not belong to the academic year.", exception.getMessage());
  }

  @Test
  void getAdmissionsCatalogue_shouldFailClosedForDependencyFailure() {
    expectCatalogueRequest(HttpStatus.INTERNAL_SERVER_ERROR, "Unexpected dependency failure.");

    assertThrows(
        ServiceDependencyUnavailableException.class,
        () -> client.getAdmissionsCatalogue(ACADEMIC_YEAR_ID, INTAKE_ID));
  }

  @Test
  void getProgrammeHierarchyForwardsAuthenticationAndPreservesTheRootPathContract() {
    UUID programmeId = UUID.fromString("30000000-0000-0000-0000-000000000003");
    UUID rootUnitId = UUID.fromString("40000000-0000-0000-0000-000000000004");
    UUID leafUnitId = UUID.fromString("50000000-0000-0000-0000-000000000005");
    String root =
        "{\"id\":\""
            + rootUnitId
            + "\",\"academicUnitTypeId\":\""
            + UUID.randomUUID()
            + "\",\"academicUnitTypeCode\":\"COLLEGE\",\"parentId\":null,\"code\":\"SCI\","
            + "\"name\":\"College of Science\",\"status\":\"ACTIVE\",\"version\":0}";
    String leaf =
        "{\"id\":\""
            + leafUnitId
            + "\",\"academicUnitTypeId\":\""
            + UUID.randomUUID()
            + "\",\"academicUnitTypeCode\":\"SCHOOL\",\"parentId\":\""
            + rootUnitId
            + "\",\"code\":\"COMP\",\"name\":\"School of"
            + " Computing\",\"status\":\"ACTIVE\",\"version\":0}";
    server
        .expect(
            requestTo(
                "http://academic-setup.test/api/academic/programmes/" + programmeId + "/hierarchy"))
        .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer forwarded-jwt"))
        .andRespond(
            withSuccess(
                "{\"programmeId\":\""
                    + programmeId
                    + "\",\"programmeCode\":\"BSC-CS\",\"programmeName\":\"Computer Science\","
                    + "\"owningAcademicUnit\":"
                    + leaf
                    + ",\"highestAcademicUnit\":"
                    + root
                    + ",\"ancestorPath\":["
                    + root
                    + ","
                    + leaf
                    + "]}",
                MediaType.APPLICATION_JSON));

    var hierarchy = client.getProgrammeHierarchy(programmeId);

    assertEquals(rootUnitId, hierarchy.highestAcademicUnit().id());
    assertEquals(leafUnitId, hierarchy.owningAcademicUnit().id());
    assertEquals(2, hierarchy.ancestorPath().size());
  }

  @Test
  void getProgrammeHierarchyUsesTheBackgroundClientWhenNoUserIsSignedIn() {
    SecurityContextHolder.clearContext();
    UUID programmeId = UUID.randomUUID();
    UUID unitId = UUID.randomUUID();
    String unit =
        "{\"id\":\""
            + unitId
            + "\",\"academicUnitTypeId\":\""
            + UUID.randomUUID()
            + "\",\"academicUnitTypeCode\":\"FACULTY\",\"parentId\":null,\"code\":\"SCI\","
            + "\"name\":\"Faculty of Science\",\"status\":\"ACTIVE\",\"version\":0}";
    RestClient.Builder backgroundBuilder = RestClient.builder();
    MockRestServiceServer backgroundServer =
        MockRestServiceServer.bindTo(backgroundBuilder).build();
    backgroundServer
        .expect(
            requestTo(
                "http://academic-setup.test/api/academic/programmes/" + programmeId + "/hierarchy"))
        .andRespond(
            withSuccess(
                "{\"programmeId\":\""
                    + programmeId
                    + "\",\"programmeCode\":\"BSCCS\",\"programmeName\":\"Computer Science\","
                    + "\"owningAcademicUnit\":"
                    + unit
                    + ",\"highestAcademicUnit\":"
                    + unit
                    + ",\"ancestorPath\":["
                    + unit
                    + "]}",
                MediaType.APPLICATION_JSON));
    AcademicSetupBackgroundHttpService background =
        HttpServiceProxyFactory.builderFor(
                RestClientAdapter.create(
                    backgroundBuilder.baseUrl("http://academic-setup.test").build()))
            .build()
            .createClient(AcademicSetupBackgroundHttpService.class);
    AcademicSetupCatalogueClient eventClient =
        new AcademicSetupCatalogueClient(
            HttpServiceProxyFactory.builderFor(RestClientAdapter.create(RestClient.create()))
                .build()
                .createClient(AcademicSetupHttpService.class),
            background);

    var hierarchy = eventClient.getProgrammeHierarchy(programmeId);

    assertEquals(unitId, hierarchy.highestAcademicUnit().id());
    backgroundServer.verify();
  }

  private void expectCatalogueRequest(HttpStatus status, String detail) {
    String requestUrl =
        "http://academic-setup.test/api/academic/admissions-catalogue"
            + "?academicYearId="
            + ACADEMIC_YEAR_ID
            + "&intakeId="
            + INTAKE_ID;
    server
        .expect(requestTo(requestUrl))
        .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer forwarded-jwt"))
        .andRespond(
            withStatus(status)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body("{\"title\":\"Academic catalogue rejected\",\"detail\":\"" + detail + "\"}"));
  }
}
