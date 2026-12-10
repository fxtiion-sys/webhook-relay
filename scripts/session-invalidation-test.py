import os
from pathlib import Path
from html.parser import HTMLParser

import requests


BASE_URL = os.environ.get(
    "BASE_URL",
    "http://localhost:8081"
).rstrip("/")
UI_URL = f"{BASE_URL}/ui/deliveries"
ENV_FILE = Path(__file__).resolve().parents[1] / ".env.prod"


class FormParser(HTMLParser):

    def __init__(self, action):
        super().__init__()
        self.action = action
        self.in_form = False
        self.found = False
        self.csrf_token = None

    def handle_starttag(self, tag, attrs):
        attrs = dict(attrs)

        if tag == "form":
            self.in_form = attrs.get("action") == self.action

            if self.in_form:
                self.found = True

        if tag == "input" and self.in_form:
            if attrs.get("name") == "_csrf":
                self.csrf_token = attrs.get("value")

    def handle_endtag(self, tag):
        if tag == "form":
            self.in_form = False


def load_credentials():
    config = {}

    for line in ENV_FILE.read_text().splitlines():
        line = line.strip()

        if not line or line.startswith("#"):
            continue

        if "=" in line:
            key, value = line.split("=", 1)
            config[key] = value.strip().strip("\"'")

    return (
        config.get("ADMIN_USERNAME", "admin"),
        config["ADMIN_PASSWORD"],
    )


def parse_form(html, action):
    parser = FormParser(action)
    parser.feed(html)
    return parser


def require(condition, message):
    if not condition:
        raise RuntimeError(message)

    print(f"PASS: {message}")


def main():
    username, password = load_credentials()

    with requests.Session() as client:

        # 1. Retrieve login form and CSRF token.
        response = client.get(
            f"{BASE_URL}/login",
            timeout=10,
        )
        response.raise_for_status()

        login_form = parse_form(response.text, "/login")

        require(
            bool(login_form.csrf_token),
            "Login CSRF token retrieved",
        )

        # 2. Authenticate.
        response = client.post(
            f"{BASE_URL}/login",
            data={
                "username": username,
                "password": password,
                "_csrf": login_form.csrf_token,
            },
            allow_redirects=False,
            timeout=10,
        )

        require(
            response.status_code == 302
            and response.headers.get("Location", "").endswith(
                "/ui/deliveries"
            ),
            "Admin login succeeded",
            )

        # 3. Verify authenticated UI.
        response = client.get(UI_URL, timeout=10)
        response.raise_for_status()

        logout_form = parse_form(response.text, "/logout")

        require(
            logout_form.found,
            "Authenticated UI contains logout form",
        )

        require(
            bool(logout_form.csrf_token),
            "Logout CSRF token retrieved",
        )

        # 4. Preserve the authenticated session cookie.
        stale_cookie = client.cookies.get("SESSION")

        require(
            bool(stale_cookie),
            "Authenticated session cookie captured in memory",
        )

        # 5. Confirm the original cookie works before logout.
        response = requests.get(
            UI_URL,
            cookies={"SESSION": stale_cookie},
            timeout=10,
        )
        response.raise_for_status()

        require(
            parse_form(response.text, "/logout").found,
            "Original cookie authenticates before logout",
        )

        # 6. Perform CSRF-protected logout.
        response = client.post(
            f"{BASE_URL}/logout",
            data={"_csrf": logout_form.csrf_token},
            allow_redirects=False,
            timeout=10,
        )

        require(
            response.status_code == 302
            and response.headers.get("Location", "").endswith(
                "/ui/deliveries"
            ),
            "CSRF-protected logout succeeded",
            )

        # 7. Verify normal client is now anonymous.
        response = client.get(UI_URL, timeout=10)
        response.raise_for_status()

        require(
            not parse_form(response.text, "/logout").found
            and "Admin login" in response.text,
            "Original client is anonymous after logout",
            )

        # 8. Force reuse of the invalidated session cookie.
        for attempt in range(1, 11):
            response = requests.get(
                UI_URL,
                cookies={"SESSION": stale_cookie},
                timeout=10,
            )
            response.raise_for_status()

            require(
                not parse_form(response.text, "/logout").found
                and "Admin login" in response.text,
                f"Stale cookie rejected: request {attempt}/10",
                )

        del stale_cookie

    print()
    print("SESSION INVALIDATION TEST PASSED")


if __name__ == "__main__":
    main()