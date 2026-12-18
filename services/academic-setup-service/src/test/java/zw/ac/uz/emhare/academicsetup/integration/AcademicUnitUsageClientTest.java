package zw.ac.uz.emhare.academicsetup.integration;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.support.RestClientAdapter;
import org.springframework.web.service.invoker.HttpServiceProxyFactory;
import zw.ac.uz.emhare.common.web.ServiceDependencyUnavailableException;

/**
 * @author Tinashe K
 */
class AcademicUnitUsageClientTest {
  @Test
  void checksAllOwnersAndBlocksRemovalOnAPositiveMissingOrFailedResponse() {
    var builder = RestClient.builder().baseUrl("http://owner.test");
    var server = MockRestServiceServer.bindTo(builder).build();
    var factory =
        HttpServiceProxyFactory.builderFor(RestClientAdapter.create(builder.build())).build();
    var client =
        new AcademicUnitUsageClient(
            factory.createClient(AcademicUnitUsageClient.CoreIdentity.class),
            factory.createClient(AcademicUnitUsageClient.Admissions.class),
            factory.createClient(AcademicUnitUsageClient.Finance.class),
            factory.createClient(AcademicUnitUsageClient.StudentRecords.class));
    UUID id = UUID.randomUUID();
    String token = "Bearer staff";
    for (String owner : java.util.List.of("core", "admissions", "finance", "student-records")) {
      server
          .expect(requestTo("http://owner.test/api/" + owner + "/academic-unit-usage/" + id))
          .andExpect(method(HttpMethod.GET))
          .andExpect(header("Authorization", token))
          .andRespond(withSuccess("false", MediaType.APPLICATION_JSON));
    }
    server.expect(anything()).andRespond(withSuccess("true", MediaType.APPLICATION_JSON));
    server.expect(anything()).andRespond(withNoContent());
    server.expect(anything()).andRespond(withServerError());
    client.requireUnreferenced(id, token);
    assertThatThrownBy(() -> client.requireUnreferenced(id, token))
        .hasMessageContaining("Core Identity");
    for (int response = 0; response < 2; response++) {
      assertThatThrownBy(() -> client.requireUnreferenced(id, token))
          .isInstanceOf(ServiceDependencyUnavailableException.class);
    }
    server.verify();
  }
}
