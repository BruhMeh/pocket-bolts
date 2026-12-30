# Pocket Bolts user guide

How to do each thing in the app, from the first start to a backup. Names in **bold** are what the
app shows on screen. The app is in English, Brazilian Portuguese or Spanish, following your system
language.

Everything works with the built-in controller: the D-pad moves, **A** selects, **B** goes back, and
**L1**/**R1** jump between sections. The bar at the bottom of each screen says which buttons do what
there. The screens are on the rail on the left: **Setup**, **Emulators**, **Controls**, **Filters**,
**Looks**, **Folders**, **BIOS**, **Achievements**, **Backup** and **About**.

1. [Start Shizuku](#1-start-shizuku)
2. [Set up everything](#2-set-up-everything)
3. [Systems and cores](#3-systems-and-cores)
4. [Map your controls](#4-map-your-controls)
5. [Organize ROMs and BIOS files](#5-organize-roms-and-bios-files)
6. [Filters and looks](#6-filters-and-looks)
7. [RetroAchievements](#7-retroachievements)
8. [Backup](#8-backup)
9. [When something fails](#9-when-something-fails)

## 1. Start Shizuku

<p align="center"><img src="media/start-shizuku.png" width="560" alt="Give Pocket Bolts system access: the first two steps are checked, step 3 asks to turn on Wireless debugging"></p>

Pocket Bolts installs apps and changes other apps' files, which Android only allows with extra
access. With root (AYANEO's built-in helper, Magisk or KernelSU) or AYANEO's own service there is
nothing to do. Otherwise the first start shows **Give Pocket Bolts system access** and walks you
through Shizuku, a free app that gives access through wireless debugging. It takes about three
minutes, once, and each step is checked for you:

1. **Install Shizuku.** Pocket Bolts downloads the official release and checks its signature. The
   first time, Android asks to allow installs from Pocket Bolts: tap **Settings**, turn on **Allow
   from this source**, go back, then tap **Install**.
2. **Turn on Developer options.** **Open About**, find **Build number** and tap it 7 times.
3. **Turn on Wireless debugging.** **Open Developer options**, turn on **Wireless debugging** and
   allow it on this Wi-Fi network.
4. **Pair and start Shizuku.** **Open Shizuku**, tap **Pairing**, then in Wireless debugging tap
   **Pair device with pairing code** and type the code in the Shizuku notification. Then tap
   **Start** in Shizuku. If it keeps searching, turn Wireless debugging off and on again.
5. **Allow Pocket Bolts.** Tap **Allow access** and choose **Allow**.

**After a restart**, Shizuku stops. The first row of **Setup** then says **Shizuku is not running**:
open Shizuku and tap **Start** once.

**Unlock more (root):** on models where Shizuku can run as root (Pocket Micro Classic, Konkr Pocket
Block), **Save root script** saves a starter for AYANEO's Root Script. Run it in AyaSettings or
Handheld Settings, under Device › Root Script. Pocket Bolts can then also write the settings some
emulators keep to themselves.

**Skip for now** works too: in limited mode Pocket Bolts shows the steps instead of doing them, and
you can set up access later from the first row of **Setup**.

**Without Shizuku or root**, the pages that write RetroArch's files, such as **Filters** and **Looks**, have
buttons for the access they are missing. **Allow access to RetroArch's folder** opens Android's folder
picker: press **Use this folder**, then **Allow**. **Allow access to all files** opens Android's own page:
turn the switch on and go back. When nothing is missing, the buttons go away and the page can be applied.
Installing apps and setting up most emulators still needs system access.

## 2. Set up everything

<p align="center"><img src="media/set-up-everything.gif" width="640" alt="Set up everything on a Pocket S2 Pro: one press, the progress, then what was picked"></p>

Prefer to watch? [This video](https://youtu.be/85L4GkdenOU) shows it on a Pocket S, in real time.

On **Setup**, the **Recommended for this device** card has **Set up everything**. One press:

- installs RetroArch (the stable build from libretro), opens it once, and installs the cores picked
  for this chip;
- makes your `ROMs`, `BIOS`, `Saves` and `States` folders, on the SD card when there is one;
- turns on the settings, screen filters and looks we recommend;
- installs the standalone emulators picked for this device.

Keep the device on Wi-Fi while it runs. If Google Play Protect says **Unsafe app blocked**, tap
**More details**, then **Install anyway**: it only means RetroArch or an emulator targets an older
Android. If it says **App scan recommended**, tap **Scan app**; when it finds nothing wrong, tap
**Install**.

At the end, **We picked these for you. Change any?** lists what was picked, with a button for each
part. The highlighted ones still need you:

- **Next: map your controls** (see [Map your controls](#4-map-your-controls)).
- **Next: set up** an emulator: it opens **Emulators**, where **Set it up for me** fills in that
  emulator's first screens (its folders, BIOS and GPU driver) while you watch. If a step stops, the
  card shows the steps to finish by hand. Once Pocket Bolts has changed a standalone emulator's
  settings, **Restore my settings** on its card puts back the settings it had before.

To set up only some parts, press **Choose what to set up** instead: each part has its own tile
(**RetroArch**, **Cores**, **Folders**, **Controls**, **Screen filters**, **Looks**, **BIOS**,
**Settings**). **Restore my config** on the **Settings** tile puts back the RetroArch config you had
before.

**Your own RetroArch settings stay if you want them to.** When you set up again or apply a change, and
RetroArch has settings you chose yourself, Pocket Bolts asks **Keep the settings RetroArch has now?** and
lists each one with the value it would write. **Keep these** leaves them as they are; **Use Bolts'**
replaces them. Everything else is applied either way. If you change your mind later, open **Systems and
cores** and press **Use Bolts' values**.

**Automatic resume is off.** RetroArch could resume a game where you stopped, but after it was closed
by force that brought back an older point, and your newer save could be replaced, with some cores even
if you didn't save again. So games open at their title screen with your latest save, and closing a game no longer saves where you stopped:
use a save state to keep a point. If RetroArch still has the resume on (set up by an older version,
or by you), Setup shows **An old save can come back**: **Turn it off**, or **Keep it on** to leave
RetroArch as it is (Pocket Bolts won't change it later). Updating changes nothing until you answer.
The last automatic state of each game stays on the device: load it in RetroArch's Quick Menu › Save
States with **State Slot** set to **Auto**. Do that only in a game with no newer save: loading it can
replace the game's save within seconds.

**Pocket Bolts asks before it closes RetroArch.** To change RetroArch's settings, Pocket Bolts closes
it first, and a game that is open loses what it hasn't saved. When RetroArch is open, you see
**RetroArch is open**: save and close your game (Quick Menu › Close Content), or choose **Close and
continue** if no game is open. Without system access Pocket Bolts can't see whether RetroArch is
open, so close your game yourself before you apply a change.

## 3. Systems and cores

<p align="center"><img src="media/systems-and-cores.gif" width="800" alt="Systems and cores: PlayStation moves from ARMSX1 to RetroArch with the SwanStation core, and shows Changed by you"></p>

Open **Systems and cores** from **Emulators** or from the picks card on **Setup**. Each system shows
where it plays now; our picks for this device's power are marked **Our pick**.

1. Pick a system.
2. Under **Plays … games in**, choose **Its own app** (a standalone emulator) or **With the core
   below**, then the **RetroArch core**. Each core says what it is good at, such as **Accurate** or
   **Lightest**.
3. To leave a system out, turn off **Set up …**: no cores, emulator or games folder for it. What is
   already installed stays.
4. Press **Apply changes**.

A system you changed shows **Changed by you**, and **Back to our picks** undoes it. Your changes
stay when an update brings new picks: Setup then shows **Our picks changed**, with what moved,
**Apply new picks** and **Review**.

**Device power** (the first tile) is detected from the chip: **Low**, **Medium**, **High** or
**Max**. It decides which cores are picked and how much rewind and run-ahead each one gets. You can
change it; above this chip's power games can slow down or heat the device.

**GPU drivers**, a tile on **Emulators**, names this handheld's GPU and, for each installed
emulator that downloads drivers itself (ARMSX1, ARMSX2, ARMSX3, Eden), the driver that suits it and
where that emulator's driver menu is. Bolts downloads no drivers. If a game stops starting after a
driver change, pick the system driver again in the same menu.

## 4. Map your controls

<p align="center"><img src="media/controls.png" width="800" alt="Controls: the pad drawing, Analog sticks, Bottom button confirms, the hotkey and the hotkey list"></p>

Open **Controls** and press **Map buttons**. You press each button once, by its position (**Bottom face
button**, **Top face button**, **L1**…). **Skip** leaves one out, and **Previous** goes back one.
While it listens every button counts, so use touch for Skip, Previous or Cancel. On a device without
sticks, choose **My device has no left stick**.

Then:

1. **Hotkey** is **Select**. To hold another button for hotkeys, press **Change**, then that button.
2. Check **Analog sticks** (**None**, **Left** or **Both**) and **Bottom button confirms** (Xbox
   style, A at the bottom).
3. Press **Save to RetroArch**.

The same buttons go to every core, and Dolphin, Cemu, Eden and the ARMSX apps take them when they
are set up. Press any button afterwards to test it: it lights up on the drawing. **Map again**
starts over.

**Hotkeys** (hold the hotkey button, then press): **Start** quits, **Top button** opens RetroArch's
menu, **D-pad up** shows FPS, **R1**/**L1** save and load a state, **R2** fast-forwards and **L2**
rewinds. **Edit hotkeys** puts any of them, and 11 more RetroArch actions (pause, screenshot, next
disc and others), on the button you choose. A button another action uses is swapped with it; the
menu always keeps a button. Press **Save hotkeys** when done. The ARMSX apps take the first seven,
and PPSSPP and Azahar take quit, save state and load state, the next time Bolts sets them up
(**Apply recommended** or **Set it up for me**). In Azahar the game also gets the hotkey
button. Dolphin 2612 and later have their own hotkeys. Set them in Dolphin, under Settings > Hotkeys.

## 5. Organize ROMs and BIOS files

<p align="center"><img src="media/roms-and-bios.gif" width="800" alt="Organize ROMs finds a homebrew Game Boy Color game and moves it into ROMs; BIOS lists which files it found"></p>

Pocket Bolts never includes games or BIOS files. It finds the ones you already have and puts them
where the emulators look.

**Folders:** on **Folders**, choose the storage and press **Create folders and use them in
RetroArch**. When RetroArch already uses folders you chose, or keeps saves and states in its own
folder, it asks **Keep the folders RetroArch uses now?** first: **Keep these** leaves RetroArch on them,
**Use the new folders** switches it to the new ones. Your files stay where they are
either way. **Set up everything** asks the same.

**Move my library** (on **Folders**) copies your games, BIOS, saves and states to another SD card or
folder:

1. Under **Where to**, pick the card or **Another folder…**; under **What moves**, untick what stays.
2. Press **Copy**. RetroArch and ES-DE are closed first. Bolts copies, checks the copy, then points
   RetroArch at the new place, playlists too. **Stop** finishes the file in hand; **Continue** picks
   up there.
3. Under **Apps**, give the other apps the new folder: Bolts changes some, **Set it up for me** adds it
   to others, and the rest you pick in the app (ES-DE: run its configurator again and pick the new
   `ROMs` folder). Saves an emulator keeps in its own folder stay there.
4. The old copy stays until you press **Delete the old copy**, which compares every file with its copy
   first. Until then, **Go back to the old place** puts everything back as it was. After the delete,
   going back means moving your library again.

A games folder of your own that you kept with **Keep these** is not included: it stays where it is, and
RetroArch keeps using it.

**Games:** open **Folders**, then **Organize ROMs**.

1. Choose where to look: **Internal storage and SD card**, or **One folder…**.
2. Press **Look for games**. Nothing moves yet: you see each game and the console folder it goes to.
3. A file it does not recognize asks you to **pick the console**; leave it to skip that file.
4. Press **Move games**. **Copy instead of move** keeps the originals, using the space twice.

**Undo last run** puts every game back where it was. Multi-disc games get an `.m3u` playlist, so
ES-DE shows each one once. Games end up in `ROMs/<system>`, named as ES-DE names them (`psx`,
`snes`, `gba`…): choose that `ROMs` folder as ES-DE's games folder.

**Duplicates:** under **Find duplicates** on **Folders**, press **Look for duplicates**. Bolts looks
only in the `ROMs` folder (use Organize ROMs first for games elsewhere) and finds exact copies: the
same file twice, a zip holding the same game as a loose file, or two CHDs of the same disc. Each
game shows the copy that stays; press **A** on another copy to keep that one instead, or **Keep
all**. A copy with a save stays. With **One version per game** on, cartridge games Bolts recognizes
by checksum also keep one release per game: the American one (World counts), else European, else
Japanese, the latest revision and a retail release before a beta or demo; if a release that would go
has a save, the game keeps all of them. Hacks, homebrew, translations and pirate or unlicensed
releases are left alone. The others go to the holding folder, `Pocket Bolts duplicates`
at the top of the same storage, or are deleted straight away if you choose **Delete them**.
**Put them back** on Folders returns everything in the holding folder; **Empty it** deletes it for
good. ES-DE keeps showing a removed copy until it scans your games again.

**Rename games:** under **Rename games** on **Folders**, press **Look for names**. Cartridge games in
the `ROMs` folder that Bolts recognizes by their checksum get their database name, such as
`Super Mario World (USA).sfc`; each file keeps its own extension, and disc and arcade games keep
their names. Each game shows its new name, its old one and what follows it; press **A** to leave a
game out. RetroArch's saves, states, per-game settings, remaps, cheats, playlists, box art and play
time take the new name too, as do saves and states that WatermelonDS and SeedlessDS keep beside the
game (not those in a folder of their own chosen in WatermelonDS), and ES-DE's game list, media and
custom collections. A game whose new name is already taken
is skipped whole. RetroArch and ES-DE must be closed while names change: with system access Bolts
closes them. **Put the old names back** on Folders undoes every rename Bolts made, saves made since
included.

**BIOS:** open **BIOS**. Each system lists its files as **Needed** or **Optional**. Files are
recognized by their content, wherever they are and whatever they are called.

1. Put your BIOS files anywhere on the device, for example in Download.
2. Open **BIOS**: files found outside the BIOS folder show where they are.
3. Press **Copy them to the BIOS folder**.

Under **Standalone emulators**, **Copy to the emulators** places the files some emulators keep in
their own folder (PS2 BIOS, Switch keys and firmware, Wii U keys, PS3 firmware). The PS3 firmware can
be downloaded from Sony instead, from **Emulators** › PlayStation 3.

## 6. Filters and looks

<p align="center"><img src="media/filters.gif" width="800" alt="A homebrew Game Boy Color game with no filter, then Best and Use these filters, then the same game with the LCD grid and colour filter"></p>

**Filters** makes pixels look like the original screen:

- **Off:** sharp pixels, no filter.
- **Light:** an LCD grid with ghosting and colour on handhelds, a simple CRT on consoles. Runs on
  any device.
- **Best:** the same LCD grid on handhelds, and the Retro Crisis CRT on consoles when the chip is
  strong enough.
- **Custom:** pick a filter for each system; **A** changes it.

Press **Use these filters** (the first time, **Download shaders and use them**: about 55 MB from
libretro and Retro Crisis, once). RetroArch then loads the filter for each system by itself.

With the filters Pocket Bolts sets for a Pocket S: a CRT on Master System, the LCD grid on Game Boy
Advance, a lighter CRT on PlayStation.

<p align="center">
  <img src="media/screens/sms-raposa-do-sol.jpg" height="180" alt="Raposa do Sol on Master System with a CRT filter">
  <img src="media/screens/gba-the-hat-chooses-the-wizard.jpg" height="180" alt="The Hat Chooses the Wizard on Game Boy Advance with the LCD grid filter">
  <img src="media/screens/ps1-tetrade.jpg" height="180" alt="Tetrade on PlayStation with a light CRT filter">
</p>

Homebrew games: [Raposa do Sol](https://tibone.itch.io/raposa-do-sol) by tibonev (MIT),
[The Hat Chooses the Wizard](https://lostimmortal.itch.io/the-hat-chooses-the-wizard) by Gwilym and
Corwin (art CC BY-SA 4.0), [Tetrade](https://github.com/Logan-Campbell/Tetrade) by Logan Campbell
(MIT). More in the [README](../README.md#screenshots).

**Looks** sets the rest of the picture:

- **Screen shape:** **Fit** (console shape, full height), **Sharp pixels** (even pixels, can be
  smaller) or **Stretched** (whole screen, changes the shape). **Crop the edges TVs hid** removes
  stray lines on NES, SNES, Mega Drive and PlayStation.
- **Game Boy colours:** the palette for original Game Boy games, such as **Game Boy green** or
  **Game Boy Pocket**.
- **RetroArch menu:** its colours.
- **Frame:** a picture around games that leave empty space on the screen. It never covers or stretches the
  game, and your own overlays stay. **Pattern** gives each system its own pattern and colour, **Console**
  looks like each system's machine (with **SNES look** for **US** or **Super Famicom, PAL**), **Wood TV** and
  **Black TV** put the game in a TV, and **Black lens** gives handhelds a plain black lens and the other
  systems the black TV. It is **Off** until you choose one. If games already fill the screen with your
  screen shape, the page says that no frame fits.

Press **Use these looks**.

## 7. RetroAchievements

<p align="center"><img src="media/achievements.gif" width="800" alt="Achievements before signing in: the sign-in form, Hardcore mode and a row for each emulator"></p>

Open **Achievements**, type your **User name** and **Password** and press **Sign in**. Achievements
turn on in RetroArch and in every emulator that can take your sign-in, each with its own row. Your
password goes to RetroAchievements once and is not kept.

- **Hardcore mode** is one switch for all emulators. It applies the next time you start a game:
  achievements count double, but save states, rewind and slow motion are blocked.
- A row that says **Apply again** lost its setting (for example after the emulator's data was
  cleared): press **Apply again**.
- DuckStation, ARMSX1, SeedlessDS and WatermelonDS keep the sign-in to themselves: their row has an
  **Open** button to sign in inside the emulator.
- **My games:** paste your **Web API key** (on retroachievements.org: Settings, then Keys) and press
  **Look for games**. It lists your games that have achievements; **My achievements** shows your
  progress game by game. The first look reads every game once and can take a few minutes.

**Sign out** removes the sign-in from RetroArch and every emulator.

## 8. Backup

**Backup** saves your RetroArch setup to one file, to set up another device or to share with a
friend. Games and BIOS files never go in it.

**Save:**

1. Choose **Settings only** (settings, controller profiles, core options and screen filters) or
   **Full backup** (adds your saves and states, for your own devices).
2. **Include sign-ins** only for yourself: anyone with that file can sign in as you.
3. Press **Save settings file** and choose where.

**Load:**

1. Press **Load a settings file** and pick it.
2. Choose what comes in. A file made for another controller says so: switch the controller mode in
   AyaSettings, or map the controls here.
3. Press **Import these**. Files of yours it replaces are kept beside them as
   `.before-pocketbolts` (then `-2`, `-3`...).

**Undo the last import** brings your own files back. A save you played since the import is kept as a
copy too.

## 9. When something fails

**A game shows an older save.** Whether your newer save is still there depends on the core. In our
tests, Snes9x (SNES) wrote the older save over the newer one by itself, about 10 seconds after the game
opened. mGBA and Genesis Plus GX left the newer save in its file.

1. Don't save in the game, and don't open other games yet.
2. Close it from RetroArch's menu (Quick Menu › Close Content).
3. In Pocket Bolts, choose **Turn it off** on Setup. This protects your other games too.
4. Open the game again. Don't load the **Auto** state slot: it brings the older save back.

If the older save still shows, the newer one was replaced. Only a copy you made, such as a full backup,
can bring it back.

Each error says what failed and what to do. The most common:

| Message | What to do |
|---|---|
| **Shizuku stopped.** | Start it again in Setup (first row), then try again. |
| **No internet connection.** | Connect to Wi-Fi and try again. |
| **The install didn't go through.** | If Play Protect asks, choose **Scan app** or **Install anyway**. Then try again. |
| **RetroArch didn't finish its first start.** | Open RetroArch yourself, wait for its menu, close it, then try again. |
| **Pocket Bolts can't reach your files.** | Allow **All files access** for Pocket Bolts in Android settings. |
| **… has never been opened.** | Open that emulator once and finish its first screens. |
| **This needs root access.** | This device doesn't have it: use the steps shown inside the emulator. |

If it keeps failing, open **About** › **Report on GitHub**: it opens a public issue with the device
report filled in (on the clipboard if it is too long for the link). Your sign-in is never in it. Without
a browser, **Share a report** and attach it to an issue.
