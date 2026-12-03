package com.eastonseidel.joyncon.data

import com.eastonseidel.joyncon.model.JoyConRole
import com.eastonseidel.joyncon.model.LogicalOutput
import com.eastonseidel.joyncon.model.MappingEntry
import com.eastonseidel.joyncon.model.OutputSlots
import com.eastonseidel.joyncon.model.RawCodeType
import com.eastonseidel.joyncon.model.RemapConfig
import com.eastonseidel.joyncon.model.StickCalibration
import org.json.JSONArray
import org.json.JSONObject

/** Wire format shared with the native merge loop (see app/src/main/cpp/joyncon_native.cpp). */
object MappingJson {

    val STICK_OUTPUTS = setOf(
        LogicalOutput.LEFT_STICK_X, LogicalOutput.LEFT_STICK_Y, LogicalOutput.RIGHT_STICK_X, LogicalOutput.RIGHT_STICK_Y,
    )

    /** The sticks aren't mappable: left stick is always the left stick, right stick always the right stick. */
    val FIXED_STICKS = listOf(
        MappingEntry(JoyConRole.LEFT, RawCodeType.ABS, 0x00, LogicalOutput.LEFT_STICK_X),
        MappingEntry(JoyConRole.LEFT, RawCodeType.ABS, 0x01, LogicalOutput.LEFT_STICK_Y),
        MappingEntry(JoyConRole.RIGHT, RawCodeType.ABS, 0x03, LogicalOutput.RIGHT_STICK_X),
        MappingEntry(JoyConRole.RIGHT, RawCodeType.ABS, 0x04, LogicalOutput.RIGHT_STICK_Y),
    )

    /**
     * What the engine actually gets: any stick mapping in the saved config (including a swapped
     * left/right) is thrown away and replaced by [FIXED_STICKS]; then, if the current profile takes
     * Guide from Capture, Home and Capture swap.
     */
    fun effectiveEntries(config: RemapConfig): List<MappingEntry> = shownButtons(config) + FIXED_STICKS

    /** Button entries as the user sees them (sticks removed, Guide swap applied). */
    fun shownButtons(config: RemapConfig): List<MappingEntry> {
        val buttons = config.entries.filterNot { e ->
            e.output in STICK_OUTPUTS || FIXED_STICKS.any { it.role == e.role && it.rawType == e.rawType && it.rawCode == e.rawCode }
        }
        return if (config.guideFromCapture()) OutputSlots.swapGuide(buttons) else buttons
    }

    /** Saves edits made on [shownButtons] back into the config (undoes the Guide swap, keeps sticks fixed). */
    fun fromShown(config: RemapConfig, shown: List<MappingEntry>): RemapConfig =
        config.copy(entries = (if (config.guideFromCapture()) OutputSlots.swapGuide(shown) else shown) + FIXED_STICKS)

    fun encode(config: RemapConfig): String {
        val entries = JSONArray()
        for (entry in effectiveEntries(config)) {
            entries.put(
                JSONObject().apply {
                    put("role", entry.role.name)
                    put("rawType", entry.rawType.name)
                    put("rawCode", entry.rawCode)
                    put("output", entry.output.name)
                }
            )
        }
        return JSONObject().apply {
            put("entries", entries)
            put("leftCal", calJson(config.leftStickCalibration))
            put("rightCal", calJson(config.rightStickCalibration))
            put("axisLayout", config.axisLayout)
            put("profile", config.profile)
            put("gyro", config.gyro)
        }.toString()
    }

    // Sticks are fixed, so no inversion: any invert left over from an older guided setup is ignored.
    private fun calJson(cal: StickCalibration) = JSONObject().apply {
        put("deadzone", cal.deadzonePercent)
        put("invertX", false)
        put("invertY", false)
    }
}
