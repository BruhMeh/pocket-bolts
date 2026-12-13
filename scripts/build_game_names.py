#!/usr/bin/env python3
"""Builds the game names tables in app/src/main/assets/names from pinned commits.

    python scripts/build_game_names.py <libretro-database commit> <retool-clonelists-metadata commit>

Sources, read from GitHub at the given commits:
- libretro-database, metadat/no-intro/*.dat: CRC32, size and No-Intro name per cartridge release
  (CC BY-SA 4.0).
- Retool clone lists, clonelists/*.json: which titles are the same game (BSD-3-Clause). Only the
  plain "titles" search terms are used; compilations, supersets and entries with a nameType or
  filters are left out.

Each table is <system>.tsv (the ROMs folder name): comment lines with the sources and licence,
then one line per ROM: crc (8 hex digits), size, name (the ROM's file name without extension),
group (empty when the group is the title itself). Standard library only.
"""
import json
import pathlib
import re
import sys
import urllib.parse
import urllib.request

LIBRETRO = "https://raw.githubusercontent.com/libretro/libretro-database/{commit}/metadat/no-intro/{name}.dat"
RETOOL = "https://raw.githubusercontent.com/unexpectedpanda/retool-clonelists-metadata/{commit}/{path}"

# ROMs folder: (libretro DATs, Retool clone lists), cartridge systems only.
SYSTEMS = {
    "nes": (["Nintendo - Nintendo Entertainment System", "Nintendo - Family Computer Disk System"],
            ["Nintendo - Nintendo Entertainment System", "Nintendo - Family Computer Disk System"]),
    "snes": (["Nintendo - Super Nintendo Entertainment System"], ["Nintendo - Super Nintendo Entertainment System"]),
    "gb": (["Nintendo - Game Boy"], ["Nintendo - Game Boy"]),
    "gbc": (["Nintendo - Game Boy Color"], ["Nintendo - Game Boy Color"]),
    "gba": (["Nintendo - Game Boy Advance"], ["Nintendo - Game Boy Advance"]),
    "n64": (["Nintendo - Nintendo 64"], ["Nintendo - Nintendo 64"]),
    "nds": (["Nintendo - Nintendo DS"], ["Nintendo - Nintendo DS"]),
    "virtualboy": (["Nintendo - Virtual Boy"], ["Nintendo - Virtual Boy"]),
    "megadrive": (["Sega - Mega Drive - Genesis"], ["Sega - Mega Drive - Genesis"]),
    "mastersystem": (["Sega - Master System - Mark III"], ["Sega - Master System - Mark III"]),
    "gamegear": (["Sega - Game Gear"], ["Sega - Game Gear"]),
    "sega32x": (["Sega - 32X"], ["Sega - 32X"]),
    "pcengine": (["NEC - PC Engine - TurboGrafx 16", "NEC - PC Engine SuperGrafx"], ["NEC - PC Engine - TurboGrafx-16"]),
    "atari2600": (["Atari - 2600"], ["Atari - Atari 2600"]),
    "atarilynx": (["Atari - Lynx"], ["Atari - Atari Lynx"]),
    "ngp": (["SNK - Neo Geo Pocket", "SNK - Neo Geo Pocket Color"], ["SNK - NeoGeo Pocket Color"]),
    "wonderswan": (["Bandai - WonderSwan", "Bandai - WonderSwan Color"], ["Bandai - WonderSwan", "Bandai - WonderSwan Color"]),
}

# Tags that are not part of a game's identity: regions, languages, revisions, release kinds.
REGION = r"(?:World|USA|Europe|Japan|Asia|Korea|China|Taiwan|Hong Kong|Brazil|Australia|Canada|Germany|France|Spain|Italy|Netherlands|Sweden|Denmark|Norway|Finland|UK|Russia|Poland|Portugal|Greece|Mexico|Argentina|Scandinavia|Latin America|India|Israel|Unknown)"
NOISE = re.compile(
    r"\((?:" + REGION + r"(?:, " + REGION + r")*"
    r"|[A-Z][a-z](?:-[A-Z][a-z]+)?(?:,[A-Z][a-z](?:-[A-Z][a-z]+)?)*"
    r"|Rev [\w.]+|REV-?\w+|v\d[\w.]*|(?:Beta|Proto|Demo|Sample|Alt)(?: \d+)?|Unl|Aftermarket|Pirate|Kiosk|Promo"
    r"|\d{4}-\d{2}-\d{2})\)"
)
ROM = re.compile(r'rom \( name "([^"]+)" size (\d+) crc ([0-9A-Fa-f]{8})')


def fetch(url: str) -> str:
    with urllib.request.urlopen(url, timeout=120) as r:
        return r.read().decode("utf-8")


def title(name: str) -> str:
    cut = [i for i in (name.find(" ("), name.find(" [")) if i >= 0]
    return name[: min(cut)] if cut else name


def short(name: str) -> str:
    """The name without region, language, revision and release-kind tags, as Retool's search terms are written."""
    return re.sub(r"\s+", " ", NOISE.sub("", name)).strip()


def groups(commit: str, lists: list) -> dict:
    """Search term (lowercase) to group name, from the clone lists' plain title entries."""
    terms = {}
    for name in lists:
        path = urllib.parse.quote(f"clonelists/{name} (No-Intro).json")
        for v in json.loads(fetch(RETOOL.format(commit=commit, path=path))).get("variants", []):
            group = v.get("group")
            for t in v.get("titles", []):
                if group and "nameType" not in t and "filters" not in t and t.get("searchTerm"):
                    terms.setdefault(t["searchTerm"].lower(), group)
    return terms


def main() -> None:
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    libretro, retool = sys.argv[1], sys.argv[2]
    root = pathlib.Path(__file__).resolve().parent.parent / "app/src/main/assets"
    out = root / "names"
    out.mkdir(parents=True, exist_ok=True)
    for system, (dats, lists) in SYSTEMS.items():
        terms = groups(retool, lists)
        rows = {}
        for dat in dats:
            text = fetch(LIBRETRO.format(commit=libretro, name=urllib.parse.quote(dat)))
            for file, size, crc in ROM.findall(text):
                name = file.rsplit(".", 1)[0]
                group = terms.get(short(name).lower()) or terms.get(title(name).lower()) or ""
                if group.lower() == title(name).lower():
                    group = ""
                rows[(crc.lower(), size, name)] = group
        header = [
            f"# {system}: game names from libretro-database {libretro} (metadat/no-intro: {'; '.join(dats)}),",
            "# CC BY-SA 4.0, https://creativecommons.org/licenses/by-sa/4.0/ . Changed: reduced to crc, size, name and group.",
            f"# Groups from Retool clone lists {retool}, BSD-3-Clause, Copyright (c) 2022, unexpectedpanda.",
            "# This table is shared under CC BY-SA 4.0. Columns: crc, size, name, group.",
        ]
        lines = [f"{c}\t{s}\t{n}\t{g}" for (c, s, n), g in sorted(rows.items(), key=lambda r: (r[0][2].lower(), r[0][0]))]
        (out / f"{system}.tsv").write_text("\n".join(header + lines) + "\n", encoding="utf-8", newline="\n")
        print(f"{system}: {len(lines)} roms, {sum(1 for g in rows.values() if g)} with a group")
    licence = fetch(RETOOL.format(commit=retool, path="LICENSE"))
    (root / "licenses/Retool-clonelists-BSD-3-Clause.txt").write_text(licence, encoding="utf-8", newline="\n")


if __name__ == "__main__":
    main()
