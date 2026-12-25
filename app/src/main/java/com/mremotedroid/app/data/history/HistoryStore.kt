package com.mremotedroid.app.data.history

import android.content.Context
import com.mremotedroid.app.data.crypto.CredentialCrypto
import com.mremotedroid.app.data.settings.AppSettings
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class HistoryKind { PASTE, COMMAND, CONNECT }

/** One thing sent to a machine: pasted text, a saved command, or a connection. */
data class HistoryEntry(
    val id: String,
    val at: Long,
    val kind: HistoryKind,
    val machine: String,
    val text: String,
)

/**
 * What was sent to the machines: pasted text, saved commands and connections, newest first
 * in the screen. Typed keys are never recorded, because a password can be typed into a
 * session.
 *
 * Each entry is one JSON object encrypted with the Keystore key that also protects the
 * passwords, so nothing readable is left on the device. The file is excluded from backups
 * (see data_extraction_rules.xml). It keeps at most [MAX_ENTRIES] entries, and the user can
 * clear it or switch it off in Settings.
 */
class HistoryStore private constructor(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("history", Context.MODE_PRIVATE)
    private val settings = AppSettings(context.applicationContext)

    @Synchronized
    fun add(kind: HistoryKind, machine: String, text: String) {
        if (!settings.historyEnabled) return
        val blob = JSONObject()
            .put("id", UUID.randomUUID().toString())
            .put("at", System.currentTimeMillis())
            .put("kind", kind.name)
            .put("machine", machine)
            .put("text", text)
            .toString()
        val array = read()
        array.put(CredentialCrypto.encrypt(blob))
        // drop the oldest entries beyond the limit
        val kept = JSONArray()
        for (i in maxOf(0, array.length() - MAX_ENTRIES) until array.length()) kept.put(array.get(i))
        prefs.edit().putString(KEY, kept.toString()).apply()
    }

    /** Newest first. Entries that cannot be decrypted are skipped. */
    @Synchronized
    fun entries(): List<HistoryEntry> {
        val array = read()
        return (0 until array.length()).mapNotNull { i ->
            runCatching {
                val json = JSONObject(CredentialCrypto.decrypt(array.getString(i)))
                HistoryEntry(
                    id = json.getString("id"),
                    at = json.getLong("at"),
                    kind = HistoryKind.valueOf(json.getString("kind")),
                    machine = json.getString("machine"),
                    text = json.getString("text"),
                )
            }.getOrNull()
        }.sortedByDescending { it.at }
    }

    @Synchronized
    fun clear() {
        prefs.edit().remove(KEY).apply()
    }

    private fun read(): JSONArray = runCatching { JSONArray(prefs.getString(KEY, "[]")) }.getOrElse { JSONArray() }

    companion object {
        private const val KEY = "entries"
        const val MAX_ENTRIES = 300

        @Volatile private var instance: HistoryStore? = null

        fun get(context: Context): HistoryStore =
            instance ?: synchronized(this) { instance ?: HistoryStore(context).also { instance = it } }
    }
}
