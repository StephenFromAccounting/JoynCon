package com.eastonseidel.joyncon.model

import kotlinx.serialization.Serializable

enum class RawCodeType { KEY, ABS }

@Serializable
data class RawCode(
    val type: RawCodeType,
    val code: Int,
    /** Linux kernel constant name, e.g. "BTN_SOUTH" or "ABS_RX", as reported by the native evdev scanner. */
    val kernelName: String,
)

enum class JoyConRole { LEFT, RIGHT }

/** The unified output layout JoynCon presents through the virtual /dev/uinput gamepad. */
enum class LogicalOutput(val label: String) {
    BUTTON_A("A"),
    BUTTON_B("B"),
    BUTTON_X("X"),
    BUTTON_Y("Y"),
    BUMPER_L("LB (left bumper)"),
    BUMPER_R("RB (right bumper)"),
    TRIGGER_ZL("LT (left trigger, button only)"),
    TRIGGER_ZR("RT (right trigger, button only)"),
    /**
     * Same physical ZL/ZR press, but written to the virtual gamepad as a full-swing analog trigger
     * axis (kernel ABS_BRAKE/ABS_GAS in the default Android layout, ABS_Z/ABS_RZ in the Linux layout) instead of a button (BTN_TL2/BTN_TR2). Some games — Unity's default
     * Android gamepad profile included — read shoulder triggers as AXIS_LTRIGGER/AXIS_RTRIGGER only
     * and never see a plain button press there, even though Joy-Cons don't have pressure-sensitive
     * triggers to begin with (it's just digital press -> 0 or max).
     */
    TRIGGER_ZL_AXIS("LT (left trigger)"),
    TRIGGER_ZR_AXIS("RT (right trigger)"),
    BUTTON_MINUS("Back / View"),
    BUTTON_PLUS("Start / Menu"),
    BUTTON_HOME("Guide"),
    BUTTON_CAPTURE("Share / Misc"),
    STICK_L_CLICK("Left stick click (LS)"),
    STICK_R_CLICK("Right stick click (RS)"),
    RAIL_SL_LEFT("SL (left rail)"),
    RAIL_SR_LEFT("SR (left rail)"),
    RAIL_SL_RIGHT("SL (right rail)"),
    RAIL_SR_RIGHT("SR (right rail)"),
    DPAD_UP("D-pad Up"),
    DPAD_DOWN("D-pad Down"),
    DPAD_LEFT("D-pad Left"),
    DPAD_RIGHT("D-pad Right"),
    LEFT_STICK_X("Left stick X"),
    LEFT_STICK_Y("Left stick Y"),
    RIGHT_STICK_X("Right stick X"),
    RIGHT_STICK_Y("Right stick Y"),
    UNMAPPED("Unmapped");

    val isAxis: Boolean
        get() = this == LEFT_STICK_X || this == LEFT_STICK_Y || this == RIGHT_STICK_X || this == RIGHT_STICK_Y ||
            this == TRIGGER_ZL_AXIS || this == TRIGGER_ZR_AXIS
}
