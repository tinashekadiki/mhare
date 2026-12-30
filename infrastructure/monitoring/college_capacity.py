"""College TEST telemetry and conservative Docker maintenance. Author: Tinashe K"""
import argparse
import http.client
import ipaddress
import json
import os
from pathlib import Path
import re
import subprocess
import time

WORKERS = (
    "academic-setup-service", "accommodation-service", "admissions-service",
    "assessment-results-service", "communications-service", "core-identity-service",
    "dining-service", "documents-reporting-service", "exams-timetabling-service",
    "finance-service", "notifications-service", "student-records-service",
)
REVISION = re.compile("[0-9a-f]{40}")


def docker(*args):
    return subprocess.check_output(["docker", *args], text=True, timeout=480).strip()


def readings(disk):
    available = disk.f_bavail * disk.f_frsize
    used = (disk.f_blocks - disk.f_bfree) * disk.f_frsize
    return available, 100 * used / (used + available)


def payload():
    timestamp = str(time.time_ns())
    metrics = {}

    def record(name, value, mount=None):
        point = dict(timeUnixNano=timestamp, asDouble=value)
        if mount:
            point["attributes"] = [dict(key="mountpoint", value=dict(stringValue=mount))]
        metrics.setdefault(name, []).append(point)

    for mount in ("/home", "/var", "/"):
        if not os.path.ismount(mount):
            raise RuntimeError("Missing expected filesystem " + mount)
        available, percent = readings(os.statvfs(mount))
        record("college_filesystem_available_bytes", available, mount)
        record("college_filesystem_used_percent", percent, mount)
    memory = {line.split(":")[0]: int(line.split()[1]) * 1024
              for line in Path("/proc/meminfo").read_text().splitlines()
              if line.startswith(("MemTotal:", "MemAvailable:"))}
    record("college_memory_available_bytes", memory["MemAvailable"])
    record("college_memory_total_bytes", memory["MemTotal"])
    gauges = [dict(name=name, gauge=dict(dataPoints=points)) for name, points in metrics.items()]
    resource = dict(attributes=[dict(key="service.name", value=dict(stringValue="college-host"))])
    return json.dumps(dict(resourceMetrics=[dict(resource=resource, scopeMetrics=[dict(metrics=gauges)])]))


def publish():
    address = ipaddress.IPv4Address(docker(
        "inspect", "-f", '{{(index .NetworkSettings.Networks "emhare-college-runtime").IPAddress}}',
        "emhare-telemetry-emhare-metrics-1"))
    if not address.is_private:
        raise ValueError("Expected private metrics address")
    client = http.client.HTTPConnection(str(address), 9090, timeout=6)
    try:
        client.request("POST", "/api/v1/otlp/v1/metrics", payload(), {"Content-Type": "application/json"})
        response = client.getresponse()
        if response.status != 200 or json.loads(response.read() or b"{}").get("partialSuccess", {}).get("rejectedDataPoints"):
            raise RuntimeError(f"Telemetry refused (HTTP {response.status})")
    finally:
        client.close()


def sql(query):
    return docker("exec", "-e", "PGOPTIONS=-c default_transaction_read_only=on -c statement_timeout=10000",
                  "coolify-db", "sh", "-c",
                  'exec psql -XAtw -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c "$1"',
                  "sh", query)


def busy():
    return sql("select count(*) from application_deployment_queues where status in ('queued','in_progress')") != "0"


def plan(active, successes, history, images, referenced, pending=frozenset()):
    protected = list(dict.fromkeys(successes))[:4]
    if len(protected) != 4 or (protected[0] != active and active not in pending):
        raise ValueError("Need current successful deployment and three previous distinct successes")
    if active not in protected:
        protected.insert(0, active)
    if any((rev, worker) not in images for rev in protected for worker in WORKERS):
        raise ValueError("Incomplete rollback set")
    # A retry may have rebuilt a previous commit. Use the most recent attempt for each tag.
    order = list(dict.fromkeys(history))
    older = set(order[max(order.index(rev) for rev in protected) + 1:])
    candidates = [key for key, digest in images.items() if key[0] in older - pending and digest not in referenced]
    return protected, sorted(candidates)


def inventory(app):
    names = {app + "_" + service: service for service in WORKERS}
    tags = {}
    for row in docker("image", "ls", "--filter", f"reference={app}_*:*", "--format", "{{.Repository}}:{{.Tag}}").splitlines():
        repo, _, revision = row.rpartition(":")
        if repo in names and REVISION.fullmatch(revision):
            tags[row] = (revision, names[repo])
    images = {}
    refs = list(tags)
    fmt = '{{.Id}}|{{index .Config.Labels "zw.ac.uz.emhare.service"}}|{{index .Config.Labels "org.opencontainers.image.revision"}}'
    for start in range(0, len(refs), 40):
        batch = refs[start:start + 40]
        results = docker("image", "inspect", "-f", fmt, *batch).splitlines()
        for tag, line in zip(batch, results, strict=True):
            digest, worker, revision = line.split("|")
            if tags[tag] == (revision, worker) and re.fullmatch("sha256:[a-f0-9]{64}", digest):
                images[tags[tag]] = digest
    containers = docker("ps", "-aq", "--no-trunc").split()
    referenced = set()
    running = set()
    for line in docker("container", "inspect", "-f", "{{.Image}}|{{.Config.Image}}|{{.State.Running}}", *containers).splitlines():
        digest, tag, live = line.split("|")
        referenced.add(digest)
        if live == "true" and tag in tags:
            if images.get(tags[tag]) != digest:
                raise ValueError("Running tag changed")
            running.add(tags[tag])
    active, = {revision for revision, _ in running}
    if len(running) != len(WORKERS):
        raise ValueError("Waiting for a complete worker fleet")
    return active, images, referenced


def deployment_history():
    rows = sql("select commit,status from application_deployment_queues where application_id='7' "
               "and pull_request_id=0 order by id desc").splitlines()
    attempts = [row.split("|") for row in rows]
    if any(status in {"queued", "in_progress"} and not REVISION.fullmatch(rev) for rev, status in attempts):
        raise ValueError("Deployment has not resolved its revision")
    return [(rev, status) for rev, status in attempts if REVISION.fullmatch(rev)]


def maintain(app, apply):
    if not re.fullmatch("[a-z0-9]{24}", app) or sql(
        f"select count(*) from applications where id=7 and uuid='{app}' and git_branch='deploy-test'"
    ) != "1":
        raise ValueError("Unconfirmed TEST worker application")
    # BuildKit maintenance waits for an idle builder. Long queues must not prevent
    # collecting old, unreferenced tags from completed worker releases.
    if apply and not busy():
        print(docker("buildx", "prune", "--builder", "default", "--force", "--max-used-space", "20GB").splitlines()[-1:])
    elif apply:
        print("Deferring builder cache while deployment active", flush=True)
    active, images, referenced = inventory(app)
    attempts = deployment_history()
    successes = [rev for rev, status in attempts if status == "finished"]
    pending = {rev for rev, status in attempts if status in {"queued", "in_progress"}}
    protected, candidates = plan(active, successes, [rev for rev, _ in attempts], images, referenced, pending)
    print("Protected 12-worker sets:", *protected, "verified images:", len(images), "eligible:", len(candidates), flush=True)
    if not apply:
        return
    removed = 0
    for revision in dict.fromkeys(rev for rev, _ in candidates):
        if deployment_history() != attempts:
            print("Deployment history changed, replan on next run")
            break
        batch = [app + "_" + worker + ":" + rev for rev, worker in candidates if rev == revision]
        actual = docker("image", "inspect", "-f", "{{.Id}}", *batch).splitlines()
        expected = [images[key] for key in candidates if key[0] == revision]
        if actual != expected:
            raise ValueError("Tag changed during cleanup")
        current = docker("container", "inspect", "-f", "{{.Image}}", *docker("ps", "-aq", "--no-trunc").split()).splitlines()
        if set(current).isdisjoint(expected):
            docker("image", "rm", "--no-prune", *batch)
            removed += len(batch)
            print("Retired", revision[:12], "tags:", len(batch), flush=True)
    print("Removed TEST worker tags:", removed)


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("operation", choices=["publish", "report", "maintain"])
    args = parser.parse_args()
    if args.operation == "publish":
        publish()
    else:
        maintain(os.environ["TEST_WORKER_APPLICATION"], args.operation == "maintain")
