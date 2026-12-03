"""eMhare Coolify deployment contract. Author: Tinashe K."""
import json
import os
import re
import subprocess
import unittest
from unittest.mock import Mock, patch

from gated_rollout import Release, health_options, previous_container, replace_one, selected_services
from rollout_probe import Monitor
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]


def render(name):
    manifest = ROOT / f"docker-compose.coolify.{name}.yml"
    required = re.findall(r"\$\{(\w+):\?", manifest.read_text())
    environment = {**os.environ, **dict.fromkeys(required, "fixture")}
    return json.loads(subprocess.check_output([
        "docker", "compose", "--env-file", "/dev/null", "-f", str(manifest),
        "config", "--format", "json",
    ], env=environment))


class ReleaseBoundaries(unittest.TestCase):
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
