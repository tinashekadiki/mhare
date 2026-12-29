package zw.ac.uz.emhare.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.servlet.ServletException;
import java.net.SocketTimeoutException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;

/**
 * @author Tinashe K
 */
class GatewayUpstreamFailureFilterTest {
  private final GatewayUpstreamFailureFilter filter = new GatewayUpstreamFailureFilter();

  @Test
  void missingServiceInstanceIsReportedAsServiceUnavailable() throws Exception {
    MockHttpServletResponse response =
        run(
            new ServletException(
                "Request processing failed",
                HttpServerErrorException.create(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Unable to find instance for notifications-service",
                    null,
                    null,
                    null)));

    assertThat(response.getStatus()).isEqualTo(503);
    assertThat(response.getContentType()).isEqualTo("application/problem+json");
    assertThat(response.getContentAsString()).contains("\"status\":503", "/api/notifications");
  }

  @Test
  void upstreamTimeoutIsReportedAsGatewayTimeout() throws Exception {
    MockHttpServletResponse response =
        run(new ResourceAccessException("I/O error", new SocketTimeoutException("Read timed out")));

    assertThat(response.getStatus()).isEqualTo(504);
  }

  @Test
  void unrelatedFailuresStillPropagate() {
    assertThatThrownBy(() -> run(new IllegalStateException("defect")))
        .isInstanceOf(IllegalStateException.class);
  }

  private MockHttpServletResponse run(Exception failure) throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/notifications");
    MockHttpServletResponse response = new MockHttpServletResponse();
    filter.doFilter(
        request,
        response,
        (req, res) -> {
          if (failure instanceof ServletException servletException) throw servletException;
          throw (RuntimeException) failure;
        });
    return response;
  }

  @Test
  void downstreamDoesNotDuplicateOrReplaceTheGatewayReference() throws Exception {
    var request = new MockHttpServletRequest("GET", "/api/communications/public/home");
    var response = new MockHttpServletResponse();
    response.setHeader("X-Correlation-ID", "original");
    filter.doFilter(
        request,
        response,
        (req, res) -> {
          var http = (jakarta.servlet.http.HttpServletResponse) res;
          http.addHeader("x-correlation-id", "other");
          http.setHeader("X-Correlation-ID", "other");
          http.setHeader("Content-Language", "en");
          http.addHeader("Vary", "Origin");
        });
    assertThat(response.getHeaders("X-Correlation-ID")).containsExactly("original");
    assertThat(response.getHeader("Content-Language")).isEqualTo("en");
    assertThat(response.getHeader("Vary")).isEqualTo("Origin");
  }
}
