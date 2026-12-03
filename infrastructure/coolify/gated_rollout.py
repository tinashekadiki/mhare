"""Serial start-first Test releases on Events. Author: Tinashe K."""
import argparse
import datetime
import fcntl
import json
import os
import re
import secrets
import shlex
import subprocess
import tempfile
import threading
import time
from pathlib import Path
from urllib.parse import urlsplit, urlunsplit, quote

from rollout_probe import ADMISSIONS, BASE, Monitor, get_json

ROOT = Path(os.environ.get("EMHARE_RELEASE_CHECKOUT", Path(__file__).resolve().parents[2]))
STATE = Path("/var/lib/emhare-rollout")
NETWORK = "emhare-test-runtime"
BACKEND = "yubtiokasp9n23gfmjf48lrp"
EDGE = "y3ecssehg0f7ihh5j5xovzxi"
INGRESS = Path("/etc/nginx/conf.d/usis.conf")
PROBE_PORT = 18084
ACTIVE_PORTS = (18083, 18085)
ROUTER = "emhare-release-probe-edge"
PROBE_GATEWAY = "emhare-release-probe-gateway"
STANDBY = "emhare-release-discovery"
# Images are built before any traffic moves. Replacements themselves stay one at a time.
BUILD_PARALLELISM = int(os.environ.get("EMHARE_BUILD_PARALLELISM", "2"))


def command(*args, data=None, env=None):
    # Never print environment values, bearer tokens, or rendered Compose files.
    return subprocess.run(args, input=data, env=env, text=True, stdout=subprocess.PIPE, check=True).stdout.strip()


def docker(*args, **options):
    return command("docker", *args, **options)


def atom(path, contents, mode=0o600):
    with tempfile.NamedTemporaryFile(mode="w", dir=path.parent, delete=False) as output:
        output.write(contents)
        output.flush()
        os.fsync(output.fileno())
        os.chmod(output.name, mode)
    os.replace(output.name, path)


def inspect(name):
    return json.loads(docker("inspect", name))[0]


def inspect_image(tag):
    return json.loads(docker("image", "inspect", tag))[0]


def env_of(container):
    return dict(value.split("=", 1) for value in inspect(container)["Config"]["Env"] if "=" in value)


def started(name):
    return bool(docker("ps", "-aq", "--filter", "name=^/" + name + "$"))


def remove_helper(name):
    if started(name):
        docker("rm", "-f", name)


def run_container(name, image, environment, options=(), args=(), create_only=False):
    action = ("create",) if create_only else ("run", "-d")
    docker(*action, "--name", name, "--network", NETWORK, *options,
           *(flag for key in environment for flag in ("--env", key)), image, *args,
           env={**os.environ, **environment})


def health_options(check):
    kind, *parts = check["test"]
    cmd = shlex.join(parts) if kind == "CMD" else parts[0].replace("$$", "$")
    options = ["--health-cmd", cmd]
    for key in ("interval", "timeout", "retries", "start_period", "start_interval"):
        if key in check:
            options.extend(("--health-" + key.replace("_", "-"), str(check[key])))
    return options


def previous_container(state, service):
    if service in state["containers"]:
        return state["containers"][service]
    project = EDGE if service == "edge" else BACKEND
    names = docker("ps", "--format", "{{.Names}}", "--filter", "label=com.docker.compose.project=" + project,
                   "--filter", "label=com.docker.compose.service=" + service).splitlines()
    # Probe containers inherit the original image's Compose labels on Coolify.
    originals = [name for name in names if not name.startswith(("emhare-release-", "emhare-roll-"))]
    if len(originals) != 1:
        raise RuntimeError("Expected exactly one active instance of " + service)
    return originals[0]


def replace_one(host, service):
    host.check_live()
    try:
        host.stage(service)
        host.wait_standby()
        host.verify_candidate()
        host.check_live()
        host.promote()
        host.wait_serving()
        host.check_live()
        host.drain_previous()
        host.observe()
        host.check_live()
    except BaseException:
        host.restore()
        raise
    host.finish()


def active_port():
    matches = re.findall(r"upstream emhare_release_edge\s*\{\s*server 127\.0\.0\.1:(\d+)", INGRESS.read_text())
    if len(matches) != 1 or int(matches[0]) not in ACTIVE_PORTS:
        raise RuntimeError("Unknown eMhare Test ingress configuration")
    return int(matches[0])


def ingress(port, token, maintenance=False):
    old = INGRESS.read_text()
    # Only the existing eMhare location is changed. nginx reload drains its old workers.
    marker = "# eMhare gated rollout\n"
    config = re.sub(r"upstream emhare_release_edge\s*\{\s*server 127\.0\.0\.1:\d+",
                    f"upstream emhare_release_edge {{ server 127.0.0.1:{port}", old, count=1)
    if marker not in config:
        if config.count("proxy_pass http://emhare_release_edge;") != 1:
            raise RuntimeError("Expected a single eMhare reverse proxy location")
        config = config.replace("proxy_pass http://emhare_release_edge;", "proxy_pass http://$emhare_release_target;")
        config = (marker + "map $http_x_emhare_rollout $emhare_release_target {\n"
                  + f"    default emhare_release_edge;\n    ~^{token}$ 127.0.0.1:{PROBE_PORT};\n}}\n" + config)
    proxy = "proxy_pass http://$emhare_release_target;"
    pause = 'add_header Retry-After 30 always; return 503 "eMhare TEST is updating. Please retry shortly."; # eMhare maintenance\n'
    config = config.replace(pause, "")
    if maintenance:
        if config.count(proxy) != 1:
            raise RuntimeError("Expected a single eMhare proxy location for maintenance")
        config = config.replace(proxy, pause + proxy)
    if config == old:
        return
    mode = INGRESS.stat().st_mode & 0o777
    atom(INGRESS, config, mode)
    try:
        command("nginx", "-t")
        command("systemctl", "reload", "nginx")
    except BaseException:
        atom(INGRESS, old, mode)
        command("nginx", "-t")
        command("systemctl", "reload", "nginx")
        raise


def selected_services(paths, services, compose_changes=None):
    all_backends = set(services) - {"edge"}
    selected = set()
    for path in paths:
        if compose_changes is not None and path in compose_changes:
            selected.update(compose_changes[path])
            continue
        if path == "pom.xml" or path.startswith("libraries/") or path in {
            "docker-compose.coolify.backend.yml", "infrastructure/coolify/backend.Dockerfile"
        }:
            selected.update(all_backends)
        if path.startswith("services/") and ("/src/main/" in path or path.endswith("/pom.xml")):
            service = path.split("/")[1]
            if service in all_backends:
                selected.add(service)
        if path.startswith(("apps/", "packages/")) or path in {
            "package.json", "package-lock.json", "docker-compose.coolify.edge.yml",
            "infrastructure/coolify/nginx.conf", "infrastructure/coolify/edge.Dockerfile",
        }:
            selected.add("edge")
    return sorted(selected, key=lambda s: (s == "edge", s == "api-gateway", s))


def edge_gateway_template(template, gateway):
    # Existing images have a literal gateway. New images use nginx envsubst.
    pattern = r"set \$gateway (?:api-gateway:8080|\$\{EMHARE_GATEWAY_AUTHORITY\});"
    rendered, matches = re.subn(pattern, lambda _: f"set $gateway {gateway}:8080;", template)
    if matches != 1:
        raise RuntimeError("Expected the mounted gateway in the edge template")
    return rendered


class Release:
    def __init__(self, revision, state):
        self.revision, self.state = revision, state
        self.monitor = Monitor()
        self.candidate_monitor = Monitor()
        self.failure = None
        self.stop = threading.Event()
        self.journal = None
        self.monitor_lock = threading.Lock()
        self.token = (STATE / "canary-header").read_text().strip()
        self.gateway = previous_container(state, "api-gateway")
        self.edge = previous_container(state, "edge")
        self.registry_url = self.runtime("api-gateway")["EUREKA_DEFAULT_ZONE"]
        self.registry = urlsplit(self.registry_url)
        self.evidence = STATE / (revision + ".jsonl")
        self.images = {}

    def sample(self):
        with self.monitor_lock:
            try:
                result = self.monitor.verify()
            except Exception as error:
                self.failure = type(error).__name__ + ": " + str(error)
                result = {"error": self.failure}
            result["time"] = datetime.datetime.now(datetime.timezone.utc).isoformat()
            with self.evidence.open("a") as output:
                output.write(json.dumps(result) + "\n")

    def watch(self):
        while not self.stop.is_set():
            self.sample()
            self.stop.wait(3)

    def check_live(self):
        self.sample()
        if self.failure:
            raise RuntimeError("Live acceptance check failed: " + self.failure)

    def wait(self, description, condition, timeout=480):
        deadline = time.monotonic() + timeout
        while time.monotonic() < deadline:
            if self.failure:
                raise RuntimeError(self.failure)
            if condition():
                return
            time.sleep(3)
        raise TimeoutError(description)

    def registry_request(self, path, registry=None, method="GET"):
        # Credentials already belong to the gateway. Expand them only in that container.
        remote = registry or self.registry.hostname
        script = '''base=${EUREKA_DEFAULT_ZONE%/}; auth=${base#*://}; auth=${auth%@*};
          curl -fsS --max-time 8 -H 'Accept: application/json' -X "$1" "http://$auth@$2:8761/eureka/$3"'''
        return docker("exec", self.gateway, "sh", "-c", script, "registry", method, remote, path)

    def registered(self, name, registry=None):
        raw = json.loads(self.registry_request("apps", registry))["applications"].get("application", [])
        app = next((app for app in raw if app["name"].lower() == name), {})
        return app.get("instance", [])

    def status(self, name, registry=None):
        return next((r["status"] for r in self.registered(self.journal["service"], registry)
                     if r["instanceId"] == name), None)

    def local_ready(self, name, port):
        return subprocess.run(["docker", "exec", name, "curl", "-fsS", "--max-time", "4",
                               f"http://127.0.0.1:{port}/actuator/health/readiness"],
                              capture_output=True).stdout.strip().startswith(b'{"status":"UP"')

    def stage(self, service):
        old = previous_container(self.state, service)
        name = f"emhare-roll-{service}-{self.revision[:12]}"
        old_port = active_port()
        self.journal = dict(service=service, old=old, name=name, registrar=name + "-registry",
                            old_port=old_port, new_port=next(p for p in ACTIVE_PORTS if p != old_port),
                            edge_old=self.edge, gateway_old=self.gateway, revision=self.revision)
        self.save_journal()
        self.check_headroom()
        image = self.images.get(service) or self.build([service])[service]
        self.check_live()
        if service == "edge":
            self.make_edge(name, image, self.gateway, self.journal["new_port"])
            return
        definition = self.definition(service)
        environment = definition["environment"]
        port = environment["SERVER_PORT"]
        old_ip = inspect(old)["NetworkSettings"]["Networks"][NETWORK]["IPAddress"]
        old_records = [r for r in self.registered(service) if r["ipAddr"] == old_ip and r["status"] == "UP"]
        if len(old_records) != 1:
            raise RuntimeError("Previous service registration is ambiguous: " + service)
        self.journal.update(port=port, old_id=old_records[0]["instanceId"])
        self.save_journal()
        self.set_registrar(False, initial=True)
        authority = self.registry.netloc.rsplit("@", 1)[0]
        environment.update(EUREKA_DEFAULT_ZONE=urlunsplit(("http", authority + "@" + self.journal["registrar"] + ":8761",
                                                           "/eureka/", "", "")), EUREKA_INSTANCE_INSTANCE_ID=name)
        run_container(name, image, environment, ["--restart", "unless-stopped", *health_options(definition["healthcheck"])],
                      ["--eureka.instance.instance-id=" + name])

    def save_journal(self):
        atom(STATE / "pending.json", json.dumps(self.journal))

    def compose(self, service, *args, manifest=None, parallel=1):
        resource = "edge" if service == "edge" else "backend"
        project = EDGE if service == "edge" else BACKEND
        return command("docker", "compose", "--parallel", str(parallel), "-p", "emhare-release-build",
                       "--env-file", f"/data/coolify/applications/{project}/.env",
                       "--project-directory", str(ROOT), "-f", "-" if manifest is not None else
                       str(ROOT / f"docker-compose.coolify.{resource}.yml"), *args,
                       data=manifest, env={**os.environ, "EMHARE_GATED_RELEASE": "host-controller"})

    @staticmethod
    def check_headroom():
        if Path("/proc/meminfo").exists():
            memory = Path("/proc/meminfo").read_text()
            available = int(re.search(r"^MemAvailable:\s+(\d+)", memory, re.M).group(1))
            if available < 1500 * 1024:
                raise RuntimeError("Insufficient headroom for a replacement and its probe gateway")

    def build(self, services):
        # Backend images share one compiled copy of the libraries, so they build side by side.
        self.check_headroom()
        backends = [service for service in services if service != "edge"]
        if backends:
            self.compose(backends[0], "build", *backends, parallel=BUILD_PARALLELISM)
        if "edge" in services:
            self.compose("edge", "build", "edge")
        images = {service: docker("image", "inspect", "-f", "{{.Id}}", "emhare-release-build-" + service)
                  for service in services}
        self.images.update(images)
        return images

    def use_prebuilt(self, services):
        images = {}
        for service in services:
            tag = f"emhare-test-{self.revision}-{service}:latest"
            image = inspect_image(tag)
            expected = {"org.opencontainers.image.revision": self.revision, "zw.ac.uz.emhare.service": service}
            if service == "edge":
                settings = self.definition(service)["build"]["args"]
                expected.update({"zw.ac.uz.emhare.oidc-issuer": settings["EMHARE_OIDC_ISSUER"],
                                 "zw.ac.uz.emhare.web-client-id": settings["EMHARE_WEB_CLIENT_ID"]})
            labels = image["Config"].get("Labels") or {}
            if any(labels.get(key) != value for key, value in expected.items()):
                raise ValueError("Prebuilt image metadata does not match the Test release: " + tag)
            images[service] = image["Id"]
        self.images.update(images)
        return images

    def definition(self, service):
        return json.loads(self.compose(service, "config", "--format", "json"))["services"][service]

    def runtime(self, service):
        return self.definition(service)["environment"]

    def set_registrar(self, active, initial=False):
        j = self.journal
        folder = STATE / j["registrar"]
        folder.mkdir(mode=0o755, exist_ok=True)
        write_host = self.registry.hostname if active else STANDBY
        config = ('events {}\nhttp { resolver 127.0.0.11 valid=5s ipv6=off; access_log off; '
                  + 'map $request_method $target { GET ' + self.registry.hostname + '; default ' + write_host
                  + '; } server { listen 8761; location / { proxy_pass http://$target:8761; } } }\n')
        atom(folder / "nginx.conf", config, 0o644)
        if initial:
            run_container(j["registrar"], inspect(self.edge)["Image"], {},
                          ["--restart", "unless-stopped", "-v", f"{folder}:/etc/emhare:ro,z", "--entrypoint", "nginx"],
                          ["-c", "/etc/emhare/nginx.conf", "-g", "daemon off;"])
        else:
            docker("exec", j["registrar"], "nginx", "-c", "/etc/emhare/nginx.conf", "-s", "reload")

    def make_edge(self, name, image, gateway, host_port):
        # Use the template from the selected image, preserving that release's assets and proxy rules.
        template = docker("run", "--rm", "--entrypoint", "cat", image, "/etc/nginx/templates/default.conf.template")
        template = edge_gateway_template(template, gateway)
        folder = STATE / name
        folder.mkdir(mode=0o755, exist_ok=True)
        atom(folder / "default.conf.template", template, 0o644)
        definition = self.definition("edge")
        run_container(name, image, definition["environment"], ["--restart", "unless-stopped", *health_options(definition["healthcheck"]),
                      "-p", f"127.0.0.1:{host_port}:80",
                      "-v", f"{folder}/default.conf.template:/etc/nginx/templates/default.conf.template:ro,z"])

    def wait_standby(self):
        j = self.journal
        if j["service"] == "edge":
            return
        self.wait("Candidate readiness", lambda: self.local_ready(j["name"], j["port"]))
        self.wait("Exact standby Eureka registration", lambda: self.status(j["name"], STANDBY) == "UP")
        if self.status(j["name"]) is not None:
            raise RuntimeError("Candidate appeared in live discovery before acceptance")

    def verify_candidate(self):
        j = self.journal
        remove_helper(ROUTER)
        remove_helper(PROBE_GATEWAY)
        name, service = j["name"], j["service"]
        if service == "edge":
            folder = STATE / ROUTER
            folder.mkdir(mode=0o755, exist_ok=True)
            atom(folder / "edge-probe.conf", "events {} http { server { listen 80; location / { "
                 + f"proxy_pass http://{name}:80; proxy_set_header Host $http_host; }} }} }}", 0o644)
            run_container(ROUTER, inspect(name)["Image"], {},
                          ["-p", f"127.0.0.1:{PROBE_PORT}:80", "-v", f"{folder}:/etc/emhare:ro,z",
                           "--entrypoint", "nginx"], ["-c", "/etc/emhare/edge-probe.conf", "-g", "daemon off;"])
        elif service == "api-gateway":
            self.make_edge(ROUTER, inspect(self.edge)["Image"], name, PROBE_PORT)
        else:
            # The probe gateway uses the real route definitions and current discovery for siblings.
            # The exact candidate gets both a routed readiness request and its ordinary API traffic.
            config = (ROOT / "services/api-gateway/src/main/resources/application.yml").read_text()
            uri = "uri: lb://" + service + "\n"
            if config.count(uri) != 1:
                raise RuntimeError("Missing gateway service route: " + service)
            upstream = f"http://{name}:{j['port']}"
            config = config.replace(uri, "uri: " + upstream + "\n")
            config = config.replace("          routes:\n", "          routes:\n"
                + "            - id: release-candidate-readiness\n              uri: " + upstream
                + "\n              predicates:\n                - Path=/api/admissions/applications/start-options\n"
                + "                - Header=X-Emhare-Readiness, check\n              filters:\n"
                + "                - SetPath=/actuator/health/readiness\n", 1)
            path = STATE / "probe-gateway.yml"
            atom(path, config, 0o644)
            environment = self.runtime("api-gateway")
            environment.update(EUREKA_CLIENT_REGISTER_WITH_EUREKA="false",
                               SPRING_CONFIG_ADDITIONAL_LOCATION="file:/app/probe.yml")
            run_container(PROBE_GATEWAY, inspect(self.gateway)["Image"], environment,
                          ["-v", f"{path}:/app/probe.yml:ro,z"], ["--eureka.client.register-with-eureka=false"])
            self.wait("Probe gateway readiness", lambda: self.local_ready(PROBE_GATEWAY, "8080"))
            self.make_edge(ROUTER, inspect(self.edge)["Image"], PROBE_GATEWAY, PROBE_PORT)
        headers = {"X-Emhare-Rollout": self.token}
        def candidate_answers():
            try:
                if service not in {"edge", "api-gateway"}:
                    health = get_json(BASE + ADMISSIONS, {**headers, **self.candidate_monitor.bearer(), "X-Emhare-Readiness": "check"})
                    if health.get("status") != "UP":
                        return False
                self.candidate_monitor.verify(BASE, headers)
                return True
            except (OSError, ValueError, KeyError):
                return False
        self.wait("Public candidate gateway and signed-in Admissions", candidate_answers, 180)

    def promote(self):
        j = self.journal
        if j["service"] != "edge":
            self.set_registrar(True)
        if j["service"] == "api-gateway":
            self.make_edge(j["name"] + "-edge", inspect(self.edge)["Image"], j["name"], j["new_port"])
        if j["service"] in {"edge", "api-gateway"}:
            if j["service"] == "api-gateway":
                self.wait_serving()
            # Prove the exact final edge/gateway pairing before the public handoff.
            self.candidate_monitor.verify("http://127.0.0.1:" + str(j["new_port"]) + "/mhare")
            ingress(j["new_port"], self.token)

    def wait_serving(self):
        j = self.journal
        if j["service"] != "edge":
            self.wait("Candidate UP in live Eureka", lambda: self.status(j["name"]) == "UP")

    def set_status(self, instance, status):
        path = "apps/" + quote(self.journal["service"].upper()) + "/" + quote(instance, safe="") + "/status?value=" + status
        self.registry_request(path, method="PUT")

    def drain_previous(self):
        if "old_id" in self.journal:
            self.journal["previous_draining"] = True
            self.save_journal()
            self.set_status(self.journal["old_id"], "OUT_OF_SERVICE")

    def observe(self):
        # Eureka server response caching, client refresh and gateway load-balancer caching overlap.
        deadline = time.monotonic() + 125
        while time.monotonic() < deadline:
            if self.failure:
                raise RuntimeError(self.failure)
            time.sleep(1)

    def restore(self):
        j = self.journal
        if not j:
            return
        # Reverse traffic first. Preserve both instances when restoration cannot be confirmed.
        if j["service"] in {"edge", "api-gateway"} and active_port() != j["old_port"]:
            ingress(j["old_port"], self.token)
        if j.get("previous_draining"):
            path = "apps/" + quote(j["service"].upper()) + "/" + quote(j["old_id"], safe="") + "/status?value=UP"
            self.registry_request(path, method="DELETE")
            if not self.local_ready(j["old"], j["port"]):
                raise RuntimeError("Previous process is not ready; retaining both instances")
            deadline = time.monotonic() + 90
            while self.status(j["old_id"]) != "UP":
                if time.monotonic() >= deadline:
                    raise RuntimeError("Previous instance has not reappeared in discovery; retaining both instances")
                time.sleep(2)
        if j["service"] != "edge" and started(j["registrar"]) and self.status(j["name"]) is not None:
            self.set_status(j["name"], "OUT_OF_SERVICE")
            self.set_registrar(False)
            time.sleep(125)
        with self.monitor_lock:
            self.monitor.verify()
        for name in (ROUTER, PROBE_GATEWAY, j["name"] + "-edge", j["name"], j["registrar"]):
            remove_helper(name)
        (STATE / "pending.json").unlink(missing_ok=True)
        self.journal = None

    def finish(self):
        j = self.journal
        self.state["containers"][j["service"]] = j["name"]
        if j["service"] == "api-gateway":
            self.state["containers"]["edge"] = j["name"] + "-edge"
        self.state["completed"][j["service"]] = self.revision
        atom(STATE / "state.json", json.dumps(self.state))
        self.retire_previous()
        self.gateway = previous_container(self.state, "api-gateway")
        self.edge = previous_container(self.state, "edge")
        self.journal = None

    def retire_previous(self):
        j = self.journal
        for name in (ROUTER, PROBE_GATEWAY):
            remove_helper(name)
        docker("stop", j["old"])
        if j["old"].startswith("emhare-roll-") and started(j["old"] + "-registry"):
            docker("stop", j["old"] + "-registry")
        if j["service"] == "api-gateway":
            docker("stop", j["edge_old"])
        (STATE / "pending.json").unlink(missing_ok=True)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--bootstrap-base", help="Verified deployed commit on initial ownership transfer")
    parser.add_argument("--service", action="append", default=[], help="Also rehearse this service")
    parser.add_argument("--recover-only", action="store_true", help="Restore a pending batch without continuing deployment")
    parser.add_argument("--prebuilt", action="store_true", help="Use locally imported College images for this revision")
    parser.add_argument("--maintenance", action="store_true", help="Coordinated full-fleet TEST restart from prebuilt images")
    args = parser.parse_args()
    STATE.mkdir(mode=0o700, exist_ok=True)
    with (STATE / "lock").open("a") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        revision = command("git", "-C", str(ROOT), "rev-parse", "HEAD")
        remote = command("git", "-C", str(ROOT), "ls-remote", "origin", "refs/heads/deploy-test").split()[0]
        if remote != revision or command("git", "-C", str(ROOT), "status", "--porcelain", "--untracked-files=no"):
            raise RuntimeError("A clean checkout of the current deploy-test revision is required")
        state_path = STATE / "state.json"
        state = json.loads(state_path.read_text()) if state_path.exists() else {
            "base": args.bootstrap_base, "containers": {}, "completed": {}}
        if not state["base"] or not re.fullmatch("[a-f0-9]{40}", state["base"]):
            raise RuntimeError("Supply the verified 40-character deployed base")
        command("git", "-C", str(ROOT), "merge-base", "--is-ancestor", state["base"], revision)
        key_path = STATE / "canary-header"
        if not key_path.exists():
            atom(key_path, secrets.token_hex(32))
        release = Release(revision, state)
        pending = STATE / "pending.json"
        if pending.exists():
            release.journal = json.loads(pending.read_text())
            if state["containers"].get(release.journal["service"]) == release.journal["name"]:
                release.retire_previous()
                release.journal = None
            else:
                release.restore()
        maintenance_journal = STATE / "maintenance.json"
        if maintenance_journal.exists():
            from maintenance_rollout import Maintenance
            Maintenance(release, json.loads(maintenance_journal.read_text())).recover()
        release.check_live()
        if args.recover_only:
            return
        service_names = json.loads(release.compose("api-gateway", "config", "--format", "json"))["services"]
        paths = command("git", "-C", str(ROOT), "diff", "--name-only", state["base"], revision).splitlines()
        compose_changes = {}
        for kind, exemplar in (("backend", "api-gateway"), ("edge", "edge")):
            filename = f"docker-compose.coolify.{kind}.yml"
            if filename in paths:
                baseline = command("git", "-C", str(ROOT), "show", state["base"] + ":" + filename)
                before = json.loads(release.compose(exemplar, "config", "--format", "json", manifest=baseline))["services"]
                after = json.loads(release.compose(exemplar, "config", "--format", "json"))["services"]
                if before.keys() != after.keys():
                    raise RuntimeError("Reconcile added or removed Test services before transferring traffic")
                compose_changes[filename] = {service for service in after if before[service] != after[service]}
        services = selected_services(paths, service_names, compose_changes)
        missing_health = {service for service, name in state["containers"].items()
                          if not inspect(name)["Config"].get("Healthcheck")}
        if "api-gateway" in set(services) | missing_health:
            missing_health.discard("edge")  # A gateway replacement supplies a new edge too.
        services = sorted(set(services) | missing_health, key=lambda s: (s == "edge", s == "api-gateway", s))
        for service in args.service:
            if service not in {*service_names, "edge"}:
                raise ValueError("Unknown service " + service)
            if service not in services:
                services.append(service)
        todo = [service for service in services if state["completed"].get(service) != revision]
        if args.maintenance and todo:
            from maintenance_rollout import Maintenance, run_maintenance
            fleet = sorted({*service_names, "edge"})
            release.use_prebuilt(fleet)
            run_maintenance(Maintenance.plan(release, fleet))
            print("Verified release " + revision, flush=True)
            return
        thread = threading.Thread(target=release.watch, daemon=True)
        thread.start()
        try:
            if todo:
                if args.prebuilt:
                    print("Checking prebuilt images for " + ", ".join(todo), flush=True)
                    release.use_prebuilt(todo)
                else:
                    print("Building " + ", ".join(todo), flush=True)
                    release.build(todo)
                ingress(active_port(), release.token)
                discovery = docker("ps", "-q", "--filter", "network=" + NETWORK, "--filter", "name=discovery-server").splitlines()
                if len(discovery) != 1:
                    raise RuntimeError("Expected one foundation registry")
                if not started(STANDBY):
                    live = inspect(discovery[0])
                    environment = env_of(discovery[0])
                    environment.update(EUREKA_REGISTER_WITH_SERVER="false", EUREKA_FETCH_REGISTRY="false",
                                       EUREKA_PEER_DEFAULT_ZONE="http://localhost:8761/eureka/")
                    run_container(STANDBY, live["Image"], {k:v for k,v in environment.items() if k.startswith(("EUREKA_", "JAVA_TOOL_OPTIONS", "SERVER_PORT"))},
                                  ["--restart", "unless-stopped"])
                release.wait("Private registry readiness", lambda: release.local_ready(STANDBY, "8761"))
            for service in todo:
                print("Staging " + service, flush=True)
                replace_one(release, service)
                print("Verified " + service, flush=True)
            release.check_live()
            state["base"] = revision
            atom(state_path, json.dumps(state))
            remove_helper(STANDBY)
        finally:
            release.stop.set()
            thread.join()
        print("Verified release " + revision, flush=True)


if __name__ == "__main__":
    main()
