#!/usr/bin/env python3
"""The app's hard rules, checked by CI (docs/phases/A1.md).

  guard.py sources ROOT        no Material import or dependency in the code
                               and build files under ROOT
  guard.py deps FILE...        no Material artifact in `gradle dependencies`
                               output
  guard.py permissions FILE... no INTERNET permission in `aapt2 dump
                               permissions` output or a manifest
  guard.py self-test           shows that each check fails on a bad input

Exit status 1 when a rule is broken; each finding is printed.
"""
import os
import re
import sys
import tempfile

# Compose Material, Material 3, Wear Material and the View-based Material
# Components. Foundation, ui and animation are allowed.
MATERIAL = re.compile(
    r"androidx\.compose\.material3?\b|androidx\.wear\.compose\.material"
    r"|com\.google\.android\.material\b"
)
INTERNET = re.compile(r"android\.permission\.INTERNET\b")
SOURCE_SUFFIXES = (".kt", ".kts", ".java", ".toml", ".xml", ".pro")
SKIP_DIRS = {".git", ".gradle", "build", "boards", "jniLibs", ".idea"}


def scan(paths_and_texts, pattern, what):
    found = []
    for path, text in paths_and_texts:
        for n, line in enumerate(text.splitlines(), 1):
            if pattern.search(line):
                found.append(f"{path}:{n}: {what}: {line.strip()}")
    return found


def source_files(root):
    for d, dirs, files in os.walk(root):
        dirs[:] = [x for x in dirs if x not in SKIP_DIRS]
        for f in files:
            if f.endswith(SOURCE_SUFFIXES):
                p = os.path.join(d, f)
                with open(p, encoding="utf-8", errors="replace") as fh:
                    yield p, fh.read()


def read(files):
    for p in files:
        with open(p, encoding="utf-8", errors="replace") as fh:
            yield p, fh.read()


def check_sources(root):
    return scan(source_files(root), MATERIAL, "Material is not allowed")


def check_deps(files):
    return scan(read(files), MATERIAL, "Material artifact in the dependency graph")


def check_permissions(files):
    return scan(read(files), INTERNET, "the app must not have INTERNET")


def self_test():
    """Every check must fail on a planted bad input and pass on a clean one."""
    ok = True
    with tempfile.TemporaryDirectory() as tmp:
        def put(name, text):
            p = os.path.join(tmp, name)
            os.makedirs(os.path.dirname(p), exist_ok=True)
            with open(p, "w", encoding="utf-8") as fh:
                fh.write(text)
            return p

        clean = put("clean/src/A.kt", "import androidx.compose.foundation.layout.Box\n")
        cases = [
            ("import", check_sources, os.path.dirname(os.path.dirname(clean)), False),
            ("import", check_sources,
             os.path.dirname(os.path.dirname(put("m3/src/B.kt", "import androidx.compose.material3.Text\n"))), True),
            ("catalog", check_sources,
             os.path.dirname(put("cat/libs.versions.toml",
                                 'm = { module = "androidx.compose.material:material" }\n')), True),
            ("views", check_sources,
             os.path.dirname(put("mdc/build.gradle.kts",
                                 'implementation("com.google.android.material:material:1.13.0")\n')), True),
            ("deps", check_deps,
             [put("deps-clean.txt", "+--- androidx.compose.foundation:foundation -> 1.13.0\n")], False),
            ("deps", check_deps,
             [put("deps-bad.txt", "|    +--- androidx.compose.material3:material3:1.5.0\n")], True),
            ("permissions", check_permissions,
             [put("perm-clean.txt", "package: dev.akkhor.reader\nuses-permission: name='android.permission.READ_EXTERNAL_STORAGE'\n")], False),
            ("permissions", check_permissions,
             [put("perm-bad.txt", "uses-permission: name='android.permission.INTERNET'\n")], True),
            ("manifest", check_permissions,
             [put("AndroidManifest.xml", '<uses-permission android:name="android.permission.INTERNET" />\n')], True),
        ]
        for name, check, arg, should_fail in cases:
            failed = bool(check(arg))
            status = "ok" if failed == should_fail else "WRONG"
            if failed != should_fail:
                ok = False
            print(f"{status}: {name} check {'fails' if failed else 'passes'} "
                  f"(expected {'fail' if should_fail else 'pass'})")
    return [] if ok else ["self-test: a check did not behave as expected"]


def main(argv):
    if len(argv) < 2:
        print(__doc__)
        return 2
    cmd, args = argv[1], argv[2:]
    if cmd == "sources":
        findings = check_sources(args[0] if args else ".")
    elif cmd == "deps":
        findings = check_deps(args)
    elif cmd == "permissions":
        findings = check_permissions(args)
    elif cmd == "self-test":
        findings = self_test()
    else:
        print(__doc__)
        return 2
    for f in findings:
        print(f)
    if findings:
        return 1
    print(f"{cmd}: clean")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
