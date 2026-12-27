package io.github.moiseszeleny.tecladobt

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

@SuppressLint("MissingPermission")
class MainActivity : ComponentActivity() {
    private val hid: HidController by viewModels()
    private var granted by mutableStateOf(false)
    private var devices by mutableStateOf(emptyList<BluetoothDevice>())

    private val permissions =
        if (Build.VERSION.SDK_INT >= 31) {
            arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_ADVERTISE)
        } else {
            emptyArray()
        }

    private val askPermissions =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refresh() }
    private val launchSystemDialog =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { refresh() }

    private val bluetoothEvents = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = refresh()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            App(
                hid = hid,
                granted = granted,
                devices = devices,
                onGrant = { askPermissions.launch(permissions) },
                onEnable = { launchSystemDialog.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) },
                onDiscoverable = {
                    launchSystemDialog.launch(
                        Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE)
                            .putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 180),
                    )
                },
            )
        }
        if (savedInstanceState == null && !hasPermissions()) askPermissions.launch(permissions)
    }

    override fun onStart() {
        super.onStart()
        // Son difusiones protegidas del sistema: ninguna otra app puede enviarlas
        registerReceiver(
            bluetoothEvents,
            IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED).apply {
                addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
            },
        )
        refresh()
    }

    override fun onStop() {
        unregisterReceiver(bluetoothEvents)
        super.onStop()
    }

    private fun hasPermissions() =
        permissions.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    private fun refresh() {
        granted = hasPermissions()
        if (!granted) return
        hid.start()
        devices = hid.bonded()
    }
}
