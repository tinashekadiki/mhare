package zw.ac.uz.emhare.gateway;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.SocketTimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Reports an unreachable upstream as 503 (or 504 for a timeout) instead of letting the routing
 * exception surface as a generic 500, so clients and monitors can tell it apart from a defect.
 *
 * @author Tinashe K
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
class GatewayUpstreamFailureFilter extends OncePerRequestFilter {
    private static final Logger LOGGER = LoggerFactory.getLogger(GatewayUpstreamFailureFilter.class);

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        try {
            chain.doFilter(request, response);
        } catch (ServletException | RuntimeException exception) {
            HttpStatus status = upstreamStatus(exception);
            if (status == null || response.isCommitted()) throw exception;
            LOGGER.warn("Upstream unavailable for {} {}: {}", request.getMethod(), request.getRequestURI(),
                    rootMessage(exception));
            response.resetBuffer();
            response.setStatus(status.value());
            response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
            String detail = status == HttpStatus.GATEWAY_TIMEOUT
                    ? "The service did not respond in time. Try again shortly."
                    : "The service is temporarily unavailable. Try again shortly.";
            response.getWriter().write("{\"type\":\"about:blank\",\"title\":\"" + status.getReasonPhrase()
                    + "\",\"status\":" + status.value() + ",\"detail\":\"" + detail + "\",\"instance\":\""
                    + request.getRequestURI().replace("\"", "") + "\"}");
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
                        ? HttpStatus.GATEWAY_TIMEOUT : HttpStatus.SERVICE_UNAVAILABLE;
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

    private static String rootMessage(Throwable exception) {
        Throwable root = exception;
        while (root.getCause() != null && root.getCause() != root) root = root.getCause();
        return root.getClass().getSimpleName() + ": " + root.getMessage();
    }
}
