package app.dancebooth

import android.content.Context

class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("dance_booth", Context.MODE_PRIVATE)

    var accessKey: String
        get() = sp.getString("access_key", "") ?: ""
        set(v) = sp.edit().putString("access_key", v.trim()).apply()

    var secretKey: String
        get() = sp.getString("secret_key", "") ?: ""
        set(v) = sp.edit().putString("secret_key", v.trim()).apply()

    var baseUrl: String
        get() = sp.getString("base_url", DEFAULT_BASE) ?: DEFAULT_BASE
        set(v) = sp.edit().putString("base_url", v.trim().ifBlank { DEFAULT_BASE }).apply()

    var model: String
        get() = sp.getString("model", DEFAULT_MODEL) ?: DEFAULT_MODEL
        set(v) = sp.edit().putString("model", v.trim().ifBlank { DEFAULT_MODEL }).apply()

    /** A task still running when the app was closed, so it can be picked up again. */
    var pendingTask: String?
        get() = sp.getString("pending_task", null)
        set(v) = sp.edit().putString("pending_task", v).apply()

    val hasKeys get() = accessKey.isNotBlank() && secretKey.isNotBlank()

    companion object {
        const val DEFAULT_BASE = "https://api-singapore.klingai.com"
        const val DEFAULT_MODEL = "kling-v2-1"
    }
}
