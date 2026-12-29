"""Look up a TEST support reference across local Docker logs. Author: Tinashe K."""
import argparse
from collections import defaultdict
from datetime import datetime
import json
import re
import subprocess
import sys

EVENTS = {"http.request", "http.dependency", "messaging.delivery", "messaging.outbox",
          "background.job", "notification.delivery"}
REFERENCES = ("correlationId", "eventId", "jobId")
FIELDS = (*REFERENCES, "service", "instance", "revision", "event", "method", "route", "area",
          "status", "durationMs", "durationSeconds", "upstreamStatus", "upstreamSeconds",
          "errorType", "causeType", "origin", "dependency", "operation", "outcome",
          "queue", "eventType", "failedAttempts", "attempt", "level")


def support_timeline(lines, reference):
    """Join request, job and event IDs without printing free text from logs."""
    records = []
    index = defaultdict(list)
    for line in lines:
        try:
            raw = json.loads(line)
        except ValueError:
            continue
        if not isinstance(raw, dict) or raw.get("event") not in EVENTS:
            continue
        row = {key: raw[key] for key in FIELDS if isinstance(raw.get(key), (str, int, float))}
        row["timestamp"] = raw.get("@timestamp") or raw.get("timestamp", "")
        for key in REFERENCES:
            if row.get(key):
                index[row[key]].append(len(records))
        records.append(row)
    found = set()
    pending = [reference]
    while pending:
        for position in index.pop(pending.pop(), []):
            found.add(position)
            pending.extend(records[position][key] for key in REFERENCES if key in records[position])

    def order(row):
        try:
            return (datetime.fromisoformat(row["timestamp"].replace("Z", "+00:00")).timestamp(), "")
        except (ValueError, AttributeError):
            return (0, str(row["timestamp"]))
    return sorted((records[i] for i in sorted(found)), key=order)


def docker_logs(since):
    containers = subprocess.check_output(
        ["docker", "ps", "--filter", "label=zw.ac.uz.emhare.service", "--format", "{{.ID}}"],
        text=True).splitlines()
    if not containers:
        sys.exit("No labelled eMhare containers on this host.")
    for container in containers:
        with subprocess.Popen(["docker", "logs", "--since", since, container],
                              stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                              text=True, errors="replace") as process:
            yield from process.stdout
            if process.wait():
                sys.exit("Incomplete log read. Check for a deployment in progress and retry.")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("reference")
    parser.add_argument("--since", default="30m", help="Docker log lookback, for example 2h")
    args = parser.parse_args()
    if not re.fullmatch(r"[A-Za-z0-9._-]{1,100}", args.reference):
        parser.error("Enter just the support reference, job ID or event ID.")
    timeline = support_timeline(docker_logs(args.since), args.reference)
    if not timeline:
        sys.exit("No matching events on this host in the retained interval.")
    for record in timeline:
        print(json.dumps(record, ensure_ascii=True))
