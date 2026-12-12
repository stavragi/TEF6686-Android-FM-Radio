package com.headunit.fmradio

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.headunit.fmradio.ui.RadioScreen
import com.headunit.fmradio.ui.RadioViewModel
import com.headunit.fmradio.ui.messageText
import com.headunit.fmradio.ui.theme.RadioTheme

class MainActivity : ComponentActivity() {

    private val repository get() = (application as FmRadioApp).repository
    private val aux get() = (application as FmRadioApp).aux

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Back closes the radio, so the head unit leaves AUX (Android 12+ would only hide it).
        // Home keeps it playing in the background.
        onBackPressedDispatcher.addCallback(this) { finish() }
        setContent {
            RadioTheme {
                val viewModel: RadioViewModel = viewModel(factory = RadioViewModel.Factory)
                val state by viewModel.uiState.collectAsStateWithLifecycle()
                val context = LocalContext.current
                LaunchedEffect(viewModel) {
                    viewModel.messages.collect { message ->
                        Toast.makeText(context, messageText(context, message), Toast.LENGTH_SHORT).show()
                    }
                }
                RadioScreen(state = state, actions = viewModel)
            }
        }
    }

    /** The radio came to the front: switch the head unit to AUX (see AuxSwitcher). */
    override fun onStart() {
        super.onStart()
        aux.radioShown()
    }

    override fun onResume() {
        super.onResume()
        repository.connect()
    }

    override fun onStop() {
        super.onStop()
        aux.radioHidden(changingConfigurations = isChangingConfigurations)
    }

    /** Closed with Back or swiped away in Recents: the head unit leaves AUX. */
    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) aux.radioClosed()
    }

    /** Called when the XIAO is plugged in while the app is already open. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        repository.connect()
    }
}
