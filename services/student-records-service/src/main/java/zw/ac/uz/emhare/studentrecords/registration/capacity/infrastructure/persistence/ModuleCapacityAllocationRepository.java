package zw.ac.uz.emhare.studentrecords.registration.capacity.infrastructure.persistence;

import java.util.*;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.studentrecords.registration.capacity.domain.model.*;

/**
 * @author Tinashe K
 */
public interface ModuleCapacityAllocationRepository
    extends JpaRepository<ModuleCapacityAllocation, UUID> {
  long countByProjectionIdAndStatusInAndDeletedAtIsNull(
      UUID projectionId, Collection<ModuleCapacityAllocation.Status> statuses);

  List<ModuleCapacityAllocation> findAllByRegistrationSessionIdAndDeletedAtIsNull(
      UUID registrationSessionId);

  List<ModuleCapacityAllocation> findAllByRegistrationAmendmentIdAndDeletedAtIsNull(
      UUID registrationAmendmentId);
}
