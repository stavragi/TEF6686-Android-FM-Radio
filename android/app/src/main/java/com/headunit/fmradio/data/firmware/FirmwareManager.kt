package com.headunit.fmradio.data.firmware

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.headunit.fmradio.data.RadioRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

data class FirmwareState(
    /** Firmware built into this app (assets/firmware/xiao_fm_bridge.bin), if any. */
    val bundled: FirmwareImage? = null,
    /** A file the user picked that passed the checks. */
    val file: FirmwareImage? = null,
    val fileName: String? = null,
    val fileProblem: FirmwareProblem? = null,
    val update: UpdateState = UpdateState.Idle,
)

/**
 * Finds firmware to install (built into the app, or a file the user picks)
 * and runs the update. Lives in the Application, so an update keeps going
 * if the screen is rotated or the app goes to the background.
 * Call the functions on the main thread.
 */
class FirmwareManager(
    private val context: Context,
    private val repository: RadioRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val updater = FirmwareUpdater(repository)
    private val choices = MutableStateFlow(FirmwareState())
    private var job: Job? = null

    val state: StateFlow<FirmwareState> =
        combine(choices, updater.state) { c, u -> c.copy(update = u) }
            .stateIn(scope, SharingStarted.Eagerly, FirmwareState())

    init {
        scope.launch {
            val bundled = withContext(Dispatchers.IO) { loadBundled() }
            choices.update { it.copy(bundled = bundled) }
        }
    }

    /** Reads and checks a file picked by the user. */
    fun checkFile(uri: Uri) {
        if (updater.state.value.busy) return
        updater.reset()
        scope.launch {
            val (name, check) = withContext(Dispatchers.IO) { displayName(uri) to readAndCheck(uri) }
            choices.update {
                when (check) {
                    is FirmwareCheck.Valid -> it.copy(file = check.image, fileName = name, fileProblem = null)
                    is FirmwareCheck.Invalid -> it.copy(file = null, fileName = name, fileProblem = check.problem)
                }
            }
        }
    }

    /** Uses firmware downloaded from GitHub as the picked file, ready to install. */
    fun useDownloaded(image: FirmwareImage, name: String) {
        if (updater.state.value.busy) return
        updater.reset()
        choices.update { it.copy(file = image, fileName = name, fileProblem = null) }
    }

    /** Installs the firmware built into the app ([fromApp]) or the picked file. */
    fun install(fromApp: Boolean) {
        if (job?.isActive == true) return
        val image = (if (fromApp) choices.value.bundled else choices.value.file) ?: return
        val previous = repository.state.value.firmware
        job = scope.launch { updater.install(image, previous) }
    }

    /** Stops an update while the file is still being sent. Later steps can't be stopped. */
    fun cancel() {
        if (updater.state.value is UpdateState.Sending) job?.cancel()
    }

    /** Forgets the picked file and the last result, when the dialog closes. */
    fun dismiss() {
        if (updater.state.value.busy) return
        updater.reset()
        choices.update { it.copy(file = null, fileName = null, fileProblem = null) }
    }

    private fun loadBundled(): FirmwareImage? = try {
        val bytes = context.assets.open(BUNDLED_ASSET).use { readLimited(it) }
        (FirmwareImage.check(bytes) as? FirmwareCheck.Valid)?.image
    } catch (e: IOException) {
        null // built without firmware
    }

    private fun readAndCheck(uri: Uri): FirmwareCheck = try {
        val bytes = context.contentResolver.openInputStream(uri)?.use { readLimited(it) }
        if (bytes == null) FirmwareCheck.Invalid(FirmwareProblem.Unreadable) else FirmwareImage.check(bytes)
    } catch (e: IOException) {
        FirmwareCheck.Invalid(FirmwareProblem.Unreadable)
    } catch (e: SecurityException) {
        FirmwareCheck.Invalid(FirmwareProblem.Unreadable)
    }

    private fun displayName(uri: Uri): String {
        val fromProvider = try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } catch (e: RuntimeException) {
            null
        }
        return fromProvider ?: uri.lastPathSegment ?: uri.toString()
    }

    /** Reads at most one byte more than a firmware slot holds, so huge files don't fill the memory. */
    private fun readLimited(input: InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        while (out.size() <= FirmwareImage.MAX_SIZE) {
            val n = input.read(buffer)
            if (n < 0) break
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }

    private companion object {
        const val BUNDLED_ASSET = "firmware/xiao_fm_bridge.bin"
    }
}
