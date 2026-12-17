package app.dancebooth

import android.util.Base64
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Minimal client for Kling's official developer API.
 * Auth is a short-lived HS256 JWT built from the user's access key and secret key.
 */
class KlingClient(
    private val baseUrl: String,
    private val accessKey: String,
    private val secretKey: String,
) {
    class ApiException(message: String) : IOException(message)

    data class Task(val id: String, val status: String, val message: String, val url: String?)

    private fun b64url(bytes: ByteArray): String =
        Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)

    private fun token(): String {
        val now = System.currentTimeMillis() / 1000
        val header = b64url("""{"alg":"HS256","typ":"JWT"}""".toByteArray())
        val payload = b64url(
            JSONObject().put("iss", accessKey).put("exp", now + 1800).put("nbf", now - 5)
                .toString().toByteArray()
        )
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secretKey.toByteArray(), "HmacSHA256"))
        val sig = b64url(mac.doFinal("$header.$payload".toByteArray()))
        return "$header.$payload.$sig"
    }

    private fun request(method: String, path: String, body: JSONObject?): JSONObject {
        val conn = URL(baseUrl.trimEnd('/') + path).openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.connectTimeout = 20_000
        conn.readTimeout = 60_000
        conn.setRequestProperty("Authorization", "Bearer " + token())
        conn.setRequestProperty("Content-Type", "application/json")
        if (body != null) {
            conn.doOutput = true
            conn.outputStream.use { it.write(body.toString().toByteArray()) }
        }
        val code = conn.responseCode
        val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
            ?.bufferedReader()?.use { it.readText() } ?: ""
        conn.disconnect()
        val json = try { JSONObject(text) } catch (e: Exception) {
            throw ApiException("Kling answered HTTP $code: ${text.take(200)}")
        }
        if (code !in 200..299 || json.optInt("code", 0) != 0) {
            val msg = json.optString("message").ifBlank { "HTTP $code" }
            throw ApiException(explain(code, msg))
        }
        return json
    }

    private fun explain(code: Int, msg: String): String = when {
        code == 401 -> "Kling rejected your keys ($msg). Check them in Settings."
        code == 429 || msg.contains("balance", true) || msg.contains("insufficient", true) ->
            "Kling says: $msg. Your API account may be out of credits or busy."
        else -> "Kling says: $msg"
    }

    /** Step 1: a new still of the same person standing in the chosen scene. */
    fun submitImage(model: String, photoBase64: String, prompt: String): String {
        val body = JSONObject()
            .put("model_name", model)
            .put("prompt", prompt)
            .put("negative_prompt", "different person, changed face, extra limbs, cropped body, text, watermark")
            .put("image", photoBase64)
            .put("image_reference", "subject")
            .put("image_fidelity", 0.5)
            .put("human_fidelity", 0.65)
            .put("n", 1)
            .put("aspect_ratio", "9:16")
        return request("POST", "/v1/images/generations", body).getJSONObject("data").getString("task_id")
    }

    fun queryImage(taskId: String): Task {
        val data = request("GET", "/v1/images/generations/$taskId", null).getJSONObject("data")
        val url = data.optJSONObject("task_result")?.optJSONArray("images")?.optJSONObject(0)
            ?.optString("url")?.takeIf { it.startsWith("https://") }
        return Task(taskId, data.optString("task_status"), data.optString("task_status_msg"), url)
    }

    /** Step 2: the dance. [image] is base64 or an https URL from step 1. */
    fun submitVideo(model: String, image: String, prompt: String, duration: String): String {
        val body = JSONObject()
            .put("model_name", model)
            .put("image", image)
            .put("prompt", prompt)
            .put("negative_prompt", "distorted face, changed identity, extra limbs, blurry, text, watermark, camera shake")
            .put("duration", duration)
            .put("mode", "std")
        return request("POST", "/v1/videos/image2video", body).getJSONObject("data").getString("task_id")
    }

    fun queryVideo(taskId: String): Task {
        val data = request("GET", "/v1/videos/image2video/$taskId", null).getJSONObject("data")
        val url = data.optJSONObject("task_result")?.optJSONArray("videos")?.optJSONObject(0)
            ?.optString("url")?.takeIf { it.startsWith("https://") }
        return Task(taskId, data.optString("task_status"), data.optString("task_status_msg"), url)
    }
}
