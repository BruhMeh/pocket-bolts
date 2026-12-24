#!/usr/bin/env python3
"""Page tour: every page of an app in each language and font size, joined in one image per page, and whether it crashed.

Usage:
  page_tour.py <adb-serial> <package> (--holds LIST --as NAME | --no-holds) [--apk APP.apk] [--pages "..."]
               [--langs en,pt-BR,es] [--fonts 1.0,1.3] [--shots 8] [--done FILE:KEY ...] [--out DIR]
  page_tour.py --self-test

  --apk     installs this build for the tour and removes it at the end; refused when the package is already there
  --pages   how to walk, in order: "Name" is the page on screen, "KEY KEY>Name" presses keys first, "@" opens the app
            afresh. Example: "Home, BUTTON_R1>Games, @, BUTTON_L1>About". Pocket Bolts' own walk is built in.
  --done    for a debug build: a true/false setting to turn on first, as in ui:onboarding_done (its first pages seen)
  --shots   the most screens captured per page while D-pad Down scrolls it; equal ones are skipped,
            and a page longer than that is named

Only keys and screenshots: no taps (some screens miss them) and no uiautomator (it can unbind the handheld's own
accessibility service). It never presses A. The font size and the app's language go back to what they were, also when
the run is cut short with Ctrl-C.
Needs: adb, python 3.8+ with Pillow, a device awake and unlocked, Android 13+ for the languages.

Out: page-<n>-<name>.jpg (a column per language and font, a row per screen) and sheet.jpg (all pages, first screen).
Exit code: 0 every page seen, 1 a crash, 2 no crash but a page or a language was not seen.
"""
import argparse
import io
import re
import sys
import time
from pathlib import Path

import device_state as d
from device_state import LinkLost, Refused, adb, sh, step

L, R = "BUTTON_L1", "BUTTON_R1"
# L1 and R1 belong to the button test on Controls, so the walk goes there from the left and to the rest from the right.
WALKS = {"com.brumeh.pocketbolts": f"Setup, {R}>Emulators, {R}>Controls, @, {L}>About, {L}>Backup, {L}>Achievements, "
                                   f"{L}>BIOS, {L}>Folders, {L}>Looks, {L}>Filters"}


def parse_pages(text):
    """[(keys, name)], with name None for a fresh start."""
    out = []
    for part in (p.strip() for p in text.split(",")):
        if part == "@":
            out.append(([], None))
        elif part:
            keys, _, name = part.rpartition(">")
            out.append((keys.split(), name.strip()))
    return out


def shot():
    from PIL import Image
    png = adb("exec-out", "screencap -p").stdout
    try:
        return Image.open(io.BytesIO(png)).convert("RGB")
    except OSError:
        raise LinkLost("a screenshot came back cut")


def same(a, b):
    """The same screen, give or take a blinking cursor or a small moving preview."""
    from PIL import ImageChops
    if a is None or b is None or a.size != b.size:
        return False
    gone = ImageChops.difference(a.resize((155, 135)), b.resize((155, 135))).convert("L").point(lambda v: 255 if v > 24 else 0)
    return gone.histogram()[255] < 155 * 135 * 0.002


def settled(most=8):
    """The screen once two captures in a row agree, or the last one after [most] tries."""
    last = shot()
    for _ in range(most):
        now = shot()
        if same(last, now):
            return now
        last = now
    return last


def join(rows, path, width):
    """[rows] of (label, images) into one picture; a missing image stays empty."""
    from PIL import Image, ImageDraw
    pics = [i for _, r in rows for i in r if i]
    if not pics:
        return
    w, h = width, round(width * pics[0].height / pics[0].width)
    cols = max(len(r) for _, r in rows)
    sheet = Image.new("RGB", (w * cols + 4 * (cols - 1), (h + 22) * len(rows)), (90, 90, 90))
    draw = ImageDraw.Draw(sheet)
    for y, (labels, r) in enumerate(rows):
        for x, pic in enumerate(r):
            draw.text((x * (w + 4) + 6, y * (h + 22) + 5), labels[x] if x < len(labels) else "", fill="white")
            if pic:
                sheet.paste(pic.resize((w, h)), (x * (w + 4), y * (h + 22) + 22))
    sheet.save(path, quality=88)


class Tour:
    def __init__(self, a):
        self.a, self.pkg, self.out = a, a.package, Path(a.out)
        walk = a.pages or next((w for p, w in WALKS.items() if a.package in (p, p + ".debug")), None)
        if not walk:
            raise Refused("no built-in walk for this app: give --pages")
        self.pages = parse_pages(walk)
        self.shots, self.crashes, self.missed = {}, [], []

    def start(self):
        sh(f"am force-stop {self.pkg}")
        sh(f"am start -W -n {self.activity}")
        for _ in range(20):
            if self.on_top():
                break
            time.sleep(0.5)
        time.sleep(1)

    def on_top(self):
        return f" {self.pkg}/" in sh("dumpsys window | grep mCurrentFocus")

    def crashed(self):
        log = adb("logcat", "-d", "-v", "time", "-T", self.since).stdout.decode("utf8", "replace")
        m = re.search(r"FATAL EXCEPTION[^\n]*\n[^\n]*Process: %s,[^\n]*\n([^\n]*)" % re.escape(self.pkg), log)
        return m.group(1)[-160:] if m else "ANR" if f"ANR in {self.pkg}" in log else ""

    def check_crash(self, where):
        what = self.crashed()
        if what:
            self.crashes.append(where)
            print(f"  FAIL: {where}: crash: {what}", flush=True)
            (self.out / f"crash-{len(self.crashes)}.log").write_bytes(adb("logcat", "-d", "-v", "time", "-T", self.since).stdout)
        return bool(what)

    def back_to(self, keys):
        """The app again after a crash, on the page [keys] lead to: False when the way there crashes too."""
        time.sleep(1)  # the log is read by the second: the crash just reported must not count twice
        self.since = sh("date '+%m-%d %H:%M:%S.000'")
        self.start()
        for k in keys:
            sh(f"input keyevent {k}")
            time.sleep(0.5)
        self.last = settled()
        return not self.crashed()

    def walk(self, lang, font):
        label = f"{lang} {font}"
        self.start()
        self.last, path, lost = None, [], False
        for keys, name in self.pages:
            if name is None:
                self.start()
                self.last, path, lost = settled(), [], False
                continue
            path += keys
            if keys and not lost:
                sh("input keyevent " + " ".join(keys))
                time.sleep(0.5)
            first = settled()
            for _ in range(6 if keys and not lost else 0):
                if not same(self.last, first) or self.crashed():
                    break
                time.sleep(0.5)  # a slow page; the key is not pressed again, so one that was ignored still shows
                first = settled()
            if not lost and self.check_crash(f"{name}, {label}"):
                lost = not self.back_to(path)
                continue
            if lost or not self.on_top() or (keys and same(self.last, first)):
                self.missed.append(f"{name}, {label}")
                first.save(self.out / f"missed-{len(self.missed)}.png")
                print(f"  NOT RUN: {name}, {label}: " + ("behind a page that crashes" if lost else "the page did not open"), flush=True)
                continue
            seen = [first]
            for _ in range(self.a.shots - 1):
                sh("input keyevent" + " DPAD_DOWN" * 5)
                now = settled()
                if any(same(now, s) for s in seen) or not self.on_top():
                    break
                seen.append(now)
            else:
                print(f"  {name}, {label}: longer than {self.a.shots} screens, the rest is not in the image", flush=True)
            self.shots[name, label] = seen
            self.last = seen[-1]
            if self.check_crash(f"{name}, {label}, scrolling"):
                lost = not self.back_to(path)

    def sheets(self):
        names = [n for _, n in self.pages if n]
        labels = [f"{l} {f}" for l in self.a.langs for f in self.a.fonts]
        for i, n in enumerate(names, 1):
            cols = [self.shots.get((n, l), []) for l in labels]
            rows = [([f"{n}  {l}" for l in labels], [c[r] if r < len(c) else None for c in cols]) for r in range(max(map(len, cols), default=0))]
            join(rows, self.out / f"page-{i:02}-{re.sub(r'[^A-Za-z0-9]+', '-', n)}.jpg", 620)
        join([([f"{n}  {l}" for n in names], [(self.shots.get((n, l)) or [None])[0] for n in names]) for l in labels], self.out / "sheet.jpg", 420)

    def run(self):
        a = self.a
        d.usable()
        there = f"package:{self.pkg}" in sh("pm list packages").split()
        if a.apk and there:
            raise Refused(f"{self.pkg} is already installed: run without --apk, or remove it first")
        if not a.apk and not there:
            raise Refused(f"{self.pkg} is not installed: give --apk")
        self.out.mkdir(parents=True, exist_ok=True)
        self.since = sh("date '+%m-%d %H:%M:%S.000'")
        font = sh("settings get system font_scale")
        locales = int(sh("getprop ro.build.version.sdk")) >= 33
        m = re.search(r"are \[(.*?)\]", sh(f"cmd locale get-app-locales {self.pkg}")) if locales and there else None
        lang_was = m.group(1) if m else ""
        try:
            if a.apk:
                with step("install"):
                    r = adb("install", str(a.apk), timeout=300)
                    if b"Success" not in r.stdout:
                        raise Refused("install failed: " + (r.stdout + r.stderr).decode("utf8", "replace").strip()[-160:])
            for item in a.done:
                file, key = item.split(":")
                xml = f"<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map><boolean name=\"{key}\" value=\"true\" /></map>"
                # Only a file that is not there yet: the app's own settings are never replaced.
                sh(f"run-as {self.pkg} sh -c 'mkdir -p shared_prefs; [ -f shared_prefs/{file}.xml ] || cat > shared_prefs/{file}.xml'", data=xml.encode())
            self.activity = sh(f"cmd package resolve-activity --brief -c android.intent.category.LAUNCHER {self.pkg} | tail -1")
            if "/" not in self.activity:
                raise Refused("the app has no page to open")
            for lang in a.langs:
                if locales:
                    sh(f"cmd locale set-app-locales {self.pkg} --locales {lang}")
                elif lang != a.langs[0]:
                    self.missed.append(lang)
                    print(f"  NOT RUN: {lang}: Android 12 and older have no language per app", flush=True)
                    continue
                for f in a.fonts:
                    sh(f"settings put system font_scale {f}")
                    with step(f"{lang}, font {f}"):
                        self.walk(lang, f)
        finally:
            with step("put back"):
                undo = f"settings put system font_scale {font}" if font != "null" else "settings delete system font_scale"
                try:
                    sh(undo)
                    if a.apk:
                        sh(f"pm uninstall {self.pkg}")
                    else:
                        sh(f"am force-stop {self.pkg}")
                        if locales:
                            sh(f"cmd locale set-app-locales {self.pkg} --locales '{lang_was}'")
                    sh("input keyevent HOME")
                except LinkLost:
                    print(f"  NOT PUT BACK, adb link lost. By hand: {undo}" + (f"; pm uninstall {self.pkg}" if a.apk else f"; language of the app: '{lang_was}'"))
            with step("sheets"):
                self.sheets()


def self_test():
    assert parse_pages("Home, BUTTON_R1 BUTTON_R1>My games, @, BUTTON_L1>About") == [
        ([], "Home"), (["BUTTON_R1", "BUTTON_R1"], "My games"), ([], None), (["BUTTON_L1"], "About")]
    assert len([n for w in WALKS.values() for _, n in parse_pages(w) if n]) == 10
    from PIL import Image
    a, b = Image.new("RGB", (620, 540)), Image.new("RGB", (620, 540))
    assert same(a, b) and not same(a, None)
    b.paste((255, 255, 255), (0, 0, 200, 60))
    assert not same(a, b)
    print("self-test ok")


def main():
    if sys.argv[1:] == ["--self-test"]:
        return self_test()
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("serial")
    p.add_argument("package")
    d.hold_args(p)
    p.add_argument("--apk", type=Path)
    p.add_argument("--pages")
    p.add_argument("--langs", default="en,pt-BR,es", type=lambda s: s.split(","))
    p.add_argument("--fonts", default="1.0,1.3", type=lambda s: s.split(","))
    p.add_argument("--shots", default=8, type=int)
    p.add_argument("--done", action="append", default=[])
    p.add_argument("--out", default="qa-out/tour")
    a = p.parse_args()
    d.SERIAL = a.serial
    tour = None
    try:
        d.check_hold(a)
        tour = Tour(a)
        with step("page tour"):
            tour.run()
    except (Refused, LinkLost) as e:
        print(f"NOT RUN: {e}")
        sys.exit(1 if tour and tour.crashes else 2)
    print(f"== {len(tour.shots)} pages seen, {len(tour.crashes)} crashes, {len(tour.missed)} not seen. Images in {tour.out}")
    sys.exit(1 if tour.crashes else 2 if tour.missed else 0)


if __name__ == "__main__":
    main()
