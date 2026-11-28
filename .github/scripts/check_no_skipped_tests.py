#!/usr/bin/env python3
"""Fails the build if any test was skipped, or if no test ran at all.

The Testcontainers tests skip themselves when Docker cannot be used (for example when the
engine rejects the API version asked for), and Maven still reports BUILD SUCCESS.

Usage: check_no_skipped_tests.py target/surefire-reports
"""
import sys
import xml.etree.ElementTree as ElementTree
from pathlib import Path


def main(directory: str) -> int:
    ran = 0
    skipped = []
    for report in sorted(Path(directory).glob("TEST-*.xml")):
        for case in ElementTree.parse(report).getroot().iter("testcase"):
            ran += 1
            if case.find("skipped") is not None:
                skipped.append(f"{case.get('classname')}.{case.get('name')}")
    if ran == 0:
        print(f"No test reports in {directory}: no test ran.")
        return 1
    if skipped:
        print(f"{len(skipped)} of {ran} tests were skipped:")
        for name in skipped:
            print(f"  {name}")
        return 1
    print(f"{ran} tests, none skipped.")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1]))
