"""Compile and run scripts/bench-http.c against a tiny local HTTP server."""

from __future__ import annotations

import importlib.util
import json
import os
import shutil
import socket
import subprocess
import sys
import tempfile
import threading
import unittest
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
BENCH_C = ROOT / "scripts" / "bench-http.c"
BENCH_AB = ROOT / "scripts" / "bench-ab.py"


def load_bench_ab():
    spec = importlib.util.spec_from_file_location("bench_ab_http_test", BENCH_AB)
    module = importlib.util.module_from_spec(spec)
    assert spec.loader is not None
    sys.modules[spec.name] = module
    spec.loader.exec_module(module)
    return module


class RecordingServer:
    def __init__(self) -> None:
        self.bodies: list[str] = []
        self.lock = threading.Lock()
        outer = self

        class Handler(BaseHTTPRequestHandler):
            protocol_version = "HTTP/1.1"

            def log_message(self, format, *args):  # noqa: A002
                pass

            def do_POST(self):
                length = int(self.headers.get("Content-Length", "0"))
                body = self.rfile.read(length).decode("utf-8")
                with outer.lock:
                    outer.bodies.append(body)
                payload = b'{"id":"p","type":"TEXT","data":"ok"}'
                self.send_response(200)
                self.send_header("Content-Type", "application/json")
                self.send_header("Content-Length", str(len(payload)))
                self.end_headers()
                self.wfile.write(payload)

        self.httpd = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
        self.httpd.daemon_threads = True
        self.thread = threading.Thread(target=self.httpd.serve_forever, daemon=True)
        self.port = self.httpd.server_address[1]

    def __enter__(self):
        self.thread.start()
        return self

    def __exit__(self, exc_type, exc, tb):
        self.httpd.shutdown()
        self.httpd.server_close()
        self.thread.join(timeout=2)


@unittest.skipUnless(shutil.which(os.environ.get("CC", "cc")), "C compiler not available")
class BenchHttpTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls) -> None:
        cls.tmp = Path(tempfile.mkdtemp(prefix="sdui-bench-http-test."))
        cls.binary = cls.tmp / "bench-http"
        cc = os.environ.get("CC", "cc")
        result = subprocess.run(
            [cc, "-O2", "-pthread", "-o", str(cls.binary), str(BENCH_C)],
            capture_output=True,
            text=True,
        )
        if result.returncode != 0:
            raise RuntimeError(result.stderr)
        cls.mod = load_bench_ab()

    @classmethod
    def tearDownClass(cls) -> None:
        shutil.rmtree(cls.tmp, ignore_errors=True)

    def run_bench(self, path: str, seconds: str, concurrency: int, bust: int, base: int) -> str:
        result = subprocess.run(
            [
                str(self.binary), "127.0.0.1", str(self.server.port), "POST", path, "-",
                seconds, str(concurrency), str(bust), str(base),
            ],
            capture_output=True,
            text=True,
            timeout=15,
        )
        self.assertEqual(result.returncode, 0, result.stderr)
        return result.stdout.strip()

    def test_bust_bodies_are_unique_valid_and_offset_by_base(self) -> None:
        base = 123_456_789_012_345
        with RecordingServer() as server:
            self.server = server
            line = self.run_bench("/content/x", "0.15", 2, 1, base)
            rate, errors, bytes_per, latency = self.mod.parse_bench_output(line)
            self.assertGreater(rate, 0)
            self.assertEqual(errors, 0)
            self.assertEqual(bytes_per, 36)
            self.assertIsNotNone(latency["p50_us"])
            bodies = list(server.bodies)
            self.assertGreater(len(bodies), 10)
            self.assertEqual(len(bodies), len(set(bodies)))
            values = []
            for body in bodies:
                parsed = json.loads(body)
                self.assertEqual(set(parsed.keys()), {"_b"})
                self.assertEqual(len(parsed["_b"]), 16)
                self.assertTrue(parsed["_b"].isdigit())
                values.append(int(parsed["_b"]))
            self.assertGreaterEqual(min(values), base)
            self.assertLess(max(values), base + 10_000_000_000_000)

            second_line = self.run_bench("/content/x", "0.15", 2, 1, base + 10_000_000_000_000)
            _, second_errors, _, _ = self.mod.parse_bench_output(second_line)
            self.assertEqual(second_errors, 0)
            second_bodies = set(server.bodies[len(bodies):])
            self.assertTrue(second_bodies.isdisjoint(set(bodies)))

    def test_plain_body_and_error_handling(self) -> None:
        with RecordingServer() as server:
            self.server = server
            line = self.run_bench("/content/y", "0.1", 1, 0, 0)
            _, errors, _, _ = self.mod.parse_bench_output(line)
            self.assertEqual(errors, 0)
            self.assertTrue(server.bodies)
            self.assertTrue(all(body == "{}" for body in server.bodies))

    def test_connection_refused_is_reported_as_errors(self) -> None:
        probe = socket.socket()
        probe.bind(("127.0.0.1", 0))
        port = probe.getsockname()[1]
        probe.close()
        result = subprocess.run(
            [str(self.binary), "127.0.0.1", str(port), "POST", "/x", "-", "0.05", "1", "0", "0"],
            capture_output=True,
            text=True,
            timeout=15,
        )
        self.assertEqual(result.returncode, 0, result.stderr)
        _, errors, _, _ = self.mod.parse_bench_output(result.stdout.strip())
        self.assertGreater(errors, 0)


if __name__ == "__main__":
    unittest.main()
