package zw.ac.uz.emhare.coreidentity.authorization;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import zw.ac.uz.emhare.coreidentity.authorization.application.command.AuthorizationGovernanceCommands.CapabilityGrantCommand;
import zw.ac.uz.emhare.coreidentity.authorization.application.command.AuthorizationGovernanceCommands.CreateRoleBundleCommand;
import zw.ac.uz.emhare.coreidentity.authorization.application.command.AuthorizationGovernanceCommands.ScopeSlotCommand;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationCapability;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationKeycloakSyncEvent;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationRiskLevel;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationRoleBundle;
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
            mock(DirectAssignments.class),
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

  @Test
  void creatingARoleQueuesItsKeycloakClientRoleBeforePublication() {
    Instant now = Instant.parse("2026-12-03T08:00:00Z");
    AuthorizationRoleBundleRepository bundles = mock(AuthorizationRoleBundleRepository.class);
    AuthorizationRoleVersionRepository versions = mock(AuthorizationRoleVersionRepository.class);
    AuthorizationKeycloakSyncEventRepository syncEvents =
        mock(AuthorizationKeycloakSyncEventRepository.class);
    when(bundles.findByCode("BURSARY_CLERK")).thenReturn(Optional.empty());
    when(bundles.save(any()))
        .thenAnswer(
            invocation -> {
              AuthorizationRoleBundle bundle = invocation.getArgument(0);
              ReflectionTestUtils.setField(bundle, "id", UUID.randomUUID());
              return bundle;
            });
    when(versions.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
    AuthorizationRoleScopeSlotRepository slots = mock(AuthorizationRoleScopeSlotRepository.class);
    when(slots.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
    when(syncEvents.findByAggregateTypeAndAggregateIdAndActionCodeAndExpectedChecksum(
            any(), any(), any(), any()))
        .thenReturn(Optional.empty());

    AuthorizationCapabilityRepository capabilities = mock(AuthorizationCapabilityRepository.class);
    when(capabilities.findByCode("FINANCE_FEE_STRUCTURE_READ"))
        .thenReturn(
            Optional.of(
                new AuthorizationCapability(
                    "FINANCE_FEE_STRUCTURE_READ",
                    "FINANCE",
                    "Read fee structures",
                    "Read fee structures.",
                    AuthorizationRiskLevel.STANDARD,
                    Set.of(AuthorizationScopeType.INSTITUTION),
                    "2026.12.03",
                    now)));

    service(
            capabilities,
            bundles,
            versions,
            slots,
            mock(AuthorizationRoleVersionGrantRepository.class),
            mock(AuthorizationAssignmentRepository.class),
            syncEvents,
            now)
        .createRoleBundle(
            new CreateRoleBundleCommand(
                "BURSARY_CLERK",
                "Bursary clerk",
                null,
                false,
                "New role",
                List.of(
                    new ScopeSlotCommand(
                        "institution", AuthorizationScopeType.INSTITUTION, true, "Institution")),
                List.of(new CapabilityGrantCommand("FINANCE_FEE_STRUCTURE_READ", "institution"))));

    ArgumentCaptor<AuthorizationKeycloakSyncEvent> saved =
        ArgumentCaptor.forClass(AuthorizationKeycloakSyncEvent.class);
    verify(syncEvents).save(saved.capture());
    assertThat(saved.getValue().getActionCode()).isEqualTo("UPSERT_CLIENT_ROLE");
    assertThat(saved.getValue().getPayload())
        .containsEntry("roleCode", "BURSARY_CLERK")
        .containsEntry("roleName", "Bursary clerk");
  }

  @Test
  void resynchronizationSendsAlreadySynchronizedProjectionsAgainAndQueuesMissingOnes() {
    Instant now = Instant.parse("2026-12-03T08:00:00Z");
    AuthorizationRoleBundleRepository bundles = mock(AuthorizationRoleBundleRepository.class);
    AuthorizationKeycloakSyncEventRepository syncEvents =
        mock(AuthorizationKeycloakSyncEventRepository.class);
    AuthorizationRoleBundle draftRole =
        new AuthorizationRoleBundle("DRAFT_ROLE", "Draft role", null, false);
    ReflectionTestUtils.setField(draftRole, "id", UUID.randomUUID());
    AuthorizationRoleBundle missingRole =
        new AuthorizationRoleBundle("MISSING_ROLE", "Missing role", null, false);
    ReflectionTestUtils.setField(missingRole, "id", UUID.randomUUID());
    when(bundles.findByDeletedAtIsNullOrderByNameAsc()).thenReturn(List.of(draftRole, missingRole));
    AuthorizationKeycloakSyncEvent synchronizedEvent =
        new AuthorizationKeycloakSyncEvent(
            "ROLE_BUNDLE", draftRole.getId(), "UPSERT_CLIENT_ROLE", Map.of(), "checksum", now);
    synchronizedEvent.markSynced(now);
    when(syncEvents.findByAggregateTypeAndAggregateIdAndActionCodeAndExpectedChecksum(
            eq("ROLE_BUNDLE"), eq(draftRole.getId()), eq("UPSERT_CLIENT_ROLE"), any()))
        .thenReturn(Optional.of(synchronizedEvent));
    when(syncEvents.findByAggregateTypeAndAggregateIdAndActionCodeAndExpectedChecksum(
            eq("ROLE_BUNDLE"), eq(missingRole.getId()), eq("UPSERT_CLIENT_ROLE"), any()))
        .thenReturn(Optional.empty());
    AuthorizationCapabilityRepository capabilities = mock(AuthorizationCapabilityRepository.class);
    when(capabilities.findByDeletedAtIsNullOrderByServiceCodeAscCodeAsc()).thenReturn(List.of());

    AuthorizationKeycloakResynchronizationSummary summary =
        service(
                capabilities,
                bundles,
                mock(AuthorizationRoleVersionRepository.class),
                mock(AuthorizationRoleScopeSlotRepository.class),
                mock(AuthorizationRoleVersionGrantRepository.class),
                mock(AuthorizationAssignmentRepository.class),
                syncEvents,
                now)
            .resynchronizeKeycloakProjection();

    assertThat(synchronizedEvent.getStatus()).isEqualTo("PENDING");
    ArgumentCaptor<AuthorizationKeycloakSyncEvent> saved =
        ArgumentCaptor.forClass(AuthorizationKeycloakSyncEvent.class);
    verify(syncEvents).save(saved.capture());
    assertThat(saved.getValue().getPayload()).containsEntry("roleCode", "MISSING_ROLE");
    assertThat(summary.clientRoles()).isEqualTo(2);
    assertThat(summary.publishedRoleComposites()).isZero();
  }

  private static AuthorizationGovernanceService service(
      AuthorizationCapabilityRepository capabilities,
      AuthorizationRoleBundleRepository bundles,
      AuthorizationRoleVersionRepository versions,
      AuthorizationRoleScopeSlotRepository slots,
      AuthorizationRoleVersionGrantRepository grants,
      AuthorizationAssignmentRepository assignments,
      AuthorizationKeycloakSyncEventRepository syncEvents,
      Instant now) {
    return new AuthorizationGovernanceService(
        capabilities,
        bundles,
        versions,
        slots,
        grants,
        assignments,
        mock(AuthorizationApprovalRequestRepository.class),
        mock(AuthorizationPermissionEpochRepository.class),
        syncEvents,
        mock(DirectAssignments.class),
        Clock.fixed(now, ZoneOffset.UTC));
  }
}
