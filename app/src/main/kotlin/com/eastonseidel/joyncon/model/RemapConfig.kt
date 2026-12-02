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
    /** Controller translation profile: "EMULATOR", "XBOX", "PS4" or "PS5" (see ControllerProfile). */
    val profile: String = "EMULATOR",
    /** When true, Capture (screenshot) is the Steam / Guide button and Home takes Capture's place. */
    val guideOnCapture: Boolean = false,
) {
    fun outputFor(role: JoyConRole, type: RawCodeType, code: Int): LogicalOutput =
        entries.firstOrNull { it.role == role && it.rawType == type && it.rawCode == code }?.output
            ?: LogicalOutput.UNMAPPED

    fun with(entry: MappingEntry): RemapConfig {
        val filtered = entries.filterNot { it.role == entry.role && it.rawType == entry.rawType && it.rawCode == entry.rawCode }
        return copy(entries = filtered + entry)
    }
}
