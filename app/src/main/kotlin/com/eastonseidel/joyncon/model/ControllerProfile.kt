package com.eastonseidel.joyncon.model

/**
 * The real controller the virtual gamepad pretends to be (what the native engine passes to UI_DEV_SETUP).
 * [layoutFile] is the AOSP key layout Android loads for it (frameworks/base/data/keyboards).
 */
data class SpoofIdentity(
    val deviceName: String,
    val vendorId: Int,
    val productId: Int,
    val version: Int,
    val bus: String,
    val layoutFile: String,
) {
    val ids: String get() = String.format("%04x:%04x", vendorId, productId)
}

/**
 * How the merged Joy-Cons present themselves to games. Each profile makes the virtual gamepad report a
 * real controller's identity, so Android (and Steam Link / games on top of it) load that controller's
 * standard layout.
 *
 * [names] relabels the 22 mapping slots in that controller's own words (key = slot number; missing
 * keys keep the Xbox name). [hasGuide] / [hasMisc]: whether the real controller has that button and
 * Android sees it.
 */
enum class ControllerProfile(
    val id: String,
    val label: String,
    val description: String,
    val identity: SpoofIdentity,
    val guideName: String,
    val hasGuide: Boolean = true,
    val hasMisc: Boolean = false,
    val names: Map<Int, String> = emptyMap(),
) {
    XBOX(
        "XBOX", "Xbox 360 (XInput)",
        "Best for Steam Link, PC streaming and most Android games.",
        SpoofIdentity("Microsoft X-Box 360 pad", 0x045e, 0x028e, 0x0114, "USB", "Vendor_045e_Product_028e.kl"),
        guideName = "Xbox button",
    ),
    XBOX_ONE(
        "XBOXONE", "Xbox One (XInput)",
        "Same buttons as the 360; use it if a game wants an Xbox One pad.",
        SpoofIdentity("Microsoft X-Box One S pad", 0x045e, 0x02ea, 0x0301, "USB", "Vendor_045e_Product_02ea.kl"),
        guideName = "Xbox button",
    ),
    PS4(
        "PS4", "PlayStation 4 (DualShock 4)",
        "Games show PlayStation button prompts.",
        SpoofIdentity("Sony Interactive Entertainment Wireless Controller", 0x054c, 0x09cc, 0x8111, "USB", "Vendor_054c_Product_09cc_Version_8111.kl"),
        guideName = "PS button",
        names = psNames("Share", "Options"),
    ),
    PS5(
        "PS5", "PlayStation 5 (DualSense)",
        "Root mode checks the kernel and picks the layout Android will use automatically.",
        SpoofIdentity("Sony Interactive Entertainment DualSense Wireless Controller", 0x054c, 0x0ce6, 0x8111, "USB", "Vendor_054c_Product_0ce6.kl"),
        guideName = "PS button",
        names = psNames("Create", "Options"),
    ),
    DS3(
        "DS3", "PlayStation 3 (DualShock 3)",
        "Same layout Android uses for a PS4 pad, with the PS3 controller's name and IDs.",
        SpoofIdentity("Sony PLAYSTATION(R)3 Controller", 0x054c, 0x0268, 0x8111, "USB", "Vendor_054c_Product_0268_Version_8111.kl"),
        guideName = "PS button",
        names = psNames("Select", "Start"),
    ),
    SWITCH_PRO(
        "SWITCHPRO", "Nintendo Switch Pro Controller",
        "Digital ZL/ZR like the real pad. Android's layout for it makes the Share / Misc slot the Android Home key.",
        SpoofIdentity("Nintendo Switch Pro Controller", 0x057e, 0x2009, 0x8111, "USB", "Vendor_057e_Product_2009.kl"),
        guideName = "Guide",
        hasMisc = true,
        names = nintendoNames() + mapOf(16 to "Android Home key"),
    ),
    WIIU(
        "WIIU", "Wii U Pro Controller",
        "Digital ZL/ZR like the real pad. Android has no layout file for it, so it uses the generic gamepad layout.",
        SpoofIdentity("Nintendo Wii Remote Pro Controller", 0x057e, 0x0330, 0x8600, "Bluetooth", "Generic.kl (no AOSP file for 057e:0330)"),
        guideName = "Home",
        names = nintendoNames(),
    ),
    DINPUT(
        "DINPUT", "DirectInput (generic HID)",
        "Logitech Dual Action, the classic DirectInput pad. Digital triggers, no Guide button, and Select acts as Android Back.",
        SpoofIdentity("Logitech Logitech Dual Action", 0x046d, 0xc216, 0x0110, "USB", "Vendor_046d_Product_c216.kl"),
        guideName = "Guide",
        hasGuide = false,
        names = mapOf(
            1 to "2", 2 to "3", 3 to "1", 4 to "4", 5 to "9", 7 to "10", 8 to "11", 9 to "12",
            10 to "5", 11 to "6", 21 to "7", 22 to "8",
        ),
    ),
    EMULATOR(
        "EMULATOR", "Emulator (Android generic)",
        "Plain Android gamepad. Best for emulators (RetroArch, Dolphin, PPSSPP…) that let you bind every control yourself.",
        SpoofIdentity("JoynCon Virtual Gamepad", 0x0ee2, 0x0001, 0x0001, "Virtual", "Generic.kl"),
        guideName = "Guide / Home",
        hasMisc = true,
    );

    companion object {
        fun from(id: String): ControllerProfile = values().firstOrNull { it.id == id } ?: EMULATOR
    }
}

private fun psNames(back: String, start: String) = mapOf(
    1 to "Cross", 2 to "Circle", 3 to "Square", 4 to "Triangle", 5 to back, 7 to start,
    8 to "L3", 9 to "R3", 10 to "L1", 11 to "R1", 21 to "L2", 22 to "R2",
)

// Android reads Nintendo pads by position, so the bottom button (Xbox A) is the one printed B, etc.
private fun nintendoNames() = mapOf(
    1 to "B", 2 to "A", 3 to "Y", 4 to "X", 5 to "−", 7 to "+",
    10 to "L", 11 to "R", 21 to "ZL", 22 to "ZR",
)
