package com.eastonseidel.joyncon.shizuku

/**
 * Shell commands that show every link of the gyro chain. Shared by the Shizuku bridge (runs as shell)
 * and the root engine (runs through su); [run] executes one command and returns its output.
 */
object GyroReport {
    fun build(run: (String) -> String): String = buildString {
        fun section(title: String, cmd: String) {
            appendLine("-- $title --")
            appendLine(run(cmd).trim().ifBlank { "(nothing)" })
            appendLine()
        }
        appendLine("== JoynCon gyro report ==")
        section("Joy-Con motion nodes (kernel)", "getevent -lp 2>/dev/null | grep -B1 -A14 'IMU' | grep -E 'add device|name:|ABS_(X|Y|Z|RX|RY|RZ)|INPUT_PROP' | head -40")
        section("Virtual controller + IMU as Android sees them",
            "dumpsys input 2>/dev/null | grep -E '^ +[0-9]+: |Identifier:|KeyLayoutFile:|Sources:|Classes:|Sensor' | grep -B3 -A4 -iE 'IMU|JoynCon|Pro Controller|Wireless Controller|X-Box|Dual Action|PLAYSTATION|Wii' | head -60")
        section("Android sensor lists on input devices", "dumpsys input 2>/dev/null | grep -iE -A3 'sensor' | head -40")
        section("Custom layouts in /data/system/devices/keylayout", "ls -l /data/system/devices/keylayout 2>&1")
        appendLine("Android only gives a controller a gyro when its key layout (.kl) has 'sensor' lines.")
        appendLine("Built in with them: PS5 (054c:0ce6) and PS3 (054c:0268 v8111). Root can add them to any profile (Fix gyro for games).")
    }
}
