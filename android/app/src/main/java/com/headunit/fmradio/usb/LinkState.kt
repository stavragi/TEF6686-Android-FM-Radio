package com.headunit.fmradio.usb

/** State of the USB connection to the XIAO. */
sealed interface LinkState {
    /** No XIAO plugged in. */
    data object NoDevice : LinkState

    /** Android is showing the "allow USB access" dialog. */
    data object WaitingForPermission : LinkState

    data object PermissionDenied : LinkState

    data class Connected(val deviceName: String) : LinkState

    data class Failed(val reason: String) : LinkState
}
