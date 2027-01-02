package zw.ac.uz.emhare.common.security.permission;

import java.net.URI;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import zw.ac.uz.emhare.common.web.ServiceDependencyUnavailableException;

/** Resolve the current portal even when the caller holds a pre-conversion JWT. @author Tinashe K */
@Component
public class PortalAccessGuard {
  private final Supplier<URI> core;
  private final RestClient client;

  @org.springframework.beans.factory.annotation.Autowired
  public PortalAccessGuard(@Qualifier("emhareCoreIdentityLocation") Supplier<URI> core) {
    this(
        core,
        RestClient.builder()
            .requestInterceptor(
                zw.ac.uz.emhare.common.web.EmhareHttpServiceClientConfiguration.observe(
                    "core-identity-service")));
  }

  PortalAccessGuard(Supplier<URI> core, RestClient.Builder builder) {
    this.core = core;
    this.client = builder.build();
  }

  public record Profile(String portalAccess) {}

  public String portal(Authentication authentication) {
    if (!(authentication instanceof JwtAuthenticationToken jwt)) return "NONE";
    try {
      var profile =
          client
              .get()
              .uri(core.get().resolve("/api/core/me"))
              .headers(headers -> headers.setBearerAuth(jwt.getToken().getTokenValue()))
              .retrieve()
              .body(Profile.class);
      return profile == null || profile.portalAccess() == null ? "NONE" : profile.portalAccess();
    } catch (RestClientException unavailable) {
      throw new ServiceDependencyUnavailableException(
          "Portal access cannot be verified.", unavailable);
    }
  }

  public boolean permits(Authentication authentication, String area) {
    var access = portal(authentication);
    return switch (area) {
      case "STUDENT" -> "STUDENT".equals(access);
      case "ADMISSIONS" -> "APPLICANT".equals(access) || "STUDENT".equals(access);
      default -> false;
    };
  }
}
