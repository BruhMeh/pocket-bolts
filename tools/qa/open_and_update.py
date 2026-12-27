#!/usr/bin/env python3
"""Install an Android app, open it three times, and update it over the published version. Short result.

Usage:
  open_and_update.py <adb-serial> <package> <new.apk> [--published OLD.apk] (--holds LIST --as NAME | --no-holds)
                     [--wait SECONDS] [--over-installed]
  open_and_update.py --self-test

  <package>        the package the APKs install (a debug build has its own package, beside the release)
  --published      the version people have now: installed first and opened once, then <new.apk> goes over it
                   (an update keeps the app's data). Both APKs must be signed with the same key.
  --holds, --as    a shared markdown list of who holds each device: the run starts only when NAME holds this one
  --over-installed the package is already on the device and stays (an app the owner keeps): the run updates it in
                   place and leaves the new version there. Without it, a package already installed stops the run.
  --wait           seconds an open must last with the app alive (default 8)

An open passes when the launch succeeds, the app is still running after --wait seconds and the crash log names no
crash or ANR of the package. A failed check runs once more: a second result that differs is UNSTABLE.
At the end the device is as before: what the run installed is uninstalled (not with --over-installed).
Exit code: 0 all passed, 1 a failure, 2 something did not run or the run refused to start.
Full logcat of each failure goes to $OUT (default ./qa-out); it can name games or accounts: keep it private.
"""
import argparse
import os
import re
import subprocess
import sys
import time
from pathlib import Path

SERIAL = ""
OUT = Path(os.environ.get("OUT", "qa-out"))
LINES = []


class Refused(Exception):
    pass


def adb(*args, timeout=120):
    r = subprocess.run(["adb", "-s", SERIAL, *args], capture_output=True, timeout=timeout, stdin=subprocess.DEVNULL)
    return r.returncode, r.stdout.decode("utf8", "replace"), r.stderr.decode("utf8", "replace")


def sh(cmd, timeout=60):
    return adb("shell", cmd, timeout=timeout)[1]


def say(kind, text):
    LINES.append(f"{kind:8} {text}")
    print(f"{kind:8} {text}", flush=True)


# --- parsers (self-tested) --------------------------------------------------------------------------------------------
def version(dumpsys):
    """versionName and versionCode from `dumpsys package <pkg>`, None when it is not installed."""
    name = re.search(r"versionName=(\S+)", dumpsys)
    code = re.search(r"versionCode=(\d+)", dumpsys)
    return f"{name.group(1)} ({code.group(1)})" if name and code else None


def crashes(log, pkg):
    """Crash and ANR lines of [pkg] in a logcat dump."""
    out = []
    lines = log.splitlines()
    for i, l in enumerate(lines):
        if "FATAL EXCEPTION" in l and any(f"Process: {pkg}," in n for n in lines[i + 1:i + 3]):
            out.append("crash")
        elif re.search(r"ANR in " + re.escape(pkg) + r"(\s|$)", l):
            out.append("ANR")
        elif re.search(r"Fatal signal \d+ .*\(" + re.escape(pkg[-15:]), l):
            out.append("native crash")
    return out


def held(table, who, serial):
    """Refuses unless this device's row in [table] is held by [who] alone (a hold: **NAME since YYYY-MM-DD ...**)."""
    rows = [l for l in Path(table).read_text(encoding="utf8").splitlines() if l.startswith("|") and serial in l]
    if len(rows) != 1:
        raise Refused(f"this serial is in {len(rows)} rows of the device list")
    holders = re.findall(r"\*\*(?:HELD: )?([^*|]*?) since \d{4}-[^*|]*\*\*", rows[0])
    if not holders or any(not re.match(re.escape(who) + r"(?![\w/-])", h) for h in holders):
        raise Refused(f"the device list does not show this device held by {who} alone")


# --- device -----------------------------------------------------------------------------------------------------------
def installed(pkg):
    return version(sh(f"dumpsys package {pkg}"))


def launcher(pkg):
    out = sh(f"cmd package resolve-activity --brief -c android.intent.category.LAUNCHER {pkg}").strip().splitlines()
    return out[-1].strip() if out and "/" in out[-1] else None


def install(apk, update):
    code, out, err = adb("install", *(["-r"] if update else []), str(apk), timeout=300)
    return "Success" in out, (out + err).strip().splitlines()[-1:] or ["no answer"]


def open_once(pkg, activity, wait):
    """None when the open passed, else what went wrong."""
    adb("logcat", "-c")
    sh(f"am force-stop {pkg}")
    start = sh(f"am start -W -n {activity}", timeout=60)
    if "Error" in start or "Status: ok" not in start:
        return "did not start: " + (re.search(r"Error.*", start) or re.search(r".*", start)).group(0)[:80]
    time.sleep(wait)
    alive = sh(f"pidof {pkg}").strip()
    log = adb("logcat", "-d", "-b", "main,system,crash")[1]
    bad = crashes(log, pkg)
    sh(f"am force-stop {pkg}")
    if bad or not alive:
        OUT.mkdir(parents=True, exist_ok=True)
        f = OUT / f"{pkg}-{time.strftime('%H%M%S')}.log"
        f.write_text(log, encoding="utf8")
        return (", ".join(sorted(set(bad))) or "closed by itself") + f" (log {f.name})"
    return None


def check(what, run):
    """One check; a failure runs once more, and a different second result is UNSTABLE."""
    first = run()
    if first is None:
        say("PASS", what)
        return True
    second = run()
    if second is None:
        say("UNSTABLE", f"{what}: failed once ({first}), passed the second time")
        return False
    say("FAIL", f"{what}: {first}")
    return False


def main(a):
    global SERIAL
    SERIAL = a.serial
    t0 = time.time()
    if adb("get-state")[1].strip() != "device":
        raise Refused("device not connected")
    if a.holds and a.who:
        held(a.holds, a.who, a.serial)
    elif not a.no_holds:
        raise Refused("give --holds LIST --as NAME, or --no-holds for a device nobody else uses")
    for apk in [a.apk] + ([a.published] if a.published else []):
        if not Path(apk).is_file():
            raise Refused(f"no file {apk}")
    model = sh("getprop ro.product.model").strip()
    android = sh("getprop ro.build.version.release").strip()
    before = installed(a.package)
    if before and not a.over_installed:
        raise Refused(f"{a.package} is already installed ({before}): uninstall it first, or --over-installed to keep it")
    say("DEVICE", f"{model}, Android {android}")
    ok = True
    ours = not before
    try:
        if a.published and not before:
            good, msg = install(a.published, update=False)
            if not good:
                say("NOT RUN", f"install of the published version: {msg[0]}")
                return 2
            say("VERSION", f"published {installed(a.package)}")
            act = launcher(a.package)
            if not act:
                say("NOT RUN", "no launcher activity in the published version")
                return 2
            ok &= check("published version opens", lambda: open_once(a.package, act, a.wait))
        good, msg = install(a.apk, update=bool(a.published or before))
        what = "update over " + ("the published version" if a.published else f"the installed {before}") if (a.published or before) else "install"
        if not good:
            say("FAIL", f"{what}: {msg[0]}")
            return 1
        say("PASS", f"{what}: {installed(a.package)}")
        act = launcher(a.package)
        if not act:
            say("FAIL", "no launcher activity in the new version")
            return 1
        for n in (1, 2, 3):
            ok &= check(f"opens, {n} of 3", lambda: open_once(a.package, act, a.wait))
        return 0 if ok else 1
    finally:
        if ours and installed(a.package):
            adb("uninstall", a.package)
            say("CLEANUP", f"uninstalled {a.package}" + ("" if not installed(a.package) else ": FAILED, still installed"))
        elif before:
            say("CLEANUP", f"{a.package} left at {installed(a.package)} (was {before})")
        say("TIME", f"{time.time() - t0:.0f} s")


def self_test():
    d = "  versionCode=27 minSdk=30 targetSdk=35\n    versionName=0.9.14\n"
    assert version(d) == "0.9.14 (27)", version(d)
    assert version("Unable to find package") is None
    log = ("12-27 17:00:00.000 E AndroidRuntime: FATAL EXCEPTION: main\n"
           "12-27 17:00:00.000 E AndroidRuntime: Process: com.example.app.debug, PID: 123\n"
           "12-27 17:00:01.000 E ActivityManager: ANR in com.example.app.debug (com.example.app.debug/.Main)\n"
           "12-27 17:00:02.000 E AndroidRuntime: FATAL EXCEPTION: main\n"
           "12-27 17:00:02.000 E AndroidRuntime: Process: com.other, PID: 9\n")
    assert crashes(log, "com.example.app.debug") == ["crash", "ANR"], crashes(log, "com.example.app.debug")
    assert crashes(log, "com.example.app") == [], "a longer package name must not count for a shorter one"
    import tempfile
    with tempfile.TemporaryDirectory() as t:
        p = Path(t, "list.md")
        p.write_text("| Dev | X1 | **QA/One since 2026-12-27 10:00: test** |\n| Other | X2 | free |\n", encoding="utf8")
        held(str(p), "QA/One", "X1")
        for who, serial in (("QA/Two", "X1"), ("QA/One", "X2"), ("QA", "X1")):
            try:
                held(str(p), who, serial)
                raise AssertionError(f"{who} on {serial} should be refused")
            except Refused:
                pass
    print("self-test ok")


if __name__ == "__main__":
    if sys.argv[1:] == ["--self-test"]:
        self_test()
        sys.exit(0)
    p = argparse.ArgumentParser(description="Install, open three times, update over the published version.")
    p.add_argument("serial")
    p.add_argument("package")
    p.add_argument("apk")
    p.add_argument("--published")
    p.add_argument("--holds")
    p.add_argument("--as", dest="who")
    p.add_argument("--no-holds", action="store_true")
    p.add_argument("--over-installed", action="store_true")
    p.add_argument("--wait", type=float, default=8)
    args = p.parse_args()
    try:
        sys.exit(main(args))
    except Refused as e:
        say("NOT RUN", f"refused: {e}")
        sys.exit(2)
