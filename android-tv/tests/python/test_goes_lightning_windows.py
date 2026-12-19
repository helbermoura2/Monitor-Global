"""Evolucao GLM 3x5: fatias dos mesmos arquivos, cobertura honesta."""
import collections
import importlib.util
import pathlib
import sys
import types
import unittest
from datetime import datetime, timedelta, timezone

# netCDF4/numpy nao sao necessarios para a logica de janelas.
sys.modules.setdefault("netCDF4", types.SimpleNamespace(Dataset=object))
sys.modules.setdefault("numpy", types.SimpleNamespace())

ROOT = pathlib.Path(__file__).resolve().parents[3]
spec = importlib.util.spec_from_file_location(
    "update_goes_lightning", ROOT / "tools" / "update-goes-lightning.py")
module = importlib.util.module_from_spec(spec)
spec.loader.exec_module(module)


def window(sample, timestamps, expected):
    return {
        "start": int(timestamps[0].timestamp() * 1000),
        "end": int((timestamps[-1] + timedelta(seconds=20)).timestamp() * 1000),
        "files": len(timestamps), "expected": expected,
        "cells": [[x / 4 + .125, y / 4 + .125, count]
                  for (x, y), count in sorted(sample.items())],
    }


class SliceWindowsTest(unittest.TestCase):
    def test_three_full_slices_become_windows5(self):
        base = datetime(2026, 12, 19, 12, 0, tzinfo=timezone.utc)
        slices = [collections.Counter({(-187, -95): i + 1}) for i in range(3)]
        times = [[base + timedelta(minutes=5 * i, seconds=20 * j)
                  for j in range(15)] for i in range(3)]
        windows = module.slice_windows(slices, times, window)
        self.assertEqual(3, len(windows))
        self.assertEqual([15, 15, 15], [w["expected"] for w in windows])
        for first, second in zip(windows, windows[1:]):
            self.assertEqual(first["end"], second["start"])
        self.assertEqual(5 * 60 * 1000, windows[0]["end"] - windows[0]["start"])

    def test_weak_slice_omits_windows5_entirely(self):
        base = datetime(2026, 12, 19, 12, 0, tzinfo=timezone.utc)
        slices = [collections.Counter() for _ in range(3)]
        times = [[base + timedelta(seconds=20 * j) for j in range(15)],
                 [base + timedelta(minutes=5, seconds=20 * j) for j in range(12)],
                 [base + timedelta(minutes=10, seconds=20 * j) for j in range(15)]]
        self.assertIsNone(module.slice_windows(slices, times, window))


if __name__ == "__main__":
    unittest.main()
