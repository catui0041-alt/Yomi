"""Summarize actual JUnit XML on GitHub; an empty or skipped suite is not a pass."""

import pathlib
import sys
import xml.etree.ElementTree as ET


def main():
    reports = sorted(pathlib.Path(sys.argv[1]).rglob("TEST-*.xml"))
    if not reports:
        raise SystemExit("No JUnit XML reports were produced")
    total = failures = errors = skipped = 0
    for report in reports:
        root = ET.parse(report).getroot()
        cases = list(root.iter("testcase"))
        failed = sum(case.find("failure") is not None for case in cases)
        errored = sum(case.find("error") is not None for case in cases)
        ignored = sum(case.find("skipped") is not None for case in cases)
        print(f"{report.name}: tests={len(cases)} failures={failed} errors={errored} skipped={ignored}")
        total += len(cases)
        failures += failed
        errors += errored
        skipped += ignored
    print(f"TOTAL tests={total} failures={failures} errors={errors} skipped={skipped}")
    if total == 0 or failures or errors or skipped:
        raise SystemExit(1)


if __name__ == "__main__":
    main()
