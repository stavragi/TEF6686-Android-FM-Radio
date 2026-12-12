package com.headunit.fmradio.data.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import com.headunit.fmradio.BuildConfig
import com.headunit.fmradio.R
import com.headunit.fmradio.data.firmware.FirmwareCheck
import com.headunit.fmradio.data.firmware.FirmwareImage
import com.headunit.fmradio.data.firmware.FirmwareManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException

sealed interface CheckState {
    data object Idle : CheckState
    data object Checking : CheckState
    data class Failed(val failure: DownloadFailure, val detail: String = "") : CheckState
    data class Ready(val manifest: UpdateManifest) : CheckState
}

sealed interface AppInstallState {
    data object Idle : AppInstallState
    data class Downloading(val fraction: Float) : AppInstallState

    /** Android needs "Install unknown apps" allowed for this app first. */
    data object NeedsPermission : AppInstallState

    /** Handed to Android's installer; it asks the user to confirm. */
    data object Installing : AppInstallState
    data class Failed(val failure: DownloadFailure?, val detail: String) : AppInstallState
}

sealed interface FirmwareDownloadState {
    data object Idle : FirmwareDownloadState
    data class Downloading(val fraction: Float) : FirmwareDownloadState

    /** Downloaded and checked: it is now the file in the firmware dialog. */
    data object Ready : FirmwareDownloadState
    data class Failed(val failure: DownloadFailure?, val detail: String = "") : FirmwareDownloadState
}

data class UpdatesState(
    val check: CheckState = CheckState.Idle,
    val app: AppInstallState = AppInstallState.Idle,
    val firmware: FirmwareDownloadState = FirmwareDownloadState.Idle,
) {
    val manifest: UpdateManifest? get() = (check as? CheckState.Ready)?.manifest

    /** The app on GitHub is newer than this one. */
    val appAvailable: Boolean get() = manifest?.app?.let { it.code > BuildConfig.VERSION_CODE } == true
}

/**
 * Checks updates.json on GitHub, downloads and installs a newer app, and
 * downloads radio firmware for the firmware dialog. Lives in the Application.
 * Call the functions on the main thread.
 */
class UpdateManager(
    private val context: Context,
    private val firmware: FirmwareManager,
    private val manifestUrl: String = BuildConfig.UPDATE_MANIFEST_URL,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(UpdatesState())
    val state: StateFlow<UpdatesState> = _state.asStateFlow()

    private var checkedAt = 0L
    private var checkJob: Job? = null
    private var appJob: Job? = null
    private var firmwareJob: Job? = null

    init {
        // For head units whose Android doesn't trust GitHub's certificate (before 7.1.1).
        try {
            Downloader.useExtraRoots(listOf(context.resources.openRawResource(R.raw.isrg_root_x1)))
        } catch (e: Exception) {
            // Keep the normal connection only.
        }
    }

    /** Reads updates.json; without [force], a result younger than 10 minutes is kept. */
    fun check(force: Boolean = false) {
        if (checkJob?.isActive == true) return
        val fresh = SystemClock.elapsedRealtime() - checkedAt < RECHECK_AFTER_MS
        if (!force && fresh && _state.value.check is CheckState.Ready) return
        _state.update { it.copy(check = CheckState.Checking) }
        checkJob = scope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    val manifest = UpdateManifestParser.parse(Downloader.fetchText(manifestUrl))
                    if (manifest == null) CheckState.Failed(DownloadFailure.Server, "updates.json not readable") else CheckState.Ready(manifest)
                } catch (e: DownloadException) {
                    CheckState.Failed(e.failure, e.message.orEmpty())
                }
            }
            if (result is CheckState.Ready) checkedAt = SystemClock.elapsedRealtime()
            _state.update { it.copy(check = result) }
        }
    }

    /** Downloads the newer app and hands it to Android's installer. */
    fun installApp() {
        if (appJob?.isActive == true) return
        val release = _state.value.manifest?.app ?: return
        if (!canInstallApps()) {
            _state.update { it.copy(app = AppInstallState.NeedsPermission) }
            return
        }
        _state.update { it.copy(app = AppInstallState.Downloading(0f)) }
        appJob = scope.launch {
            val dir = File(context.cacheDir, "updates").apply { mkdirs() }
            val apk = File(dir, "fm-radio.apk")
            val next = withContext(Dispatchers.IO) {
                try {
                    apk.outputStream().use { out ->
                        Downloader.fetch(release, out) { f ->
                            _state.update { it.copy(app = AppInstallState.Downloading(f)) }
                        }
                    }
                    startInstall(apk)
                    AppInstallState.Installing
                } catch (e: DownloadException) {
                    AppInstallState.Failed(e.failure, e.message.orEmpty())
                } catch (e: IOException) {
                    AppInstallState.Failed(null, e.message.orEmpty())
                } catch (e: SecurityException) {
                    AppInstallState.Failed(null, e.message.orEmpty())
                } finally {
                    apk.delete()
                }
            }
            _state.update { it.copy(app = next) }
        }
    }

    /** Opens Android's "Install unknown apps" page for this app (Android 8+). */
    fun openInstallPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        _state.update { it.copy(app = AppInstallState.Idle) }
    }

    /** Downloads the firmware from GitHub; when it passes the checks it becomes the dialog's file. */
    fun downloadFirmware() {
        if (firmwareJob?.isActive == true) return
        val release = _state.value.manifest?.firmware ?: return
        _state.update { it.copy(firmware = FirmwareDownloadState.Downloading(0f)) }
        firmwareJob = scope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    val out = ByteArrayOutputStream()
                    Downloader.fetch(release, out) { f ->
                        _state.update { it.copy(firmware = FirmwareDownloadState.Downloading(f)) }
                    }
                    FirmwareImage.check(out.toByteArray())
                } catch (e: DownloadException) {
                    e
                }
            }
            val next = when (result) {
                is FirmwareCheck.Valid -> {
                    firmware.useDownloaded(result.image, "GitHub")
                    FirmwareDownloadState.Ready
                }
                is FirmwareCheck.Invalid -> FirmwareDownloadState.Failed(DownloadFailure.Corrupt, result.problem.name)
                is DownloadException -> FirmwareDownloadState.Failed(result.failure, result.message.orEmpty())
                else -> FirmwareDownloadState.Failed(null)
            }
            _state.update { it.copy(firmware = next) }
        }
    }

    /** The firmware dialog closed. */
    fun firmwareDialogClosed() {
        if (firmwareJob?.isActive != true) _state.update { it.copy(firmware = FirmwareDownloadState.Idle) }
    }

    /** Result from Android's installer, through [InstallResultReceiver]. */
    fun onInstallStatus(status: Int, message: String?) {
        val next = when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> AppInstallState.Installing
            // On success Android replaces and restarts the app, so this is rarely seen.
            PackageInstaller.STATUS_SUCCESS -> AppInstallState.Idle
            PackageInstaller.STATUS_FAILURE_ABORTED -> AppInstallState.Idle
            else -> AppInstallState.Failed(null, message ?: "installer status $status")
        }
        _state.update { it.copy(app = next) }
    }

    private fun canInstallApps(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    private fun startInstall(apk: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(context.packageName)
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("fm-radio.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
            val callback = PendingIntent.getBroadcast(
                context,
                id,
                Intent(context, InstallResultReceiver::class.java).setPackage(context.packageName),
                flags,
            )
            session.commit(callback.intentSender)
        }
    }

    private companion object {
        const val RECHECK_AFTER_MS = 10 * 60 * 1000L
    }
}
