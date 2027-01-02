package zw.ac.uz.emhare.coreidentity.provisioning;

import java.time.Clock;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.common.messaging.StudentConversionCompletedEvent;
import zw.ac.uz.emhare.common.messaging.StudentPortalAccessProvisioningRequestedEvent;
import zw.ac.uz.emhare.coreidentity.provisioning.domain.model.StudentPortalAccessProvisioning;
import zw.ac.uz.emhare.coreidentity.provisioning.infrastructure.persistence.StudentPortalAccessProvisioningRepository;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.PlatformUser;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.Role;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.UserRoleAssignment;
import zw.ac.uz.emhare.coreidentity.rbac.infrastructure.persistence.PlatformUserRepository;
import zw.ac.uz.emhare.coreidentity.rbac.infrastructure.persistence.RoleRepository;
import zw.ac.uz.emhare.coreidentity.rbac.infrastructure.persistence.UserRoleAssignmentRepository;

/**
 * @author Tinashe K
 */
@Service
public class StudentPortalAccessProvisioningService {
  private final StudentPortalAccessProvisioningRepository provisioningRepository;
  private final PlatformUserRepository userRepository;
  private final RoleRepository roleRepository;
  private final UserRoleAssignmentRepository assignmentRepository;
  private final ApplicationEventPublisher events;
  private final Clock clock;

  public StudentPortalAccessProvisioningService(
      StudentPortalAccessProvisioningRepository provisioningRepository,
      PlatformUserRepository userRepository,
      RoleRepository roleRepository,
      UserRoleAssignmentRepository assignmentRepository,
      ApplicationEventPublisher events,
      Clock clock) {
    this.events = events;
    this.provisioningRepository = provisioningRepository;
    this.userRepository = userRepository;
    this.roleRepository = roleRepository;
    this.assignmentRepository = assignmentRepository;
    this.clock = clock;
  }

  @Transactional
  public StudentPortalAccessProvisioning ensureAccess(
      StudentPortalAccessProvisioningRequestedEvent event) {
    StudentPortalAccessProvisioning existing =
        provisioningRepository
            .findByConversionRequestIdAndDeletedAtIsNull(event.conversionRequestId())
            .orElse(null);
    if (existing != null) {
      if (!existing.getStudentId().equals(event.studentId())
          || !existing.getUser().getId().equals(event.userId())
          || !existing.getStudentNumber().equals(event.studentNumber())) {
        throw new IllegalStateException(
            "Existing portal access provisioning conflicts with the conversion request.");
      }
      return existing;
    }
    var prior =
        provisioningRepository.findFirstByStudentIdAndDeletedAtIsNullOrderByProvisionedAtAsc(
            event.studentId());
    if (prior.isPresent()
        && (!prior.get().getUser().getId().equals(event.userId())
            || !prior.get().getStudentNumber().equals(event.studentNumber())))
      throw new IllegalStateException(
          "Registry identity conflicts with the existing student portal access.");
    PlatformUser user =
        userRepository
            .findById(event.userId())
            .orElseThrow(() -> new IllegalArgumentException("Student portal user not found."));
    studentRole();
    return provisioningRepository.saveAndFlush(
        new StudentPortalAccessProvisioning(event, user, null, clock.instant()));
  }

  @Transactional
  public void activate(StudentConversionCompletedEvent event) {
    var prepared =
        provisioningRepository
            .findByConversionRequestIdAndDeletedAtIsNull(event.conversionRequestId())
            .orElseThrow(() -> new IllegalStateException("Student access was not prepared."));
    PlatformUser user = prepared.getUser();
    if (!prepared.getStudentId().equals(event.studentId())
        || !user.getId().equals(event.userId())
        || !prepared.getStudentNumber().equals(event.studentNumber())) {
      throw new IllegalStateException("Conversion does not match the prepared identity.");
    }
    if (!prepared.prepared()) return;
    userRepository.acquireIdentitySynchronizationLock(user.getKeycloakUserId());
    var now = clock.instant();
    var roles = assignmentRepository.findByUserIdAndDeletedAtIsNull(user.getId());
    for (var assignment : roles) {
      if (assignment.isActiveAt(now) && "APPLICANT".equals(assignment.getRole().getCode())) {
        assignment.end(now);
      }
    }
    var student =
        roles.stream()
            .filter(row -> row.isActiveAt(now) && "STUDENT".equals(row.getRole().getCode()))
            .findFirst()
            .orElseGet(
                () ->
                    assignmentRepository.saveAndFlush(
                        new UserRoleAssignment(user, studentRole(), null, now)));
    user.useStudentUsername(prepared.getStudentNumber());
    prepared.activate(student);
    // Returning students may already have the role, so no role change event is guaranteed.
    events.publishEvent(
        new StudentUsernameAssigned(user.getKeycloakUserId(), prepared.getStudentNumber()));
  }

  public record StudentUsernameAssigned(java.util.UUID keycloakUserId, String studentNumber) {}

  private Role studentRole() {
    return roleRepository
        .findByCode("STUDENT")
        .orElseThrow(
            () -> new IllegalStateException("System-managed STUDENT role is unavailable."));
  }
}
