#!/usr/bin/env python3
# SPDX-License-Identifier: Apache-2.0
"""Summarize one Home process's threadtime logcat, without printing asset paths."""

import argparse
import collections
import re

HEADER = re.compile(
    r"^\d+-\d+\s+\S+\s+(\d+)\s+\d+\s+\w\s+(flutter|rust_maml_sdk)\s*:\s*(.*)"
)
INIT = re.compile(
    r"init_maml with info : MamlInfo \{ id: (\d+), path: .*?inner_path: (None|Some)"
)
INTERVAL = re.compile(r"Maml:(\d+) updateRefreshInterval:(\d+)ms")


def summarize(lines):
    intervals = {}
    sources = {}
    drawer = {}
    resumes = collections.Counter()
    pid = None
    for line in lines:
        header = HEADER.match(line)
        if not header:
            continue
        current, tag, message = header.groups()
        if pid is not None and pid != current:
            raise ValueError("mixed launcher PIDs, capture a single process")
        pid = current
        if tag == "rust_maml_sdk":
            init = INIT.search(message)
            if init:
                key, inner = init.groups()
                sources[key] = "archive" if inner == "Some" else "standalone"
                intervals.pop(key, None)
            continue
        update = INTERVAL.search(message)
        if update:
            key, interval = update.groups()
            intervals[key] = int(interval)
        if "MamlIconWidget _refreshMamlState:" in message:
            match = re.search(
                r" ((?:drawer_[0-9]{1,10}|recommend)_mamlIcon_\S+) isResume=(true|false)\b",
                message,
            )
            if match:
                drawer[match[1]] = match[2] == "true"
        if "MamlVisibility | resume |" in message and "tag=sd_maml_cell_" in message:
            reason = re.search(r" reason=(\S+)", message)
            if reason:
                resumes[reason[1]] += 1
    if not intervals:
        raise ValueError("no refresh intervals found in this capture")
    rates = collections.Counter(
        (sources.get(key, "unknown"), ms) for key, ms in intervals.items()
    )
    return rates, sum(drawer.values()), len(drawer), resumes


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("log", type=argparse.FileType("r", encoding="utf-8"))
    args = parser.parse_args()
    try:
        rates, resumed, seen, reasons = summarize(args.log)
    except ValueError as error:
        parser.error(str(error))
    print("Last reported intervals (not measured frames)")
    for (source, ms), count in sorted(rates.items()):
        print(f"  {source} {ms} ms x {count}")
    print(f"Drawer keys last reporting resume {resumed}/{seen}")
    for reason, count in sorted(reasons.items()):
        print(f"Carousel resume {reason} x {count}")
