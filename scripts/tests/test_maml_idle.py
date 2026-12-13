# SPDX-License-Identifier: Apache-2.0
import runpy
import unittest
from pathlib import Path

summarize = runpy.run_path(str(Path(__file__).parents[1] / "perfetto/maml-idle.py"))[
    "summarize"
]


def line(text, tag="flutter", pid=42):
    return f"12-13 15:14:20.557 {pid} 5104 I {tag} : {text}"


class MamlIdleTest(unittest.TestCase):
    def test_uses_latest_interval_and_drawer_state(self):
        rates, resumed, seen, reasons = summarize(
            [
                line(
                    "init_maml with info : MamlInfo { id: 5, path: private, inner_path: Some(x)",
                    "rust_maml_sdk",
                ),
                line("Maml:5 updateRefreshInterval:1000ms"),
                line("Maml:5 updateRefreshInterval:0ms"),
                line("Maml:9 updateRefreshInterval:33ms"),
                line(
                    "MamlIconWidget _refreshMamlState: app drawer_0_key isResume=true reason=initialResume"
                ),
                line(
                    "MamlIconWidget _refreshMamlState: app drawer_0_key isResume=false reason=visibilityDetector"
                ),
                line(
                    "MamlVisibility | resume | tag=sd_maml_cell_1 reason=executeResume withAction=true"
                ),
            ]
        )
        self.assertEqual(rates, {("archive", 0): 1, ("unknown", 33): 1})
        self.assertEqual((resumed, seen), (0, 1))
        self.assertEqual(reasons, {"executeResume": 1})

    def test_refuses_ambiguous_captures(self):
        with self.assertRaises(ValueError):
            summarize([line("unrelated")])
        with self.assertRaises(ValueError):
            summarize(
                [
                    line("Maml:3 updateRefreshInterval:33ms"),
                    line("another process", pid=43),
                ]
            )


if __name__ == "__main__":
    unittest.main()
