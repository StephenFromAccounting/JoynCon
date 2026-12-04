# Changelog

Maintained by **Josiah Ball** (GitHub: [StephenFromAccounting](https://github.com/StephenFromAccounting)), a free hobby project.

All changes in Josiah's fork of [JoynCon](https://github.com/easton57/JoynCon) by Easton Seidel.
Newest first. Branches: `main` (newest, all-in-one), `joycon-only` (root + Shizuku, Joy-Cons only), `no-root` (Shizuku only),
`root-overhaul` (root7 and earlier), all built on the upstream tag `v0.1.0`.
The full debugging and build log is in [WORKLOG.md](WORKLOG.md).

Legend: **Added** = new feature · **Changed** = works differently · **Fixed** = bug fix · **Removed**

---

## How JoynCon works (the process)

1. Android sees each Joy-Con as its own controller. JoynCon opens both Joy-Cons' input nodes (`/dev/input/eventX`)
   and **grabs** them, so games stop seeing two half-controllers.
2. It creates one **virtual controller** with `/dev/uinput` and gives it a real controller's identity (Xbox, PS4,
   Switch Pro…), so Android loads that controller's button layout and every game understands it.
3. Every button and stick from either Joy-Con is translated and sent out on the virtual controller.
4. Only one of these can open those files, so JoynCon needs one of two **engines**:
   - **Root** (Magisk / KernelSU): the engine runs as its own root process. No Shizuku, no bridge.
   - **Shizuku** (no root): the engine runs inside Shizuku's "bridge" process, which has the shell user's
     `input` and `uhid` groups. Without root that's the only way in, so the bridge is used then.
5. A foreground service with a **persistent notification** keeps it all alive while a game is open.

---

## 0.5.0-joycon — 5 Dec 2026 (branch `main`) — WRITTEN, NOT TESTED

> ⚠️ **Untested.** This version was written up but has not been compiled or run on a phone yet.
> Build it, try it, and expect fixes. Everything below is what the code is meant to do.

### Changed
- **Menu cut from 8 screens to 6:** JoynCon (home), Test, Setup, Diagnostics, Changelog, About & licences.
  - **Test** = Controller test + Gyro & NFC, as two tabs.
  - **Diagnostics** = self-test, spoof profile, game controllers and kernel codes, plus the Verbose console as a tab.
  - **Setup** = Engine, Keep running and Appearance.
- **One Engine card** for all three ways in: **1 · Root**, **2 · Shizuku (no root)**, **3 · Accessibility (fallback)**.
  Auto still picks Root if the phone has it, otherwise Shizuku. Accessibility is the last resort (buttons only).
- The **"*" button on the home screen is now an accessibility icon** (the person figure). It opens the accessibility fallback.
- **Keep alive** is one button: turns off battery optimisation, then adds JoynCon to the Doze whitelist through root / Shizuku.
- **Guide button** (Home or Capture) is chosen only in the Buttons list (row "Guide"); the second picker above it is gone.
- Xbox One profile renamed **Xbox One S (XInput)** (045e:02ea, Model 1708 USB layout).

### Removed
- **All 14 colour themes.** One **Greyscale** theme is left: black, white and greys, with Dark / Light / Follow phone.
- **SL / SR** (the rail buttons on the inner side of each Joy-Con) are no longer mapped or offered in the lists.
  ZL / ZR stay: they are the triggers (LT / RT, L2 / R2).
- **PlayStation 3** and **Wii U Pro** profiles. A saved PS3 choice moves to PS4, Wii U Pro to Switch Pro.
  Profiles left: PS4, PS5, Xbox One S, Xbox 360, Switch Pro, DirectInput, Emulator.

### Added
- **About & licences** screen: everyone on the project and every licence used.
- Version 0.5.0-joycon (versionCode 10). Built on top of upstream's Apache-2.0 licence commit.

---

## 0.4.1-joycon — 3 Dec 2026 (branch `joycon-only`)

### Fixed
- **Root engine on the A51**: the app no longer runs `su` while it starts in the background (boot, Shizuku provider), where
  Magisk can't show its prompt and can record a denial, leaving the app stuck on Shizuku. Root is checked when JoynCon is on
  screen.

### Added
- Setup > Engine: **Request root** button (shows the Magisk prompt, says exactly what to switch on if denied).
- Build script: on a Magisk phone it grants JoynCon root through adb right after installing and prints the result.
- Version 0.4.1-joycon (versionCode 9).

---

## 0.4.0-joycon — 3 Dec 2026 (branch `joycon-only`)

### Fixed
- **Why the gyro didn't work:** Android only gives a controller a gyro when its key layout file (.kl) has `sensor` lines.
  The PS5 (054c:0ce6) and PS3 (054c:0268 v8111) layouts have them; the Joy-Con and Switch Pro layouts don't, so the
  Joy-Cons themselves and most profiles got no sensor.
- **3D gyro display now reads the engine directly**: the engine reads BOTH Joy-Cons' motion nodes (the merged one through
  its own reader, the other with plain non-exclusive reads) and streams them to the app on 127.0.0.1:47011, ~100 times a
  second, in m/s² and rad/s. Works with root and Shizuku, and no longer pauses the merged controller's gyro.

### Added
- **Problems with gyro?** (Gyro & NFC): a live console with both Joy-Cons' accel / gyro / raw values, stream rate, which one
  feeds the merged controller, a **Full report** (kernel motion nodes, what Android made of the virtual controller and
  its layout file, custom layouts installed) and **Copy**.
- **Fix gyro for games (root)**: writes a version-specific copy of the current profile's layout with the six sensor lines
  into /data/system/devices/keylayout (it wins over the system file, buttons unchanged) and restarts the merge so Android
  reloads it. **Undo** removes them. On Shizuku: use the PS5 or PS3 profile for game gyro.
- Engine status reports the virtual controller's vendor:product:version (`padId`).
- Version 0.4.0-joycon (versionCode 8), Shizuku bridge version 23.

---

## 0.3.4-joycon — 3 Dec 2026 (branch `joycon-only`)

### Changed
- **3D models are locked in place**: each one only turns about its own centre. No perspective shift, fixed size that fits
  every angle, so they never slide, grow or leave their box. Square frame.
- The **3D gyro display** is now on the **Gyro & NFC** screen too (under the gyro setting), as well as on Controller test.
- Version 0.3.4-joycon (versionCode 7).

---

## 0.3.3-joycon — 3 Dec 2026 (branch `joycon-only`)

### Added
- **3D Joy-Cons** on the Controller test screen: a left and a right Joy-Con model, each turned by **its own** Joy-Con's
  gyro and accelerometer, so they move independently.
  - Built in code from Nintendo's measurements: 102 mm tall × 35.9 mm wide, 13.9 mm body thickness (28.4 mm is only with
    the stick). The rail side is straight, the outer corners rounded, there's a stick ring on the front, and a pixel-font
    **L** / **R** in the bottom outer corner.
  - Two looks: **8-bit** (rendered small and scaled up with hard pixels, 4-level shading) or **Outline** (lines only).
  - Motion: gyro integration with a light accelerometer correction so it doesn't drift off level. **Recentre** points them
    straight and makes your current grip count as level. X / Y / Z flip buttons if a twist turns the wrong way.
  - "Each on its own" (on by default) pauses the merged controller's gyro while the screen is open, so Android hands both
    Joy-Cons' motion sensors to the app; your gyro setting comes back when you leave.
- Version 0.3.3-joycon (versionCode 6).

---

## 0.3.2-joycon — 3 Dec 2026 (branch `joycon-only`)

### Added
- **Controller test** screen (menu): a full test suite on a picture of the Joy-Cons in the grip (front and top view).
  - Every control has a barrier around it: grey = not tested yet, highlighted = held now, green = has worked.
  - Pressing a button puts a ⚫ on it: A, B, X, Y, L, R, ZL, ZR, −, +, Home, Capture, the D-pad and both stick clicks.
  - Both sticks always show a ⚫ centred in the stick circle that moves with the stick's live data.
  - **Gyro test**: ⚫ in a circle moves as you twist the Joy-Cons, read from the merged controller like a game would.
  - **NFC test**: hold an amiibo / tag on the right stick; passes when its ID is read (root).
  - "Tested x / 20", the list of controls not tested yet, live stick / trigger / gyro numbers, and Reset.
  - It reads what Android receives (Joy-Cons → engine → virtual controller → Android), and keeps those events while
    it's open, so B or − can't throw you out of the screen.
- Version 0.3.2-joycon (versionCode 5).

---

## 0.3.1-joycon — 3 Dec 2026 (branch `joycon-only`)

### Added
- **Amiibo reader (root, experimental):** Gyro & NFC > *Read amiibo*. After the tag is found it reads the whole NTAG215
  (540 bytes) from the right Joy-Con: the NFC chip sends it in two parts, then reports "read finished". It shows:
  - the amiibo's **name**, character, game series, amiibo series and type (figure / card / yarn / band);
  - the 16-digit **amiibo ID** (bytes 84-91 of the tag, which aren't encrypted) and the tag's UID.
- **Save .bin**: keeps a 540-byte backup in Downloads/JoynCon/amiibo/ (the usual amiibo backup format).
- Names come from the AmiiboAPI database published on GitHub (N3evin/AmiiboAPI), downloaded once and kept on the phone.
  amiiboapi.com itself is not used: its docs page currently shows unrelated spam, so it looks like the domain changed hands.
  This is why the app now asks for internet access; nothing else goes online.

### Changed
- Shizuku bridge version 22 (NFC call takes a "read the whole tag" flag). Version 0.3.1-joycon (versionCode 4).
- **App ID is now `com.joyncon.ts_jconly`**, so the Joy-Con edition installs next to older JoynCon builds instead of
  replacing them. Shizuku asks for permission again once; the bridge also stops an older JoynCon bridge that
  could still be holding the Joy-Cons.

### Not yet
- Writing to tags or decrypting amiibo data: not planned (no Nintendo keys are used or shipped).

---

## 0.3.0-joycon — 3 Dec 2026 (branch `joycon-only`)

Joy-Con-only edition: both engines in one app, built for a rooted Galaxy A51 (crDroid) and a stock Galaxy S22 Ultra.

### Added
- **Both engines, one app.** Setup > Engine: *Auto* (root if the phone has it, otherwise Shizuku), *Root only* or
  *Shizuku only*. Root runs the native engine as its own root process with no Shizuku and no bridge; Shizuku keeps the
  bridge because without root nothing else can reach the Joy-Cons. Starting one engine always stops the other.
- **Persistent notification / Keep running** (on by default): the service starts when the app opens, after a reboot and
  after an update, stays running with an ongoing notification (Connect / Disconnect and Quit buttons), and Android
  restarts it if it's killed. A 5 s watchdog restarts the merge if the root daemon or the Shizuku bridge dies.
  Connect is remembered, so after a reboot it merges again as soon as both Joy-Cons connect.
- **Battery**: "Turn off battery optimisation" button, and "Whitelist from Doze" which uses root or Shizuku to run
  `cmd deviceidle whitelist +` and allow background running (run automatically when the service starts). Samsung
  "Never sleeping apps" steps on the card.
- **Gyro / motion controls (Gyro & NFC screen):** the chosen Joy-Con's motion sensor (right by default, or left, or off)
  is grabbed and passed through on a second virtual device with the same identity and `phys` as the virtual controller,
  so Android attaches it to the merged controller as its gyroscope and accelerometer (Android joins input nodes whose
  bus, vendor, product, version, unique ID and location all match). Same ranges and resolution as the Joy-Con, so values
  come out in rad/s and m/s². Live gyro readout on the screen, read back exactly the way a game would.
- **NFC (experimental, root):** "Scan tag" reads the UID and tag type of an amiibo / NFC tag on the right Joy-Con. It talks
  to the Joy-Con's raw HID channel (`/dev/hidraw`), switches the Joy-Con to NFC/IR report mode (0x31), starts the NFC
  chip, polls for a tag, then always puts the Joy-Con back to normal (report mode 0x30, NFC chip off). Runs in its own
  root process so the merge keeps going. Shizuku can't open hidraw, so on the S22 it explains that it needs root.
- **Changelog screen** in the app (this file) and a "How JoynCon works" section.
- Diagnostics now show the gyro (IMU) nodes and `/dev/hidraw` access, for both engines.

### Changed
- Joy-Con-only: the app, notification and drawer are about Joy-Cons; nothing generic was added.
- The Connect button means "merge whenever both Joy-Cons are there" (the service itself stays on for keep-alive).
- Guided setup capture lock now stays on under root while setup is open (it used to lift after 10 s).
- The accessibility bridge is moved to the bottom of Setup as a fallback only.
- Version 0.3.0-joycon (versionCode 3), Shizuku bridge version 21.

### Not yet
- Gyro axis directions are passed through as the Joy-Con reports them; if a game's aim is mirrored, an invert option comes next.
- Switch 2 Joy-Cons: not started (next discussion).

---

## 0.2.0-noroot — 3 Dec 2026 (branch `no-root`)

Root-free edition for phones without root (e.g. Galaxy S22 Ultra). Merging runs only through Shizuku.

### Removed
- Root mode entirely: RootMain, RootLauncher, RootShell, RootState, the ROOT/SHIZUKU engine switch, Magisk prompts and the Root section.

### Added
- **Diagnostics** (Setup): runs inside the Shizuku bridge as shell and reports uid/groups (`uhid`, `input`), SELinux context and mode,
  `/dev/uinput` owner/label and an open test, `/dev/input` access, which Joy-Con driver the kernel uses (hid-nintendo vs generic HID),
  every input device the kernel sees, and the live engine status. One tap to copy.
- **Bridge log** in the console (the bridge runs as shell, so it can read and clear the merge engine's log; the app alone can't).
- **Guided-setup controller lock over Shizuku**: the bridge lifts it by itself 10 s after the app stops refreshing it.
- PS5 layout check (`/proc/config.gz`) now done inside the bridge.
- Step-by-step "How to start Shizuku (no root)" card.

### Changed
- **Connect** explains each failure: Shizuku missing / not running / no permission (opens the right screen), bridge not starting,
  Joy-Cons not paired, or the merge error from the engine.
- The bridge is a **Shizuku daemon**: the merge keeps running when Samsung freezes or kills JoynCon in the background, the app
  re-attaches to it when reopened, and the merge service rebinds every 5 s if the bridge dies.
- Status from the engine clears an old error once a Joy-Con is grabbed; a blank engine detail clears "Last error".
- Version 0.2.0-noroot (versionCode 2), bridge version 20 so Shizuku replaces any older running bridge.

---

## 0.1.0-root7 — 3 Dec 2026

### Added
- **Ordered Buttons list:** 22 numbered rows in standard order: A, B, X, Y, Back / View, Guide, Start / Menu, LS, RS,
  LB, RB, D-pad ×4, Share / Misc, the four fixed stick axes, LT, RT. Each row shows the Joy-Con button that
  presses it; tap to choose another. Choosing a button that's already used **swaps** the two.
- Rows show the chosen controller's own names too (e.g. `1. A · Cross`, `10. LB (left bumper) · L1`, `21. LT · ZL`).
- **Guide button per profile:** pick Home or Capture as the Xbox / PS / Home button; each profile remembers its own choice.
- **New profiles**, checked against AOSP key layouts and host-tested:
  - **Nintendo Switch Pro Controller** — 057e:2009, Vendor_057e_Product_2009.kl, digital ZL/ZR. On this layout slot 16 is the Android Home key.
  - **Wii U Pro Controller** — 057e:0330, Bluetooth; AOSP has no layout file, so Android uses Generic.kl.
  - **PlayStation 3 (DualShock 3)** — 054c:0268 v0x8111, Vendor_054c_Product_0268_Version_8111.kl.
- **Spoof profile card** on Connection: device name, vendor:product IDs, version, bus and the layout file Android loads.
- **Setup screen** (menu, under Connection): Wireless ADB (via Shizuku) accessibility bridge, with Root at the bottom.
- **Themes screen**: Dark mode and Follow phone switches at the top, every theme listed with its colours.
- **PlayStation themes** (light + dark): PS1, PS2, PS3, PS4, PS5, each with its own colours and corner style.
- `README.md` rewritten as a full app guide; this `CHANGELOG.md`.

### Changed
- Output names use Xbox wording: LB / RB, LT / RT, Back / View, Start / Menu, Guide, Share / Misc, LS / RS.
- Joy-Con button names: **ZL (left trigger)**, **ZR (right trigger)**, L (bumper), R (bumper).
- The Buttons list is **blanked until the merge is active** ("Merge not active").
- Profile drop-down has a divider and spacing between every profile.
- Connection is a single page (no tabs); themes moved off the side menu.
- "Reset to default" is now **Reset buttons** and keeps the profile and Guide choices.

### Removed
- The Capture = Guide tick box (replaced by the per-profile Guide picker; the old setting is the default for profiles never set).
- "Detected but not yet mapped" list (detected codes now appear in every row's button choices).

---

## 0.1.0-root6 — 3 Dec 2026

### Added
- **Xbox One (XInput)** profile — 045e:02ea, Vendor_045e_Product_02ea.kl.
- **DirectInput** profile — Logitech Dual Action 046d:c216, Vendor_046d_Product_c216.kl (no Guide, digital triggers, Select = Android Back).
- **Controller lock while mapping:** during guided setup the merged controller sends nothing to Android, so Back / Home can't
  close the app. Held buttons are released first. Lifts on Save / Cancel / Back / leaving the app, or after 2 minutes on its own. Root mode only.
- **Capture = Steam / Guide** tick box (Home and Capture swap).
- **Top-right indicator on every screen:** ROOT / SHIZUKU + engine light + merge light, or "Merge inactive" + merge light.
- **Friendly button names:** BTN_START → START, BTN_MODE → HOME, BTN_Z → CAPTURE, BTN_SOUTH/EAST/NORTH/WEST → B/A/X/Y, etc.
- **Themes:** Steam, Xbox One, Xbox 360 (light + dark).

### Changed
- **Sticks are fixed:** left stick = left stick, right stick = right stick. Removed from guided setup (now 18 steps),
  the mapping list and every drop-down. Any saved stick mapping, including an accidental left/right swap, is replaced automatically.
- Mapping status box: Left Joy-Con, Right Joy-Con, *Merge active — as <profile>* (Root / Shizuku moved to the top-right indicator).
- Root is checked once at launch, then refreshed every 3 s only while root works.

---

## 0.1.0-root5 — 2 Dec 2026

### Added
- **Light and dark version of every theme**; Mode: Dark / Light / Follow phone (default Dark).
- Status and navigation bar icons switch with the mode.
- Build script saves the APK to `Documents\JoynCon\export`.

### Changed
- Dark mode = white text everywhere; light mode = dark (#1A1A1A) text everywhere, including on buttons.
- Contrast audit of all variants (buttons ≥ 4.7:1, text ≥ 15:1, icons ≥ 4.4:1).

### Fixed
- Text outside cards (menu icon, screen title) could render **black on dark themes**: the window background had no default
  content colour after switching to a plain Box for Mica. Present since root3.
- Metro12 dark red highlight was 3.7:1 contrast; now #FF6A4D (6.2:1).

---

## 0.1.0-root4 — 2 Dec 2026

### Added
- **Controller profiles** drop-down: **Xbox 360 (XInput)** 045e:028e, **PS4 (DualShock 4)** 054c:09cc v8111,
  **PS5 (DualSense)** 054c:0ce6 (root mode reads `/proc/config.gz` and picks the normal or fallback layout), **Emulator** (Generic.kl).
  Every profile host-tested against its AOSP layout file. Changing profile rebuilds the virtual gamepad live.
- **Home = Guide / Steam / PS button** in every profile.
- **Connection** screen with tabs: Identifier, Root, Wireless ADB (via Shizuku) accessibility bridge.
- **Themes:** Metro12 (Windows 8, square — new default), Metro21 (Windows 11, Mica), OLED Black, Hyrule (Zelda).
- **State icons:** Bluetooth on/off for Joy-Cons, shield for root, ADB for Shizuku, gamepad for merge.

### Changed
- Identifier lists **game controllers only** (no keyboards, mice or sensors).
- Button fills use deeper shades so white text is readable (neon on white was 1.9–2.1:1).
- Menu: Mapping, Connection, Verbose console, Theme.

---

## 0.1.0-root3 — 2 Dec 2026

### Added
- **New interface:** slide-out ☰ menu, transparent top bar, Mapping as the home screen.
- **Mapping:** status checklist with lights, **ROOT / SHIZUKU** engine button, Connect / Disconnect, **\*** accessibility-bridge popup.
- Screens: Root, Shizuku, Bridge, Device identifier, **Verbose console** (root log / status / logcat, auto-refresh, copy, clear).
- **Themes:** Switch Neon (blue / red) and Switch Splat (green / pink).
- **Root-denied handling:** root checked at launch, clear Magisk instructions, **Open Magisk** button.
- One shared, long-lived `su` shell (`RootShell`), so Magisk asks once per session.

### Changed
- Starting one engine always stops the other, so root and Shizuku never fight over the Joy-Cons.
- Switching theme only recolours (no activity restart; nothing on screen is lost).

### Removed
- Old Status / Remap / Setup tabs (every function moved to the new screens).

---

## 0.1.0-root2 — 2 Dec 2026

### Added
- **Guided setup:** press each control when asked, with a picture of both Joy-Cons highlighting where it is;
  Back / Skip / Cancel; summary flags controls used twice.
- **Live mapping reload** in root mode (about 150 ms after saving).
- Raw-input capture in the native engine (`lastRaw` in the status JSON) for the configurator.

### Fixed
- **Right stick didn't work:** triggers were on ABS_Z / ABS_RZ, which Android, SDL and Steam Link read as the right stick,
  and the real right stick was on RX / RY. New Android axis layout: right stick → Z / RZ, ZL → BRAKE, ZR → GAS.

---

## 0.1.0-root — 2 Dec 2026

### Added
- **Root mode (no Shizuku):** `RootMain` started through `su` + `app_process`, running the same native merge engine as uid 0.
  PID, log and status in `/data/local/tmp`. Start / Stop / Show root log.
- Native engine logs each unmapped raw code once (`logcat -s joyncon_native`).

### Fixed
- **Reconnect bridge did nothing** after a bridge crash at startup (`bindRequested` stuck); now retries after 5 s.
- Native errors (grab / uinput / permission) were reported but dropped by the app; now shown as **Last error**.
- ProGuard keep rules cover both package names plus `root.**`.
- `jniLibs.useLegacyPackaging = true` so the native library is on disk for `app_process`.
- Status screen scrolls.

### Upstream bug found (not in this fork)
- The published release APK (upstream commit `6f0ef22`) can't start its Shizuku service:
  `proguard-rules.pro` keeps `dev.eastonseidel.joyncon.shizuku.**`, but the classes are in `com.eastonseidel.joyncon.shizuku`,
  so R8 removes the constructor Shizuku needs (`InstantiationException` in logcat). Tag `v0.1.0` has the correct rule;
  this fork is built from it as a debug build.

---

## 0.1.0 — 30 Sep 2026 (upstream, Easton Seidel)

The original JoynCon: merges two Joy-Cons into one `/dev/uinput` gamepad through a Shizuku user service
(evdev read + `EVIOCGRAB`), with a buttons-only accessibility fallback, passthrough when only one Joy-Con is
connected, a remap screen and DataStore-saved mappings.
