package com.netstar.adapt

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.net.ConnectivityManager
import android.net.Uri
import android.net.Network
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.appcompat.app.AppCompatActivity
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private var pageReady = false

    private val handler = Handler(Looper.getMainLooper())

    private val ticker = object : Runnable {
        override fun run() {
            refresh()
            handler.postDelayed(this, REFRESH_MS)
        }
    }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            refresh()
        }

        override fun onLost(network: Network) {
            refresh()
        }

        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
            refresh()
        }
    }

    private val connectivity: ConnectivityManager
        get() = getSystemService(ConnectivityManager::class.java)

    inner class Bridge {
        @JavascriptInterface
        fun getPalette(): String = launcherPalette()

        @JavascriptInterface
        fun openTethering() {
            runOnUiThread { openTetheringSettings() }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        webView = WebView(this).apply {
            setBackgroundColor(Color.parseColor("#0F1419"))
            settings.javaScriptEnabled = true
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String?) {
                    pageReady = true
                    refresh()
                }
            }
            addJavascriptInterface(Bridge(), "Android")
        }
        setContentView(webView)
        webView.loadUrl("file:///android_asset/index.html")
    }

    override fun onResume() {
        super.onResume()
        connectivity.registerDefaultNetworkCallback(networkCallback, handler)
        handler.post(ticker)
        if (::webView.isInitialized) {
            webView.onResume()
            if (pageReady) {
                webView.evaluateJavascript("window.netstarApplyTheme&&window.netstarApplyTheme()", null)
            }
        }
    }

    override fun onPause() {
        handler.removeCallbacks(ticker)
        connectivity.unregisterNetworkCallback(networkCallback)
        if (::webView.isInitialized) webView.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        if (::webView.isInitialized) {
            webView.removeJavascriptInterface("Android")
            webView.destroy()
        }
        super.onDestroy()
    }

    private fun refresh() {
        if (!pageReady) return

        val capabilities = connectivity.getNetworkCapabilities(connectivity.activeNetwork)
        val hasInternet = capabilities != null &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)

        val internet = when {
            capabilities != null && hasInternet -> when {
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "mobile"
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ethernet"
                else -> "connected"
            }
            capabilities == null -> "none"
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "none_wifi"
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "none_mobile"
            else -> "none"
        }

        val tetherOn = findUsbTetherInterface() != null
        val cableConnected = isUsbPowered()

        val usb: String
        val computer: String
        when {
            tetherOn && !hasInternet -> {
                usb = "on"
                computer = "no_internet"
            }
            tetherOn -> {
                usb = "on"
                computer = "ready"
            }
            cableConnected -> {
                usb = "off"
                computer = "waiting"
            }
            else -> {
                usb = "none"
                computer = "none"
            }
        }

        val js = "window.updateState({internet:'$internet',usb:'$usb',computer:'$computer',tetherOn:$tetherOn})"
        webView.evaluateJavascript(js, null)
    }

    private fun isUsbPowered(): Boolean {
        val battery = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?: return false
        return battery.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ==
            BatteryManager.BATTERY_PLUGGED_USB
    }

    private fun findUsbTetherInterface(): String? {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
            while (interfaces.hasMoreElements()) {
                val ni = interfaces.nextElement()
                if (!ni.isUp || ni.isLoopback) continue
                val name = ni.name.lowercase(Locale.ROOT)
                // A Wi-Fi or mobile data link can also use the 192.168.42.x range.
                // Skip those names so a home or office Wi-Fi network does not look like tethering.
                if (isWirelessOrMobile(name)) continue
                val namedLikeUsb =
                    name.startsWith("rndis") || name.startsWith("usb") || name.startsWith("ncm")
                val addresses = ni.inetAddresses
                while (addresses.hasMoreElements()) {
                    val address = addresses.nextElement()
                    if (address !is Inet4Address || address.isLoopbackAddress) continue
                    // Match the interface name, or the address range that Android uses for
                    // USB tethering, so phones with other interface names still work.
                    if (namedLikeUsb || isUsbTetherAddress(address)) return ni.name
                }
            }
            null
        } catch (e: Exception) {
            Log.w(TAG, "Could not read the network interface list", e)
            null
        }
    }

    private fun isWirelessOrMobile(name: String): Boolean {
        val prefixes = listOf(
            "wlan", "swlan", "wifi", "p2p",
            "rmnet", "ccmni", "seth", "radio", "dummy",
            "tun", "ppp"
        )
        return prefixes.any { name.startsWith(it) }
    }

    private fun isUsbTetherAddress(address: Inet4Address): Boolean {
        val octets = address.address
        return octets.size == 4 &&
            (octets[0].toInt() and 0xFF) == 192 &&
            (octets[1].toInt() and 0xFF) == 168 &&
            (octets[2].toInt() and 0xFF) == 42
    }

    private fun launcherPalette(): String {
        return try {
            val result = contentResolver.call(
                Uri.parse(LAUNCHER_SETTINGS), METHOD_GET_PALETTE, null, null
            )
            val hex = result?.getString(RESULT_PALETTE).orEmpty()
            if (Regex("^#[0-9a-fA-F]{6}$").matches(hex)) hex.lowercase(Locale.ROOT) else ""
        } catch (e: Exception) {
            ""
        }
    }

    private fun openTetheringSettings() {
        val pages = listOf(
            Intent().setComponent(
                ComponentName("com.android.settings", "com.android.settings.TetherSettings")
            ),
            Intent(Settings.ACTION_WIRELESS_SETTINGS)
        )
        for (page in pages) {
            try {
                startActivity(page)
                return
            } catch (e: Exception) {
                // This page does not exist on this phone. Try the next one.
            }
        }
    }

    companion object {
        private const val LAUNCHER_SETTINGS = "content://com.netstar.launcher.settings"
        private const val METHOD_GET_PALETTE = "get_palette"
        private const val RESULT_PALETTE = "palette"
        private const val REFRESH_MS = 1500L
        private const val TAG = "UsbAdapter"
    }
}
