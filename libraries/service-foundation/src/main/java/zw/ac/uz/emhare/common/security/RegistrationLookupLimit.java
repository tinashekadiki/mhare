package zw.ac.uz.emhare.common.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import org.apache.commons.pool2.impl.GenericObjectPoolConfig;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.util.StringUtils;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import redis.clients.jedis.Connection;
import redis.clients.jedis.DefaultJedisClientConfig;
import redis.clients.jedis.RedisClient;
import redis.clients.jedis.exceptions.JedisException;

/**
 * One sliding window per authenticated subject across services, workers and token refreshes.
 *
 * @author Tinashe K
 */
@Configuration(proxyBeanMethods = false)
public class RegistrationLookupLimit
    implements WebMvcConfigurer, HandlerInterceptor, AutoCloseable {
  // Valkey's clock and one atomic operation prevent host clock skew and concurrent
  // oversubscription.
  private static final String ACQUIRE =
      """
      local clock = redis.call('TIME')
      local now = clock[1] * 1000 + math.floor(clock[2] / 1000)
      local window = tonumber(ARGV[1]) * 1000
      redis.call('ZREMRANGEBYSCORE', KEYS[1], '-inf', now - window)
      local page = tonumber(ARGV[4])
      if page and page > 0 and redis.call('GET', KEYS[2]) == tostring(page - 1) then
        redis.call('SET', KEYS[2], ARGV[4], 'EX', ARGV[1])
        return 0
      end
      if redis.call('ZCARD', KEYS[1]) >= tonumber(ARGV[2]) then
        local first = redis.call('ZRANGE', KEYS[1], 0, 0, 'WITHSCORES')
        return math.ceil((tonumber(first[2]) + window - now) / 1000)
      end
      redis.call('ZADD', KEYS[1], now, ARGV[3])
      redis.call('EXPIRE', KEYS[1], ARGV[1])
      if page then redis.call('SET', KEYS[2], ARGV[4], 'EX', ARGV[1]) end
      return 0
      """;
  private final RedisClient valkey;
  private final int searches;
  private final int verifications;

  public RegistrationLookupLimit(
      @Value("${spring.data.redis.host:localhost}") String host,
      @Value("${spring.data.redis.port:6379}") int port,
      @Value("${spring.data.redis.password:}") String password,
      @Value("${emhare.registration-limit.searches-per-minute:20}") int searches,
      @Value("${emhare.registration-limit.verifications-per-five-minutes:5}") int verifications) {
    if (searches < 1 || verifications < 1)
      throw new IllegalArgumentException("Lookup limits must be positive.");
    this.searches = searches;
    this.verifications = verifications;
    var config = DefaultJedisClientConfig.builder().timeoutMillis(750);
    if (!password.isEmpty()) config.password(password);
    var pool = new GenericObjectPoolConfig<Connection>();
    pool.setMaxWait(Duration.ofMillis(500));
    valkey =
        RedisClient.builder()
            .hostAndPort(host, port)
            .clientConfig(config.build())
            .poolConfig(pool)
            .build();
  }

  @Override
  public void close() {
    valkey.close();
  }

  @Override
  public void addInterceptors(InterceptorRegistry registry) {
    registry.addInterceptor(this);
  }

  @Override
  public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
      throws IOException, NoSuchAlgorithmException {
    if (!(handler instanceof HandlerMethod method)) return true;
    var lookup = method.getMethodAnnotation(RegistrationNumberLookup.class);
    if (lookup == null) return true;
    if (lookup.resources().length > 0) {
      var variables =
          (Map<?, ?>) request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
      if (!List.of(lookup.resources()).contains(variables.get("resource"))) return true;
    }
    if (!(request.getUserPrincipal() instanceof JwtAuthenticationToken principal)
        || !StringUtils.hasText(principal.getToken().getSubject())) {
      return reject(response, 401, "Authentication required.");
    }
    boolean verification = lookup.verification();
    String key =
        "emhare:registration:"
            + (verification ? "verify:" : "search:")
            + principal.getToken().getSubject();
    String page = request.getParameter("page");
    boolean paged = "GET".equals(request.getMethod()) && page != null && page.matches("[0-9]{1,9}");
    String cursor = paged ? key + ":page:" + queryFingerprint(request) : key;
    try {
      long wait =
          (Long)
              valkey.eval(
                  ACQUIRE,
                  List.of(key, cursor),
                  List.of(
                      verification ? "300" : "60",
                      Integer.toString(verification ? verifications : searches),
                      UUID.randomUUID().toString(),
                      paged ? page : ""));
      if (wait == 0) return true;
      response.setHeader("Retry-After", Long.toString(wait));
      return reject(response, 429, "Too many requests. Try again later.");
    } catch (JedisException unavailable) {
      return reject(response, 503, "Lookup temporarily unavailable. Try again later.");
    }
  }

  // One register query can span many pages during report generation. Bind the next page to the
  // exact path and every filter, retaining only a digest in Valkey.
  private String queryFingerprint(HttpServletRequest request) throws NoSuchAlgorithmException {
    var query = new StringBuilder(request.getRequestURI()).append('?');
    var parameters = new TreeMap<>(request.getParameterMap());
    parameters.remove("page");
    parameters.forEach(
        (name, values) -> {
          for (String value : values) {
            query
                .append(URLEncoder.encode(name, StandardCharsets.UTF_8))
                .append('=')
                .append(URLEncoder.encode(value, StandardCharsets.UTF_8))
                .append('&');
          }
        });
    return HexFormat.of()
        .formatHex(
            MessageDigest.getInstance("SHA-256")
                .digest(query.toString().getBytes(StandardCharsets.UTF_8)));
  }

  private boolean reject(HttpServletResponse response, int status, String detail)
      throws IOException {
    response.setStatus(status);
    response.setHeader("Cache-Control", "no-store");
    response.setContentType("application/problem+json");
    response.getWriter().write("{\"status\":" + status + ",\"detail\":\"" + detail + "\"}");
    return false;
  }
}
