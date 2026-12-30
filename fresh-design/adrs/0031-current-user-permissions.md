# ADR 0031. Resolve staff permissions from Core Identity

Author: Tinashe K

## Decision

This amends the runtime role expansion rule in ADR 0023. A token can contain
only part of a person's assignments, or still list a role that has expired.
The role catalogue describes a published role without establishing who holds it.

Use Core Identity's existing effective-permissions endpoint for each authenticated
caller, including callers with projected roles. Core resolves its own permissions
locally and retains its institution-wide filter. Services continue to enforce
scope and workflow rules on individual records. Keep the separate system
administrator rules in ADR 0026 and the role map for compatibility.

Cache a successful answer per caller and token for at most 30 seconds by default.
Deny access when the answer expires and Core is unavailable. This increases
Core lookups for staff and bounds the delay before changes take effect.
