# ADR 0030. TEST service monitoring

Author: Tinashe K

## Decision

Use Grafana with the College Prometheus receiver from ADR 0010. Add Prometheus
Blackbox Exporter for HTTP readiness checks. It shares the Prometheus network
namespace and listens only on loopback. Probe the gateway, discovery and both
managed and temporary worker names from ADR 0025. A service is ready if at
least one instance returns HTTP 200 with an UP health status. Report missing
telemetry separately. A readiness check does not validate an authenticated
business transaction.

Expose Grafana only through the approved HTTPS path with its own login. Keep
credentials outside Git. Provision dashboards and the data source from files.
The monitoring project retains data independently of workload deployments.
