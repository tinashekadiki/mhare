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
  void currentGrantsReplacePartialAndExpiredTokenRoleMappings() {
    CountingSource source = new CountingSource();
    EmharePermissionResolver resolver =
        new EmharePermissionResolver(
            source, Duration.ofSeconds(30), Clock.fixed(NOW, ZoneOffset.UTC));
    Jwt token = token(List.of("emhare-role-admissions-officer", "emhare-role-unknown", "other"));
    source.grants = Set.of("ADMISSIONS_SETUP_MANAGE", "ADMISSIONS_APPLICATION_REVIEW");
    assertThat(resolver.permissions(token)).containsExactlyInAnyOrderElementsOf(source.grants);
    resolver.permissions(token);
    assertThat(source.roleMapCalls).hasValue(0);
    assertThat(source.userCalls).hasValue(1);
    source.grants = Set.of();
    resolver.invalidate();
    assertThat(resolver.permissions(token)).isEmpty();
  }

  @Test
  void checksAgainAfterExpiryAndDoesNotResurrectStaleGrantsOnFailure() {
    var source = new CountingSource();
    var resolver =
        new EmharePermissionResolver(source, Duration.ZERO, Clock.fixed(NOW, ZoneOffset.UTC));
    var token = token(List.of("emhare-role-admissions-officer"));
    assertThat(resolver.permissions(token)).containsExactly("CORE_USER_READ");
    source.offline = true;
    assertThat(resolver.permissions(token)).isEmpty();
    assertThat(source.userCalls).hasValue(2);
  }

  @Test
  void isolatesTokensIssuedInTheSameSecondAndDeniesMissingSubjects() {
    var source = new CountingSource();
    var resolver =
        new EmharePermissionResolver(
            source, Duration.ofSeconds(30), Clock.fixed(NOW, ZoneOffset.UTC));
    var initial = token(List.of());
    assertThat(resolver.permissions(initial)).containsExactly("CORE_USER_READ");
    source.grants = Set.of();
    var renewed =
        Jwt.withTokenValue("renewed")
            .header("alg", "none")
            .subject(initial.getSubject())
            .issuedAt(initial.getIssuedAt())
            .claim("jti", "renewal")
            .build();
    assertThat(resolver.permissions(renewed)).isEmpty();
    for (String missing : List.of("", "  ")) {
      var builder = Jwt.withTokenValue("invalid").header("alg", "none").issuedAt(NOW);
      if (!missing.isEmpty()) builder.subject(missing);
      assertThat(resolver.permissions(builder.build())).isEmpty();
    }
    assertThat(source.userCalls).hasValue(2);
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
    Set<String> grants = Set.of("CORE_USER_READ");
    boolean offline;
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
      if (offline) throw new IllegalStateException("Offline");
      return grants;
    }
  }
}
