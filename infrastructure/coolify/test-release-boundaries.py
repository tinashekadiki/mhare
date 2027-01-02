"""eMhare Coolify deployment contract. Author: Tinashe K."""
import fnmatch
import json
import os
import re
import subprocess
import tempfile
import unittest
import xml.etree.ElementTree as ElementTree
from unittest.mock import Mock, patch

from gated_rollout import Release, health_options, previous_container, replace_one, selected_services
from rollout_probe import Monitor
from test_support_logs import SupportHistoryTest, SupportTimelineTest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]


METRICS_URL = "http://emhare-metrics:9090/api/v1/otlp/v1/metrics"


def render(name):
    manifest = ROOT / (f"docker-compose.coolify.{name}.yml" if name else "docker-compose.coolify.yml")
    required = ["CORE_IDENTITY_KEYCLOAK_CLIENT_SECRET", "ADMISSIONS_ACADEMIC_CLIENT_SECRET"] + re.findall(r"\$\{(\w+):\?", manifest.read_text())
    environment = {**os.environ, **dict.fromkeys(required, "fixture")}
    return json.loads(subprocess.check_output([
        "docker", "compose", "--env-file", "/dev/null", "-f", str(manifest),
        "config", "--format", "json",
    ], env=environment))


class ReleaseBoundaries(unittest.TestCase):
    def test_test_grafana_is_private_behind_authenticated_https(self):
        config = json.loads(subprocess.check_output([
            "docker", "compose", "--env-file", "/dev/null", "-f", str(ROOT / "docker-compose.coolify.metrics.yml"),
            "-f", str(ROOT / "docker-compose.coolify.grafana.yml"), "config", "--format", "json",
        ]))
        services = config["services"]
        grafana = services["emhare-grafana"]
        for service in services.values():
            self.assertFalse(service.get("ports"))
        self.assertEqual("service:emhare-metrics", services["readiness-probe"]["network_mode"])
        self.assertIn("--web.listen-address=127.0.0.1:9115", services["readiness-probe"]["command"])
        self.assertIn("--web.enable-otlp-receiver", services["emhare-metrics"]["command"])
        self.assertEqual("false", grafana["labels"]["traefik.enable"])
        route = json.loads((ROOT / "infrastructure/monitoring/emhare-grafana.yml").read_text())["http"]
        router = route["routers"]["emhare-grafana"]
        self.assertEqual(["https"], router["entryPoints"])
        # College uses priority 20000 for every path on the Coolify host.
        self.assertGreater(router["priority"], 20000)
        self.assertEqual({}, router["tls"])
        self.assertEqual("Host(`cool.dots.co.zw`) && (Path(`/emhare-grafana`) || PathPrefix(`/emhare-grafana/`))",
                         router["rule"])
        servers = route["services"][router["service"]]["loadBalancer"]["servers"]
        self.assertEqual([{"url": "http://emhare-grafana:3000"}], servers)
        settings = grafana["environment"]
        self.assertEqual("false", settings["GF_AUTH_ANONYMOUS_ENABLED"])
        self.assertEqual("false", settings["GF_USERS_ALLOW_SIGN_UP"])
        self.assertIn("GF_SECURITY_ADMIN_PASSWORD__FILE", settings)
        self.assertNotIn("GF_SECURITY_ADMIN_PASSWORD", settings)
        self.assertEqual("true", settings["GF_SECURITY_COOKIE_SECURE"])

    def test_monitoring_covers_every_college_service_and_handoff(self):
        monitoring = ROOT / "infrastructure/monitoring"
        targets = (monitoring / "prometheus.yml").read_text()
        workers = render("college")["services"]
        services = workers | render("college-foundation")["services"]
        self.assertEqual(14, len(services))
        for name, definition in services.items():
            port = definition["environment"]["SERVER_PORT"]
            hosts = ["emhare-managed-" + name, "emhare-handoff-" + name] if name in workers else [name]
            for host in hosts:
                endpoint = "/actuator/health" if name == "discovery-server" else "/actuator/health/readiness"
                self.assertIn(f"http://{host}:{port}{endpoint}", targets)
            self.assertIn("job: " + name + "}", targets)
        dashboards = [json.loads(path.read_text()) for path in sorted((monitoring / "dashboards").glob("*.json"))]
        self.assertEqual({"emhare-fleet", "emhare-service"}, {dashboard["uid"] for dashboard in dashboards})
        for dashboard in dashboards:
            queries = " ".join(target["expr"] for panel in dashboard["panels"] for target in panel["targets"])
            for metric in ["emhare:ready", "process_cpu_usage", "jvm_memory_used_bytes", "disk_free_bytes",
                           "http_server_requests_milliseconds_sum", "http_server_requests_milliseconds_count",
                           "http_server_requests_max_milliseconds", "5.."]:
                self.assertIn(metric, queries)
            self.assertNotIn("histogram_quantile", queries)
            if dashboard["uid"] == "emhare-service":
                variable = dashboard["templating"]["list"][0]
                self.assertEqual(set(services), set(variable["query"].split(",")))

    def test_staff_report_worker_is_served_as_a_javascript_module(self):
        edge = (ROOT / "infrastructure/coolify/nginx.conf").read_text()
        worker = r"location ~ ^/mhare/staff/_nuxt/[^/]+\.mjs$"
        self.assertIn(worker, edge)
        self.assertLess(edge.index(worker), edge.index("location ~ ^/mhare/(?:applicant/|staff/)?(?:_nuxt|images)/"))
        block = edge.split(worker, 1)[1].split("}", 1)[0]
        self.assertIn("default_type application/javascript;", block)
        self.assertIn("try_files $uri =404;", block)

    def test_login_address_is_replaced_at_the_loopback_edge(self):
        edge = (ROOT / "infrastructure/coolify/nginx.conf").read_text()
        self.assertIn("map $http_x_forwarded_for $emhare_client_address", edge)
        self.assertIn("proxy_set_header X-Emhare-Client-IP $emhare_client_address;", edge)
        self.assertNotIn("$http_x_emhare_client_ip", edge)

    def test_support_logging_across_the_edge_and_all_services(self):
        edge = (ROOT / "infrastructure/coolify/nginx.conf").read_text()
        self.assertIn("proxy_set_header X-Correlation-ID $request_id", edge)
        self.assertIn("add_header X-Correlation-ID $request_id always", edge)
        log_format = edge.split("log_format emhare_support", 1)[1].split(";", 1)[0]
        for forbidden in ("$request_uri", "$uri", "$args", "$http_", "$remote_addr", "$request "):
            self.assertNotIn(forbidden, log_format)
        for service in (ROOT / "services").glob("*/pom.xml"):
            self.assertIn("<artifactId>service-foundation</artifactId>", service.read_text())
            config = (service.parent / "src/main/resources/application.yml").read_text()
            self.assertTrue("emhare-service-foundation.yml" in config or "revision: ${EMHARE_SOURCE_REVISION:local}" in config)
        for entity in (ROOT / "services").glob("*/src/main/java/**/*OutboxEvent.java"):
            self.assertIn("SupportEvents.outbox", entity.read_text(), entity.name)

    def test_private_receiver_accepts_otlp_and_keeps_metrics_across_restarts(self):
        manifest = render("metrics")
        self.assertEqual("emhare-college-runtime", manifest["networks"]["default"]["name"])
        receiver = manifest["services"]["emhare-metrics"]
        self.assertFalse(receiver.get("ports"))
        self.assertIn("--web.enable-otlp-receiver", receiver["command"])
        self.assertIn("--storage.tsdb.retention.size=1GB", receiver["command"])
        self.assertIn("/-/ready", " ".join(receiver["healthcheck"]["test"]))
        self.assertEqual("/prometheus", receiver["volumes"][0]["target"])

    def test_college_workers_export_metrics_with_distinct_handoff_instances(self):
        script = (ROOT / "infrastructure/coolify/start-college-service.sh").read_text()
        services = render("college")["services"] | render("college-foundation")["services"]
        self.assertEqual(14, len(services))
        for definition in services.values():
            self.assertEqual(["/usr/local/bin/start-college-service"], definition["entrypoint"])
        self.assertIn("--entrypoint /usr/local/bin/start-college-service",
                      (ROOT / "infrastructure/coolify/college-handoff.sh").read_text())
        with tempfile.TemporaryDirectory() as directory:
            settings = Path(directory) / "service.env"
            revision_file = Path(directory) / "image-revision"
            revision_file.write_text("b" * 40 + "\n")
            script = script.replace("/app/image-revision", str(revision_file))
            fake_java = Path(directory) / "java"
            fake_java.write_text('#!/bin/sh\necho "$MANAGEMENT_OTLP_METRICS_EXPORT_URL $OTEL_RESOURCE_ATTRIBUTES"\n')
            fake_java.chmod(0o755)
            for hostname, override in [("managed", ""), ("handoff", ""), ("custom", "http://custom/v1/metrics")]:
                settings.write_text("OTEL_SDK_DISABLED=true\n" + (
                    "MANAGEMENT_OTLP_METRICS_EXPORT_URL=" + override + "\n" if override else ""))
                result = subprocess.check_output(["sh", "-c", script.replace("/run/emhare/service.env", str(settings))],
                    env={"PATH": directory + os.pathsep + os.defpath, "HOSTNAME": hostname}, text=True)
                self.assertEqual((override or METRICS_URL) + " service.instance.id=" + hostname, result.strip())

    def test_all_local_and_events_services_publish_to_the_receiver(self):
        local = json.loads(subprocess.check_output([
            "docker", "compose", "--env-file", "/dev/null", "-f", str(ROOT / "docker-compose.yml"),
            "-f", str(ROOT / "docker-compose.services.yml"), "--profile", "service-runtime",
            "config", "--format", "json", "--no-env-resolution",
        ], env={**os.environ, "CORE_IDENTITY_KEYCLOAK_CLIENT_SECRET": "fixture",
                "ADMISSIONS_ACADEMIC_CLIENT_SECRET": "fixture"}))
        combined = render("")
        for manifest in [local, combined]:
            receiver = manifest["services"]["emhare-metrics"]
            self.assertIn("--web.enable-otlp-receiver", receiver["command"])
        self.assertEqual("127.0.0.1", local["services"]["emhare-metrics"]["ports"][0]["host_ip"])
        self.assertFalse(combined["services"]["emhare-metrics"].get("ports"))
        split = render("backend")["services"] | render("foundation")["services"]
        for services in [local["services"], combined["services"], split]:
            for service in (ROOT / "services").glob("*/pom.xml"):
                environment = services[service.parent.name]["environment"]
                self.assertEqual(METRICS_URL, environment.get("MANAGEMENT_OTLP_METRICS_EXPORT_URL"))
                self.assertNotEqual("false", environment.get("MANAGEMENT_OTLP_METRICS_EXPORT_ENABLED"))

    def test_standalone_services_default_to_local_prometheus(self):
        shared = ROOT / "libraries/service-foundation/src/main/resources/emhare-service-foundation.yml"
        for service in (ROOT / "services").glob("*/pom.xml"):
            config = (service.parent / "src/main/resources/application.yml").read_text()
            if "classpath:emhare-service-foundation.yml" in config:
                config = shared.read_text()
            with self.subTest(service=service.parent.name):
                self.assertIn("url: http://127.0.0.1:19090/api/v1/otlp/v1/metrics", config)

    def test_maven_test_contexts_do_not_publish_operational_metrics(self):
        pom = ElementTree.parse(ROOT / "pom.xml")
        surefire = pom.find(".//{*}plugin[{*}artifactId='maven-surefire-plugin']")
        enabled = surefire.findtext("{*}configuration/{*}systemPropertyVariables/{*}management.otlp.metrics.export.enabled")
        self.assertEqual("false", enabled)

    def test_college_deploy_requires_start_first_handoff_and_safe_drain(self):
        script = ROOT / "infrastructure/coolify/college-handoff.sh"
        services = render("college")["services"]
        project = "kflr1h6n506qiqw8z1562ksq"
        with tempfile.TemporaryDirectory() as work:
            path = Path(work)
            revision = "d" * 40
            ports = {s: row["environment"]["SERVER_PORT"] for s, row in services.items()}
            (path / "docker").write_text("""#!/usr/bin/env python3
import os,sys,json,pathlib
args=sys.argv[1:]
service_ports=json.loads(os.environ["PORTS"])
project=os.environ["PROJECT"]
revision=os.environ["REVISION"]
retained=os.environ.get("RETAINED",revision)
state=pathlib.Path(os.environ["STATE"])
def record(message):
    with (state/"events").open("a") as events: print(message,file=events)
def tag(name): return project+"_"+name+":"+revision
command=args[0]
if command=="compose":
    if "--images" in args:
        for name in service_ports: print(tag(name))
    elif "build" in args:
        record("build")
        if os.environ.get("FAULT")=="build": sys.exit(12)
    else:
        assert "up" in args and "--wait" in args and "--no-build" in args
        record("start")
        if os.environ.get("FAULT")=="compose":sys.exit(14)
elif command=="ps":
    name=next((s.split("=")[-1] for s in args if "compose.service=" in s),None)
    if name: print("active-"+name)
    else:
        for service in service_ports: print("active-"+service)
elif command=="image":
    name=args[-1].split("_")[-1].split(":")[0]
    print("sha256:"+name+" "+name+" "+revision)
elif command=="run":
    assert "--publish" not in args and "--network" in args
    if "--rm" in args:
        assert args[args.index("--network")+1]=="none" and "--read-only" in args
        key = {"payment.key":"finance", "channel.key":"notification"}[args[-1]]
        assert "type=volume,src=emhare-college-"+key+"-keys,dst=/keys" in args
        sys.exit(0)
    name=args[args.index("--name")+1]
    if name=="emhare-registration-valkey":
        assert args[args.index("--network")+1]=="emhare-college-runtime"
        assert "-p" not in args and "--publish" not in args
        assert "type=volume,src=emhare-registration-secret,dst=/credential" in args
        (state/name).touch()
        record("valkey")
        sys.exit(0)
    assert ("--mount=type=volume,src=emhare-registration-secret,dst=/run/registration-secret,readonly" in args)==(name.removeprefix("emhare-handoff-") in os.environ["LIMITED_SERVICES"].split())
    if name in ("emhare-handoff-core-identity-service","emhare-handoff-communications-service"): assert "--spring.flyway.locations=classpath:db/migration,classpath:db/events-test" in args
    assert ("--mount=type=volume,src=emhare-college-finance-keys,dst=/run/payment-keys,readonly" in args)==(name=="emhare-handoff-finance-service")
    assert ("--mount=type=volume,src=emhare-college-notification-keys,dst=/run/notification-keys,readonly" in args)==(name=="emhare-handoff-notifications-service")
    # The built image itself includes Compose labels. Override both on the temporary containers.
    assert "com.docker.compose.project="+project+"-handoff" in args
    assert "com.docker.compose.service="+name in args
    assert "--cpu-shares" in args
    assert "--eureka.instance.instance-id="+name+":"+revision in args
    record("warm "+name)
    (state/name).touch()
elif command=="inspect":
    name=args[-1]
    if name=="emhare-registration-valkey":
        if not (state/name).exists(): sys.exit(1)
        print(project+" true")
    elif name.startswith("active-"):
        print("healthy "+revision)
    elif "com.docker.compose.project" in args[2]: print(project+"-handoff")
    elif ".Config.Env" in args[2]:
        print("SERVER_PORT="+service_ports[name.removeprefix("emhare-handoff-")])
    elif not (state/name).exists(): sys.exit(1)
    elif os.environ.get("FAULT")=="mixed" and name.endswith("finance-service"): print(project+" "+"f"*40+" true")
    else: print(project+" "+retained+" true")
elif command=="exec":
    if args[1]=="emhare-registration-valkey":
        if os.environ.get("FAULT")=="valkey":sys.exit(1)
        print("PONG")
    elif "cat" in args: print("MemAvailable: 15300000 kB")
    elif "sh" in args:
        if "PUT" in args or "DELETE" in args:
            target=args[-1].split("/")[2]
            record("drain "+target)
            (state/(target+".drained")).touch()
        else:
            print("<applications>")
            for service,port in service_ports.items():
                for temp in (False,True):
                    name="emhare-handoff-"+service if temp else "emhare-managed-"+service
                    if temp and not (state/name).exists():continue
                    identifier=name+":"+retained if temp else service+":"+port+":123def"
                    status="OUT_OF_SERVICE" if (state/(identifier+".drained")).exists() else "UP"
                    print("<instance>\\n<instanceId>"+identifier+"</instanceId>\\n<hostName>"+name+"</hostName>\\n<status>"+status+"</status>\\n</instance>")
            print("</applications>")
    elif "public/home" in args[-1]:
        if os.environ.get("FAULT")=="stale" and any(state.glob("*.drained")) and not (state/"retried").exists():
            (state/"retried").touch()
            sys.exit(22)
        if os.environ.get("FAULT")=="incomplete":
            print('{"latestNews":[]}')
            sys.exit(0)
        print('{"latestNews":[],"importantLinks":[]}')
    else:
        assert "127.0.0.1:"+service_ports[args[1].removeprefix("emhare-handoff-")]+"/" in args[-1]
        print('{"status":"DOWN"}' if os.environ.get("FAULT")=="readiness" else '{"status":"UP"}')
elif command=="stop":record("stop "+args[-1])
elif command=="rm":(state/args[-1]).unlink()
else:raise ValueError(command)
""")
            (path / "docker").chmod(0o755)
            (path / "sleep").write_text("#!/bin/sh\nexit 0\n")
            (path / "sleep").chmod(0o755)
            limited = [name for name, config in services.items() if any(
                item["target"]=="/run/registration-secret" and item["read_only"] for item in config["volumes"])]
            self.assertEqual({"student-records-service", "finance-service","admissions-service",
                              "assessment-results-service","documents-reporting-service","dining-service",
                              "accommodation-service","exams-timetabling-service"},set(limited))
            environment = {**os.environ,"LIMITED_SERVICES":" ".join(limited), "PATH":work+":"+os.environ["PATH"], "PORTS":json.dumps(ports),
                           "REVISION":revision,"PROJECT":project,"STATE":work}
            def run(phase, fault=""):
                return subprocess.run(["sh",str(script),phase,project], env={**environment,"FAULT":fault},
                                      timeout=120, capture_output=True, text=True)
            self.assertNotEqual(0,run("prepare","build").returncode)
            events=path/"events"
            self.assertEqual(["build"],events.read_text().splitlines())
            self.assertNotEqual(0,run("prepare","incomplete").returncode)
            self.assertEqual(["build"], events.read_text().splitlines(), "Skip even the build during an outage")
            self.assertNotIn("warm ",events.read_text())
            self.assertNotEqual(0,run("prepare","valkey").returncode)
            self.assertNotIn("warm ",events.read_text())
            self.assertNotEqual(0,run("prepare","readiness").returncode)
            self.assertNotIn("drain ",events.read_text())
            warmed=run("prepare","stale")
            self.assertTrue((path/"retried").exists())
            self.assertEqual(0,warmed.returncode,warmed.stderr)
            first=events.read_text().splitlines()
            self.assertEqual(1,first.count("valkey"))
            self.assertEqual(12,sum(e.startswith("warm ") for e in first))
            self.assertEqual(12,sum(e.startswith("drain ") for e in first))
            self.assertLess(max(i for i,e in enumerate(first) if e.startswith("warm ")),
                            min(i for i,e in enumerate(first) if e.startswith("drain ")))
            self.assertFalse(any(e.startswith("stop ") for e in first))
            # A failed drain can leave the entire previous private fleet serving TEST.
            environment.update(REVISION="e"*40, RETAINED=revision)
            self.assertNotEqual(0,run("prepare","mixed").returncode)
            recovered=run("prepare")
            self.assertEqual(0,recovered.returncode,recovered.stderr)
            self.assertIn("Resuming",recovered.stdout)
            self.assertEqual(12,sum(e.startswith("warm ") for e in events.read_text().splitlines()))
            self.assertEqual(12,sum(e.startswith("drain ") for e in events.read_text().splitlines()))
            self.assertNotIn("stop ",events.read_text())
            first=events.read_text().splitlines()
            for file in path.glob("*.drained"): file.unlink()
            self.assertNotEqual(0,run("finish","compose").returncode)
            self.assertNotIn("stop ",events.read_text())
            ready=run("finish")
            self.assertEqual(0,ready.returncode,ready.stderr)
            rest=events.read_text().splitlines()[len(first):]
            self.assertEqual("start",rest[0])
            self.assertEqual(12,sum(e.startswith("drain emhare-handoff-") for e in rest))
            self.assertEqual(12,sum(e.startswith("stop emhare-handoff-") for e in rest))
            self.assertFalse(any("stop active-" in e for e in rest))

    def test_college_health_requires_an_up_response_even_with_http_success(self):
        # Compose config escapes dollar signs for a second Compose parse.
        check = render("college")["services"]["admissions-service"]["healthcheck"]["test"][1].replace("$$", "$")
        with tempfile.TemporaryDirectory() as work:
            curl = Path(work) / "curl"
            curl.write_text('#!/bin/sh\necho "$BODY"\nexit "$EXIT"\n')
            curl.chmod(0o755)
            for body, code, expected in [('{"status":"UP"}', 0, True), ('{"status":"DOWN"}', 0, False),
                                         ('<html>offline</html>', 0, False), ('{"status":"UP"}', 22, False)]:
                result = subprocess.run(["sh", "-c", check], env=dict(os.environ, BODY=body, EXIT=str(code),
                                        PATH=work+":"+os.environ["PATH"], SERVER_PORT="8083"))
                self.assertEqual(expected, result.returncode == 0, body)

    def test_public_verification_rejects_partial_stale_or_unreachable_test(self):
        import verify_test_release as verify

        sha = "a" * 40
        old = "b" * 40
        workers = {name: {sha: 1} for name in render("college")["services"]}
        replies = {
            verify.BASE + "/release.json": {"portals": old},
            verify.BASE + "/api/release": {"services": workers},
            verify.BASE + verify.PUBLIC: {"latestNews": [], "importantLinks": []},
            verify.ISSUER + "/.well-known/openid-configuration": {"issuer": verify.ISSUER},
        }
        with patch.object(verify, "get_json", side_effect=replies.__getitem__), \
                patch.object(verify, "current", return_value=True) as current:
            self.assertEqual([], verify.problems())
            current.assert_any_call("portals", old)
            current.assert_any_call("college", sha)
            current.return_value = False
            self.assertEqual(2, len(verify.problems()))
            current.return_value = True
            workers["admissions-service"][old] = 1
            self.assertEqual(1, len(verify.problems()))
            del workers["admissions-service"]
            replies[verify.BASE + verify.PUBLIC] = {"latestNews": []}
            replies[verify.ISSUER + "/.well-known/openid-configuration"] = {"issuer": "wrong"}
            self.assertEqual(3, len(verify.problems()))
        with patch.object(verify, "get_json", side_effect=TimeoutError):
            self.assertEqual(4, len(verify.problems()))

    def test_public_verification_limits_revision_comparison_to_owner(self):
        import verify_test_release as verify

        with patch.object(verify.subprocess, "run") as run:
            self.assertFalse(verify.current("portals", "--help"))
            run.assert_not_called()
            run.return_value.returncode = 0
            self.assertTrue(verify.current("portals", "a" * 40))
            self.assertIn("apps/admin-portal/**", run.call_args.args[0])
            self.assertNotIn("services/*/src/main/**", run.call_args.args[0])
            run.return_value.returncode = 1
            self.assertFalse(verify.current("college", "b" * 40))
            self.assertIn("services/*/src/main/**", run.call_args.args[0])

    def test_events_health_includes_the_same_api_probe_as_publication(self):
        test = render("portals")["services"]["edge"]["healthcheck"]["test"]
        self.assertIn("sh /usr/local/bin/check-portal-api.sh", test[1])
        recipe = (ROOT / "infrastructure/coolify/edge.Dockerfile").read_text()
        self.assertIn("COPY infrastructure/coolify/check-portal-api.sh /usr/local/bin/check-portal-api.sh", recipe)

    def test_deploy_test_webhook_routes_only_build_inputs_to_their_owners(self):
        rules = {name: (ROOT / f"infrastructure/coolify/{name}.watch-paths").read_text().splitlines()
                 for name in ("college", "portals")}

        def owners(path):
            return {name for name, patterns in rules.items()
                    if any(fnmatch.fnmatchcase(path, pattern) for pattern in patterns)}

        for path in ("apps/admin-portal/pages/index.vue", "apps/student-portal/package.json",
                     "apps/applicant-portal/app.vue", "apps/ui-workbench/package.json",
                     "packages/portal-shell/components/DataTable.vue", "package.json", "package-lock.json",
                     "infrastructure/coolify/nginx.conf", "infrastructure/coolify/edge.Dockerfile",
                     "infrastructure/coolify/check-portal-api.sh",
                     "infrastructure/coolify/publish-portals.sh", "docker-compose.coolify.portals.yml"):
            self.assertEqual({"portals"}, owners(path), path)
        for path in ("pom.xml", "libraries/common/pom.xml", "libraries/common/src/main/java/Shared.java",
                     "services/admissions-service/pom.xml", "infrastructure/coolify/backend.Dockerfile",
                     "infrastructure/coolify/start-college-service.sh", "docker-compose.coolify.college.yml"):
            self.assertEqual({"college"}, owners(path), path)
        for service in render("college")["services"]:
            self.assertEqual({"college"}, owners(f"services/{service}/src/main/java/Service.java"))
        self.assertEqual({"college", "portals"}, owners(".dockerignore"))
        for path in ("README.md", "tests/unit/table.spec.ts", "services/core/src/test/java/Test.java",
                     "docker-compose.coolify.college-foundation.yml", "infrastructure/coolify/college.watch-paths"):
            self.assertEqual(set(), owners(path), path)

    def test_admissions_background_clients_have_credentials_in_every_runtime(self):
        expected = {"academic-setup-background", "confidential-reference-storage", "registry-ownership"}
        local_start = (ROOT / "infrastructure/dev/manage-local-process.sh").read_text()
        local_groups = re.search(r'client_credentials_group_names="(academic-setup-background[^"]*)"', local_start)
        self.assertIsNotNone(local_groups)
        self.assertEqual(expected, set(local_groups.group(1).split(",")))
        for filename in ("docker-compose.services.yml", "docker-compose.coolify.yml", "docker-compose.coolify.backend.yml"):
            with self.subTest(manifest=filename):
                groups = re.search(r"EMHARE_CLIENT_CREDENTIALS_GROUP_NAMES: (academic-setup-background[^\n]*)", (ROOT / filename).read_text())
                self.assertIsNotNone(groups)
                self.assertEqual(expected, set(groups.group(1).strip().split(",")))

    def test_events_repairs_are_scoped_to_selected_test_workers(self):
        services = render("college")["services"]
        self.assertEqual(
            {name: "classpath:db/migration,classpath:db/events-test" for name in ("academic-setup-service", "admissions-service", "communications-service", "core-identity-service")},
            {name: service["environment"]["SPRING_FLYWAY_LOCATIONS"]
             for name, service in services.items() if "SPRING_FLYWAY_LOCATIONS" in service["environment"]},
        )
        for filename in ("docker-compose.coolify.backend.yml", "docker-compose.services.yml", "docker-compose.coolify.yml"):
            self.assertNotIn("db/events-test", (ROOT / filename).read_text())

    def test_ecocash_preproduction_profile_is_used_by_both_test_workers(self):
        self.assertEqual("ecocash-uat", render("college")["services"]["finance-service"]["environment"]["SPRING_PROFILES_INCLUDE"])
        self.assertIn("--spring.profiles.include=ecocash-uat", (ROOT / "infrastructure/coolify/college-handoff.sh").read_text())

    def test_college_admissions_passes_its_required_groups_to_spring(self):
        expected_groups = "academic-setup-background,confidential-reference-storage,registry-ownership"
        services = render("college")["services"]
        self.assertEqual(
            ["--emhare.http-service-client.client-credentials.group-names=" + expected_groups],
            services["admissions-service"].get("command"),
        )
        for name, service in services.items():
            if name != "admissions-service":
                self.assertFalse(service.get("command"))
        self.assertIn('exec java -jar /app/service.jar "$@"',
                      (ROOT / "infrastructure/coolify/start-college-service.sh").read_text())

    def test_college_revision_survives_coolify_runtime_override(self):
        revision = "a" * 40
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            settings = root / "service.env"
            settings.write_text("SERVER_PORT=8080\n")
            java = root / "java"
            java.write_text('#!/bin/sh\nprintf "%s" "$EMHARE_SOURCE_REVISION"\n')
            java.chmod(0o755)
            script = (ROOT / "infrastructure/coolify/start-college-service.sh").read_text()
            script = script.replace("/run/emhare/service.env", str(settings))
            baked = root / "image-revision"
            baked.write_text(revision + "\n")
            script = script.replace("/app/image-revision", str(baked))
            for value in ("missing-coolify-commit", "stale"):
                environment = dict(PATH=f"{root}:/usr/bin:/bin", HOSTNAME="fixture",
                                   EMHARE_SOURCE_REVISION=value, EMHARE_IMAGE_REVISION="")
                self.assertEqual(revision, subprocess.check_output(["sh", "-c", script],
                                                                  env=environment, text=True))
        recipe = (ROOT / "infrastructure/coolify/backend.Dockerfile").read_text()
        self.assertIn('"$EMHARE_SOURCE_REVISION" > /app/image-revision', recipe)
        self.assertIn("chmod 0444 /app/image-revision", recipe)

    def test_native_start_uses_coolify_images_without_a_runtime_commit_variable(self):
        revision = "b" * 40
        for name in ("portals", "college"):
            with self.subTest(name=name):
                command = ["docker", "compose", "--env-file", "/dev/null", "-f",
                           str(ROOT / f"docker-compose.coolify.{name}.yml"), "config", "--format", "json"]
                environment = dict(os.environ)
                environment.pop("SOURCE_COMMIT", None)
                runtime = json.loads(subprocess.check_output(command, env=environment))
                build = json.loads(subprocess.check_output(command, env={**environment, "SOURCE_COMMIT": revision}))
                for service, definition in runtime["services"].items():
                    self.assertNotIn("image", definition)
                    self.assertEqual("missing-coolify-commit", definition["build"]["args"]["EMHARE_SOURCE_REVISION"])
                    self.assertEqual(revision, build["services"][service]["build"]["args"]["EMHARE_SOURCE_REVISION"])

    def test_events_portal_custom_build_uses_the_coolify_image_revision_before_standby(self):
        with tempfile.TemporaryDirectory() as directory:
            docker = Path(directory) / "docker"
            docker.write_text("""#!/bin/sh
case "$*" in
    *"config --no-env-resolution --images") echo "$TEST_IMAGE" ;;
    *"config --images") echo "Runtime .env is unavailable during build" >&2; exit 25 ;;
    *" build "*) echo "$*"; exit 23 ;;
    *) echo "Unexpected Docker command"; exit 24 ;;
esac
""")
            docker.chmod(0o755)
            revision = "a" * 40
            for image, valid in [(f"events_edge:{revision}", True), ("events_edge:latest", False),
                                 (f"other_edge:{revision}", False), ("events_edge:123", False)]:
                with self.subTest(image=image):
                    result = subprocess.run(
                        ["sh", str(ROOT / "infrastructure/coolify/publish-portals.sh"), "events", "--build-edge"],
                        env={**os.environ, "PATH": directory + os.pathsep + os.environ["PATH"], "TEST_IMAGE": image},
                        capture_output=True, text=True)
                    if valid:
                        self.assertEqual(23, result.returncode)
                        self.assertIn(f"build --build-arg EMHARE_SOURCE_REVISION={revision}", result.stdout)
                    else:
                        self.assertEqual(1, result.returncode)
                        self.assertIn("image tag", result.stderr)
                        self.assertEqual("", result.stdout)

    def test_events_portals_deploy_independently_and_use_the_private_relays(self):
        manifest = render("portals")
        self.assertEqual({"edge"}, set(manifest["services"]))
        edge = manifest["services"]["edge"]
        self.assertEqual("emhare-test-runtime", manifest["networks"]["default"]["name"])
        self.assertIn("emhare-test-portals", edge["networks"]["default"]["aliases"])
        self.assertEqual("infrastructure/coolify/edge.Dockerfile", edge["build"]["dockerfile"])
        self.assertIn("EMHARE_SOURCE_REVISION", edge["build"]["args"])
        self.assertEqual("emhare-college-gateway:8080", edge["environment"]["EMHARE_GATEWAY_AUTHORITY"])
        self.assertEqual("emhare-shared-link:9000", edge["environment"]["EMHARE_S3_AUTHORITY"])
        self.assertEqual([("127.0.0.1", "18085", 80)], [
            (p["host_ip"], p["published"], p["target"]) for p in edge["ports"]])
        for entry in ("/mhare/index.html", "/mhare/applicant/index.html", "/mhare/staff/index.html"):
            self.assertIn(entry, edge["healthcheck"]["test"][1])
        for relay in ("emhare-college-gateway", "emhare-shared-link"):
            self.assertIn("getent hosts " + relay, edge["healthcheck"]["test"][1])

    def test_gated_edge_can_route_both_old_and_configurable_images(self):
        from gated_rollout import edge_gateway_template
        for upstream in ("api-gateway:8080", "${EMHARE_GATEWAY_AUTHORITY}"):
            template = "set $gateway " + upstream + ";\nproxy_pass http://$gateway;"
            self.assertEqual("set $gateway candidate:8080;\nproxy_pass http://$gateway;",
                             edge_gateway_template(template, "candidate"))
        with self.assertRaises(RuntimeError):
            edge_gateway_template("proxy_pass http://unknown;", "candidate")

    def test_events_operator_exits_before_git_when_college_owns_test(self):
        script = (ROOT / "infrastructure/coolify/check-deploy-test.sh").read_text()
        with tempfile.TemporaryDirectory() as directory:
            (Path(directory) / "college-owner.json").write_text("{}")
            command = script.replace("state=/var/lib/emhare-rollout", 'state="' + directory + '"')
            result = subprocess.run(["bash", "-c", command], capture_output=True, text=True)
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertIn("College owns", result.stdout)
        unit = (ROOT / "infrastructure/coolify/emhare-deploy-test.service").read_text()
        self.assertIn("ConditionPathExists=!/var/lib/emhare-rollout/college-owner.json", unit)

    def test_college_runtime_owns_the_backends_and_only_publishes_the_loopback_gateway(self):
        backends = set(render("backend")["services"])
        services = backends | {"discovery-server"}
        manifest = ROOT / "docker-compose.coolify.college.yml"
        foundation = render("college-foundation")
        runtime = json.loads(subprocess.check_output([
            "docker", "compose", "--env-file", "/dev/null", "-f", str(manifest), "config", "--format", "json",
        ], env=os.environ))
        self.assertEqual(backends - {"api-gateway"}, set(runtime["services"]))
        self.assertEqual({"discovery-server", "api-gateway"}, set(foundation["services"]))
        self.assertEqual(services, set(runtime["services"]) | set(foundation["services"]))
        self.assertEqual("emhare-college-runtime", runtime["networks"]["default"]["name"])
        for service, definition in (runtime["services"] | foundation["services"]).items():
            mounted = definition["volumes"][0]
            self.assertTrue(mounted["read_only"])
            self.assertEqual("/var/lib/emhare-college/settings/" + service + ".env", mounted["source"])
            self.assertEqual("/run/emhare/service.env", mounted["target"])
            self.assertEqual(service, definition["build"]["args"]["SERVICE"])
            self.assertEqual("reactor-service", definition["build"]["target"])
            self.assertIn("healthcheck", definition)
            ports = definition.get("ports", [])
            if service == "api-gateway":
                self.assertEqual([("127.0.0.1", "18880", 8080)], [
                    (port["host_ip"], port["published"], port["target"]) for port in ports])
            else:
                self.assertEqual([], ports)

    def test_finance_key_is_private_and_shared_across_releases(self):
        config = render("college")
        key = config["volumes"]["payment-keys"]
        self.assertTrue(key["external"])
        workers = [name for name, service in config["services"].items()
                   for mount in service["volumes"] if mount["target"] == "/run/payment-keys" and mount["read_only"]]
        self.assertEqual(["finance-service"], workers)
        self.assertIn("src=" + key["name"] + ",dst=/run/payment-keys,readonly",
                      (ROOT / "infrastructure/coolify/college-handoff.sh").read_text())

    def test_notifications_key_is_private_and_shared_across_releases(self):
        config = render("college")
        key = config["volumes"]["notification-keys"]
        self.assertTrue(key["external"])
        workers = [name for name, service in config["services"].items()
                   for mount in service["volumes"] if mount["target"] == "/run/notification-keys" and mount["read_only"]]
        self.assertEqual(["notifications-service"], workers)
        self.assertIn("src=" + key["name"] + ",dst=/run/notification-keys,readonly",
                      (ROOT / "infrastructure/coolify/college-handoff.sh").read_text())

    def test_full_backend_build_shares_one_bounded_reactor(self):
        recipe = (ROOT / "infrastructure/coolify/backend.Dockerfile").read_text()
        reactor = recipe.split("FROM workspace AS release-reactor\n", 1)[1].split("\nFROM ", 1)[0]
        self.assertNotIn("ARG SERVICE", reactor)
        self.assertIn("mvn -T 2 ", reactor)
        self.assertIn("services/*/src/main/", reactor)
        self.assertIn("COPY --from=release-reactor /workspace/services/${SERVICE}/target/", recipe)
        self.assertEqual(recipe.count("apt-get update"), 1)

    def test_a_backend_image_only_compiles_its_service_and_required_libraries(self):
        recipe = (ROOT / "infrastructure/coolify/backend.Dockerfile").read_text()
        self.assertIn("services/*/pom.xml", recipe)
        self.assertIn("COPY services/${SERVICE}/src/main/", recipe)
        self.assertNotIn("COPY services/ services/", recipe)
        self.assertIn("-pl services/${SERVICE} package", recipe)
        self.assertNotIn("-am", recipe)

    def test_every_service_image_of_a_revision_reuses_one_library_build(self):
        recipe = (ROOT / "infrastructure/coolify/backend.Dockerfile").read_text()
        libraries = recipe.split("FROM workspace AS libraries\n", 1)[1].split("\nFROM ", 1)[0]
        self.assertNotIn("ARG SERVICE", recipe.split("FROM workspace AS build\n", 1)[0])
        self.assertIn("COPY --parents libraries/*/src/main/", libraries)
        # The compiled libraries live in the image layer, never in the shared dependency cache.
        self.assertIn("rm -rf /root/.m2/repository/zw/ac/uz/emhare", libraries)
        self.assertIn("mv /root/.m2/repository/zw/ac/uz/emhare /opt/emhare-libraries", libraries)
        self.assertIn("COPY --from=libraries /opt/emhare-libraries", recipe)
        self.assertIn("-Dmaven.repo.local.tail=/opt/emhare-libraries", recipe)
        self.assertNotIn("sharing=locked", recipe)

    def test_a_portal_edit_preserves_dependency_and_sibling_build_caches(self):
        recipe = (ROOT / "infrastructure/coolify/edge.Dockerfile").read_text()
        install, builds = recipe.split("npm ci", 1)
        self.assertNotIn("COPY apps/ apps/", install)
        for manifest in (*ROOT.glob("apps/*/package.json"), *ROOT.glob("packages/*/package.json")):
            self.assertIn(str(manifest.relative_to(ROOT)), install)
        for portal in ("admin", "applicant", "student"):
            stage = builds.split(f"FROM portal-dependencies AS {portal}-portal\n", 1)[1].split("\nFROM ", 1)[0]
            self.assertEqual(re.findall(r"^COPY apps/(\S+)/ ", stage, re.M), [f"{portal}-portal"])
            self.assertIn(f"--workspace @emhare/{portal}-portal", stage)
            self.assertIn("sharing=locked", stage)

    def test_legacy_compose_deploy_cannot_reach_the_stop_step(self):
        for kind in ("backend", "edge"):
            path = ROOT / f"docker-compose.coolify.{kind}.yml"
            env = dict.fromkeys(re.findall(r"\$\{(\w+):\?", path.read_text()), "fixture")
            env.pop("EMHARE_GATED_RELEASE", None)
            runtime = {**os.environ, **env}
            runtime.pop("EMHARE_GATED_RELEASE", None)
            result = subprocess.run(["docker", "compose", "--env-file", "/dev/null", "-f",
                                     str(path), "config", "-q"], env=runtime, capture_output=True, text=True)
            self.assertNotEqual(result.returncode, 0)
            self.assertIn("gated Test rollout", result.stderr)

    def test_independent_resources(self):
        database, foundation, backend, edge = map(render, ("database", "foundation", "backend", "edge"))
        self.assertEqual(set(database["services"]), {"postgres"})
        self.assertEqual(set(foundation["services"]), {"docling-serve", "clamav", "discovery-server"})
        self.assertEqual(set(edge["services"]), {"edge"})
        self.assertEqual(set(backend["services"]), {
            p.parent.name for p in (ROOT / "services").glob("*/pom.xml")
        } - {"discovery-server"})
        for resource in (database, foundation, backend, edge):
            network = resource["networks"]["default"]
            self.assertTrue(network["external"])
            self.assertEqual(network["name"], "emhare-test-runtime")
        self.assertTrue(database["volumes"]["postgres-data"]["external"])
        self.assertTrue(foundation["volumes"]["clamav-data"]["external"])
        self.assertNotIn("volumes", backend)
        self.assertNotIn("volumes", edge)
        for service in backend["services"].values():
            env = service["environment"]
            self.assertEqual(env["SPRING_RABBITMQ_VIRTUAL_HOST"], "emhare")
            self.assertEqual(env["RABBITMQ_HOST"], "fixture")
        for service in ("notifications-service", "communications-service", "documents-reporting-service"):
            env = backend["services"][service]["environment"]
            key = "DOCUMENT_STORAGE_ENDPOINT" if service == "documents-reporting-service" else "DOCUMENTS_STORAGE_ENDPOINT"
            self.assertEqual(env[key], "http://fixture")
        self.assertEqual(edge["services"]["edge"]["environment"]["EMHARE_S3_AUTHORITY"], "fixture")


class GatedRolloutTest(unittest.TestCase):
    def test_public_handoff_waits_for_the_new_nginx_workers_before_observation(self):
        from maintenance_rollout import Maintenance
        from urllib.error import HTTPError
        release = Mock()
        release.monitor.verify.side_effect = [
            HTTPError("https://test/mhare", 503, "maintenance", {}, None), {"public": 200, "admissions": 200},
        ]
        host = Maintenance(release, {"old": {}, "new": {}, "new_port": 18085})
        with patch("maintenance_rollout.ingress"), patch.object(host, "record"), patch("maintenance_rollout.time.sleep"):
            host.open()
        self.assertEqual(release.monitor.verify.call_count, 2)

    def test_public_handoff_rejects_authentication_failure_and_persistent_maintenance(self):
        from maintenance_rollout import Maintenance
        from urllib.error import HTTPError
        release = Mock()
        host = Maintenance(release, {"old": {}, "new": {}})
        release.monitor.verify.side_effect = HTTPError("https://test/mhare", 401, "unauthorized", {}, None)
        with self.assertRaises(HTTPError):
            host.wait_public()
        release.monitor.verify.side_effect = HTTPError("https://test/mhare", 503, "maintenance", {}, None)
        with patch("maintenance_rollout.time.monotonic", side_effect=[0, 61]), self.assertRaises(TimeoutError):
            host.wait_public()

    def test_maintenance_response_is_reversible_and_scoped_to_emhare(self):
        from gated_rollout import ingress
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "vhosts.conf"
            path.write_text("upstream emhare_release_edge { server 127.0.0.1:18083; }\n"
                            "location /mhare/ { proxy_pass http://emhare_release_edge; }\n"
                            "location /egate/ { proxy_pass http://other; }\n")
            with patch("gated_rollout.INGRESS", path), patch("gated_rollout.command"):
                ingress(18083, "test", maintenance=True)
                self.assertIn('location /mhare/ { add_header Retry-After 30', path.read_text())
                self.assertIn('location /egate/ { proxy_pass http://other; }', path.read_text())
                ingress(18085, "test")
                self.assertNotIn("return 503", path.read_text())
                self.assertIn("server 127.0.0.1:18085", path.read_text())

    def test_maintenance_requires_only_new_routable_workers_and_healthy_containers(self):
        from maintenance_rollout import Maintenance
        new = {"edge": "edge-new", "api-gateway": "gateway-new", "finance-service": "finance-new"}
        release = Mock()
        fleet = Maintenance(release, {"old": {}, "new": new})
        def registry(finance):
            return json.dumps({"applications": {"application": [
                {"name": "API-GATEWAY", "instance": [{"instanceId": "gateway-new", "status": "UP"}]},
                {"name": "FINANCE-SERVICE", "instance": [{"instanceId": item, "status": "UP"} for item in finance]}]}})
        with patch("maintenance_rollout.docker", return_value="healthy\nhealthy"):
            release.registry_request.return_value = registry(["finance-new", "finance-old"])
            self.assertFalse(fleet.cohort_ready())
            release.registry_request.return_value = registry(["finance-new"])
            self.assertTrue(fleet.cohort_ready())
        with patch("maintenance_rollout.docker", return_value="healthy\nstarting"):
            self.assertFalse(fleet.cohort_ready())

    def test_maintenance_failure_restores_previous_revision_at_every_phase(self):
        from maintenance_rollout import run_maintenance
        steps = ["prepare", "enter", "restart", "verify_candidates", "open", "observe", "commit"]
        host = Mock()
        run_maintenance(host)
        self.assertEqual([call[0] for call in host.method_calls], [*steps, "retire"])
        for failing in steps:
            with self.subTest(failing=failing):
                host = Mock()
                getattr(host, failing).side_effect = RuntimeError(failing)
                with self.assertRaises(RuntimeError):
                    run_maintenance(host)
                host.recover.assert_called_once()
                host.retire.assert_not_called()

    def test_prebuilt_release_checks_every_image_before_accepting_the_set(self):
        revision = "a" * 40
        release = Release.__new__(Release)
        release.revision = revision
        release.images = {}
        portal_settings = {"EMHARE_OIDC_ISSUER": "https://issuer.test/realm", "EMHARE_WEB_CLIENT_ID": "test-web"}
        release.definition = Mock(return_value={"build": {"args": portal_settings}})
        service = "finance-service"
        def image_metadata(tag):
            component = tag.removeprefix(f"emhare-test-{revision}-").removesuffix(":latest")
            return {"Id": "sha256:" + ("1" if component == service else "2") * 64,
                    "Config": {"Labels": {"org.opencontainers.image.revision": revision,
                        "zw.ac.uz.emhare.service": component,
                        "zw.ac.uz.emhare.oidc-issuer": portal_settings["EMHARE_OIDC_ISSUER"],
                        "zw.ac.uz.emhare.web-client-id": portal_settings["EMHARE_WEB_CLIENT_ID"]}}}
        with patch("gated_rollout.inspect_image", side_effect=image_metadata):
            self.assertEqual(release.use_prebuilt([service, "edge"]),
                             {service: "sha256:" + "1" * 64, "edge": "sha256:" + "2" * 64})
        for label in ("org.opencontainers.image.revision", "zw.ac.uz.emhare.service",
                      "zw.ac.uz.emhare.oidc-issuer", "zw.ac.uz.emhare.web-client-id"):
            with self.subTest(label=label):
                release.images.clear()
                def incorrect_edge(tag):
                    record = image_metadata(tag)
                    if tag.endswith("-edge:latest"):
                        record["Config"]["Labels"][label] = "incorrect"
                    return record
                with patch("gated_rollout.inspect_image", side_effect=incorrect_edge), self.assertRaises(ValueError):
                    release.use_prebuilt([service, "edge"])
                self.assertEqual(release.images, {})

    def test_replacements_keep_the_manifest_health_checks(self):
        for kind, service in (("backend", "api-gateway"), ("edge", "edge")):
            check = render(kind)["services"][service]["healthcheck"]
            flags = dict(zip(*[iter(health_options(check))] * 2))
            self.assertEqual(flags["--health-retries"], str(check["retries"]))
            self.assertEqual(flags["--health-timeout"], check["timeout"])
            if kind == "backend":
                self.assertIn('${SERVER_PORT}', flags["--health-cmd"])
                self.assertNotIn('$$', flags["--health-cmd"])
                self.assertEqual(flags["--health-start-period"], check["start_period"])
            else:
                self.assertEqual(flags["--health-cmd"], "wget -qO /dev/null http://127.0.0.1/mhare/healthz")

    @patch("gated_rollout.docker")
    def test_helpers_with_inherited_compose_labels_do_not_mask_the_live_container(self, docker):
        docker.return_value = "emhare-release-probe-gateway\nemhare-roll-core-registry\noriginal-gateway"
        self.assertEqual(previous_container({"containers": {}}, "api-gateway"), "original-gateway")

    def test_keeps_previous_service_during_registration_canary_and_drain(self):
        host = Mock()
        replace_one(host, "core-identity-service")
        self.assertEqual([call[0] for call in host.method_calls], [
            "check_live", "stage", "wait_standby", "verify_candidate", "check_live",
            "promote", "wait_serving", "check_live", "drain_previous", "observe",
            "check_live", "finish",
        ])

    def test_staging_or_public_failure_preserves_the_previous_instance(self):
        for step in ("wait_standby", "verify_candidate", "promote", "wait_serving", "drain_previous", "observe"):
            with self.subTest(step=step):
                host = Mock()
                getattr(host, step).side_effect = RuntimeError(step)
                with self.assertRaises(RuntimeError):
                    replace_one(host, "admissions-service")
                host.restore.assert_called_once()
                host.finish.assert_not_called()

    @patch("gated_rollout.docker", side_effect=lambda *args: "sha256:" + args[-1])
    def test_a_release_builds_every_image_together_before_replacing_any(self, docker):
        release = Release.__new__(Release)
        release.images = {}
        release.compose = Mock()
        with patch.object(Release, "check_headroom"):
            images = release.build(["core-identity-service", "finance-service", "edge"])
        self.assertEqual(release.compose.call_args_list[0].args,
                         ("core-identity-service", "build", "core-identity-service", "finance-service"))
        self.assertGreater(release.compose.call_args_list[0].kwargs["parallel"], 1)
        self.assertEqual(release.compose.call_args_list[1].args, ("edge", "build", "edge"))
        self.assertEqual(images["finance-service"], "sha256:emhare-release-build-finance-service")
        self.assertEqual(release.images, images)


class ReleaseSelectionTest(unittest.TestCase):
    def test_only_changed_runtimes_and_shared_dependencies_roll(self):
        services = {"core-identity-service", "api-gateway"}
        self.assertEqual(selected_services(["services/core-identity-service/src/main/Application.java"],services), ["core-identity-service"])
        self.assertEqual(selected_services(["services/api-gateway/src/test/Test.java"],services), [])
        manifest = "docker-compose.coolify.backend.yml"
        self.assertEqual(selected_services([manifest], services, {manifest: set()}), [])
        self.assertEqual(selected_services([manifest], services, {manifest: {"api-gateway"}}), ["api-gateway"])
        self.assertEqual(selected_services(["libraries/example/src/main/Library.java","apps/admin-portal/pages/index.vue"],services), ["core-identity-service","api-gateway","edge"])

    @patch("rollout_probe.get_json")
    def test_rejects_an_html_or_error_response_masquerading_as_success(self, request):
        monitor=Monitor()
        monitor.bearer=Mock(return_value={"Authorization":"Bearer fixture"})
        request.side_effect=[{"latestNews":[],"importantLinks":[]},{"status":200}]
        with self.assertRaises(ValueError):
            monitor.verify()
        request.side_effect=[{"latestNews":[],"importantLinks":[]},{"applicantCategoryCode":"LOCAL","applicationTypes":[],"applicantCategories":[{"code":"LOCAL"}]}]
        self.assertEqual(monitor.verify()["admissions"],200)
        self.assertEqual(request.call_args.args[1]["Authorization"], "Bearer fixture")


if __name__ == "__main__":
    unittest.main()
