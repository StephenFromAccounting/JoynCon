# JoynCon on Samsung A51 (crDroid, Magisk): full work log

Date: 2–3 December 2026 (Perth time)
Device: Samsung Galaxy A51, crDroid, rooted with Magisk, Shizuku (official moe.shizuku.privileged.api)
Controllers: original Joy-Con (L) + Joy-Con (R) over Bluetooth
PC: "orgb" (Windows), adb from Documents\scrcpy-win64-v4.1
App: JoynCon by Easton Seidel, https://github.com/easton57/JoynCon (package com.eastonseidel.joyncon)

---

## 1. Symptoms

- JoynCon Status: "Bridge: not connected", "Joy-Con (L/R): connected, not yet grabbed",
  "Mode: both connected, waiting on Shizuku bridge". Never changed.
- "JoynCon Button Fallback" accessibility service was greyed out: "Controlled by restricted setting".

## 2. Phone-side checks (all of these turned out NOT to be the cause)

| Check | Result |
|---|---|
| Restricted setting on accessibility | Fixed: App info > ⋮ > Allow restricted settings (later `appops set ... ACCESS_RESTRICTED_SETTINGS allow`) |
| /dev/uinput permissions | `crw-rw---- uhid:uhid`, so shell (uid 2000) could not write it (`su 2000 -c test -w` printed `blocked`) |
| Temporary fixes tried | `chmod 666 /dev/uinput`, `setenforce 0` (permissive). Both undone by a reboot |
| Shizuku | Switched from wireless-debugging mode to root mode; `shizuku_server` confirmed running as root (pid 31377) |
| Logging | Was effectively off: `persist.logd.size=65536` (64 KB) and `persist.log.tag=Settings` (invalid level). Fixed with `setprop persist.log.tag V`, `setprop persist.logd.size 4194304`, `logcat -G 4M` |
| Hidden API policy | `settings put global hidden_api_policy 1` (for the accessibility fallback injector) |

## 3. Root cause #1: broken release APK (found in logcat)

```
ShizukuServiceStarter: unable to start service com.eastonseidel.joyncon/...UInputBridgeService
java.lang.InstantiationException: ...UInputBridgeService cannot be instantiated
com.eastonseidel.joyncon:bridge: System.exit called, status: 1
```

Cause, read from the source: the release build shrinks code (`isMinifyEnabled = true`), and the
latest commit's `app/proguard-rules.pro` keeps `dev.eastonseidel.joyncon.shizuku.**`, but the class
lives in `com.eastonseidel.joyncon.shizuku`. R8 stripped the no-arg constructor that Shizuku needs.

- v0.1.0 tag (commit b0987d5, 30 Sep) has the CORRECT rule.
- Latest main (commit 6f0ef22, 26 Oct, "initial release") has the WRONG rule; the published APK was built from it.
- Bug report drafted for the developer (eastonseidel@proton.me).

Fix: built v0.1.0 ourselves on the orgb as a debug build (no shrinking).

## 4. Build environment set up on the orgb

- `winget install Microsoft.OpenJDK.21 Git.Git`
- Android command-line tools → `C:\Android` (bootstrap 11076708, then `cmdline-tools;latest`)
- SDK packages: `platform-tools`, `platforms;android-37`, `build-tools;37.0.0`, `ndk;30.0.16138531`, `cmake;3.22.1`
- Source: `Documents\JoynCon`, checked out at tag `v0.1.0`
- Build: `gradlew.bat assembleDebug`
- Install: `adb install -r` with the scrcpy adb

## 5. Code overhaul, round 1 (commit 8918723)

1. **Root mode (no Shizuku)**: new `root/RootMain.kt`, started through
   `su -c "CLASSPATH=<apk> app_process -Djava.library.path=<libdir> /system/bin com.eastonseidel.joyncon.root.RootMain <mapping.json>"`.
   Runs the same native merge engine as root. Status screen got "Start root merge", "Stop root" and "Show root log".
   Log: `/data/local/tmp/joyncon_root.log`, PID: `/data/local/tmp/joyncon_root.pid`.
2. **Reconnect bug**: `BridgeClient.bind()` set `bindRequested=true` and only cleared it on a clean disconnect.
   A bridge that crashed at startup left it stuck, so "Reconnect bridge" did nothing. Now it retries after 5 s.
3. **Hidden errors**: native failures (grab/uinput/permission) were reported in `detail` but dropped by the app. Now shown as "Last error".
4. **Unmapped-code logging**: native logs each unmapped raw code once (`logcat -s joyncon_native`, "UNMAPPED ...").
5. ProGuard keep rules cover both package names plus `root.**`.
6. `jniLibs.useLegacyPackaging = true` so the native lib is on disk for app_process.
7. Status screen scrolls.

**Result on the phone:** `uid=0`, `uinputWritable=true`, `evdevReadable=true`, `startMerge=true`, both Joy-Cons
`"grabbed":true`, `"uinputActive":true`, no errors. The merge works.

Raw codes reported (hid-nintendo driver):
- LEFT: BTN_Z(309) BTN_TL(310) BTN_TL2(312) BTN_SELECT(314) BTN_THUMBL(317) BTN_DPAD_UP/DOWN/LEFT/RIGHT(544-547) ABS_X(0) ABS_Y(1)
- RIGHT: BTN_SOUTH(304) BTN_EAST(305) BTN_NORTH(307) BTN_WEST(308) BTN_TR(311) BTN_TR2(313) BTN_START(315) BTN_MODE(316) BTN_THUMBR(318) ABS_RX(3) ABS_RY(4)
- No SL/SR codes are exposed by this driver.

## 6. Root cause #2: right stick not working (commit 17283bd)

The virtual gamepad put the **triggers (ZL/ZR) on ABS_Z/ABS_RZ** and the **right stick on ABS_RX/ABS_RY**.
On Android, ABS_Z/ABS_RZ become AXIS_Z/AXIS_RZ, which Android, SDL and Steam Link read as the
**right stick**. So ZL/ZR acted like the right stick, and the real right stick was ignored.

Fix: new **axis layout** setting (default "ANDROID"):
- ANDROID: right stick → ABS_Z / ABS_RZ, ZL → ABS_BRAKE, ZR → ABS_GAS
- LINUX: the original layout (toggle on the Remap screen if a game needs it)

Changing it rebuilds the virtual gamepad live. Verified with a host-side test of the native code:
right stick → codes 2/5 (Z/RZ), ZL → 10 (BRAKE), ZR → 9 (GAS).

## 7. Guided configurator (commit 17283bd)

Remap tab → **"Guided setup: press each control"**:
- A picture of both Joy-Cons that highlights where the current control is
- 22 steps: A, B, X, Y, R, ZR, +, Home, R3, right stick (push right / push up), L, ZL, −, Capture, L3,
  left stick (push right / push up), D-pad up/down/left/right
- Each step says what it sets and where it usually is, including Xbox vs Nintendo face-button positions
- Back / Skip / Cancel; the summary flags any control used twice
- Stick direction is detected automatically and sets invert X/Y
- Save applies instantly: the running root merge reloads the mapping file in about 150 ms

How it works: the native code records the last deliberate input (button press, or stick past 60% after
returning to centre) as `lastRaw` in the status. RootMain writes the status to
`/data/local/tmp/joyncon_status.json`, and the app reads it through one long-lived `su` shell (`RootShell`)
so Magisk only prompts once.

Requires root mode to be running (Status → Start root merge).

## 8. Verification done here vs. on the phone

- C++: compiles cleanly (g++ and clang, -Wall -Wextra); host test of the axis routing and raw capture passed.
- Kotlin: could NOT be compiled in Claude's workspace (Android SDK downloads are blocked there). It was
  reviewed by hand. The build on the orgb is the real compile check.

## 9. Files

- `patch/`: every changed or new file, in repo layout (copied over a clean v0.1.0 checkout by build_root.bat)
- `joyncon_full_changes.patch`: unified diff of all changes against tag v0.1.0
- `build_root.bat`: clean checkout, apply patch, build, copy APK to Desktop, adb install
- `WORKLOG.md`: this file

## 10. Still to do / known limits

- Root merge does not auto-start after a reboot (tap Start root merge).
- SL/SR rail buttons are not exposed by this phone's driver.
- The release APK bug is still in the developer's latest code (report drafted).

---

## 11. Round 3: new app layout, themes, root-denied handling (version 0.1.0-root3)

**"Root permission denied":** after the clean reinstall, JoynCon has a new app ID, so Magisk treats it
as a new app. If its prompt is refused or times out, Magisk remembers "deny". The app now:
- checks root when it opens (that's what makes Magisk ask), and shows Root Y/N on the main screen
- runs all root commands through one shared su shell (one prompt per session, not one per command)
- shows a clear message: Magisk > Superuser > JoynCon > ON, then Request / re-check root
- has an "Open Magisk" button (Magisk added to the manifest's package queries so the button can find it)

**Layout** (old Status / Remap / Setup tabs removed; every function kept):
- Top-left ☰ slide-out menu: **Mapping** (home), **Root**, **Shizuku**, **Bridge**, **Device identifier**,
  **Verbose console**, plus the theme choice
- Transparent top bar (menu button + screen name). It and the menu disappear during guided setup;
  Back leaves guided setup
- **Mapping (home):** status checklist with static lights (Left Joy-Con, Right Joy-Con, Root, Shizuku,
  Merge active), engine button **ROOT / SHIZUKU** (left), **Connect / Disconnect**, and a **"*"** button that
  pops up the accessibility bridge (Shizuku only). Below that: guided setup, axis layout toggle,
  detect raw codes (works in both engines now), reset, and the editable mapping list
- **Root:** su status + request/re-check, Open Magisk, start / stop / log of the root merge
- **Shizuku:** everything from the old Status + Setup tabs (state, permission, reconnect bridge, start/stop
  merge service, last error, capability self-check, setup steps)
- **Bridge:** accessibility fallback with the original disclosure and Accept flow
- **Device identifier:** every controller Android sees (name, id, vendor/product, sources, descriptor,
  LEFT/RIGHT Joy-Con tag), "show all devices", and the raw kernel codes from the root merge
- **Verbose console:** root log / status / logcat (JoynCon tags), auto-refresh every 2 s, copy, clear.
  Without root it still shows JoynCon's own logcat

**Themes** (white text in both, switch in the menu, saved):
- **Switch Neon:** neon blue (#00C3E3) / neon red (#FF4554) on dark grey
- **Switch Splat:** neon green (#1EDC00) / neon pink (#FF3278) on near-black
- Every Material colour slot is set (no default purple tint), so cards, the drawer and buttons all match
- The guided-setup picture draws each Joy-Con half in its theme colour
- Switching theme only recolours. The activity isn't recreated, so screens, guided-setup progress and
  mappings are never lost. The window base is dark too, so there's no white flash and status-bar icons stay light

**Starting one engine always stops the other** (EngineControl), so root and Shizuku never fight over the Joy-Cons.

**Checks run before delivery:**
- Bracket balance: all 31 Kotlin files OK
- Every cross-file import and object member reference resolves (script-checked)
- C++ compiles (g++ and clang, -Wall -Wextra); axis/raw-capture host test passes
- Kotlin was still NOT compiled here (Android SDK blocked in Claude's workspace); the build on the orgb is the compile check

**Files in this package:**
- `patch/`: all added or changed files; `deleted_files.txt`: files removed from v0.1.0
- `build_and_install.ps1`: clean v0.1.0 checkout, delete + copy, build, uninstall, install
- `joyncon_full_changes.patch`: the complete diff against v0.1.0

---

## 12. Round 4: controller profiles, Connection tabs, themes, icons (version 0.1.0-root4)

### Controller profiles (Mapping > Controller profile drop-down)
Each profile gives the virtual gamepad a real controller's identity, so Android loads that controller's
own layout file. The codes were checked line by line against AOSP `frameworks/base/data/keyboards`:

| Profile | Shows up as | Android layout used | Right stick | Triggers | X / Y |
|---|---|---|---|---|---|
| Xbox 360 (XInput) | 045e:028e "Microsoft X-Box 360 pad" | Vendor_045e_Product_028e.kl | RX/RY → Z/RZ | Z/RZ → LTRIGGER/RTRIGGER | 307 / 308 |
| PS4 (DualShock 4, direct) | 054c:09cc v8111 | Vendor_054c_Product_09cc_Version_8111.kl | RX/RY → Z/RZ | Z/RZ → L/R TRIGGER | 308 (square) / 307 (triangle) |
| PS5 (DualSense, direct) | 054c:0ce6 | 0ce6.kl if the kernel has CONFIG_HID_PLAYSTATION, else 0ce6_fallback.kl | same as PS4, or Z/RZ in fallback | same as PS4, or RX/RY in fallback | fallback: 304 / 307 |
| Emulator (Android generic) | 0ee2:0001 "JoynCon Virtual Gamepad" | Generic.kl | Z/RZ | BRAKE/GAS → L/R TRIGGER | 307 / 308 |

- **Home = BTN_MODE (316) in every profile**, which every one of those layouts maps to BUTTON_MODE,
  i.e. Guide / Steam / PS button.
- ZL/ZR are sent as a button and a full trigger axis together, like a real pad.
- PS5: root mode reads /proc/config.gz the same way Android does and picks the right layout by itself.
- Host test of the native engine: every profile emits exactly the codes its layout file expects (A, B, X, Y,
  Home, ZL, right stick).
- Changing profile rebuilds the virtual gamepad live (root mode reloads within ~150 ms).

### Connection (menu) with tappable tabs
1. **Identifier**: Joy-Con L/R status, then **game controllers only** (gamepad/joystick sources), with vendor:product,
   device id, descriptor and a LEFT/RIGHT Joy-Con tag. Keyboards, mice etc. are not listed. Joy-Con kernel codes from root mode.
2. **Root**: su access + request/re-check + Open Magisk; root merge start/stop/log.
3. **Wireless ADB**, titled "Wireless ADB (via Shizuku) accessibility bridge": the **accessibility bridge first**
   (same disclosure/consent flow), then **Shizuku** (running, permission, bridge connected, grant/reconnect,
   start/stop merge, last error), capability check, setup steps. The L/R "grabbed" and virtual-gamepad lights were removed from Shizuku.

The menu is now just: Mapping, Connection, Verbose console, plus Theme.

### Themes (white text in all of them)
- **Metro12 (Windows 8)**: square corners everywhere (cards, buttons, menu, dialogs), flat Metro blue/red, thin headings. **Default for new installs.**
- **Metro21 (Windows 11, Mica)**: 4–12 dp corners, translucent cards over a tinted gradient background.
- **Switch Neon**, **Switch Splat** (kept), **OLED Black** (true #000000), **Hyrule (Zelda)** (Hylian green, Triforce gold, forest background).
- Contrast check: white text on neon blue/green was only 1.9–2.1:1, so button fills use deeper shades
  (≥ 4.5:1, e.g. #00789A, #187A00, #0072C6); the bright neon is kept for the Joy-Con icons and the controller picture.
- Switching theme only recolours/reshapes: no activity restart, nothing lost.

### Icons
State icons replace the dots: Bluetooth connected / disabled (Joy-Cons), shield (root), ADB (Shizuku),
gamepad (merge), accessibility (bridge), check / cross / info for others; menu and tab icons too.
All are long-standing Material icons; they couldn't be checked against the icon library from Claude's workspace (download blocked).

### Checks
- Brackets balanced in all 30 Kotlin files; every import, object member and shared composable resolves; no duplicate public names
- Every theme handled; C++ compiles (g++/clang, -Wall -Wextra); profile host test passes
- Kotlin still not compiled in Claude's workspace; the build on the orgb is the compile check

---

## 13. Round 5: light and dark versions of every theme (version 0.1.0-root5)

- Every theme (Metro12, Metro21, Switch Neon, Switch Splat, OLED, Hyrule) now has a **Dark** and a **Light** version.
  Menu → **Mode**: Dark / Light / Follow phone (saved; default Dark).
- **Dark = white text everywhere. Light = dark text (#1A1A1A) everywhere**, including on buttons. Light-mode buttons
  use the bright accent so dark text is readable; the Y/N badges follow the text colour (only the icon is coloured).
- OLED light = paper white; Hyrule light = parchment; Metro21 light = light Mica gradient with frosted white cards.
- Status/navigation bar icons switch to dark on light themes and light on dark themes.
- Contrast audit of all 12 variants (WCAG): button text ≥ 4.7:1, body text ≥ 15:1, Joy-Con/status icons ≥ 4.4:1.
  Fixed one failure found in the audit: the Metro12 dark red highlight (3.7:1 → #FF6A4D, 6.2:1).
- Guided-setup picture: highlighted control uses the bright accent in both modes, label always ≥ 5:1.
- **Bug fixed (was also in root3/root4):** the main screen background was changed to a plain Box for Mica, which
  doesn't set a default text colour, so the menu icon, screen title and text outside cards could render black on dark
  themes. The default content colour is now set explicitly from the theme.
- Build script saves the APK to `Documents\JoynCon\export\JoynCon-0.1.0-root5.apk`.
- Note: the root3 build succeeded on the orgb (first real Kotlin compile of the new code).

---

## 14. Round 6 (version 0.1.0-root6)

**Sticks are fixed, not mappable.** Left stick = left stick, right stick = right stick, always.
- Removed from guided setup (now 18 steps, buttons only), from the mapping list and from every output drop-down.
- Enforced where the config becomes engine input (`MappingJson.effectiveEntries`): any saved stick mapping,
  including an accidental left/right swap, is thrown away and replaced by the fixed one; stick inversion is ignored.
  Applies to root, Shizuku and the accessibility bridge.

**New profiles** (checked against AOSP key layouts):
- **Xbox One (XInput)**: 045e:02ea, Vendor_045e_Product_02ea.kl, same codes as the 360.
- **DirectInput (generic HID)**: 046d:c216 Logitech Dual Action, Vendor_046d_Product_c216.kl, joystick buttons
  0x120–0x12b, right stick Z/RZ, digital triggers. A DirectInput pad has no Guide button and Select = Android BACK, so this profile does the same.
- Host test: Xbox One and DirectInput emit exactly what their layouts expect.

**Capture lock while mapping (no more getting kicked out).** While guided setup is open and on screen, the merged
controller sends nothing to Android (presses are still recorded for the setup), so B (= Android Back), Home etc.
can't close the app or the setup. Anything held down is released first. It turns off on Save/Cancel/Back, when the
app goes to the background, and by itself 2 minutes after the app stops refreshing it (if the app is killed).
Root mode only (the Shizuku/bridge path can't be locked).

**Capture = Steam / Guide** tick box on Mapping. Exclusive: when ticked, Capture is Guide and Home takes Capture's
place (they swap); unticked, Home is Guide.

**Top-right indicator on every screen:** "ROOT"/"SHIZUKU" + engine icon (green/red) + merge icon (green/red); with
nothing connected and no merge it shows "Merge inactive" + the merge icon. Root/Shizuku lines removed from the Mapping
status box (now Left Joy-Con, Right Joy-Con, Merge active "as <profile>"). Root is checked once at launch (Magisk asks then)
and refreshed every 3 s only while root works.

**Friendly names:** BTN_START → START, BTN_SELECT → SELECT, BTN_MODE → HOME, BTN_Z → CAPTURE, BTN_TL2 → ZL,
BTN_SOUTH/EAST/NORTH/WEST → B/A/X/Y (as printed on the Joy-Cons), BTN_THUMBL → LEFT STICK CLICK, D-PAD …, SL/SR.

**New themes (light + dark each):** Steam (navy, Steam blue, Play green, 2–6 dp corners, gradient), Xbox One (black
tiles, Xbox green, square), Xbox 360 (green glow / silver, amber). Contrast audit of all 18 variants: buttons ≥ 4.7:1,
text ≥ 14.5:1, Joy-Con icons ≥ 3.9:1.

**Checks:** brackets/imports/members/themes across 32 Kotlin files: 0 problems; C++ compiles (g++/clang -Wall -Wextra);
native profile + capture-lock host tests pass. Kotlin compile happens on the orgb (root3 compiled cleanly there).

---

## 15. Round 7 (version 0.1.0-root7)

**Mapping list rebuilt.** The bottom of Mapping is now the controller's buttons in standard order
(1 A, 2 B, 3 X, 4 Y, 5 Back / View, 6 Guide, 7 Start / Menu, 8 LS, 9 RS, 10 LB, 11 RB, 12–15 D-pad,
16 Share / Misc (only on controllers that have one), 17–20 sticks (fixed), 21 LT, 22 RT). Each row shows the Joy-Con
button that presses it; tap to pick another. Picking a button that's already used swaps the two, so nothing is
left dead. Non-Xbox profiles also show their own names (e.g. "1. A · Cross", "21. LT (left trigger) · ZL").
The list is blanked until the merge is active. "Reset buttons" resets buttons only (profile and Guide choices stay).

**Names:** outputs use Xbox names (LB/RB, LT/RT, Back / View, Start / Menu, Guide, Share / Misc, LS/RS);
Joy-Con inputs show "ZL (left trigger)", "ZR (right trigger)", "L (bumper)", "R (bumper)".

**Guide button per profile:** a "Xbox button / PS button / Home (Guide)" picker: Home or Capture. Saved separately
for each profile (the old root6 tick box is used as the default for profiles never set). When Capture is Guide,
Home takes Capture's place.

**New profiles** (all checked against the AOSP key layout files, host-tested in the native engine):
- Nintendo Switch Pro Controller: 057e:2009, Vendor_057e_Product_2009.kl. Face buttons read by position, right
  stick RX/RY, digital ZL/ZR. That layout maps 0x135 to BUTTON_MODE (our Guide) and 0x13c to Android HOME, so
  slot 16 on this profile is the Android Home key (default: the Joy-Con Capture button).
- Wii U Pro Controller: 057e:0330, "Nintendo Wii Remote Pro Controller", Bluetooth. AOSP has no layout file for it
  (checked), so Android uses Generic.kl; right stick Z/RZ, digital ZL/ZR.
- PlayStation 3 (DualShock 3): 054c:0268 version 0x8111, Vendor_054c_Product_0268_Version_8111.kl, same codes as PS4.
- Profile drop-down: divider and spacing between every profile.

**Connection** is now one page: a "Spoof profile" card at the top (device name, vendor:product IDs, version, bus,
the layout file Android loads), then Joy-Cons, game controllers, kernel codes.
**Setup** (new, under Connection in the menu): Wireless ADB (via Shizuku) accessibility bridge, with Root at the bottom.
**Themes** (new screen): Dark mode / Follow phone switches at the top, every theme listed with its two colours. Removed
from the side menu.

**PlayStation themes (light + dark each):** PS1 (grey console, logo colours, 2–4 dp corners), PS2 (black, PS2 blue,
square), PS3 (XMB black/blue wave or silver, rounded, pill buttons), PS4 (PlayStation blue, 4 dp), PS5 (white/black
two-tone, big pill corners). Contrast: buttons ≥ 5.8:1, text ≥ 11.9:1, Joy-Con icons ≥ 5.0:1.

**Checks:** 34 Kotlin files: brackets, imports, members, theme/screen coverage: 0 problems. C++ compiles clean
(g++ and clang, -Wall -Wextra). Host test output matches the layout files for XBOX, PS4, DS3, SWITCHPRO, WIIU, DINPUT, EMULATOR.
