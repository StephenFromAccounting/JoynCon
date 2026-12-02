package com.eastonseidel.joyncon.model

enum class SlotKind { BUTTON, GUIDE, MISC, STICK }

/**
 * One row of the Mapping list: a button on the controller being spoofed. [outputs] are the engine
 * outputs that count as this slot (first one is used when assigning). Order and names follow the
 * standard Xbox layout; [ControllerProfile.names] relabels them for other controllers.
 */
data class OutputSlot(val number: Int, val name: String, val outputs: List<LogicalOutput>, val kind: SlotKind = SlotKind.BUTTON) {
    fun label(profile: ControllerProfile): String {
        val base = if (kind == SlotKind.GUIDE) "Guide (${profile.guideName})" else name
        val alt = profile.names[number]
        return if (alt == null || kind == SlotKind.GUIDE) base else "$base · $alt"
    }

    fun visibleFor(profile: ControllerProfile): Boolean = when (kind) {
        SlotKind.GUIDE -> profile.hasGuide
        SlotKind.MISC -> profile.hasMisc
        else -> true
    }
}

object OutputSlots {
    val all = listOf(
        OutputSlot(1, "A", listOf(LogicalOutput.BUTTON_A)),
        OutputSlot(2, "B", listOf(LogicalOutput.BUTTON_B)),
        OutputSlot(3, "X", listOf(LogicalOutput.BUTTON_X)),
        OutputSlot(4, "Y", listOf(LogicalOutput.BUTTON_Y)),
        OutputSlot(5, "Back / View", listOf(LogicalOutput.BUTTON_MINUS)),
        OutputSlot(6, "Guide", listOf(LogicalOutput.BUTTON_HOME), SlotKind.GUIDE),
        OutputSlot(7, "Start / Menu", listOf(LogicalOutput.BUTTON_PLUS)),
        OutputSlot(8, "Left stick click (LS)", listOf(LogicalOutput.STICK_L_CLICK)),
        OutputSlot(9, "Right stick click (RS)", listOf(LogicalOutput.STICK_R_CLICK)),
        OutputSlot(10, "LB (left bumper)", listOf(LogicalOutput.BUMPER_L)),
        OutputSlot(11, "RB (right bumper)", listOf(LogicalOutput.BUMPER_R)),
        OutputSlot(12, "D-pad Up", listOf(LogicalOutput.DPAD_UP)),
        OutputSlot(13, "D-pad Down", listOf(LogicalOutput.DPAD_DOWN)),
        OutputSlot(14, "D-pad Left", listOf(LogicalOutput.DPAD_LEFT)),
        OutputSlot(15, "D-pad Right", listOf(LogicalOutput.DPAD_RIGHT)),
        OutputSlot(16, "Share / Misc", listOf(LogicalOutput.BUTTON_CAPTURE), SlotKind.MISC),
        OutputSlot(17, "Left stick, left/right", listOf(LogicalOutput.LEFT_STICK_X), SlotKind.STICK),
        OutputSlot(18, "Left stick, up/down", listOf(LogicalOutput.LEFT_STICK_Y), SlotKind.STICK),
        OutputSlot(19, "Right stick, left/right", listOf(LogicalOutput.RIGHT_STICK_X), SlotKind.STICK),
        OutputSlot(20, "Right stick, up/down", listOf(LogicalOutput.RIGHT_STICK_Y), SlotKind.STICK),
        OutputSlot(21, "LT (left trigger)", listOf(LogicalOutput.TRIGGER_ZL_AXIS, LogicalOutput.TRIGGER_ZL)),
        OutputSlot(22, "RT (right trigger)", listOf(LogicalOutput.TRIGGER_ZR_AXIS, LogicalOutput.TRIGGER_ZR)),
    )

    /** Swap Home/Capture outputs (the Guide-from-Capture option). Doing it twice gives back the original. */
    fun swapGuide(entries: List<MappingEntry>): List<MappingEntry> = entries.map {
        when (it.output) {
            LogicalOutput.BUTTON_HOME -> it.copy(output = LogicalOutput.BUTTON_CAPTURE)
            LogicalOutput.BUTTON_CAPTURE -> it.copy(output = LogicalOutput.BUTTON_HOME)
            else -> it
        }
    }

    /**
     * Puts Joy-Con button ([role], [code]) on [slot]. Works on what the user sees ([shown] = entries after
     * the Guide swap); the button that was on the slot moves to wherever the picked button was (a swap),
     * so nothing silently stops working.
     */
    fun assign(shown: List<MappingEntry>, slot: OutputSlot, role: JoyConRole, code: Int): List<MappingEntry> {
        val current = shown.firstOrNull { it.output in slot.outputs }
        val picked = shown.firstOrNull { it.role == role && it.rawType == RawCodeType.KEY && it.rawCode == code }
        if (current != null && current.role == role && current.rawCode == code && current.rawType == RawCodeType.KEY) return shown
        val rest = shown.filterNot { it == current || it == picked }
        val newEntry = MappingEntry(role, RawCodeType.KEY, code, slot.outputs.first())
        val moved = current?.copy(output = picked?.output ?: LogicalOutput.UNMAPPED)
        return rest + newEntry + listOfNotNull(moved)
    }
}
