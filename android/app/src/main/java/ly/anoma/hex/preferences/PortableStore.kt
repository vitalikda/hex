package ly.anoma.hex.preferences

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

/**
 * One durable snapshot for imported typing and speech preferences. Ordinary settings retain their
 * existing stores. A normal edit records the generation it supersedes alongside the edited value.
 */
internal class PortableStore private constructor(private val file: File) {
    private data class Imported(val generation: String, val value: Any?)

    @Volatile private var imported = read()
    private val main = Handler(Looper.getMainLooper())
    private val listeners = mutableSetOf<(Set<String>) -> Unit>()
    private val changes = MutableStateFlow(0)
    val revision = changes.asStateFlow()

    fun addListener(listener: (Set<String>) -> Unit) { listeners.add(listener) }
    fun removeListener(listener: (Set<String>) -> Unit) { listeners.remove(listener) }

    fun boolean(group: String, prefs: SharedPreferences, key: String, default: Boolean): Boolean =
        effective(group, prefs, key)?.value as? Boolean ?: prefs.getBoolean(key, default)

    fun int(group: String, prefs: SharedPreferences, key: String, default: Int): Int =
        effective(group, prefs, key)?.value as? Int ?: prefs.getInt(key, default)

    fun string(group: String, prefs: SharedPreferences, key: String, default: String?): String? {
        val entry = effective(group, prefs, key)
        return if (entry != null) entry.value as? String else prefs.getString(key, default)
    }

    private fun effective(group: String, prefs: SharedPreferences, key: String): Imported? =
        imported["$group.$key"]?.takeUnless { it.generation == prefs.getString(marker(key), null) }

    @Synchronized
    fun edit(group: String, prefs: SharedPreferences, key: String, write: (SharedPreferences.Editor) -> Unit) {
        val editor = prefs.edit()
        write(editor)
        imported["$group.$key"]?.let { editor.putString(marker(key), it.generation) }
        editor.apply()
    }

    @Synchronized
    @Throws(IOException::class)
    fun applyImport(changes: Map<String, Any?>) {
        if (changes.isEmpty()) return
        require(changes.values.all { it == null || it is Boolean || it is String || it is Int })
        val generation = UUID.randomUUID().toString()
        val next = imported + changes.mapValues { Imported(generation, it.value) }
        val json = JSONObject()
        next.forEach { (key, entry) ->
            json.put(key, JSONObject().put("generation", entry.generation).put("value", entry.value ?: JSONObject.NULL))
        }
        // Write beside the destination so rename publishes the entire batch or the old file remains.
        val temp = File.createTempFile("transfer-", ".tmp", file.parentFile)
        try {
            FileOutputStream(temp).use { out ->
                out.write(json.toString().toByteArray(Charsets.UTF_8))
                out.fd.sync()
            }
            Files.move(temp.toPath(), file.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
        } finally {
            temp.delete()
        }
        imported = next
        this.changes.value++
        val keys = changes.keys.toSet()
        main.post { listeners.toList().forEach { it(keys) } }
    }

    private fun read(): Map<String, Imported> {
        if (!file.exists()) return emptyMap()
        return try {
            val json = JSONObject(file.readText())
            json.keys().asSequence().associateWith { key ->
                val entry = json.getJSONObject(key)
                Imported(entry.getString("generation"), if (entry.isNull("value")) null else entry.get("value"))
            }
        } catch (error: Exception) {
            Log.w("PortableStore", "Could not read imported preferences: ${error.javaClass.simpleName}")
            emptyMap()
        }
    }

    companion object {
        @Volatile private var instance: PortableStore? = null

        fun get(context: Context): PortableStore = instance ?: synchronized(this) {
            instance ?: PortableStore(File(context.applicationContext.filesDir, "portable-preferences.json"))
                .also { instance = it }
        }

        private const val MARKER_PREFIX = "portableOverride."
        private fun marker(key: String): String = MARKER_PREFIX + key
        fun settingKey(key: String?): String? = key?.removePrefix(MARKER_PREFIX)
    }
}
