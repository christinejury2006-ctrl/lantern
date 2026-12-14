#!/usr/bin/env python3
"""Extract an allowlisted, content-free summary of the dedicated MOBI test output."""
import re
import sys

text = open(sys.argv[1], encoding="utf-8", errors="replace").read()
for name in ("readsRealLegacyMobiOfflineWithPositionAndBookmarks", "followsLegacyFragmentAndRestoresPosition"):
    if re.search(r"\b" + name + r"\b", text):
        print("Mentioned test:", name)
for kind in sorted(set(re.findall(r"\b(?:java|android|androidx|junit|kotlin)[\w.]*\.(?:\w*(?:Exception|Error))\b", text))):
    print("Exception type:", kind)
for line in sorted(set(re.findall(r"MobiJourneyTest\.kt:(\d+)", text)), key=int):
    print("MobiJourneyTest.kt line:", line)
for result in re.findall(r"(?:OK \(\d+ tests?\)|Tests run: \d+,\s*Failures: \d+)", text):
    print("Result:", result)
