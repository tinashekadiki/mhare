package zw.ac.uz.emhare.gateway;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletResponseWrapper;
import java.io.IOException;
import java.net.SocketTimeoutException;
import org.springframework.cloud.gateway.server.mvc.common.MvcUtils;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.filter.OncePerRequestFilter;
import zw.ac.uz.emhare.common.web.CorrelationIdFilter;

/**
 * Reports an unreachable upstream as 503 (or 504 for a timeout) instead of letting the routing
 * exception surface as a generic 500, so clients and monitors can tell it apart from a defect.
 *
 * @author Tinashe K
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
class GatewayUpstreamFailureFilter extends OncePerRequestFilter {
  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    try {
      chain.doFilter(
          request,
          new HttpServletResponseWrapper(response) {
            @Override
            public void addHeader(String name, String value) {
              if (!CorrelationIdFilter.CORRELATION_ID_HEADER.equalsIgnoreCase(name))
                super.addHeader(name, value);
            }

            @Override
            public void setHeader(String name, String value) {
              if (!CorrelationIdFilter.CORRELATION_ID_HEADER.equalsIgnoreCase(name))
                super.setHeader(name, value);
            }
          });
    } catch (ServletException | RuntimeException exception) {
      HttpStatus status = upstreamStatus(exception);
      if (status == null || response.isCommitted()) throw exception;
      CorrelationIdFilter.recordFailure(request, exception);
      response.resetBuffer();
      response.setStatus(status.value());
      response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
      String detail =
          status == HttpStatus.GATEWAY_TIMEOUT
              ? "The service did not respond in time. Try again shortly."
              : "The service is temporarily unavailable. Try again shortly.";
      response
          .getWriter()
          .write(
              "{\"type\":\"about:blank\",\"title\":\""
                  + status.getReasonPhrase()
                  + "\",\"status\":"
                  + status.value()
                  + ",\"detail\":\""
                  + detail
                  + "\",\"instance\":\""
                  + request.getRequestURI().replace("\"", "")
                  + "\"}");
    } finally {
      request.setAttribute(
          CorrelationIdFilter.UPSTREAM, request.getAttribute(MvcUtils.GATEWAY_ROUTE_ID_ATTR));
    }
  }

  static HttpStatus upstreamStatus(Throwable exception) {
    for (Throwable current = exception; current != null; current = current.getCause()) {
      if (current instanceof HttpStatusCodeException statusException
          && statusException.getStatusCode().value() == HttpStatus.SERVICE_UNAVAILABLE.value()) {
        return HttpStatus.SERVICE_UNAVAILABLE;
      }
      if (current instanceof ResourceAccessException) {
        return hasCause(current, SocketTimeoutException.class)
            ? HttpStatus.GATEWAY_TIMEOUT
            : HttpStatus.SERVICE_UNAVAILABLE;
      }
      if (current.getCause() == current) break;
    }
    return null;
  }

  private static boolean hasCause(Throwable exception, Class<? extends Throwable> type) {
    for (Throwable current = exception; current != null; current = current.getCause()) {
      if (type.isInstance(current)) return true;
      if (current.getCause() == current) break;
    }
    return false;
  }
}
