package zw.ac.uz.emhare.coreidentity.authorization;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.common.support.SupportEvents;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationKeycloakSyncEvent;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationPrincipalType;
import zw.ac.uz.emhare.coreidentity.authorization.infrastructure.persistence.AuthorizationKeycloakSyncEventRepository;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.PlatformUser;
import zw.ac.uz.emhare.coreidentity.rbac.infrastructure.persistence.PlatformUserRepository;

/**
 * Retries and reconciles the downstream Keycloak projection without affecting
 * authorization. @author Tinashe K
 */
@Component
public class AuthorizationKeycloakSyncDispatcher {

  private final AuthorizationKeycloakSyncEventRepository syncEventRepository;
  private final PlatformUserRepository platformUserRepository;
  private final AuthorizationKeycloakProjectionPort projectionPort;
  private final Clock clock;

  public AuthorizationKeycloakSyncDispatcher(
      AuthorizationKeycloakSyncEventRepository syncEventRepository,
      PlatformUserRepository platformUserRepository,
      AuthorizationKeycloakProjectionPort projectionPort,
      Clock clock) {
    this.syncEventRepository = syncEventRepository;
    this.platformUserRepository = platformUserRepository;
    this.projectionPort = projectionPort;
    this.clock = clock;
  }

  @Scheduled(fixedDelayString = "${emhare.authorization.keycloak.dispatch-interval-ms:2000}")
  @Transactional
  public void dispatchPending() {
    List<AuthorizationKeycloakSyncEvent> events =
        syncEventRepository.lockPending(clock.instant(), PageRequest.of(0, 20));
    for (AuthorizationKeycloakSyncEvent event : events) {
      event.markProcessing();
      try {
        project(event);
        event.markSynced(clock.instant());
        SupportEvents.job("keycloak.sync", event.getId(), "SYNCED", null);
      } catch (RuntimeException exception) {
        event.scheduleRetry(exception, clock.instant());
        SupportEvents.job("keycloak.sync", event.getId(), event.getStatus(), exception);
      }
    }
  }

  @Scheduled(fixedDelayString = "${emhare.authorization.keycloak.reconcile-interval-ms:300000}")
  @Transactional
  public void reconcileAssignments() {
    Instant now = clock.instant();
    syncEventRepository.lockAssignmentsForReconciliation("SYNCED", PageRequest.of(0, 100)).stream()
        .forEach(
            event -> {
              try {
                ProjectionSubject subject = projectionSubject(event.getPayload());
                boolean mapped =
                    projectionPort.hasClientRole(
                        subject.principalType(),
                        subject.principalReference(),
                        subject.keycloakUserId(),
                        stringValue(event.getPayload(), "roleCode"));
                boolean expectedMapped = "ASSIGN_CLIENT_ROLE".equals(event.getActionCode());
                if (mapped != expectedMapped) {
                  event.markDrifted("Keycloak role mapping differs from Core Identity.", now);
                } else {
                  event.markReconciled(now);
                }
              } catch (RuntimeException exception) {
                SupportEvents.job("keycloak.reconcile", event.getId(), "FAILED", exception);
                event.markDrifted("Keycloak drift check failed: " + exception.getMessage(), now);
              }
            });
  }

  private void project(AuthorizationKeycloakSyncEvent event) {
    Map<String, Object> payload = event.getPayload();
    switch (event.getActionCode()) {
      case "UPSERT_CLIENT_ROLE" ->
          projectionPort.upsertClientRole(
              stringValue(payload, "roleCode"),
              stringValue(payload, "roleName"),
              stringValue(payload, "description"));
      case "ASSIGN_CLIENT_ROLE" -> {
        ProjectionSubject subject = projectionSubject(payload);
        projectionPort.assignClientRole(
            subject.principalType(),
            subject.principalReference(),
            subject.keycloakUserId(),
            stringValue(payload, "roleCode"));
      }
      case "REMOVE_CLIENT_ROLE" -> {
        ProjectionSubject subject = projectionSubject(payload);
        projectionPort.removeClientRole(
            subject.principalType(),
            subject.principalReference(),
            subject.keycloakUserId(),
            stringValue(payload, "roleCode"));
      }
      case "UPSERT_PERMISSION_ROLE" ->
          projectionPort.upsertPermissionRole(
              stringValue(payload, "permissionCode"),
              stringValue(payload, "name"),
              stringValue(payload, "description"));
      case "SET_ROLE_PERMISSIONS" -> {
        Object codes = payload.get("permissionCodes");
        java.util.Set<String> permissionCodes = new java.util.LinkedHashSet<>();
        if (codes instanceof java.util.Collection<?> values) {
          values.forEach(value -> permissionCodes.add(String.valueOf(value)));
        }
        projectionPort.setRolePermissions(stringValue(payload, "roleCode"), permissionCodes);
      }
      default -> throw new IllegalStateException("Unknown Keycloak projection action.");
    }
  }

  private ProjectionSubject projectionSubject(Map<String, Object> payload) {
    AuthorizationPrincipalType principalType =
        AuthorizationPrincipalType.valueOf(stringValue(payload, "principalType"));
    String principalReference = stringValue(payload, "principalReference");
    UUID keycloakUserId = null;
    if (principalType == AuthorizationPrincipalType.USER) {
      UUID localUserId;
      try {
        localUserId = UUID.fromString(principalReference);
      } catch (IllegalArgumentException exception) {
        throw new IllegalStateException(
            "User assignment principal must be a Core user UUID.", exception);
      }
      PlatformUser user =
          platformUserRepository
              .findById(localUserId)
              .orElseThrow(() -> new IllegalStateException("Assigned Core user was not found."));
      keycloakUserId = user.getKeycloakUserId();
      if (keycloakUserId == null) {
        throw new IllegalStateException("Assigned Core user is not linked to Keycloak.");
      }
    }
    return new ProjectionSubject(principalType, principalReference, keycloakUserId);
  }

  private String stringValue(Map<String, Object> payload, String key) {
    Object value = payload.get(key);
    if (!(value instanceof String text) || text.isBlank()) {
      throw new IllegalStateException("Keycloak projection payload is missing " + key + ".");
    }
    return text;
  }

  private record ProjectionSubject(
      AuthorizationPrincipalType principalType, String principalReference, UUID keycloakUserId) {}
}
