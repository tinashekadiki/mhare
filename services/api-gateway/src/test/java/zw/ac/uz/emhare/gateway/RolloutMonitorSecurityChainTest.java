package zw.ac.uz.emhare.gateway;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * Exercises the monitor restriction through the gateway's actual bearer filter. @author Tinashe K
 */
@SpringBootTest(properties = "eureka.client.enabled=false")
class RolloutMonitorSecurityChainTest {
  @Autowired FilterChainProxy security;
  @MockitoBean JwtDecoder decoder;

  @Test
  void acceptsTheCatalogueButRejectsOtherAuthenticatedOperations() throws Exception {
    when(decoder.decode("fixture"))
        .thenReturn(
            Jwt.withTokenValue("fixture")
                .header("alg", "RS256")
                .subject("monitor")
                .claim("azp", "emhare-test-rollout-monitor")
                .build());
    String catalogue = "/api/admissions/applications/start-options";
    assertEquals(200, status("GET", catalogue));
    assertEquals(403, status("POST", catalogue));
    assertEquals(403, status("GET", "/api/core/me"));
  }

  @Test
  void anyoneCanSeeWhichCommitsAreRunning() throws Exception {
    assertEquals(200, status("GET", "/api/release", false));
    assertEquals(401, status("GET", "/api/core/me", false));
  }

  private int status(String method, String path) throws Exception {
    return status(method, path, true);
  }

  private int status(String method, String path, boolean signedIn) throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest(method, path);
    request.setServletPath(path);
    if (signedIn) {
      request.addHeader("Authorization", "Bearer fixture");
    }
    MockHttpServletResponse response = new MockHttpServletResponse();
    security.doFilter(request, response, new MockFilterChain());
    return response.getStatus();
  }
}
