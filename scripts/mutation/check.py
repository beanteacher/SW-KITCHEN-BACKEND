"""임시 복사본에서 조건을 하나씩 바꾸고 관련 테스트가 실패하는지 확인한다.

python3 scripts/mutation/check.py [구역 또는 설명 일부 ...]
python3 scripts/mutation/check.py --list [구역 또는 설명 일부 ...]  # 일치 횟수만 확인
"""

import argparse
import re
import shutil
import subprocess
import sys
import tempfile
import time
import xml.etree.ElementTree as ElementTree
from collections import Counter
from pathlib import Path

sys.dont_write_bytecode = True
from cases import CASES

ROOT = Path(__file__).resolve().parents[2]
SOURCE = Path("src/main/java/com/swkitchen")
RESULTS = Path("build/test-results/test")
STATUSES = ("잡음", "놓침", "못 바꿈", "컴파일 실패", "실행 실패")


def read_source(path):
    return path.read_bytes().decode("utf-8") if path.is_file() else ""


def list_cases(cases):
    unmatched = 0
    for case in cases:
        count = read_source(ROOT / SOURCE / case.file).count(case.original)
        unmatched += count != 1
        print("일치" if count == 1 else "못 바꿈", case.section, case.description,
              f"{count}곳", sep=" | ", flush=True)
    print(f"합계 {len(cases)}건 | 일치 {len(cases) - unmatched} | 못 바꿈 {unmatched}", flush=True)
    return int(unmatched > 0)


def failed_tests(directory):
    failures = []
    for report in sorted(directory.glob("*.xml")):
        for test in ElementTree.parse(report).iter("testcase"):
            if test.find("failure") is not None or test.find("error") is not None:
                failures.append(f"{test.get('classname')} > {test.get('name')}")
    return failures


def run_case(workspace, case):
    path = workspace / SOURCE / case.file
    source = read_source(path)
    count = source.count(case.original)
    if count != 1:
        return "못 바꿈", [], f"원래 코드 일치 {count}곳"

    results = workspace / RESULTS
    for report in results.glob("*.xml"):
        report.unlink()

    command = ["./gradlew", "test", "--console=plain"]
    for pattern in case.tests:
        command.extend(["--tests", pattern])
    try:
        path.write_bytes(source.replace(case.original, case.replacement).encode("utf-8"))
        process = subprocess.run(command, cwd=workspace, stdout=subprocess.PIPE,
                                 stderr=subprocess.STDOUT, text=True, errors="replace")
    finally:
        path.write_bytes(source.encode("utf-8"))

    tail = "\n".join(process.stdout.splitlines()[-15:])
    try:
        failures = failed_tests(results)
    except ElementTree.ParseError as error:
        return "실행 실패", [], f"XML 오류 {error}\n{tail}"
    if re.search(r"compile(?:Test)?Java FAILED", process.stdout):
        return "컴파일 실패", failures, tail
    if failures:
        return "잡음", failures, ""
    if process.returncode:
        return "실행 실패", [], tail
    return "놓침", [], ""


def run_cases(workspace, cases):
    totals = Counter()
    for case in cases:
        start = time.monotonic()
        try:
            status, failures, detail = run_case(workspace, case)
        except OSError as error:
            status, failures, detail = "실행 실패", [], str(error)
        totals[status] += 1
        elapsed = time.monotonic() - start
        print(status, case.section, case.description, f"{elapsed:.1f}초",
              f"실패한 테스트 {len(failures)}개", sep=" | ", flush=True)
        for line in failures + detail.splitlines():
            print("    " + line, flush=True)

    print(f"합계 {len(cases)}건", *(f"{name} {totals[name]}" for name in STATUSES),
          sep=" | ", flush=True)
    return int(totals["잡음"] != len(cases))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--list", action="store_true", help="원래 코드 일치 횟수만 확인")
    parser.add_argument("filters", nargs="*", help="구역 또는 설명 일부")
    args = parser.parse_args()
    cases = [
        case for case in CASES
        if not args.filters or any(word == case.section or word in case.description
                                   for word in args.filters)
    ]
    if args.list:
        return list_cases(cases)
    with tempfile.TemporaryDirectory(prefix="mutation-") as directory:
        workspace = Path(directory) / "backend"
        shutil.copytree(ROOT, workspace, ignore=shutil.ignore_patterns(
            ".git", "build", ".gradle", ".env*"))
        return run_cases(workspace, cases)


if __name__ == "__main__":
    sys.exit(main())
