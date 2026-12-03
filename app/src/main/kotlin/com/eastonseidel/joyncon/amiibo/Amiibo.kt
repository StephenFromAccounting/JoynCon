package com.eastonseidel.joyncon.amiibo

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject

/** What an NTAG215 dump says about the amiibo (the unencrypted model info, bytes 84-91). */
data class AmiiboInfo(
    val idHex: String,            // 16 hex digits, e.g. 0438000103000502
    val name: String?,
    val character: String?,
    val gameSeries: String?,
    val amiiboSeries: String?,
    val type: String,
)

/**
 * Amiibo identification and dumps. The name list is the AmiiboAPI database published on GitHub
 * (N3evin/AmiiboAPI, database/amiibo.json), downloaded once and cached in the app's files. It's only
 * used for names; the ID itself comes straight from the tag. Dumps are saved as 540-byte .bin files,
 * the usual format for amiibo backups. Nothing is decrypted or written to a tag.
 */
object Amiibo {
    const val DB_URL = "https://raw.githubusercontent.com/N3evin/AmiiboAPI/master/database/amiibo.json"
    private const val DB_FILE = "amiibo_db.json"
    private var db: JSONObject? = null

    fun hexToBytes(hex: String): ByteArray = ByteArray(hex.length / 2) { hex.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    /** The amiibo ID from a 540-byte dump, or null if it doesn't look like an amiibo. */
    fun idOf(dump: ByteArray): String? {
        if (dump.size < 540) return null
        val id = dump.copyOfRange(84, 92)
        if (id[7].toInt() != 0x02) return null // every amiibo ID ends in 02
        return id.joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }

    /** Cached name list; downloads it the first time (or when [refresh]). Blocking: call off the main thread. */
    fun database(context: Context, refresh: Boolean = false): JSONObject? {
        if (!refresh) db?.let { return it }
        val file = File(context.filesDir, DB_FILE)
        if (refresh || !file.exists()) {
            runCatching {
                val c = URL(DB_URL).openConnection() as HttpURLConnection
                c.connectTimeout = 10_000
                c.readTimeout = 20_000
                val text = c.inputStream.bufferedReader().use { it.readText() }
                JSONObject(text) // only keep it if it parses
                file.writeText(text)
            }
        }
        db = runCatching { JSONObject(file.readText()) }.getOrNull()
        return db
    }

    fun identify(context: Context, idHex: String): AmiiboInfo {
        val d = database(context)
        fun look(section: String, key: String) = d?.optJSONObject(section)?.optJSONObject(key)?.optString("name")
            ?: d?.optJSONObject(section)?.optString(key)?.takeIf { it.isNotBlank() }
        val typeKey = "0x" + idHex.substring(6, 8)
        return AmiiboInfo(
            idHex = idHex,
            name = d?.optJSONObject("amiibos")?.optJSONObject("0x$idHex")?.optString("name")?.takeIf { it.isNotBlank() },
            character = look("characters", "0x" + idHex.substring(0, 4)),
            gameSeries = look("game_series", "0x" + idHex.substring(0, 3)),
            amiiboSeries = look("amiibo_series", "0x" + idHex.substring(12, 14)),
            type = look("types", typeKey) ?: when (idHex.substring(6, 8)) {
                "00" -> "Figure"; "01" -> "Card"; "02" -> "Yarn"; "03" -> "Band"; else -> "Type $typeKey"
            },
        )
    }

    /** Saves the dump to Downloads/JoynCon/amiibo/<name>_<uid>.bin. Returns where it went. */
    fun save(context: Context, dump: ByteArray, name: String?, uid: String): String {
        val safe = (name ?: "amiibo").replace(Regex("[^A-Za-z0-9 _.-]"), "").trim().ifBlank { "amiibo" }
        val fileName = "${safe}_${uid.replace(":", "")}.bin"
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, "application/octet-stream")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/JoynCon/amiibo")
            }
            val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Android refused to create the file")
            context.contentResolver.openOutputStream(uri)!!.use { it.write(dump) }
            "Downloads/JoynCon/amiibo/$fileName"
        } else {
            val dir = File(context.getExternalFilesDir(null), "amiibo").apply { mkdirs() }
            File(dir, fileName).writeBytes(dump)
            "${dir.absolutePath}/$fileName"
        }
    }
}
