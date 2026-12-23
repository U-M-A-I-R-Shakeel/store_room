#!/usr/bin/env python3
"""A small simulated store room server for testing sync. All data is sample data.

It holds its own copy of every item's expected quantity (loaded from
app/src/main/assets/sample_items.csv) and accepts count lines from the app.
If the phone's expected quantity for an item differs from the server's, it
answers 409 Conflict so the store keeper can choose which number wins.

    python3 tools/mock_server.py                 # http://0.0.0.0:8080
    python3 tools/mock_server.py --port 9000
    python3 tools/mock_server.py --no-conflicts  # server starts equal to the phone

Only Python 3 is needed. See "Mock sync server" in README.md for the endpoints.
"""
import argparse
import csv
import json
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
ITEMS_CSV = ROOT / "app/src/main/assets/sample_items.csv"

# Items whose server quantity starts different from the phone's, as if a
# delivery or an issue had been recorded on the server. Gives conflicts to try.
SEEDED_CHANGES = {"STA-001": +10, "SPO-003": +2, "CLN-003": -20}

COUNT_FIELDS = {
    "line_id": str, "session_id": str, "item_code": str, "counted_quantity": int,
    "phone_expected_quantity": int, "counted_at": int, "counted_by": str,
}


class Store:
    """Everything the server knows. One lock, because requests run on threads."""

    def __init__(self, conflicts=True):
        self.lock = threading.RLock()  # re-entrant: handlers hold it while replying
        self.conflicts = conflicts
        self.reset()

    def reset(self):
        with open(ITEMS_CSV, newline="", encoding="utf-8") as f:
            self.items = {row["code"]: {"code": row["code"], "name": row["name"], "unit": row["unit"],
                                        "expected_quantity": int(row["expected_quantity"])}
                          for row in csv.DictReader(f)}
        if self.conflicts:
            for code, change in SEEDED_CHANGES.items():
                self.items[code]["expected_quantity"] = max(0, self.items[code]["expected_quantity"] + change)
        self.count_lines = {}   # line_id -> accepted line
        self.log = []           # every request, newest last
        self.fail_next = 0      # admin: fail this many count requests
        self.fail_status = 500


store = Store()


class Handler(BaseHTTPRequestHandler):
    server_version = "StoreRoomMock/1.0"

    # ---- helpers -------------------------------------------------------
    def send_json(self, status, body):
        data = json.dumps(body, indent=2).encode()
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)
        with store.lock:
            store.log.append({"at": int(time.time() * 1000), "method": self.command, "path": self.path,
                              "status": status})
            del store.log[:-500]

    def read_json(self):
        length = int(self.headers.get("Content-Length") or 0)
        try:
            body = json.loads(self.rfile.read(length) or b"{}")
        except json.JSONDecodeError:
            return None
        return body if isinstance(body, dict) else None

    def read_count_line(self, body):
        """Returns (line, error message)."""
        line = {}
        for name, kind in COUNT_FIELDS.items():
            value = body.get(name)
            if not isinstance(value, kind) or isinstance(value, bool):
                return None, f"'{name}' is missing or not a {kind.__name__}"
            line[name] = value
        if line["counted_quantity"] < 0:
            return None, "'counted_quantity' must not be negative"
        return line, None

    def log_message(self, fmt, *args):  # one tidy line per request
        print(f"{self.command} {self.path} -> {args[1] if len(args) > 1 else ''}")

    # ---- routes --------------------------------------------------------
    def do_GET(self):
        parts = self.path.strip("/").split("/")
        with store.lock:
            if self.path == "/health":
                return self.send_json(200, {"status": "ok"})
            if self.path == "/items":
                return self.send_json(200, list(store.items.values()))
            if len(parts) == 2 and parts[0] == "items":
                item = store.items.get(parts[1])
                return self.send_json(200, item) if item else self.send_json(404, {"error": "no such item"})
            if self.path == "/count-lines":
                return self.send_json(200, list(store.count_lines.values()))
            if self.path == "/log":
                return self.send_json(200, store.log[-100:])
        self.send_json(404, {"error": "not found"})

    def do_POST(self):
        body = self.read_json()
        if body is None:
            return self.send_json(400, {"error": "body must be a JSON object"})
        parts = self.path.strip("/").split("/")

        if self.path == "/count-lines":
            return self.post_count_line(body, resolution=None)
        if self.path == "/count-lines/resolve":
            winner = body.get("winner")
            if winner not in ("phone", "server") or not isinstance(body.get("expected_quantity"), int):
                return self.send_json(400, {"error": "'winner' must be phone or server, with 'expected_quantity'"})
            return self.post_count_line(body, resolution=winner)

        # Admin endpoints, for setting up test situations.
        with store.lock:
            if len(parts) == 3 and parts[:2] == ["admin", "items"]:
                item = store.items.get(parts[2])
                quantity = body.get("expected_quantity")
                if not item:
                    return self.send_json(404, {"error": "no such item"})
                if not isinstance(quantity, int) or quantity < 0:
                    return self.send_json(400, {"error": "'expected_quantity' must be a whole number >= 0"})
                item["expected_quantity"] = quantity
                return self.send_json(200, item)
            if self.path == "/admin/fail-next":
                store.fail_next = int(body.get("count", 1))
                store.fail_status = int(body.get("status", 500))
                return self.send_json(200, {"fail_next": store.fail_next, "status": store.fail_status})
            if self.path == "/admin/reset":
                store.reset()
                return self.send_json(200, {"status": "reset"})
        self.send_json(404, {"error": "not found"})

    def post_count_line(self, body, resolution):
        line, error = self.read_count_line(body)
        if error:
            return self.send_json(400, {"error": error})
        with store.lock:
            if store.fail_next > 0:
                store.fail_next -= 1
                return self.send_json(store.fail_status, {"error": "simulated server failure"})
            item = store.items.get(line["item_code"])
            if not item:
                return self.send_json(404, {"error": f"no item with code {line['item_code']}"})
            if resolution == "phone":
                item["expected_quantity"] = body["expected_quantity"]
            server_expected = item["expected_quantity"]
            if resolution is None and line["phone_expected_quantity"] != server_expected:
                return self.send_json(409, {
                    "result": "conflict", "item_code": item["code"],
                    "server_expected_quantity": server_expected,
                    "phone_expected_quantity": line["phone_expected_quantity"],
                })
            line["resolution"] = resolution
            line["received_at"] = int(time.time() * 1000)
            store.count_lines[line["line_id"]] = line
        self.send_json(200, {"result": "accepted", "item_code": item["code"],
                             "server_expected_quantity": server_expected})


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--host", default="0.0.0.0")
    parser.add_argument("--port", type=int, default=8080)
    parser.add_argument("--no-conflicts", action="store_true", help="start with the same quantities as the phone")
    args = parser.parse_args()
    store.conflicts = not args.no_conflicts
    store.reset()
    if store.conflicts:
        print("Server quantities differ from the phone for: " + ", ".join(
            f"{code} ({store.items[code]['expected_quantity']})" for code in SEEDED_CHANGES))
    print(f"Mock store room server on http://{args.host}:{args.port}  (emulator: http://10.0.2.2:{args.port})")
    ThreadingHTTPServer((args.host, args.port), Handler).serve_forever()


if __name__ == "__main__":
    main()
