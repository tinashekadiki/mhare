"""Public and signed-in eMhare Test acceptance checks. Author: Tinashe K."""
import base64
import json
import os
import subprocess
import sys
import time
import uuid
from urllib.error import HTTPError
from urllib.parse import urlencode
from urllib.request import HTTPRedirectHandler, Request, build_opener

BASE = "https://events.uz.ac.zw/mhare"
ISSUER = "https://egate.uz.ac.zw/realms/emhare"
CLIENT = "emhare-test-rollout-monitor"
PUBLIC = "/api/communications/public/home"
ADMISSIONS = "/api/admissions/applications/start-options?applicantCategoryCode=LOCAL"


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


def get_json(url, headers=None, data=None):
    request = Request(url, data=data, headers={"Accept": "application/json", **(headers or {})})
    with build_opener(NoRedirect).open(request, timeout=10) as response:
        if response.status != 200 or response.headers.get_content_type() != "application/json":
            raise ValueError("Expected HTTP 200 application/json")
        return json.load(response)


def encode(value):
    return base64.urlsafe_b64encode(value).decode().rstrip("=")


class Monitor:
    def __init__(self, key="/var/lib/emhare-rollout/monitor.key"):
        self.key = key
        self.token = None
        self.renew_at = 0

    def bearer(self):
        if time.monotonic() >= self.renew_at:
            endpoint = ISSUER + "/protocol/openid-connect/token"
            now = int(time.time())
            claims = dict(iss=CLIENT, sub=CLIENT, aud=endpoint, iat=now, exp=now + 60, jti=str(uuid.uuid4()))
            unsigned = ".".join(encode(json.dumps(part).encode()) for part in ({"alg": "RS256", "typ": "JWT"}, claims))
            signature = subprocess.check_output(["openssl", "dgst", "-sha256", "-sign", self.key], input=unsigned.encode())
            body = urlencode(dict(client_id=CLIENT, grant_type="client_credentials",
                                  client_assertion_type="urn:ietf:params:oauth:client-assertion-type:jwt-bearer",
                                  client_assertion=unsigned + "." + encode(signature))).encode()
            result = get_json(endpoint, data=body)
            self.token = result["access_token"]
            self.renew_at = time.monotonic() + max(1, int(result["expires_in"]) - 30)
        return {"Authorization": "Bearer " + self.token}

    def verify(self, base=BASE, headers=None):
        headers = headers or {}
        home = get_json(base + PUBLIC, headers)
        if not isinstance(home.get("latestNews"), list) or not isinstance(home.get("importantLinks"), list):
            raise ValueError("Public home response failed its content contract")
        options = get_json(base + ADMISSIONS, {**headers, **self.bearer()})
        categories = {entry.get("code") for entry in options.get("applicantCategories", [])}
        if ("LOCAL" not in categories or options.get("applicantCategoryCode") != "LOCAL"
                or not isinstance(options.get("applicationTypes"), list)):
            raise ValueError("Authenticated Admissions response failed its content contract")
        return {"public": 200, "admissions": 200, "applicationTypes": len(options["applicationTypes"])}


if __name__ == "__main__":
    monitor = Monitor(os.environ.get("EMHARE_MONITOR_KEY", "/var/lib/emhare-rollout/monitor.key"))
    try:
        print(json.dumps(monitor.verify()))
    except (OSError, ValueError, KeyError, HTTPError) as error:
        sys.exit("Rollout probe failed: " + str(error))
