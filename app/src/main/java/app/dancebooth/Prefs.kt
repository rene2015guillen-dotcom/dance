package app.dancebooth

import android.content.Context
import org.json.JSONObject

class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("dance_booth", Context.MODE_PRIVATE)

    private fun str(key: String, def: String) = sp.getString(key, def) ?: def
    private fun put(key: String, v: String?) = sp.edit().putString(key, v).apply()

    var accessKey: String get() = str("access_key", ""); set(v) = put("access_key", v.trim())
    var secretKey: String get() = str("secret_key", ""); set(v) = put("secret_key", v.trim())
    var baseUrl: String get() = str("base_url", DEFAULT_BASE); set(v) = put("base_url", v.trim().ifBlank { DEFAULT_BASE })
    var videoModel: String get() = str("model", DEFAULT_VIDEO_MODEL); set(v) = put("model", v.trim().ifBlank { DEFAULT_VIDEO_MODEL })
    var imageModel: String get() = str("image_model", DEFAULT_IMAGE_MODEL); set(v) = put("image_model", v.trim().ifBlank { DEFAULT_IMAGE_MODEL })

    /** The job in progress, so it can carry on after the app is closed. */
    var job: JSONObject?
        get() = sp.getString("job", null)?.let { runCatching { JSONObject(it) }.getOrNull() }
        set(v) = put("job", v?.toString())

    val hasKeys get() = accessKey.isNotBlank() && secretKey.isNotBlank()

    companion object {
        const val DEFAULT_BASE = "https://api-singapore.klingai.com"
        const val DEFAULT_VIDEO_MODEL = "kling-v2-1"
        const val DEFAULT_IMAGE_MODEL = "kling-v1-5"
    }
}
