"""eMhare Coolify deployment contract. Author: Tinashe K."""
import json
import os
import re
import subprocess
import unittest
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
        self.assertIn("-pl services/${SERVICE} -am", recipe)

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


if __name__ == "__main__":
    unittest.main()
