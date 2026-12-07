# Changelog

## Unreleased

## 0.9.0

First public release. Pocket Bolts sets up RetroArch and standalone emulators on Android
handhelds (AYANEO and Konkr first), driven entirely with the built-in controller.

- **Set up everything** in one press: installs RetroArch (stable, from libretro), opens it once,
  installs the cores for every system, creates the ROMs, BIOS, Saves and States folders (SD card
  when there is one), applies settings tuned to the device's power and the screen filters and
  looks, and installs the standalone emulators picked for the device.
- **Systems and cores**: per system, the emulator it plays in, the RetroArch core, or skip it.
  Our picks are marked; what you change stays yours when the picks change in an update, and an
  "Our picks changed" notice says what moved. The device power (low, medium, high, max) is detected
  from the chip and can be changed, with a warning.
- **Tuning per core and per device power**: run-ahead, rewind and frame delay set per core,
  only where the chip keeps full speed. Dreamcast uses OpenGL, where Vulkan was too slow on Adreno.
- **Controls**: map the controller once by position for every core, with hotkeys; the Xbox-style
  confirm button can be chosen.
- **Screen filters and looks**: LCD and CRT filters per system (Retro Crisis on strong chips,
  lighter CRTs where the GPU needs them), Game Boy palettes, screen shape and RetroArch menu.
- **Emulators**: install, update and set up ARMSX1, ARMSX2, ARMSX3, Dolphin, WatermelonDS,
  SeedlessDS, Azahar, Cemu, Eden, PPSSPP, hakuX and XenDroid, with guided first setups; DuckStation
  through its store pages. An Updates pane checks for newer versions.
- **BIOS**: finds the BIOS files on the device and copies them where the cores and emulators look.
- **Games**: moves or copies ROMs into the right system folders, with undo.
- **RetroAchievements**: sign in once for RetroArch and the emulators that take it, a hardcore
  switch, and your games with achievements and progress.
- **Backup**: save the setup to a file, or load one from a friend or another device.
- **System access** with Shizuku (or root), with a step-by-step guide; RetroArch's settings also
  work through a folder grant on devices where Shizuku is not running.
- English, Brazilian Portuguese and Spanish.
