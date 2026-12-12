# Changelog

## Unreleased

- **Restore my settings** on an emulator's card: before its first change to a standalone
  emulator's settings, Bolts keeps the files as they were. The button puts them all back (the
  emulator closes first) and shows while a copy is kept. Emulators that Bolts changed before this
  version have no kept copy; Bolts keeps one from its next change.
- **Fixed**: after an in-app update the app could stay closed instead of reopening.

## 0.9.1

- **PPSSPP guided setup**: Set it up for me now does PPSSPP's first start too. It creates the
  PPSSPP memory stick folder in internal storage, picks the PSP games folder, leaves PPSSPP
  through its own Exit so the folder is saved, then applies the recommended settings and
  RetroAchievements. Needs Shizuku or root, like the other guided setups.
- **Fixed**: PPSSPP settings and RetroAchievements went to an old memory stick left on an SD
  card by an earlier install, and said done before PPSSPP's first start. Bolts now uses the
  memory stick PPSSPP uses.
- **Fixed**: emulator cards offered Update when the installed version was already the latest;
  the Updates tile could show an old result until the Updates view was opened.

## 0.9.0

First public release. Pocket Bolts sets up RetroArch and standalone emulators on Android
handhelds (AYANEO and Konkr first), driven entirely with the built-in controller.

- **Set up everything** in one press: installs RetroArch (stable, from libretro), opens it once,
  installs the cores for every system, creates the ROMs, BIOS, Saves and States folders (SD card
  when there is one), applies settings tuned to the device's power and the screen filters and
  looks, and installs the standalone emulators picked for the device. While it works, a cover
  hides the emulators' own screens and the status bar stays quiet, notifications included; the
  cover shows Fourshade's Game Boy games and screenshots of free homebrew games, a new one every
  few seconds, all credited in About.
- **Systems and cores**: per system, the emulator it plays in, the RetroArch core, or skip it.
  Our picks are marked; what you change stays yours when the picks change in an update, and an
  "Our picks changed" notice says what moved; Set up everything then applies the changed core
  settings too. The device power (low, medium, high, max) is detected
  from the chip and can be changed, with a warning. On low and medium chips PlayStation plays in
  RetroArch with SwanStation, with PGXP for steadier 3D.
- **Tuning per core and per device power**: run-ahead, rewind and frame delay set per core,
  only where the chip keeps full speed; no run-ahead on the PC Engine cores, whose CD games can't
  use it. RetroArch gets the screen's measured refresh rate when the panel runs off the one it
  reports, so games don't skip a frame every few seconds.
- **Controls**: map the controller once by position for every core, with hotkeys; the Xbox-style
  confirm button can be chosen. On recognised models, Set up everything sets the buttons with two
  presses.
- **Screen filters and looks**: LCD and CRT filters per system (Retro Crisis on strong chips,
  lighter CRTs where the GPU needs them, OpenGL versions for the cores that need them); handheld
  systems get an LCD grid with ghosting and colour on every device power, with motion blur as an
  option. Filters check that every file they use is there and download what a pack lacks. Game Boy
  palettes, screen shape (Fit, worked out from the panel, Sharp pixels or Stretched, with overscan
  cropped) and RetroArch menu.
- **Emulators**: install, update and set up ARMSX1, ARMSX2, ARMSX3, Dolphin, WatermelonDS,
  SeedlessDS, Azahar, Cemu, Eden, PPSSPP, hakuX and XenDroid, with guided first setups that use
  ES-DE's ROM folders when you have them and find internal storage whatever the folder picker
  calls it (the Konkr Pocket Advance names it after the device); DuckStation through its store
  pages. An Updates pane
  checks for newer versions.
- **BIOS**: finds the BIOS files on the device, also deeper inside a BIOS folder, and copies them
  where the cores and emulators look.
- **Games**: moves or copies ROMs into the right system folders, with undo. Mega Drive, 32X and
  Sega CD images are recognised by their header.
- **RetroAchievements**: sign in once for RetroArch and the emulators that take it, a hardcore
  switch, and My achievements: your games with achievements and progress, unlocked first.
- **Backup**: save the setup to a file, or load one from a friend or another device.
- **Downloads from GitHub** keep working when GitHub's download limit for your network is
  reached; when they can't, Pocket Bolts says so and when the limit resets.
- **Updates**: Pocket Bolts checks its GitHub releases and installs a new version only after
  checking its package, signature and version number.
- **System access** with Shizuku (or root), with a step-by-step guide; RetroArch's settings also
  work through a folder grant on devices where Shizuku is not running.
- Opens in landscape on sideways handhelds, whatever the rotation setting.
- English, Brazilian Portuguese and Spanish.
