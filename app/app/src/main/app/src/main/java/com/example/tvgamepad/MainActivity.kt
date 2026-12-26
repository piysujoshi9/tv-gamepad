package com.example.tvgamepad

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.*
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {
    private var hid: BluetoothHidDevice? = null
    private var tv: BluetoothDevice? = null
    private var buttons = 0
    private val dirs = BooleanArray(4) // up, right, down, left
    private lateinit var status: TextView
    private val adapter: BluetoothAdapter? by lazy { BluetoothAdapter.getDefaultAdapter() }

    private val descriptor = intArrayOf(
        0x05,0x01, 0x09,0x05, 0xA1,0x01,
        0x05,0x09, 0x19,0x01, 0x29,0x10, 0x15,0x00, 0x25,0x01,
        0x75,0x01, 0x95,0x10, 0x81,0x02,
        0x05,0x01, 0x09,0x39, 0x15,0x00, 0x25,0x07, 0x35,0x00,
        0x46,0x3B,0x01, 0x65,0x14, 0x75,0x04, 0x95,0x01, 0x81,0x42,
        0x65,0x00, 0x75,0x04, 0x95,0x01, 0x81,0x03,
        0xC0
    ).map { it.toByte() }.toByteArray()

    private val callback = object : BluetoothHidDevice.Callback() {
        override fun onAppStatusChanged(device: BluetoothDevice?, registered: Boolean) {
            status.text = if (registered) "Gamepad ready ✅" else "Register nahi hua"
        }
        override fun onConnectionStateChanged(device: BluetoothDevice, state: Int) {
            if (state == BluetoothProfile.STATE_CONNECTED) {
                tv = device
                status.text = "Connected: ${device.name}"
            } else if (state == BluetoothProfile.STATE_DISCONNECTED) {
                tv = null
                status.text = "Disconnected"
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildScreen()
        if (Build.VERSION.SDK_INT >= 31 &&
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT), 1)
        } else startHid()
    }

    override fun onRequestPermissionsResult(code: Int, p: Array<out String>, r: IntArray) {
        if (r.firstOrNull() == PackageManager.PERMISSION_GRANTED) startHid()
    }

    override fun onResume() {
        super.onResume()
        register()
    }

    private fun startHid() {
        adapter?.getProfileProxy(this, object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                hid = proxy as BluetoothHidDevice
                register()
            }
            override fun onServiceDisconnected(profile: Int) { hid = null }
        }, BluetoothProfile.HID_DEVICE)
    }

    private fun register() {
        val sdp = BluetoothHidDeviceAppSdpSettings(
            "TV Gamepad", "Gamepad", "Piyush",
            BluetoothHidDevice.SUBCLASS2_GAMEPAD, descriptor)
        hid?.registerApp(sdp, null, null, mainExecutor, callback)
    }

    private fun send() {
        val (u, r, d, l) = dirs.toList()
        val hat = when {
            u && r -> 1
            r && d -> 3
            d && l -> 5
            l && u -> 7
            u -> 0
            r -> 2
            d -> 4
            l -> 6
            else -> 8
        }
        val report = byteArrayOf(buttons.toByte(), (buttons shr 8).toByte(), hat.toByte())
        tv?.let { hid?.sendReport(it, 0, report) }
    }

    private fun key(label: String, onPress: (Boolean) -> Unit) = Button(this).apply {
        text = label
        setOnTouchListener { _, e ->
            if (e.actionMasked == MotionEvent.ACTION_DOWN) { onPress(true); send() }
            if (e.actionMasked == MotionEvent.ACTION_UP ||
                e.actionMasked == MotionEvent.ACTION_CANCEL) { onPress(false); send() }
            false
        }
    }

    private fun pad(label: String, number: Int) = key(label) { down ->
        val bit = 1 shl (number - 1)
        buttons = if (down) buttons or bit else buttons and bit.inv()
    }

    private fun arrow(label: String, i: Int) = key(label) { dirs[i] = it }

    private fun column(vararg views: android.view.View) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        views.forEach { addView(it) }
    }

    private fun row(vararg views: android.view.View) = LinearLayout(this).apply {
        gravity = Gravity.CENTER
        views.forEach { addView(it) }
    }

    private fun buildScreen() {
        status = TextView(this).apply { text = "Bluetooth ON rakho"; gravity = Gravity.CENTER }
        val visible = Button(this).apply {
            text = "Phone visible karo"
            setOnClickListener { startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE)) }
        }
        val connect = Button(this).apply {
            text = "TV se connect"
            setOnClickListener { chooseDevice() }
        }
        val left = column(arrow("▲", 0), row(arrow("◀", 3), arrow("▶", 1)), arrow("▼", 2))
        val middle = column(status, visible, connect, row(pad("SELECT", 11), pad("START", 12)))
        val right = column(pad("Y", 5), row(pad("X", 4), pad("B", 2)), pad("A", 1))
        val screen = LinearLayout(this).apply { gravity = Gravity.CENTER }
        listOf(left, middle, right).forEach {
            screen.addView(it, LinearLayout.LayoutParams(0, -1, 1f))
        }
        setContentView(screen)
    }

    private fun chooseDevice() {
        val list = adapter?.bondedDevices?.toList() ?: return
        AlertDialog.Builder(this)
            .setTitle("TV chuno")
            .setItems(list.map { it.name }.toTypedArray()) { _, i -> hid?.connect(list[i]) }
            .show()
    }
}
