"""Build the full deploy-test image set on College without runtime credentials. Author: Tinashe K."""
import json
import os
from pathlib import Path
import subprocess
import time


def main():
    root = Path(__file__).resolve().parents[2]
    os.chdir(root)
    revision = subprocess.check_output(["git", "rev-parse", "HEAD"], text=True).strip()
    if subprocess.check_output(["git", "status", "--porcelain"]):
        raise SystemExit("Build from a clean release checkout")
    started = time.monotonic()
    targets = {}
    for resource in ("backend", "edge"):
        definition = subprocess.check_output([
            "docker", "compose", "--env-file", "infrastructure/coolify/compose-build.env",
            "-p", "emhare-test-" + revision, "-f", f"docker-compose.coolify.{resource}.yml",
            "build", "--print",
        ], env={**os.environ, "EMHARE_GATED_RELEASE": "build-only"})
        for service, target in json.loads(definition)["target"].items():
            target["args"]["EMHARE_SOURCE_REVISION"] = revision
            if resource == "backend":
                target["target"] = "reactor-service"
            targets[service] = target
    plan = {"target": targets, "group": {"default": {"targets": sorted(targets)}}}
    subprocess.run(["docker", "buildx", "bake", "-f", "-", "--load"],
                   input=json.dumps(plan).encode(), check=True)
    print(f"Built {len(targets)} images for {revision} in {time.monotonic() - started:.1f}s", flush=True)


if __name__ == "__main__":
    main()
