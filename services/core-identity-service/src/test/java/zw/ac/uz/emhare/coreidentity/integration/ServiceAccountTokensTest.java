package zw.ac.uz.emhare.coreidentity.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/**
 * @author Tinashe K
 */
class ServiceAccountTokensTest {
  private final AtomicLong clock = new AtomicLong();
  private final ServiceAccountTokens tokens = new ServiceAccountTokens(clock::get);
  private final AtomicInteger grants = new AtomicInteger();
  private final Supplier<ServiceAccountTokens.Grant> issue =
      () -> new ServiceAccountTokens.Grant("token-" + grants.incrementAndGet(), 300L);

  @Test
  void sharesConcurrentGrantsAndRefreshesEarlyWithoutEvictingNewerTokens() {
    assertEquals(
        1, IntStream.range(0, 64).parallel().mapToObj(i -> tokens.get(issue)).distinct().count());
    clock.set(TimeUnit.SECONDS.toNanos(269));
    assertEquals("token-1", tokens.get(issue));
    clock.set(TimeUnit.SECONDS.toNanos(270));
    assertEquals("token-2", tokens.get(issue));
    tokens.reject("token-1");
    assertEquals("token-2", tokens.get(issue));
    tokens.reject("token-2");
    assertEquals("token-3", tokens.get(issue));
  }

  @Test
  void ignoresUnrelatedAuthenticationFailures() throws Exception {
    tokens.get(issue);
    var request = new org.springframework.mock.http.client.MockClientHttpRequest();
    var response =
        new org.springframework.mock.http.client.MockClientHttpResponse(new byte[0], 401);
    for (int i = 0; i < 2; i++) {
      tokens.intercept(request, new byte[0], (ignored, body) -> response);
      request.getHeaders().set("Authorization", "Basic unrelated");
    }
    assertEquals("token-1", tokens.get(issue));
  }

  @Test
  void doesNotCacheShortOrUnknownLifetimesOrFailures() {
    tokens.reject("unknown");
    assertThrows(
        IllegalStateException.class,
        () ->
            tokens.get(
                () -> {
                  throw new IllegalStateException();
                }));
    tokens.get(() -> new ServiceAccountTokens.Grant("short", 30L));
    assertEquals("unknown", tokens.get(() -> new ServiceAccountTokens.Grant("unknown", null)));
    assertEquals("token-1", tokens.get(issue));
    assertFalse(issue.get().toString().contains("token-"));
  }
}
