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
            self.current = {"id": values.get("id", ""), "action": values.get("action", ""), "fields": {}}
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

    def reset_session(self):
        self.cookies = CookieJar()
        self.opener = urllib.request.build_opener(
            urllib.request.HTTPCookieProcessor(self.cookies),
            NoRedirect(),
            urllib.request.HTTPSHandler(context=self.context),
        )

    def open_registration_page(self):
        status, location, body = self.page(self.authorization_url())
        if status != 200:
            raise RuntimeError(f"Expected Keycloak login page (HTTP 200), got {status}")
        parser = FormParser()
        parser.feed(body)
        registration = next((link for link in parser.links if "registration" in link), None)
        if not registration:
            raise RuntimeError("Keycloak registration link is unavailable")
        registration_url = urllib.parse.urljoin(self.args.base_url, registration)
        status, location, body = self.page(registration_url)
        if status != 200:
            raise RuntimeError(f"Expected Keycloak registration page (HTTP 200), got {status}")
        parser = FormParser()
        parser.feed(body)
        register_forms = [
            form for form in parser.forms
            if form.get("id") == "kc-register-form" or "password-confirm" in form["fields"]
        ]
        if not register_forms:
            available = [list(form["fields"]) for form in parser.forms]
            raise RuntimeError(f"Expected Keycloak registration form; available fields: {available}")
        for forbidden in ("firstName", "lastName"):
            if forbidden in register_forms[0]["fields"]:
                raise RuntimeError(f"Keycloak registration form unexpectedly exposes {forbidden}")
        return registration_url, parser, body

    def register(self):
        registration_url, parser, body = self.open_registration_page()
        profile = {
            "username": self.args.username,
            "email": self.args.email,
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

    def verify_auth_negatives(self):
        self.reset_session()
        registration_url, parser, _ = self.open_registration_page()
        nonce_tag = os.urandom(6).hex()

        def assert_registration_rejected(label, values, expected_marker):
            nonlocal parser
            status, location, body = self.submit(registration_url, parser, "password-confirm", values)
            if location and location.startswith(self.args.redirect_uri):
                raise RuntimeError(f"Registration unexpectedly succeeded for {label}")
            if status != 200:
                raise RuntimeError(f"Expected HTTP 200 registration validation page for {label}, got {status}")
            parser = FormParser()
            parser.feed(body)
            if not any(form.get("id") == "kc-register-form" for form in parser.forms):
                raise RuntimeError(f"Expected kc-register-form after rejected registration ({label})")
            if 'aria-invalid="true"' not in body and expected_marker not in body:
                raise RuntimeError(f"Expected validation error indicator for {label}")

        # US-01 Case 2: duplicate username and duplicate email
        assert_registration_rejected(
            "duplicate username",
            {
                "username": self.args.username,
                "email": f"dupuser-{nonce_tag}@example.test",
                "password": "valid-password-1234",
                "password-confirm": "valid-password-1234",
            },
            "input-error-username",
        )
        assert_registration_rejected(
            "duplicate email",
            {
                "username": f"dupemail{nonce_tag}",
                "email": self.args.email,
                "password": "valid-password-1234",
                "password-confirm": "valid-password-1234",
            },
            "input-error-email",
        )

        # US-01 Case 3: missing/invalid fields and realm password policy
        assert_registration_rejected(
            "empty fields",
            {"username": "", "email": "", "password": "", "password-confirm": ""},
            "input-error-username",
        )
        assert_registration_rejected(
            "invalid email",
            {
                "username": f"bademail{nonce_tag}",
                "email": "not-an-email",
                "password": "valid-password-1234",
                "password-confirm": "valid-password-1234",
            },
            "input-error-email",
        )
        assert_registration_rejected(
            "short password",
            {
                "username": f"shortpw{nonce_tag}",
                "email": f"shortpw-{nonce_tag}@example.test",
                "password": "short123",
                "password-confirm": "short123",
            },
            "input-error-password",
        )
        same_as_user = f"samepass{nonce_tag}"
        assert_registration_rejected(
            "password equal to username",
            {
                "username": same_as_user,
                "email": f"samepass-{nonce_tag}@example.test",
                "password": same_as_user,
                "password-confirm": same_as_user,
            },
            "input-error-password",
        )
        assert_registration_rejected(
            "mismatched password confirmation",
            {
                "username": f"mismatch{nonce_tag}",
                "email": f"mismatch-{nonce_tag}@example.test",
                "password": "valid-password-1234",
                "password-confirm": "different-password-5678",
            },
            "input-error-password-confirm",
        )

        # US-02 Case 2: nonexistent user and wrong password on a fresh session
        # Only one failed attempt targets the existing smoke user so quick-login brute-force lockout is never triggered.
        self.reset_session()
        login_url = self.authorization_url()
        status, location, body = self.page(login_url)
        if status != 200:
            raise RuntimeError(f"Expected Keycloak login page (HTTP 200), got {status}")
        login_parser = FormParser()
        login_parser.feed(body)

        for label, identifier in (
            ("nonexistent user", f"missinguser{nonce_tag}"),
            ("existing user with wrong password", self.args.username),
        ):
            status, location, body = self.submit(
                login_url,
                login_parser,
                "password",
                {"username": identifier, "password": "wrong-password-1234"},
            )
            if location and location.startswith(self.args.redirect_uri):
                raise RuntimeError(f"Login unexpectedly succeeded for {label}")
            if status != 200:
                raise RuntimeError(f"Expected HTTP 200 login error page for {label}, got {status}")
            login_parser = FormParser()
            login_parser.feed(body)
            if not any(form.get("id") == "kc-form-login" for form in login_parser.forms):
                raise RuntimeError(f"Expected kc-form-login after rejected login ({label})")
            if 'aria-invalid="true"' not in body and "input-error" not in body:
                raise RuntimeError(f"Expected authentication error message for {label}")

    def request_password_reset(self):
        self.reset_session()
        login_url = self.authorization_url()
        status, location, body = self.page(login_url)
        if status != 200:
            raise RuntimeError(f"Expected Keycloak login page (HTTP 200), got {status}")
        parser = FormParser()
        parser.feed(body)
        reset_link = next((link for link in parser.links if "reset-credentials" in link), None)
        if not reset_link:
            raise RuntimeError("Keycloak password-reset link is unavailable on login page")
        reset_url = urllib.parse.urljoin(self.args.base_url, reset_link)
        status, location, body = self.page(reset_url)
        if status != 200:
            raise RuntimeError(f"Expected Keycloak reset-password page (HTTP 200), got {status}")
        parser = FormParser()
        parser.feed(body)
        status, location, body = self.submit(
            reset_url,
            parser,
            "username",
            {"username": self.args.email},
        )
        if status != 200:
            raise RuntimeError(f"Password reset submission failed with HTTP {status}")
        if location and location.startswith(self.args.redirect_uri):
            raise RuntimeError("Password reset unexpectedly redirected to OAuth callback")
        if "Failed to send email" in body:
            raise RuntimeError("Keycloak reported an SMTP failure while sending the password-reset email")
        result_parser = FormParser()
        result_parser.feed(body)
        if not any(form.get("id") == "kc-form-login" for form in result_parser.forms):
            raise RuntimeError("Expected Keycloak to return to login screen after queuing password-reset email")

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
            raise RuntimeError("Keycloak did not create exactly one account")
        required_actions = set(users[0].get("requiredActions", []))
        if "CONFIGURE_TOTP" not in required_actions:
            raise RuntimeError(f"Keycloak registration did not assign CONFIGURE_TOTP: {required_actions}")
        if "VERIFY_EMAIL" in required_actions:
            raise RuntimeError("Keycloak registration unexpectedly requires email verification")
        if users[0].get("firstName") or users[0].get("lastName"):
            raise RuntimeError("Keycloak registration unexpectedly populated firstName/lastName")
        user_id = users[0]["id"]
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
    parser.add_argument("--output")
    parser.add_argument("--existing", action="store_true")
    parser.add_argument("--verify-auth-negatives", action="store_true")
    parser.add_argument("--request-password-reset", action="store_true")
    args = parser.parse_args()
    args.base_url = args.base_url.rstrip("/")

    flow = KeycloakFlow(args)
    if args.verify_auth_negatives:
        flow.verify_auth_negatives()
        return
    if args.request_password_reset:
        flow.request_password_reset()
        return
    if not args.output:
        parser.error("--output is required unless --verify-auth-negatives or --request-password-reset is set")
    if not args.existing:
        flow.register()
    callback = flow.login()
    flow.exchange(callback)


if __name__ == "__main__":
    main()
