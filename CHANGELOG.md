# Changelog

## 0.9.13

- Dolphin: Apply recommended no longer picks compiling shaders in the background, which could freeze the picture in
  Dolphin 2612: every time on a Pocket S2 Pro, and sometimes before the game started on a Pocket DMG. Shaders are now
  compiled when first needed, which can bring a short hitch the first time something appears. If you used Apply
  recommended before, press it once more: the update alone does not change Dolphin's settings.

## 0.9.12

- Looks: a new Frame setting puts a frame around games that leave empty space on the screen: a pattern and colour
  for each system, the console itself, a wood or black TV, or a black lens with two thin colour lines and a red light
  for Game Boy, Game Boy Color and Game Boy Advance (the other systems get the black TV),
  drawn for this screen. It is off by default, never
  covers or stretches the picture, and leaves your own overlays alone. With Console, SNES games can have the US
  or the Super Famicom and PAL look.
- Looks: turning the overscan crop off now also shows the overscan in bsnes, which kept it hidden before.
- Setting up again now asks before it replaces settings you chose yourself in RetroArch, and lists them: keep yours or
  use Pocket Bolts' values. It covers edge cropping, Game Boy colours and the RetroArch menu's colours too.
- Looks shows the menu RetroArch has now as the picked one, instead of putting back an older choice of its own.
- A file made by Pocket Bolts that you edited by hand is copied before Looks or Restore my config removes it.
- RetroArch: the handheld's own controls are reserved for player 1, so a button set to Back no longer takes their place
  and stops the hotkeys.
- Backup: before an import, the page says how many saves on this device RetroArch would no longer find, and the result
  says which copies were made. Undo also takes the import's looks and frames back.
- File access without Shizuku: the pages that write RetroArch's files offer a button that opens Android's own page for it.
- ES-DE: its game lists and custom systems files are copied before Pocket Bolts changes them. After you pick a standalone
  emulator in Systems or set it up, ES-DE opens that one, unless you chose another in ES-DE or saves could go out of sight.
- Move my library: Stop answers at once, the delete question names every old folder, and a place that is too small says
  how much room is missing. A cancelled move keeps your choices.
- Move my library: the room needed, a notice when the new place already has files, and the Copy button now come first on
  the page.
- Organize ROMs: the consoles to choose from stand side by side, so there is less to scroll.
- Filters and Looks: on small screens the button to apply is also at the end of the options.
- Folders and Move my library say when RetroArch keeps using your own games folder.
- Controls: a double tap no longer confirms an action, the focus stays where it was after a touch, B in a side pane goes
  back to its list, and GameCube, Wii and PS2 can be turned on and off with the D-pad.
- Going from the side menu back into a page no longer closes the app when the button the page opened on had scrolled away,
  and the library move's notification brings back the open window instead of a second one.
- Hotkeys shows the whole names of actions and keys, and which action a key already has; with large text the keys take
  fewer columns.
- Set it up for me never presses Pocket Bolts' own page, ARMSX2's setup gets file access before it looks for the BIOS,
  and PPSSPP's setup works again when the folder it used before was deleted.
- ARMSX1 and ARMSX2, without root: Set it up for me no longer stops now and then with "the restore did not finish" after a
  restore that went through.
- Filters and Looks: when it fails, the reason takes the whole width of the page instead of a narrow column.
- Joey64 0.3.0: Set it up for me goes past its "New controller" window, which now needs Done, and finds About in its new
  place in Joey64's Settings when it has to turn Send reports off. If an earlier setup stopped at the reports
  question, running Set it up for me again answers it.
- What an action does, why it stopped or what it did now shows by the button you pressed, in view as it ends: saving,
  importing and undoing a backup, an emulator's setup and settings, BIOS copies, Folders and Systems and cores.
  Set up everything, Updates, undoing Organize, Filters, Looks and the RetroAchievements sign-in do the same.
- Small screens: names and versions no longer break in the middle of a word in Updates, Systems and cores and Hotkeys, a
  backup's sections show their whole names, and an emulator's page opens with the reason its buttons are off.
- Rename games and Duplicates show whole file names, so the volumes, regions and revisions of one game can be told apart.
- Small screens: the selected button is whole after an error, in long questions and on the first pages, Setup without system
  access opens at its top with the reason, and a finished setup selects what is left to do.
- B with the side menu open closes the menu instead of leaving the page or the app, and Hotkeys without mapped buttons has
  a button that leads to the mapping.
- "Apply recommended settings" on an emulator's page is now "Apply recommended".
- The lists at the left of Emulators, Systems and cores, Duplicates, Rename games and Move my library show whole names.
- Long button labels show in full, and a long question in Setup scrolls.
- Clearer words: BIOS files no longer shows a count before it has looked, and Controls says "Map buttons" instead of "Start".
- AYANEO Pocket S2 (not the Pro) is recognized by name. Added from a user's device report; we have not tested it on one.

## 0.9.11

- ARMSX2 3.0.6, without root: Set it up for me no longer stops with "the restore failed". This version only takes back a
  backup that carries its own description, and asks before restoring it; Pocket Bolts now sends that and answers the question.
- ARMSX2: its offer of a newer GPU driver, shown over its main screen after an update, no longer stops the setup.
  Pocket Bolts answers "Not now"; the driver you use stays.
- ARMSX1 and ARMSX2, without root: when the app doesn't confirm that the settings were restored, the setup stops and says
  so. Before, it counted as done.
- Joey64: its "Update available" question no longer stops Set it up for me; Pocket Bolts answers "Later". Update it from
  Emulators.
- Hotkeys: Dolphin 2612 and later have their own hotkeys on Android, and the page says where to set them.

## 0.9.10

- Cemu on handhelds with one screen: Pocket Bolts installs Cemu 0.5.2 again. The project it comes from now publishes
  another app, WatermelonU, as its latest version, so Pocket Bolts installed that one, kept showing Cemu as not installed
  and offered Cemu 0.5.2 an update that never finished. That update is no longer offered. The Pocket DS keeps Cemu 0.3.1.

## 0.9.9

- Joey64 0.2.18.1: Set it up for me no longer stops waiting for a reports question this version doesn't ask (its reports
  start on); it turns Send reports off in Joey64's Settings › About and applies its settings, and says so when it can't.
  Where Joey64 takes the device's own controls for a new controller (the Konkr Pocket Advance), its "New controller"
  window gets Player 1 and the setup goes on; if Joey64 still shows nothing Pocket Bolts knows, its settings are applied
  and you are told how to turn its reports off.
- ARMSX2 3.0.5: when Set it up for me reaches its question about copying your data to the new folder, Pocket Bolts steps
  aside and leaves the choice to you (its text says what each answer keeps), then finishes the setup.
- RetroArch no longer resumes a game from its automatic save state at start, and closing a game no longer saves where you
  stopped; the last automatic state stays on disk. After RetroArch was closed by force, that state could bring back an
  older point, and your newer save could then be replaced, even without saving again. Games now open at their title screen with your latest save.
  Where the resume is on (an older setup, or your own RetroArch), an update changes nothing until you answer Setup's
  card: turn it off, or keep it on (then Pocket Bolts leaves it alone).
- With system access, Pocket Bolts asks before it closes RetroArch to change it while RetroArch is open (Set up everything,
  the setup steps, Looks, Filters, Controls, Hotkeys, RetroAchievements, Import and Undo, Move my library and its delete):
  save and close the game first, or close and continue. When RetroArch is not open nothing changes. Without system access,
  pages that change RetroArch through its folder say to close your game first.
- Pocket Bolts no longer freezes for up to a minute when it opens while the SD card is busy: the emulators and folders
  are read in the background, and the Emulators page shows its progress bar until they are.
- Importing a settings file a second time no longer writes over the saves and states you played since the first import.
- Set up everything and Import no longer change whether RetroArch sorts saves and states by game folder where that folder
  already holds files, or where RetroArch keeps them at its default, so saves made before no longer seem gone after setting
  up. An import that brings saves or states uses the sorting they were made with.
- Folders and Set up everything also ask before leaving saves and states that sit beside your games (RetroArch's default
  when a frontend starts the game), and Move my library keeps RetroArch looking there.
- A core setting, remap or shader preset you saved yourself is no longer lost when the setup or Looks runs again.
- Controller profiles: Set up everything, Controls' Save and Import no longer delete RetroArch's shared controller
  profile folder. A profile you saved yourself stays; one for the same controller as Pocket Bolts' is kept as a copy
  (.before-pocketbolts), and missing official profiles are added without replacing the ones there.
- Every file of yours that Pocket Bolts replaces is now kept as a copy (.before-pocketbolts, -2, -3...), and undoing an
  import keeps what you played since as a copy too.
- Small screens: choosing Full backup no longer hides Save settings file, Undo the last import is no longer cut off below
  Load a settings file, and on a rooted device Setup's RetroArch card no longer hides Install nightly. A card's buttons are now
  always stacked, so none can be cut off, and Include sign-ins no longer sits so close to the two choices that its focus
  ring touches them.
- Backup: when Pocket Bolts restarts while the save picker is open (the display size changed, or Android closed it), the
  settings file is still written when you pick where to save it, instead of being left empty; a file that fails part way
  is deleted, not left behind looking like a backup, and an older backup you chose to replace stays whole when the save
  fails before writing anything.
- PPSSPP: without root, a memory stick two or more folders down (for example Saves/PPSSPP on the SD card) is now found, so
  Set it up for me no longer starts over on a PPSSPP already set up, and its settings and sign-in go to the right place.
- Controller navigation: a page opens at its top only when the focus ring is whole too; an open confirm keeps the focus
  (Up and Down scroll a long one, B cancels); B in a section opened from a Setup tile goes back to that tile; at the end of
  a page Down scrolls two thirds of it, so Setup's done cards come into view; on Backup, Right from Save settings file goes
  to Load a settings file; back from Move my library, its panel takes focus again.
- Controls: the hotkey button is named (Start, Select, L1…) instead of "button 108" before any buttons are mapped, and on
  small screens its label goes above Change and Select instead of breaking inside words.
- Set it up for me: the reason a guided setup stopped is now in your language (the emulator's own button names stay as it
  writes them), and the PS3 firmware step no longer says it takes a few minutes.
- Update checks (emulators, RetroArch and the app itself): a check that got no answer no longer counts as checked. Offline it asks
  again a few minutes later instead of an hour later; when GitHub's request limit is used up it waits until the limit resets. An
  emulator whose download source is gone no longer keeps the ones after it from being checked.
- Downloads (RetroArch, cores, filters, emulators, Shizuku, app updates, system files) check free space first, counting what
  installing or unpacking needs: when it would not fit, nothing starts and the error says how much more space is needed.
- Emulators: a line above Set it up for me says it turns on the app's accessibility service and turns it off at the end.
  That now holds when a setup is cancelled while it starts, when the app is closed mid-setup or system access stops:
  the service switches itself off, or the next opening turns it off and says so. A service you turned on yourself stays on.
- Folders: Move my library copies your ROMs, BIOS, saves and states to another SD card or folder,
  checks the copy, and points RetroArch (folders, playlists, history and favourites) at it. It says
  beforehand which apps you set up again with Set it up for me and which you change in the app. The
  old copy stays until you delete it; the delete first compares every file with its copy and waits
  while an app Bolts can check still uses the old folder. Until then, Go back puts everything as it
  was. The copy runs in the background with a notification and resumes after a stop or a restart.
- Folders and Set up everything: before pointing RetroArch at new folders, they ask when RetroArch uses folders you
  chose, or keeps saves and states in its own folder. Each folder is named with where it would go, with its file count
  for saves and states. Keep these leaves them as they are (Backup, BIOS copy and Move then use them); Use the new
  folders changes all four. Your files stay where they are either way, and B changes nothing.
- Controller navigation: a quick second A after opening a section, a step or a page no longer presses the new page's
  first button (Create folders, a BIOS copy, an install); A works again a moment after focus lands there.
- Filters and Looks: on small screens a row with a long value keeps its name; the value goes under it.
- BIOS: without system access the reason shows once, not twice.
- First start: the line about root under the access steps can be reached with the D-pad when the
  button hints cover it.

## 0.9.8

- Controller navigation: pages open at their top when their first control is already in view; after a
  tap, the first D-pad or A press lands on the page's first control; focus moved by the app after a
  run or a page change holds, and gives way as soon as you press a key; the reason under a disabled
  button, and Updates rows without a button, can be reached with the D-pad; on the DMG the last row
  of Setup's tiles is no longer cut; switches have labels for screen readers.
- After scrolling by touch, the D-pad always finds a control again (on Setup it could stop
  responding), and Setup's Done group can be reached with it.
- Start no longer presses the selected control: Android sent it as a confirm press.
- The temporary copy of an app update left in the system's temp folder with Shizuku is removed
  after the update.
- Filters: after a change of power in Systems, applying redoes the filters with the new power's
  picks instead of the old ones. Custom picks stay as you set them.
- Emulators: a standalone installed from its card no longer says "you already had it"; the card shows
  its version, and the In use and Our pick tags say the rest.
- Report on GitHub: a recognized device is named as in About (Konkr Pocket Advance, not ARBOR
  GT78-VN) in the title and the model field; the report keeps the raw brand and model.
- Looks, Fit: whole pixels are worked out on the shape and height each core really draws (NES, Mega Drive,
  Master System, Game Gear, PC Engine, 32X), so the picture is sized as predicted. On the Pocket DMG,
  Master System in Genesis Plus GX now draws at x4; with the crop off, NES gains x4 and SNES, Mega
  Drive, Master System and Game Gear draw at full height, as Master System and Game Gear do on 960x640
  screens. The drawings in Looks follow. Looks applied with an older version keeps its sizes until you
  press Use these looks again.

## 0.9.7

- About opens at its top on small screens in every language, with the slogan in full.
- Applying changed picks (after an app update or a change in Systems) no longer undoes Looks:
  NES, SNES and Mega Drive stay full height with Fit, and the chosen screen shape and menu stay.
  Where it already happened, Setup shows Looks as a step again, with your choices, so one Apply
  puts them back.

## 0.9.6

- About: when Check for updates finds a new version, focus goes to Update instead of Report on
  GitHub. Organize ROMs: back from the folder picker, focus returns to One folder.
- With system access, the in-app update installs through the shell, with no "Install unknown apps"
  step. On Android 11 the first press of Update used to close Pocket Bolts without installing.
- Guided setups no longer risk turning off another app's accessibility service (such as the one
  behind the AYANEO button): Pocket Bolts adds and removes only its own, also when a setup is
  cancelled, and changes nothing if it cannot read the list.
- Organize ROMs: when files fail, the result is a warning that names up to three of them instead of
  a green "Done". Undoing a copy now says the copies were removed and the originals were not touched.
- Updating the app from inside it: with system access Pocket Bolts gets the permission it needs to
  open again by itself. Without it, the screen now says to open it again when the install is done,
  instead of promising it reopens.
- Restore my config and undoing an import, when retroarch.cfg is gone, give the file back to
  RetroArch so it can read it.
- Controls shows the hotkey button and the confirm button you saved, and keeps them when you map
  the pad again and save. It used to show Select and bottom confirms, and Save wrote them back.
- Organize ROMs: after a move, copy or undo, focus goes to Look for games and the result shows in
  full, instead of focus jumping to the top of the page with the result off screen.
- About shows Pocket Bolts' place in Pocket Hardware, with buttons to Pocket Nuts and Pocket Hinge, and
  says it is an unofficial community tool, not affiliated with or endorsed by AYANEO or Konkr.
- PPSSPP and Azahar (Azahar RF too) get your hotkeys for quit, save state and load state, with the
  hotkey button you chose in Controls, when Pocket Bolts applies their settings.
- The original AYANEO Pocket Micro is recognized and gets picks made for it. Not tested on a unit yet.
- **Report on GitHub** (About, and the first start on a device Pocket Bolts does not know) opens a
  GitHub issue with your model, the app version and the device report already filled in. Issues are
  public; the report never holds your sign-in, and the names of your files and folders in its last
  error are replaced by "…" (in shared and saved reports too). A report too long for the link goes
  to the clipboard to paste. Without a browser the button is hidden and Share a report works as before.

## 0.9.5

- The D-pad focus is easier to follow. The focus glow no longer runs into the next button or chip,
  which now sit a little further apart. A focused chip that is not selected no longer looks filled
  like the selected one. Moving between a confirm's buttons, or to a card's first button, keeps the
  question or the card's title on screen. On a system you turned off, the focus glow is no longer
  faded with its dimmed choices, and its Set up switch stays on screen when you turn it off.
  On small screens, the D-pad now reaches the steps and the recommended settings under an
  emulator's buttons.
- New systems: DOS (DOSBox Pure) and ScummVM. Both play with the controller or a mouse; DOSBox Pure
  is set to take both. Each system's page says how its games must look: a .zip (or .dosz) per DOS
  game, and a folder with a .scummvm file per ScummVM game. The Organizer moves them into ROMs/dos
  and ROMs/scummvm. If you set up before, "Our picks changed" on Setup lists DOS, and **Apply new
  picks** installs it and makes its games folder.
- ScummVM is off until you turn it on in Systems and cores: with its engine data and themes it is
  about a 120 MB download. Once on, the setup installs its core and that data, as RetroArch's Core
  System Files Downloader would; without the data most ScummVM games stop at start.
- Fixed: a system you turned off in Systems and cores no longer gets a core installed because ES-DE
  was set to open that core for it.
- Joey64 can be installed as another Nintendo 64 emulator, from its GitHub releases (the download is
  checked against the release's SHA-256). RetroArch stays the Nintendo 64 pick on every handheld.
  **Set it up for me** picks its ROMs folder (it needs N64 games in it) and a Joey64 data folder,
  skips the import and RetroAchievements and turns down reports; Bolts then hides its touch controls
  and its new-controller question, through the settings copy Joey64 keeps in that folder (no root
  needed). ES-DE gets a "Joey64 (Standalone)" choice for Nintendo 64.
- GitHub downloads of emulators are checked against the SHA-256 the release publishes, when it has one.
- Azahar RF can be installed as another Nintendo 3DS emulator on handhelds with an Adreno GPU (Snapdragon),
  from its GitHub releases (stable builds only, checked against the release's SHA-256). Official Azahar stays the
  3DS pick. It gets its own AzaharRF folder, so it never shares settings or saves with Azahar; **Set it up for
  me**, the recommended settings and ES-DE's "Azahar RF (Standalone)" choice work as for Azahar.

## 0.9.4

- Fixed: Eden's **Set it up for me** named the PS3 firmware and waited five minutes after the Switch
  firmware was already installed. It now goes on when the install ends, and says so if Eden does not
  accept the firmware zip.
- Fixed: ARMSX3's **Set it up for me** could wait fifteen minutes when the PS3 firmware could not be
  installed because the emulator did not start on this device. It now stops right away.
- Fixed: the screen stays on while cores install and while **Set it up for me** runs, so the device no
  longer sleeps in the middle of a long step. If Eden or ARMSX3 closes while its firmware
  installs, the setup stops and says so instead of waiting to the end.
- Fixed: SeedlessDS 1.0.4 shows its touch buttons over the game even with a controller. **Set it up
  for me** now turns them off, and the steps on its card say how. If you set it up before, run it
  again or follow the steps.
- Fixed: on Android 11 to 12L, ARMSX3 1.9.2 and later installed as the build for older processors.
  Bolts now picks the one for the device's processor again.
- Fixed: without system access, **Install** and **Update** on an emulator's card downloaded the whole
  app before failing, and left the file behind. They are now disabled with the reason above them, a
  failed install leaves nothing, and files left by earlier versions are removed.
- Fixed: **GPU drivers** named a driver for ARMSX1 that its list does not have. It now says the system
  driver. The tile says so too when none of the installed emulators has a driver to fetch.
- Fixed: **GPU drivers** sent ARMSX2 and ARMSX3 users to a menu that those apps hide until Vulkan is
  chosen. The card now says so, and names the whole path in the emulator's own language.
- Fixed: on a small screen the D-pad could not reach the end of **GPU drivers**.
- Fixed: opening another system, **Updates** or **GPU drivers** on Emulators could show it from the
  middle. It now starts at the top.
- Fixed: **Next: set up …** on Setup opens that emulator's card, not the system last open on Emulators.

## 0.9.3

- **Find duplicates** on Folders: finds exact copies of a game in the ROMs folder (the same file,
  a zip and the loose file, two CHDs of the same disc). You choose which copy stays; a copy with a
  save stays by default. The others go to a holding folder that **Put them back** undoes, or are
  deleted straight away after a question.
- **One version per game** in Find duplicates: keeps one release of each cartridge game Bolts
  recognizes (American, then European, then Japanese; the latest revision; retail before beta or
  demo) and offers the other regions to the holding folder. A release with a save keeps the game whole.
- **GPU drivers** on Emulators: the driver that suits this handheld's GPU for each emulator that
  downloads drivers itself, and where its menu is. Bolts downloads none.
- **Edit hotkeys** on Controls: every hotkey can go on the button you choose, plus 11 more RetroArch
  actions (fast-forward while held, slow motion, pause, state slots, screenshot, mute, shaders, discs,
  reset). A taken button swaps; the menu always keeps one.
- Controls now says that the Gambatte core (Game Boy) fast-forwards on its own while R2 is held.
- **Rename games** on Folders: cartridge games in the ROMs folder get their database names (No-Intro,
  recognized by checksum), and their RetroArch saves, states, settings, playlists and box art, DS
  saves beside the game and ES-DE's entries follow. **Put the old names back** undoes it.
- Fixed: **Share a report** no longer jumps straight into Bluetooth on handhelds where it is the
  only app to share to; with fewer than two, it offers Copy and Save as a file instead.

## 0.9.2

- **Restore my settings** on an emulator's card: before its first change to a standalone
  emulator's settings, Bolts keeps the files as they were. The button puts them all back (the
  emulator closes first) and shows while a copy is kept. If you are signed in to
  RetroAchievements in Bolts, the emulator is signed in again after the restore. Emulators that
  Bolts changed before this version have no kept copy; Bolts keeps one from its next change.
- **Clearer screens**: brighter edges on chips and outlined buttons; states no longer in the
  accent colour ("In use" green with a check, "Our pick" with a star, "Changed by you" with a
  pencil, a white dot for a newer version); every warning shows its warning icon; a selected chip
  always shows its check; the hint bar keeps the space between its items and shows that B cancels
  while a question is open.
- **Focus lands on the main control** when a page opens, however you get there (L1/R1, the side
  rail, or while the page is still loading): Start in Controls, Create folders in Folders, the
  open system in Emulators, Apply again in Achievements, Look again in BIOS. Focus stays on Apply
  after Apply or Restore.
- **Fixed**: the D-pad could not reach the last rows of the BIOS page or the last hotkey lines in
  Controls on small screens.
- **Fixed**: back from Systems and cores, Emulators opened on PlayStation instead of the system
  that was open; on near-square screens an emulator's name could break in the middle next to its
  tags; the last line of a page could sit on the hint bar.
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
