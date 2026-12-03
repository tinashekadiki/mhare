package zw.ac.uz.emhare.common.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * @author Tinashe K
 */
class MakerCheckerEntityTest {
  private final UUID maker = UUID.randomUUID();
  private final UUID other = UUID.randomUUID();
  private final MakerCheckerEntity record = new MakerCheckerEntity() {};

  @AfterEach
  void clearAuthentication() {
    SecurityContextHolder.clearContext();
  }

  @Test
  void selfDecisionNeedsAuthenticatedRealmSysadminMatchingTheAuditIdentity() {
    assertThat(record.recordDecisionIfAllowed("approval", null, maker)).isFalse();
    assertThat(record.recordDecisionIfAllowed("approval", maker, maker)).isFalse();
    signIn(maker, other, "system-admin", true);
    assertThat(record.recordDecisionIfAllowed("approval", maker, maker)).isFalse();
    signIn(other, maker, "finance-admin", true);
    assertThat(record.recordDecisionIfAllowed("approval", maker, maker)).isFalse();
    signIn(other, maker, "system-admin", false);
    assertThat(record.recordDecisionIfAllowed("approval", maker, maker)).isFalse();
    assertThat(record.getSysadminDecisions()).isEmpty();
  }

  @Test
  void recordsOnlyActualOverridesAgainstTheDecisionAndAuthenticatedActor() {
    signIn(other, maker, "system-admin", true);
    assertThat(record.recordDecisionIfAllowed("approval", maker, other, maker)).isTrue();
    assertThat(record.getSysadminDecisions()).containsExactlyEntriesOf(Map.of("approval", maker));
    assertThat(record.recordDecisionIfAllowed("rejection", maker, UUID.randomUUID())).isTrue();
    assertThat(record.getSysadminDecisions()).containsOnlyKeys("approval");
    assertThat(record.recordDecisionIfAllowed("rejection", maker, maker)).isTrue();
    assertThat(record.getSysadminDecisions()).containsEntry("rejection", maker);
    assertThat(record.recordDecisionIfAllowed("approval", other, maker)).isTrue();
    assertThat(record.getSysadminDecisions()).containsOnlyKeys("rejection");
  }

  @Test
  void usesKeycloakSubjectWhenThereIsNoLocalIdentity() {
    signIn(maker, null, "system-admin", true);
    assertThat(record.recordDecisionIfAllowed("decision", maker, maker)).isTrue();
    assertThat(record.getSysadminDecisions()).containsEntry("decision", maker);
  }

  @Test
  void identifiesTheSameMakerWhenOlderRecordsUseTheirKeycloakSubject() {
    signIn(other, maker, "registrar", true);
    assertThat(record.recordDecisionIfAllowed("decision", maker, other)).isFalse();
    signIn(other, maker, "system-admin", true);
    assertThat(record.recordDecisionIfAllowed("decision", maker, other)).isTrue();
    assertThat(record.getSysadminDecisions()).containsEntry("decision", maker);
  }

  @Test
  void preflightChecksNeverRecordADecision() {
    assertThat(MakerCheckerEntity.canDecide(maker, maker)).isFalse();
    signIn(other, maker, "system-admin", true);
    assertThat(MakerCheckerEntity.canDecide(maker, maker)).isTrue();
    assertThat(record.getSysadminDecisions()).isEmpty();
  }

  @Test
  void historicalAuditRevisionsHaveNoAttributedOverride() {
    org.springframework.test.util.ReflectionTestUtils.setField(record, "sysadminDecisions", null);
    assertThat(record.getSysadminDecisions()).isEmpty();
  }

  @Test
  void requireDecisionActorChecksTheActorAndEveryPriorParticipant() {
    signIn(other, maker, "system-admin", true);
    assertThat(MakerCheckerEntity.canOverrideMakerChecker(null)).isFalse();
    record.requireDecisionActor("decision", maker, "Different checker required", other, maker);
    assertThat(record.getSysadminDecisions()).containsEntry("decision", maker);
    SecurityContextHolder.clearContext();
    org.assertj.core.api.Assertions.assertThatThrownBy(
            () ->
                record.requireDecisionActor("decision", maker, "Different checker required", maker))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("Different checker required");
  }

  private void signIn(UUID subject, UUID localUser, String role, boolean authenticated) {
    var builder =
        Jwt.withTokenValue("test")
            .header("alg", "test")
            .subject(subject.toString())
            .claim("realm_access", Map.of("roles", List.of(role)));
    if (localUser != null) builder.claim("emhare_user_id", localUser.toString());
    var token = new JwtAuthenticationToken(builder.build(), List.of());
    token.setAuthenticated(authenticated);
    SecurityContextHolder.getContext().setAuthentication(token);
  }
}
