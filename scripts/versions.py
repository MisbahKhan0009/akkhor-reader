#!/usr/bin/env python3
"""Compares the version catalog with what the repositories publish.

Prints a Markdown table: each catalog version, whether it exists, and the
newest stable release. Run by CI into the job summary; it never fails the
build (a missing version fails the Gradle step anyway), it only warns.

Usage: versions.py [CATALOG] [WRAPPER_PROPERTIES]
"""
import json
import re
import sys
import tomllib
import urllib.error
import urllib.request
import xml.etree.ElementTree as ET

GOOGLE = "https://dl.google.com/android/maven2"
CENTRAL = "https://repo1.maven.org/maven2"

# Catalog version key: (repository, group, artifact) of one artifact that
# carries that version.
SOURCES = {
    "agp": (GOOGLE, "com.android.tools.build", "gradle"),
    "kotlin": (CENTRAL, "org.jetbrains.kotlin", "kotlin-gradle-plugin"),
    "ksp": (CENTRAL, "com.google.devtools.ksp", "symbol-processing-gradle-plugin"),
    "compose-bom": (GOOGLE, "androidx.compose", "compose-bom"),
    "haze": (CENTRAL, "dev.chrisbanes.haze", "haze-blur"),
    "androidx-core": (GOOGLE, "androidx.core", "core"),
    "androidx-activity": (GOOGLE, "androidx.activity", "activity-compose"),
    "androidx-splashscreen": (GOOGLE, "androidx.core", "core-splashscreen"),
    "coroutines": (CENTRAL, "org.jetbrains.kotlinx", "kotlinx-coroutines-core"),
    "room": (GOOGLE, "androidx.room", "room-runtime"),
    "datastore": (GOOGLE, "androidx.datastore", "datastore-preferences"),
    "work": (GOOGLE, "androidx.work", "work-runtime-ktx"),
    "robolectric": (CENTRAL, "org.robolectric", "robolectric"),
    "androidx-test-core": (GOOGLE, "androidx.test", "core"),
    "junit": (CENTRAL, "junit", "junit"),
    "orgjson": (CENTRAL, "org.json", "json"),
}
UNSTABLE = re.compile(r"alpha|beta|rc|dev|eap|snapshot|-m\d|preview", re.I)


def fetch(url):
    req = urllib.request.Request(url, headers={"User-Agent": "akkhor-reader-ci"})
    with urllib.request.urlopen(req, timeout=30) as r:
        return r.read()


def key(v):
    return [int(p) if p.isdigit() else p for p in re.split(r"[.\-]", v)]


def published(repo, group, artifact):
    url = f"{repo}/{group.replace('.', '/')}/{artifact}/maven-metadata.xml"
    root = ET.fromstring(fetch(url))
    return [v.text for v in root.iter("version")]


def newest_stable(versions):
    stable = [v for v in versions if not UNSTABLE.search(v)]
    try:
        return max(stable, key=key) if stable else "none"
    except TypeError:
        return stable[-1]


def main():
    catalog = sys.argv[1] if len(sys.argv) > 1 else "gradle/libs.versions.toml"
    wrapper = sys.argv[2] if len(sys.argv) > 2 else "gradle/wrapper/gradle-wrapper.properties"
    with open(catalog, "rb") as f:
        versions = tomllib.load(f)["versions"]
    rows = []

    with open(wrapper, encoding="utf-8") as f:
        m = re.search(r"gradle-([0-9][^-]*)-bin\.zip", f.read())
    gradle = m.group(1) if m else "?"
    try:
        current = json.loads(fetch("https://services.gradle.org/versions/current"))["version"]
        try:
            fetch(f"https://services.gradle.org/distributions/gradle-{gradle}-bin.zip.sha256")
            exists = "yes"
        except urllib.error.HTTPError:
            exists = "NO"
        rows.append(("gradle", gradle, exists, current))
    except Exception as e:  # noqa: BLE001 (report and go on)
        rows.append(("gradle", gradle, f"? ({type(e).__name__})", "?"))

    for name, (repo, group, artifact) in SOURCES.items():
        mine = versions.get(name, "?")
        try:
            all_versions = published(repo, group, artifact)
            rows.append((name, mine, "yes" if mine in all_versions else "NO", newest_stable(all_versions)))
        except Exception as e:  # noqa: BLE001
            rows.append((name, mine, f"? ({type(e).__name__})", "?"))

    print("### Versions: catalog against the repositories")
    print()
    print("| Part | Catalog | Exists | Newest stable |")
    print("|---|---|---|---|")
    for name, mine, exists, newest in rows:
        print(f"| {name} | {mine} | {exists} | {newest} |")
    for name, mine, exists, _ in rows:
        if exists == "NO":
            print(f"::warning::{name} {mine} is not published", file=sys.stderr)
    return 0


if __name__ == "__main__":
    sys.exit(main())
