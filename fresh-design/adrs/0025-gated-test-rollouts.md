# ADR 0025. Gated Test rollouts

Author: Tinashe K

## Decision

On Events, move one changed eMhare process at a time. A candidate registers in an isolated Eureka registry while it warms up. A candidate gateway sends probes to the replacement. The public route continues serving from the previous release during preflight. The host operator controls discovery promotion and ingress, retains the previous instance through the observation window, and serializes deployments. Both the public Communications API and authenticated Admissions must return valid application data throughout. A failed observation stops promotion and restores the prior route. Database changes must remain compatible with the previous process during the transition.

Building is not part of that serial path. The controller builds every changed image before it moves any traffic, with up to `EMHARE_BUILD_PARALLELISM` backend images at once (default 2, each Maven process capped at 768 MB of heap). The backend image recipe compiles the shared libraries in a stage that does not depend on the service, so a revision compiles them once and every service image reuses them. A failed build stops the release before anything is replaced.

The monitor authenticates to the emhare realm using a dedicated service account and a private signing key on Events. It reads the applicant Admissions catalogue through the same bearer-protected gateway as the portal. Its token has no admissions-management grants.

## Consequences

The default Coolify Compose replacement stops the running stack before starting the new one. Disable that trigger before handing release ownership to the gated operator. PostgreSQL, the shared broker, the active registry and object storage retain their existing owners. Test deploys use the existing host and allow headroom for one service and the probe gateway.

## Operating Test

On Events, `emhare-deploy-test.timer` checks the Git branch every minute. Use `systemctl start emhare-deploy-test.service` for an immediate check. The host runs the reviewed controller from `/usr/local/libexec/emhare-rollout`. Install reviewed controller changes there before promoting a branch that depends on them. The two Coolify resource environment files still supply runtime settings. Their Compose manifests require the operator's release marker so the old stop-first deployment fails during Compose validation.

Read progress with `journalctl -u emhare-deploy-test.service`. Each line of `/var/lib/emhare-rollout/<revision>.jsonl` records one live probe pair. `state.json` records the active containers. A pending batch has a recovery journal. After a failed revision, the timer can finish restoring the previous service. To retry that revision after correcting the cause, remove its matching `failed-revision` marker and start the unit. The private monitor key stays in the owner-only state directory.
