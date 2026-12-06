import importlib.util
import json
import tempfile
import unittest
from pathlib import Path

SCRIPT = Path(__file__).resolve().parents[2] / "tools/check-cap-publication.py"
SPEC = importlib.util.spec_from_file_location("cap_publication", SCRIPT)
CAP = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(CAP)


class CapPublicationTest(unittest.TestCase):
    def test_requires_strictly_newer_collection_and_monotonic_feed_time(self):
        self.assertTrue(CAP.can_publish((10000, 9000), (9999, 9000), 10000))
        self.assertFalse(CAP.can_publish((10000, 9000), (10000, 9000), 10000))
        self.assertFalse(CAP.can_publish((9999, 9000), (10000, 9000), 10000))
        self.assertFalse(CAP.can_publish((10000, 8999), (9999, 9000), 10000))
        with self.assertRaises(ValueError):
            CAP.can_publish((10000, 9000), (9999, 9000), 910000)

    def test_rejects_partial_or_mixed_collection(self):
        with tempfile.TemporaryDirectory() as path:
            data = {"version": 1, "source": CAP.SOURCE, "alerts": [],
                    "checkedAt": 10000, "updatedAt": 9000}
            national, local = (Path(path) / name for name in CAP.FILES)
            national.write_text(json.dumps(dict(data, scope="BRASIL")))
            with self.assertRaises(OSError):
                CAP.stamps(path)
            local.write_text(json.dumps(dict(data, municipality="3550308", checkedAt=9000)))
            with self.assertRaises(ValueError):
                CAP.stamps(path)
            local.write_text(json.dumps(dict(data, municipality="3550308")))
            self.assertEqual(CAP.stamps(path), (10000, 9000))
