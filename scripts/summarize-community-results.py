#!/usr/bin/env python3
"""Summarize actual community JUnit results without account data or test logs."""
import argparse
import json
import re
from pathlib import Path
import sys
import xml.etree.ElementTree as ET

PREFIX = "org.thoughtcrime.securesms.community."
NETWORK = PREFIX + "CommunityNetworkE2eTest"
PRIORITY = {"passed": 0, "skipped": 1, "failed": 2, "error": 3}


def summarize(root, require_network=False, all_tests=False):
    cases = {}
    parse_errors = 0
    for path in sorted(Path(root).rglob("*.xml")):
        try:
            document = ET.parse(path)
        except ET.ParseError:
            parse_errors += 1
            continue
        for case in document.iter("testcase"):
            cls, name = case.get("classname", ""), case.get("name", "")
            if not all_tests and not cls.startswith(PREFIX):
                continue
            # Use source-defined identifiers only; never copy exception messages or system-out.
            if not re.fullmatch(r"[A-Za-z0-9_.$]{1,200}", cls) or not re.fullmatch(r"[A-Za-z0-9_.$\[\] -]{1,240}", name):
                continue
            status = "passed"
            for tag in ("skipped", "failure", "error"):
                if case.find(tag) is not None:
                    status = {"skipped": "skipped", "failure": "failed", "error": "error"}[tag]
            key = (cls, name)
            if key not in cases or PRIORITY[status] > PRIORITY[cases[key]]:
                cases[key] = status
    totals = {status: sum(value == status for value in cases.values()) for status in PRIORITY}
    network = [status for (cls, _), status in cases.items() if cls == NETWORK]
    network_status = "not_found" if not network else max(network, key=PRIORITY.get)
    valid = bool(cases) and not parse_errors and not totals["failed"] and not totals["error"]
    if require_network and network_status != "passed":
        valid = False
    return {
        "community_test_cases": sum(cls.startswith(PREFIX) for cls, _ in cases),
        "test_cases": len(cases),
        "scope": "all" if all_tests else "community",
        **totals,
        "network_required": require_network,
        "network_status": network_status,
        "malformed_result_files": parse_errors,
        "successful": valid,
        "nonpassing": [{"class": cls, "test": name, "status": status}
                       for (cls, name), status in sorted(cases.items()) if status != "passed"],
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("results", type=Path)
    parser.add_argument("--require-network", action="store_true")
    parser.add_argument("--all-tests", action="store_true")
    args = parser.parse_args()
    result = summarize(args.results, args.require_network, args.all_tests)
    output = json.dumps(result, separators=(",", ":"))
    # Annotations remain readable through GitHub's API where log/artifact downloads are blocked.
    output = output.replace("%", "%25").replace("\r", "%0D").replace("\n", "%0A")
    level = "notice" if result["successful"] else "error"
    print(f"::{level} title=Community instrumentation summary::{output}")
    return 0 if result["successful"] else 1


if __name__ == "__main__":
    sys.exit(main())
