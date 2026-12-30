#!/usr/bin/env python3
"""核对 SpotBugs 实际分析的类，避免缺失依赖或空报告被当成零告警。"""

from pathlib import Path
import sys
import xml.etree.ElementTree as ET


def verify(target):
    classes = target / "classes"
    expected = {
        path.relative_to(classes).with_suffix("").as_posix().replace("/", ".")
        for path in classes.rglob("*.class")
        if path.name != "module-info.class"
    }
    if not expected:
        raise SystemExit(f"No production bytecode in {classes}")

    report = ET.parse(target / "spotbugsXml.xml")
    errors = report.find("Errors")
    if errors is None:
        raise SystemExit("SpotBugs report has no analysis status")
    if errors.get("errors") != "0" or errors.get("missingClasses") != "0":
        missing = [node.text for node in report.iter("MissingClass")]
        raise SystemExit(f"Incomplete SpotBugs analysis: {errors.attrib}, missing classes: {missing[:10]}")

    scanned = {node.attrib["class"] for node in report.findall("FindBugsSummary/PackageStats/ClassStats")}
    if scanned != expected:
        raise SystemExit(
            f"SpotBugs class mismatch. Missing: {sorted(expected - scanned)[:10]}, "
            f"unexpected: {sorted(scanned - expected)[:10]}"
        )
    print(f"SpotBugs analyzed all {len(scanned)} production classes in {classes}.")


if __name__ == "__main__":
    verify(Path(sys.argv[1]))
