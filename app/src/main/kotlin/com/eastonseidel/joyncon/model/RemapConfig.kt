package com.eastonseidel.joyncon.model

import kotlinx.serialization.Serializable

@Serializable
data class MappingEntry(
    val role: JoyConRole,
    val rawType: RawCodeType,
    val rawCode: Int,
    val output: LogicalOutput,
)

@Serializable
data class StickCalibration(
    val deadzonePercent: Int = 12,
    val invertX: Boolean = false,
    val invertY: Boolean = false,
)

@Serializable
data class RemapConfig(
    val entries: List<MappingEntry> = emptyList(),
    val leftStickCalibration: StickCalibration = StickCalibration(),
    val rightStickCalibration: StickCalibration = StickCalibration(),
    /** "ANDROID" = right stick on ABS_Z/RZ, triggers on BRAKE/GAS (what Android/Steam Link expect). "LINUX" = old layout. */
    val axisLayout: String = "ANDROID",
    /** Controller translation profile id (see ControllerProfile). */
    val profile: String = "EMULATOR",
    /** Old single setting (root6): Capture is Guide. Used as the default for profiles without their own choice. */
    val guideOnCapture: Boolean = false,
    /** Per profile id: "HOME" or "CAPTURE" — which Joy-Con button is that controller's Guide (Xbox / PS / Home) button. */
    val guideSource: Map<String, String> = emptyMap(),
    /** Which Joy-Con's gyro/accelerometer the merged controller reports: "RIGHT", "LEFT" or "OFF". */
    val gyro: String = "RIGHT",
) {
    /** True when, for [profileId], Capture is Guide and Home takes Capture's place. */
    fun guideFromCapture(profileId: String = profile): Boolean =
        guideSource[profileId]?.let { it == "CAPTURE" } ?: guideOnCapture

    fun withGuideFromCapture(onCapture: Boolean, profileId: String = profile): RemapConfig =
        copy(guideSource = guideSource + (profileId to if (onCapture) "CAPTURE" else "HOME"))

    fun outputFor(role: JoyConRole, type: RawCodeType, code: Int): LogicalOutput =
        entries.firstOrNull { it.role == role && it.rawType == type && it.rawCode == code }?.output
            ?: LogicalOutput.UNMAPPED

    fun with(entry: MappingEntry): RemapConfig {
        val filtered = entries.filterNot { it.role == entry.role && it.rawType == entry.rawType && it.rawCode == entry.rawCode }
        return copy(entries = filtered + entry)
    }
}
