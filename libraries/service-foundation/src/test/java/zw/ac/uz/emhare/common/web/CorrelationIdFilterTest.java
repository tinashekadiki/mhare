package zw.ac.uz.emhare.common.web;

import static org.assertj.core.api.Assertions.*;

import java.io.IOException;
import java.util.Collections;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.MDC;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mock.web.*;
import org.springframework.web.servlet.HandlerMapping;

/**
 * @author Tinashe K
 */
@ExtendWith(OutputCaptureExtension.class)
class CorrelationIdFilterTest {
  final CorrelationIdFilter filter = new CorrelationIdFilter();
  final MockHttpServletResponse response = new MockHttpServletResponse();
  final MockHttpServletRequest request =
      new MockHttpServletRequest("GET", "/api/applicant/private-value");
  final String header = "X-Correlation-ID";

  @Test
  void recordsOnlyTemplateAndSafeFailureLocation(CapturedOutput output) throws Exception {
    request.setQueryString("token=private-value");
    request.addHeader(header, "case-23");
    request.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, "/api/applicant/{id}");
    MDC.put("correlationId", "outer");
    try {
      filter.doFilter(
          request,
          response,
          (req, res) -> {
            assertThat(MDC.get("correlationId")).isEqualTo("case-23");
            new EmhareApiExceptionHandler()
                .handleUnexpectedFailure(
                    new RuntimeException(
                        "private-value", new IllegalArgumentException("private-value")),
                    request);
            response.setStatus(500);
          });
      assertThat(MDC.get("correlationId")).isEqualTo("outer");
      assertThat(output.getAll())
          .contains(
              "ERROR",
              "/api/applicant/{id}",
              "IllegalArgumentException",
              "CorrelationIdFilterTest",
              "500")
          .doesNotContain("private-value");
    } finally {
      MDC.clear();
    }
  }

  @Test
  void replacesUnsafeInputForAllUpstreamHeaderReaders(CapturedOutput output) throws Exception {
    request.addHeader(header, "unsafe value");
    filter.doFilter(
        request,
        response,
        (req, res) -> {
          var http = (jakarta.servlet.http.HttpServletRequest) req;
          String id = response.getHeader(header);
          assertThat(id).hasSize(36);
          assertThat(http.getHeader("x-correlation-id")).isEqualTo(id);
          assertThat(Collections.list(http.getHeaders(header))).containsExactly(id);
          assertThat(Collections.list(http.getHeaderNames())).containsOnlyOnce(header);
          response.setStatus(403);
        });
    assertThat(MDC.get("correlationId")).isNull();
    assertThat(output.getAll())
        .contains("WARN", "403")
        .doesNotContain("private-value", "unsafe value");
  }

  @Test
  void retainsOtherHeadersAndGeneratesMissingId(CapturedOutput output) throws Exception {
    request.addHeader("Accept", "application/json");
    filter.doFilter(
        request,
        response,
        (req, res) -> {
          var http = (jakarta.servlet.http.HttpServletRequest) req;
          assertThat(Collections.list(http.getHeaderNames())).contains("Accept", header);
          assertThat(http.getHeader("Accept")).isEqualTo("application/json");
          assertThat(Collections.list(http.getHeaders("Accept")))
              .containsExactly("application/json");
        });
    assertThat(output.getAll()).contains("200", "INFO");
  }

  @Test
  void reportsEscapingFailureAndRethrows(CapturedOutput output) {
    assertThatThrownBy(
            () ->
                filter.doFilter(
                    request,
                    response,
                    (req, res) -> {
                      throw new IOException("private-value");
                    }))
        .isInstanceOf(IOException.class);
    assertThat(output.getAll()).contains("500", "IOException").doesNotContain("private-value");
  }

  @Test
  void skipsSuccessfulProbesButKeepsFailures(CapturedOutput output) throws Exception {
    request.setRequestURI("/actuator/health/readiness");
    filter.doFilter(request, response, (req, res) -> {});
    assertThat(output.getAll()).doesNotContain("HTTP");
    filter.doFilter(request, response, (req, res) -> response.setStatus(503));
    assertThat(output.getAll()).contains("503");
  }

  @Test
  void carriesTheOriginalReferenceThroughAsyncRedispatchAndOnlyLogsCompletion(CapturedOutput output)
      throws Exception {
    request.setAsyncSupported(true);
    filter.doFilter(request, response, (req, res) -> request.startAsync());
    String original = response.getHeader(header);
    assertThat(output.getAll()).doesNotContain("HTTP GET");
    request.setAsyncStarted(false);
    request.setDispatcherType(jakarta.servlet.DispatcherType.ASYNC);
    request.setAttribute(CorrelationIdFilter.UPSTREAM, "admissions-service");
    filter.doFilter(request, response, (req, res) -> response.setStatus(202));
    assertThat(response.getHeader(header)).isEqualTo(original);
    assertThat(output.getAll()).contains("admissions-service", "202");
  }

  @Test
  void registryHeartbeatsAreQuiet(CapturedOutput output) throws Exception {
    request.setRequestURI("/eureka/apps");
    filter.doFilter(request, response, (req, res) -> {});
    assertThat(output.getAll()).doesNotContain("HTTP GET");
  }

  @Test
  void recordsNetworkAndDependencyFailuresWithoutReadingBodies(CapturedOutput output)
      throws Exception {
    var interceptor = EmhareHttpServiceClientConfiguration.observe("finance");
    var outbound = new org.springframework.mock.http.client.MockClientHttpRequest();
    assertThatThrownBy(
            () ->
                interceptor.intercept(
                    outbound,
                    new byte[0],
                    (req, bytes) -> {
                      throw new IOException("sensitive");
                    }))
        .isInstanceOf(IOException.class);
    MDC.put("correlationId", " ");
    try {
      interceptor.intercept(
          outbound,
          new byte[0],
          (req, bytes) ->
              new org.springframework.mock.http.client.MockClientHttpResponse(new byte[0], 503));
    } finally {
      MDC.clear();
    }
    assertThat(outbound.getHeaders().containsHeader(header)).isFalse();
    assertThat(output.getAll()).contains("finance", "503", "WARN").doesNotContain("sensitive");
  }
}
