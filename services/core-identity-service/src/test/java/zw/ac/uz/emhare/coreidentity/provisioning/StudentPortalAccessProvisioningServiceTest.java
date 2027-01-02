package zw.ac.uz.emhare.coreidentity.provisioning;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import zw.ac.uz.emhare.common.messaging.StudentPortalAccessProvisioningRequestedEvent;
import zw.ac.uz.emhare.coreidentity.provisioning.domain.model.StudentPortalAccessProvisioning;
import zw.ac.uz.emhare.coreidentity.provisioning.infrastructure.persistence.StudentPortalAccessProvisioningRepository;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.PlatformUser;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.UserRoleAssignment;
import zw.ac.uz.emhare.coreidentity.rbac.infrastructure.persistence.PlatformUserRepository;
import zw.ac.uz.emhare.coreidentity.rbac.infrastructure.persistence.RoleRepository;
import zw.ac.uz.emhare.coreidentity.rbac.infrastructure.persistence.UserRoleAssignmentRepository;

/**
 * @author Tinashe K
 */
class StudentPortalAccessProvisioningServiceTest {

  private final StudentPortalAccessProvisioningRepository provisioningRepository =
      mock(StudentPortalAccessProvisioningRepository.class);
  private final PlatformUserRepository userRepository = mock(PlatformUserRepository.class);
  private final RoleRepository roleRepository = mock(RoleRepository.class);
  private final UserRoleAssignmentRepository assignmentRepository =
      mock(UserRoleAssignmentRepository.class);
  private final Clock clock = Clock.fixed(Instant.parse("2027-01-08T10:15:30Z"), ZoneOffset.UTC);
  private final org.springframework.context.ApplicationEventPublisher events =
      mock(org.springframework.context.ApplicationEventPublisher.class);
  private StudentPortalAccessProvisioningService service;

  @BeforeEach
  void setUp() {
    service =
        new StudentPortalAccessProvisioningService(
            provisioningRepository,
            userRepository,
            roleRepository,
            assignmentRepository,
            events,
            clock);
  }

  @Test
  void returnsExistingProvisioningForAnExactReplay() {
    StudentPortalAccessProvisioningRequestedEvent event = event();
    PlatformUser user = mock(PlatformUser.class);
    when(user.getId()).thenReturn(event.userId());
    StudentPortalAccessProvisioning existing =
        new StudentPortalAccessProvisioning(
            event, user, mock(UserRoleAssignment.class), clock.instant());
    when(provisioningRepository.findByConversionRequestIdAndDeletedAtIsNull(
            event.conversionRequestId()))
        .thenReturn(Optional.of(existing));

    StudentPortalAccessProvisioning result = service.ensureAccess(event);

    assertSame(existing, result);
    verifyNoInteractions(userRepository, roleRepository, assignmentRepository);
  }

  @Test
  void rejectsReplayWhoseStudentDoesNotMatchTheConversionRequest() {
    StudentPortalAccessProvisioningRequestedEvent original = event();
    PlatformUser user = mock(PlatformUser.class);
    when(user.getId()).thenReturn(original.userId());
    StudentPortalAccessProvisioning existing =
        new StudentPortalAccessProvisioning(
            original, user, mock(UserRoleAssignment.class), clock.instant());
    StudentPortalAccessProvisioningRequestedEvent conflicting =
        new StudentPortalAccessProvisioningRequestedEvent(
            UUID.randomUUID(),
            StudentPortalAccessProvisioningRequestedEvent.CURRENT_SCHEMA_VERSION,
            clock.instant(),
            original.conversionRequestId(),
            UUID.randomUUID(),
            original.studentNumber(),
            original.userId());
    when(provisioningRepository.findByConversionRequestIdAndDeletedAtIsNull(
            original.conversionRequestId()))
        .thenReturn(Optional.of(existing));

    assertThrows(IllegalStateException.class, () -> service.ensureAccess(conflicting));
    verifyNoInteractions(userRepository, roleRepository, assignmentRepository);
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(
      strings = {"different user", "different number", "matching identity"})
  void returningStudentProvisioningChecksEarlierRegistryIdentity(String situation) {
    var request = event();
    var prior = mock(StudentPortalAccessProvisioning.class);
    var user = mock(PlatformUser.class);
    when(user.getId())
        .thenReturn(situation.equals("different user") ? UUID.randomUUID() : request.userId());
    when(prior.getUser()).thenReturn(user);
    when(prior.getStudentNumber())
        .thenReturn(situation.equals("different number") ? "UNRELATED" : request.studentNumber());
    when(provisioningRepository.findFirstByStudentIdAndDeletedAtIsNullOrderByProvisionedAtAsc(
            request.studentId()))
        .thenReturn(Optional.of(prior));
    if (situation.equals("matching identity")) {
      org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.ensureAccess(request))
          .isInstanceOf(IllegalArgumentException.class)
          .hasMessage("Student portal user not found.");
      verify(userRepository).findById(request.userId());
    } else {
      org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.ensureAccess(request))
          .isInstanceOf(IllegalStateException.class)
          .hasMessageContaining("Registry identity conflicts");
      verifyNoInteractions(userRepository);
    }
    verifyNoInteractions(roleRepository, assignmentRepository);
  }

  @Test
  void preparesWithoutGrantingThenSwitchesOnceForMatchingCompletion() {
    var request = event();
    var user = mock(PlatformUser.class);
    when(user.getId()).thenReturn(request.userId());
    when(userRepository.findById(request.userId())).thenReturn(Optional.of(user));
    var role = mock(zw.ac.uz.emhare.coreidentity.rbac.domain.model.Role.class);
    when(role.getCode()).thenReturn("APPLICANT");
    var applicant = new UserRoleAssignment(user, role, null, clock.instant().minusSeconds(5));
    when(roleRepository.findByCode("STUDENT"))
        .thenReturn(Optional.of(mock(zw.ac.uz.emhare.coreidentity.rbac.domain.model.Role.class)));
    when(provisioningRepository.saveAndFlush(
            org.mockito.ArgumentMatchers.any(StudentPortalAccessProvisioning.class)))
        .thenAnswer(call -> call.getArgument(0));
    var subject = UUID.randomUUID();
    when(user.getKeycloakUserId()).thenReturn(subject);
    var prepared = service.ensureAccess(request);
    verifyNoInteractions(events);
    verifyNoInteractions(assignmentRepository);
    when(provisioningRepository.findByConversionRequestIdAndDeletedAtIsNull(
            request.conversionRequestId()))
        .thenReturn(Optional.of(prepared));
    when(assignmentRepository.findByUserIdAndDeletedAtIsNull(request.userId()))
        .thenReturn(java.util.List.of(applicant));
    when(assignmentRepository.saveAndFlush(
            org.mockito.ArgumentMatchers.any(UserRoleAssignment.class)))
        .thenAnswer(call -> call.getArgument(0));
    for (int i = 0; i < 5; i++) {
      var event =
          new zw.ac.uz.emhare.common.messaging.StudentConversionCompletedEvent(
              UUID.randomUUID(),
              1,
              clock.instant(),
              request.conversionRequestId(),
              i == 0 ? UUID.randomUUID() : request.studentId(),
              i == 1 ? "wrong" : request.studentNumber(),
              i == 2 ? UUID.randomUUID() : request.userId(),
              UUID.randomUUID(),
              UUID.randomUUID(),
              UUID.randomUUID());
      if (i < 3) assertThrows(IllegalStateException.class, () -> service.activate(event));
      else service.activate(event);
    }
    verify(user).useStudentUsername(request.studentNumber());
    verify(events)
        .publishEvent(
            new StudentPortalAccessProvisioningService.StudentUsernameAssigned(
                subject, request.studentNumber()));
    org.junit.jupiter.api.Assertions.assertFalse(applicant.isActiveAt(clock.instant()));
    verify(assignmentRepository)
        .saveAndFlush(org.mockito.ArgumentMatchers.any(UserRoleAssignment.class));
    assertThrows(IllegalStateException.class, () -> prepared.activate(applicant));
  }

  private StudentPortalAccessProvisioningRequestedEvent event() {
    return new StudentPortalAccessProvisioningRequestedEvent(
        UUID.randomUUID(),
        StudentPortalAccessProvisioningRequestedEvent.CURRENT_SCHEMA_VERSION,
        clock.instant(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        "STU-2027-0000001",
        UUID.randomUUID());
  }
}
