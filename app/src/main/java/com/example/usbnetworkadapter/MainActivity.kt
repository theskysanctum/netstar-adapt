package com.example.usbnetworkadapter

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.res.ColorStateList
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private class StatusCard(
        val label: TextView,
        val dot: View,
        val title: TextView,
        val sub: TextView
    )

    private lateinit var phoneCard: StatusCard
    private lateinit var usbCard: StatusCard
    private lateinit var computerCard: StatusCard
    private lateinit var helperText: TextView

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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        phoneCard = bindCard(R.id.card_phone, R.string.label_phone_internet)
        usbCard = bindCard(R.id.card_usb, R.string.label_usb_link)
        computerCard = bindCard(R.id.card_computer, R.string.label_computer_side)
        helperText = findViewById(R.id.helper_text)

        findViewById<MaterialButton>(R.id.button_open_settings).setOnClickListener {
            openTetheringSettings()
        }
    }

    private fun bindCard(rootId: Int, labelRes: Int): StatusCard {
        val root = findViewById<View>(rootId)
        val card = StatusCard(
            root.findViewById(R.id.label),
            root.findViewById(R.id.dot),
            root.findViewById(R.id.title),
            root.findViewById(R.id.sub)
        )
        card.label.setText(labelRes)
        return card
    }

    override fun onResume() {
        super.onResume()
        connectivity.registerDefaultNetworkCallback(networkCallback, handler)
        handler.post(ticker)
    }

    override fun onPause() {
        handler.removeCallbacks(ticker)
        connectivity.unregisterNetworkCallback(networkCallback)
        super.onPause()
    }

    private fun refresh() {
        val capabilities = connectivity.getNetworkCapabilities(connectivity.activeNetwork)
        val hasInternet = capabilities != null &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)

        if (capabilities != null && hasInternet) {
            val title = when {
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ->
                    getString(R.string.internet_wifi)
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ->
                    getString(R.string.internet_mobile)
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ->
                    getString(R.string.internet_ethernet)
                else ->
                    getString(R.string.internet_connected)
            }
            setCard(
                phoneCard, R.color.status_green,
                title, getString(R.string.internet_ok_sub)
            )
        } else {
            val sub = when {
                capabilities == null -> getString(R.string.internet_none_sub)
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ->
                    getString(R.string.internet_none_wifi_sub)
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ->
                    getString(R.string.internet_none_mobile_sub)
                else -> getString(R.string.internet_none_sub)
            }
            setCard(
                phoneCard, R.color.status_amber,
                getString(R.string.internet_none), sub
            )
        }

        val tetherOn = findUsbTetherInterface() != null
        val cableConnected = isUsbPowered()

        when {
            tetherOn && !hasInternet -> {
                setCard(
                    usbCard, R.color.status_green,
                    getString(R.string.usb_on), getString(R.string.usb_on_sub)
                )
                setCard(
                    computerCard, R.color.status_amber,
                    getString(R.string.pc_no_internet),
                    getString(R.string.pc_no_internet_sub)
                )
            }
            tetherOn -> {
                setCard(
                    usbCard, R.color.status_green,
                    getString(R.string.usb_on), getString(R.string.usb_on_sub)
                )
                setCard(
                    computerCard, R.color.status_green,
                    getString(R.string.pc_ready), getString(R.string.pc_ready_sub)
                )
            }
            cableConnected -> {
                setCard(
                    usbCard, R.color.status_amber,
                    getString(R.string.usb_off), getString(R.string.usb_off_sub)
                )
                setCard(
                    computerCard, R.color.status_gray,
                    getString(R.string.pc_waiting), getString(R.string.pc_waiting_sub)
                )
            }
            else -> {
                setCard(
                    usbCard, R.color.status_gray,
                    getString(R.string.usb_none), getString(R.string.usb_none_sub)
                )
                setCard(
                    computerCard, R.color.status_gray,
                    getString(R.string.pc_none), getString(R.string.pc_none_sub)
                )
            }
        }

        helperText.setText(if (tetherOn) R.string.helper_on else R.string.helper_off)
    }

    private fun setCard(card: StatusCard, colorRes: Int, titleText: String, subText: String) {
        card.dot.backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(this, colorRes))
        card.title.text = titleText
        card.sub.text = subText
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
        private const val REFRESH_MS = 1500L
        private const val TAG = "UsbAdapter"
    }
}
