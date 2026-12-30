<p align="center">
  <a href="https://github.com/BruhMeh/pocket-bolts/releases/latest"><img src="https://img.shields.io/github/v/release/BruhMeh/pocket-bolts?color=A88BFF" alt="Latest release"></a>
  <a href="https://github.com/BruhMeh/pocket-bolts/releases"><img src="https://img.shields.io/github/downloads/BruhMeh/pocket-bolts/total?color=A88BFF" alt="Downloads"></a>
  <a href="LICENSE"><img src="https://img.shields.io/github/license/BruhMeh/pocket-bolts" alt="License: GPL-3.0"></a>
  <img src="https://img.shields.io/badge/Android-11%2B-3DDC84?logo=android&amp;logoColor=white" alt="Android 11 or newer">
  <a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/BruhMeh/pocket-bolts"><img src="https://img.shields.io/badge/Obtainium-add_app-6E4FBF?logo=obtainium&amp;logoColor=white" alt="Add to Obtainium"></a>
  <a href="https://www.buymeacoffee.com/Brumeh"><img src="https://img.shields.io/badge/Buy_me_a_coffee-FFDD00?logo=buymeacoffee&amp;logoColor=black" alt="Buy Me A Coffee"></a>
</p>

<p align="center"><img src="docs/icon-512.png" width="128" alt="Pocket Bolts icon"></p>

<h1 align="center">Pocket Bolts</h1>
<p align="center"><i>Screw the setup.</i></p>
<p align="center">RetroArch and standalone emulators, set up for your handheld in a few presses.</p>

Pocket Bolts sets up RetroArch and the standalone emulators on AYANEO and Konkr Android handhelds,
and you drive the whole thing with the built-in controller. It installs the emulators from their
official sources, creates the folders, picks a core for every system, tunes the settings for your
chip, maps your controller once for every system and signs you in to RetroAchievements. It never
includes games, BIOS files or any copyrighted material.

<p align="center"><img src="docs/media/set-up-everything.gif" width="640" alt="Set up everything on a Pocket S2 Pro: one press, the progress, then what was picked"></p>

**New here? Watch the [video](https://youtu.be/85L4GkdenOU), from no emulators to playing on a Pocket S, or read the [user guide](docs/GUIDE.md): how to do each thing, with short clips.**

> **Unofficial community tool. Not affiliated with or endorsed by AYANEO or Konkr.** The same goes for
> RetroArch, RetroAchievements and the emulators' authors. It installs apps and changes their
> settings: use it at your own risk.

<!-- Screenshots live in docs/screenshots/. -->
<p align="center">
  <img src="docs/screenshots/setup-pocket-s.png" width="100%" alt="Setup on a Pocket S: Set up everything, or choose what to set up">
</p>
<p align="center">
  <img src="docs/screenshots/welcome-micro2.png" height="240" alt="First start on a Pocket MICRO 2: the device is recognized and Pocket Bolts says what it sets up">
  <img src="docs/screenshots/systems-and-cores-pocket-s.png" height="240" alt="Systems and cores: PlayStation plays in ARMSX1 or DuckStation, or RetroArch with the core below; our picks are marked">
</p>

## Features

- **Set up everything** in one press: installs RetroArch (stable, from the libretro project), opens it once, installs the cores for every system, creates the `ROMs`, `BIOS`, `Saves` and `States` folders (on the SD card when there is one), applies settings tuned to your device's power, and installs the standalone emulators picked for your device.
- **Systems and cores**: for each system, choose where it plays: a RetroArch core, a standalone emulator, or skip it. Our picks are marked. What you change stays yours when our picks change in an update, and a notice tells you what moved.
- **Device power** (low, medium, high or max): detected from the chip and changeable. It decides which cores are picked and how much run-ahead, rewind and frame delay each one gets, only where the chip keeps full speed. A low chip gets light cores and fewer extras; a max chip gets the most accurate cores.
- **Controls**: map your controller once, by button position, and it applies to every core, with hotkeys. The Xbox-style confirm button can be chosen.
- **Filters and looks**: LCD and CRT filters per system (a richer CRT on strong chips, lighter ones where the GPU needs it), Game Boy palettes, screen fit (sharp pixels or full height) and RetroArch's menu.
- **Emulators**: install, update and guided first setup for ARMSX1, ARMSX2, ARMSX3, Dolphin, WatermelonDS, SeedlessDS, Azahar, Cemu, Eden, PPSSPP, hakuX and XenDroid, plus two optional ones: Joey64 for Nintendo 64 and Azahar RF for Nintendo 3DS (Adreno GPUs only). DuckStation installs from its own page, as its author asks. An Updates view checks for newer versions.
- **BIOS and games**: finds the BIOS files already on the device and copies them where the cores and emulators look; moves or copies games into the right system folders, with undo.
- **Move my library**: copies your games, BIOS, saves and states to another card or folder, checks the copy and points RetroArch there; the old copy stays until you delete it.
- **RetroAchievements**: sign in once for RetroArch and the emulators that can take it; a hardcore switch; the games you have with achievements and your progress.
- **Backup**: save the setup to a file, or load one from a friend or another device. Games and BIOS files are never in it.
- Available in English, Brazilian Portuguese and Spanish.

## Screenshots

Free homebrew games in RetroArch on a Pocket S, with the filters Pocket Bolts sets for it.

<p align="center">
  <img src="docs/media/screens/gb-forty.png" height="180" alt="Forty, a Game Boy Color game, at its title screen">
  <img src="docs/media/screens/gba-the-hat-chooses-the-wizard.jpg" height="180" alt="The Hat Chooses the Wizard on Game Boy Advance: a wizard on a grassy ledge, with the LCD grid filter">
  <img src="docs/media/screens/sms-raposa-do-sol.jpg" height="180" alt="Raposa do Sol on Master System: a ship in a blue arena, with a CRT filter">
</p>
<p align="center">
  <img src="docs/media/screens/gb-ramrush.png" height="180" alt="RAM Rush, a Game Boy game, at its title screen">
  <img src="docs/media/screens/pce-cd-space-ava-201.jpg" height="180" alt="Space Ava 201 on PC Engine CD: a puzzle room in space, with a CRT filter">
  <img src="docs/media/screens/ps1-tetrade.jpg" height="180" alt="Tetrade on PlayStation: a falling-block game waiting for Start">
</p>
<p align="center">
  <img src="docs/media/screens/gb-nightshift.png" height="180" alt="The Night Shift, a Game Boy game: a newspaper page about a bakery">
  <img src="docs/media/screens/nds-blimp-chicken-ds.jpg" height="180" alt="Blimp Chicken DS on Nintendo DS: both screens, a blimp over a city">
  <img src="docs/media/screens/dc-dreamcrawler.jpg" height="180" alt="DreamCrawler on Dreamcast: a 3D room with a crate">
</p>
<p align="center">
  <img src="docs/media/screens/snes-unarmed.jpg" height="180" alt="Unarmed on Super Nintendo: the top of a fighting arena, with the score bar and a fighter on a platform, with a CRT filter">
</p>

<details>
<summary>Games in the screenshots</summary>

| Game | System | Author | License |
|---|---|---|---|
| Forty, RAM Rush, The Night Shift | Game Boy, Game Boy Color | Fourshade | © Fourshade, all rights reserved; used with permission |
| [Unarmed](https://verzonken.itch.io/unarmed) | Super Nintendo | Ties Stuij (verzonken) | GPL-3.0 |
| [The Hat Chooses the Wizard](https://lostimmortal.itch.io/the-hat-chooses-the-wizard) | Game Boy Advance | Gwilym and Corwin (LostImmortal, setsquare) | Code MPL-2.0, art CC BY-SA 4.0 |
| [Raposa do Sol](https://tibone.itch.io/raposa-do-sol) | Master System | tibonev | MIT |
| [Space Ava 201](https://nicole-express.itch.io/space-ava-201) | PC Engine CD | Nicole Express | CC BY-SA 4.0 |
| [Tetrade](https://github.com/Logan-Campbell/Tetrade) | PlayStation | Logan Campbell | MIT |
| [Blimp Chicken DS](https://my-name-is-tj.itch.io/blimp-chicken-ds) | Nintendo DS | TJ M | CC0 1.0 |
| [DreamCrawler](https://jumbledevs.itch.io/dreamcrawler) | Dreamcast | Jumble! Devs | GPL-3.0 |

The screenshots of CC BY-SA games are shared under CC BY-SA 4.0. Pocket Bolts does not include or
download any of these games.

</details>

## Supported devices

| Device | Tested | System access |
|---|---|---|
| AYANEO Pocket S | ✅ | Root (built in) |
| AYANEO Pocket S2 Pro | ✅ | Root (built in) |
| AYANEO Pocket DMG | ✅ | Root (built in) |
| AYANEO Pocket MICRO 2 | ✅ | AYANEO's own service |
| AYANEO Pocket Micro Classic | ✅ | Shizuku with a root helper |
| AYANEO Pocket Air Mini | ✅ | Shizuku |
| Konkr Pocket Block | ✅ | Shizuku with a root helper |
| AYANEO Pocket VERT | ✅ | Root (built in) |
| AYANEO Pocket DS | ✅ (second screen included) | Root (built in) |
| AYANEO Pocket S mini | ✅ | Root (built in) |
| AYANEO Pocket ACE | ✅ | Root (built in) |
| Konkr Pocket Advance | ✅ | Shizuku |
| AYANEO Pocket S2 | Not tested by us, added from a user's device report | Root (built in), per that report |
| AYANEO Pocket EVO, AIR, Micro; Konkr Pocket FIT, FIT Elite | Not tested yet | |

Recognized models get picks made for each. Any other Android handheld works too: Pocket Bolts picks by
the chip's power. Treat untested devices as unverified and please tell us how it goes
([Report a problem](#report-a-problem)).

## Requirements

- Android 11 or newer.
- One way to change other apps' files and install apps. Pocket Bolts picks the first one available:
  root (AYANEO's built-in helper, Magisk or KernelSU), AYANEO's own system service, or
  [Shizuku](https://shizuku.rikka.app/), which Pocket Bolts can install and walk you through.
  Without any of them it runs in a limited mode. Details in [First start](#first-start-system-access).

## Install

1. Download `PocketBolts-<version>-release.apk` from
   [Releases](https://github.com/BruhMeh/pocket-bolts/releases) and check its SHA-256 against the one
   in the release notes.
2. Open the file. The first time, Android asks to let your browser or file manager install apps:
   allow it for that app only.
3. Open Pocket Bolts. It recognizes your device and walks you through
   [First start](#first-start-system-access).
4. To get updates automatically, add it to [Obtainium](https://github.com/ImranR98/Obtainium): with
   Obtainium installed, open
   [this link on the handheld](https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/BruhMeh/pocket-bolts)
   and confirm. You can also add `https://github.com/BruhMeh/pocket-bolts` by hand. Pocket Bolts
   also checks the Releases page itself and offers a new version when there is one.

   <a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/BruhMeh/pocket-bolts"><img src="https://raw.githubusercontent.com/ImranR98/Obtainium/main/assets/graphics/badge_obtainium.png" alt="Get it on Obtainium" height="48"></a>

## First start: system access

Pocket Bolts changes other apps' files and installs apps, which Android only allows with extra access. It picks the best route it finds, and you only do something when Shizuku is needed.

| Route | What it is | Devices (tested) | What you do |
|---|---|---|---|
| **Root** | AYANEO's built-in root helper, or Magisk / KernelSU | Pocket S, S2 Pro, DMG | Nothing |
| **Shizuku with a root helper** | The device has a built-in root-level helper that Pocket Bolts finds by itself once Shizuku runs | Pocket Micro Classic | Follow the five steps below |
| **AYANEO's own service** | A system service the firmware already exposes | Pocket MICRO 2 | Nothing; if it says system access is missing, follow the five steps |
| **Shizuku only** | No root: everything goes through Shizuku's shell access | Pocket Air Mini | Follow the five steps, and start Shizuku again after each restart |
| **No access** | Limited mode: Pocket Bolts shows the steps instead of doing them; RetroArch's own settings still work through a folder permission you grant once | any | Set up access later from *Setup*, first row |

Rooted with Magisk or KernelSU on another device: Pocket Bolts uses root and skips Shizuku.

Some things need real root: the settings a few emulators keep private (for example ARMSX1's recommended video settings, PS1 games starting in analog mode, ARMSX2's hardcore switch). Without root Pocket Bolts uses the emulator's own backup and restore where it can, and shows the steps for the rest.

### Starting Shizuku

Shizuku is a free app that gives other apps shell access through Android's wireless debugging. Pocket Bolts walks you through it, checks each step by itself and downloads the official Shizuku release, checking its signature. It takes about three minutes, once.

1. **Install Shizuku.** Tap *Install Shizuku*. The first time, Android asks to allow installs from Pocket Bolts: tap *Settings*, turn on *Allow from this source*, go back and tap *Install*.
2. **Turn on Developer options.** Open *About*, find *Build number* and tap it seven times.
3. **Turn on Wireless debugging.** In *Developer options*, turn on *Wireless debugging* and allow it on this Wi-Fi network.
4. **Pair and start Shizuku.** In Shizuku tap *Pairing*, open *Wireless debugging*, tap *Pair device with pairing code* and type the code into Shizuku's notification. Then tap *Start* in Shizuku. If it keeps searching, turn Wireless debugging off and on. Pairing needs a Wi-Fi network.
5. **Allow Pocket Bolts.** Tap *Allow access* and choose *Allow*.

On devices where Shizuku is the only route, it stops when the device restarts: open Shizuku and tap *Start* once after each restart.

Optional "Unlock more" step on models that offer it (Pocket Micro Classic, Konkr Pocket Block): Pocket Bolts saves a one-line starter for AYANEO's *Root Script* (in *AyaSettings* or *Handheld Settings*, Device › Root Script) that starts Shizuku as root.

## FAQ

**Play Protect says "Unsafe app blocked" or asks about an unknown app.** Tap *More details*, then *Install anyway*. RetroArch's stable build and some emulators target an older Android version than Play Protect likes, and Pocket Bolts is not on Google Play. Pocket Bolts tells you when this may happen. If it says "App scan recommended", as it can when Pocket Bolts updates itself, tap *Scan app*, then *Install*.

**Why does it ask for "All files access"?** To create the `ROMs`, `BIOS`, `Saves` and `States` folders anywhere you choose (the SD card or internal storage), to read and write the config files of RetroArch and the emulators, and to scan for games and BIOS files. It does nothing else with it. If a step says it needs it, open Android's settings, search for *Pocket Bolts* and allow *All files access*.

**Why does it ask for the accessibility service?** For some emulators' first setup screens (folders, BIOS, driver), Pocket Bolts fills them in for you by reading and tapping those screens. It is on only while that setup runs, and it can only do what you could do by hand.

**Where do my games go? Does it work with ES-DE?** Games live in `ROMs/<system>`, one folder per system, named as ES-DE names them (`psx`, `snes`, `gba`, `n64`...). Choose that `ROMs` folder as ES-DE's games folder. Standalone emulators that keep their own games list (DuckStation, the ARMSX apps) need the same folder added in their settings; Pocket Bolts shows the exact path when it matters. If you move games between system folders, emulators that pointed at the old folders lose their game list until you pick the new one.

**Does it include games or BIOS files?** No, never. It can find BIOS files you already have and copy them to where each emulator looks. Dumping BIOS and games from hardware you own is up to you. The PS3 firmware, if you choose it, is downloaded only from the official source.

**What does it download, and what leaves my device?** Emulators, cores and shaders are downloaded from their official sources when you ask. Your RetroAchievements sign-in goes to RetroAchievements only. A device report is created only when you tap *Report on GitHub* or *Share a report*. No analytics.

**What if I uninstall it?** The emulators and their settings stay and keep working. Only Pocket Bolts' own backups and preferences go.

**RetroAchievements: casual or hardcore?**
- Sign in once in *Achievements*. Pocket Bolts keeps only a sign-in token, encrypted on the device; your password is used once and dropped.
- *Hardcore* is a switch for all emulators, off by default. In hardcore, save states, rewind and slow motion are blocked and achievements count double. It applies the next time you start a game. Casual lets you use everything.
- Hardcore counts only in emulators RetroAchievements has approved. In any other emulator your unlocks are recorded as casual, not lost.
- Some cores are not usable for achievements at all (RetroAchievements lists them as unsupported). Pocket Bolts tells you when a system's core is one of them.
- Where your sign-in can be written for you: RetroArch, PPSSPP, Dolphin, Flycast and ARMSX2. In DuckStation, ARMSX1, SeedlessDS and WatermelonDS you sign in inside the emulator (Pocket Bolts shows an *Open* button). ARMSX1 is casual only. ARMSX3, Azahar, Azahar RF, Cemu, Eden, hakuX and XenDroid have no RetroAchievements support. Joey64 has its own sign-in, which Pocket Bolts leaves to you.
- Offline unlocks: the optional RAOfflineProxy app by another developer (early test version) can keep unlocks made without internet and send them later; they count as casual. Pocket Bolts can install and open it; you start and stop it in its own app.
- Pocket Bolts is an independent tool. It is not made by or endorsed by RetroAchievements.

**Can I use it without Shizuku or root?** In limited mode it shows the steps instead of doing them, and RetroArch's settings still work through a folder permission you grant once.

**Does it work on my other handheld (Retroid, Odin, ...)?** It should: without a recognized model it picks by chip power. Not tested yet; reports are welcome.

## Known issues

- Without root, a few emulator settings cannot be written (ARMSX1's video settings and analog start, ARMSX2's hardcore switch). Pocket Bolts uses the emulator's backup and restore where that works, and shows the steps otherwise.
- Guided first setups read and tap other apps' screens. If an emulator changes its setup screens in an update, a guided step can stop; the steps are then shown for you to do by hand.
- On devices where Shizuku is the only route, it stops after a restart (open Shizuku and tap *Start*).
- DuckStation, ARMSX1, SeedlessDS and WatermelonDS keep the RetroAchievements sign-in to themselves.
- If an emulator was set up with a custom folder, moving it or clearing its data can leave Pocket Bolts showing an old state until you open it again.
- Emulators are updated by their own authors. A new version may change files Pocket Bolts writes; the Updates view tells you when a newer version exists.
- Pocket DS: if B, X and Y do nothing in games or in Pocket Bolts, the controller is set to the bottom screen. Give it back to the top screen in AYANEO's dual-screen settings.

## Report a problem

In Pocket Bolts, *About* › *Report on GitHub* opens a new issue with your model, the app version and
the device report filled in; add what you pressed and what happened, then submit. Issues are public.
The report lists the device and what Pocket Bolts found on it; your sign-in is never in it, and in its
last error line the names of your files and folders are replaced by "…". If the report is too long for
the link, it goes to the clipboard: paste it into the form's *Device report* field. Without a browser,
*Share a report* sends it, or copies it or saves it in Download, to attach to an issue.

## Build

You need JDK 17, the Android SDK (platform 35) and NDK 27.0.12077973.

```sh
./gradlew testDebugUnitTest assembleDebug
```

Debug builds install next to release builds, as `com.brumeh.pocketbolts.debug`. Release builds are
signed only when a `keystore.properties` file exists at the repository root:

```properties
storeFile=/path/to/release.jks
storePassword=...
keyAlias=...
keyPassword=...
```

On Windows, keep the checkout on a short path (for example `C:\src\pocket-bolts`): the NDK build
goes past Windows' 260-character path limit in deep folders.

## License

[GPL-3.0](LICENSE). Third-party components it includes, and the projects it downloads on your device
from their official sources, are listed with their licenses in [NOTICE](NOTICE) and in *About* in
the app. AYANEO, Konkr, RetroArch, RetroAchievements and the emulator names are trademarks of their
owners and are used only to say what Pocket Bolts works with.

## Like my work?

Pocket Bolts is free and made in my spare time. If it made your handheld better, you can buy me a
coffee: it keeps new devices and emulators coming.

<p align="center">
  <a href="https://www.buymeacoffee.com/Brumeh" target="_blank"><img src="https://cdn.buymeacoffee.com/buttons/v2/default-violet.png" alt="Buy Me A Coffee" height="60" width="217"></a>
</p>

## Pocket Hardware

<p align="center"><img src="docs/pocket-hardware.svg" height="40" alt="Part of Pocket Hardware"></p>

Pocket Bolts is part of Pocket Hardware, free and open-source apps for AYANEO and Konkr handhelds:

- [Pocket Nuts](https://github.com/BruhMeh/pocket-nuts): debloat and tune your handheld
- [Pocket Hinge](https://github.com/BruhMeh/pocket-hinge): two screens, one device, for the Pocket DS
