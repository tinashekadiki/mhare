"""Look up a TEST support reference across local Docker logs. Author: Tinashe K."""
import argparse
from collections import defaultdict
from datetime import datetime
from itertools import chain
import json
import os
from pathlib import Path
import tempfile
import time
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


ARCHIVE = Path("/var/lib/emhare-support/history")
DAY = 24 * 3600


def diagnostic_rows(lines):
    for line in lines:
        try:
            raw = json.loads(line)
        except ValueError:
            continue
        if not isinstance(raw, dict) or not isinstance(raw.get("event"), str) or raw["event"] not in EVENTS:
            continue
        row = {key: raw[key] for key in FIELDS if isinstance(raw.get(key), (str, int, float))}
        row["timestamp"] = raw.get("@timestamp") or raw.get("timestamp", "")
        if isinstance(row["timestamp"], str) and any(row.get(key) for key in REFERENCES):
            yield row


def epoch(timestamp):
    # Some TEST hosts run Python 3.9, which needs microseconds instead of nanoseconds.
    value = re.sub(r"(\.\d{6})\d+", r"\1", timestamp.replace("Z", "+00:00"))
    try:
        return datetime.fromisoformat(value).timestamp()
    except (ValueError, OSError, OverflowError):
        return 0


def batches(root):
    return sorted((path for path in root.glob("*.jsonl") if path.stem.isdigit()),
                  key=lambda path: int(path.stem), reverse=True)


def capture(root, lines, now, limit=32 * 1024 * 1024):
    """Merge overlapping samples by event minute and keep only selected fields."""
    root.mkdir(mode=0o700, parents=True, exist_ok=True)
    groups = defaultdict(set)
    for row in diagnostic_rows(lines):
        stamp = int(epoch(row["timestamp"]))
        if 0 < stamp <= now + 60 and stamp >= now - DAY:
            groups[stamp // 60 * 60].add(json.dumps(row) + "\n")
    for minute, entries in groups.items():
        target = root / f"{minute}.jsonl"
        if target.exists():
            entries.update(target.read_text().splitlines(keepends=True))
        with tempfile.NamedTemporaryFile("w", dir=root, delete=False) as output:
            output.writelines(sorted(entries))
        os.replace(output.name, target)
    remaining = limit
    for path in batches(root):
        remaining -= path.stat().st_size
        if int(path.stem) < now - DAY or remaining < 0:
            path.unlink()


def history(root, since):
    for path in batches(root):
        if int(path.stem) + 60 <= since:
            break
        try:
            with path.open() as source:
                for line in source:
                    if epoch(json.loads(line)["timestamp"]) >= since:
                        yield line
        except FileNotFoundError:
            continue  # The collector expired the file while a lookup was in progress.


def support_timeline(lines, reference):
    """Join request, job and event IDs without printing free text from logs."""
    records = []
    index = defaultdict(list)
    seen = set()
    for row in diagnostic_rows(lines):
        identity = tuple(row.items())
        if identity in seen:
            continue
        seen.add(identity)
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

    return sorted((records[i] for i in sorted(found)), key=lambda row: (epoch(row["timestamp"]), row["timestamp"]))


def docker_logs(since):
    containers = subprocess.check_output(
        ["docker", "ps", "--filter", "label=zw.ac.uz.emhare.service", "--format", "{{.ID}}"],
        text=True).splitlines()
    if not containers:
        print("No active eMhare containers. Checking retained records only.", file=sys.stderr)
    for container in containers:
        with subprocess.Popen(["docker", "logs", "--since", since, container],
                              stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                              text=True, errors="replace") as process:
            yield from process.stdout
            if process.wait():
                print("Incomplete live log read during deployment. Retry shortly.", file=sys.stderr)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("reference", nargs="?")
    parser.add_argument("--capture", action="store_true", help="Save a bounded local support history")
    parser.add_argument("--since", default="30m", help="Lookback in seconds, minutes, hours or days")
    args = parser.parse_args()
    if args.capture:
        capture(ARCHIVE, docker_logs("3m"), int(time.time()))
        sys.exit(0)
    if not re.fullmatch(r"[A-Za-z0-9._-]{1,100}", args.reference or ""):
        parser.error("Enter just the support reference, job ID or event ID.")
    if not re.fullmatch(r"[1-9][0-9]{0,6}[smhd]", args.since):
        parser.error("Use a duration such as 30m or 2h.")
    seconds = int(args.since[:-1]) * {"s": 1, "m": 60, "h": 3600, "d": DAY}[args.since[-1]]
    lines = chain(history(ARCHIVE, time.time() - seconds), docker_logs(f"{seconds}s"))
    timeline = support_timeline(lines, args.reference)
    if not timeline:
        sys.exit("No matching events on this host in the retained interval.")
    for record in timeline:
        print(json.dumps(record, ensure_ascii=True))
