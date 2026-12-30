"""Unit tests for the A/B benchmark statistics and parsing helpers."""

from __future__ import annotations

import importlib.util
import math
import sys
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
BENCH_AB = ROOT / "scripts" / "bench-ab.py"


def load_bench_ab():
    spec = importlib.util.spec_from_file_location("bench_ab", BENCH_AB)
    module = importlib.util.module_from_spec(spec)
    assert spec.loader is not None
    sys.modules[spec.name] = module
    spec.loader.exec_module(module)
    return module


class BenchAbStatisticsTest(unittest.TestCase):
    def setUp(self) -> None:
        self.mod = load_bench_ab()

    def test_t_critical_table_and_interpolation(self) -> None:
        self.assertEqual(self.mod.t_critical(1), 12.706)
        self.assertEqual(self.mod.t_critical(7), 2.365)
        self.assertEqual(self.mod.t_critical(200), 1.960)
        with self.assertRaises(ValueError):
            self.mod.t_critical(0)
        interpolated = self.mod.t_critical(50)
        self.assertGreater(interpolated, 2.000)
        self.assertLess(interpolated, 2.021)

    def test_summarize_constant_series_has_zero_width_interval(self) -> None:
        mean, sd, lo, hi = self.mod.summarize([100.0, 100.0, 100.0])
        self.assertAlmostEqual(mean, 100.0)
        self.assertEqual(sd, 0.0)
        self.assertAlmostEqual(lo, 100.0)
        self.assertAlmostEqual(hi, 100.0)

    def test_summarize_uses_sample_stdev(self) -> None:
        mean, sd, lo, hi = self.mod.summarize([10.0, 20.0, 30.0])
        self.assertAlmostEqual(mean, 20.0)
        self.assertAlmostEqual(sd, 10.0)
        self.assertAlmostEqual(lo, 20.0 - self.mod.t_critical(2) * 10.0 / math.sqrt(3))
        self.assertAlmostEqual(hi, 20.0 + self.mod.t_critical(2) * 10.0 / math.sqrt(3))

    def test_paired_ratio_geometric_mean_and_ci(self) -> None:
        a = [100.0, 100.0, 100.0]
        b = [200.0, 200.0, 200.0]
        ratio, lo, hi = self.mod.paired_ratio(a, b)
        self.assertAlmostEqual(ratio, 2.0)
        self.assertAlmostEqual(lo, 2.0)
        self.assertAlmostEqual(hi, 2.0)

        a = [100.0, 100.0, 100.0]
        b = [150.0, 200.0, 250.0]
        ratio, lo, hi = self.mod.paired_ratio(a, b)
        expected = math.exp(sum(math.log(v / 100.0) for v in b) / 3.0)
        self.assertAlmostEqual(ratio, expected)
        self.assertLess(lo, ratio)
        self.assertGreater(hi, ratio)

    def test_paired_ratio_ignores_non_positive_pairs(self) -> None:
        ratio, lo, hi = self.mod.paired_ratio([0.0, 100.0], [100.0, 150.0])
        self.assertAlmostEqual(ratio, 1.5)
        self.assertAlmostEqual(lo, 1.5)
        self.assertAlmostEqual(hi, 1.5)
        for value in self.mod.paired_ratio([0.0], [1.0]):
            self.assertTrue(math.isnan(value))

    def test_preflight_and_bust_body_shape(self) -> None:
        # Pure logic check: URI parsing rejects missing explicit port.
        self.assertEqual(self.mod.parse_base("http://127.0.0.1:18081"), ("127.0.0.1", 18081))
        with self.assertRaises(SystemExit):
            self.mod.parse_base("http://127.0.0.1")
        self.assertEqual(self.mod.STATIC_ENDPOINTS, {
            "version", "theme", "a (static)", "a (static + jwt)", "d (static)", "gallery (static)"
        })
        self.assertIsNone(self.mod.preflight_body("GET", False))
        self.assertEqual(self.mod.preflight_body("POST", False), b"{}")
        bust_body = self.mod.preflight_body("POST", True)
        self.assertIsNotNone(bust_body)
        self.assertEqual(bust_body, b'{"_b":"preflight"}')
        self.assertNotRegex(bust_body.decode(), r'^\{"_b":"\d{16}"\}$')

    def test_parse_bench_output_with_and_without_latency(self) -> None:
        line = (
            "POST /content/pos: 50123 req/s (1000 req, 0 errors, 23410 B/resp) "
            "p50=120us p95=500us p99=900us max=1200us mean=180us"
        )
        rate, errors, bytes_per, latency = self.mod.parse_bench_output(line)
        self.assertEqual(rate, 50123.0)
        self.assertEqual(errors, 0)
        self.assertEqual(bytes_per, 23410.0)
        self.assertEqual(latency, {"p50_us": 120.0, "p95_us": 500.0, "p99_us": 900.0, "mean_us": 180.0})
        legacy = "POST /content/a: 60000 req/s (1000 req, 0 errors, 986 B/resp)"
        rate, errors, bytes_per, latency = self.mod.parse_bench_output(legacy)
        self.assertEqual((rate, errors, bytes_per), (60000.0, 0, 986.0))
        self.assertEqual(latency, {"p50_us": None, "p95_us": None, "p99_us": None, "mean_us": None})
        with self.assertRaises(ValueError):
            self.mod.parse_bench_output("not a bench line")

    def test_paired_ratio_validation_and_nan_resolution(self) -> None:
        with self.assertRaises(ValueError):
            self.mod.paired_ratio([1.0], [1.0, 2.0])
        self.assertFalse(self.mod.is_resolved(float("nan"), 2.0))
        self.assertFalse(self.mod.is_resolved(0.9, 1.1))
        self.assertTrue(self.mod.is_resolved(1.01, 1.2))

    def test_sequence_counter_is_deterministic_and_non_overlapping(self) -> None:
        first = self.mod.SequenceCounter(start=1)
        second = self.mod.SequenceCounter(start=1)
        self.assertEqual([first.next(), first.next()], [second.next(), second.next()])
        bases = [first.next(), first.next()]
        self.assertEqual(len(set(bases)), 2)
        self.assertTrue(all(0 <= base < 10_000_000_000_000_000 for base in bases))


if __name__ == "__main__":
    unittest.main()
