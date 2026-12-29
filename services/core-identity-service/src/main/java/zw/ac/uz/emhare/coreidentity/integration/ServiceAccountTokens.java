package zw.ac.uz.emhare.coreidentity.integration;

import java.io.IOException;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpResponse;

/** One in-memory client-credentials grant per configured Keycloak client. @author Tinashe K */
final class ServiceAccountTokens {
  private final LongSupplier nanoTime;
  private String token;
  private long refreshAt;

  ServiceAccountTokens(LongSupplier nanoTime) {
    this.nanoTime = nanoTime;
  }

  synchronized String get(Supplier<Grant> request) {
    long start = nanoTime.getAsLong();
    if (token != null && start - refreshAt < 0) {
      return token;
    }
    token = null;
    Grant grant = request.get();
    Long seconds = grant.expiresIn();
    if (seconds != null && seconds > 30) {
      refreshAt = start + TimeUnit.SECONDS.toNanos(Math.min(seconds, 3600) - 30);
      token = grant.accessToken();
    }
    return grant.accessToken();
  }

  ClientHttpResponse intercept(
      HttpRequest request, byte[] body, ClientHttpRequestExecution execution) throws IOException {
    ClientHttpResponse response = execution.execute(request, body);
    if (response.getStatusCode().value() == 401) {
      String authorization = request.getHeaders().getFirst("Authorization");
      if (authorization != null && authorization.startsWith("Bearer ")) {
        reject(authorization.substring(7));
      }
    }
    return response;
  }

  synchronized void reject(String rejected) {
    if (token != null && token.equals(rejected)) {
      token = null;
    }
  }

  record Grant(
      @com.fasterxml.jackson.annotation.JsonProperty("access_token") String accessToken,
      @com.fasterxml.jackson.annotation.JsonProperty("expires_in") Long expiresIn) {
    @Override
    public String toString() {
      return "Grant[redacted]";
    }
  }
}
