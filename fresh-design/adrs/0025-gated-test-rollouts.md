# ADR 0025. Gated Test rollouts

Author: Tinashe K

## Decision

On Events, move one changed eMhare process at a time. A candidate registers in an isolated Eureka registry while it warms up. A candidate gateway sends probes to the replacement. The public route continues serving from the previous release during preflight. The host operator controls discovery promotion and ingress, retains the previous instance through the observation window, and serializes deployments. Both the public Communications API and authenticated Admissions must return valid application data throughout. A failed observation stops promotion and restores the prior route. Database changes must remain compatible with the previous process during the transition.

The monitor authenticates to the emhare realm using a dedicated service account and a private signing key on Events. It reads the applicant Admissions catalogue through the same bearer-protected gateway as the portal. Its token has no admissions-management grants.

## Consequences

The default Coolify Compose replacement stops the running stack before starting the new one. Disable that trigger before handing release ownership to the gated operator. PostgreSQL, the shared broker, the active registry and object storage retain their existing owners. Test deploys use the existing host and allow headroom for one service and the probe gateway.
