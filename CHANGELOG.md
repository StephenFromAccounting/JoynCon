# Changelog

All changes in the **root-overhaul** fork of [JoynCon](https://github.com/easton57/JoynCon) by Easton Seidel.
Newest first. Each version is one commit on the `root-overhaul` branch, built on the upstream tag `v0.1.0`.
The full debugging and build log is in [WORKLOG.md](WORKLOG.md).

Legend: **Added** = new feature · **Changed** = works differently · **Fixed** = bug fix · **Removed**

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
