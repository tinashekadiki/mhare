package zw.ac.uz.emhare.coreidentity.authorization.domain.model;

/** Governed role-assignment lifecycle. @author Tinashe K */
public enum AuthorizationAssignmentStatus {
  PENDING_APPROVAL,
  ACTIVE,
  REJECTED,
  REVOKED
}
