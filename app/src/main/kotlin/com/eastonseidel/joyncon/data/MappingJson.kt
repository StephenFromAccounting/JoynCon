package com.eastonseidel.joyncon.data

import com.eastonseidel.joyncon.model.JoyConRole
import com.eastonseidel.joyncon.model.LogicalOutput
import com.eastonseidel.joyncon.model.MappingEntry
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
     * left/right) is thrown away and replaced by [FIXED_STICKS]; then, if [RemapConfig.guideOnCapture]
     * is ticked, Home and Capture swap so Capture is the Steam / Guide button.
     */
    fun effectiveEntries(config: RemapConfig): List<MappingEntry> {
        val buttons = config.entries.filterNot { e ->
            e.output in STICK_OUTPUTS || FIXED_STICKS.any { it.role == e.role && it.rawType == e.rawType && it.rawCode == e.rawCode }
        }
        val all = buttons + FIXED_STICKS
        if (!config.guideOnCapture) return all
        return all.map {
            when (it.output) {
                LogicalOutput.BUTTON_HOME -> it.copy(output = LogicalOutput.BUTTON_CAPTURE)
                LogicalOutput.BUTTON_CAPTURE -> it.copy(output = LogicalOutput.BUTTON_HOME)
                else -> it
            }
        }
    }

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
        }.toString()
    }

    // Sticks are fixed, so no inversion: any invert left over from an older guided setup is ignored.
    private fun calJson(cal: StickCalibration) = JSONObject().apply {
        put("deadzone", cal.deadzonePercent)
        put("invertX", false)
        put("invertY", false)
    }
}
