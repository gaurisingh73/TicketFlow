"""Browser contract test for the built React app using local API stand-ins.

Install Playwright Python and Chromium first; npm run build; then run this script.
No real account or payment is created. It does not replace the Java integration suite.
"""
import json
import os
import signal
import socket
import subprocess
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.request import urlopen

from playwright.sync_api import sync_playwright, expect

ROOT = Path(__file__).resolve().parents[1]
USER = {"userId": "demo-user", "name": "Demo Patron", "email": "demo@example.test", "token": "demo-token"}
EVENTS = [
    {"id": 1, "title": "Indie Nights Live", "category": "Music", "venue": "Open Air Arena, Chandigarh", "eventTime": "2027-01-04T18:00:00Z", "priceCents": 149900, "available": 96, "total": 96},
    {"id": 2, "title": "Future Tech Summit", "category": "Conference", "venue": "Convention Centre, Mohali", "eventTime": "2027-01-11T14:00:00Z", "priceCents": 99900, "available": 96, "total": 96},
    {"id": 3, "title": "The Laugh Room", "category": "Comedy", "venue": "City Auditorium, Chandigarh", "eventTime": "2027-01-18T18:00:00Z", "priceCents": 79900, "available": 96, "total": 96},
]
SEATS = [{"id": i + 1, "number": chr(65 + i // 12) + str(i % 12 + 1), "status": "AVAILABLE"} for i in range(96)]
BOOKINGS = []
ATTEMPTS = []
NOW = "2026-12-21T12:00:00Z"

def make_handler(service):
    class Handler(BaseHTTPRequestHandler):
        def log_message(self, *_):
            pass

        def reply(self, code, body=None):
            self.send_response(code)
            self.send_header("Content-Type", "application/json")
            self.end_headers()
            if body is not None:
                self.wfile.write(json.dumps(body).encode())

        def body(self):
            return json.loads(self.rfile.read(int(self.headers.get("Content-Length", "0"))) or "{}")

        def authenticated(self):
            return self.headers.get("Authorization") == "Bearer " + USER["token"]

        def do_GET(self):
            if service == "booking":
                if self.path == "/api/events":
                    EVENTS[0]["available"] = sum(s["status"] == "AVAILABLE" for s in SEATS)
                    self.reply(200, EVENTS)
                    return
                if self.path.startswith("/api/events/") and self.path.endswith("/seats"):
                    self.reply(200, SEATS)
                    return
                if self.authenticated() and self.path == "/api/bookings":
                    self.reply(200, BOOKINGS)
                    return
                if self.authenticated() and self.path.endswith("/audit"):
                    self.reply(200, [{"action": "BOOKING_CONFIRMED", "createdAt": NOW}])
                    return
            if service == "notification" and self.path == "/api/notifications" and self.authenticated():
                self.reply(200, [{"id": "notification1", "bookingId": "booking1", "kind": "BOOKING_CONFIRMED", "message": "Your ticket is confirmed.", "createdAt": NOW}])
                return
            self.reply(404, {"message": "Unrecognized route: " + self.path})

        def do_POST(self):
            payload = self.body()
            if service == "user" and self.path in ("/api/users", "/api/users/login"):
                if payload.get("email") != USER["email"] or not payload.get("password"):
                    self.reply(400, {"message": "Missing credentials"})
                else:
                    self.reply(201 if self.path == "/api/users" else 200, USER)
                return
            if service == "user" and self.path == "/api/users/logout" and self.authenticated():
                self.reply(204)
                return
            if service == "booking" and self.path == "/api/bookings" and self.authenticated():
                key = self.headers.get("Idempotency-Key")
                if not key or not payload.get("seatId") or payload["paymentMode"] not in ("APPROVE", "DECLINE"):
                    self.reply(400, {"message": "Invalid reservation payload"})
                    return
                ATTEMPTS.append((key, payload))
                if len(ATTEMPTS) == 1:
                    self.reply(503, {"message": "Temporary unavailability"})
                    return
                if len(ATTEMPTS) == 2 and ATTEMPTS[0] != ATTEMPTS[1]:
                    self.reply(400, {"message": "Retry key changed"})
                    return
                approved = payload["paymentMode"] == "APPROVE"
                booking = {
                    "id": "booking" + str(len(BOOKINGS) + 1), "userId": USER["userId"], "seatId": payload["seatId"],
                    "amountCents": 149900, "status": "CONFIRMED" if approved else "FAILED",
                    "refundStatus": "NONE", "createdAt": NOW, "paymentMode": payload["paymentMode"],
                }
                BOOKINGS.insert(0, booking)
                if approved:
                    SEATS[payload["seatId"] - 1]["status"] = "BOOKED"
                self.reply(202, {**booking, "status": "PENDING"})
                return
            self.reply(404, {"message": "Unrecognized route: " + self.path})

    return Handler

def free_port():
    with socket.socket() as s:
        s.bind(("127.0.0.1", 0))
        return s.getsockname()[1]

def main():
    servers = []
    process = None
    try:
        for service in ("user", "booking", "notification"):
            server = ThreadingHTTPServer(("127.0.0.1", 0), make_handler(service))
            threading.Thread(target=server.serve_forever, daemon=True).start()
            servers.append(server)
        port = free_port()
        base = "http://127.0.0.1:" + str(port)
        env = os.environ | dict(zip(
            ("TICKETFLOW_USER_URL", "TICKETFLOW_BOOKING_URL", "TICKETFLOW_NOTIFICATION_URL"),
            ("http://127.0.0.1:" + str(server.server_port) for server in servers),
        ))
        process = subprocess.Popen(["npm", "run", "preview", "--", "--host", "127.0.0.1", "--port", str(port)],
                                   cwd=ROOT, env=env, start_new_session=True)
        for _ in range(100):
            try:
                with urlopen(base, timeout=1):
                    break
            except OSError:
                time.sleep(.1)
        else:
            raise RuntimeError("Vite preview did not start")
        with sync_playwright() as playwright:
            launch = {"args": ["--no-sandbox", "--disable-dev-shm-usage", "--no-zygote", "--single-process"]}
            if os.getenv("CHROMIUM_PATH"):
                launch["executable_path"] = os.environ["CHROMIUM_PATH"]
            browser = playwright.chromium.launch(**launch)
            page = browser.new_page(viewport={"width": 1366, "height": 900})
            errors = []
            page.on("pageerror", lambda error: errors.append(str(error)))
            page.goto(base)
            expect(page.get_by_role("heading", name="Indie Nights Live")).to_be_visible()
            screenshot_dir = os.getenv("TICKETFLOW_SCREENSHOT_DIR")
            if screenshot_dir:
                Path(screenshot_dir).mkdir(parents=True, exist_ok=True)
                page.screenshot(path=str(Path(screenshot_dir) / "discover.png"), full_page=True)
            page.get_by_role("searchbox", name="Search events").fill("comedy")
            expect(page.get_by_role("heading", name="The Laugh Room")).to_be_visible()
            expect(page.get_by_role("heading", name="Indie Nights Live")).to_have_count(0)
            page.get_by_role("searchbox", name="Search events").fill("")
            page.get_by_role("button", name="Music", exact=True).click()
            expect(page.get_by_role("heading", name="Future Tech Summit")).to_have_count(0)
            page.get_by_role("button", name="Choose seats").click()
            page.get_by_role("button", name="Seat A1, AVAILABLE", exact=True).click()
            expect(page.get_by_role("button", name="Reserve & pay")).to_be_enabled()
            if screenshot_dir:
                page.screenshot(path=str(Path(screenshot_dir) / "seats.png"), full_page=True)
            page.get_by_role("button", name="Reserve & pay").click()
            page.get_by_role("button", name="Create an account").click()
            page.get_by_label("Name", exact=True).fill(USER["name"])
            page.get_by_label("Email address").fill(USER["email"])
            page.get_by_label("Password").fill("Password123!")
            page.get_by_role("button", name="Create account").click()
            expect(page.get_by_role("dialog")).to_have_count(0)
            page.get_by_role("button", name="Reserve & pay").click()
            expect(page.get_by_text("Temporary unavailability", exact=False)).to_be_visible()
            page.get_by_role("button", name="Retry reservation").click()
            expect(page.get_by_role("heading", name="My tickets")).to_be_visible()
            expect(page.get_by_text("Confirmed", exact=True)).to_be_visible()
            assert ATTEMPTS[0] == ATTEMPTS[1], ATTEMPTS
            page.get_by_role("button", name="View audit trail").click()
            expect(page.get_by_text("Booking Confirmed", exact=True)).to_be_visible()
            page.get_by_role("button", name="Notifications", exact=True).click()
            expect(page.get_by_text("Your ticket is confirmed.")).to_be_visible()
            page.get_by_role("button", name="Discover", exact=True).click()
            page.get_by_role("button", name="Music", exact=True).click()
            page.get_by_role("button", name="Choose seats").click()
            expect(page.get_by_role("button", name="Seat A1, BOOKED", exact=True)).to_be_disabled()
            page.get_by_role("button", name="Seat A2, AVAILABLE", exact=True).click()
            page.get_by_label("Demo payment outcome").select_option("DECLINE")
            page.get_by_role("button", name="Reserve & pay").click()
            expect(page.get_by_text("Failed", exact=True)).to_be_visible()
            assert ATTEMPTS[-1][1]["paymentMode"] == "DECLINE"
            page.get_by_role("button", name="Sign out · Demo Patron").click()
            expect(page.get_by_text("Sign in to see your bookings.")).to_be_visible()
            page.set_viewport_size({"width": 390, "height": 844})
            page.get_by_role("button", name="Discover", exact=True).click()
            expect(page.get_by_role("heading", name="Indie Nights Live")).to_be_visible()
            assert page.evaluate("document.documentElement.scrollWidth <= window.innerWidth"), "Mobile horizontal overflow"
            if screenshot_dir:
                page.screenshot(path=str(Path(screenshot_dir) / "mobile.png"), full_page=True)
            assert not errors, errors
            browser.close()
        print("PASS: React browser flow, responsive layout, search/filter, registration, seat selection, idempotent retry, confirmed/failed bookings, audit trail, notifications and sign-out.")
    finally:
        if process is not None and process.poll() is None:
            os.killpg(process.pid, signal.SIGTERM)
            process.wait(timeout=10)
        for server in servers:
            server.shutdown()
            server.server_close()

if __name__ == "__main__":
    main()
