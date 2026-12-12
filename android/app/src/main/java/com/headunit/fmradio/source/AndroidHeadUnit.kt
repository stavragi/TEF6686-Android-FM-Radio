package com.headunit.fmradio.source

import android.app.Activity
import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.PixelFormat
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.PixelCopy
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.ImageView
import com.headunit.fmradio.MainActivity
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import java.lang.ref.WeakReference
import kotlin.coroutines.resume

/** [HeadUnit] on a real Android head unit. */
class AndroidHeadUnit(context: Context) : HeadUnit {
    private val app = context.applicationContext
    private val windowManager = app.getSystemService(WindowManager::class.java)
    private val main = Handler(Looper.getMainLooper())

    /** The radio screen while it's on screen, to take its picture. */
    private var radioScreen: WeakReference<Activity>? = null
    private var cover: ImageView? = null
    private val removeStuckCover = Runnable { hideCover() }

    init {
        (app as Application).registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: Activity) {
                if (activity is MainActivity) radioScreen = WeakReference(activity)
            }
            override fun onActivityDestroyed(activity: Activity) {
                if (radioScreen?.get() === activity) radioScreen = null
            }
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
        })
    }

    override fun launchableApps(): List<AuxApp> {
        val pm = app.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val found: List<ResolveInfo> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(launcher, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(launcher, 0)
        }
        return found
            .mapNotNull { info ->
                val activity = info.activityInfo ?: return@mapNotNull null
                if (activity.packageName == app.packageName) return@mapNotNull null
                AuxApp(activity.packageName, activity.name, info.loadLabel(pm).toString().trim())
            }
            .distinctBy { it.packageName to it.activityName }
    }

    override fun openAuxApp(app: AuxApp): Boolean = start(
        Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setClassName(app.packageName, app.activityName)
            .addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED or
                    Intent.FLAG_ACTIVITY_NO_ANIMATION,
            ),
    )

    override fun bringRadioBack() {
        start(
            Intent(app, MainActivity::class.java).addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                    Intent.FLAG_ACTIVITY_NO_ANIMATION,
            ),
        )
    }

    override fun canComeBackByItself(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || Settings.canDrawOverlays(app)

    override fun canDrawOverlays(): Boolean = Settings.canDrawOverlays(app)

    override suspend fun showCover(): Boolean {
        hideCover()
        if (!canDrawOverlays()) return false
        val activity = radioScreen?.get() ?: return false
        val window = activity.window ?: return false
        val screen = window.decorView
        if (screen.width == 0 || screen.height == 0) return false
        val picture = picture(window, screen) ?: return false

        val view = ImageView(app).apply {
            setImageBitmap(picture)
            scaleType = ImageView.ScaleType.FIT_XY
            // Taps during the switch land on the picture, not on the AUX app underneath.
            isClickable = true
        }
        val at = IntArray(2).also { screen.getLocationOnScreen(it) }
        val params = WindowManager.LayoutParams(
            screen.width,
            screen.height,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.OPAQUE,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = at[0]
            y = at[1]
            windowAnimations = 0
            title = "FM Radio cover"
        }
        try {
            windowManager.addView(view, params)
        } catch (e: RuntimeException) {
            return false
        }
        cover = view
        // Whatever happens, never leave the screen covered for long.
        main.postDelayed(removeStuckCover, COVER_MAX_MS)
        // Let it reach the screen before the AUX app opens underneath.
        delay(COVER_SETTLE_MS)
        return true
    }

    override fun hideCover() {
        main.removeCallbacks(removeStuckCover)
        val view = cover ?: return
        cover = null
        try {
            windowManager.removeViewImmediate(view)
        } catch (e: IllegalArgumentException) {
            // Already gone.
        }
        view.setImageDrawable(null)
    }

    override fun leaveAux() {
        val audio = app.getSystemService(AudioManager::class.java) ?: return
        val media = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
        // Taking audio focus tells the AUX app (and any player) to stop. Some head units
        // only leave AUX when Android really plays something, so play a moment of silence.
        val giveBack = takeAudioFocus(audio, media)
        val silence = playSilence(media)
        main.postDelayed({
            silence?.release()
            giveBack()
        }, LEAVE_AUX_MS)
    }

    override fun openOverlaySettings() {
        val overlay = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${app.packageName}"))
        val appInfo = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${app.packageName}"))
        // Some head units leave out the overlay screen: fall back to the app's info page.
        if (!start(overlay.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))) start(appInfo.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** What the radio screen shows right now. */
    private suspend fun picture(window: Window, screen: View): Bitmap? {
        val bitmap = Bitmap.createBitmap(screen.width, screen.height, Bitmap.Config.ARGB_8888)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val copied = suspendCancellableCoroutine<Boolean> { done ->
                try {
                    PixelCopy.request(window, bitmap, { result -> done.resume(result == PixelCopy.SUCCESS) }, main)
                } catch (e: IllegalArgumentException) {
                    done.resume(false)
                }
            }
            if (copied) return bitmap
        }
        return try {
            screen.draw(Canvas(bitmap))
            bitmap
        } catch (e: RuntimeException) {
            null
        }
    }

    /** Takes the audio focus for good (other apps stop, not pause). Returns how to give it back. */
    private fun takeAudioFocus(audio: AudioManager, attributes: AudioAttributes): () -> Unit {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return takeAudioFocusOld(audio)
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attributes)
            .setOnAudioFocusChangeListener { }
            .build()
        audio.requestAudioFocus(request)
        return { audio.abandonAudioFocusRequest(request) }
    }

    @Suppress("DEPRECATION")
    private fun takeAudioFocusOld(audio: AudioManager): () -> Unit {
        val listener = AudioManager.OnAudioFocusChangeListener { }
        audio.requestAudioFocus(listener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
        return { audio.abandonAudioFocus(listener) }
    }

    /** Half a second of silence through the media stream. */
    private fun playSilence(attributes: AudioAttributes): AudioTrack? = try {
        val rate = 44_100
        val samples = ShortArray(rate / 2)
        AudioTrack.Builder()
            .setAudioAttributes(attributes)
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(rate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(samples.size * 2)
            .build()
            .apply {
                write(samples, 0, samples.size)
                play()
            }
    } catch (e: RuntimeException) {
        null
    }

    private fun overlayType(): Int = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
    } else {
        @Suppress("DEPRECATION")
        WindowManager.LayoutParams.TYPE_PHONE
    }

    private fun start(intent: Intent): Boolean = try {
        app.startActivity(intent)
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: SecurityException) {
        false
    }

    private companion object {
        const val COVER_SETTLE_MS = 80L
        const val COVER_MAX_MS = 8_000L

        /** How long the radio holds the audio focus when it closes. */
        const val LEAVE_AUX_MS = 1_000L
    }
}
