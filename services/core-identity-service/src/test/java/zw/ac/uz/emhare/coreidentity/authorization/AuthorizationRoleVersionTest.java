package zw.ac.uz.emhare.coreidentity.authorization;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static zw.ac.uz.emhare.testsupport.security.WorkflowTestAuthentication.asRealmUser;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationAssignment;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationPrincipalType;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationRoleBundle;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationRoleVersion;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationScopeType;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationVersionPolicy;

/** Domain invariants for governed dynamic roles. @author Tinashe K */
class AuthorizationRoleVersionTest {

  @Test
  void publishedVersion_isImmutable_andMakerCannotApproveOwnSubmission() {
    UUID makerId = UUID.randomUUID();
    UUID checkerId = UUID.randomUUID();
    AuthorizationRoleBundle bundle =
        new AuthorizationRoleBundle(
            "FACULTY_ADMISSIONS", "Faculty admissions", "Mixed duties", false);
    AuthorizationRoleVersion version = new AuthorizationRoleVersion(bundle, 1, "Initial bundle");

    version.replaceDefinition(
        List.of(
            new AuthorizationRoleVersion.ScopeSlotDefinition(
                "institution", AuthorizationScopeType.INSTITUTION, true, "Institution-wide duties"),
            new AuthorizationRoleVersion.ScopeSlotDefinition(
                "faculty", AuthorizationScopeType.ACADEMIC_UNIT, true, "Owning faculty")),
        List.of(
            new AuthorizationRoleVersion.CapabilityGrantDefinition(
                "CORE_USER_MANAGE", "institution"),
            new AuthorizationRoleVersion.CapabilityGrantDefinition(
                "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND", "faculty")));
    version.submit(makerId, Instant.parse("2026-09-01T08:00:00Z"));

    assertThatThrownBy(() -> version.approve(makerId, Instant.parse("2026-09-01T08:01:00Z")))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("different administrator");

    version.approve(checkerId, Instant.parse("2026-09-01T08:02:00Z"));
    version.publish(Instant.parse("2026-09-01T08:03:00Z"), "checksum-1");

    assertThat(version.isPublished()).isTrue();
    assertThatThrownBy(
            () ->
                version.replaceDefinition(
                    List.of(),
                    List.of(
                        new AuthorizationRoleVersion.CapabilityGrantDefinition(
                            "CORE_AUDIT_READ", "institution"))))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("published");
  }

  @Test
  void selfApprovalRequiresTheAuthenticatedSysadmin() {
    UUID administratorId = UUID.randomUUID();
    AuthorizationRoleVersion version =
        new AuthorizationRoleVersion(
            new AuthorizationRoleBundle("FEE_SETUP", "Application fee setup", "Fees", false),
            1,
            "Initial bundle");
    version.replaceDefinition(
        List.of(
            new AuthorizationRoleVersion.ScopeSlotDefinition(
                "institution", AuthorizationScopeType.INSTITUTION, true, "Institution-wide")),
        List.of(
            new AuthorizationRoleVersion.CapabilityGrantDefinition(
                "FINANCE_FEE_STRUCTURE_READ", "institution")));
    version.submit(administratorId, Instant.parse("2026-12-01T08:00:00Z"));

    assertThatThrownBy(
            () -> version.approve(administratorId, Instant.parse("2026-12-01T08:01:00Z")))
        .hasMessageContaining("different administrator");

    asRealmUser(
        administratorId,
        "system-admin",
        () -> version.approve(administratorId, Instant.parse("2026-12-01T08:02:00Z")));
    assertThat(version.getSysadminDecisions()).containsEntry("decision", administratorId);

    assertThat(version.getApprovedByUserId()).isEqualTo(administratorId);
  }

  @Test
  void assignment_requiresEveryRequiredScopeBinding_andSupportsPinnedOrFloatingVersions() {
    UUID unitId = UUID.randomUUID();
    AuthorizationRoleBundle bundle =
        new AuthorizationRoleBundle("ACADEMIC_REVIEW", "Academic review", null, false);

    assertThatThrownBy(
            () ->
                new AuthorizationAssignment(
                    AuthorizationPrincipalType.USER,
                    UUID.randomUUID().toString(),
                    bundle,
                    null,
                    AuthorizationVersionPolicy.FLOATING,
                    Map.of(),
                    List.of(
                        new AuthorizationRoleVersion.ScopeSlotDefinition(
                            "faculty",
                            AuthorizationScopeType.ACADEMIC_UNIT,
                            true,
                            "Owning faculty")),
                    Instant.parse("2026-09-01T08:00:00Z"),
                    null,
                    UUID.randomUUID()))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("faculty");

    AuthorizationAssignment assignment =
        new AuthorizationAssignment(
            AuthorizationPrincipalType.USER,
            UUID.randomUUID().toString(),
            bundle,
            null,
            AuthorizationVersionPolicy.FLOATING,
            Map.of("faculty", unitId.toString()),
            List.of(
                new AuthorizationRoleVersion.ScopeSlotDefinition(
                    "faculty", AuthorizationScopeType.ACADEMIC_UNIT, true, "Owning faculty")),
            Instant.parse("2026-09-01T08:00:00Z"),
            null,
            UUID.randomUUID());

    assertThat(assignment.getVersionPolicy()).isEqualTo(AuthorizationVersionPolicy.FLOATING);
    assertThat(assignment.getScopeBindings()).containsEntry("faculty", unitId.toString());
  }

  @Test
  void roleVersionRejectsInvalidDefinitionsAndLifecycleTransitions() {
    AuthorizationRoleBundle bundle =
        new AuthorizationRoleBundle("GOVERNED_ROLE", "Governed role", null, false);
    assertThatThrownBy(() -> new AuthorizationRoleVersion(null, 1, "Initial"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("bundle");
    assertThatThrownBy(() -> new AuthorizationRoleVersion(bundle, 0, "Initial"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("positive");
    assertThatThrownBy(() -> new AuthorizationRoleVersion(bundle, 1, " "))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("summary");

    AuthorizationRoleVersion version = new AuthorizationRoleVersion(bundle, 1, "Initial");
    AuthorizationRoleVersion.ScopeSlotDefinition institution =
        new AuthorizationRoleVersion.ScopeSlotDefinition(
            "institution", AuthorizationScopeType.INSTITUTION, true, null);
    AuthorizationRoleVersion.CapabilityGrantDefinition review =
        new AuthorizationRoleVersion.CapabilityGrantDefinition("REVIEW", "institution");
    assertThatThrownBy(() -> version.replaceDefinition(null, List.of(review)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("scope slot");
    assertThatThrownBy(() -> version.replaceDefinition(List.of(institution), null))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("capability grant");
    assertThatThrownBy(() -> version.replaceDefinition(List.of(institution), List.of()))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("capability grant");
    assertThatThrownBy(
            () -> version.replaceDefinition(List.of(institution, institution), List.of(review)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("unique");
    assertThatThrownBy(
            () ->
                version.replaceDefinition(
                    List.of(institution),
                    List.of(
                        new AuthorizationRoleVersion.CapabilityGrantDefinition(
                            "REVIEW", "missing"))))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("unknown");
    assertThatThrownBy(
            () -> version.replaceDefinition(List.of(institution), List.of(review, review)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("unique");

    assertThatThrownBy(() -> version.approve(UUID.randomUUID(), Instant.now()))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("pending");
    assertThatThrownBy(() -> version.reject(UUID.randomUUID(), Instant.now()))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("pending");
    assertThatThrownBy(() -> version.publish(Instant.now(), "checksum"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("approved");
    assertThatThrownBy(version::supersede)
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("published");
    assertThatThrownBy(() -> version.submit(null, Instant.now()))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("administrator");

    version.replaceDefinition(List.of(institution), List.of(review));
    UUID maker = UUID.randomUUID();
    version.submit(maker, Instant.now());
    assertThatThrownBy(() -> version.approve(null, Instant.now()))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("different");
    assertThatThrownBy(() -> version.reject(null, Instant.now()))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("different");
    assertThatThrownBy(() -> version.reject(maker, Instant.now()))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("different");
    UUID checker = UUID.randomUUID();
    version.approve(checker, Instant.now());
    assertThatThrownBy(() -> version.publish(Instant.now(), " "))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("checksum");
    version.publish(Instant.now(), "checksum");
    version.supersede();
    assertThat(version.isPublished()).isFalse();
  }

  @Test
  void scopeAndCapabilityDefinitionRecordsRequireCompleteSemanticKeys() {
    assertThatThrownBy(
            () ->
                new AuthorizationRoleVersion.ScopeSlotDefinition(
                    null, AuthorizationScopeType.INSTITUTION, true, null))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(
            () -> new AuthorizationRoleVersion.ScopeSlotDefinition("institution", null, true, null))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("type");
    assertThatThrownBy(
            () -> new AuthorizationRoleVersion.CapabilityGrantDefinition(" ", "institution"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new AuthorizationRoleVersion.CapabilityGrantDefinition("REVIEW", " "))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
