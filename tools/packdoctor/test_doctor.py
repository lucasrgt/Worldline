"""Regression cases for dependency-preserving reduction and minimality."""

import itertools
from pathlib import Path
import tempfile
import unittest

from doctor import minimize
from pack_model import InvalidPack, Model


def pack(order, deps=None):
    deps = deps or {}
    return {
        "mods": {
            key: {"archive": key, "sha256": key, "requires": deps.get(key, [])}
            for key in order
        },
        "order": list(order),
        "config": {},
    }


class DoctorTest(unittest.TestCase):
    def test_removals_remain_together(self):
        old = pack(["core", "ext", "other"], {"ext": ["core"]})
        model = Model(old, pack(["other"]))
        with self.assertRaises(InvalidPack):
            model.resolve([0])
        self.assertEqual(model.resolve([0, 1])["order"], ["other"])

    def test_two_distinct_minima(self):
        # The five-element input fails with a group of three, or with the unrelated pair.
        fails = lambda selected: {0, 1, 2}.issubset(selected) or {3, 4}.issubset(
            selected
        )
        self.assertEqual(minimize(5, fails), (3, 4))

    def test_order_changes_have_coherent_endpoints(self):
        for order in itertools.permutations("abcd"):
            before = pack("abcd")
            after = pack(order)
            model = Model(before, after)
            self.assertEqual(model.resolve([]), before)
            self.assertEqual(model.resolve(range(len(model.changes))), after)
        reversed_model = Model(pack("abc"), pack("cba"))
        with self.assertRaises(InvalidPack):
            reversed_model.resolve([1])

    def test_property_deletion_and_same_bytes_at_different_path(self):
        before = pack(["one"])
        after = pack(["one"])
        after["mods"]["one"]["archive"] = "elsewhere"
        before["config"] = {"game": {"properties": {"on": "yes", "unused": ""}}}
        after["config"] = {"game": {"properties": {"on": "no"}}}
        model = Model(before, after)
        self.assertEqual(len(model.changes), 2)
        self.assertEqual(
            model.resolve([1])["config"]["game"]["properties"], {"on": "yes"}
        )


if __name__ == "__main__":
    unittest.main()
