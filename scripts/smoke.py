#!/usr/bin/env python3
"""Smoke test on an emulator: the app opens and the shell works.

Installs the APK, starts the app, walks the tabs and the three interface
languages in dark and light, and fails when a screen is missing, the
engine did not load (its version must show in Settings) or the app
crashed. Screens are found through the accessibility tree (uiautomator),
so the test also checks that TalkBack sees the labels.

Usage: smoke.py APK OUT_DIR ENGINE_SHA [RELEASE_APK]
Screenshots go to OUT_DIR as PNG files. With RELEASE_APK, the release
build (R8, shrunk resources) is installed afterwards and must start and
show the engine's version: a stripped `Native` would hide there.
When the emulator was already gone at the first failed check (it dies
on CI, the app is not involved), OUT_DIR gets an EMULATOR_LOST file so
the workflow can try once more on a fresh one. A check that failed while
the emulator was still there is an app failure and is never retried.
"""
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

PKG = "dev.akkhor.reader"


def adb(*args, check=True):
    r = subprocess.run(["adb", *args], capture_output=True, check=False)
    if check and r.returncode != 0:
        raise RuntimeError(f"adb {' '.join(args)}: {r.stderr.decode(errors='replace')}")
    return r.stdout


def sh(cmd):
    return adb("shell", cmd).decode(errors="replace").strip()


class Smoke:
    def __init__(self, out):
        self.out = out
        self.failures = []
        # Whether the emulator was there at the first failed check.
        self.device_at_first_failure = None
        os.makedirs(out, exist_ok=True)

    def fail(self, message):
        if self.device_at_first_failure is None:
            self.device_at_first_failure = device_present()
        self.failures.append(message)
        print(f"FAIL {message}")

    def shot(self, name):
        with open(os.path.join(self.out, f"{name}.png"), "wb") as f:
            f.write(adb("exec-out", "screencap", "-p"))
        print(f"shot {name}")

    def all_nodes(self):
        """(package, text, description, box) of every node on screen."""
        for _ in range(3):
            adb("shell", "uiautomator", "dump", "/sdcard/ui.xml", check=False)
            raw = adb("shell", "cat", "/sdcard/ui.xml", check=False)
            try:
                root = ET.fromstring(raw)
                break
            except ET.ParseError:
                time.sleep(1)
        else:
            return []
        found = []
        for n in root.iter("node"):
            m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", n.get("bounds", ""))
            box = tuple(int(v) for v in m.groups()) if m else None
            found.append((n.get("package", ""), n.get("text", ""), n.get("content-desc", ""), box))
        return found

    def nodes(self):
        """The app's nodes, after closing any "isn't responding" dialog of the emulator."""
        nodes = self.all_nodes()
        for _ in range(3):
            if not any("isn't responding" in text for _, text, _, _ in nodes):
                break
            wait = [box for _, text, _, box in nodes if text == "Wait" and box]
            if not wait:
                break
            box = wait[0]
            print("     (an emulator dialog said an app isn't responding: tapped Wait)")
            sh(f"input tap {(box[0] + box[2]) // 2} {(box[1] + box[3]) // 2}")
            time.sleep(1)
            nodes = self.all_nodes()
        return [(text, desc, box) for pkg, text, desc, box in nodes if pkg == PKG]

    def find(self, label):
        """The node whose text or description is [label], else one that contains it."""
        nodes = self.nodes()
        for text, desc, box in nodes:
            if label in (text, desc):
                return box
        for text, desc, box in nodes:
            if label in text or label in desc:
                return box
        return None

    def expect(self, label, what):
        box = self.find(label)
        if box is None:
            self.fail(f"{what}: '{label}' not on screen")
        else:
            print(f"ok   {what}: '{label}'")
        return box

    def tap(self, label, what):
        box = self.expect(label, what)
        if box:
            x, y = (box[0] + box[2]) // 2, (box[1] + box[3]) // 2
            sh(f"input tap {x} {y}")
            time.sleep(2.5)

    def long_press(self, label, what):
        box = self.expect(label, what)
        if box:
            x, y = (box[0] + box[2]) // 2, (box[1] + box[3]) // 2
            sh(f"input swipe {x} {y} {x} {y} 900")
            time.sleep(1.5)
        return box

    def wait_for(self, label, what, seconds=30):
        """Waits until [label] is on screen; the cold start is slow on an emulator."""
        end = time.time() + seconds
        while time.time() < end:
            if self.find(label):
                print(f"ok   {what}: '{label}'")
                return True
            time.sleep(1)
        self.fail(f"{what}: '{label}' not on screen after {seconds} s")
        return False

    def alive(self, what):
        pid = adb("shell", "pidof", PKG, check=False).decode().strip()
        if not pid:
            self.fail(f"{what}: the app is not running")


def device_present():
    r = subprocess.run(["adb", "get-state"], capture_output=True, check=False)
    return r.returncode == 0 and r.stdout.strip() == b"device"


def main():
    apk, out, engine_sha = sys.argv[1], sys.argv[2], sys.argv[3]
    release_apk = sys.argv[4] if len(sys.argv) > 4 else None
    s = Smoke(out)
    lost = os.path.join(out, "EMULATOR_LOST")
    if os.path.exists(lost):
        os.remove(lost)
    print(sh("getprop ro.build.version.release"), sh("wm size"), sh("wm density"))
    adb("install", "-r", apk)
    # A small book for the first scan, and All files access given before
    # the first start.
    sh("mkdir -p /sdcard/Download")
    # A text book's title is its first line (the engine's peek).
    sh("printf 'akkhor-smoke\\nA short book in plain text for the smoke test.\\n' > /sdcard/Download/akkhor-smoke.txt")
    sh(f"appops set {PKG} MANAGE_EXTERNAL_STORAGE allow")
    pdf = os.path.join(out, "akkhor-pdf.pdf")
    with open(pdf, "wb") as f:
        f.write(tiny_pdf())
    adb("push", pdf, "/sdcard/Download/akkhor-pdf.pdf")
    # The emulator's own launcher is slow on CI and raises "isn't
    # responding" dialogs over the app: hide them and switch it off.
    sh("settings put global hide_error_dialogs 1")
    adb("shell", "pm", "disable-user", "--user", "0", "com.google.android.apps.nexuslauncher", check=False)
    adb("logcat", "-c", check=False)
    # The device log, kept whatever happens: its tail is printed on failure.
    log = open(os.path.join(out, "logcat.txt"), "wb")
    logcat = subprocess.Popen(["adb", "logcat", "-v", "time"], stdout=log, stderr=subprocess.STDOUT)
    try:
        status = walk(s, engine_sha)
        if status == 0 and release_apk:
            status = release(s, release_apk, engine_sha)
        if status == 0:
            status = dark(s)
    except Exception as e:  # noqa: BLE001 (report, then fail)
        s.fail(f"stopped: {e}")
        status = 1
    finally:
        logcat.terminate()
        log.close()
    if status and s.device_at_first_failure is False:
        print("\nThe emulator was gone at the first failed check (not an app failure).")
        open(lost, "w").close()
    elif status and not device_present():
        print("\nThe emulator went away after a check had failed: an app failure, not retried.")
    if status:
        with open(os.path.join(out, "logcat.txt"), encoding="utf-8", errors="replace") as f:
            lines = f.read().splitlines()
        keep = [ln for ln in lines if PKG in ln or "AndroidRuntime" in ln or " F " in ln or "FATAL" in ln]
        print("\nDevice log, lines about the app or fatal (last 80):")
        print("\n".join(keep[-80:]))
        print("\nDevice log, last 40 lines:")
        print("\n".join(lines[-40:]))
    return status


def tiny_pdf():
    """A one-page PDF with a title, an author and a coloured page, so the
    first scan also peeks, fingerprints and renders a PDF cover."""
    content = (b"0.16 0.32 0.62 rg 0 0 300 450 re f "
               b"BT /F1 30 Tf 1 1 1 rg 30 380 Td (Akkhor) Tj ET")
    objects = [
        b"<</Type/Catalog/Pages 2 0 R>>",
        b"<</Type/Pages/Kids[3 0 R]/Count 1>>",
        b"<</Type/Page/Parent 2 0 R/MediaBox[0 0 300 450]/Contents 4 0 R"
        b"/Resources<</Font<</F1 5 0 R>>>>>>",
        b"<</Length %d>>stream\n" % len(content) + content + b"\nendstream",
        b"<</Type/Font/Subtype/Type1/BaseFont/Helvetica>>",
        b"<</Title(akkhor-pdf)/Author(Akkhor Test)>>",
    ]
    out = bytearray(b"%PDF-1.4\n")
    offsets = []
    for i, body in enumerate(objects, 1):
        offsets.append(len(out))
        out += b"%d 0 obj\n" % i + body + b"\nendobj\n"
    xref = len(out)
    out += b"xref\n0 %d\n0000000000 65535 f \n" % (len(objects) + 1)
    for off in offsets:
        out += b"%010d 00000 n \n" % off
    out += b"trailer\n<</Size %d/Root 1 0 R/Info 6 0 R>>\nstartxref\n%d\n%%%%EOF\n" % (len(objects) + 1, xref)
    return bytes(out)


def walk(s, engine_sha):
    # Light (the emulator's own mode), English, cold start: onboarding.
    # The switch to dark comes last: the CI emulator has died during that
    # display change, so everything else is checked before it.
    sh("cmd uimode night no")
    sh(f"am start -W -n {PKG}/.MainActivity")
    s.shot("01-splash")
    s.wait_for("Continue", "cold start to the welcome screen (O02)")
    s.expect("Welcome to Akkhor", "welcome title")
    s.expect("বাংলা", "Bangla card")
    s.shot("02-welcome")
    s.tap("Continue", "continue")
    # Access is already given (O03): the first button says so, and Choose
    # folders is still there. Then the scan (O04) finds the book.
    s.expect("Choose folders instead", "choosing folders stays possible (O03)")
    s.tap("Look for books", "look everywhere")
    s.wait_for("Open library", "scan finished, ready screen (O05)", seconds=60)
    s.expect("2 books in 1 folder", "ready summary")
    s.shot("03-ready")
    s.tap("Open library", "open library")
    s.wait_for("akkhor-smoke", "the book's card in the Library", seconds=30)
    time.sleep(2)
    s.shot("04-library-light")
    s.expect("Library", "large title and tab")
    s.expect("TXT · New", "card label")
    s.wait_for("akkhor-pdf", "the PDF's card, its title from the file")
    s.expect("PDF · New", "PDF card label")
    s.expect("Search books and text", "search button label")
    s.alive("cold start")

    # The "+" (L01): a file or a folder by hand. The system's picker stays closed.
    s.tap("Add books", "add button")
    s.expect("Open a file", "add menu: a file")
    s.expect("Add a folder", "add menu: a folder")
    s.shot("04a-add-menu")
    sh("input keyevent KEYCODE_BACK")
    time.sleep(1.5)
    s.expect("akkhor-smoke", "back closes the add menu only")

    # Choosing books (L05) and a new shelf for them (L11).
    if s.long_press("akkhor-smoke", "book menu, to select"):
        s.tap("Select", "book menu: select")
        s.expect("1 selected", "selection bar")
        s.tap("Select all", "select all")
        s.expect("2 selected", "both books chosen")
        s.shot("04e-select")
        s.tap("Add 2 books to a shelf", "add to shelf")
        s.expect("Add 2 books to shelves", "shelf sheet (L11)")
        s.tap("New shelf", "new shelf field")
        sh("input text Smoke")
        time.sleep(1)
        s.shot("04f-add-to-shelf")
        s.tap("Done", "shelf sheet done")
        s.expect("Shelves changed", "shelf toast")

    # Shelves (L10): the new shelf, and the automatic ones as switches.
    s.tap("Edit", "edit chip")
    s.expect("My shelves", "shelves page (L10)")
    s.expect("Reorder Smoke, drag up or down", "the new shelf, with its handle")
    s.expect("Automatic shelves in Library", "automatic shelves")
    s.shot("04g-shelves")
    s.tap("Back to library", "back from shelves")
    s.expect("akkhor-smoke", "the Library again")

    # Title search (L08, L09): the button turns into a field; typing filters.
    s.tap("Search books and text", "search button")
    s.expect("Searches stay on this phone.", "search open, recent searches")
    sh("input text smoke")
    time.sleep(2)
    s.shot("04b-search")
    s.expect("Titles and authors · 1 book", "search results")
    sh("input keyevent KEYCODE_BACK")
    time.sleep(1)
    if s.find("Close search"):
        sh("input keyevent KEYCODE_BACK")
        time.sleep(1)
    s.expect("Search books and text", "search closed, tab bar back")

    # Book menu (L04) by a long press, then details (L06).
    if s.long_press("akkhor-smoke", "book menu"):
        s.shot("04c-book-menu")
        s.expect("Share", "book menu: share")
        s.expect("Show in folder", "book menu: show in folder")
        s.tap("Details", "book menu: details")
        s.expect("Format", "book details")
        s.shot("04d-details")
        s.tap("Close", "close details")

    s.tap("Archive", "archive tab")
    s.shot("05-archive-light")
    s.tap("Notes", "notes tab")
    s.expect("Highlights and notes will show here.", "notes placeholder")
    # Back on another tab returns to the Library.
    sh("input keyevent KEYCODE_BACK")
    time.sleep(1.5)
    s.expect("akkhor-smoke", "back returns to the Library")
    s.alive("back")

    s.tap("Settings", "settings tab")
    s.shot("06-settings-light")
    s.expect(engine_sha[:7], "engine loaded, its version in Settings")

    s.tap("বাংলা", "Bangla")
    time.sleep(2)
    s.shot("07-settings-bn")
    s.expect("সেটিংস", "Bangla interface")
    s.tap("লাইব্রেরি", "Bangla library tab")
    s.shot("08-library-bn")
    s.tap("সেটিংস", "Bangla settings tab")
    s.tap("हिन्दी", "Hindi")
    time.sleep(2)
    s.shot("09-settings-hi")
    s.expect("सेटिंग्स", "Hindi interface")
    s.tap("English", "English")
    time.sleep(2)
    s.expect("Settings", "back in English")


    # Start-up timings on this emulator (not the phone targets).
    timings = adb("logcat", "-d", "-s", "AkkhorTiming:I", check=False).decode(errors="replace")
    print("Start-up timings:")
    print("\n".join(ln for ln in timings.splitlines() if "ms" in ln))
    crash = adb("logcat", "-d", "-b", "crash", check=False).decode(errors="replace")
    if PKG in crash:
        s.failures.append("the crash log names the app")
        print(crash[-4000:])
    errors = adb("logcat", "-d", "*:E", check=False).decode(errors="replace")
    mine = [ln for ln in errors.splitlines() if "akkhor" in ln.lower()]
    if mine:
        print("Error lines that name the app:")
        print("\n".join(mine[-40:]))

    if s.failures:
        print("\nSmoke test failed:\n- " + "\n- ".join(s.failures))
        return 1
    print("\nSmoke test passed.")
    return 0


def dark(s):
    """Dark follows the phone: a fresh start with the phone in dark mode."""
    print("\nDark mode")
    sh(f"am force-stop {PKG}")
    sh("cmd uimode night yes")
    time.sleep(4)
    started = sh(f"am start -W -n {PKG}/.MainActivity")
    print("Cold start with books (am start -W):", " ".join(ln.strip() for ln in started.splitlines() if "Time" in ln))
    s.wait_for("akkhor-smoke", "start in dark mode, onboarding done")
    time.sleep(1)
    s.shot("14-library-dark")
    s.tap("Settings", "settings tab, dark")
    s.shot("15-settings-dark")
    s.alive("dark")
    if s.failures:
        print("\nSmoke test failed:\n- " + "\n- ".join(s.failures))
        return 1
    print("\nDark mode passed.")
    return 0


def release(s, apk, engine_sha):
    """The release build starts, and its engine loads (version in Settings)."""
    print("\nRelease build")
    sh(f"am force-stop {PKG}")
    adb("install", "-r", apk)
    # A small book for the first scan, and All files access granted the
    # way the system page would (O03 then moves on by itself).
    sh("mkdir -p /sdcard/Download")
    # A text book's title is its first line (the engine's peek).
    sh("printf 'akkhor-smoke\\nA short book in plain text for the smoke test.\\n' > /sdcard/Download/akkhor-smoke.txt")
    sh(f"appops set {PKG} MANAGE_EXTERNAL_STORAGE allow")
    sh(f"am start -W -n {PKG}/.MainActivity")
    time.sleep(3)
    s.shot("12-release-start")
    s.alive("release start")
    s.tap("Settings", "release settings tab")
    s.shot("13-release-settings")
    s.expect(engine_sha[:7], "release: engine loaded, its version in Settings")
    crash = adb("logcat", "-d", "-b", "crash", check=False).decode(errors="replace")
    if PKG in crash:
        s.fail("release: the crash log names the app")
        print(crash[-4000:])
    if s.failures:
        print("\nSmoke test failed:\n- " + "\n- ".join(s.failures))
        return 1
    print("\nRelease build passed.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
