package zw.ac.uz.emhare.common.security.permission;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * @author Tinashe K
 */
class EmharePermissionResolverTest {

  private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

  @Test
  void expandsTokenRolesThroughTheCachedRoleMap() {
    CountingSource source = new CountingSource();
    EmharePermissionResolver resolver =
        new EmharePermissionResolver(
            source, Duration.ofSeconds(30), Clock.fixed(NOW, ZoneOffset.UTC));
    Jwt token = token(List.of("emhare-role-admissions-officer", "emhare-role-unknown", "other"));

    assertThat(resolver.permissions(token))
        .containsExactlyInAnyOrder("FINANCE_FEE_STRUCTURE_READ", "ADMISSIONS_APPLICATION_REVIEW");
    resolver.permissions(token);
    assertThat(source.roleMapCalls).hasValue(1);
    assertThat(source.userCalls).hasValue(0);
  }

  @Test
  void asksCoreForTheUsersPermissionsWhenTheTokenHasNoRoles() {
    CountingSource source = new CountingSource();
    EmharePermissionResolver resolver =
        new EmharePermissionResolver(
            source, Duration.ofSeconds(30), Clock.fixed(NOW, ZoneOffset.UTC));
    Jwt token = token(List.of());

    assertThat(resolver.permissions(token)).containsExactly("CORE_USER_READ");
    resolver.permissions(token);
    assertThat(source.userCalls).hasValue(1);
  }

  @Test
  void failsClosedWhenCoreCannotAnswerAndNothingIsCached() {
    EffectivePermissionSource unavailable =
        new EffectivePermissionSource() {
          @Override
          public Map<String, Set<String>> rolePermissionMap(Jwt caller) {
            throw new IllegalStateException("Core unavailable");
          }

          @Override
          public Set<String> userPermissions(Jwt caller) {
            throw new IllegalStateException("Core unavailable");
          }
        };
    EmharePermissionResolver resolver =
        new EmharePermissionResolver(
            unavailable, Duration.ofSeconds(30), Clock.fixed(NOW, ZoneOffset.UTC));

    assertThat(resolver.permissions(token(List.of()))).isEmpty();
    assertThat(resolver.permissions(token(List.of("emhare-role-admissions-officer")))).isEmpty();
  }

  @Test
  void readsRoleCodesFromTheAuthorizationClientOnly() {
    Jwt token = token(List.of("emhare-role-finance-officer", "manage-users"));

    assertThat(EmharePermissionAuthorities.roleCodes(token)).containsExactly("FINANCE_OFFICER");
  }

  private static Jwt token(List<String> authorizationClientRoles) {
    return Jwt.withTokenValue("token")
        .header("alg", "none")
        .subject("user-1")
        .issuedAt(NOW.minusSeconds(60))
        .claim(
            "resource_access",
            Map.of(
                "emhare-authorization", Map.of("roles", authorizationClientRoles),
                "realm-management", Map.of("roles", List.of("manage-users"))))
        .build();
  }

  private static final class CountingSource implements EffectivePermissionSource {
    final AtomicInteger roleMapCalls = new AtomicInteger();
    final AtomicInteger userCalls = new AtomicInteger();

    @Override
    public Map<String, Set<String>> rolePermissionMap(Jwt caller) {
      roleMapCalls.incrementAndGet();
      return Map.of(
          "ADMISSIONS_OFFICER",
          Set.of("FINANCE_FEE_STRUCTURE_READ", "ADMISSIONS_APPLICATION_REVIEW"));
    }

    @Override
    public Set<String> userPermissions(Jwt caller) {
      userCalls.incrementAndGet();
      return Set.of("CORE_USER_READ");
    }
  }
}
