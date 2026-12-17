package app.dancebooth

import android.app.Activity
import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Base64
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.MediaController
import android.widget.ProgressBar
import android.widget.RadioGroup
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.VideoView
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.Future

class MainActivity : Activity() {

    private lateinit var prefs: Prefs
    private val io = Executors.newSingleThreadExecutor()
    private val side = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    private lateinit var photo: ImageView
    private lateinit var placeholder: TextView
    private lateinit var songName: TextView
    private lateinit var songStart: SeekBar
    private lateinit var songStartLabel: TextView
    private lateinit var songPreview: Button
    private lateinit var songBox: View
    private lateinit var sceneSpinner: Spinner
    private lateinit var customScene: EditText
    private lateinit var danceSpinner: Spinner
    private lateinit var durationGroup: RadioGroup
    private lateinit var consent: CheckBox
    private lateinit var go: Button
    private lateinit var status: TextView
    private lateinit var progress: ProgressBar
    private lateinit var video: VideoView
    private lateinit var resultRow: View

    private var photoUri: Uri? = null
    private var songUri: Uri? = null
    private var songMs = 0L
    private var bpm: Int? = null
    private var bpmTask: Future<*>? = null
    private var player: MediaPlayer? = null
    private var result: File? = null
    private var working = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        prefs = Prefs(this)
        installCrashReporter()

        photo = findViewById(R.id.photo)
        placeholder = findViewById(R.id.placeholder)
        songName = findViewById(R.id.songName)
        songStart = findViewById(R.id.songStart)
        songStartLabel = findViewById(R.id.songStartLabel)
        songPreview = findViewById(R.id.songPreview)
        songBox = findViewById(R.id.songBox)
        sceneSpinner = findViewById(R.id.sceneSpinner)
        customScene = findViewById(R.id.customScene)
        danceSpinner = findViewById(R.id.danceSpinner)
        durationGroup = findViewById(R.id.durationGroup)
        consent = findViewById(R.id.consent)
        go = findViewById(R.id.go)
        status = findViewById(R.id.status)
        progress = findViewById(R.id.progress)
        video = findViewById(R.id.video)
        resultRow = findViewById(R.id.resultRow)

        danceSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, Choices.dances.map { it.name })
        sceneSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, Choices.scenes.map { it.name })
        sceneSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                customScene.visibility = if (Choices.scenes[pos].name == Choices.CUSTOM) View.VISIBLE else View.GONE
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }

        findViewById<View>(R.id.photoBox).setOnClickListener { pickPhoto() }
        findViewById<Button>(R.id.pickSong).setOnClickListener { pickSong() }
        findViewById<Button>(R.id.settings).setOnClickListener { startActivity(Intent(this, SettingsActivity::class.java)) }
        songPreview.setOnClickListener { togglePreview() }
        songStart.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) { songStartLabel.text = "Starts at ${clock(p * 1000L)}" }
            override fun onStartTrackingTouch(s: SeekBar?) { stopPreview() }
            override fun onStopTrackingTouch(s: SeekBar?) { findTempo() }
        })
        go.setOnClickListener { start() }
        findViewById<Button>(R.id.save).setOnClickListener { saveToGallery() }
        findViewById<Button>(R.id.share).setOnClickListener { share() }

        savedInstanceState?.getString("photo")?.let { showPhoto(Uri.parse(it)) }
        savedInstanceState?.getString("song")?.let { showSong(Uri.parse(it), savedInstanceState.getInt("start")) }
    }

    private fun installCrashReporter() {
        val crashFile = File(filesDir, "last-crash.txt")
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching {
                crashFile.writeText("Dance Booth ${BuildConfigLite.VERSION} on Android ${android.os.Build.VERSION.RELEASE} (${android.os.Build.MODEL})\n" + android.util.Log.getStackTraceString(e))
                getSharedPreferences("dance_booth", MODE_PRIVATE).edit().remove("job").commit()
            }
            previous?.uncaughtException(t, e)
        }
        if (crashFile.exists()) {
            val text = crashFile.readText()
            crashFile.delete()
            android.app.AlertDialog.Builder(this)
                .setTitle("Dance Booth closed unexpectedly last time")
                .setMessage("Tap Copy and paste it to Claude so it can be fixed.\n\n" + text.take(1500))
                .setPositiveButton("Copy") { _, _ ->
                    (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager)
                        .setPrimaryClip(android.content.ClipData.newPlainText("Dance Booth error", text))
                    android.widget.Toast.makeText(this, "Copied", android.widget.Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton("Close", null)
                .show()
        }
    }

    override fun onResume() {
        super.onResume()
        if (!prefs.hasKeys) {
            show("Step 1: tap Settings (top right) and add your Kling API keys.", false)
        } else if (!working) {
            prefs.job?.let { show("Picking up your last video…", true); run(it) }
        }
    }

    override fun onPause() { stopPreview(); super.onPause() }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        photoUri?.let { outState.putString("photo", it.toString()) }
        songUri?.let { outState.putString("song", it.toString()); outState.putInt("start", songStart.progress) }
    }

    // ---------- Picking ----------

    @Deprecated("Simple single-screen app")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data ?: return
        if (resultCode != RESULT_OK) return
        when (requestCode) {
            PICK_PHOTO -> showPhoto(uri)
            PICK_SONG -> {
                runCatching { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                showSong(uri, 0)
            }
        }
    }

    private fun pickPhoto() {
        try { startActivityForResult(Intent(MediaStore.ACTION_PICK_IMAGES).apply { type = "image/*" }, PICK_PHOTO) }
        catch (e: Exception) { startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).apply { type = "image/*" }, PICK_PHOTO) }
    }

    private fun pickSong() {
        stopPreview()
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "audio/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }, PICK_SONG)
    }

    private fun showPhoto(uri: Uri) {
        photoUri = uri
        side.execute {
            try {
                val bmp = ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver, uri)) { d, info, _ ->
                    d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val w = info.size.width; val h = info.size.height
                    val scale = minOf(1f, 1080f / maxOf(w, h))
                    if (scale < 1f) d.setTargetSize((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
                }
                main.post {
                    photo.setImageBitmap(bmp)
                    photo.visibility = View.VISIBLE
                    placeholder.visibility = View.GONE
                }
            } catch (e: Throwable) {
                main.post { photoUri = null; show("Couldn't open that photo. Try another one (JPG or PNG).", false) }
            }
        }
    }

    private fun showSong(uri: Uri, startSec: Int) {
        songUri = uri
        songMs = runCatching {
            MediaMetadataRetriever().run {
                setDataSource(this@MainActivity, uri)
                val d = extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLong() ?: 0L
                release(); d
            }
        }.getOrDefault(0L)
        val name = runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        }.getOrNull() ?: "Your song"
        songName.text = "$name · ${clock(songMs)}"
        songStart.max = ((songMs / 1000) - 5).toInt().coerceAtLeast(0)
        songStart.progress = startSec.coerceAtMost(songStart.max)
        songStartLabel.text = "Starts at ${clock(songStart.progress * 1000L)}"
        songBox.visibility = View.VISIBLE
        findTempo()
    }

    private fun findTempo() {
        val uri = songUri ?: return
        val startUs = songStart.progress * 1_000_000L
        bpm = null
        songStartLabel.text = "Starts at ${clock(songStart.progress * 1000L)} · finding the beat…"
        bpmTask?.cancel(true)
        bpmTask = side.submit {
            val b = runCatching { Audio.estimateBpm(Audio.decode(this, uri, startUs, 20_000_000L)) }.getOrNull()
            main.post {
                if (songStart.progress * 1_000_000L == startUs) {
                    bpm = b
                    songStartLabel.text = "Starts at ${clock(songStart.progress * 1000L)}" + (b?.let { " · about $it beats per minute" } ?: "")
                }
            }
        }
    }

    private fun togglePreview() {
        if (player != null) { stopPreview(); return }
        val uri = songUri ?: return
        runCatching {
            player = MediaPlayer().apply {
                setDataSource(this@MainActivity, uri)
                prepare()
                seekTo(songStart.progress * 1000)
                start()
            }
            songPreview.text = "Stop"
            main.postDelayed({ stopPreview() }, 10_000)
        }.onFailure { show("Can't play that song: ${it.message}", false) }
    }

    private fun stopPreview() {
        player?.runCatching { stop(); release() }
        player = null
        if (::songPreview.isInitialized) songPreview.text = "Listen"
    }

    // ---------- Making the video ----------

    private fun show(text: String, busy: Boolean) {
        status.text = text
        status.visibility = View.VISIBLE
        progress.visibility = if (busy) View.VISIBLE else View.GONE
    }

    private fun start() {
        val photoUri = photoUri
        val songUri = songUri
        val scene = Choices.scenes[sceneSpinner.selectedItemPosition]
        val custom = customScene.text.toString().trim()
        when {
            !prefs.hasKeys -> { show("Add your Kling API keys in Settings first.", false); return }
            photoUri == null -> { show("Choose a photo first (tap the big box).", false); return }
            songUri == null -> { show("Choose a song from your phone.", false); return }
            scene.name == Choices.CUSTOM && custom.isEmpty() -> { show("Describe the background you want.", false); return }
            !consent.isChecked -> { show("Please confirm the person in the photo is OK with this.", false); return }
            working -> return
        }
        stopPreview()
        val sceneText = if (scene.name == Choices.CUSTOM) custom else scene.prompt
        val dance = Choices.dances[danceSpinner.selectedItemPosition]
        val duration = if (durationGroup.checkedRadioButtonId == R.id.dur10) 10 else 5
        val tempo = bpm?.let { ", moving exactly on the beat of upbeat music at about $it beats per minute" } ?: ", moving on the beat of upbeat music"
        val where = sceneText?.let { " in $it" } ?: ""
        val videoPrompt = "The person dances ${dance.prompt}$where$tempo. " +
            "Keep the same face, hair, body and outfit throughout. Full body in frame, steady camera, smooth natural motion, joyful expression."

        go.isEnabled = false
        resultRow.visibility = View.GONE
        video.visibility = View.GONE
        show("Getting your photo ready…", true)

        io.execute {
            try {
                File(filesDir, "photo.b64").writeText(encodePhoto(photoUri))
                val job = JSONObject()
                    .put("stage", if (sceneText == null) "video" else "image")
                    .put("imagePrompt", sceneText?.let {
                        "A realistic full-body photo of the same person from the reference image, with the same face, hair, body and outfit, " +
                            "standing in $it, facing the camera, relaxed and ready to dance, whole body visible from head to feet, natural lighting."
                    })
                    .put("videoPrompt", videoPrompt)
                    .put("duration", duration)
                    .put("song", songUri.toString())
                    .put("startUs", songStart.progress * 1_000_000L)
                prefs.job = job
                main.post { run(job) }
            } catch (e: Throwable) {
                main.post { fail(e.message ?: "Couldn't read that photo.") }
            }
        }
    }

    /** Shrinks the photo to at most 1600 px on its long side and returns JPEG base64. */
    private fun encodePhoto(uri: Uri): String {
        val bmp = ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver, uri)) { d, info, _ ->
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val w = info.size.width; val h = info.size.height
            val scale = minOf(1f, 1600f / maxOf(w, h))
            if (scale < 1f) d.setTargetSize((w * scale).toInt(), (h * scale).toInt())
        }
        if (minOf(bmp.width, bmp.height) < 300) throw KlingClient.ApiException("That photo is too small. Use one at least 300 pixels on its short side.")
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 90, out)
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    /** Runs (or resumes) the job: scene still → dance video → download → add the song. */
    private fun run(job: JSONObject) {
        working = true
        go.isEnabled = false
        val client = KlingClient(prefs.baseUrl, prefs.accessKey, prefs.secretKey)
        io.execute {
            try {
                fun save() { prefs.job = job }
                fun say(t: String) = main.post { show(t, true) }

                if (job.optString("stage") == "image") {
                    say("Step 1 of 3: placing you in the scene…")
                    val id = job.optString("imageTask").ifEmpty {
                        client.submitImage(prefs.imageModel, File(filesDir, "photo.b64").readText(), job.getString("imagePrompt"))
                            .also { job.put("imageTask", it); save() }
                    }
                    val url = waitFor { client.queryImage(id) }
                    job.put("image", url).put("stage", "video"); save()
                }

                if (job.optString("stage") == "video") {
                    say("Step 2 of 3: choreographing the dance… (usually 1–5 minutes)")
                    val id = job.optString("videoTask").ifEmpty {
                        val image = job.optString("image").ifEmpty { File(filesDir, "photo.b64").readText() }
                        client.submitVideo(prefs.videoModel, image, job.getString("videoPrompt"), job.getInt("duration").toString())
                            .also { job.put("videoTask", it); save() }
                    }
                    val url = waitFor { client.queryVideo(id) }
                    val dir = File(cacheDir, "videos").apply { mkdirs() }
                    val raw = File(dir, "raw.mp4")
                    URL(url).openStream().use { i -> raw.outputStream().use { i.copyTo(it) } }
                    job.put("stage", "mux"); save()
                }

                if (job.optString("stage") == "mux") {
                    say("Step 3 of 3: adding your song…")
                    val dir = File(cacheDir, "videos")
                    val raw = File(dir, "raw.mp4")
                    val out = File(dir, "dance-${System.currentTimeMillis()}.mp4")
                    if (job.optBoolean("muxTried")) {
                        raw.copyTo(out, overwrite = true)
                        prefs.job = null
                        main.post { done(out, "The dance is ready, but adding the song failed last time, so this copy has no music.") }
                        return@execute
                    }
                    job.put("muxTried", true); save()
                    try {
                        val pcm = Audio.decode(this, Uri.parse(job.getString("song")), job.getLong("startUs"), job.getInt("duration") * 1_000_000L + 500_000)
                        Audio.mux(raw, pcm, out)
                        prefs.job = null
                        main.post { done(out, null) }
                    } catch (e: Throwable) {
                        raw.copyTo(out, overwrite = true)
                        prefs.job = null
                        main.post { done(out, "The dance is ready, but the song couldn't be added (${e.message}). Try an MP3 or M4A file.") }
                    }
                }
            } catch (e: InterruptedException) {
                // app closing; the job resumes next time
            } catch (e: Throwable) {
                val msg = e.message ?: "Lost contact with Kling."
                if (e is KlingClient.ApiException) prefs.job = null
                main.post { fail(msg + if (e is KlingClient.ApiException) "" else " Reopen the app to try again.") }
            }
        }
    }

    /** Polls a Kling task every 10 s for up to 15 minutes and returns its result URL. */
    private fun waitFor(query: () -> KlingClient.Task): String {
        repeat(90) {
            val t = runCatching(query).getOrElse { e -> if (e is KlingClient.ApiException) throw e else null }
            if (t != null) {
                if (t.status == "succeed" && t.url != null) return t.url
                if (t.status == "failed") throw KlingClient.ApiException(
                    "Kling couldn't make this one: ${t.message.ifBlank { "no reason given" }}. Try a clearer photo of one person."
                )
            }
            Thread.sleep(10_000)
        }
        throw java.io.IOException("Kling is taking longer than 15 minutes.")
    }

    private fun done(file: File, warning: String?) {
        working = false
        go.isEnabled = true
        result = file
        show(warning ?: "Done! Tap Save to keep it in your gallery.", false)
        video.visibility = View.VISIBLE
        resultRow.visibility = View.VISIBLE
        video.setMediaController(MediaController(this).also { it.setAnchorView(video) })
        video.setVideoURI(Uri.fromFile(file))
        video.setOnPreparedListener { it.isLooping = true; video.start() }
        findViewById<View>(R.id.scroll).post { findViewById<android.widget.ScrollView>(R.id.scroll).smoothScrollTo(0, video.top) }
    }

    private fun fail(msg: String) {
        working = false
        go.isEnabled = true
        show(msg, false)
    }

    private fun saveToGallery() {
        val file = result ?: return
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
        val file = result ?: return
        val uri = FileProvider.getUriForFile(this, "app.dancebooth.files", file)
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
            type = "video/mp4"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }, "Share your dance"))
    }

    private fun clock(ms: Long): String = "%d:%02d".format(ms / 60000, (ms / 1000) % 60)

    override fun onDestroy() {
        stopPreview()
        main.removeCallbacksAndMessages(null)
        io.shutdownNow(); side.shutdownNow()
        super.onDestroy()
    }

    companion object {
        private const val PICK_PHOTO = 7
        private const val PICK_SONG = 8
    }
}
