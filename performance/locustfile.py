import base64
import json
import os
import time
import uuid
from pathlib import Path

from locust import HttpUser, between, constant, task
from locust.exception import StopUser


TOKEN_PATH = "/realms/monster-tamer/protocol/openid-connect/token"


def _setting(name, prefix="LOCUST"):
    direct = os.getenv(f"{prefix}_{name}")
    if direct:
        return direct.strip()
    file_name = os.getenv(f"{prefix}_{name}_FILE")
    if file_name:
        return Path(file_name).read_text(encoding="utf-8").strip()
    return None


def _token_expiry(token):
    try:
        payload = token.split(".")[1]
        payload += "=" * (-len(payload) % 4)
        return float(json.loads(base64.urlsafe_b64decode(payload))["exp"])
    except (IndexError, KeyError, TypeError, ValueError):
        return None


class AccessTokens:
    def __init__(self, user, prefix="LOCUST"):
        self.user = user
        self.access_token = _setting("ACCESS_TOKEN", prefix)
        self.refresh_token = _setting("REFRESH_TOKEN", prefix)
        self.client_id = _setting("CLIENT_ID", prefix) or "monster-tamer-web"
        self.expires_at = _token_expiry(self.access_token) if self.access_token else None

    def header(self):
        if not self.access_token or (
            self.expires_at is not None and self.expires_at <= time.time() + 60
        ):
            self._refresh()
        return {"Authorization": f"Bearer {self.access_token}"}

    def _refresh(self):
        if not self.refresh_token:
            raise StopUser("Set LOCUST_ACCESS_TOKEN(_FILE) or LOCUST_REFRESH_TOKEN(_FILE)")
        with self.user.client.post(
            TOKEN_PATH,
            name="OIDC refresh token",
            data={
                "grant_type": "refresh_token",
                "client_id": self.client_id,
                "refresh_token": self.refresh_token,
                "scope": "openid game:read game:write",
            },
            catch_response=True,
        ) as response:
            if response.status_code != 200:
                response.failure(f"Token refresh returned {response.status_code}")
                raise StopUser("Could not refresh the load-test access token")
            try:
                payload = response.json()
                self.access_token = payload["access_token"]
                self.refresh_token = payload.get("refresh_token", self.refresh_token)
                self.expires_at = time.time() + float(payload["expires_in"])
                response.success()
            except (KeyError, TypeError, ValueError) as error:
                response.failure(f"Invalid token response: {error}")
                raise StopUser("Invalid token response") from error


class GatewayUser(HttpUser):
    abstract = True
    token_prefix = "LOCUST"

    def on_start(self):
        self.client.verify = os.getenv(
            "LOCUST_CA_CERT", ".local/secrets/traefik-tls-cert.pem"
        )
        self.tokens = AccessTokens(self, self.token_prefix)
        self.tokens.header()

    def api(self, method, path, expected=200, validator=None, **kwargs):
        headers = kwargs.pop("headers", {})
        headers.update(self.tokens.header())
        headers["X-Correlation-ID"] = f"locust-{uuid.uuid4()}"
        with self.client.request(
            method,
            path,
            headers=headers,
            timeout=30,
            catch_response=True,
            **kwargs,
        ) as response:
            if response.status_code != expected:
                response.failure(
                    f"Expected {expected}, received {response.status_code}: {response.text[:300]}"
                )
                raise StopUser(f"{method} {path} failed")
            try:
                payload = response.json()
                if validator:
                    validator(payload)
                response.success()
                return payload
            except (TypeError, ValueError, KeyError, IndexError, AssertionError) as error:
                response.failure(f"Invalid response payload: {error}")
                raise StopUser(f"Invalid response from {method} {path}") from error


class CoreScreensUser(GatewayUser):
    weight = 10
    wait_time = between(2, 5)

    @task(4)
    def bootstrap(self):
        self.api(
            "GET",
            "/api/v1/game/bootstrap",
            name="GET game bootstrap",
            validator=lambda body: (
                body["profile"],
                body["economy"],
                body["collection"],
                body["encounter"],
            ),
        )

    @task(3)
    def preparation(self):
        self.api(
            "GET",
            "/api/v1/game/preparation",
            name="GET game preparation",
            validator=lambda body: (
                body["collection"],
                body["team"],
                body["encounterPreview"],
                body["economy"],
            ),
        )

    @task(2)
    def history(self):
        body = self.api(
            "GET",
            "/api/v1/history/encounters?limit=20&offset=0",
            name="GET encounter history",
            validator=lambda payload: (payload["entries"], payload["totalCount"]),
        )
        if body["entries"]:
            encounter_id = body["entries"][0]["encounterId"]
            self.api(
                "GET",
                f"/api/v1/history/encounters/{encounter_id}",
                name="GET encounter history detail",
                validator=lambda payload: payload["encounterId"] == encounter_id
                or (_ for _ in ()).throw(AssertionError("Wrong encounter detail")),
            )

    @task
    def daily_bonus(self):
        self.api(
            "GET",
            "/api/v1/economy/daily-bonus",
            name="GET daily bonus",
            validator=lambda body: body["alreadyClaimed"] in (True, False)
            or (_ for _ in ()).throw(AssertionError("Invalid claim state")),
        )


class CoreEncounterUser(GatewayUser):
    weight = 0
    fixed_count = 1
    wait_time = constant(0)
    token_prefix = "LOCUST_CORE"

    def on_start(self):
        if not _setting("ACCESS_TOKEN", self.token_prefix) and not _setting(
            "REFRESH_TOKEN", self.token_prefix
        ):
            self.token_prefix = "LOCUST"
        super().on_start()

    @task
    def complete_encounter_journey(self):
        options = self.api(
            "POST",
            "/api/v1/encounters/options",
            name="POST encounter preview",
            headers={"Idempotency-Key": str(uuid.uuid4())},
            validator=lambda body: len(body["options"]) == 1
            or (_ for _ in ()).throw(AssertionError("Expected one opponent")),
        )
        encounter = self.api(
            "POST",
            "/api/v1/encounters",
            name="POST start encounter",
            expected=201,
            headers={"Idempotency-Key": str(uuid.uuid4())},
            json={"optionGenerationId": options["optionGenerationId"]},
            validator=lambda body: body["status"] == "ACTIVE"
            or (_ for _ in ()).throw(AssertionError("Encounter is not active")),
        )
        encounter_id = encounter["encounterId"]
        command_id = str(uuid.uuid4())
        result = self.api(
            "POST",
            f"/api/v1/encounters/{encounter_id}/actions",
            name="POST encounter flight",
            headers={"Idempotency-Key": command_id},
            json={
                "commandId": command_id,
                "expectedVersion": encounter["version"],
                "type": "FLIGHT",
            },
            validator=lambda body: body["encounter"]["status"] == "FLIGHT"
            or (_ for _ in ()).throw(AssertionError("Flight did not finish encounter")),
        )
        self.api(
            "GET",
            f"/api/v1/encounters/{encounter_id}/actions",
            name="GET encounter action log",
            validator=lambda body: body["actions"][-1]["commandId"] == command_id
            or (_ for _ in ()).throw(AssertionError("Flight action not persisted")),
        )

        deadline = time.monotonic() + 45
        while time.monotonic() < deadline:
            settlement = self.api(
                "GET",
                f"/api/v1/economy/settlements/{encounter_id}",
                name="GET encounter settlement",
            )
            if settlement["status"] == "COMPLETED":
                break
            time.sleep(1)
        else:
            raise StopUser("Encounter settlement did not complete within 45 seconds")

        deadline = time.monotonic() + 45
        while time.monotonic() < deadline:
            history = self.api(
                "GET",
                "/api/v1/history/encounters?limit=20&offset=0",
                name="GET journey history",
            )
            if any(
                entry["encounterId"] == encounter_id for entry in history["entries"]
            ):
                self.api(
                    "GET",
                    f"/api/v1/history/encounters/{encounter_id}",
                    name="GET journey history detail",
                    validator=lambda body: body["encounterId"] == encounter_id
                    and body["outcome"] == result["encounter"]["status"]
                    or (_ for _ in ()).throw(AssertionError("Wrong history result")),
                )
                self.stop()
                return
            time.sleep(1)
        raise StopUser("Encounter history was not projected within 45 seconds")


class GatewaySecurityUser(HttpUser):
    weight = 1
    wait_time = between(5, 10)

    def on_start(self):
        self.client.verify = os.getenv(
            "LOCUST_CA_CERT", ".local/secrets/traefik-tls-cert.pem"
        )

    @task
    def reject_missing_authentication(self):
        with self.client.get(
            "/api/v1/game/bootstrap",
            name="GET bootstrap without JWT",
            catch_response=True,
        ) as response:
            if response.status_code == 401:
                response.success()
            else:
                response.failure(f"Expected 401, received {response.status_code}")
