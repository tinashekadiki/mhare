package zw.ac.uz.emhare.coreidentity.authorization.domain.model;

/** Immutable-version publication lifecycle. @author Tinashe K */
public enum AuthorizationRoleVersionStatus {
  DRAFT,
  PENDING_APPROVAL,
  APPROVED,
  PUBLISHED,
  SUPERSEDED,
  REJECTED
}
