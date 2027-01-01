"""Read-only TEST release checks from outside College. Author: Tinashe K."""
import re
import subprocess
import sys
from pathlib import Path

from rollout_probe import BASE, ISSUER, PUBLIC, get_json

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]


def current(owner, revision):
    # Compare build inputs, since portal and College pushes can be independent.
    # This also catches a missed webhook on an earlier push.
    if not isinstance(revision, str) or not re.fullmatch("[0-9a-f]{40}", revision):
        return False
    paths = (HERE / f"{owner}.watch-paths").read_text().splitlines()
    return subprocess.run(["git", "diff", "--quiet", revision, "HEAD", "--", *paths], cwd=ROOT).returncode == 0


def college_current(manifest):
    workers = manifest["services"]
    expected = set(re.findall(r"^  ([a-z-]+-service):$", (ROOT / "docker-compose.coolify.college.yml").read_text(), re.M))
    if not expected or set(workers) != expected:
        return False
    revisions = set()
    for instances in workers.values():
        if not isinstance(instances, dict) or list(instances.values()) != [1]:
            return False
        revisions.update(instances)
    return len(revisions) == 1 and current("college", revisions.pop())


def problems():
    checks = [
        ("Events portals", BASE + "/release.json", lambda data: current("portals", data["portals"])),
        ("College workers", BASE + "/api/release", college_current),
        ("Public home", BASE + PUBLIC, lambda data: all(isinstance(data[k], list) for k in ("latestNews", "importantLinks"))),
        ("eGate", ISSUER + "/.well-known/openid-configuration", lambda data: data["issuer"] == ISSUER),
    ]
    failures = []
    for name, url, valid in checks:
        try:
            if not valid(get_json(url)):
                failures.append(f"{name} returned unexpected data or a pending revision")
        except (OSError, ValueError, KeyError, TypeError, AttributeError) as error:
            failures.append(f"{name} failed ({getattr(error, 'code', type(error).__name__)})")
    return failures


if __name__ == "__main__":
    failures = problems()
    if failures:
        sys.exit("\n".join(failures))
    print("TEST portal and service revisions, public home and eGate verified.")
