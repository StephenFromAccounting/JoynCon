package com.eastonseidel.joyncon.model

/** Mirrors the small lookup table in joyncon_native.cpp, purely for display in the Remap UI. */
object KernelCodeNames {
    private val keyNames = mapOf(
        0x130 to "BTN_SOUTH", 0x131 to "BTN_EAST", 0x132 to "BTN_C", 0x133 to "BTN_NORTH",
        0x134 to "BTN_WEST", 0x135 to "BTN_Z", 0x136 to "BTN_TL", 0x137 to "BTN_TR",
        0x138 to "BTN_TL2", 0x139 to "BTN_TR2", 0x13a to "BTN_SELECT", 0x13b to "BTN_START",
        0x13c to "BTN_MODE", 0x13d to "BTN_THUMBL", 0x13e to "BTN_THUMBR",
        0x220 to "BTN_DPAD_UP", 0x221 to "BTN_DPAD_DOWN", 0x222 to "BTN_DPAD_LEFT", 0x223 to "BTN_DPAD_RIGHT",
        0x2c0 to "BTN_TRIGGER_HAPPY1", 0x2c1 to "BTN_TRIGGER_HAPPY2",
        0x2c2 to "BTN_TRIGGER_HAPPY3", 0x2c3 to "BTN_TRIGGER_HAPPY4",
    )

    private val absNames = mapOf(
        0x00 to "ABS_X", 0x01 to "ABS_Y", 0x02 to "ABS_Z", 0x03 to "ABS_RX", 0x04 to "ABS_RY",
        0x05 to "ABS_RZ", 0x10 to "ABS_HAT0X", 0x11 to "ABS_HAT0Y",
    )

    fun keyName(code: Int) = keyNames[code] ?: "KEY_$code"
    fun absName(code: Int) = absNames[code] ?: "ABS_$code"

    fun nameFor(type: RawCodeType, code: Int) = if (type == RawCodeType.KEY) keyName(code) else absName(code)

    /**
     * Plain names for the Joy-Con controls as printed on them (hid-nintendo uses Nintendo's
     * positions: B = BTN_SOUTH, A = BTN_EAST, X = BTN_NORTH, Y = BTN_WEST), e.g. BTN_START -> START.
     */
    private val friendlyKeys = mapOf(
        0x130 to "B", 0x131 to "A", 0x133 to "X", 0x134 to "Y",
        0x135 to "CAPTURE", 0x136 to "L (bumper)", 0x137 to "R (bumper)", 0x138 to "ZL (left trigger)", 0x139 to "ZR (right trigger)",
        0x13a to "SELECT", 0x13b to "START", 0x13c to "HOME",
        0x13d to "LEFT STICK CLICK", 0x13e to "RIGHT STICK CLICK",
        0x220 to "D-PAD UP", 0x221 to "D-PAD DOWN", 0x222 to "D-PAD LEFT", 0x223 to "D-PAD RIGHT",
        0x2c0 to "SL (LEFT)", 0x2c1 to "SR (LEFT)", 0x2c2 to "SL (RIGHT)", 0x2c3 to "SR (RIGHT)",
    )
    private val friendlyAbs = mapOf(
        0x00 to "LEFT STICK X", 0x01 to "LEFT STICK Y", 0x03 to "RIGHT STICK X", 0x04 to "RIGHT STICK Y",
        0x10 to "D-PAD X", 0x11 to "D-PAD Y",
    )

    fun friendly(type: RawCodeType, code: Int): String =
        if (type == RawCodeType.KEY) {
            friendlyKeys[code] ?: keyName(code).removePrefix("BTN_").removePrefix("KEY_").replace('_', ' ')
        } else {
            friendlyAbs[code] ?: absName(code).removePrefix("ABS_").replace('_', ' ')
        }
}
