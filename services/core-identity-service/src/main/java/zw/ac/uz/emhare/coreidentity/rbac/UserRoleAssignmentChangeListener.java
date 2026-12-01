package zw.ac.uz.emhare.coreidentity.rbac;

import jakarta.persistence.PostPersist;
import jakarta.persistence.PostRemove;
import jakarta.persistence.PostUpdate;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.UserRoleAssignment;

/**
 * Announces every change to a user's role assignments, whichever service method made it, so the
 * Keycloak realm roles that most services authorize against can follow.
 *
 * @author Tinashe K
 */
@Component
public class UserRoleAssignmentChangeListener {
  private final ApplicationEventPublisher events;

  public UserRoleAssignmentChangeListener(ApplicationEventPublisher events) {
    this.events = events;
  }

  @PostPersist
  @PostUpdate
  @PostRemove
  void changed(UserRoleAssignment assignment) {
    if (assignment.getUser() != null && assignment.getUser().getId() != null) {
      events.publishEvent(new UserRoleAssignmentsChanged(assignment.getUser().getId()));
    }
  }

  /** A user's role assignments changed in the current transaction. */
  public record UserRoleAssignmentsChanged(UUID userId) {}
}
