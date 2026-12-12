#!/usr/bin/env python3
import argparse
import base64
import hashlib
import json
import os
import re
import ssl
import subprocess
import time
import urllib.error
import urllib.parse
import urllib.request
from http.cookiejar import CookieJar
from html.parser import HTMLParser
from pathlib import Path


class FormParser(HTMLParser):
    def __init__(self):
        super().__init__()
        self.forms = []
        self.links = []
        self.current = None

    def handle_starttag(self, tag, attrs):
        values = dict(attrs)
        if tag == "form":
            self.current = {"action": values.get("action", ""), "fields": {}}
            self.forms.append(self.current)
        elif tag == "input" and self.current is not None:
            name = values.get("name")
            if name:
                self.current["fields"][name] = values.get("value", "")
        elif tag == "a" and values.get("href"):
            self.links.append(values["href"])

    def handle_endtag(self, tag):
        if tag == "form":
            self.current = None


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


class AdditionalVerificationRequired(RuntimeError):
    pass


class KeycloakFlow:
    def __init__(self, args):
        self.args = args
        self.current_password = f"{args.password}-updated" if args.existing else args.password
        self.context = ssl.create_default_context(cafile=args.ca_cert)
        self.cookies = CookieJar()
        self.opener = urllib.request.build_opener(
            urllib.request.HTTPCookieProcessor(self.cookies),
            NoRedirect(),
            urllib.request.HTTPSHandler(context=self.context),
        )
        self.auth_url = self.endpoint("auth")
        self.token_url = self.endpoint("token")

    def endpoint(self, action):
        return f"{self.args.base_url}/realms/monster-tamer/protocol/openid-connect/{action}"

    def request(self, url, data=None):
        if isinstance(data, dict):
            data = urllib.parse.urlencode(data).encode()
        request = urllib.request.Request(url, data=data)
        if data is not None:
            request.add_header("Content-Type", "application/x-www-form-urlencoded")
        try:
            response = self.opener.open(request, timeout=20)
        except urllib.error.HTTPError as error:
            if 300 <= error.code < 400 and error.headers.get("Location"):
                return error.code, error.headers["Location"], ""
            raise RuntimeError(f"Keycloak request failed with HTTP {error.code}") from None
        return response.status, response.headers.get("Location"), response.read().decode()

    def follow(self, status, location, body):
        for _ in range(12):
            if status != 302 or not location:
                return status, location, body
            if location.startswith(self.args.redirect_uri):
                return status, location, body
            status, location, body = self.request(urllib.parse.urljoin(self.args.base_url, location))
        raise RuntimeError("Keycloak returned too many redirects")

    def page(self, url):
        return self.follow(*self.request(url))

    def submit(self, url, parser, marker, values):
        forms = [form for form in parser.forms if marker in form["fields"]]
        if not forms:
            available = [list(form["fields"]) for form in parser.forms]
            raise RuntimeError(f"Expected Keycloak form containing {marker}; available fields: {available}")
        form = forms[0]
        fields = dict(form["fields"])
        fields.update(values)
        action = urllib.parse.urljoin(url, form["action"])
        return self.follow(*self.request(action, fields))

    def register(self):
        status, location, body = self.page(self.authorization_url())
        parser = FormParser()
        parser.feed(body)
        registration = next((link for link in parser.links if "registration" in link), None)
        if not registration:
            raise RuntimeError("Keycloak registration link is unavailable")
        registration_url = urllib.parse.urljoin(self.args.base_url, registration)
        status, location, body = self.page(registration_url)
        parser = FormParser()
        parser.feed(body)
        profile = {
            "username": self.args.username,
            "email": self.args.email,
            "firstName": "Smoke",
            "lastName": "Test",
        }
        if any("password-confirm" in form["fields"] for form in parser.forms):
            status, location, body = self.submit(
                registration_url,
                parser,
                "password-confirm",
                {**profile, "password": self.args.password, "password-confirm": self.args.password},
            )
        else:
            status, location, body = self.submit(registration_url, parser, "username", profile)
            parser = FormParser()
            parser.feed(body)
            if any("password-confirm" in form["fields"] for form in parser.forms):
                self.submit(
                    registration_url,
                    parser,
                    "password-confirm",
                    {"password": self.current_password, "password-new": self.current_password, "password-confirm": self.current_password},
                )
        self.provision_account()

    def admin(self, action, path, settings=None, body=None):
        command = [
            "docker", "compose", "exec", "-T", "keycloak", "/opt/keycloak/bin/kcadm.sh",
            action, path, "-r", "monster-tamer",
        ]
        for key, value in (settings or {}).items():
            option = "-q" if key.startswith("q ") else "-s"
            name = key[2:] if option == "-q" else key
            command.extend([option, f"{name}={value}"])
        if body is not None:
            command.extend(["-f", "-"])
        command.extend(["--config", "/tmp/keycloak-home/kcadm.config"])
        return subprocess.run(
            command,
            cwd=Path(__file__).resolve().parents[2],
            input=body,
            check=True,
            capture_output=True,
            text=True,
        ).stdout

    def provision_account(self):
        users = json.loads(self.admin("get", "users", {"q username": self.args.username}))
        if len(users) != 1:
            raise RuntimeError("Keycloak did not create or import exactly one account")
        user_id = users[0]["id"]
        if self.args.expected_subject and user_id != self.args.expected_subject:
            raise RuntimeError("Keycloak did not preserve the legacy account UUID")
        if self.args.legacy:
            expected_actions = {"UPDATE_PROFILE", "UPDATE_PASSWORD", "VERIFY_EMAIL", "CONFIGURE_TOTP"}
            actual_actions = set(users[0].get("requiredActions", []))
            if not expected_actions.issubset(actual_actions):
                raise RuntimeError("Legacy account import did not require every migration action")
        self.current_password = f"{self.args.password}-updated"
        credentials = [
            {
                "type": "password",
                "value": self.current_password,
                "temporary": False,
            },
        ]
        self.admin(
            "update",
            f"users/{user_id}",
            {
                "email": self.args.email,
                "emailVerified": "true",
                "requiredActions": "[]",
                "credentials": json.dumps(credentials),
            },
        )

    def authorization_url(self):
        verifier = base64.urlsafe_b64encode(os.urandom(64)).rstrip(b"=").decode()
        self.verifier = verifier
        challenge = base64.urlsafe_b64encode(hashlib.sha256(verifier.encode()).digest()).rstrip(b"=").decode()
        self.state = base64.urlsafe_b64encode(os.urandom(32)).rstrip(b"=").decode()
        self.nonce = base64.urlsafe_b64encode(os.urandom(32)).rstrip(b"=").decode()
        parameters = {
            "response_type": "code",
            "client_id": "monster-tamer-web",
            "redirect_uri": self.args.redirect_uri,
            "state": self.state,
            "nonce": self.nonce,
            "scope": "openid game:read game:write",
            "code_challenge": challenge,
            "code_challenge_method": "S256",
        }
        return f"{self.auth_url}?{urllib.parse.urlencode(parameters)}"

    def login(self):
        current_url = self.authorization_url()
        status, location, body = self.page(current_url)
        if location and location.startswith(self.args.redirect_uri):
            return location
        parser = FormParser()
        parser.feed(body)
        if any("password-confirm" in form["fields"] for form in parser.forms):
            self.current_password = f"{self.args.password}-updated"
            status, location, body = self.submit(
                current_url,
                parser,
                "password-confirm",
                {"password": self.current_password, "password-new": self.current_password, "password-confirm": self.current_password},
            )
            if location and location.startswith(self.args.redirect_uri):
                return location
            parser = FormParser()
            parser.feed(body)
            if any("password-confirm" in form["fields"] for form in parser.forms):
                raise RuntimeError("Keycloak did not accept the required password update")
        if any("password" in form["fields"] and "username" in form["fields"] for form in parser.forms):
            status, location, body = self.submit(
                current_url,
                parser,
                "password",
                {"username": self.args.identifier, "password": self.current_password},
            )
            if location and location.startswith(self.args.redirect_uri):
                return location

        parser = FormParser()
        parser.feed(body)
        if any("password-confirm" in form["fields"] for form in parser.forms):
            self.current_password = f"{self.args.password}-updated"
            status, location, body = self.submit(
                current_url,
                parser,
                "password-confirm",
                {"password": self.current_password, "password-new": self.current_password, "password-confirm": self.current_password},
            )
            if location and location.startswith(self.args.redirect_uri):
                return location
            parser = FormParser()
            parser.feed(body)
        available = [list(form["fields"]) for form in parser.forms]
        message = f"Keycloak authorization requires an additional verification step; available fields: {available}"
        if any("password" in form["fields"] and "username" in form["fields"] for form in parser.forms):
            raise RuntimeError(f"Keycloak rejected the supplied credentials; available fields: {available}")
        raise AdditionalVerificationRequired(message)

    def exchange(self, callback):
        query = urllib.parse.parse_qs(urllib.parse.urlparse(callback).query)
        if query.get("state", [None])[0] != self.state:
            raise RuntimeError("Keycloak OAuth state mismatch")
        code = query.get("code", [None])[0]
        if not code:
            raise RuntimeError("Keycloak authorization code is missing")
        status, location, body = self.request(
            self.token_url,
            {
                "grant_type": "authorization_code",
                "client_id": "monster-tamer-web",
                "code": code,
                "redirect_uri": self.args.redirect_uri,
                "code_verifier": self.verifier,
            },
        )
        tokens = json.loads(body)
        claims = self.claims(tokens["id_token"])
        if claims.get("nonce") != self.nonce:
            raise RuntimeError("Keycloak ID-token nonce mismatch")
        if self.args.expected_subject:
            access_claims = self.claims(tokens["access_token"])
            if claims.get("sub") != self.args.expected_subject or access_claims.get("sub") != self.args.expected_subject:
                raise RuntimeError("Keycloak tokens did not preserve the legacy account UUID")
        with open(self.args.output, "w", encoding="utf-8") as output:
            json.dump(tokens, output)
        os.chmod(self.args.output, 0o600)

    def claims(self, token):
        encoded = token.split(".")[1]
        return json.loads(base64.urlsafe_b64decode(encoded + "=" * (-len(encoded) % 4)))


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--base-url", required=True)
    parser.add_argument("--ca-cert", required=True)
    parser.add_argument("--redirect-uri", required=True)
    parser.add_argument("--username", required=True)
    parser.add_argument("--email", required=True)
    parser.add_argument("--identifier", required=True)
    parser.add_argument("--password", required=True)
    parser.add_argument("--output", required=True)
    parser.add_argument("--expected-subject")
    parser.add_argument("--existing", action="store_true")
    parser.add_argument("--legacy", action="store_true")
    args = parser.parse_args()
    args.base_url = args.base_url.rstrip("/")

    flow = KeycloakFlow(args)
    if args.legacy:
        try:
            flow.login()
        except AdditionalVerificationRequired:
            pass
        else:
            raise RuntimeError("Legacy account login did not require migration actions")
        flow.provision_account()
    elif not args.existing:
        flow.register()
    callback = flow.login()
    flow.exchange(callback)


if __name__ == "__main__":
    main()
