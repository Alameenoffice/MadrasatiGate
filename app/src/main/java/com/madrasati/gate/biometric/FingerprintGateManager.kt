package com.madrasati.gate.biometric

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class UsbReaderState(
    val connected: Boolean = false,
    val deviceName: String = "",
    val vendorLabel: String = "لا يوجد قارئ USB (جاهز للتوصيل OTG)",
    val hasPermission: Boolean = false
)

class FingerprintGateManager(private val activity: FragmentActivity) {
    private val usbManager = activity.getSystemService(Context.USB_SERVICE) as? UsbManager
    private val _usbState = MutableStateFlow(UsbReaderState())
    val usbState: StateFlow<UsbReaderState> = _usbState.asStateFlow()

    companion object {
        private const val ACTION_USB_PERMISSION = "com.madrasati.gate.USB_FINGERPRINT_PERMISSION"
        private val KNOWN_VENDORS = mapOf(
            0x1B55 to "ZKTeco", 0x1162 to "SecuGen", 0x05BA to "DigitalPersona",
            0x2C0F to "Mantra", 0x1491 to "Futronic", 0x0BCA to "Startek",
            0x10C4 to "USB-Serial (R307/AS608)", 0x1A86 to "CH340 (R307/AS608)", 0x0403 to "FTDI (R307/AS608)"
        )
    }

    private val usbReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) { refreshUsbReaders() }
    }

    fun startMonitoringUsb() {
        val filter = IntentFilter().apply {
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
            addAction(ACTION_USB_PERMISSION)
        }
        ContextCompat.registerReceiver(activity, usbReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
        refreshUsbReaders()
    }

    fun stopMonitoringUsb() { runCatching { activity.unregisterReceiver(usbReceiver) } }

    fun refreshUsbReaders() {
        val mgr = usbManager ?: return
        val devices = mgr.deviceList.values
        val dev = devices.firstOrNull { KNOWN_VENDORS.containsKey(it.vendorId) } ?: devices.firstOrNull()
        if (dev == null) {
            _usbState.value = UsbReaderState(false, "", "لا يوجد قارئ USB (جاهز للتوصيل OTG)", false)
            return
        }
        val vendor = KNOWN_VENDORS[dev.vendorId] ?: "قارئ USB (0x${dev.vendorId.toString(16)})"
        val granted = mgr.hasPermission(dev)
        _usbState.value = UsbReaderState(true, dev.productName ?: dev.deviceName, if (granted) "$vendor متصل وجاهز" else "$vendor بانتظار الإذن", granted)
        if (!granted) requestUsbPermission(dev)
    }

    private fun requestUsbPermission(device: UsbDevice) {
        val pi = PendingIntent.getBroadcast(activity, 0, Intent(ACTION_USB_PERMISSION), PendingIntent.FLAG_IMMUTABLE)
        runCatching { usbManager?.requestPermission(device, pi) }
    }

    fun isBuiltInFingerprintAvailable(): Boolean =
        BiometricManager.from(activity).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL) == BiometricManager.BIOMETRIC_SUCCESS

    fun authenticateBuiltIn(title: String, subtitle: String, onSuccess: () -> Unit, onError: (String) -> Unit) {
        val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { onSuccess() }
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                if (errorCode != BiometricPrompt.ERROR_USER_CANCELED && errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON) onError(errString.toString())
            }
        })
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title).setSubtitle(subtitle)
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
            .build()
        runCatching { prompt.authenticate(info) }.onFailure { onError(it.message ?: "تعذر تشغيل حساس البصمة") }
    }
}
