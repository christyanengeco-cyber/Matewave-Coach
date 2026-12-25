package cc.skysparkle.matewave.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import cc.skysparkle.matewave.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * In-app updater: downloads the release APK into the app cache and hands it to the Android
 * installer, without opening the browser. Android still asks the user to confirm the install
 * and, the first time, to allow installing unknown apps for Matewave.
 */
object AppUpdater {
    enum class Phase { IDLE, DOWNLOADING, DOWNLOADED, NEEDS_PERMISSION, FAILED }

    data class State(
        val tag: String? = null,
        val phase: Phase = Phase.IDLE,
        /** 0..100, or -1 while the total size is unknown. */
        val progress: Int = -1,
        val error: String? = null
    )

    private const val PREFS = "update_check"
    private const val KEY_DOWNLOADED_TAG = "downloaded_tag"

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    /** Unique entry point: downloads if needed, then launches the installer (or asks for the permission). */
    fun start(context: Context, release: UpdateChecker.Release) {
        val app = context.applicationContext
        val apkUrl = release.apkUrl
        if (apkUrl.isNullOrBlank()) {
            // Releases without an APK asset keep opening the release page.
            cc.skysparkle.matewave.settings.AppLinks.open(app, release.url)
            return
        }
        val current = _state.value
        if (current.tag == release.tag && current.phase == Phase.DOWNLOADING) return
        val file = updateFile(app)
        if (file.exists() && file.length() > 0 && prefs(app).getString(KEY_DOWNLOADED_TAG, null) == release.tag) {
            _state.value = State(release.tag, Phase.DOWNLOADED, 100)
            launchInstaller(app)
            return
        }
        job?.cancel()
        file.delete()
        _state.value = State(release.tag, Phase.DOWNLOADING, progress = -1)
        job = scope.launch {
            try {
                download(app, apkUrl, file) { percent ->
                    _state.value = State(release.tag, Phase.DOWNLOADING, progress = percent)
                }
                prefs(app).edit().putString(KEY_DOWNLOADED_TAG, release.tag).apply()
                _state.value = State(release.tag, Phase.DOWNLOADED, 100)
                withContext(Dispatchers.Main) { launchInstaller(app) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                file.delete()
                _state.value = State(
                    release.tag,
                    Phase.FAILED,
                    error = app.getString(R.string.update_failed, e.message ?: "")
                )
            }
        }
    }

    private fun updateFile(context: Context): File = File(context.cacheDir, "updates/matewave-update.apk")

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private suspend fun download(
        context: Context,
        url: String,
        target: File,
        onProgress: (Int) -> Unit
    ) = withContext(Dispatchers.IO) {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Matewave-Coach")
        }
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                error("HTTP ${connection.responseCode}")
            }
            val total = connection.contentLengthLong
            target.parentFile?.mkdirs()
            val temp = File(target.parentFile, target.name + ".part")
            var lastPercent = -2
            connection.inputStream.use { input ->
                temp.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        done += read
                        val percent = if (total > 0) ((done * 100) / total).toInt().coerceIn(0, 100) else -1
                        if (percent != lastPercent) {
                            lastPercent = percent
                            onProgress(percent)
                        }
                    }
                }
            }
            if (temp.length() <= 0L) {
                temp.delete()
                error(context.getString(R.string.update_failed_file))
            }
            if (!temp.renameTo(target)) {
                temp.delete()
                error("rename failed")
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun launchInstaller(context: Context) {
        val file = updateFile(context)
        if (!file.exists()) {
            _state.value = State(_state.value.tag, Phase.FAILED, error = context.getString(R.string.update_failed_file))
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            _state.value = State(_state.value.tag, Phase.NEEDS_PERMISSION)
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(intent) }
            return
        }
        runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.onFailure { e ->
            _state.value = State(
                _state.value.tag,
                Phase.FAILED,
                error = context.getString(R.string.update_failed, e.message ?: "")
            )
        }
    }
}
