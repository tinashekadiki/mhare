package zw.ac.uz.emhare.documentsreporting.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
import zw.ac.uz.emhare.documentsreporting.integration.CoreIdentityClient;
import zw.ac.uz.emhare.documentsreporting.integration.CoreIdentityClient.CoreCurrentUserProfile;
import zw.ac.uz.emhare.documentsreporting.integration.CoreIdentityClient.CoreUserSummary;

/** Proves bootstrap and dynamically composed Documents access. @author Tinashe K */
class DocumentsReportingRbacGuardTest {
  private final CoreIdentityClient coreIdentityClient = mock(CoreIdentityClient.class);
  private final DocumentsReportingRbacGuard guard =
      new DocumentsReportingRbacGuard(new EmhareCurrentUserResolver(), coreIdentityClient);

  @Test
  void systemAdministratorRetainsBootstrapAccess() {
    JwtAuthenticationToken authentication = authenticate("system-admin");

    assertThat(guard.has(authentication, "DOCUMENTS_OFFICIAL_READ")).isTrue();
    verifyNoInteractions(coreIdentityClient);
  }

  @Test
  void customRoleUsesCoreOwnedEffectiveCapabilities() {
    JwtAuthenticationToken authentication = authenticate("identity-card-officer");
    when(coreIdentityClient.syncCurrentUser(authentication))
        .thenReturn(
            new CoreCurrentUserProfile(
                new CoreUserSummary(
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    "officer",
                    "officer@example.test",
                    "Card Officer",
                    "ACTIVE"),
                List.of("DOCUMENTS_OFFICIAL_READ"),
                null));

    assertThat(guard.has(authentication, "DOCUMENTS_OFFICIAL_READ")).isTrue();
    assertThat(guard.has(authentication, "DOCUMENTS_OFFICIAL_MANAGE")).isFalse();
  }

  private JwtAuthenticationToken authenticate(String role) {
    Jwt jwt =
        Jwt.withTokenValue("token")
            .header("alg", "none")
            .subject(UUID.randomUUID().toString())
            .claim("realm_access", Map.of("roles", List.of(role)))
            .build();
    return new JwtAuthenticationToken(jwt);
  }
}
