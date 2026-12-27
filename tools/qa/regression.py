#!/usr/bin/env python3
# Proven on a device (fails on a build with the fault and passes on the fixed one, twice each; MICRO 2): a second A on
# Emulators, Controls and Folders presses nothing (the other pages are not pressed by design, BIOS can't show it),
# Backup has a reachable Save with Full backup, the update over an older version keeps the test files. Putting the
# device back was right in every run.
# Not proven: the folders question (caught on the faulty build; on the fixed one passed once and unread once, the page
# kept redrawing), loading the saved file back (the import checklist could not be set on the MICRO 2), the check that a
# page never stops drawing, and this version's update check (lastUpdateTime), which has only had the self-test.
"""Pocket Bolts device regression: drives a debug build over adb with the D-pad and says pass or fail.

Usage:
  regression.py <adb-serial> [debug.apk] (--holds LIST --as NAME | --no-holds) [--only sections,folders,...]
                [--update-from OLD.apk [--update-to NEW.apk]]
  regression.py <adb-serial> --restore        put a device back after a run that lost its adb link (same $OUT)
  regression.py --self-test                   check the parsers, no device needed

  debug.apk      the build to test (default: the newest debug APK of this checkout); it runs beside the release app
  --update-from  the published version: installed first, then updated to --update-to (default: the build under test).
                 Both must be the same kind. A signed pair needs a device without the release app, which the run
                 installs and removes: the owner's app is never touched.
  --holds, --as  a shared markdown list of who holds each device; the run starts only when NAME holds this one
  --only         sections, folders, backup, update (default: all; update needs --update-from)

Needs: adb, python 3.8+, a handheld with RetroArch (com.retroarch.aarch64) opened once and closed now, awake and
unlocked, with root (AYANEO's xsu or its daemon) or Shizuku running. Android 13+ runs in English, older ones in the
device's language (English, Portuguese or Spanish).

What it writes: its own folder (BoltsRegression on internal storage), one zip in Download, and retroarch.cfg, which is
backed up on the device first and pointed at that folder while the run lasts. RetroArch itself is never opened. The
owner's saves and states are compared by md5 after each area; the run stops at the first difference.

Starts and ends are timed. One line per check: PASS, FAIL, or NOT RUN (a lost adb link, or something the device does not have; never a pass).
Exit code: 0 all passed, 1 a failure, 2 nothing failed but something did not run, or the run refused to start.
Screenshots and the log of each failure go to $OUT (default ./qa-out). The log can name games: keep it private.
Not covered: real pad hardware, emulators' guided setups, anything that downloads, pictures, sound and touch feel.
"""
import argparse
import hashlib
import io
import os
import re
import sys
import time
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path

import device_state as d
from device_state import RA, RA_DIR, LinkLost, Refused, adb, cat, cfg_get, linked, md5s, sh, step

REPO = Path(__file__).resolve().parents[2]
OUT = Path(os.environ.get("OUT", "qa-out"))
CFG = f"{RA_DIR}/retroarch.cfg"
ROOT = "/storage/emulated/0/BoltsRegression"
KEEP = "/data/local/tmp/bolts-regression"
# The two folders of the owner that an import writes to whatever retroarch.cfg says.
SHARED = {"pads": f"{d.RA_SHARED}/autoconfig", "presets": f"{d.RA_SHARED}/shaders/pocketbolts"}
DOWNLOAD = "/storage/emulated/0/Download"
# Device settings a run can change (Bolts turns its accessibility service on and off): saved whole on the PC first.
SETTINGS = [("secure", "enabled_accessibility_services"), ("secure", "accessibility_enabled"),
            ("secure", "notified_non_accessibility_category_services")]
STATE = "settings-before.json"
ACTIVITY = "com.brumeh.pocketbolts.MainActivity"
SECTIONS = ["nav_setup", "nav_emulators", "step_controls", "nav_filters", "step_looks",
            "step_folders", "step_bios", "nav_achievements", "nav_backup", "nav_about"]
FOLDER_KEYS = {"rgui_browser_directory": "ROMs", "system_directory": "BIOS",
               "savefile_directory": "Saves", "savestate_directory": "States"}


class NeverStill(Exception):
    """The page keeps drawing with nothing pressed, so it can't be read: a fault of the app, never a pass."""


class NotRun(Exception):
    """This check can't be made here; the reason is the message."""


# --- adb --------------------------------------------------------------------------------------------------------------
def write(path, data):
    """Into the file as it is there: a push would replace its owner, and the app that owns it could no longer save.
    The bytes go through a pushed temp file: piped into adb's stdin they are not always kept as they are."""
    import tempfile
    with tempfile.NamedTemporaryFile(delete=False) as t:
        t.write(data)
    try:
        adb("push", t.name, "/data/local/tmp/qa-write")
    finally:
        os.unlink(t.name)
    sh(f"cat /data/local/tmp/qa-write > '{path}'; rm -f /data/local/tmp/qa-write")
    if cat(path) != data:
        raise Refused(f"could not write {path}")


def key(*names, wait=0.4):
    sh("input keyevent " + " ".join(names))
    time.sleep(wait)


# --- parsers ----------------------------------------------------------------------------------------------------------
def cfg_set(cfg, values):
    for k, v in values.items():
        line = f'{k} = "{v}"'.encode()
        cfg, n = re.subn(rb"^%s\s*=[^\r\n]*" % k.encode(), lambda _: line, cfg, flags=re.M)
        if not n:
            cfg = cfg.rstrip(b"\n") + b"\n" + line + b"\n"
    return cfg


class Node:
    def __init__(self, e):
        self.text = e.get("text") or e.get("content-desc") or ""
        self.pkg, self.cls = e.get("package"), e.get("class")
        self.focused = e.get("focused") == "true"
        self.state = tuple(e.get(k) for k in ("enabled", "checked", "selected"))
        self.box = tuple(int(v) for v in re.findall(r"-?\d+", e.get("bounds", "0,0,0,0")))

    def holds(self, o):
        a, b = self.box, o.box
        return b[0] >= a[0] and b[1] >= a[1] and b[2] <= a[2] and b[3] <= a[3]

    def area(self):
        return (self.box[2] - self.box[0]) * (self.box[3] - self.box[1])

    def centre(self):
        return (self.box[0] + self.box[2]) // 2, (self.box[1] + self.box[3]) // 2


def parse(xml):
    xml = xml[xml.find("<?xml"):xml.rfind("</hierarchy>") + len("</hierarchy>")]
    return [Node(e) for e in ET.fromstring(xml).iter("node")]


def focus(nodes):
    # A focused node as large as the page is the app's window with nothing focused in it, not a control.
    f = [n for n in nodes if n.focused and n.area() < nodes[0].area() / 2]
    return f[-1] if f else None


def names(nodes, f=None):
    """The texts of the focused control."""
    f = f or focus(nodes)
    return [n.text for n in nodes if n.text and f.holds(n)] if f else []


def find(nodes, label):
    return next((n for n in nodes if n.text == label), None)


def key_gap(dump):
    """Milliseconds between the presses of the last two keys in `dumpsys input` (each key is a down and an up)."""
    recent = dump[dump.rfind("RecentQueue"):].split("PendingEvent")[0]
    ages = [int(m) for m in re.findall(r"KeyEvent.*?age=(\d+)", recent)]
    return ages[-4] - ages[-2] if len(ages) >= 4 else None


def strings(lang):
    res = REPO / "app/src/main/res"
    folder = {"pt": "values-pt-rBR", "es": "values-es"}.get(lang, "values")
    out = {}
    for d in ("values", folder):
        for e in ET.parse(res / d / "strings.xml").getroot().iter("string"):
            out[e.get("name")] = re.sub(r"\\(['\"@?])", r"\1", "".join(e.itertext())).strip('"')
    return out


def package_of(apk):
    raw = zipfile.ZipFile(apk).read("AndroidManifest.xml")
    text = raw.decode("utf-16-le", "ignore") + raw[1:].decode("utf-16-le", "ignore") + raw.decode("latin-1")
    return "com.brumeh.pocketbolts" + (".debug" if "com.brumeh.pocketbolts.debug" in text else "")


# --- results ----------------------------------------------------------------------------------------------------------
results = {"PASS": 0, "FAIL": 0, "NOT RUN": 0}
failures = []
started = time.time()
since = ""


def line(kind, text):
    results[kind] += 1
    print(f"  {kind}: {text}", flush=True)
    if kind != "FAIL":
        return
    failures.append(text)
    n = len(failures)
    (OUT / f"fail-{n}.png").write_bytes(adb("exec-out", "screencap -p").stdout)
    (OUT / f"fail-{n}.log").write_bytes(adb("logcat", "-d", "-v", "time", "-T", since).stdout)


def check(ok, text, got=""):
    line("PASS" if ok else "FAIL", text + (f" ({got})" if got and not ok else ""))
    return ok


# --- the app ----------------------------------------------------------------------------------------------------------
class App:
    def __init__(self, pkg, tr):
        self.pkg, self.tr = pkg, tr

    def ui(self):
        for _ in range(10):
            raw = adb("exec-out", "uiautomator dump /dev/tty 2>/dev/null").stdout.decode("utf8", "replace")
            if "</hierarchy>" in raw:
                return parse(raw)
            time.sleep(2)  # uiautomator gives up while a page still animates
        frames = lambda: int((re.search(r"Total frames rendered: (\d+)", sh(f"dumpsys gfxinfo {self.pkg}")) or [0, 0])[1])
        a = frames()
        time.sleep(3)
        drawn = frames() - a
        if drawn > 20:
            raise NeverStill(f"the page never stops drawing: {drawn} frames in 3 s with nothing pressed")
        raise NotRun("the screen could not be read")

    def install(self, apk):
        r = adb("install", "-r", str(apk), timeout=300)
        if b"Success" not in r.stdout:
            raise Refused("install failed: " + (r.stdout + r.stderr).decode("utf8", "replace").strip()[-200:])

    def ready(self):
        """Shizuku's own question and the language. File access is left to the app: it must give it to itself."""
        sh(f"pm grant {self.pkg} moe.shizuku.manager.permission.API_V23 2>/dev/null; "
           f"cmd locale set-app-locales {self.pkg} --locales en 2>/dev/null")

    def seed(self):
        """A finished setup that uses the run's own folders (debug builds only). No sign-in, nothing to download."""
        flags = ["folders_applied", "profile_applied", "shaders_applied", "looks_applied", "looks_profile_checked", "cores_installed"]
        paths = {"roms": "ROMs", "bios": "BIOS", "saves": "Saves", "states": "States"}
        setup = ("<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>" +
                 "".join(f'<boolean name="{k}" value="true" />' for k in flags) +
                 "".join(f'<string name="{k}">{ROOT}/{v}</string>' for k, v in paths.items()) +
                 '<int name="shader_plan" value="99" /></map>')
        done = "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map><boolean name=\"onboarding_done\" value=\"true\" /></map>"
        sh(f"am force-stop {self.pkg}")
        for name, text in (("setup", setup), ("ui", done)):
            sh(f"run-as {self.pkg} sh -c 'mkdir -p shared_prefs; cat > shared_prefs/{name}.xml'", data=text.encode())

    def open(self):
        sh(f"am force-stop {self.pkg}; am start -W -n {self.pkg}/{ACTIVITY}")
        time.sleep(3)

    def signature(self, nodes):
        top = re.search(r"mCurrentFocus=Window\{\S+ \S+ ([^/}]+)", sh("dumpsys window | grep mCurrentFocus"))
        ime = "mInputShown=true" in sh("dumpsys input_method | grep -m1 -o 'mInputShown=[a-z]*'")
        return (top.group(1) if top else "", ime, tuple((n.text, n.box, n.focused, n.state) for n in nodes))

    def settled(self, first=1.5):
        """The screen once two reads in a row agree (a scan or a list still loading changes it)."""
        time.sleep(first)
        last = None
        for _ in range(12):
            nodes = self.ui()
            now = self.signature(nodes)
            if now == last:
                return nodes, now
            last = now
            time.sleep(0.7)
        raise NotRun("the page never stopped changing")

    def to_rail(self, section):
        """Focus on [section] in the rail, by D-pad; checked, so the A that follows can only open that section."""
        rail = [self.tr[s] for s in SECTIONS]
        want = SECTIONS.index(section)
        for _ in range(12):
            nodes = self.ui()
            f = focus(nodes)
            here = next((t for t in names(nodes, f) if t in rail), None)
            # The rail shows every section's name only while it holds focus.
            on_rail = f and here and f.box[0] < 60 and sum(find(nodes, t) is not None for t in rail) >= len(rail) - 1
            if not on_rail:
                key("DPAD_LEFT")
                continue
            step = want - rail.index(here)
            if step == 0:
                return
            key(*["DPAD_DOWN" if step > 0 else "DPAD_UP"] * abs(step), wait=0.6)
        raise NotRun("the rail could not be reached with the D-pad")

    def goto(self, label, tries=24):
        """D-pad focus onto the control named [label]: True once it has it. Never presses A."""
        last, way = None, "DPAD_DOWN"
        for _ in range(tries):
            nodes = self.ui()
            f, t = focus(nodes), find(nodes, label)
            if f and label in names(nodes, f):
                return True
            stuck = f is not None and last == f.box
            last = f.box if f else None
            if not f or not t:
                # A list drops what is scrolled away: down to its end, then up to its start.
                if stuck:
                    way = "DPAD_UP" if way == "DPAD_DOWN" else "DPAD_DOWN"
                key(way)
                continue
            (fx, fy), (tx, ty) = f.centre(), t.centre()
            across = "DPAD_RIGHT" if tx > fx else "DPAD_LEFT"
            down = "DPAD_DOWN" if ty > fy else "DPAD_UP"
            same_row = f.box[1] < ty < f.box[3]
            key(across if same_row != stuck else down)
        return False

    @staticmethod
    def ticked(nodes):
        """Whether the focused chip is ticked; None when nothing has the focus."""
        f = focus(nodes)
        states = [n.state for n in nodes if f and f.holds(n)]
        return None if not f else any(checked == "true" or selected == "true" for _, checked, selected in states)

    def press(self, label):
        if not self.goto(label):
            return False
        key("BUTTON_A", wait=1)
        return True

    def two(self, low, high, sleep):
        """Two presses of A with [low]..[high] ms between them, measured in Android's own input queue."""
        sh(f"input keyevent BUTTON_A & sleep {sleep}; input keyevent BUTTON_A; wait")
        gap = key_gap(sh("dumpsys input"))
        return gap if gap is not None and low <= gap <= high else None

    def crashed(self):
        log = adb("logcat", "-d", "-v", "time", "-T", since).stdout.decode("utf8", "replace")
        m = re.search(r"FATAL EXCEPTION[^\n]*\n[^\n]*Process: %s,[^\n]*\n([^\n]*)" % re.escape(self.pkg), log)
        return m.group(1)[-160:] if m else "ANR" if f"ANR in {self.pkg}" in log else ""


class Run:
    def __init__(self, args):
        self.args = args
        self.apk = Path(args.apk)
        self.pkg = package_of(self.apk)
        self.installed_release = False
        self.zips = []
        self.saves = None

    # --- before and after ---------------------------------------------------------------------------------------------
    def refuse(self):
        d.usable()
        if not self.pkg.endswith(".debug"):
            raise Refused("the build under test must be a debug build: it runs beside the owner's app")
        pkgs = sh("pm list packages").split()
        if f"package:{self.pkg}" in pkgs:
            raise Refused(f"{self.pkg} is already installed: remove it first, its data would be lost")
        if f"package:{RA}" not in pkgs or not sh(f"ls '{CFG}' 2>/dev/null"):
            raise Refused("RetroArch is not installed, or was never opened")
        if sh(f"ls -d '{KEEP}' 2>/dev/null"):
            raise Refused("an earlier run did not finish on this device: run it with --restore first")
        if sh(f"ls -d '{ROOT}' 2>/dev/null"):
            raise Refused(f"{ROOT} already exists and is not this run's: move it away first")
        # Its process alone can be only its file provider; an activity can hold a game.
        if sh(f"dumpsys activity activities | grep 'Hist .*{RA}/'"):
            raise Refused("RetroArch is open, maybe with a game: close it first (importing closes it, unsaved progress would be lost)")

    def back_up(self):
        self.cfg = cat(CFG)
        self.save_dirs = d.ra_dirs(self.cfg)[1]
        self.before = d.snapshot([SHARED["presets"]])
        self.saves = md5s(*self.save_dirs)
        print(f"  (the owner's {len(self.saves)} save and state files will be compared by md5)" if self.save_dirs else
              "  (RetroArch keeps saves beside the games: this run writes none there, they are not compared)")
        save_settings()
        # Kept on the device, readable only by the shell: a run cut short can still be put back.
        sh(f"mkdir -m 700 '{KEEP}' && mkdir '{KEEP}/ra' && cd '{RA_DIR}' && for f in retroarch*.cfg*; do cat \"$f\" > '{KEEP}/ra/'\"$f\"; done")
        same = sh(f"cd '{RA_DIR}' && md5sum retroarch*.cfg*") == sh(f"cd '{KEEP}/ra' && md5sum retroarch*.cfg*")
        if not same or cat(f"{KEEP}/ra/retroarch.cfg") != self.cfg:
            sh(f"rm -rf '{KEEP}'")
            raise Refused("retroarch.cfg could not be backed up")
        for name, folder in SHARED.items():
            if not sh(f"[ -d '{folder}' ] && echo y"):
                continue
            sh(f"cp -r '{folder}' '{KEEP}/{name}'")
            here, there = ({p[len(o):]: m for p, m in md5s(o).items()} for o in (folder, f"{KEEP}/{name}"))
            if here != there:
                sh(f"rm -rf '{KEEP}'")
                raise Refused(f"{folder} could not be backed up")
            sh(f"touch '{KEEP}/{name}.ok'")

    def owners_saves(self):
        """Stops the run at the first change in the owner's saves."""
        if not self.save_dirs:
            return
        now = md5s(*self.save_dirs)
        if now != self.saves:
            changed = [p for p in {*now, *self.saves} if now.get(p) != self.saves.get(p)]
            raise Refused(f"the owner's saves changed during the run, stopped: {len(changed)} file(s), first {sorted(changed)[0]}")

    def point(self, sub):
        """RetroArch's folders on the run's own ones, under [sub]; the rest of retroarch.cfg as the owner has it."""
        values = {k: f"{ROOT}{sub}/{v}" for k, v in FOLDER_KEYS.items()}
        values |= {"rgui_config_directory": f"{ROOT}/config", "input_remapping_directory": f"{ROOT}/config/remaps"}
        data = cfg_set(self.cfg, values)
        write(CFG, data)
        return data

    # --- areas --------------------------------------------------------------------------------------------------------
    def first_controls(self):
        """The control each page opens on, and whether a stray A on it stays inside this run's own files."""
        t = self.app.tr
        return {
            "nav_setup": [t["systems_title"]],
            "nav_emulators": None,  # a system's name: A only moves focus into its card
            "step_controls": [t["controls_start"], t["controls_map_again"]],
            "nav_filters": [t[k] for k in ("style_best", "style_light", "style_custom", "style_off")],
            "step_looks": [t[k] for k in ("aspect_fit", "aspect_sharp", "aspect_stretched")],
            "step_folders": [t["folders_apply"]],
            "step_bios": [t["bios_copy_in"], t["look_again"]],
            "nav_achievements": [t["ach_user"]],
            "nav_backup": [t["backup_settings_only"], t["backup_save_file"]],
            "nav_about": [],  # Report on GitHub: a stray A would open a browser with a report
        }

    def sections(self):
        app, safe = self.app, self.first_controls()
        for s in SECTIONS:
            title = app.tr[s]
            cfg = self.point("/Other")

            def arrive():
                app.open()
                if s == "nav_setup":
                    key("BUTTON_R1", wait=2)  # the app opens on Setup: come to it from another page
                app.to_rail(s)

            def body():
                arrive()
                key("BUTTON_A", wait=0)
                nodes, plain = app.settled()
                got = names(nodes)
                f = focus(nodes)
                on_page = bool(f and got and f.box[0] >= 60)
                check(on_page, f"{title}: A in the rail opens it, focus on its first control", got[:1] or "nothing focused")
                if not on_page:
                    return
                allowed = safe[s]
                if allowed is not None and not any(g in allowed for g in got):
                    raise NotRun(f"{title}: second A (the first control is '{got[0]}', a stray A there would leave this run's files)")

                def again(low, high, sleeps, what):
                    for z in sleeps:
                        arrive()
                        gap = app.two(low, high, z)
                        if gap is not None:
                            return gap, app.settled()[1]
                    raise NotRun(f"{title}: {what} (the two presses never landed {low} to {high} ms apart)")

                gap, now = again(60, 200, (0.1, 0.12, 0.08, 0.1, 0.12), "quick second A")
                # Judged by effect: a page can still move its arrival focus by itself (Emulators puts it on the system
                # in use once its list is read), which is no press.
                clean = self.effect(now) == self.effect(plain) and cat(CFG) == cfg
                check(clean, f"{title}: a second A {gap} ms later does nothing", self.what(plain, now, cfg))
                write(CFG, cfg)
                gap, now = again(700, 1500, (0.9, 0.8, 1.0), "single later A")
                if now != plain:
                    line("PASS", f"{title}: a single A {gap} ms later acts")
                elif s in ("nav_setup", "nav_emulators", "step_controls", "step_folders", "nav_achievements"):
                    check(False, f"{title}: a single A {gap} ms later acts", "nothing changed on the page")
                else:
                    line("NOT RUN", f"{title}: a later A changes nothing visible on '{got[0]}', so a quick one could not be seen either")

            with step(title):
                self.one(title, body)
            crash = app.crashed()
            check(not crash, f"{title}: no crash", crash)

    @staticmethod
    def effect(sig):
        """What a press can change, without where the focus is: the app on top, the keyboard, the texts on screen and the
        state of each choice."""
        top, ime, nodes = sig
        return top, ime, frozenset(t for t, *_ in nodes if t), frozenset((t, st) for t, _, _, st in nodes if t)

    @staticmethod
    def what(plain, now, cfg):
        seen = {t for t, *_ in now[2]} - {t for t, *_ in plain[2]}
        return ("retroarch.cfg changed; " if cat(CFG) != cfg else "") + (
            f"{now[0]} on top" if now[0] != plain[0] else "the keyboard opened" if now[1] != plain[1] else
            "now also: " + " | ".join(sorted(seen))[:160] if seen else "focus or a choice moved")

    def folders(self):
        app, t = self.app, self.app.tr
        cfg = self.point("/Other")
        app.open()
        app.to_rail("step_folders")
        key("BUTTON_A", wait=2.5)
        if not app.goto(t["folders_apply"]):
            raise NotRun("Folders: Create folders could not be reached: does the test build have system access?")
        listing = sh(f"find '{ROOT}' | sort")
        key("BUTTON_A", wait=0)
        nodes, _ = app.settled()
        # The question's text changed between versions: either one counts.
        ask = next((t[k] for k in ("folders_keep_ask", "folders_replace_ask") if k in t and find(nodes, t[k]) is not None), None)
        asked = check(ask is not None, "Folders: asks before replacing folders chosen in RetroArch", "no question")
        if asked:
            # The choice that changes nothing has the focus: Cancel in older versions, Keep these since then.
            safe = [t[k] for k in ("folders_keep", "cancel") if k in t]
            check(any(x in names(nodes) for x in safe), "Folders: the choice that changes nothing has the focus", names(nodes))
            key("BACK", wait=0)
            nodes, _ = app.settled(1)
            check(find(nodes, ask) is None and t["folders_apply"] in names(nodes), "Folders: B closes the question, focus back on its button", names(nodes))
        check(hashlib.md5(cat(CFG)).digest() == hashlib.md5(cfg).digest(), "Folders: retroarch.cfg is the same (md5)")
        check(sh(f"find '{ROOT}' | sort") == listing, "Folders: no folder was made")
        crash = app.crashed()
        check(not crash, "Folders: no crash", crash)

    TEST = {"Saves/qa-regression.srm": "save", "States/qa-regression.state": "state", "config/Gambatte/Gambatte.opt": "option"}

    def put(self, mark):
        """The three test files, as if played or changed on: newer bytes named after [mark]."""
        for path, what in self.TEST.items():
            write(f"{ROOT}/{path}", self.body(what, mark))

    @staticmethod
    def body(what, mark):
        return f'# regression {what} {mark}\nqa_{what} = "{mark}"\n'.encode()

    def kept(self, *marks):
        """The test files of [marks] that are found nowhere in the run's folder, under any name."""
        have = set(md5s(ROOT).values())
        return [f"{what} {m}" for m in marks for what in self.TEST.values() if hashlib.md5(self.body(what, m)).hexdigest() not in have]

    def now(self, mark):
        return [what for path, what in self.TEST.items() if cat(f"{ROOT}/{path}") != self.body(what, mark)]

    def pick(self, name):
        """In the system's file picker, by keys (some screens miss taps): the file [name], or its Save button when None."""
        app = self.app
        for _ in range(14):
            nodes = app.ui()
            if any("documentsui" in (n.pkg or "") for n in nodes):
                target = next((n for n in nodes if (n.text.lower() in ("save", "salvar", "guardar") and "Button" in n.cls) if name is None), None) if name is None else find(nodes, name)
                if target and (app.goto(target.text, tries=8) or self.tab_to(target.text)):
                    key("ENTER", wait=2.5)
                    if not any("documentsui" in (n.pkg or "") for n in app.ui()):
                        return
                if target is None and name is not None:
                    sh("input swipe 480 500 480 200 300")  # the file can be below the list's visible end
                    time.sleep(1)
                    continue
                if target:
                    # Some pickers report no D-pad focus on their rows and buttons (MICRO 2): a tap on the control
                    # itself, inside the system's picker only, never on the app's own page.
                    sh("input tap %d %d" % target.centre())
                    time.sleep(2.5)
                    if not any("documentsui" in (n.pkg or "") for n in app.ui()):
                        return
            time.sleep(1)
        raise NotRun("Backup: the system's file picker did not take the " + ("save" if name is None else "file"))

    def tab_to(self, label):
        """Tab through the picker's controls until [label] has focus (Tab moves focus there where the D-pad does not)."""
        for _ in range(12):
            nodes = self.app.ui()
            f = focus(nodes)
            if f and label in names(nodes, f):
                return True
            key("TAB")
        return False

    def backup(self):
        app, t = self.app, self.app.tr
        cfg = self.point("")
        self.put("A")
        app.open()
        app.to_rail("nav_backup")
        key("BUTTON_A", wait=2.5)
        if not app.press(t["backup_full"]):
            raise NotRun("Backup: Full backup could not be reached")
        before = set(sh(f"ls '{DOWNLOAD}'").splitlines())
        name = None
        if check(app.goto(t["backup_save_file"]), "Backup: Save is there and reached with Full backup chosen", "not on the page or not reachable"):
            key("BUTTON_A", wait=2)
            self.pick(None)
            app.settled()
            new = [f for f in sh(f"ls '{DOWNLOAD}'").splitlines() if f not in before]
            self.zips += new
            held = zipfile.ZipFile(io.BytesIO(cat(f"{DOWNLOAD}/{new[0]}"))) if len(new) == 1 else None
            want = {p.replace("Saves/", "saves/").replace("States/", "states/"): self.body(w, "A") for p, w in self.TEST.items()}
            good = held is not None and all(p in held.namelist() and held.read(p) == b for p, b in want.items())
            check(good, "Backup: the saved file holds the save, the state and the core options", new or "no new file in Download")
            name = new[0] if good else None
        if not name:
            # So the import is still checked: the same file, made here.
            name = "BoltsRegression-backup.zip"
            z = io.BytesIO()
            with zipfile.ZipFile(z, "w") as f:
                f.writestr("manifest.json", '{"format":1,"app":"regression","device":"regression","created":"2026-01-01T00:00:00"}')
                for p, w in self.TEST.items():
                    f.writestr(p.replace("Saves/", "saves/").replace("States/", "states/"), self.body(w, "A"))
            self.zips.append(name)
            write(f"{DOWNLOAD}/{name}", z.getvalue())
            sh(f"content call --uri content://media --method scan_file --arg '{DOWNLOAD}/{name}'")
            print("  (the import goes on with a file made by this run)")

        with zipfile.ZipFile(io.BytesIO(cat(f"{DOWNLOAD}/{name}"))) as f:
            parts = self.parts(f)

        def load():
            if not app.press(t["backup_load_file"]):
                raise NotRun("Backup: Load could not be reached")
            self.pick(name)
            app.settled()
            self.leave_out(parts)
            foreign = self.foreign(cat(CFG))
            if foreign:
                raise Refused(f"RetroArch's folders are not the test ones any more ({', '.join(foreign)}): nothing was imported")
            if not app.press(t["backup_import"]):
                raise NotRun("Backup: Import could not be reached")
            app.settled()
            app.goto(t["backup_load_file"])  # its card holds the result line
            return any(n.text.startswith(t["backup_imported"][:9]) for n in app.ui())

        self.put("B")
        ok = load()
        check(ok and not self.now("A"), "Backup: loading it back brings the saved files", self.now("A") or "no 'Imported' line")
        check(not self.kept("B"), "Backup: the files it replaced are kept as copies", "LOST: " + ", ".join(self.kept("B")))
        self.put("C")
        ok = load()
        check(ok and not self.now("A"), "Backup: loading it a second time brings them again", self.now("A") or "no 'Imported' line")
        check(not self.kept("B", "C"), "Backup: after the second load every newer file is still there as a copy", "LOST: " + ", ".join(self.kept("B", "C")))
        self.put("D")
        lost = self.kept("B", "C")
        if not (app.press(t["backup_undo"]) and app.press(t["confirm_undo"])):
            raise NotRun("Backup: Undo could not be reached")
        nodes, _ = app.settled()
        gone = [k for k in self.kept("B", "C", "D") if k not in lost]
        check(not gone, "Backup: undo keeps what changed since the import as a copy", "LOST: " + ", ".join(gone))
        want = self.now("C")
        check(not want, "Backup: undo puts back the files from before the import", "not back: " + ", ".join(want))
        check(cat(CFG) == cfg, "Backup: retroarch.cfg is the same (md5) after the undo")
        left = sh(f"find '{ROOT}' -name '*.pocketbolts-tmp'")
        check(not left, "Backup: no half-written file left", left)
        crash = app.crashed()
        check(not crash, "Backup: no crash", crash)

    TESTED = ["section_files", "section_saves"]
    OTHERS = ["section_settings", "section_controls", "step_folders", "section_sign_ins"]

    @staticmethod
    def parts(f):
        """The parts the page will offer for the settings file [f]. One too many here only stops the check."""
        cfg = f.read("retroarch.cfg").decode("utf8", "replace") if "retroarch.cfg" in f.namelist() else ""
        held = {
            "section_settings": re.search(r"^(video_|menu_|savestate_auto|run_ahead|rewind|aspect_|audio_)\w*\s*=", cfg, re.M),
            "section_controls": any(n.startswith("autoconfig/") for n in f.namelist()) or re.search(r"^(joypad_autoconfig_dir|input_\w+)\s*=", cfg, re.M),
            "step_folders": re.search(r"^(%s)\s*=" % "|".join(FOLDER_KEYS), cfg, re.M),
            "section_sign_ins": re.search(r"^(cheevos_(username|password|token)|netplay_\w+|webdav_\w+)\s*=", cfg, re.M),
            "section_files": any(n.startswith("config/") for n in f.namelist()),
            "section_saves": any(n.startswith(("saves/", "states/")) for n in f.namelist()),
        }
        return [s for s, there in held.items() if there]

    @staticmethod
    def foreign(cfg):
        """The folders in retroarch.cfg an import could write to that are not this run's."""
        keys = [*FOLDER_KEYS, "rgui_config_directory", "input_remapping_directory"]
        return [k for k in keys if not (cfg_get(cfg, k) or "").startswith(ROOT + "/")]

    def leave_out(self, parts):
        """Walks the whole list of parts and unticks every one not under test; stops unless each was seen as it must be."""
        app, t = self.app, self.app.tr
        labels, seen = {t[s]: s for s in self.TESTED + self.OTHERS}, {}
        for way in ("DPAD_UP", "DPAD_DOWN"):
            last = None
            for _ in range(24):
                nodes = app.ui()
                f = focus(nodes)
                got = names(nodes, f)
                part = next((labels[g] for g in got if g in labels), None) if f and f.box[0] >= 60 else None
                if part:
                    seen[part] = app.ticked(nodes)
                    if seen[part] != (part in self.TESTED):
                        key("BUTTON_A", wait=1)
                        nodes = app.ui()
                        seen[part] = app.ticked(nodes) if t[part] in names(nodes) else None
                here = (f.box, got) if f else None
                if (here and here == last) or (way == "DPAD_DOWN" and t["backup_import"] in got):
                    break
                last = here
                key(way)
        wrong = [t[s] for s in {*parts, *seen} if seen.get(s) is not (s in self.TESTED)]
        if wrong:
            raise NotRun("Backup: could not be set for the import: " + ", ".join(sorted(wrong)))

    HAND = [("retroarch.cfg", "savestate_auto_save"), ("SwanStation/SwanStation.opt", "swanstation_GPU_PGXPEnable"), ("mGBA/mGBA.opt", "mgba_skip_bios")]

    def update(self):
        old, new = Path(self.args.update_from), Path(self.args.update_to or self.apk)
        pkg = package_of(old)
        if package_of(new) != pkg:
            raise NotRun("Update: the two APKs are not the same app (debug and signed builds don't update each other)")
        app = App(pkg, self.app.tr)
        debug = pkg.endswith(".debug")
        if not debug and f"package:{pkg}" in sh("pm list packages").split():
            raise NotRun("Update: the signed app is installed here and is its owner's; use a device without it")
        if debug:
            sh(f"pm uninstall {pkg}")
        app.install(old)
        self.installed_release = not debug
        app.ready()
        self.point("")
        sh(f"mkdir -p '{ROOT}/config/SwanStation' '{ROOT}/config/mGBA'")
        write(f"{ROOT}/config/SwanStation/SwanStation.opt", b'swanstation_GPU_PGXPEnable = "true"\nswanstation_GPU_ResolutionScale = "2"\n')
        write(f"{ROOT}/config/mGBA/mGBA.opt", b'mgba_skip_bios = "OFF"\n')
        if debug:
            app.seed()
        version = sh(f"dumpsys package {pkg} | grep -m1 versionName")
        app.open()
        nodes, _ = app.settled()
        steps = [n.text for n in nodes if re.fullmatch(r"\d+/\d+", n.text)]
        # By hand in RetroArch: one setting Bolts writes too, one core option it writes, one it never touches.
        cfg = cat(CFG)
        flip = {"true": "false", "false": "true"}.get(cfg_get(cfg, self.HAND[0][1]) or "", "false")
        write(CFG, cfg_set(cfg, {self.HAND[0][1]: flip}))
        write(f"{ROOT}/config/{self.HAND[1][0]}", cfg_set(cat(f"{ROOT}/config/{self.HAND[1][0]}"), {self.HAND[1][1]: "false"}))
        write(f"{ROOT}/config/{self.HAND[2][0]}", cfg_set(cat(f"{ROOT}/config/{self.HAND[2][0]}"), {self.HAND[2][1]: "ON"}))
        want = md5s(f"{ROOT}/config") | {CFG: hashlib.md5(cat(CFG)).hexdigest()}

        def same(when):
            now = md5s(f"{ROOT}/config") | {CFG: hashlib.md5(cat(CFG)).hexdigest()}
            check(now == want, f"Update: the three changes and every RetroArch file are the same (md5) {when}", ", ".join(p.rsplit("/", 1)[-1] for p in {*now, *want} if now.get(p) != want.get(p)))

        # A test build can keep the published version's name, so the install is told by its update time.
        stamp = lambda: sh(f"dumpsys package {pkg} | grep -m1 lastUpdateTime").strip()
        before = stamp()
        r = adb("install", "-r", str(new), timeout=300)
        now = sh(f"dumpsys package {pkg} | grep -m1 versionName")
        check(b"Success" in r.stdout and stamp() != before, f"Update: installs over the published version ({version.split('=')[-1]} to {now.split('=')[-1]})", (r.stdout + r.stderr).decode("utf8", "replace")[-160:])
        same("after the install")
        app.open()
        nodes, _ = app.settled()
        again = [n.text for n in nodes if re.fullmatch(r"\d+/\d+", n.text)]
        check(steps == again, "Update: Setup shows the same steps done", f"{steps} then {again}")
        for s in ("step_folders", "nav_filters", "step_looks", "nav_emulators", "nav_backup") if debug else ():
            app.open()
            app.to_rail(s)
            key("BUTTON_A", wait=4)
        if debug:
            same("after opening its pages")
        crash = app.crashed()
        check(not crash, "Update: no crash", crash)

    # --- the run ------------------------------------------------------------------------------------------------------
    def one(self, what, body):
        try:
            body()
        except NotRun as e:
            line("NOT RUN", str(e) or what)
        except NeverStill as e:
            check(False, f"{what}: {e}")

    def go(self):
        global since
        self.refuse()
        OUT.mkdir(parents=True, exist_ok=True)
        since = sh("date '+%m-%d %H:%M:%S.000'")
        with step("backup of the device"):
            self.back_up()
        lang = "en" if int(sh("getprop ro.build.version.sdk")) >= 33 else (sh("getprop persist.sys.locale") or "en")[:2]
        self.app = App(self.pkg, strings(lang))
        areas = [a for a in ("sections", "folders", "backup", "update") if a in self.args.only]
        done = []
        try:
            sh("mkdir -p " + " ".join(f"'{ROOT}/{d}'" for d in ("Saves", "States", "BIOS", "ROMs", "config/Gambatte", "Other/Saves", "Other/States", "Other/BIOS", "Other/ROMs")))
            self.app.install(self.apk)
            self.app.ready()
            self.app.seed()
            for a in areas:
                with step(a):
                    if a == "update" and not self.args.update_from:
                        line("NOT RUN", "Update: no published version given (--update-from)")
                    else:
                        self.one(a, getattr(self, a))
                    done.append(a)
                    self.owners_saves()
        except LinkLost as e:
            line("NOT RUN", f"adb link lost ({e}); not checked: " + ", ".join(a for a in areas if a not in done))
        except Refused as e:
            print(f"  STOPPED: {e}")
            failures.append(str(e))
            results["FAIL"] += 1
        finally:
            with step("put back and compare"):
                self.end()

    def end(self):
        for _ in range(40):
            if linked():
                break
            time.sleep(3)
        else:
            line("NOT RUN", "the device is not back: the owner's retroarch.cfg is still the run's one. Reconnect it, then run with --restore")
            return
        try:
            put_back([self.pkg] + (["com.brumeh.pocketbolts"] if self.installed_release else []), self.zips)
            diff = d.differences(self.before, d.snapshot([SHARED["presets"]]))
            check(not diff, "the device is the same as before", "; ".join(diff[:8]))
        except LinkLost as e:
            line("NOT RUN", f"adb link lost while putting the device back ({e}): run with --restore")


def setting(ns, k):
    return sh(f"settings get {ns} {k}").strip()


def save_settings():
    """The settings in SETTINGS, whole, into $OUT on the PC before anything changes; the run stops if that fails."""
    import json
    state = {f"{ns} {k}": setting(ns, k) for ns, k in SETTINGS}
    f = OUT / STATE
    try:
        OUT.mkdir(parents=True, exist_ok=True)
        f.write_text(json.dumps(state, indent=1), encoding="utf8")
        ok = json.loads(f.read_text(encoding="utf8")) == state
    except OSError:
        ok = False
    if not ok:
        raise Refused(f"the settings could not be saved to {f}")


def restore_settings():
    """Each saved setting that differs now is written back and read again; one line per setting put back. Then
    whether the accessibility services in the list are bound (reading the screen can unbind one)."""
    import json
    f = OUT / STATE
    if not f.is_file():
        line("NOT RUN", f"settings not put back: no {f}")
        return
    for key, was in json.loads(f.read_text(encoding="utf8")).items():
        ns, k = key.split(" ", 1)
        if setting(ns, k) == was:
            continue
        sh(f"settings delete {ns} {k}" if was == "null" else f"settings put {ns} {k} '{was}'")
        check(setting(ns, k) == was, f"setting {k} put back", setting(ns, k))
    listed = setting("secure", "enabled_accessibility_services")
    bound = sh("dumpsys accessibility | grep -m1 'Bound services'").strip()
    check(listed in ("", "null") or "label=" in bound, f"accessibility: {listed} listed and a service bound", bound[:120])


def put_back(pkgs, zips=()):
    """The device as it was: only this run's own files are deleted, and the backup goes last, once it is back."""
    if not (OUT / STATE).is_file():
        # Without the settings saved at the start nothing can be checked as put back: the device's copy stays for a
        # --restore with the run's own $OUT.
        raise Refused(f"no {OUT / STATE}: nothing put back, the backup on the device ({KEEP}) is kept; run --restore with the run's own OUT")
    for p in pkgs:
        sh(f"am force-stop {p}; pm uninstall {p}")
    was = sh(f"ls -A '{KEEP}/ra'").splitlines()
    if "retroarch.cfg" not in was:
        raise Refused("the backup of retroarch.cfg is not on the device")
    for f in was:
        if cat(f"{KEEP}/ra/{f}") != cat(f"{RA_DIR}/{f}"):
            write(f"{RA_DIR}/{f}", cat(f"{KEEP}/ra/{f}"))
    for f in sh(f"cd '{RA_DIR}' && ls -A | grep '^retroarch.*[.]cfg'").splitlines():
        if f not in was and re.fullmatch(r"retroarch\.cfg\.before-(import|pocketbolts)", f):
            sh(f"rm '{RA_DIR}/{f}'")
    # Only from a copy that was checked whole at the start (.ok): with a partial one, the owner's own files would look
    # like the run's and be deleted.
    for name, folder in SHARED.items():
        if sh(f"ls '{KEEP}/{name}.ok' 2>/dev/null"):
            sh(f"cd '{KEEP}/{name}' && find . -type f | while read -r f; do cmp -s \"$f\" '{folder}/'\"$f\" || cat \"$f\" > '{folder}/'\"$f\"; done && "
               f"cd '{folder}' && find . -type f | while read -r f; do [ -f '{KEEP}/{name}/'\"$f\" ] || rm \"$f\"; done", timeout=120)
    for z in zips:
        sh(f"rm -f '{DOWNLOAD}/{z}'; content delete --uri content://media/external/file --where \"_data='{DOWNLOAD}/{z}'\"")
    restore_settings()
    sh(f"rm -rf '{ROOT}'; input keyevent HOME")
    sh(f"rm -rf '{KEEP}'")
    time.sleep(3)


def self_test():
    global OUT
    import tempfile
    was, OUT = OUT, Path(tempfile.mkdtemp())
    try:
        put_back([])
        raise AssertionError("put_back must refuse without the saved settings")
    except Refused:
        pass
    finally:
        OUT = was
    # A focus move alone is no effect; a new text or a changed choice is.
    on = ("pkg", False, (("Systems", (0, 0, 1, 1), True, ("true", None, None)), ("PlayStation", (0, 2, 1, 3), False, ("true", None, "false"))))
    moved = ("pkg", False, (("Systems", (0, 0, 1, 1), False, ("true", None, None)), ("PlayStation", (0, 2, 1, 3), True, ("true", None, "false"))))
    pressed = ("pkg", False, on[2] + (("Set it up for me", (0, 4, 1, 5), True, ("true", None, None)),))
    picked = ("pkg", False, (on[2][0], ("PlayStation", (0, 2, 1, 3), False, ("true", None, "true"))))
    assert Run.effect(on) == Run.effect(moved)
    assert Run.effect(on) != Run.effect(pressed) and Run.effect(on) != Run.effect(picked)
    cfg = b'a = "1"\nsavefile_directory = "/x/y"\n'
    new = cfg_set(cfg, {"savefile_directory": "/z\\1", "b": "2"})
    assert cfg_get(new, "savefile_directory") == "/z\\1" and cfg_get(new, "b") == "2" and cfg_get(new, "a") == "1"
    assert cfg_get(cfg, "file_directory") is None
    q = "RecentQueue: length=5\n FocusEvent(hasFocus=true), age=9ms\n KeyEvent, age=950ms\n KeyEvent, age=948ms\n KeyEvent, age=845ms\n KeyEvent, age=843ms\n PendingEvent: <none>"
    assert key_gap(q) == 105 and key_gap("RecentQueue: length=0") is None
    xml = ('<?xml version="1.0"?><hierarchy><node text="" bounds="[0,0][90,90]" focused="true"/><node text="" bounds="[0,0][10,10]" focused="true"><node text="Save" bounds="[1,1][9,9]"/></node>'
           '<node text="Load" bounds="[20,0][30,10]"/></hierarchy>UI hierchary dumped to: /dev/tty')
    n = parse(xml)
    assert names(n) == ["Save"] and find(n, "Load").centre() == (25, 5) and not focus([]) and not focus(n[:1])
    for lang in ("en", "pt", "es"):
        assert all(strings(lang).get(s) for s in SECTIONS)
    own = cfg_set(b"", {k: f"{ROOT}/{v}" for k, v in FOLDER_KEYS.items()} | {"rgui_config_directory": f"{ROOT}/config", "input_remapping_directory": f"{ROOT}/config/remaps"})
    assert Run.foreign(own) == [] and Run.foreign(cfg_set(own, {"savefile_directory": "/storage/emulated/0/Saves"})) == ["savefile_directory"]
    assert len(Run.foreign(b"")) == 6
    z = zipfile.ZipFile(io.BytesIO(), "w")
    for n, b in {"retroarch.cfg": 'input_x = "1"\ncheevos_token = "x"\n', "saves/a": "", "config/b": ""}.items():
        z.writestr(n, b)
    assert Run.parts(z) == ["section_controls", "section_sign_ins", "section_files", "section_saves"]
    print("self-test ok")


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("serial", nargs="?")
    p.add_argument("apk", nargs="?")
    d.hold_args(p)
    p.add_argument("--update-from")
    p.add_argument("--update-to")
    p.add_argument("--only", default="sections,folders,backup,update", type=lambda s: s.split(","))
    p.add_argument("--restore", action="store_true")
    p.add_argument("--self-test", action="store_true")
    a = p.parse_args()
    if a.self_test:
        return self_test()
    if not a.serial:
        p.error("the device's adb serial is needed")
    d.SERIAL = a.serial
    try:
        d.check_hold(a)
        if a.restore:
            if not sh(f"ls -d '{KEEP}' 2>/dev/null"):
                raise Refused("no unfinished run on this device")
            put_back(["com.brumeh.pocketbolts.debug"])
            print("Put back.")
            return
        if not a.apk:
            apks = sorted((REPO / "app/build/outputs/apk/debug").glob("*.apk"), key=lambda f: f.stat().st_mtime)
            if not apks:
                raise Refused("no APK. Build one with ./gradlew assembleDebug")
            a.apk = apks[-1]
        print(f"== Pocket Bolts regression: {Path(a.apk).name} on {sh('getprop ro.product.model')}")
        Run(a).go()
    except (Refused, LinkLost) as e:
        print(f"NOT RUN: {e}")
        sys.exit(2)
    print("== {PASS} passed, {FAIL} failed, {NOT RUN} not run".format(**results) + f", {int(time.time() - started) // 60} min {int(time.time() - started) % 60} s")
    for f in failures:
        print(f"  FAILED: {f}")
    sys.exit(1 if results["FAIL"] else 2 if results["NOT RUN"] else 0)


if __name__ == "__main__":
    main()
