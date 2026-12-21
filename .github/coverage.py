#!/usr/bin/env python3
"""Line coverage of every module by all tests, from JaCoCo's execution data: coverage.py <jacococli.jar> <out dir>.

The build runs with JaCoCo's agent (ci.yml: jacoco:prepare-agent), which writes target/jacoco.exec in each module
with tests. A module's classes are also run by the tests of the modules that use it, so this merges all execution
data and reports each module's classes against it: an HTML report over all modules in <out dir>/html, and a Markdown
table per module on standard output (CI appends it to the job summary)."""
import csv
import subprocess
import sys
from pathlib import Path

cli, out = sys.argv[1], Path(sys.argv[2])
out.mkdir(parents=True, exist_ok=True)


def jacoco(*args):
    subprocess.run(["java", "-jar", cli, *args, "--quiet"], check=True)


execs = sorted(str(p) for p in Path(".").glob("**/target/jacoco.exec"))
modules = sorted(p.parent.parent for p in Path(".").glob("**/target/classes") if any(p.rglob("*.class")))
if not execs or not modules:
    print("No coverage data found.")
    sys.exit(0)
merged = str(out / "all.exec")
jacoco("merge", *execs, "--destfile", merged)


def sources(module):
    return ["--sourcefiles", str(module / "src/main/java")] if (module / "src/main/java").is_dir() else []


everything = [a for m in modules for a in ("--classfiles", str(m / "target/classes"), *sources(m))]
jacoco("report", merged, *everything, "--html", str(out / "html"), "--name", "Coverage")

print("| Module | Lines | Covered |")
print("|---|---:|---:|")
total_covered = total_lines = 0
for module in modules:
    report = out / f"{module.as_posix().replace('/', '_') or 'root'}.csv"
    jacoco("report", merged, "--classfiles", str(module / "target/classes"), "--csv", str(report))
    with report.open(newline="") as f:
        rows = list(csv.DictReader(f))
    covered = sum(int(r["LINE_COVERED"]) for r in rows)
    lines = covered + sum(int(r["LINE_MISSED"]) for r in rows)
    total_covered += covered
    total_lines += lines
    print(f"| {module.as_posix()} | {lines:,} | {100 * covered / lines:.0f} % |" if lines else f"| {module.as_posix()} | 0 | |")
if total_lines:
    print(f"| **all** | {total_lines:,} | {100 * total_covered / total_lines:.0f} % |")
