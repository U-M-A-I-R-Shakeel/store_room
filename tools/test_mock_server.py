#!/usr/bin/env python3
"""Tests for tools/mock_server.py.   python3 -m unittest tools/test_mock_server.py"""
import json
import sys
import threading
import unittest
import urllib.error
import urllib.request
from http.server import ThreadingHTTPServer
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import mock_server  # noqa: E402


class MockServerTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        mock_server.Handler.log_message = lambda *a: None
        cls.httpd = ThreadingHTTPServer(("127.0.0.1", 0), mock_server.Handler)
        cls.url = f"http://127.0.0.1:{cls.httpd.server_port}"
        threading.Thread(target=cls.httpd.serve_forever, daemon=True).start()

    @classmethod
    def tearDownClass(cls):
        cls.httpd.shutdown()

    def setUp(self):
        mock_server.store.conflicts = True
        mock_server.store.reset()

    def call(self, method, path, body=None):
        data = json.dumps(body).encode() if body is not None else None
        request = urllib.request.Request(self.url + path, data=data, method=method,
                                         headers={"Content-Type": "application/json"})
        try:
            with urllib.request.urlopen(request) as response:
                return response.status, json.loads(response.read())
        except urllib.error.HTTPError as e:
            return e.code, json.loads(e.read())

    def line(self, code="ART-001", phone_expected=4, counted=3, line_id=None):
        return {"line_id": line_id or f"s1:{code}", "session_id": "s1", "item_code": code,
                "counted_quantity": counted, "phone_expected_quantity": phone_expected,
                "counted_at": 1, "counted_by": "Test"}

    def test_health_and_items(self):
        self.assertEqual((200, {"status": "ok"}), self.call("GET", "/health"))
        status, items = self.call("GET", "/items")
        self.assertEqual(60, len(items))
        self.assertEqual(37, self.call("GET", "/items/STA-001")[1]["expected_quantity"])  # 27 + 10

    def test_matching_line_is_accepted(self):
        status, body = self.call("POST", "/count-lines", self.line("ART-001", phone_expected=4))
        self.assertEqual(200, status)
        self.assertEqual({"result": "accepted", "item_code": "ART-001", "server_expected_quantity": 4}, body)
        self.assertEqual(1, len(self.call("GET", "/count-lines")[1]))

    def test_different_expected_quantity_is_a_conflict(self):
        status, body = self.call("POST", "/count-lines", self.line("STA-001", phone_expected=27))
        self.assertEqual(409, status)
        self.assertEqual(37, body["server_expected_quantity"])
        self.assertEqual(27, body["phone_expected_quantity"])
        self.assertEqual([], self.call("GET", "/count-lines")[1])

    def test_phone_wins_updates_the_server(self):
        body = dict(self.line("STA-001", phone_expected=27), winner="phone", expected_quantity=27)
        self.assertEqual(200, self.call("POST", "/count-lines/resolve", body)[0])
        self.assertEqual(27, self.call("GET", "/items/STA-001")[1]["expected_quantity"])

    def test_server_wins_keeps_the_server_number(self):
        body = dict(self.line("STA-001", phone_expected=37), winner="server", expected_quantity=37)
        status, reply = self.call("POST", "/count-lines/resolve", body)
        self.assertEqual((200, 37), (status, reply["server_expected_quantity"]))
        self.assertEqual(37, self.call("GET", "/items/STA-001")[1]["expected_quantity"])

    def test_bad_requests(self):
        self.assertEqual(400, self.call("POST", "/count-lines", {"item_code": "ART-001"})[0])
        self.assertEqual(404, self.call("POST", "/count-lines", self.line("NOPE-001"))[0])
        bad = dict(self.line(), counted_quantity=-1)
        self.assertEqual(400, self.call("POST", "/count-lines", bad)[0])

    def test_admin_can_change_a_quantity_and_simulate_failures(self):
        self.call("POST", "/admin/items/ART-001", {"expected_quantity": 99})
        self.assertEqual(409, self.call("POST", "/count-lines", self.line("ART-001", phone_expected=4))[0])
        self.call("POST", "/admin/fail-next", {"count": 1, "status": 503})
        self.assertEqual(503, self.call("POST", "/count-lines", self.line("ART-002", phone_expected=9))[0])
        self.assertEqual(200, self.call("POST", "/count-lines", self.line("ART-002", phone_expected=9))[0])

    def test_sending_the_same_line_twice_is_harmless(self):
        self.call("POST", "/count-lines", self.line("ART-001", phone_expected=4))
        self.call("POST", "/count-lines", self.line("ART-001", phone_expected=4))
        self.assertEqual(1, len(self.call("GET", "/count-lines")[1]))


if __name__ == "__main__":
    unittest.main()
