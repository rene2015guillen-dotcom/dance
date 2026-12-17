package app.dancebooth

import android.app.Activity
import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Base64
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.MediaController
import android.widget.ProgressBar
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.VideoView
import androidx.core.content.FileProvider
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.URL
import java.util.concurrent.Executors

class MainActivity : Activity() {

    private data class Style(val id: Int, val prompt: String)

    private val base = "Keep the person's face, body, hair, outfit and background exactly as in the photo. " +
        "Show the full body, steady camera, smooth natural motion, upbeat and joyful."

    private val styles = listOf(
        Style(R.id.stylePop, "The person dances an original high-energy late-1990s teen-pop routine: sharp shoulder pops, hip sways, crisp arm waves, a quick spin and a confident final pose."),
        Style(R.id.styleHipHop, "The person dances an original relaxed hip-hop groove: bouncy two-steps, body rolls, arm swings and a cool head nod, ending in a playful pose."),
        Style(R.id.styleDisco, "The person dances an original disco routine: pointing up and down, side steps, rolling arms and a twirl, ending with a sparkly pose."),
        Style(R.id.styleFree, "The person dances an original carefree freestyle: bouncing, waving arms, spinning and laughing, full of fun."),
    )

    private lateinit var prefs: Prefs
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    private lateinit var photo: ImageView
    private lateinit var placeholder: TextView
    private lateinit var styleGroup: RadioGroup
    private lateinit var durationGroup: RadioGroup
    private lateinit var consent: CheckBox
    private lateinit var go: Button
    private lateinit var status: TextView
    private lateinit var progress: ProgressBar
    private lateinit var video: VideoView
    private lateinit var resultRow: View

    private var photoUri: Uri? = null
    private var savedFile: File? = null
    private var polling = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        prefs = Prefs(this)

        photo = findViewById(R.id.photo)
        placeholder = findViewById(R.id.placeholder)
        styleGroup = findViewById(R.id.styleGroup)
        durationGroup = findViewById(R.id.durationGroup)
        consent = findViewById(R.id.consent)
        go = findViewById(R.id.go)
        status = findViewById(R.id.status)
        progress = findViewById(R.id.progress)
        video = findViewById(R.id.video)
        resultRow = findViewById(R.id.resultRow)

        findViewById<View>(R.id.photoBox).setOnClickListener { pickPhoto() }
        findViewById<Button>(R.id.settings).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        go.setOnClickListener { start() }
        findViewById<Button>(R.id.save).setOnClickListener { saveToGallery() }
        findViewById<Button>(R.id.share).setOnClickListener { share() }

        savedInstanceState?.getString("photo")?.let { showPhoto(Uri.parse(it)) }
    }

    override fun onResume() {
        super.onResume()
        if (!prefs.hasKeys) {
            show("Add your Kling API keys in Settings first (top right).", false)
        } else if (!polling) {
            prefs.pendingTask?.let { show("Picking up your last video…", true); poll(it) }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        photoUri?.let { outState.putString("photo", it.toString()) }
    }

    @Deprecated("Simple single-screen app")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == PICK && resultCode == RESULT_OK) data?.data?.let { showPhoto(it) }
    }

    private fun pickPhoto() {
        val intent = Intent(MediaStore.ACTION_PICK_IMAGES).apply { type = "image/*" }
        val fallback = Intent(Intent.ACTION_GET_CONTENT).apply { type = "image/*" }
        try { startActivityForResult(intent, PICK) } catch (e: Exception) { startActivityForResult(fallback, PICK) }
    }

    private fun showPhoto(uri: Uri) {
        photoUri = uri
        photo.setImageURI(uri)
        photo.visibility = View.VISIBLE
        placeholder.visibility = View.GONE
    }

    private fun show(text: String, busy: Boolean) {
        status.text = text
        status.visibility = View.VISIBLE
        progress.visibility = if (busy) View.VISIBLE else View.GONE
    }

    private fun start() {
        val uri = photoUri
        when {
            !prefs.hasKeys -> { show("Add your Kling API keys in Settings first.", false); return }
            uri == null -> { show("Tap the box above to choose a photo.", false); return }
            !consent.isChecked -> { show("Please confirm the person in the photo is OK with this.", false); return }
            polling -> return
        }
        val style = styles.firstOrNull { it.id == styleGroup.checkedRadioButtonId } ?: styles[0]
        val duration = if (durationGroup.checkedRadioButtonId == R.id.dur10) "10" else "5"
        go.isEnabled = false
        resultRow.visibility = View.GONE
        video.visibility = View.GONE
        show("Sending your photo to Kling…", true)

        io.execute {
            try {
                val b64 = encodePhoto(uri!!)
                val client = KlingClient(prefs.baseUrl, prefs.accessKey, prefs.secretKey)
                val id = client.submit(prefs.model, b64, style.prompt + " " + base, duration)
                prefs.pendingTask = id
                main.post { poll(id) }
            } catch (e: Exception) {
                main.post { fail(e.message ?: "Couldn't reach Kling. Check your internet connection.") }
            }
        }
    }

    /** Shrinks the photo to at most 1600 px on its long side and returns JPEG base64. */
    private fun encodePhoto(uri: Uri): String {
        val src = ImageDecoder.createSource(contentResolver, uri)
        val bmp = ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val w = info.size.width; val h = info.size.height
            val scale = minOf(1f, 1600f / maxOf(w, h))
            if (scale < 1f) decoder.setTargetSize((w * scale).toInt(), (h * scale).toInt())
        }
        if (minOf(bmp.width, bmp.height) < 300) throw KlingClient.ApiException("That photo is too small. Use one at least 300 pixels on its short side.")
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 90, out)
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    private fun poll(taskId: String) {
        polling = true
        go.isEnabled = false
        val client = KlingClient(prefs.baseUrl, prefs.accessKey, prefs.secretKey)
        var tries = 0
        lateinit var tick: Runnable
        tick = Runnable {
            io.execute {
                try {
                    val t = client.query(taskId)
                    main.post {
                        when {
                            t.status == "succeed" && t.videoUrl != null -> download(t.videoUrl)
                            t.status == "failed" -> { prefs.pendingTask = null; fail("Kling couldn't make this one: ${t.message.ifBlank { "no reason given" }}. Try a clearer photo of one person.") }
                            ++tries > 60 -> { polling = false; go.isEnabled = true; show("Still not ready after 15 minutes. Reopen the app later and it will check again.", false) }
                            else -> { show("Dancing in progress… this usually takes 1–5 minutes.", true); main.postDelayed(tick, 15_000) }
                        }
                    }
                } catch (e: Exception) {
                    main.post {
                        if (++tries > 60) fail(e.message ?: "Lost contact with Kling.")
                        else { show("Connection hiccup, retrying… (${e.message})", true); main.postDelayed(tick, 20_000) }
                    }
                }
            }
        }
        main.post(tick)
    }

    private fun download(url: String) {
        show("Downloading your video…", true)
        io.execute {
            try {
                val file = File(cacheDir, "videos").apply { mkdirs() }.let { File(it, "dance-${System.currentTimeMillis()}.mp4") }
                URL(url).openStream().use { input -> file.outputStream().use { input.copyTo(it) } }
                main.post {
                    prefs.pendingTask = null
                    polling = false
                    go.isEnabled = true
                    savedFile = file
                    show("Done! Tap Save to keep it in your gallery.", false)
                    video.visibility = View.VISIBLE
                    resultRow.visibility = View.VISIBLE
                    video.setMediaController(MediaController(this).also { it.setAnchorView(video) })
                    video.setVideoURI(Uri.fromFile(file))
                    video.setOnPreparedListener { it.isLooping = true; video.start() }
                }
            } catch (e: Exception) {
                main.post { fail("Couldn't download the video: ${e.message}") }
            }
        }
    }

    private fun fail(msg: String) {
        polling = false
        go.isEnabled = true
        show(msg, false)
    }

    private fun saveToGallery() {
        val file = savedFile ?: return
        io.execute {
            try {
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, file.name)
                    put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                    put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/Dance Booth")
                }
                val uri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("no gallery")
                contentResolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
                main.post { show("Saved to your gallery in Movies/Dance Booth.", false) }
            } catch (e: Exception) {
                main.post { show("Couldn't save: ${e.message}", false) }
            }
        }
    }

    private fun share() {
        val file = savedFile ?: return
        val uri = FileProvider.getUriForFile(this, "app.dancebooth.files", file)
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
            type = "video/mp4"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }, "Share your dance"))
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        io.shutdownNow()
        super.onDestroy()
    }

    companion object { private const val PICK = 7 }
}
