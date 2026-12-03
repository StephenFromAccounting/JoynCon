package com.eastonseidel.joyncon.shizuku

/**
 * JNI entry for the right Joy-Con's NFC reader (see nfc::scan in joyncon_native.cpp). Kept apart from
 * [UInputBridgeService] so the root one-shot (`RootMain --nfc`) can use it without constructing a
 * bridge, which would kill a running Shizuku bridge.
 */
object NfcNative {
    /** Result JSON: {ok, uid, tagIc, data (540-byte NTAG215 as hex, if read), hidraw, error, log[]}. Blocks for up to [timeoutMs]. */
    fun scanOnce(timeoutMs: Int, readData: Boolean = true): String {
        runCatching { System.loadLibrary("joyncon_native") }
        return runCatching { scan(timeoutMs.coerceIn(1_000, 60_000), readData) }
            .getOrElse { "{\"ok\":false,\"error\":\"" + (it.message ?: "native error").replace("\"", "'") + "\",\"log\":[]}" }
    }

    private external fun scan(timeoutMs: Int, readData: Boolean): String
}
