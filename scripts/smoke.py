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
import io
import os
import re
import struct
import subprocess
import sys
import time
import zipfile
import zlib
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
        image = adb("exec-out", "screencap", "-p")
        if not image.startswith(b"\x89PNG"):
            raise RuntimeError("no screenshot")
        with open(os.path.join(self.out, f"{name}.png"), "wb") as f:
            f.write(image)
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


class Stages:
    """What passed so far, kept in OUT_DIR: when the emulator dies, the second try goes on from there."""

    def __init__(self, out):
        self.path = os.path.join(out, "PASSED")
        self.passed = set()
        if os.path.exists(self.path):
            with open(self.path) as f:
                self.passed = set(f.read().split())
        if self.passed:
            print("Passed before the emulator went away:", " ".join(sorted(self.passed)))

    def add(self, name):
        self.passed.add(name)
        with open(self.path, "w") as f:
            f.write("\n".join(sorted(self.passed)))


def device_present():
    r = subprocess.run(["adb", "get-state"], capture_output=True, check=False)
    return r.returncode == 0 and r.stdout.strip() == b"device"


def main():
    apk, out, engine_sha = sys.argv[1], sys.argv[2], sys.argv[3]
    release_apk = sys.argv[4] if len(sys.argv) > 4 else None
    s = Smoke(out)
    stages = Stages(out)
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
        if "walk" in stages.passed:
            status = onboard_again(s)
        else:
            status = walk(s, engine_sha)
            if status == 0:
                stages.add("walk")
        if status == 0:
            status = reader(s, stages)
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
    if sum(text == "Download" for text, _, _ in s.nodes()) != 1:
        s.fail("the folder's name should show once (O05)")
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

    # Tabs with nothing behind them yet are not there.
    for label in ("Archive", "Notes"):
        if s.find(label):
            s.fail(f"the {label} tab shows before it is built")
    # Back on another tab returns to the Library.
    s.tap("Settings", "settings tab, then back")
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


def onboard_again(s):
    """A fresh emulator on the second try: only the way into the Library."""
    sh("cmd uimode night no")
    sh(f"am start -W -n {PKG}/.MainActivity")
    s.wait_for("Continue", "welcome")
    s.tap("Continue", "continue")
    s.wait_for("Open library", "ready screen", seconds=60)
    s.tap("Open library", "open library")
    s.wait_for("Search books and text", "the Library")
    return 1 if s.failures else 0


# --- the reader (A3) --------------------------------------------------------

FIXTURES = os.path.join(os.path.dirname(os.path.abspath(__file__)), "fixtures")


def books(folder):
    """One book of every format: made here, or small ones from the engine's test corpus."""
    made = {}

    def put(name, data):
        made[name] = os.path.join(folder, name)
        with open(made[name], "wb") as f:
            f.write(data)

    walk_text = " ".join(f"Step {i} goes on along the river and past the old mill." for i in range(1, 60))
    lines = ["The Long Walk"] + [f"Paragraph {i}. {walk_text}" for i in range(1, 25)]
    put("long-walk.txt", "\n\n".join(lines).encode())
    # Bangla, and no cover: the app draws one.
    put("gram-bn.txt", "নদীর ধারের ছোট গ্রামের গল্প\n\nগ্রামটা ছোট, নদীটা বড়।\n".encode())
    put("three-parts.epub", epub())
    put("many-pages.pdf", pages_pdf(12))
    put("four-panels.cbz", comic())
    for name in ("en.kf7.mobi", "en.azw3", "bn.fb2", "locked.pdf"):
        with open(os.path.join(FIXTURES, name), "rb") as f:
            put(name, f.read())
    with open(made["three-parts.epub"], "rb") as f:
        put("cut-short.epub", f.read()[:700])
    return made


def epub():
    """Three chapters and a contents list."""
    out = io.BytesIO()
    with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as z:
        z.writestr(zipfile.ZipInfo("mimetype"), "application/epub+zip")
        z.writestr("META-INF/container.xml", '<?xml version="1.0"?><container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="book.opf" media-type="application/oebps-package+xml"/></rootfiles></container>')
        items = "".join(f'<item id="c{i}" href="c{i}.xhtml" media-type="application/xhtml+xml"/>' for i in (1, 2, 3))
        spine = "".join(f'<itemref idref="c{i}"/>' for i in (1, 2, 3))
        z.writestr("book.opf", f'<?xml version="1.0"?><package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="u"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:identifier id="u">akkhor-smoke</dc:identifier><dc:title>Three Parts</dc:title><dc:creator>Akkhor Test</dc:creator><dc:language>en</dc:language></metadata><manifest><item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>{items}</manifest><spine>{spine}</spine></package>')
        links = "".join(f'<li><a href="c{i}.xhtml">Chapter {i}</a></li>' for i in (1, 2, 3))
        z.writestr("nav.xhtml", f'<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops"><head><title>Contents</title></head><body><nav epub:type="toc"><ol>{links}</ol></nav></body></html>')
        text = " ".join("The boat went slowly between the reeds, and nobody on it said a word." for _ in range(14))
        for i in (1, 2, 3):
            body = "".join(f"<p>{text}</p>" for _ in range(8))
            z.writestr(f"c{i}.xhtml", f'<html xmlns="http://www.w3.org/1999/xhtml"><head><title>Chapter {i}</title></head><body><h1>Chapter {i}</h1>{body}</body></html>')
    return out.getvalue()


def comic():
    """Four plain pages of different colours."""
    out = io.BytesIO()
    with zipfile.ZipFile(out, "w") as z:
        for i, rgb in enumerate(((200, 60, 60), (60, 160, 90), (70, 90, 190), (200, 160, 60)), 1):
            w, h = 300, 450
            rows = b"".join(b"\0" + row(rgb, w, 20 < y < h - 20) for y in range(h))
            z.writestr(f"p{i}.png", png(w, h, rows))
    return out.getvalue()


def row(rgb, w, inside):
    edge = bytes((250, 250, 250))
    return edge * 20 + (bytes(rgb) if inside else edge) * (w - 40) + edge * 20


def png(w, h, rows):
    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0)) + chunk(b"IDAT", zlib.compress(rows)) + chunk(b"IEND", b"")


def pages_pdf(count):
    """A PDF of [count] pages of text."""
    objects = [b"<</Type/Catalog/Pages 2 0 R>>", b"", b"<</Type/Font/Subtype/Type1/BaseFont/Helvetica>>", b"<</Title(Many Pages)>>"]
    kids = []
    for n in range(1, count + 1):
        text = [f"BT /F1 20 Tf 50 780 Td (Part {n} of the test) Tj ET"]
        text += [f"BT /F1 11 Tf 50 {740 - 16 * i} Td (Line {i} of page {n} says that the river was low that summer.) Tj ET" for i in range(38)]
        content = "\n".join(text).encode()
        kids.append(len(objects) + 1)
        objects.append(b"<</Type/Page/Parent 2 0 R/MediaBox[0 0 595 842]/Contents %d 0 R/Resources<</Font<</F1 3 0 R>>>>>>" % (len(objects) + 2))
        objects.append(b"<</Length %d>>stream\n" % len(content) + content + b"\nendstream")
    objects[1] = b"<</Type/Pages/Kids[" + b" ".join(b"%d 0 R" % k for k in kids) + b"]/Count %d>>" % count
    return pdf_file(objects, info=4)


def pdf_file(objects, info):
    out = bytearray(b"%PDF-1.4\n")
    offsets = []
    for i, body in enumerate(objects, 1):
        offsets.append(len(out))
        out += b"%d 0 obj\n" % i + body + b"\nendobj\n"
    xref = len(out)
    out += b"xref\n0 %d\n0000000000 65535 f \n" % (len(objects) + 1)
    for off in offsets:
        out += b"%010d 00000 n \n" % off
    out += b"trailer\n<</Size %d/Root 1 0 R/Info %d 0 R>>\nstartxref\n%d\n%%%%EOF\n" % (len(objects) + 1, info, xref)
    return bytes(out)


class Reader:
    """Steps inside the reader. The page's node is described as "title, Page 3 of 12"."""

    def __init__(self, s):
        self.s = s
        w, h = re.findall(r"(\d+)x(\d+)", sh("wm size"))[-1]
        self.w, self.h = int(w), int(h)

    def touch(self, x, y, wait=1.0):
        sh(f"input tap {int(self.w * x)} {int(self.h * y)}")
        time.sleep(wait)

    def open(self, query, title, what):
        """Finds the book by search and opens it."""
        self.s.tap("Search books and text", f"{what}: search")
        sh(f"input text {query}")
        time.sleep(2)
        self.s.tap(title, f"{what}: its card")

    def tip(self):
        """The tap tip shows on the first book after an install (R10)."""
        time.sleep(1.5)
        if self.s.find("Got it"):
            print("ok   the tap tip (R10)")
            self.s.shot("20-tip")
            self.s.tap("Got it", "close the tip")
        # A book's first open shows the controls for 2.5 s.
        time.sleep(3.5)

    def go_to(self, page):
        self.touch(0.5, 0.5, 2)
        self.s.tap("More", "more")
        self.s.tap("Go to page", "go to page")
        sh(f"input text {page}")
        time.sleep(1)
        self.s.tap("Go", "go")
        self.expect_page(page, f"go to page {page}")

    def leave(self):
        for _ in range(5):
            if self.s.find("Search books and text"):
                return
            sh("input keyevent KEYCODE_BACK")
            time.sleep(1.5)
        self.s.fail("back from the reader: the Library is not there")

    def page(self):
        """The page number in the page's description, or None."""
        for _, desc, _ in self.s.nodes():
            m = re.search(r", Page (\d+) of (\d+)$", desc)
            if m:
                return int(m.group(1))
        return None

    def expect_page(self, want, what):
        got = None
        for _ in range(6):
            got = self.page()
            if got == want:
                print(f"ok   {what}: page {got}")
                return
            time.sleep(1)
        self.s.fail(f"{what}: page {got}, expected {want}")


def memory(when):
    text = sh(f"dumpsys meminfo {PKG}")
    parts = re.findall(r"(Java Heap|Native Heap|Code|Graphics|TOTAL PSS): +(\d+)", text)
    print(f"Memory, {when} (debug build): " + ", ".join(f"{k} {int(v) // 1024} MB" for k, v in parts))


def in_library(s, title):
    """Taps the card whose description names [title]; False when it is not on screen."""
    cards = [b for _, d, b in s.nodes() if title in d and b]
    if not cards:
        return False
    b = cards[-1]
    sh(f"input tap {(b[0] + b[2]) // 2} {(b[1] + b[3]) // 2}")
    return True


def reader_languages(s, r):
    """The controls and sheets in Bangla and Hindi."""
    for tag, contents, appearance in (("bn", "সূচিপত্র", "চেহারা"), ("hi", "विषय सूची", "रूप")):
        sh(f"am force-stop {PKG}")
        sh(f"cmd locale set-app-locales {PKG} --locales {tag}")
        sh(f"am start -W -n {PKG}/.MainActivity")
        time.sleep(5)
        s.shot(f"43-{tag}-library")
        if not in_library(s, "The Long Walk"):
            s.fail(f"{tag}: the book is not in the Library")
            continue
        time.sleep(4)
        r.touch(0.5, 0.5, 2)
        s.expect(contents, f"{tag}: controls")
        s.shot(f"43-{tag}-controls")
        s.tap(appearance, f"{tag}: appearance")
        s.shot(f"44-{tag}-appearance")
    sh(f"am force-stop {PKG}")
    sh(f"cmd locale set-app-locales {PKG} --locales en")
    sh(f"am start -W -n {PKG}/.MainActivity")
    time.sleep(4)


def reader_text(s, r):
    """A long text file: the tip, taps, keys, controls, side bar, go to page."""
    r.open("walk", "The Long Walk", "TXT")
    r.tip()
    s.wait_for("The Long Walk, Page 1 of", "TXT open, pages counted")
    s.shot("21-txt-immersive")
    r.touch(0.9, 0.5)
    r.expect_page(2, "a tap on the right")
    r.touch(0.9, 0.5, 0.05)
    r.touch(0.9, 0.5)
    r.expect_page(4, "two quick taps")
    r.touch(0.1, 0.5)
    r.expect_page(3, "a tap on the left")
    sh(f"input swipe {int(r.w * .8)} {r.h // 2} {int(r.w * .2)} {r.h // 2} 200")
    r.expect_page(4, "a swipe")
    sh("input keyevent KEYCODE_VOLUME_DOWN")
    r.expect_page(5, "the volume key")
    r.touch(0.5, 0.5, 2)
    s.expect("Contents", "controls (R02)")
    s.expect("Position in book", "side bar")
    s.shot("22-txt-controls")
    s.tap("Next page", "the next arrow")
    r.expect_page(6, "the next arrow")
    box = s.find("Next page")
    if box:
        x, y = (box[0] + box[2]) // 2, (box[1] + box[3]) // 2
        hold = subprocess.Popen(["adb", "shell", f"input swipe {x} {y} {x} {y} 2500"])
        time.sleep(1.8)
        s.shot("23-hold")
        hold.wait()
        time.sleep(1)
        now = r.page()
        print(f"     held the arrow 2.5 s: page {now}")
        if not now or now < 9:
            s.fail(f"holding the arrow turned to page {now}, expected 9 or more")
    bar = s.find("Position in book")
    if bar:
        x = bar[2] - 30
        drag = subprocess.Popen(["adb", "shell", f"input swipe {x} {bar[1] + 200} {x} {(bar[1] + bar[3]) // 2} 2500"])
        time.sleep(1.8)
        s.shot("24-scrub")
        drag.wait()
        time.sleep(1)
        s.expect("Back to page", "after the side bar: the way back")
    s.tap("More", "more menu (S10)")
    s.expect("Show in folder", "more menu")
    s.shot("25-more")
    s.tap("Go to page", "go to page (S11)")
    sh("input text 7")
    time.sleep(1)
    s.shot("26-go-to")
    sh("input text 999")
    s.tap("Go", "go, out of range")
    s.expect("Type a number from 1 to", "a wrong page number says so")
    sh("input keyevent " + " ".join(["KEYCODE_DEL"] * 7))
    sh("input text 7")
    s.tap("Go", "go")
    r.expect_page(7, "go to page 7")

    r.leave()


def reader_look(s, r):
    """Appearance: a live relayout, and the place stays."""
    r.open("walk", "The Long Walk", "TXT")
    r.tip()
    time.sleep(3)
    r.go_to(7)
    s.tap("Appearance", "appearance (S05)")
    s.shot("27-appearance")
    s.tap("Night", "night theme")
    s.tap("Sans", "sans font")
    s.tap("Loose", "loose lines")
    s.shot("28-appearance-changed")
    sh("input keyevent KEYCODE_BACK")
    time.sleep(3)
    s.shot("29-night")
    changed = r.page()
    print(f"     page 7 is page {changed} with loose lines")
    s.alive("after a relayout")
    s.tap("Appearance", "appearance again")
    s.tap("Tight", "tight lines")
    s.tap("Normal", "normal lines")
    s.tap("Serif", "serif font")
    s.tap("Paper", "paper theme")
    sh("input keyevent KEYCODE_BACK")
    r.expect_page(7, "the same place after the relayouts")

    r.leave()


def reader_place(s, r):
    """Rotation, then a killed process: the same place."""
    r.open("walk", "The Long Walk", "TXT")
    r.tip()
    time.sleep(3)
    r.go_to(7)
    sh("settings put system accelerometer_rotation 0")
    sh("settings put system user_rotation 1")
    time.sleep(4)
    s.shot("30-landscape")
    s.alive("rotated")
    sh("settings put system user_rotation 0")
    time.sleep(4)
    r.expect_page(7, "the same place after two rotations")
    sh("input keyevent KEYCODE_HOME")
    time.sleep(2)
    sh(f"am kill {PKG}")
    time.sleep(1)
    if adb("shell", "pidof", PKG, check=False).strip():
        print("     (the process was not killed; force-stop instead)")
    sh(f"am start -W -n {PKG}/.MainActivity")
    time.sleep(3)
    r.expect_page(7, "the same place after the process was killed")
    r.leave()


def reader_epub(s, r):
    """EPUB: contents, chapter edges, scroll mode. First the covers the app draws, with an author and in Bangla."""
    for query, name in (("gram", "19-cover-bn"), ("three", "19-cover-author")):
        s.tap("Search books and text", f"{name}: search")
        sh(f"input text {query}")
        time.sleep(2)
        s.shot(name)
        r.leave()
    r.open("three", "Three Parts", "EPUB")
    r.tip()
    s.wait_for("Three Parts, Page 1 of", "EPUB open")
    r.touch(0.5, 0.5, 2)
    s.shot("31-epub-controls")
    s.tap("Contents", "contents (S03)")
    s.expect("Reading now", "the current chapter")
    s.shot("32-contents")
    sh("input keyevent KEYCODE_BACK")
    time.sleep(1)
    bar = s.find("Position in book")
    if bar:
        x = bar[2] - 40
        drag = subprocess.Popen(["adb", "shell", f"input swipe {x} {bar[1] + 100} {x} {(bar[1] + bar[3]) // 2} 2500"])
        time.sleep(1.8)
        s.shot("32b-epub-scrub")
        drag.wait()
        time.sleep(1)
    s.tap("Contents", "contents again")
    s.tap("Chapter 3", "chapter 3")
    time.sleep(1)
    at = r.page()
    s.shot("33-epub-chapter-3")
    r.touch(0.1, 0.5)
    r.expect_page((at or 0) - 1, "back over a chapter edge")
    r.touch(0.9, 0.5)
    r.expect_page(at, "forward over a chapter edge")
    r.touch(0.5, 0.5, 2)
    s.tap("Appearance", "appearance")
    s.tap("Scroll", "scroll mode (R05)")
    sh("input keyevent KEYCODE_BACK")
    time.sleep(1)
    r.touch(0.5, 0.5, 2)
    sh(f"input swipe {r.w // 2} {int(r.h * .7)} {r.w // 2} {int(r.h * .45)} 400")
    time.sleep(1.5)
    s.shot("34-scroll")
    s.alive("scroll mode")
    r.leave()


def reader_pdf(s, r):
    """PDF: pages, reflow and back."""
    r.open("many", "Many Pages", "PDF")
    r.tip()
    s.wait_for("Many Pages, Page 1 of 12", "PDF open")
    s.shot("35-pdf-immersive")
    r.touch(0.9, 0.5)
    r.touch(0.9, 0.5)
    r.expect_page(3, "PDF pages turn")
    r.touch(0.5, 0.5, 2)
    s.shot("36-pdf-controls")
    s.tap("Reflow", "reflow (R07)")
    time.sleep(2)
    s.shot("37-pdf-reflow")
    s.tap("Page", "back to pages")
    r.expect_page(3, "the same page after reflow and back")
    memory("a PDF open")
    r.leave()


def reader_comic(s, r):
    """A comic to its end: finished, and the end card."""
    r.open("four", "four-panels", "CBZ")
    r.tip()
    s.wait_for("four-panels, Page 1 of 4", "CBZ open")
    s.shot("38-cbz")
    for _ in range(4):
        r.touch(0.9, 0.5)
    time.sleep(1.5)
    s.expect("Start again", "the end card (R11)")
    s.shot("39-end")
    s.tap("Back to library", "to the Library")
    # The Library as it was: the search is still open.
    s.expect("Close search", "the search the book was opened from")
    r.leave()


def reader_kindle(s, r):
    """MOBI, AZW3 and FB2 open and turn."""
    for query, title, what in (("kf7", "The River Village", "MOBI"), ("azw3", "", "AZW3"), ("fb2", "", "FB2")):
        s.tap("Search books and text", f"{what}: search")
        sh(f"input text {query}")
        time.sleep(2)
        cards = [b for _, d, b in s.nodes() if d.endswith("New") and b]
        if not cards:
            s.fail(f"{what}: no new book for '{query}'")
        else:
            b = cards[0]
            sh(f"input tap {(b[0] + b[2]) // 2} {(b[1] + b[3]) // 2}")
            time.sleep(5)
            r.tip()
            n = r.page()
            print(f"     {what}: page {n}")
            if n != 1:
                s.fail(f"{what}: page {n}, expected 1")
            r.touch(0.9, 0.5)
            r.expect_page(2, f"{what} turns")
            s.shot("40-" + what.lower())
        r.leave()


def reader_locked(s, r):
    """A locked PDF: a wrong password, then the right one, kept."""
    r.open("lock", "locked", "locked PDF")
    s.expect("Password needed", "password (X10)")
    sh("input text wrong")
    s.tap("Open", "a wrong password")
    s.expect("That password didn't work", "the wrong password says so")
    s.shot("41-password")
    sh("input keyevent KEYCODE_MOVE_END")
    sh("input keyevent " + " ".join(["KEYCODE_DEL"] * 8))
    sh("input text user123")
    s.tap("Remember on this phone", "remember")
    s.tap("Open", "the right password")
    time.sleep(2)
    print(f"     locked PDF: page {r.page()}")
    if r.page() is None:
        s.fail("the locked PDF did not open with its password")
    r.leave()
    r.open("lock", "locked", "locked PDF again")
    time.sleep(2)
    if s.find("Password needed") or r.page() is None:
        s.fail("the kept password was not used")
    else:
        print("ok   the kept password opens the PDF")
    r.leave()


def reader_damaged(s, r):
    """A file cut short."""
    r.open("cut", "cut-short", "damaged EPUB")
    s.expect("This file can't be opened", "damaged file (X02)")
    s.shot("42-damaged")
    r.leave()


def reader(s, stages):
    """Every format opens, turns and keeps its place; the controls, contents, appearance, password and error screens."""
    print("\nReader")
    folder = os.path.join(s.out, "books")
    os.makedirs(folder, exist_ok=True)
    for name, path in books(folder).items():
        adb("push", path, f"/sdcard/Download/{name}")
    sh(f"am force-stop {PKG}")
    sh(f"am start -W -n {PKG}/.MainActivity")
    if not s.wait_for("Library", "the Library again"):
        return 1
    time.sleep(8)  # the scan at start
    memory("the Library open")
    r = Reader(s)
    for name, stage in (
        ("text", reader_text), ("look", reader_look), ("epub", reader_epub), ("pdf", reader_pdf), ("comic", reader_comic),
        ("kindle", reader_kindle), ("locked", reader_locked), ("damaged", reader_damaged), ("place", reader_place),
        ("languages", reader_languages),
    ):
        if name in stages.passed:
            continue
        print(f"\nReader: {name}")
        before = len(s.failures)
        stage(s, r)
        if len(s.failures) == before:
            stages.add(name)
        elif not device_present():
            return 1
        else:
            # The next stage starts from the Library whatever happened here.
            sh(f"am force-stop {PKG}")
            sh(f"am start -W -n {PKG}/.MainActivity")
            time.sleep(4)
            if not s.find("Search books and text"):
                r.leave()

    timings = adb("logcat", "-d", "-s", "AkkhorTiming:I", check=False).decode(errors="replace")
    print("First pages on this emulator:")
    print("\n".join(ln for ln in timings.splitlines() if "first page" in ln))
    crash = adb("logcat", "-d", "-b", "crash", check=False).decode(errors="replace")
    if PKG in crash:
        s.fail("the crash log names the app")
        print(crash[-6000:])
    if s.failures:
        print("\nSmoke test failed:\n- " + "\n- ".join(s.failures))
        return 1
    print("\nReader passed.")
    return 0


def dark(s):
    """Dark follows the phone: a fresh start with the phone in dark mode."""
    print("\nDark mode")
    sh(f"am force-stop {PKG}")
    sh("cmd uimode night yes")
    time.sleep(4)
    started = sh(f"am start -W -n {PKG}/.MainActivity")
    print("Cold start with books (am start -W):", " ".join(ln.strip() for ln in started.splitlines() if "Time" in ln))
    s.wait_for("Library", "start in dark mode, onboarding done")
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
    s.expect("Continue reading, The Long Walk, Page 7 of", "the hero card and its page")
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
