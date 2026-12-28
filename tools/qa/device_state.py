#!/usr/bin/env python3
"""Before and after: what a test changed on an Android handheld. Only reads the device.

Usage:
  device_state.py save <adb-serial> <file.json>       before the test
  device_state.py compare <adb-serial> <file.json>    after it: prints only what differs
  device_state.py --self-test

Covers packages (version, enabled), settings (system, secure, global: brightness, volumes, font, languages), the media
volume, accessibility services (in the list, bound, crashed) and, when RetroArch is installed, the md5, owner and mode
of its settings, core options and controller profiles, the md5 of every save and state in its folders, and the size and
date of every other file it has on internal storage.
retroarch.cfg can hold a login, so files are only ever hashed. The json names games and settings: keep it private.

Exit code: 0 the same, 1 something differs, 2 the device or a part of it could not be read (never "the same").
The adb helpers here are shared by the other scripts of this folder.
"""
import json
import re
import subprocess
import sys
import tempfile
import time
from contextlib import contextmanager
from pathlib import Path

RA = "com.retroarch.aarch64"
RA_DIR = f"/storage/emulated/0/Android/data/{RA}/files"
RA_SHARED = "/storage/emulated/0/RetroArch"
SERIAL = ""

# Settings the system moves on its own (counters, clocks, scans): a difference there says nothing about a test.
# fan_state: AYANEO's fan service writes these system settings by itself as the screen and charger change.
NOISE = re.compile(r"(^|_)(time|timestamp|count|last|uptime|millis)(_|$)|_ts$|boot_count|usage|netstats|wifi_scan|next_alarm|heartbeat|fan_state", re.I)
PRIVATE = re.compile(r"token|passw|secret|account|android_id|bluetooth|ssid|address|device_name|user_name|_key$", re.I)


class LinkLost(Exception):
    """adb stopped answering: what was running is not run, never a pass or a failure."""


class Refused(Exception):
    """The run can't start, or must stop, without risk to the owner's files."""


def adb(*args, data=None, timeout=60):
    try:
        r = subprocess.run(["adb", "-s", SERIAL, *args], capture_output=True, timeout=timeout,
                           **({"input": data} if data is not None else {"stdin": subprocess.DEVNULL}))
    except subprocess.TimeoutExpired:
        raise LinkLost(f"no answer in {timeout} s: adb {args[0]}")
    err = r.stderr.decode("utf8", "replace")
    if r.returncode and (re.search(r"^(adb|error): .*(device|closed|connect|protocol)", err, re.M) or not linked()):
        raise LinkLost(err.replace(SERIAL, "<serial>").strip()[:120] or "device gone")
    return r


def linked():
    try:
        r = subprocess.run(["adb", "-s", SERIAL, "get-state"], capture_output=True, timeout=15, stdin=subprocess.DEVNULL)
        return r.stdout.strip() == b"device"
    except subprocess.TimeoutExpired:
        return False


def sh(cmd, data=None, timeout=60):
    return adb("shell", cmd, data=data, timeout=timeout).stdout.decode("utf8", "replace").replace("\r", "").strip()


def cat(path):
    return adb("exec-out", f"cat '{path}'").stdout


@contextmanager
def step(name):
    """Prints when [name] starts and ends."""
    t = time.time()
    print(f"[{time.strftime('%H:%M:%S')}] start {name}", flush=True)
    try:
        yield
    finally:
        print(f"[{time.strftime('%H:%M:%S')}] end   {name} ({time.time() - t:.0f} s)", flush=True)


def held(table, who):
    """Refuses unless the row of this device in [table], a shared markdown list, is held by [who] and nobody else.

    A hold is **NAME since YYYY-MM-DD ...** in the row."""
    rows = [l for l in Path(table).read_text(encoding="utf8").splitlines() if l.startswith("|") and SERIAL in l]
    if len(rows) != 1:
        raise Refused(f"this serial is in {len(rows)} rows of the device list")
    holders = re.findall(r"\*\*(?:HELD: )?([^*|]*?) since \d{4}-[^*|]*\*\*", rows[0])
    if not holders or any(not re.match(re.escape(who) + r"(?![\w/-])", h) for h in holders):
        raise Refused(f"the device list does not show this device held by {who} alone")


def hold_args(p):
    p.add_argument("--holds", help="markdown list of who holds each device; the run stops unless --as holds this one")
    p.add_argument("--as", dest="who", help="the name in that list")
    p.add_argument("--no-holds", action="store_true", help="this device is not shared: skip that check")


def check_hold(a):
    if a.holds and a.who:
        held(a.holds, a.who)
    elif not a.no_holds:
        raise Refused("give --holds LIST --as NAME, or --no-holds for a device nobody else uses")


def usable():
    """Awake and unlocked; waking or unlocking is left to a person (a PIN is theirs to type)."""
    if not linked():
        raise Refused("the device is not connected")
    if "mWakefulness=Awake" not in sh("dumpsys power | grep mWakefulness="):
        raise Refused("the screen is off: wake and unlock the device first")
    if "isKeyguardShowing=true" in sh("dumpsys window | grep isKeyguardShowing") or "deviceLocked=1" in sh("dumpsys trust | grep deviceLocked"):
        raise Refused("the device is locked: unlock it first")


def md5s(*dirs):
    """{path: md5} of every file under [dirs]; refuses a listing that stopped early, which would hide a change."""
    out = {}
    for d in dirs:
        text = sh(f"[ -d '{d}' ] && find '{d}' -type f -print0 | xargs -0 -r md5sum", timeout=300)
        got = {l[34:]: l[:32] for l in text.splitlines() if re.match(r"[0-9a-f]{32}  ", l)}
        n = int(sh(f"find '{d}' -type f 2>/dev/null | wc -l") or 0)
        if n != len(got):
            raise Refused(f"only {len(got)} of {n} files under a folder could be read")
        out.update(got)
    return out


def sizes(*dirs):
    """{path: size and date} of every file under [dirs]: for folders too large to hash. A rewrite shows even at the same size."""
    out = {}
    for d in dirs:
        text = sh(f"[ -d '{d}' ] && find '{d}' -type f -print0 | xargs -0 -r stat -c '%s bytes, %y %n'", timeout=300)
        got = {m[2]: m[1] for m in re.finditer(r"^(\d+ bytes, \S+ [\d:]+)\S* \S+ (/.*)$", text, re.M)}
        n = int(sh(f"find '{d}' -type f 2>/dev/null | wc -l") or 0)
        if n != len(got):
            raise Refused(f"only {len(got)} of {n} files under a folder could be listed")
        out.update(got)
    return out


def cfg_get(cfg, k):
    m = re.search(rb'^%s\s*=\s*"?([^"\r\n]*)"?' % k.encode(), cfg, re.M)
    return m.group(1).decode("utf8", "replace").strip() if m else None


def ra_dirs(cfg):
    """RetroArch's folders in [cfg] that exist: (settings and profiles, saves and states)."""
    def there(paths):
        paths = sorted({p for p in paths if p and p.startswith("/")})
        paths = [p for p in paths if not any(p.startswith(o + "/") for o in paths)]
        return [p for p in paths if sh(f"[ -d '{p}' ] && echo y")]
    return (there([cfg_get(cfg, k) for k in ("rgui_config_directory", "input_remapping_directory", "joypad_autoconfig_dir")] +
                  [f"{RA_SHARED}/config", f"{RA_SHARED}/autoconfig"]),
            there([cfg_get(cfg, "savefile_directory"), cfg_get(cfg, "savestate_directory")]))


def pairs(text, sep="="):
    return dict(l.split(sep, 1) for l in text.splitlines() if sep in l)


def need(what, value):
    if not value:
        raise Refused(f"{what} could not be read")
    return value


def accessibility(dump):
    """{state: services}: a service can stay in the list and still not be bound."""
    out = {}
    for state in ("Bound", "Crashed", "Enabled"):
        m = re.search(state + r" services:\s*\{(.*)\}", dump)
        text = m.group(1) if m else ""
        out[state.lower()] = ", ".join(sorted(re.findall(r"label=([^,\]]*)", text) or re.findall(r"[\w.]+/[\w.$]+", text)))
    return out


def snapshot(hashed=()):
    """The state of the device as {part: {name: value}}. Files in [hashed] count by md5, whatever their date."""
    s = {}
    s["packages"] = need("packages", pairs(sh("pm list packages --show-versioncode"), " "))
    for p in sh("pm list packages -d").splitlines():
        s["packages"][p + " (disabled)"] = "yes"
    for space in ("system", "secure", "global"):
        got = need(f"{space} settings", pairs(sh(f"settings list {space}")))
        s[f"{space} settings"] = {k: v for k, v in got.items() if not NOISE.search(k)}
    s["volume"] = {"media": sh("cmd media_session volume --stream 3 --get 2>/dev/null | grep -o 'volume is .*'")}
    dump = need("accessibility", sh("dumpsys accessibility"))
    s["accessibility"] = accessibility(dump)
    s["internal storage, top folders"] = dict.fromkeys(sh("ls -a /storage/emulated/0").splitlines(), "there")
    s["Download"] = dict.fromkeys(sh("ls -a /storage/emulated/0/Download").splitlines(), "there")
    if f"package:{RA}" in s["packages"] and sh(f"ls '{RA_DIR}/retroarch.cfg' 2>/dev/null"):
        meta = sh(f"cd '{RA_DIR}' && for f in * .[!.]*; do [ -f \"$f\" ] && echo \"$f=$(stat -c '%u:%g %a' \"$f\") $(md5sum < \"$f\")\"; done")
        s["RetroArch's settings (owner, mode, md5)"] = need("RetroArch's settings", pairs(meta))
        settings, saves = ra_dirs(cat(f"{RA_DIR}/retroarch.cfg"))
        s["RetroArch's core options and profiles (md5)"] = md5s(*settings, *hashed)
        s["saves and states (md5)"] = md5s(*saves)
        seen = {*s["RetroArch's core options and profiles (md5)"], *s["saves and states (md5)"], *(f"{RA_DIR}/{f}" for f in s["RetroArch's settings (owner, mode, md5)"])}
        s["RetroArch's other files (size, date)"] = {p: v for p, v in sizes(RA_SHARED, RA_DIR).items() if p not in seen}
    return s


def differences(was, now):
    """One line per difference; a part that is only on one side is a difference too."""
    out = []
    for part in dict.fromkeys([*was, *now]):
        a, b = was.get(part, {}), now.get(part, {})
        for k in sorted({*a, *b}):
            if a.get(k) != b.get(k):
                show = (lambda v: "changed") if PRIVATE.search(k) else (lambda v: "(none)" if v is None else f"'{v[:60]}'")
                out.append(f"{part}: {k}: " + ("changed" if PRIVATE.search(k) else f"{show(a.get(k))} -> {show(b.get(k))}"))
    return out


def self_test():
    assert NOISE.search("ayaneo/setting/fan_state_screen_on") and not NOISE.search("font_scale")
    a = {"system settings": {"font_scale": "1.0", "x_token": "1"}, "saves": {"/a": "1", "/b": "2"}}
    b = {"system settings": {"font_scale": "1.3", "x_token": "2"}, "saves": {"/a": "1"}}
    d = differences(a, b)
    assert d == ["system settings: font_scale: '1.0' -> '1.3'", "system settings: x_token: changed", "saves: /b: '2' -> (none)"], d
    assert differences(a, a) == [] and len(differences(a, {})) == 4
    dump = "     Bound services:{Service[label=AYAWindow, feedbackType[X]]}\n Enabled services:{{com.a/com.a.B}}\n Crashed services:{}"
    assert accessibility(dump) == {"bound": "AYAWindow", "crashed": "", "enabled": "com.a/com.a.B"}
    assert cfg_get(b'savefile_directory = "/x"\n', "file_directory") is None
    assert NOISE.search("boot_count") and not NOISE.search("screen_brightness") and not NOISE.search("screen_off_timeout")
    global SERIAL
    SERIAL = "S1"
    with tempfile.TemporaryDirectory() as t:
        for cell, ok in (("**A/qa since 2026-01-01 10:00**", True), ("**HELD: A/qa (temporary) since 2026-01-01 10:00, 5 min**", True),
                         ("**A/qa since 2026-01-01 10:00** **B since 2026-01-01 10:01**", False), ("**A/qa2 since 2026-01-01**", False), ("free since 2026-01-01", False)):
            Path(t, "l.md").write_text(f"| x | S1 | {cell} |\n| y | S2 | **B since 2026-01-01** |\n", encoding="utf8")
            try:
                held(Path(t, "l.md"), "A/qa")
                got = True
            except Refused:
                got = False
            assert got == ok, cell
    print("self-test ok")


def main():
    global SERIAL
    if sys.argv[1:] == ["--self-test"]:
        return self_test()
    if len(sys.argv) != 4 or sys.argv[1] not in ("save", "compare"):
        sys.exit(__doc__)
    what, SERIAL, file = sys.argv[1], sys.argv[2], Path(sys.argv[3])
    try:
        if not linked():
            raise Refused("the device is not connected")
        if what == "save":
            if file.exists():
                raise Refused(f"{file} already exists: a saved state is never written over")
            with step("save"):
                s = snapshot()
            s["_"] = {"model": sh("getprop ro.product.model"), "serial": sh("getprop ro.serialno"), "saved": time.strftime("%Y-%m-%d %H:%M:%S")}
            file.parent.mkdir(parents=True, exist_ok=True)
            file.write_text(json.dumps(s, indent=1, ensure_ascii=False), encoding="utf8")
            print("saved: " + ", ".join(f"{len(v)} {k}" for k, v in s.items() if k != "_"))
            return
        was = json.loads(file.read_text(encoding="utf8"))
        meta = was.pop("_")
        if meta["serial"] != sh("getprop ro.serialno"):
            raise Refused(f"that state is of another device ({meta['model']})")
        with step("compare"):
            diff = differences(was, snapshot())
        print("\n".join(diff) if diff else f"the same as at {meta['saved']}")
        sys.exit(1 if diff else 0)
    except (Refused, LinkLost, OSError, ValueError, KeyError) as e:
        print(f"NOT READ: {e}")
        sys.exit(2)


if __name__ == "__main__":
    main()
