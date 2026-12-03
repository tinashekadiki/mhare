# ADR-0026 Sysadmin decisions on their own workflow records

Author: Tinashe K

Status: Accepted

## Decision

A staff member who made a record normally needs another authorised checker to approve or reject it. A Sysadmin with the applicable decision access may approve or reject their own record. This applies across services, including workflow decisions named activation, posting or reconciliation when they serve as approval.

The service verifies the authenticated Keycloak realm role `system-admin` and matches the decision actor to the token's audit identity. Each override records the decision and the Sysadmin's identity in the service's audited record. Existing decisions keep their original evidence. Required workflow stages, supporting evidence, version checks, access scope and separate duties for review, publication or execution still apply.

This amends the separation rules in ADR-0021, ADR-0022 and ADR-0023. The Core provisioning setting continues to govern automatic decisions during user creation. Only a Sysadmin may make that automatic self-decision. An explicit decision by a Sysadmin is available in every maker-checker workflow.
