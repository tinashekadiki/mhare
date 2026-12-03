"""Operator-approved full TEST restart on Events. Author: Tinashe K."""
import json
import os
import subprocess
import time
from urllib.error import HTTPError, URLError

from gated_rollout import (ACTIVE_PORTS, STATE, active_port, atom, docker, health_options, ingress,
                           previous_container, remove_helper, run_container, started)


def run_maintenance(host):
    try:
        host.prepare()
        host.enter()
        host.restart()
        host.verify_candidates()
        host.open()
        host.observe()
        host.commit()
    except BaseException:
        host.recover()
        raise
    host.retire()


def wait_until(check, deadline, description):
    while True:
        if check():
            return
        if time.monotonic() >= deadline:
            raise TimeoutError(description)
        time.sleep(3)


class Maintenance:
    def __init__(self, release, journal):
        self.release = release
        self.journal = journal
        self.old = journal["old"]
        self.new = journal["new"]
        self.backends = sorted(self.new.keys() - {"edge"})
        self.workers = sorted(self.new.keys() - {"edge", "api-gateway"})

    @classmethod
    def plan(cls, release, services):
        old_port = active_port()
        new = {s: f"emhare-full-{s}-{release.revision[:12]}" for s in services}
        if any(started(name) for name in new.values()):
            raise RuntimeError("Candidate name already exists. Reconcile its ownership before maintenance.")
        journal = {"revision": release.revision, "stage": "preparing", "old_port": old_port,
                   "new_port": next(p for p in ACTIVE_PORTS if p != old_port),
                   "old": {s: previous_container(release.state, s) for s in services}, "new": new}
        return cls(release, journal)

    def record(self, stage):
        self.journal["stage"] = stage
        atom(STATE / "maintenance.json", json.dumps(self.journal))
        print(f"{time.strftime('%Y-%m-%dT%H:%M:%S%z')} TEST maintenance: {stage}", flush=True)

    def prepare(self):
        self.record("preparing")
        previous_health = docker("inspect", "--format", "{{.State.Health.Status}}", *self.old.values()).splitlines()
        if len(previous_health) != len(self.old) or any(status != "healthy" for status in previous_health):
            raise RuntimeError("Previous TEST fleet must be healthy before entering maintenance")
        definitions = json.loads(self.release.compose("api-gateway", "config", "--format", "json"))["services"]
        for service in self.backends:
            definition = definitions[service]
            environment = dict(definition["environment"])
            options = environment.get("JAVA_TOOL_OPTIONS", "")
            if "-XX:TieredStopAtLevel=" not in options:
                environment["JAVA_TOOL_OPTIONS"] = options + " -XX:TieredStopAtLevel=1"
            name = self.new[service]
            run_container(name, self.release.images[service], environment,
                          ["--restart", "unless-stopped", *health_options(definition["healthcheck"])],
                          ["--eureka.instance.instance-id=" + name], create_only=True)
        self.release.make_edge(self.new["edge"], self.release.images["edge"], self.new["api-gateway"],
                               self.journal["new_port"])
        self.release.check_live()

    def enter(self):
        seconds = int(os.environ.get("EMHARE_MAINTENANCE_STARTUP_SECONDS", "300"))
        if seconds < 0:
            raise ValueError("Startup timeout must be zero or a positive number of seconds")
        self.deadline = time.monotonic() + seconds if seconds else float("inf")
        self.record("maintenance")
        ingress(self.journal["old_port"], self.release.token, maintenance=True)

    def restart(self):
        docker("stop", "--time", "12", *(self.old[s] for s in self.workers))
        docker("start", *(self.new[s] for s in self.backends))

    def cohort_ready(self):
        names = [self.new[s] for s in self.backends]
        health = docker("inspect", "--format", "{{.State.Health.Status}}", *names).splitlines()
        if len(health) != len(names) or any(status != "healthy" for status in health):
            return False
        try:
            applications = json.loads(self.release.registry_request("apps"))["applications"].get("application", [])
        except subprocess.CalledProcessError as error:
            if error.returncode == 28:  # curl timeout while the registry shares the startup CPU
                return False
            raise
        registrations = {app["name"].lower(): {i["instanceId"] for i in app.get("instance", [])
                                                if i["status"] == "UP"} for app in applications}
        return (self.new["api-gateway"] in registrations.get("api-gateway", set())
                and all(registrations.get(s) == {self.new[s]} for s in self.workers))

    def probe(self, port):
        try:
            self.release.candidate_monitor.verify(f"http://127.0.0.1:{port}/mhare")
            return True
        except (URLError, OSError, ValueError, KeyError):
            return False

    def verify_candidates(self):
        wait_until(self.cohort_ready, self.deadline, "New TEST fleet readiness and discovery")
        wait_until(lambda: self.probe(self.journal["new_port"]), self.deadline, "New TEST gateway acceptance")

    def open(self):
        ingress(self.journal["new_port"], self.release.token)
        self.wait_public()
        self.record("observing")

    def wait_public(self):
        def routes_ready():
            try:
                self.release.monitor.verify()
                return True
            except HTTPError as error:
                error.close()
                if error.code not in (502, 503, 504):
                    raise
                return False
        wait_until(routes_ready, time.monotonic() + 60, "Public ingress handoff")

    def observe(self):
        deadline = time.monotonic() + 125
        while time.monotonic() < deadline:
            self.release.check_live()
            time.sleep(3)
        self.release.check_live()

    def commit(self):
        state = self.release.state
        updated = {**state, "base": self.journal["revision"], "containers": {**state["containers"], **self.new},
                   "completed": {**state["completed"], **dict.fromkeys(self.new, self.journal["revision"])}}
        atom(STATE / "state.json", json.dumps(updated))
        self.release.state = updated

    def retire(self):
        # The previous backends are stopped, with their images and volumes retained.
        previous = [self.old["edge"], self.old["api-gateway"]]
        previous.extend(n + "-registry" for n in self.old.values() if n.startswith("emhare-roll-") and started(n + "-registry"))
        docker("stop", "--time", "12", *previous)
        (STATE / "maintenance.json").unlink(missing_ok=True)

    def recover(self):
        if self.release.state["base"] == self.journal["revision"]:
            self.retire()
            return
        if self.journal["stage"] != "preparing":
            self.record("restoring")
            ingress(self.journal["old_port"], self.release.token, maintenance=True)
            docker("stop", "--time", "10", *(self.new[s] for s in self.backends))
            docker("start", *(self.old[s] for s in self.workers))
            # Keep recovering the serving fleet even when its cold start takes longer than a release.
            deadline = float("inf")
            def previous_ready():
                health = docker("inspect", "--format", "{{.State.Health.Status}}",
                                *(self.old[s] for s in self.backends)).splitlines()
                return len(health) == len(self.backends) and all(v == "healthy" for v in health)
            wait_until(previous_ready, deadline, "Previous TEST fleet readiness")
            wait_until(lambda: self.probe(self.journal["old_port"]), deadline, "Previous TEST gateway acceptance")
            ingress(self.journal["old_port"], self.release.token)
        self.wait_public()
        for name in self.new.values():
            remove_helper(name)
        (STATE / "maintenance.json").unlink(missing_ok=True)
        print("Restored previous TEST release", flush=True)
