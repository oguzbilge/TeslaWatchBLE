package com.oguzbilge.teslawatchble

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.Gravity
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.oguzbilge.teslawatchble.ble.TeslaBleClient
import com.oguzbilge.teslawatchble.crypto.KeyManager

class MainActivity : ComponentActivity() {
    private lateinit var keyManager: KeyManager
    private lateinit var bleClient: TeslaBleClient
    private lateinit var statusText: TextView

    private val permLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        if (perms.values.all { it }) bleClient.startConnection()
        else statusText.text = "Bluetooth izinleri gerekli"
    }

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
        val missing = needed.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) bleClient.startConnection() else permLauncher.launch(missing.toTypedArray())
    }

    override fun onDestroy() { bleClient.close(); super.onDestroy() }
}
