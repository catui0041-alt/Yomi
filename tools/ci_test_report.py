"""Summarize actual JUnit XML on GitHub; an empty or skipped suite is not a pass.

    ci_test_report.py <results dir>                      gate: exit 1 on any problem
    ci_test_report.py --summary <title> <results dir>    write the run's Summary page;
                                                         never changes the job result
"""

import os
import pathlib
import sys
import xml.etree.ElementTree as ET


def read(directory):
    """Return (per-file lines, totals, problems) from every TEST-*.xml under directory."""
    reports = sorted(pathlib.Path(directory).rglob("TEST-*.xml"))
    lines = []
    totals = {"tests": 0, "failures": 0, "errors": 0, "skipped": 0}
    problems = []
    for report in reports:
        root = ET.parse(report).getroot()
        cases = list(root.iter("testcase"))
        failed = errored = ignored = 0
        for case in cases:
            failure = case.find("failure")
            error = case.find("error")
            if failure is not None or error is not None:
                node = failure if failure is not None else error
                message = (node.get("message") or node.text or "").strip().splitlines()
                first = message[0] if message else "no message"
                problems.append((f"{case.get('classname')}.{case.get('name')}", first[:300]))
            failed += failure is not None
            errored += error is not None
            ignored += case.find("skipped") is not None
        lines.append(f"{report.name}: tests={len(cases)} failures={failed} errors={errored} skipped={ignored}")
        totals["tests"] += len(cases)
        totals["failures"] += failed
        totals["errors"] += errored
        totals["skipped"] += ignored
    return reports, lines, totals, problems


def write_summary(title, directory):
    reports, _lines, totals, problems = read(directory)
    out = [f"### {title}", ""]
    if not reports:
        out.append("No JUnit XML was produced: the job stopped before any test ran. Read the failed step's log.")
    else:
        verdict = "passed" if not (problems or totals["skipped"]) and totals["tests"] else "FAILED"
        out.append(
            f"**{verdict}** — {totals['tests']} tests, {totals['failures']} failures, "
            f"{totals['errors']} errors, {totals['skipped']} skipped."
        )
        if problems:
            out.append("")
            out.append("Failing tests (first line of each message):")
            for name, message in problems:
                out.append(f"- `{name}`: {message}")
    text = "\n".join(out) + "\n\n"
    target = os.environ.get("GITHUB_STEP_SUMMARY")
    if target:
        with open(target, "a", encoding="utf-8") as handle:
            handle.write(text)
    print(text)


def main():
    args = sys.argv[1:]
    if args and args[0] == "--summary":
        write_summary(args[1], args[2])
        return
    reports, lines, totals, _problems = read(args[0])
    if not reports:
        raise SystemExit("No JUnit XML reports were produced")
    for line in lines:
        print(line)
    print(
        f"TOTAL tests={totals['tests']} failures={totals['failures']} "
        f"errors={totals['errors']} skipped={totals['skipped']}"
    )
    if totals["tests"] == 0 or totals["failures"] or totals["errors"] or totals["skipped"]:
        raise SystemExit(1)


if __name__ == "__main__":
    main()
