package zw.ac.uz.emhare.common.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.slf4j.event.Level;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerMapping;

/**
 * One support record for the final dispatch, including security and routing failures. @author
 * Tinashe K
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CorrelationIdFilter extends OncePerRequestFilter {
  private static final Logger LOG = LoggerFactory.getLogger(CorrelationIdFilter.class);
  public static final String CORRELATION_ID_HEADER = "X-Correlation-ID";
  public static final String UPSTREAM = CorrelationIdFilter.class.getName() + ".upstream";
  private static final String FAILURE = CorrelationIdFilter.class.getName() + ".failure";
  private static final String START = CorrelationIdFilter.class.getName() + ".start";
  private static final Pattern SAFE_CORRELATION_ID = Pattern.compile("[A-Za-z0-9._-]{1,100}");

  public static void recordFailure(HttpServletRequest request, Throwable exception) {
    request.setAttribute(FAILURE, exception);
  }

  @Override
  protected boolean shouldNotFilterAsyncDispatch() {
    return false;
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    if (!isAsyncDispatch(request)) {
      request.setAttribute(START, System.nanoTime());
      String incoming = request.getHeader(CORRELATION_ID_HEADER);
      request.setAttribute(
          CORRELATION_ID_HEADER,
          incoming != null && SAFE_CORRELATION_ID.matcher(incoming).matches()
              ? incoming
              : UUID.randomUUID().toString());
    }
    String id = (String) request.getAttribute(CORRELATION_ID_HEADER);
    response.setHeader(CORRELATION_ID_HEADER, id);
    String previous = MDC.get("correlationId");
    MDC.put("correlationId", id);
    int status = 500;
    try {
      chain.doFilter(new CorrelatedRequest(request, id), response);
      status = response.getStatus();
    } catch (ServletException | IOException | RuntimeException failure) {
      recordFailure(request, failure);
      throw failure;
    } finally {
      try {
        if (!request.isAsyncStarted()) logOutcome(request, status);
      } finally {
        if (previous == null) MDC.remove("correlationId");
        else MDC.put("correlationId", previous);
      }
    }
  }

  private static void logOutcome(HttpServletRequest request, int status) {
    String path = request.getRequestURI();
    if (status < 400 && (path.startsWith("/actuator/") || path.startsWith("/eureka/"))) return;
    long elapsed =
        TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - (long) request.getAttribute(START));
    Object mapping = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
    Object target = request.getAttribute(UPSTREAM);
    String route =
        target != null ? target.toString() : mapping == null ? "unmatched" : mapping.toString();
    Level level = status >= 500 ? Level.ERROR : status >= 400 ? Level.WARN : Level.INFO;
    var event =
        LOG.atLevel(level)
            .addKeyValue("event", "http.request")
            .addKeyValue("method", request.getMethod())
            .addKeyValue("route", route)
            .addKeyValue("status", status)
            .addKeyValue("durationMs", elapsed);
    if (request.getAttribute(FAILURE) instanceof Throwable failure) {
      event.addKeyValue("errorType", failure.getClass().getSimpleName());
      Throwable cause = org.springframework.core.NestedExceptionUtils.getMostSpecificCause(failure);
      event.addKeyValue("causeType", cause.getClass().getSimpleName());
      for (var frame : cause.getStackTrace()) {
        if (frame.getClassName().startsWith("zw.ac.uz.emhare.")) {
          event.addKeyValue("origin", frame.toString());
          break;
        }
      }
    }
    event.log("HTTP {} {} returned {} in {} ms", request.getMethod(), route, status, elapsed);
  }

  /** Gateway MVC enumerates headers when constructing the downstream request. */
  private static final class CorrelatedRequest extends HttpServletRequestWrapper {
    private final String id;

    CorrelatedRequest(HttpServletRequest request, String id) {
      super(request);
      this.id = id;
    }

    @Override
    public String getHeader(String name) {
      return CORRELATION_ID_HEADER.equalsIgnoreCase(name) ? id : super.getHeader(name);
    }

    @Override
    public Enumeration<String> getHeaders(String name) {
      return CORRELATION_ID_HEADER.equalsIgnoreCase(name)
          ? Collections.enumeration(List.of(id))
          : super.getHeaders(name);
    }

    @Override
    public Enumeration<String> getHeaderNames() {
      var names = Collections.list(super.getHeaderNames());
      names.removeIf(CORRELATION_ID_HEADER::equalsIgnoreCase);
      names.add(CORRELATION_ID_HEADER);
      return Collections.enumeration(names);
    }
  }
}
