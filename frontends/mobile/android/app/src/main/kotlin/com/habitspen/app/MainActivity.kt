package com.habitspen.app

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.ActivityNotFoundException
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import kotlin.math.abs
import androidx.activity.result.contract.ActivityResultContracts
import io.flutter.embedding.android.FlutterFragmentActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import java.util.TimeZone
import java.time.ZoneId

// A FragmentActivity, because the fingerprint prompt (local_auth) needs one.
class MainActivity : FlutterFragmentActivity() {
    /// Set by the app while its lock is on: keep the content out of the
    /// recent-apps view.
    private var hideInRecents = false

    private var previewPlayer: MediaPlayer? = null
    private var rateSurfaceView: SurfaceView? = null
    private val rateSurfaceCallback = object : SurfaceHolder.Callback {
        override fun surfaceCreated(holder: SurfaceHolder) {
            applySurfaceFrameRate(holder.surface)
        }
        override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            applySurfaceFrameRate(holder.surface)
        }
        override fun surfaceDestroyed(holder: SurfaceHolder) {}
    }

    // The guest's backup file (lib/data/backup_files.dart): Android's own
    // document picker, so no storage permission is needed. One request at a
    // time; the file is read or written off the main thread.
    private val fileWork = Executors.newSingleThreadExecutor()
    private val mainThread = Handler(Looper.getMainLooper())
    private var pendingSave: Pair<ByteArray, MethodChannel.Result>? = null
    private var pendingOpen: Pair<Int, MethodChannel.Result>? = null

    private val createDocument =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { activityResult ->
            val (bytes, result) = pendingSave ?: return@registerForActivityResult
            pendingSave = null
            val uri = activityResult.data?.data
            if (activityResult.resultCode != RESULT_OK || uri == null) {
                result.success(false)
            } else {
                writeBackup(uri, bytes, result)
            }
        }

    private val openDocument =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            val (maxBytes, result) = pendingOpen ?: return@registerForActivityResult
            pendingOpen = null
            if (uri == null) result.success(null) else readBackup(uri, maxBytes, result)
        }

    private fun findSurfaceView(view: View?): SurfaceView? {
        if (view is SurfaceView) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                findSurfaceView(view.getChildAt(i))?.let { return it }
            }
        }
        return null
    }

    private fun applySurfaceFrameRate(surface: Surface?) {
        if (surface == null || !surface.isValid) return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                surface.setFrameRate(
                    60.0f,
                    Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE,
                    Surface.CHANGE_FRAME_RATE_ALWAYS,
                )
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                surface.setFrameRate(
                    60.0f,
                    Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE,
                )
            }
        } catch (e: Exception) {
            Log.w("Habits", "Could not set surface frame rate", e)
        }
    }

    private fun bindSurfaceFrameRate() {
        val sv = findSurfaceView(window?.decorView) ?: return
        if (sv !== rateSurfaceView) {
            rateSurfaceView?.holder?.removeCallback(rateSurfaceCallback)
            rateSurfaceView = sv
            sv.holder.addCallback(rateSurfaceCallback)
        }
        applySurfaceFrameRate(sv.holder.surface)
    }

    /// Steady 60 Hz (the mode nearest 60 at the screen's resolution, plus a
    /// 60 Hz Surface frame-rate vote for One UI / Android 11+ adaptive modes),
    /// so every phone shows even motion instead of adaptive cadence hitching.
    @Suppress("DEPRECATION")
    private fun setSteadyRefreshRate() {
        try {
            val display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                display
            } else {
                windowManager.defaultDisplay
            } ?: return
            val current = display.mode
            val mode60 = display.supportedModes
                .filter {
                    it.physicalWidth == current.physicalWidth &&
                        it.physicalHeight == current.physicalHeight &&
                        it.refreshRate in 59f..62f
                }
                .minByOrNull { abs(it.refreshRate - 60f) }
            val wantModeId = mode60?.modeId ?: 0
            val wantRate = mode60?.refreshRate ?: 60.0f
            if (window.attributes.preferredDisplayModeId != wantModeId ||
                window.attributes.preferredRefreshRate != wantRate) {
                window.attributes = window.attributes.also {
                    it.preferredDisplayModeId = wantModeId
                    it.preferredRefreshRate = wantRate
                }
                if (mode60 != null) {
                    Log.i("Habits", "Display mode ${mode60.refreshRate} Hz (steady 60 Hz)")
                } else {
                    Log.i("Habits", "Preferred 60.0 Hz over ${current.refreshRate} Hz display (steady 60 Hz)")
                }
            }
            bindSurfaceFrameRate()
        } catch (e: Exception) {
            Log.w("Habits", "Could not pick the display mode", e)
        }
    }

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, "habits/backup")
            .setMethodCallHandler { call, result ->
                if (pendingSave != null || pendingOpen != null) {
                    result.error("busy", "A file is already being picked.", null)
                    return@setMethodCallHandler
                }
                when (call.method) {
                    "save" -> {
                        val name = call.argument<String>("name") ?: "habits-pen-backup.json"
                        val mimeType = call.argument<String>("mimeType") ?: "application/json"
                        val bytes = call.argument<ByteArray>("bytes")
                        if (bytes == null) {
                            result.error("bad_args", "Nothing to save.", null)
                        } else {
                            pendingSave = bytes to result
                            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                                addCategory(Intent.CATEGORY_OPENABLE)
                                type = mimeType
                                putExtra(Intent.EXTRA_TITLE, name)
                            }
                            launchPicker({ createDocument.launch(intent) }) { pendingSave = null }
                        }
                    }
                    "open" -> {
                        pendingOpen = (call.argument<Int>("maxBytes") ?: 0) to result
                        launchPicker({
                            openDocument.launch(
                                arrayOf(
                                    "application/json",
                                    "text/csv",
                                    "text/comma-separated-values",
                                    "application/zip",
                                    "text/*",
                                    "application/octet-stream",
                                ),
                            )
                        }) { pendingOpen = null }
                    }
                    else -> result.notImplemented()
                }
            }
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, "habits/privacy")
            .setMethodCallHandler { call, result ->
                when (call.method) {
                    "hideInRecents" -> {
                        hideInRecents = call.arguments as? Boolean ?: false
                        Log.i("Habits", "Hide in recent apps: $hideInRecents")
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            setRecentsScreenshotEnabled(!hideInRecents)
                        }
                        result.success(null)
                    }
                    else -> result.notImplemented()
                }
            }

        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, "habits/feedback")
            .setMethodCallHandler { call, result ->
                when (call.method) {
                    "playSound" -> {
                        val soundId = call.arguments as? String
                        playSoundPreview(soundId)
                        result.success(null)
                    }
                    "stopSound" -> {
                        stopSoundPreview()
                        result.success(null)
                    }
                    "vibratePattern" -> {
                        val raw = call.arguments as? List<*>
                        val pattern = raw?.mapNotNull { (it as? Number)?.toLong() }
                        if (pattern != null && pattern.any { it > 0L }) {
                            vibrateWaveform(pattern)
                        }
                        result.success(null)
                    }
                    else -> result.notImplemented()
                }
            }

        // Small things the app used three packages for (lib/data/system_channel.dart):
        // where its files live, the phone's time zone, and opening a web page.
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, "habits/system")
            .setMethodCallHandler { call, result ->
                when (call.method) {
                    // The same folder path_provider's getApplicationSupportDirectory()
                    // gave, so the existing habits.db is found.
                    "filesDir" -> result.success(filesDir.path)
                    "timeZone" -> result.success(
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            ZoneId.systemDefault().id
                        } else {
                            TimeZone.getDefault().id
                        }
                    )
                    "setSteadyRefreshRate" -> {
                        setSteadyRefreshRate()
                        result.success(null)
                    }
                    "openUrl" -> {
                        val url = call.arguments as? String
                        if (url == null) {
                            result.success(false)
                        } else {
                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                                .addCategory(Intent.CATEGORY_BROWSABLE)
                            try {
                                startActivity(intent)
                                result.success(true)
                            } catch (_: ActivityNotFoundException) {
                                result.success(false) // no browser on the phone
                            }
                        }
                    }
                    else -> result.notImplemented()
                }
            }
    }

    /// Opens a picker; if Android has no app for it, the request ends with an
    /// error instead of waiting forever.
    private fun launchPicker(launch: () -> Unit, clear: () -> Unit) {
        try {
            launch()
        } catch (e: Exception) {
            Log.w("Habits", "Could not open the document picker", e)
            val result = pendingSave?.second ?: pendingOpen?.second
            clear()
            result?.error("no_picker", "No app can pick files on this phone.", null)
        }
    }

    private fun writeBackup(uri: Uri, bytes: ByteArray, result: MethodChannel.Result) {
        fileWork.execute {
            try {
                val stream = contentResolver.openOutputStream(uri, "wt")
                    ?: throw IllegalStateException("no output stream")
                stream.use { it.write(bytes) }
                mainThread.post { result.success(true) }
            } catch (e: Exception) {
                Log.w("Habits", "Could not write the backup file", e)
                mainThread.post { result.error("write_failed", "Couldn't save the file.", null) }
            }
        }
    }

    private fun readBackup(uri: Uri, maxBytes: Int, result: MethodChannel.Result) {
        fileWork.execute {
            try {
                val stream = contentResolver.openInputStream(uri)
                    ?: throw IllegalStateException("no input stream")
                val bytes = stream.use { input ->
                    val out = ByteArrayOutputStream()
                    val buffer = ByteArray(64 * 1024)
                    var total = 0
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        total += n
                        // Stop reading at once: a file this large isn't a backup.
                        if (maxBytes in 1 until total) return@use null
                        out.write(buffer, 0, n)
                    }
                    out.toByteArray()
                }
                mainThread.post {
                    if (bytes == null) {
                        result.error("too_large", "The file is too large.", null)
                    } else {
                        result.success(bytes)
                    }
                }
            } catch (e: Exception) {
                Log.w("Habits", "Could not read the backup file", e)
                mainThread.post { result.error("read_failed", "Couldn't read the file.", null) }
            }
        }
    }

    private fun soundResId(soundId: String?): Int? = when (soundId) {
        "sunrise" -> R.raw.hp_sunrise
        "chime" -> R.raw.hp_chime
        "soft_bell" -> R.raw.hp_soft_bell
        "marimba" -> R.raw.hp_marimba
        else -> null
    }

    private fun stopSoundPreview() {
        previewPlayer?.let { player ->
            try {
                if (player.isPlaying) player.stop()
            } catch (_: IllegalStateException) {
            }
            player.release()
        }
        previewPlayer = null
    }

    private fun playSoundPreview(soundId: String?) {
        stopSoundPreview()
        val resId = soundResId(soundId) ?: return
        try {
            val afd = resources.openRawResourceFd(resId) ?: return
            val player = MediaPlayer()
            try {
                player.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                afd.use { fd ->
                    player.setDataSource(fd.fileDescriptor, fd.startOffset, fd.length)
                }
                player.setOnCompletionListener { mp ->
                    if (previewPlayer === mp) {
                        previewPlayer = null
                    }
                    mp.release()
                }
                player.prepare()
                player.start()
                previewPlayer = player
            } catch (e: Exception) {
                player.release()
                throw e
            }
        } catch (e: Exception) {
            Log.w("Habits", "Could not play sound preview $soundId", e)
            stopSoundPreview()
        }
    }

    @Suppress("DEPRECATION")
    private fun vibrateWaveform(pattern: List<Long>) {
        try {
            // Android waveform arrays begin with an initial delay (0 ms).
            val timings = LongArray(pattern.size + 1)
            timings[0] = 0L
            for (i in pattern.indices) {
                timings[i + 1] = pattern[i].coerceAtLeast(0L)
            }
            val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val manager = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                manager?.defaultVibrator
            } else {
                getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vibrator == null || !vibrator.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createWaveform(timings, -1))
            } else {
                vibrator.vibrate(timings, -1)
            }
        } catch (e: Exception) {
            Log.w("Habits", "Could not vibrate pattern", e)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // Android 12+ fades its splash out over the app's first frame.
            // That frame (lib/ui/launch_intro.dart) draws the same logo at
            // the same place, so the fade only dimmed the logo for a moment:
            // drop the splash at once instead (seen on a Galaxy A15).
            splashScreen.setOnExitAnimationListener { view -> view.remove() }
        }
    }

    // While the app is off screen its window is marked secure, so the
    // picture Android keeps for the recent-apps view is blank. In front, it
    // is a normal window again and screenshots work.
    override fun onPause() {
        stopSoundPreview()
        if (hideInRecents) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        setSteadyRefreshRate()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) setSteadyRefreshRate()
    }

    override fun onDestroy() {
        rateSurfaceView?.holder?.removeCallback(rateSurfaceCallback)
        rateSurfaceView = null
        stopSoundPreview()
        fileWork.shutdown()
        super.onDestroy()
    }
}
