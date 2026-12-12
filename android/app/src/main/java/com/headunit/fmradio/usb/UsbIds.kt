package com.headunit.fmradio.usb

/** USB IDs of the XIAO ESP32-S3. Keep in sync with res/xml/usb_device_filter.xml. */
object UsbIds {
    data class Id(val vendorId: Int, val productId: Int)

    val SUPPORTED = listOf(
        Id(0x303A, 0x1001), // Espressif USB-Serial/JTAG (Arduino "Hardware CDC and JTAG")
        Id(0x2886, 0x0056), // Seeed XIAO ESP32-S3 in TinyUSB mode
    )

    fun matches(vendorId: Int, productId: Int): Boolean =
        SUPPORTED.any { it.vendorId == vendorId && it.productId == productId }
}
