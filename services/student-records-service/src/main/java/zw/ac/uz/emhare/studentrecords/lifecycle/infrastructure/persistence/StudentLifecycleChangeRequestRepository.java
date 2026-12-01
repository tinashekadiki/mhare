package zw.ac.uz.emhare.studentrecords.lifecycle.infrastructure.persistence;

import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.studentrecords.lifecycle.domain.model.StudentLifecycleChangeRequest;
import zw.ac.uz.emhare.studentrecords.lifecycle.domain.model.StudentLifecycleRequestStatus;
import zw.ac.uz.emhare.studentrecords.lifecycle.domain.model.StudentLifecycleRequestType;

/**
 * @author Tinashe K
 */
public interface StudentLifecycleChangeRequestRepository
    extends JpaRepository<StudentLifecycleChangeRequest, UUID> {
  boolean existsByStudentIdAndRequestTypeAndRequestStatusAndDeletedAtIsNull(
      UUID studentId,
      StudentLifecycleRequestType requestType,
      StudentLifecycleRequestStatus requestStatus);

  Page<StudentLifecycleChangeRequest> findAllByRequestStatusAndDeletedAtIsNullOrderByRequestedAtAsc(
      StudentLifecycleRequestStatus requestStatus, Pageable pageable);

  Page<StudentLifecycleChangeRequest> findAllByStudentIdAndDeletedAtIsNullOrderByRequestedAtDesc(
      UUID studentId, Pageable pageable);
}
