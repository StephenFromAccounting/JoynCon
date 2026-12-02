package com.eastonseidel.joyncon.model

/**
 * How the merged Joy-Cons present themselves to games. Each profile makes the virtual gamepad report a
 * real controller's identity, so Android (and Steam Link / games on top of it) load that controller's
 * standard layout. In every profile Home = BUTTON_MODE = Guide / Steam / PS button.
 */
enum class ControllerProfile(val id: String, val label: String, val description: String) {
    XBOX(
        "XBOX", "Xbox 360 (XInput)",
        "Shows up as a Microsoft Xbox 360 controller (045e:028e). Best for Steam Link, PC streaming and most Android games.",
    ),
    XBOX_ONE(
        "XBOXONE", "Xbox One (XInput)",
        "Shows up as an Xbox One S controller (045e:02ea). Same buttons as the 360; use it if a game wants an Xbox One pad.",
    ),
    PS4(
        "PS4", "PlayStation 4 (DualShock 4, direct)",
        "Shows up as a DualShock 4 (054c:09cc). Games show PlayStation button prompts.",
    ),
    PS5(
        "PS5", "PlayStation 5 (DualSense, direct)",
        "Shows up as a DualSense (054c:0ce6). Root mode checks the kernel and picks the layout Android will use automatically.",
    ),
    DINPUT(
        "DINPUT", "DirectInput (generic HID)",
        "Shows up as a Logitech Dual Action (046d:c216), the classic DirectInput pad. Digital triggers, no Guide button, and Select acts as Android Back.",
    ),
    EMULATOR(
        "EMULATOR", "Emulator (Android generic)",
        "Plain Android gamepad. Best for emulators (RetroArch, Dolphin, PPSSPP…) that let you bind every control yourself.",
    );

    companion object {
        fun from(id: String): ControllerProfile = values().firstOrNull { it.id == id } ?: EMULATOR
    }
}
