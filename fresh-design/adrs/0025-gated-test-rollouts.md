# ADR 0025. Gated Test rollouts

Author: Tinashe K

## Decision

On Events, move one changed eMhare process at a time. A candidate registers in an isolated Eureka registry while it warms up. A candidate gateway sends probes to the replacement. The public route continues serving from the previous release during preflight. The host operator controls discovery promotion and ingress, retains the previous instance through the observation window, and serializes deployments. Both the public Communications API and authenticated Admissions must return valid application data throughout. A failed observation stops promotion and restores the prior route. Database changes must remain compatible with the previous process during the transition.

Building is not part of that serial path. The controller builds every changed image before it moves any traffic, with up to `EMHARE_BUILD_PARALLELISM` backend images at once (default 2, each Maven process capped at 768 MB of heap). The backend image recipe compiles the shared libraries in a stage that does not depend on the service, so a revision compiles them once and every service image reuses them. A failed build stops the release before anything is replaced.

College can build the release from a clean checkout with the build-only Compose environment and the public portal OIDC settings. Images travel through an operator-controlled private channel. In prebuilt mode Events verifies the revision, service and portal settings on every required local image before staging any candidate. It then runs each image by its immutable local ID. The operator measures elapsed time from the start of the build through the final successful public and authenticated checks. Build, transfer, startup and observation times are recorded separately.

For a full backend release, College runs a single Maven reactor with two workers and copies each resulting executable JAR into its own runtime image. Smaller backend builds can keep the existing per-service Docker cache. Portal generation runs separately and reuses the Node and Nuxt caches.

An operator can explicitly select a maintenance window for a broad TEST release on Events. Stage all images and containers first, retain the previous containers, and show a maintenance response only under the eMhare mount during restart. Verify every backend's readiness and Eureka registration, then probe the new edge locally before restoring public traffic. Observe the public and authenticated routes together for 125 seconds. Record the revision only after observation succeeds. On failure or interruption, use the persistent journal to restore the previous fleet. The timer continues using the start-first policy for unattended releases.

The monitor authenticates to the emhare realm using a dedicated service account and a private signing key on Events. It reads the applicant Admissions catalogue through the same bearer-protected gateway as the portal. Its token has no admissions-management grants.

## Consequences

### Split TEST placement

Events owns the public TLS endpoint, portal image and storage proxy. College owns the gateway, private discovery server, business services and ClamAV. Events reaches the gateway through a forwarding-only SSH account restricted to the College loopback listener. College services reach PostgreSQL 18 on a private Docker network. The migration retains each service database, ownership, Flyway history and data. Stop source writers before export and compare source and destination table counts and sequence values before starting destination writers.

Stage PostgreSQL 18 separately from the live eGate database during the move. Moving eGate into that cluster requires enough recovery storage, a verified backup and a coordinated eGate cutover. Keep only one active set of eMhare business services. Once College processes traffic, returning writes to Events requires a fresh coordinated data transfer. Disable the Events rollout timer before handing release ownership to College. The College gateway and discovery server stay available while Coolify deploys the twelve business services. Both releases use the same service databases and broker during a start-first handoff. Retire the previous workers only after the new registrations and application probes pass.

The default Coolify Compose replacement stops the running stack before starting the new one. Disable that trigger before handing release ownership to the gated operator. PostgreSQL, the shared broker, the active registry and object storage retain their existing owners. Test deploys use the existing host and allow headroom for one service and the probe gateway.

## Operating the split TEST deployment

In the **eMhare Test** Coolify project, open **Deployment Logs** on **eMhare TEST portals on Events** or **eMhare TEST backend on College**. A signed GitHub push to `deploy-test` starts the applications whose watched build inputs changed. When an API contract changes, release compatible backend changes first and check their health before pushing the portal commit. Coolify assigns a commit-specific image name to each service during the build. Both resources start those images with Compose `up -d --no-build --wait` and wait for their own health checks. Coolify supplies `SOURCE_COMMIT` during the build. The start command uses the assigned image names. The Events image contains the student, applicant and staff portals. Its NGINX routes API traffic through the private College gateway relay and signed downloads through the existing storage relay. The host ingress sends public portal traffic to the loopback listener on port 18085.

College uses custom build and start commands from the repository root. Keep the two hooks together. The build command is `sh infrastructure/coolify/college-handoff.sh prepare kflr1h6n506qiqw8z1562ksq`. The start command is `sh infrastructure/coolify/college-handoff.sh finish kflr1h6n506qiqw8z1562ksq`. Include a watched College build input when releasing a change to these hooks.

Before replacement, check available memory, private settings mounts, healthy managed containers and the public API. The build starts twelve private workers on the existing runtime network, checks their readiness, drains managed registrations and observes the replacement for 125 seconds. The start command reverses this process after Compose is healthy. Confirm the completion message and check that exactly twelve managed registrations are UP and no temporary workers remain.

On a failed handoff, pause further releases. Check the image revisions, container health, registry statuses and public API before intervening. Leave the serving fleet running. If preparation failed before draining, fix the cause and retry the same revision with its healthy private workers. If Compose failed to start, restore the missing capacity and rerun the start hook with the same generated Compose manifest and revision. A partial drain requires inspecting both fleets and restoring only healthy registrations to UP before repeating that phase. Never remove the private fleet while it is serving or force a Compose teardown to clear a failed rollout.

The twelve business services use the College Compose manifest. The gateway and discovery server have their own College foundation manifest. The former Events backend and retained infrastructure stay outside the push deployment. eGate keeps its independent approved `main` release workflow and component watch paths.

To see what is live without Coolify, open `https://events.uz.ac.zw/mhare/release.json` for the portals' commit and build time, and, with an authorised session, `https://events.uz.ac.zw/mhare/api/release` for the gateway's commit and the commits each business service registered in discovery. A service listing two commits is part-way through a start-first handoff.

After a deployment, check the running workers in Coolify, open the public portal, and run the existing signed Admissions probe on Events. The Events release timer is disabled. Both its systemd unit and its command check the College ownership file. The archived Events PostgreSQL volume represents the point of migration. College holds the current data.

## Prior Events-only rollout

The following procedure applies to the former Events-only layout. Restoring that layout requires a coordinated transfer of current College data before the Events workers can resume.

On Events, `emhare-deploy-test.timer` checks the Git branch every minute. Use `systemctl start emhare-deploy-test.service` for an immediate check. The host runs the reviewed controller from `/usr/local/libexec/emhare-rollout`. Install reviewed controller changes there before promoting a branch that depends on them. The two Coolify resource environment files still supply runtime settings. Their Compose manifests require the operator's release marker so the old stop-first deployment fails during Compose validation.

For a full maintenance release, run `python3 infrastructure/coolify/build-test-images.py` in a clean checkout of the target SHA on College. Supply the deployed public `EMHARE_OIDC_ISSUER` and `EMHARE_WEB_CLIENT_ID` if they differ from the Compose defaults. Transfer the resulting `emhare-test-<full SHA>-<service>` images privately and verify the archive checksum on Events before running `docker load`. Pause the timer, install the reviewed controller including `maintenance_rollout.py`, and invoke `check-deploy-test.sh --maintenance`. The controller allows five minutes for candidate readiness before starting recovery. Public checks continue throughout the 125-second observation after reopening. Resume the timer once the release or recovery has been verified.

For an explicitly approved longer window, set `EMHARE_MAINTENANCE_STARTUP_SECONDS` in the release unit. Zero allows the startup gates to wait until readiness. After an nginx reload, the controller allows up to 60 seconds for the public route to leave maintenance and pass both content checks. Only then does the strict 125-second observation begin. Recovery uses the same public handoff check.

Read progress with `journalctl -u emhare-deploy-test.service`. Each line of `/var/lib/emhare-rollout/<revision>.jsonl` records one live probe pair. `state.json` records the active containers. A pending batch has a recovery journal. After a failed revision, the timer can finish restoring the previous service. To retry that revision after correcting the cause, remove its matching `failed-revision` marker and start the unit. The private monitor key stays in the owner-only state directory.
