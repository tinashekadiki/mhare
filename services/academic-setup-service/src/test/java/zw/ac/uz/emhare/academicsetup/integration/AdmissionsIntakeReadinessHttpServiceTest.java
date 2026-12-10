package zw.ac.uz.emhare.academicsetup.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.support.RestClientAdapter;
import org.springframework.web.service.invoker.HttpServiceProxyFactory;
import zw.ac.uz.emhare.academicsetup.integration.http.AdmissionsIntakeReadinessHttpService;
import zw.ac.uz.emhare.common.admissions.IntakeOpeningRequest;

/**
 * @author Tinashe K
 */
class AdmissionsIntakeReadinessHttpServiceTest {
  @Test
  void sendsTheStaffAuthorizationWhenTheTransportRunsOnAnotherThread() throws Exception {
    var builder = RestClient.builder().baseUrl("http://admissions.test");
    var server = MockRestServiceServer.bindTo(builder).build();
    server
        .expect(requestTo("http://admissions.test/api/admissions/intakes/opening-readiness"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer staff-test-token"))
        .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));
    var client =
        HttpServiceProxyFactory.builderFor(RestClientAdapter.create(builder.build()))
            .build()
            .createClient(AdmissionsIntakeReadinessHttpService.class);
    var target =
        new IntakeOpeningRequest.ProgrammeTarget(
            UUID.randomUUID(), "PG01", UUID.randomUUID(), "PG");
    var request = new IntakeOpeningRequest(Instant.parse("2027-01-03T00:00:00Z"), List.of(target));
    try (var transport = Executors.newSingleThreadExecutor()) {
      assertEquals(
          List.of(),
          transport.submit(() -> client.check("Bearer staff-test-token", request)).get());
    }
    server.verify();
  }
}
