#!/usr/bin/env python3
"""Reads the newest CI run of a branch: jobs, errors, the emulator walk.

  scripts/ci_status.py main            jobs, and the errors of failed ones
  scripts/ci_status.py main shots DIR  also the walk's result, and its
                                       screenshots saved as files in DIR

Needs the GitHub CLI (gh), signed in. Screenshots come from the smoke
job's log, for places where artifacts cannot be downloaded.
"""
import base64
import json
import pathlib
import re
import subprocess
import sys

REPO = "repos/MisbahKhan0009/akkhor-reader"
ERROR = re.compile(r"\be: | FAILED|rror:|Exception|not on the list|FAIL ")


def api(path):
    return subprocess.run(["gh", "api", path], capture_output=True, check=True).stdout.decode("utf-8-sig", "replace")


def main():
    branch = sys.argv[1] if len(sys.argv) > 1 else "main"
    runs = json.loads(api(f"{REPO}/actions/runs?branch={branch}&per_page=1"))["workflow_runs"]
    if not runs:
        sys.exit(f"no runs on {branch}")
    run = runs[0]
    print(run["id"], run["head_sha"][:7], run["status"], run["conclusion"])
    jobs = json.loads(api(f"{REPO}/actions/runs/{run['id']}/jobs"))["jobs"]
    for job in jobs:
        print(f"  {job['name']}: {job['status']} {job['conclusion'] or ''}")
        if job["conclusion"] == "failure":
            lines = [l[29:300] for l in api(f"{REPO}/actions/jobs/{job['id']}/logs").splitlines() if ERROR.search(l)]
            print("\n".join("    " + l for l in lines[:40]))
    if len(sys.argv) > 3 and sys.argv[2] == "shots":
        out = pathlib.Path(sys.argv[3])
        out.mkdir(parents=True, exist_ok=True)
        smoke = next((j for j in jobs if j["name"].startswith("Smoke") and j["status"] == "completed"), None)
        if smoke is None:
            sys.exit("the smoke job has not finished")
        log = api(f"{REPO}/actions/jobs/{smoke['id']}/logs")
        print("\n".join("  " + l[29:200] for l in log.splitlines() if re.search(r" passed\.$|Z FAIL|first page", l)))
        count = 0
        for name, data in re.findall(r"=== SCREEN ([\w.-]+) ===\s*\n\S+Z (\S+)", log):
            (out / f"{name}.jpg").write_bytes(base64.b64decode(data))
            count += 1
        print(f"  {count} screenshots in {out}")


if __name__ == "__main__":
    main()
