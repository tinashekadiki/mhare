package zw.ac.uz.emhare.common.security;

import static org.assertj.core.api.Assertions.*;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.*;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.*;
import redis.clients.jedis.RedisClient;

/**
 * @author Tinashe K
 */
@Testcontainers
class RegistrationLookupLimitTest {
  @Container
  static final GenericContainer<?> valkey =
      new GenericContainer<>("valkey/valkey:9-alpine")
          .withCommand("valkey-server", "--requirepass", "test-only")
          .withExposedPorts(6379);

  @RegistrationNumberLookup
  void search() {}

  @RegistrationNumberLookup(verification = true)
  void verifyNumber() {}

  @RegistrationNumberLookup(resources = {"invoices"})
  void register() {}

  void ordinary() {}

  HandlerMethod handler(String name) throws Exception {
    return new HandlerMethod(this, getClass().getDeclaredMethod(name));
  }

  MockHttpServletRequest request(String subject) {
    var request = new MockHttpServletRequest("GET", "/api/test");
    var jwt =
        Jwt.withTokenValue(UUID.randomUUID().toString())
            .header("alg", "test")
            .subject(subject)
            .build();
    request.setUserPrincipal(new JwtAuthenticationToken(jwt, List.of()));
    return request;
  }

  RegistrationLookupLimit limiter() {
    return new RegistrationLookupLimit(
        valkey.getHost(), valkey.getMappedPort(6379), "test-only", 20, 5);
  }

  @Test
  void sharesOneBudgetAcrossWorkersQueriesTokensAndEndpointsWithoutLeakingNumbers()
      throws Exception {
    try (var one = limiter();
        var two = limiter()) {
      one.addInterceptors(new InterceptorRegistry());
      String user = UUID.randomUUID().toString();
      for (int i = 0; i < 20; i++) {
        var request = request(user);
        request.setParameter("search", "R27" + i + "C");
        request.setAttribute(
            HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE, Map.of("resource", "invoices"));
        assertThat(
                (i % 2 == 0 ? one : two)
                    .preHandle(
                        request,
                        new MockHttpServletResponse(),
                        handler(i % 2 == 0 ? "search" : "register")))
            .isTrue();
      }
      var blocked = new MockHttpServletResponse();
      assertThat(one.preHandle(request(user), blocked, handler("search"))).isFalse();
      assertThat(blocked.getStatus()).isEqualTo(429);
      assertThat(Integer.parseInt(blocked.getHeader("Retry-After"))).isBetween(1, 60);
      assertThat(blocked.getContentAsString())
          .contains("Too many requests")
          .doesNotContain(user, "R27");
      assertThat(blocked.getHeader("Cache-Control")).isEqualTo("no-store");
      assertThat(two.preHandle(request("other"), new MockHttpServletResponse(), handler("search")))
          .isTrue();
      assertThat(
              two.preHandle(request(user), new MockHttpServletResponse(), handler("verifyNumber")))
          .isTrue();
    }
  }

  @Test
  void boundsConcurrentAttemptsAndReleasesExpiredSlots() throws Exception {
    try (var limiter = limiter();
        var pool = Executors.newFixedThreadPool(8)) {
      var principal = UUID.randomUUID().toString();
      var allowed = new AtomicInteger();
      var tasks =
          Collections.nCopies(
              25,
              (Callable<Boolean>)
                  () -> {
                    var response = new MockHttpServletResponse();
                    var request = request(principal);
                    request.setMethod("POST");
                    if (limiter.preHandle(request, response, handler("verifyNumber")))
                      allowed.incrementAndGet();
                    else assertThat(response.getStatus()).isEqualTo(429);
                    return true;
                  });
      for (var result : pool.invokeAll(tasks)) result.get();
      assertThat(allowed.get()).isEqualTo(5);
      try (var client =
          RedisClient.create(
              valkey.getHost(), valkey.getMappedPort(6379), "default", "test-only")) {
        var key = "emhare:registration:verify:" + principal;
        assertThat(client.ttl(key)).isBetween(1L, 300L);
        client.zadd(key, 1, client.zrange(key, 0, 0).getFirst());
        assertThat(
                limiter.preHandle(
                    request(principal), new MockHttpServletResponse(), handler("verifyNumber")))
            .isTrue();
      }
    }
  }

  @Test
  void pagedReportsCanContinueButChangingFiltersOrReplayingPagesCostsAnotherSearch()
      throws Exception {
    try (var limiter =
        new RegistrationLookupLimit(
            valkey.getHost(), valkey.getMappedPort(6379), "test-only", 1, 1)) {
      var request = request(UUID.randomUUID().toString());
      request.setParameter("filter.studentNumber", "R27");
      request.setParameter("size", "100");
      for (int page = 0; page < 30; page++) {
        request.setParameter("page", Integer.toString(page));
        assertThat(limiter.preHandle(request, new MockHttpServletResponse(), handler("search")))
            .isTrue();
      }
      assertThat(limiter.preHandle(request, new MockHttpServletResponse(), handler("search")))
          .isFalse();
      request.setParameter("page", "30");
      request.setParameter("filter.studentNumber", "R270");
      assertThat(limiter.preHandle(request, new MockHttpServletResponse(), handler("search")))
          .isFalse();
      request.setParameter("filter.studentNumber", "R27");
      request.setRequestURI("/api/other");
      assertThat(limiter.preHandle(request, new MockHttpServletResponse(), handler("search")))
          .isFalse();
    }
  }

  @Test
  void limitsMustBePositive() {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> new RegistrationLookupLimit("localhost", 1, "", 0, 1));
    assertThatIllegalArgumentException()
        .isThrownBy(() -> new RegistrationLookupLimit("localhost", 1, "", 1, 0));
  }

  @Test
  void storeFailureCannotOpenProtectedRoutesOrBreakOtherTraffic() throws Exception {
    try (var limiter = new RegistrationLookupLimit("127.0.0.1", 1, "", 20, 5)) {
      var request = request("staff");
      var response = new MockHttpServletResponse();
      assertThat(limiter.preHandle(request, response, handler("search"))).isFalse();
      assertThat(response.getStatus()).isEqualTo(503);
      assertThat(response.getContentAsString()).doesNotContain("127.0.0.1", "staff");
      assertThat(limiter.preHandle(request, response, handler("ordinary"))).isTrue();
      assertThat(limiter.preHandle(request, response, new Object())).isTrue();
      request.setAttribute(
          HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE, Map.of("resource", "exchangeRates"));
      assertThat(limiter.preHandle(request, response, handler("register"))).isTrue();
      var missing = new MockHttpServletResponse();
      assertThat(limiter.preHandle(new MockHttpServletRequest(), missing, handler("search")))
          .isFalse();
      assertThat(missing.getStatus()).isEqualTo(401);
    }
  }
}
