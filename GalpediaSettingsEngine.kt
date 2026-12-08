package com.galpedia.app.settings

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

const val DEFAULT_BIN_DAYS = 8
val BASE_FOLDERS = listOf("Camera", "Screenshot", "Download", "WhatsApp Images")

data class GalpediaSettingsState(
    val binDays: Int = DEFAULT_BIN_DAYS,
    val includeDeviceTrash: Boolean = true,
    val defaultFolder: String = "Camera",
    val gridCols: Int = 3,
    val videoProbe: Boolean = true,
    val confirmDelete: Boolean = true,
    val haptics: Boolean = true,
    val vaultPin: String = "",
    val aiEndpoint: String = "",
    val aiApiKey: String = "",
    val aiModel: String = "gemini-2.5-flash"
)

private object SettingsKeys {
    const val PREFS = "galpedia_folders_prefs"
    const val BIN = "galpedia_bin"
    const val EXTRA = "galpedia_extra_folders"
    const val MOVES = "galpedia_moves"
    const val NAMES = "galpedia_names"
    const val COPIES = "galpedia_copies"
    const val HIDDEN_FOLDERS = "galpedia_hidden_folders"
    const val PURGED = "galpedia_purged"
    const val VIDEO_POS = "galpedia_video_pos"
    const val SETTINGS = "galpedia_settings"
    const val AI_ENDPOINT = "galpedia_ai_endpoint"
    const val AI_API_KEY = "galpedia_ai_api_key"
    const val AI_MODEL = "galpedia_ai_model"
}

data class SettingsStats(
    val estMb: String,
    val totalItems: Int,
    val binCount: Int,
    val folderCount: Int,
    val hiddenCount: Int,
    val meterFraction: Float
)

class GalpediaSettingsRepository(private val context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences(SettingsKeys.PREFS, Context.MODE_PRIVATE)

    fun loadSettings(): GalpediaSettingsState {
        val raw = prefs.getString(SettingsKeys.SETTINGS, null)
        val obj = try {
            if (raw != null) JSONObject(raw) else JSONObject()
        } catch (_: Exception) {
            JSONObject()
        }

        val syncedEndpoint = prefs.getString(SettingsKeys.AI_ENDPOINT, null)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: obj.optString("aiEndpoint", "").trim()

        val syncedKey = prefs.getString(SettingsKeys.AI_API_KEY, null)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: obj.optString("aiApiKey", "").trim()

        val syncedModel = prefs.getString(SettingsKeys.AI_MODEL, null)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: obj.optString("aiModel", "gemini-2.5-flash").trim().ifEmpty { "gemini-2.5-flash" }

        return GalpediaSettingsState(
            binDays = obj.optInt("binDays", DEFAULT_BIN_DAYS).coerceIn(1, 90),
            includeDeviceTrash = obj.optBoolean("includeDeviceTrash", true),
            defaultFolder = obj.optString("defaultFolder", "Camera").ifBlank { "Camera" },
            gridCols = obj.optInt("gridCols", 3).coerceIn(2, 4),
            videoProbe = obj.optBoolean("videoProbe", true),
            confirmDelete = obj.optBoolean("confirmDelete", true),
            haptics = obj.optBoolean("haptics", true),
            vaultPin = obj.optString("vaultPin", ""),
            aiEndpoint = syncedEndpoint,
            aiApiKey = syncedKey,
            aiModel = syncedModel
        )
    }

    fun saveSettings(state: GalpediaSettingsState) {
        val cleanModel = state.aiModel.trim().ifEmpty { "gemini-2.5-flash" }
        val obj = JSONObject()
            .put("binDays", state.binDays)
            .put("includeDeviceTrash", state.includeDeviceTrash)
            .put("defaultFolder", state.defaultFolder)
            .put("gridCols", state.gridCols)
            .put("videoProbe", state.videoProbe)
            .put("confirmDelete", state.confirmDelete)
            .put("haptics", state.haptics)
            .put("vaultPin", state.vaultPin)
            .put("aiEndpoint", state.aiEndpoint.trim())
            .put("aiApiKey", state.aiApiKey.trim())
            .put("aiModel", cleanModel)

        prefs.edit()
            .putString(SettingsKeys.SETTINGS, obj.toString())
            .putString(SettingsKeys.AI_ENDPOINT, state.aiEndpoint.trim())
            .putString(SettingsKeys.AI_API_KEY, state.aiApiKey.trim())
            .putString(SettingsKeys.AI_MODEL, cleanModel)
            .apply()
    }

    fun folderNames(): List<String> {
        val hidden = getHiddenFolders().toSet()
        val extra = readStringArray(SettingsKeys.EXTRA)
        val all = LinkedHashSet<String>()
        all.addAll(BASE_FOLDERS)
        all.addAll(extra)
        return all.filterNot { hidden.contains(it) }
    }

    fun hiddenFolders(): List<String> = getHiddenFolders()

    fun unhideFolder(name: String) {
        val next = getHiddenFolders().filterNot { it.equals(name, ignoreCase = true) }
        val arr = JSONArray()
        next.forEach { arr.put(it) }
        prefs.edit().putString(SettingsKeys.HIDDEN_FOLDERS, arr.toString()).apply()
    }

    fun stats(): SettingsStats {
        val bin = readArray(SettingsKeys.BIN)
        val copies = readArray(SettingsKeys.COPIES)
        val hidden = getHiddenFolders()
        val folders = folderNames()

        val totalItems = 22 + copies.length()
        val estKb = (20 * 1100) + (92160 * 2) + (copies.length() * 1400) + (bin.length() * 950)
        val estMb = String.format(java.util.Locale.US, "%.1f", estKb / 1024.0)
        val frac = ((estKb / (512.0 * 1024.0)).toFloat()).coerceIn(0.08f, 1f)

        return SettingsStats(
            estMb = estMb,
            totalItems = totalItems,
            binCount = bin.length(),
            folderCount = folders.size,
            hiddenCount = hidden.size,
            meterFraction = frac
        )
    }

    fun exportSnapshotJson(): String {
        val root = JSONObject()
            .put("settings", JSONObject(prefs.getString(SettingsKeys.SETTINGS, "{}") ?: "{}"))
            .put("bin", readArray(SettingsKeys.BIN))
            .put("extraFolders", readArray(SettingsKeys.EXTRA))
            .put("hiddenFolders", readArray(SettingsKeys.HIDDEN_FOLDERS))
            .put("moves", readObject(SettingsKeys.MOVES))
            .put("names", readObject(SettingsKeys.NAMES))
            .put("purged", readArray(SettingsKeys.PURGED))
            .put("aiEndpoint", prefs.getString(SettingsKeys.AI_ENDPOINT, "") ?: "")
            .put("aiModel", prefs.getString(SettingsKeys.AI_MODEL, "gemini-2.5-flash") ?: "gemini-2.5-flash")
        return root.toString(2)
    }

    fun seedSampleBin() {
        val now = System.currentTimeMillis()
        val arr = JSONArray()
            .put(JSONObject().put("id", 1).put("deletedAt", now - 2L * 86_400_000L))
            .put(JSONObject().put("id", 2).put("deletedAt", now - 7L * 86_400_000L - 43_200_000L))
            .put(JSONObject().put("id", 101).put("deletedAt", now - 1L * 86_400_000L))
        prefs.edit().putString(SettingsKeys.BIN, arr.toString()).apply()
    }

    fun resetAllPreferences() {
        prefs.edit()
            .remove(SettingsKeys.BIN)
            .remove(SettingsKeys.EXTRA)
            .remove(SettingsKeys.MOVES)
            .remove(SettingsKeys.NAMES)
            .remove(SettingsKeys.COPIES)
            .remove(SettingsKeys.HIDDEN_FOLDERS)
            .remove(SettingsKeys.PURGED)
            .remove(SettingsKeys.VIDEO_POS)
            .remove(SettingsKeys.SETTINGS)
            .remove(SettingsKeys.AI_ENDPOINT)
            .remove(SettingsKeys.AI_API_KEY)
            .remove(SettingsKeys.AI_MODEL)
            .apply()
    }

    private fun getHiddenFolders(): List<String> = readStringArray(SettingsKeys.HIDDEN_FOLDERS)

    private fun readStringArray(key: String): List<String> {
        val arr = readArray(key)
        val out = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val s = arr.optString(i, "").trim()
            if (s.isNotEmpty()) out.add(s)
        }
        return out
    }

    private fun readArray(key: String): JSONArray {
        val raw = prefs.getString(key, null) ?: return JSONArray()
        return try { JSONArray(raw) } catch (_: Exception) { JSONArray() }
    }

    private fun readObject(key: String): JSONObject {
        val raw = prefs.getString(key, null) ?: return JSONObject()
        return try { JSONObject(raw) } catch (_: Exception) { JSONObject() }
    }
}
