package com.headunit.fmradio.ui

import android.content.Context
import com.headunit.fmradio.R
import com.headunit.fmradio.data.UserMessage
import java.util.Locale

object Format {
    /**
     * "101.8" for 101800 kHz, "101.85" when the frequency isn't on a 100 kHz step.
     * Always uses a dot, whatever the system language.
     */
    fun mhz(khz: Int): String =
        if (khz % 100 == 0) {
            String.format(Locale.US, "%.1f", khz / 1000.0)
        } else {
            String.format(Locale.US, "%.2f", khz / 1000.0)
        }
}

fun messageText(context: Context, message: UserMessage): String = when (message) {
    UserMessage.NotConnected -> context.getString(R.string.msg_not_connected)
    is UserMessage.Rejected -> context.getString(R.string.msg_rejected, message.reason)
}
