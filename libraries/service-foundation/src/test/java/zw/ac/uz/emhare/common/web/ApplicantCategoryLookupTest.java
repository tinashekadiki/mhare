package zw.ac.uz.emhare.common.web;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.support.RestClientAdapter;
import org.springframework.web.service.invoker.HttpServiceProxyFactory;

/**
 * @author Tinashe K
 */
class ApplicantCategoryLookupTest {
  @Test
  void readsAllPagesOfTheCoreContractInDisplayOrder() {
    var builder = RestClient.builder().baseUrl("http://core");
    var server = MockRestServiceServer.bindTo(builder).build();
    String url = "http://core/api/core/lookups/applicantProfile/APPLICANT_CATEGORIES?page=";
    server
        .expect(requestTo(url + "0&size=100"))
        .andRespond(
            withSuccess(
                """
        {"items":[{"id":"MATURE_ENTRY","name":"Mature Entry"}],"totalElements":2}
        """,
                MediaType.APPLICATION_JSON));
    server
        .expect(requestTo(url + "1&size=100"))
        .andRespond(
            withSuccess(
                """
        {"items":[{"id":"CUSTOM","name":"Custom label"}],"totalElements":2}
        """,
                MediaType.APPLICATION_JSON));
    var client =
        HttpServiceProxyFactory.builderFor(RestClientAdapter.create(builder.build()))
            .build()
            .createClient(ApplicantCategoryLookup.class);
    var options = client.active();
    assertEquals(
        List.of("Mature Entry", "Custom label"),
        options.stream().map(ApplicantCategoryLookup.Category::name).toList());
    assertEquals("CUSTOM", ApplicantCategoryLookup.requireActive(options, " custom "));
    server.verify();
  }

  @Test
  void rejectsInactiveAndMissingChoicesAndNeverFallsBackOnAnIncompleteResponse() {
    ApplicantCategoryLookup empty = (page, size) -> new ApplicantCategoryLookup.Page(List.of(), 0);
    assertThrows(IllegalArgumentException.class, () -> empty.requireActive(null));
    assertThrows(IllegalArgumentException.class, () -> empty.requireActive(" "));
    assertThrows(IllegalArgumentException.class, () -> empty.requireActive("LOCAL"));
    ApplicantCategoryLookup missing =
        (page, size) -> new ApplicantCategoryLookup.Page(List.of(), 1);
    assertThrows(ServiceDependencyUnavailableException.class, missing::active);
    ApplicantCategoryLookup unavailable =
        (page, size) -> {
          throw new IllegalStateException("Unavailable");
        };
    assertThrows(ServiceDependencyUnavailableException.class, unavailable::active);
  }
}
