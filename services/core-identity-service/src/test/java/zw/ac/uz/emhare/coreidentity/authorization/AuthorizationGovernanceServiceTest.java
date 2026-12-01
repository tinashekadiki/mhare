package zw.ac.uz.emhare.coreidentity.authorization;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import zw.ac.uz.emhare.coreidentity.authorization.application.command.AuthorizationGovernanceCommands.CapabilityGrantCommand;
import zw.ac.uz.emhare.coreidentity.authorization.application.command.AuthorizationGovernanceCommands.CreateRoleBundleCommand;
import zw.ac.uz.emhare.coreidentity.authorization.application.command.AuthorizationGovernanceCommands.ScopeSlotCommand;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationCapability;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationRiskLevel;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationScopeType;
import zw.ac.uz.emhare.coreidentity.authorization.infrastructure.persistence.AuthorizationApprovalRequestRepository;
import zw.ac.uz.emhare.coreidentity.authorization.infrastructure.persistence.AuthorizationAssignmentRepository;
import zw.ac.uz.emhare.coreidentity.authorization.infrastructure.persistence.AuthorizationCapabilityRepository;
import zw.ac.uz.emhare.coreidentity.authorization.infrastructure.persistence.AuthorizationKeycloakSyncEventRepository;
import zw.ac.uz.emhare.coreidentity.authorization.infrastructure.persistence.AuthorizationPermissionEpochRepository;
import zw.ac.uz.emhare.coreidentity.authorization.infrastructure.persistence.AuthorizationRoleBundleRepository;
import zw.ac.uz.emhare.coreidentity.authorization.infrastructure.persistence.AuthorizationRoleScopeSlotRepository;
import zw.ac.uz.emhare.coreidentity.authorization.infrastructure.persistence.AuthorizationRoleVersionGrantRepository;
import zw.ac.uz.emhare.coreidentity.authorization.infrastructure.persistence.AuthorizationRoleVersionRepository;

/** Service-level constraints for capability composition. @author Tinashe K */
class AuthorizationGovernanceServiceTest {

  @Test
  void rejectsCapabilityWhenRoleBindsItToAnUnsupportedScope() {
    AuthorizationCapabilityRepository capabilities = mock(AuthorizationCapabilityRepository.class);
    AuthorizationRoleBundleRepository bundles = mock(AuthorizationRoleBundleRepository.class);
    AuthorizationRoleVersionRepository versions = mock(AuthorizationRoleVersionRepository.class);
    AuthorizationRoleScopeSlotRepository slots = mock(AuthorizationRoleScopeSlotRepository.class);
    AuthorizationRoleVersionGrantRepository grants =
        mock(AuthorizationRoleVersionGrantRepository.class);
    Instant now = Instant.parse("2026-09-01T08:00:00Z");
    AuthorizationCapability institutionCapability =
        new AuthorizationCapability(
            "ADMISSIONS_APPLICATION_REVIEW",
            "ADMISSIONS",
            "Review applications",
            "Review applications institution-wide.",
            AuthorizationRiskLevel.ELEVATED,
            Set.of(AuthorizationScopeType.INSTITUTION),
            "2026.09.01",
            now);
    when(bundles.findByCode("INVALID_SCOPE_ROLE")).thenReturn(Optional.empty());
    when(bundles.save(org.mockito.ArgumentMatchers.any()))
        .thenAnswer(invocation -> invocation.getArgument(0));
    when(versions.save(org.mockito.ArgumentMatchers.any()))
        .thenAnswer(invocation -> invocation.getArgument(0));
    when(slots.save(org.mockito.ArgumentMatchers.any()))
        .thenAnswer(invocation -> invocation.getArgument(0));
    when(capabilities.findByCode("ADMISSIONS_APPLICATION_REVIEW"))
        .thenReturn(Optional.of(institutionCapability));

    AuthorizationGovernanceService service =
        new AuthorizationGovernanceService(
            capabilities,
            bundles,
            versions,
            slots,
            grants,
            mock(AuthorizationAssignmentRepository.class),
            mock(AuthorizationApprovalRequestRepository.class),
            mock(AuthorizationPermissionEpochRepository.class),
            mock(AuthorizationKeycloakSyncEventRepository.class),
            Clock.fixed(now, ZoneOffset.UTC));

    assertThatThrownBy(
            () ->
                service.createRoleBundle(
                    new CreateRoleBundleCommand(
                        "INVALID_SCOPE_ROLE",
                        "Invalid scope role",
                        null,
                        false,
                        "Test unsupported binding",
                        List.of(
                            new ScopeSlotCommand(
                                "faculty",
                                AuthorizationScopeType.ACADEMIC_UNIT,
                                true,
                                "Academic unit")),
                        List.of(
                            new CapabilityGrantCommand(
                                "ADMISSIONS_APPLICATION_REVIEW", "faculty")))))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("does not allow ACADEMIC_UNIT");
  }
}
