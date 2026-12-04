<p align="center">
  <img src="assets/icon_512.png" width="128" alt="JoynCon icon"/>
</p>

<h1 align="center">JoynCon</h1>

<p align="center">
  <b>Two Joy-Cons. One controller. Every Android game.</b><br/>
  JoynCon joins a left and a right Nintendo Switch Joy-Con into one virtual gamepad, system-wide,<br/>
  and makes it show up as a PlayStation, Xbox, Switch Pro, DirectInput or plain Android controller.
</p>

<p align="center">
  <code>0.5.0-joycon</code> · Android · Root, Shizuku or Accessibility · Kotlin + Jetpack Compose + native C++ · Free, no ads
</p>

---

> [!WARNING]
> **Version 0.5.0 has not been tested yet.** It was written up but has **not been compiled or run on a phone**.
> The screenshots below are design previews drawn from the app's layout, **not captures from a real phone**.
> The last version that was built and run is `0.4.1-joycon` on the [`joycon-only`](../../tree/joycon-only) branch.

---

## The idea

Pair two Joy-Cons to an Android phone and Android sees **two half-controllers**. Games, emulators and
Steam Link want **one**. JoynCon grabs both halves at the kernel level and builds a single virtual controller
with a real controller's identity, so every game just works with it.

It started as [Easton Seidel's JoynCon](https://github.com/easton57/JoynCon). This edition adds a root engine,
gyro and NFC, a controller test, and a simpler, greyscale interface. Easton plans to keep JoynCon free, and
changes from here are offered back to his repo as pull requests.

## Screens

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/home.png" width="230"/><br/><b>Home</b><br/>Status, Connect, profile, buttons</td>
    <td align="center"><img src="docs/screenshots/engine.png" width="230"/><br/><b>Engine</b><br/>Root, Shizuku and Accessibility in one card</td>
    <td align="center"><img src="docs/screenshots/test.png" width="230"/><br/><b>Test</b><br/>Every button, both sticks, gyro and NFC</td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/menu.png" width="230"/><br/><b>Menu</b><br/>Six screens instead of eight</td>
    <td align="center"><img src="docs/screenshots/diag.png" width="230"/><br/><b>Diagnostics</b><br/>Self-test, spoof profile, console</td>
    <td align="center"><img src="docs/screenshots/about.png" width="230"/><br/><b>About & licences</b><br/>Everyone on the project</td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/keepalive.png" width="230"/><br/><b>Setup</b><br/>One Keep alive button, Greyscale dark / light</td>
    <td align="center"><img src="docs/screenshots/home-light.png" width="230"/><br/><b>Light mode</b><br/>Same app, white background</td>
    <td></td>
  </tr>
</table>

The previews are made from [`docs/mockups/app.html`](docs/mockups/app.html) and will be replaced with real
phone screenshots once 0.5.0 has been built and tested.

## What's in it

| Part | What it does |
|---|---|
| **One Engine card** | Three ways in, one place: **1 · Root** (Magisk / KernelSU), **2 · Shizuku** (no root), **3 · Accessibility** (fallback, buttons only). *Auto* picks Root if the phone has it, otherwise Shizuku. |
| **Accessibility button** | The old `*` on the home screen is now an accessibility icon. It opens the fallback engine. |
| **Controller profiles** | PlayStation 4, PlayStation 5, Xbox One S, Xbox 360, Switch Pro, DirectInput and Emulator. |
| **Joy-Con buttons only** | Face buttons, D-pad, L/R, ZL/ZR, −/+, Home, Capture, both stick clicks and both sticks. SL/SR (the rail buttons) are left out. |
| **Gyro** | The chosen Joy-Con's motion sensor becomes the controller's gyro. Works in games with the PS5 profile, or any profile with the root gyro fix. |
| **NFC / amiibo** | Reads an amiibo's name and ID on the right Joy-Con and saves a backup (root, experimental). |
| **Controller test** | A picture of the Joy-Cons that marks every control as you press it, with live stick and gyro numbers and 3D Joy-Con models. |
| **Keeps running** | A persistent notification and one **Keep alive** button (battery optimisation off and Doze whitelist), so the phone doesn't kill it. |
| **Greyscale** | One theme: black, white and greys, in dark, light or following the phone. |

## Controller profiles

| Profile | IDs | Android layout file | Gyro in games |
|---|---|---|---|
| PlayStation 4 (DualShock 4) | 054c:09cc | Vendor_054c_Product_09cc_Version_8111.kl | Root gyro fix |
| PlayStation 5 (DualSense) | 054c:0ce6 | Vendor_054c_Product_0ce6.kl | Yes, root or Shizuku |
| Xbox One S (XInput) | 045e:02ea | Vendor_045e_Product_02ea.kl | Root gyro fix |
| Xbox 360 (XInput) | 045e:028e | Vendor_045e_Product_028e.kl | Root gyro fix |
| Nintendo Switch Pro Controller | 057e:2009 | Vendor_057e_Product_2009.kl | Root gyro fix |
| DirectInput (Logitech Dual Action) | 046d:c216 | Vendor_046d_Product_c216.kl | Root gyro fix |
| Emulator (Android generic) | 0ee2:0001 | Generic.kl | Root gyro fix |

## The menu

| Screen | What's on it |
|---|---|
| **JoynCon** (home) | Status, Connect / Disconnect, accessibility button, controller profile, guided setup, the numbered button list |
| **Test** | Tab 1: buttons and sticks. Tab 2: gyro and NFC. |
| **Setup** | Engine (Root, Shizuku, Accessibility), Keep running, Appearance |
| **Diagnostics** | Tab 1: self-test, spoof profile, game controllers, kernel codes. Tab 2: verbose console. |
| **Changelog** | Every change, inside the app |
| **About & licences** | Everyone on the project and every licence |

## Getting started

1. Pair both Joy-Cons in Android's Bluetooth settings.
2. Open JoynCon > **Setup** > **Engine**.
   - Rooted phone: tap **Request root** and allow JoynCon in Magisk.
   - No root: start **Shizuku** (the card has the steps) and grant permission.
3. Go back to the home screen, pick a **controller profile** and tap **Connect**.
4. Open **Test** to check every button, both sticks and the gyro.

## Building

Windows, one line in PowerShell (downloads this branch, builds and installs on every phone plugged in over USB):

```powershell
irm https://raw.githubusercontent.com/StephenFromAccounting/JoynCon/main/tools/build_install_joycon.ps1 | iex
```

Or by hand with Android Studio / the Android SDK and NDK:

```bash
git clone https://github.com/StephenFromAccounting/JoynCon.git
cd JoynCon
./gradlew assembleDebug
# app/build/outputs/apk/debug/app-debug.apk
```

Package name: `com.joyncon.ts_jconly`, so it installs next to the original JoynCon instead of replacing it.

## How it works

1. JoynCon opens both Joy-Cons' input nodes (`/dev/input/eventX`) and **grabs** them, so games stop seeing two halves.
2. It creates one **virtual controller** with `/dev/uinput`, using a real controller's name and IDs, so Android loads that controller's button layout.
3. Every button and stick from either Joy-Con is translated and sent out on the virtual controller.
4. Getting into those files needs one of the engines: **Root** runs the engine as its own root process; **Shizuku** runs it in a bridge with the shell user's `input` and `uhid` groups; **Accessibility** can only pass buttons through, as a last resort.

More detail is in [CHANGELOG.md](CHANGELOG.md) and the full build and debugging story in [WORKLOG.md](WORKLOG.md).

## Branches

| Branch | What it is |
|---|---|
| **`main`** | This version (0.5.0, untested): everything in one app |
| `joycon-only` | 0.4.1, last tested build: root + Shizuku, Joy-Cons only |
| `no-root` | 0.2.0: Shizuku only |
| `root-overhaul` | 0.1.0-root7: first root version, all the old themes |

---

## People

| Who | Part in the project |
|---|---|
| **Easton Seidel** ([@easton57](https://github.com/easton57)) | Created JoynCon: the original app, the merge engine, the Shizuku bridge and the idea itself. Owner of the upstream repo [easton57/JoynCon](https://github.com/easton57/JoynCon). |
| **Josiah Ball** ([@StephenFromAccounting](https://github.com/StephenFromAccounting)) | Joy-Con edition: root engine, one Engine card, controller test, gyro, NFC / amiibo, controller profiles, Greyscale interface, testing on the Galaxy A51 and S22 Ultra. |
| **Claude** (Anthropic) | AI coding assistant Josiah used to write, document and draw this edition. |

## Licences

JoynCon is licensed under the **[Apache License 2.0](LICENSE)**.
Copyright Easton Seidel and JoynCon contributors. Changes in this fork are offered under the same licence.

It uses or builds on:

| Project | By | Licence |
|---|---|---|
| [Shizuku API](https://github.com/RikkaApps/Shizuku-API) | RikkaApps (Copyright (c) 2021 RikkaW) | MIT |
| AndroidX, Jetpack Compose, Material 3, Material Icons | Google / Android Open Source Project | Apache 2.0 |
| Kotlin, kotlinx.coroutines, kotlinx.serialization | JetBrains | Apache 2.0 |
| Android key layout files (`frameworks/base/data/keyboards`) | Android Open Source Project | Apache 2.0 |
| [AmiiboAPI](https://github.com/N3evin/AmiiboAPI) amiibo database | N3evin (Copyright (c) 2017 Nevin Vu) | MIT |

The full list of notices is in [NOTICE](NOTICE).

## Not affiliated

Nintendo, Joy-Con, Nintendo Switch and amiibo are trademarks of Nintendo. PlayStation, DualShock and DualSense
are trademarks of Sony Interactive Entertainment. Xbox is a trademark of Microsoft. Logitech is a trademark of
Logitech. JoynCon is not made, sponsored or endorsed by any of them. No Nintendo keys or firmware are used or included.
