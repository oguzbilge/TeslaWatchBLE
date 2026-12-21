package com.oguzbilge.teslawatchble

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.Gravity
import android.widget.*
import com.oguzbilge.teslawatchble.ble.TeslaBleClient
import com.oguzbilge.teslawatchble.crypto.KeyManager

class MainActivity : Activity() {
    private lateinit var keyManager: KeyManager
    private lateinit var bleClient: TeslaBleClient
    private lateinit var statusText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        keyManager = KeyManager(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(28, 36, 28, 36)
        }

        statusText = TextView(this).apply { text = "Hazır"; textSize = 14f; gravity = Gravity.CENTER }
        val vinInput = EditText(this).apply { hint = "17 Haneli VIN"; setText(keyManager.getVin()); textSize = 13f; isSingleLine = true }
        val connectBtn = Button(this).apply {
            text = "Bağlan & Oturum Aç"
            setOnClickListener { keyManager.saveVin(vinInput.text.toString()); checkAndConnect() }
        }
        val pairBtn = Button(this).apply {
            text = "Anahtar Kartı Eşleştir"
            setOnClickListener { bleClient.sendPairingRequest() }
        }

        root.addView(statusText)
        root.addView(vinInput)
        root.addView(connectBtn)
        root.addView(pairBtn)
        setContentView(ScrollView(this).apply { addView(root) })

        bleClient = TeslaBleClient(this, keyManager) { state -> runOnUiThread { statusText.text = state } }
    }

    private fun checkAndConnect() {
        val needed = arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        val missing = needed.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) bleClient.startConnection() else requestPermissions(missing.toTypedArray(), 101)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        if (requestCode == 101 && grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }) {
            bleClient.startConnection()
        } else {
            statusText.text = "Bluetooth izinleri gerekli"
        }
    }

    override fun onDestroy() { bleClient.close(); super.onDestroy() }
}
