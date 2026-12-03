<p align="center">
  <img src="assets/icon_512.png" width="140" alt="JoynCon icon"/>
</p>

<h1 align="center">JoynCon — Root Overhaul</h1>

<p align="center">
  <b>Two Joy-Cons. One real controller. Every Android game.</b><br/>
  Merge a left and a right Nintendo Switch Joy-Con into a single virtual gamepad, system-wide,<br/>
  and make it show up as an Xbox, PlayStation, Nintendo, DirectInput or plain Android controller.
</p>

<p align="center">
  <code>0.1.0-root7</code> · Android · Root (Magisk) or Shizuku · Kotlin + Jetpack Compose + native C++
</p>

---

> **This is a fork**, maintained by **Josiah Ball** (GitHub: [StephenFromAccounting](https://github.com/StephenFromAccounting)) as a free hobby project.
> JoynCon was created by **Easton Seidel** — original project:
> [easton57/JoynCon](https://github.com/easton57/JoynCon).
>
> **Branch `joycon-only` (newest, 0.3.0-joycon):** the Joy-Con edition. One app with both engines (root daemon on
> rooted phones, Shizuku bridge on stock phones like the Galaxy S22 Ultra), an always-on service with a persistent
> notification so the phone doesn't kill it, **gyro / motion passthrough**, an experimental **NFC tag reader** (root),
> and the changelog inside the app. Build + install on Windows:
> `irm https://raw.githubusercontent.com/StephenFromAccounting/JoynCon/joycon-only/tools/build_install_joycon.ps1 | iex`
>
> The older `root-overhaul` branch adds a
> root engine, a guided configurator, controller profiles, a new interface and themes. Every change is
> listed in [CHANGELOG.md](CHANGELOG.md), with the full debugging story in [WORKLOG.md](WORKLOG.md).

> **No root?** Use the **`no-root`** branch (0.2.0-noroot): Shizuku only, with a built-in Diagnostics report.
> The `root-overhaul` branch keeps root mode for rooted phones.

---

## Contents

1. [What it does](#what-it-does)
2. [Highlights](#highlights)
3. [A tour of the app](#a-tour-of-the-app)
4. [Controller profiles](#controller-profiles)
5. [Button mapping](#button-mapping)
6. [Themes](#themes)
7. [Getting started](#getting-started)
8. [How it works](#how-it-works)
9. [Building from source](#building-from-source)
10. [Known limits](#known-limits)
11. [Project structure](#project-structure)
12. [Credits and licence](#credits-and-licence)

---

## What it does

Pair a left and a right Joy-Con to an Android phone and Android sees **two half-controllers**. Games,
emulators and Steam Link expect **one**. JoynCon fixes that:

1. It **grabs both Joy-Cons** at the kernel level, so games stop seeing the two halves.
2. It **merges** their buttons and sticks using your mapping.
3. It creates **one virtual gamepad** (`/dev/uinput`) that pretends to be a real controller of your choice —
   Xbox 360, Xbox One, DualShock 3/4, DualSense, Switch Pro, Wii U Pro, DirectInput or a generic Android pad.

Android loads that controller's own button layout, so games show the right prompts and every button,
both sticks and both triggers work — in the game you're playing, not just inside JoynCon.

## Highlights

| | |
|---|---|
| 🔓 **Root engine** | Runs the merge as root through Magisk. No Shizuku or wireless debugging needed. |
| 🛰️ **Shizuku engine** | The original no-root path, still there for phones without root. |
| 🎮 **9 controller profiles** | Xbox 360, Xbox One, PS3, PS4, PS5, Switch Pro, Wii U Pro, DirectInput, Emulator — each checked against Android's own key-layout files. |
| 🧭 **Guided setup** | Press each control when asked, with a picture of the Joy-Cons showing where it is. |
| 🔒 **Controller lock while mapping** | While guided setup is open, the controller can't press Back or Home and throw you out of the app. |
| 🔢 **Ordered button list** | 22 numbered rows in standard order (A, B, X, Y … LT, RT), each showing the Joy-Con button that presses it. Tap to change; duplicates swap automatically. |
| 🕹️ **Fixed sticks** | Left stick is always the left stick, right stick always the right. They can't be mixed up. |
| 🏠 **Guide button per profile** | Choose Home or Capture as the Xbox / PS / Home button, remembered for each profile. |
| 🪪 **Spoof profile card** | See the exact device name, vendor:product IDs, version, bus and layout file games are shown. |
| 🚦 **Status at a glance** | Top-right on every screen: ROOT/SHIZUKU, engine light, merge light. |
| 🎨 **14 themes × light/dark** | Metro, Switch, OLED, Zelda, Steam, Xbox and PlayStation looks — contrast-checked. |
| 🧾 **Verbose console** | Live root log, engine status and JoynCon logcat with copy and clear. |

## A tour of the app

The ☰ menu (top-left) has five screens. The top-right indicator is on every one of them:

```
ROOT  (engine ●)  (merge ●)          green = on, red = off
Merge inactive  (merge ●)            when no engine is connected and nothing is merged
```

### 1. Mapping (home)
- **Status:** Left Joy-Con, Right Joy-Con, and *Merge active — as Xbox 360 (XInput)* (or whichever profile).
- **Engine button** (`ROOT` / `SHIZUKU`, tap to switch), **Connect / Disconnect**, and **\*** for the accessibility bridge.
- **Controller profile** drop-down, with a short explanation of each profile.
- **Guide button** picker: Home or Capture, saved per profile.
- **Guided setup**, **Detect raw codes**, **Reset buttons**.
- **Buttons:** the 22-row mapping list. It stays blank ("Merge not active") until the Joy-Cons are merged.

### 2. Connection
- **Spoof profile:** what the virtual controller is pretending to be, e.g.
  ```
  Name:    Nintendo Switch Pro Controller
  IDs:     057e:2009  (vendor 0x057e, product 0x2009)
  Version: 0x8111
  Bus:     USB
  Layout:  Vendor_057e_Product_2009.kl
  ```
- **Joy-Cons:** left (057e:2006) and right (057e:2007) connection lights.
- **Game controllers:** every gamepad/joystick Android sees, with IDs and descriptors (keyboards and mice are hidden).
- **Joy-Con kernel codes:** the raw codes the root engine reads from each Joy-Con.

### 3. Setup
- **Wireless ADB (via Shizuku) accessibility bridge:** the buttons-only fallback (with its consent screen),
  then Shizuku status, permission, bridge, start/stop, capability check and setup steps.
- **Root** (at the bottom): su status, *Request / re-check root*, *Open Magisk*, start / stop / log of the root merge.

### 4. Themes
- **Dark mode** and **Follow phone** switches at the top.
- Every theme in a list with its two colours.

### 5. Verbose console
- Root log, engine status JSON and JoynCon logcat, refreshing every 2 seconds, with copy and clear.

## Controller profiles

Each profile makes the virtual gamepad report a real controller's identity, so Android uses that controller's
key-layout file from AOSP (`frameworks/base/data/keyboards`). The codes JoynCon sends were checked line by line
against those files and host-tested.

| Profile | Shows up as | IDs | Layout file | Triggers | Guide |
|---|---|---|---|---|---|
| **Xbox 360 (XInput)** | Microsoft X-Box 360 pad | 045e:028e | Vendor_045e_Product_028e.kl | analog | Xbox button |
| **Xbox One (XInput)** | Microsoft X-Box One S pad | 045e:02ea | Vendor_045e_Product_02ea.kl | analog | Xbox button |
| **PlayStation 3** | Sony PLAYSTATION(R)3 Controller | 054c:0268 v8111 | Vendor_054c_Product_0268_Version_8111.kl | analog | PS button |
| **PlayStation 4** | Sony Interactive Entertainment Wireless Controller | 054c:09cc v8111 | Vendor_054c_Product_09cc_Version_8111.kl | analog | PS button |
| **PlayStation 5** | DualSense Wireless Controller | 054c:0ce6 | 0ce6.kl, or 0ce6_fallback.kl (picked automatically from the kernel config) | analog | PS button |
| **Switch Pro** | Nintendo Switch Pro Controller | 057e:2009 | Vendor_057e_Product_2009.kl | digital | Guide |
| **Wii U Pro** | Nintendo Wii Remote Pro Controller | 057e:0330 | Generic.kl (AOSP has no file for it) | digital | Home |
| **DirectInput** | Logitech Dual Action | 046d:c216 | Vendor_046d_Product_c216.kl | digital | none (Select = Android Back) |
| **Emulator** | JoynCon Virtual Gamepad | 0ee2:0001 | Generic.kl | analog | Guide / Home |

Notes:
- **Switch Pro:** Android's layout for this pad maps one button to the Android **Home** key, so slot 16
  (Share / Misc) on this profile is the Android Home key. By default that's the Joy-Con Capture button.
- **PlayStation / Nintendo** pads are read by position: the bottom face button is "A" to Android whatever is printed on it.
  The mapping list shows both names, e.g. `1. A · Cross` or `1. A · B`.
- Changing profile rebuilds the virtual gamepad live (about 150 ms in root mode).

## Button mapping

The **Buttons** list uses the standard order, renamed for the chosen controller:

| # | Button | # | Button |
|---|---|---|---|
| 1 | A | 12 | D-pad Up |
| 2 | B | 13 | D-pad Down |
| 3 | X | 14 | D-pad Left |
| 4 | Y | 15 | D-pad Right |
| 5 | Back / View | 16 | Share / Misc *(only if the controller has one)* |
| 6 | Guide (Xbox / PS / Home button) | 17 | Left stick, left/right *(fixed)* |
| 7 | Start / Menu | 18 | Left stick, up/down *(fixed)* |
| 8 | Left stick click (LS) | 19 | Right stick, left/right *(fixed)* |
| 9 | Right stick click (RS) | 20 | Right stick, up/down *(fixed)* |
| 10 | LB (left bumper) | 21 | LT (left trigger) |
| 11 | RB (right bumper) | 22 | RT (right trigger) |

- Each row shows the Joy-Con button that presses it, e.g. `21. LT (left trigger) · ZL → Left · ZL (left trigger)`.
- Pick a Joy-Con button that's already used and the two **swap**, so nothing goes dead.
- **Guided setup** walks through all 18 buttons with a picture. While it's open, the controller is locked
  (presses are recorded but not sent to Android). The lock lifts on Save / Cancel / leaving the app, or by itself after 2 minutes.
- **Reset buttons** restores the default layout and keeps your profile and Guide choices.

## Themes

Every theme comes in **dark** (white text) and **light** (dark text). All 28 variants pass a WCAG contrast
audit (buttons ≥ 4.7:1, text ≥ 11.9:1, icons ≥ 3.9:1).

| Theme | Look | Corners |
|---|---|---|
| **Metro12** *(default)* | Windows 8 Metro blue / red, thin headings | square |
| **Metro21** | Windows 11 Mica gradient, frosted cards | 4–12 dp |
| **Switch Neon** | neon blue / neon red | rounded |
| **Switch Splat** | neon green / neon pink | rounded |
| **OLED Black** | true black / paper white | rounded |
| **Hyrule (Zelda)** | Hylian green, Triforce gold, forest / parchment | rounded |
| **Steam** | navy, Steam blue, Play green | 2–6 dp |
| **Xbox One** | black tiles, Xbox green | square |
| **Xbox 360** | green glow, amber / silver | pill buttons |
| **PlayStation (PS1)** | grey console, logo red / yellow / teal / blue | 2–4 dp |
| **PlayStation 2** | black, PS2 blue glow | square |
| **PlayStation 3** | XMB black-and-blue wave / silver | rounded, pill buttons |
| **PlayStation 4** | PlayStation blue gradient | 4 dp |
| **PlayStation 5** | white / black two-tone, PS blue | big pill corners |

Switching theme only recolours; nothing on screen (including guided-setup progress) is lost.

## Getting started

### What you need
- An Android phone with both Joy-Cons paired in Android's Bluetooth settings.
- **Either** root with Magisk (recommended) **or** [Shizuku](https://github.com/RikkaApps/Shizuku).

### Root mode (recommended)
1. Install the APK and open JoynCon. Magisk asks for root: tap **Grant**.
   *If it was refused before:* Magisk → Superuser → JoynCon → ON, then Setup → Root → **Request / re-check root**.
2. On **Mapping**, make sure the engine button says **ROOT**, then tap **Connect**.
3. The top-right lights turn green and the status shows *Merge active — as …*.
4. Choose a **Controller profile** (Xbox 360 is best for Steam Link and most games).
5. Optional: **Guided setup** to set every button, or tap rows in the Buttons list.
6. Start your game.

### Shizuku mode
1. Install Shizuku and start it (root, or Developer options → Wireless debugging → pair).
2. In JoynCon: Setup → **Grant Shizuku permission**.
3. On Mapping, switch the engine button to **SHIZUKU** and tap **Connect**.
   Your phone's SELinux policy must let the `shell` user read `/dev/input` and write `/dev/uinput`;
   Setup → **Capability check** tells you. If it can't, use the accessibility bridge (buttons only).

## How it works

Android only delivers controller input to the app that has focus, so a normal background service can't
merge Joy-Cons for a game. JoynCon goes underneath Android's input system instead:

```
 Joy-Con (L) ─ /dev/input/eventX ─┐                                         ┌─ Android loads the
                                  ├─ grab (EVIOCGRAB) ─ merge + map ─ /dev/uinput ─┤  profile's .kl layout
 Joy-Con (R) ─ /dev/input/eventY ─┘     joyncon_native.cpp                  └─ the game sees ONE controller
```

1. **Read raw:** open each Joy-Con's `/dev/input/event*` node directly (not gated by window focus).
2. **Grab:** `EVIOCGRAB` makes JoynCon the only reader, so games stop seeing the separate halves.
3. **Merge:** buttons go through your mapping; sticks are fixed; ZL/ZR become a trigger button plus a full
   trigger axis (button only on digital-trigger profiles).
4. **Present:** write everything to a `/dev/uinput` device with the chosen profile's name, IDs and codes.

**Engines:**
- **Root:** `su` starts `app_process` with `RootMain`, which runs the same native engine as uid 0. The app talks to it
  through files in `/data/local/tmp` (mapping, status, PID, log, capture lock) over one long-lived su shell, so Magisk asks once.
- **Shizuku:** the original `UInputBridgeService` runs as the `shell` user through Shizuku.
- **Accessibility bridge:** buttons-only fallback that injects key events.

## Building from source

**Windows (PowerShell), the way this fork is built:**
```powershell
winget install Microsoft.OpenJDK.21 Git.Git
# Android command-line tools in C:\Android, then:
#   sdkmanager "platform-tools" "platforms;android-37" "build-tools;37.0.0" "ndk;30.0.16138531" "cmake;3.22.1"
git clone -b root-overhaul https://github.com/StephenFromAccounting/JoynCon.git
cd JoynCon
$env:JAVA_HOME = (Get-ChildItem "C:\Program Files\Microsoft\jdk-21*" -Directory)[0].FullName
$env:ANDROID_HOME = "C:\Android"
.\gradlew.bat assembleDebug
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

**Linux / macOS:** `./gradlew assembleDebug` with `ANDROID_HOME` set, NDK `30.0.16138531` and CMake 3.22.1.

Build the **debug** variant. The upstream release build at commit `6f0ef22` has a ProGuard rule with the wrong package
name, which strips the Shizuku service constructor (see [CHANGELOG.md](CHANGELOG.md)). This fork's rules are fixed.

## Known limits

- The root merge doesn't start by itself after a reboot: open JoynCon and tap **Connect**.
- This phone's Joy-Con driver (hid-nintendo) doesn't report the SL/SR rail buttons.
- The controller lock during guided setup works in root mode only.
- DirectInput has no Guide button, and its Select acts as Android Back (that's how Android treats that pad).
- Wii U Pro has no AOSP layout file, so Android uses the generic layout.
- Tested on a Samsung Galaxy A51 (crDroid, Magisk). Other phones and ROMs may differ.

## Project structure

```
app/src/main/
  cpp/joyncon_native.cpp     evdev grab, merge, profiles, uinput gamepad, capture lock, status JSON
  kotlin/com/eastonseidel/joyncon/
    MainActivity.kt          menu, top bar + engine indicator, screens
    root/                    RootMain (root engine), RootLauncher, RootShell (one su shell), RootState
    shizuku/                 Shizuku bridge service + client
    accessibility/           buttons-only fallback
    model/                   ControllerProfile, OutputSlots, RemapConfig, code names
    data/                    AppPrefs (theme/mode/engine), MappingJson, RemapRepository
    ui/                      Mapping, Connection, Setup, Themes, Console, guided setup, theme/
CHANGELOG.md                 every version, fix and feature
WORKLOG.md                   the full debugging and build log
```

## Credits and licence

- **JoynCon** © **Easton Seidel** — original app, native merge engine and Shizuku design:
  [github.com/easton57/JoynCon](https://github.com/easton57/JoynCon).
- **Fork maintainer:** **Josiah Ball** (GitHub: [StephenFromAccounting](https://github.com/StephenFromAccounting)). Root mode, no-root Shizuku edition, guided setup, profiles, interface, themes and docs. A free hobby project, no money involved. Built with Claude (Anthropic).
- Uses [Shizuku](https://github.com/RikkaApps/Shizuku); controller layouts are from AOSP.

The upstream repository has **no licence file**, so all rights stay with the original author. This fork is shared
on GitHub for development and to offer the changes back upstream; please don't redistribute builds without the
original author's permission.
