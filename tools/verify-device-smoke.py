#!/usr/bin/env python3
"""Reject absent, skipped or crashed device execution even if Gradle exits zero."""
from pathlib import Path
import re
import sys
import xml.etree.ElementTree as ET

root = Path(sys.argv[1])
skins = [s.strip() for s in re.search(r"^modemade\.skins\s*=(.*)$", (Path(__file__).resolve().parent.parent / "gradle.properties").read_text(), re.M).group(1).split(",") if s.strip()]
failed = False
for flavor in skins:
    cases = []
    reports = [p for p in root.rglob("TEST-*.xml") if flavor in p.parts]
    if not reports:
        print(f"{flavor}: missing actual instrumentation XML", file=sys.stderr)
        failed = True
    for report in reports:
        tree = ET.parse(report).getroot()
        print(f"{flavor}: {report} {tree.attrib}")
        for suite in tree.iter("testsuite"):
            if any(int(suite.get(key, "0")) != 0 for key in ("failures", "errors", "skipped")):
                failed = True
        for case in tree.iter("testcase"):
            if any(case.find(key) is not None for key in ("failure", "error", "skipped")):
                print(ET.tostring(case, encoding="unicode"), file=sys.stderr)
                failed = True
            cases.append((case.get("classname"), case.get("name")))
    expected = ("com.gregmking.modemade.music.LocalPlaybackSmokeTest", "localTrackThroughLibraryAndSession")
    if cases.count(expected) != 1 or len(cases) != 1:
        print(f"{flavor}: expected exactly one completed smoke test; found {cases}", file=sys.stderr)
        failed = True
if failed:
    sys.exit(1)
