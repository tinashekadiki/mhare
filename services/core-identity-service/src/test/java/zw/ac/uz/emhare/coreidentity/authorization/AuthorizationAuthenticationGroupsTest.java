package zw.ac.uz.emhare.coreidentity.authorization;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/** Keycloak group-claim extraction coverage. @author Tinashe K */
class AuthorizationAuthenticationGroupsTest {

  private final AuthorizationAuthenticationGroups groups = new AuthorizationAuthenticationGroups();

  @Test
  void extractsDistinctNonBlankGroupPathsFromJwtAuthenticationToken() {
    Jwt jwt = jwt(Map.of("groups", List.of("/admissions", "", 17, "/admissions", "/finance")));

    assertThat(groups.from(new JwtAuthenticationToken(jwt)))
        .containsExactlyInAnyOrder("/admissions", "/finance");
  }

  @Test
  void extractsGroupsWhenJwtIsTheAuthenticationPrincipal() {
    Jwt jwt = jwt(Map.of("groups", List.of("/academic-units/engineering")));

    assertThat(groups.from(new UsernamePasswordAuthenticationToken(jwt, "token")))
        .containsExactly("/academic-units/engineering");
  }

  @Test
  void returnsNoGroupsForMissingNonCollectionOrNonJwtClaims() {
    Authentication nonJwt = mock(Authentication.class);
    when(nonJwt.getPrincipal()).thenReturn("user");

    assertThat(groups.from(null)).isEmpty();
    assertThat(groups.from(nonJwt)).isEmpty();
    assertThat(groups.from(new JwtAuthenticationToken(jwt(Map.of())))).isEmpty();
    assertThat(groups.from(new JwtAuthenticationToken(jwt(Map.of("groups", "not-a-collection")))))
        .isEmpty();
  }

  private Jwt jwt(Map<String, Object> claims) {
    Jwt.Builder builder =
        Jwt.withTokenValue("token")
            .header("alg", "none")
            .issuedAt(Instant.parse("2026-09-01T08:00:00Z"))
            .expiresAt(Instant.parse("2026-09-01T09:00:00Z"));
    claims.forEach(builder::claim);
    return builder.build();
  }
}
