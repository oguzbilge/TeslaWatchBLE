package com.oguzbilge.teslawatchble

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.os.*
import android.util.Base64
import android.view.Gravity
import android.widget.*
import java.security.*
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.util.*
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

class MainActivity : Activity() {
    private val SVC_UUID = UUID.fromString("00000211-b2d1-43f0-9b88-960cebf8b91e")
    private val TX_UUID = UUID.fromString("00000212-b2d1-43f0-9b88-960cebf8b91e")
    private val RX_UUID = UUID.fromString("00000213-b2d1-43f0-9b88-960cebf8b91e")

    private var gatt: BluetoothGatt? = null
    private var txChar: BluetoothGattCharacteristic? = null
    private var rxChar: BluetoothGattCharacteristic? = null
    private var vehiclePubKey: ByteArray? = null
    private var sessionCounter = 1
    private var rxBuffer = ByteArray(0)
    private lateinit var statusText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val w = resources.displayMetrics.widthPixels
        var isLocked = true
        var portOpen = false
        var frunkConfirm = false

        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }

        statusText = TextView(this).apply {
            text = "Araç Taranıyor..."
            setTextColor(Color.CYAN)
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(24, 20, 24, 0)
        }

        val dotList = listOf(
            "●  ○  ○  ○  ○",
            "○  ●  ○  ○  ○",
            "○  ○  ●  ○  ○",
            "○  ○  ○  ●  ○",
            "○  ○  ○  ○  ●"
        )
        val dots = TextView(this).apply {
            text = dotList[0]
            setTextColor(Color.LTGRAY)
            textSize = 11f
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 16)
        }

        val hsv = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }

        fun vib() {
            (getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator)?.vibrate(
                VibrationEffect.createOneShot(45, VibrationEffect.DEFAULT_AMPLITUDE)
            )
        }

        fun pageBox(): LinearLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(w, LinearLayout.LayoutParams.MATCH_PARENT)
            setPadding(42, 48, 42, 40)
        }

        val p1 = pageBox()
        val lockBtn = makeBtn("KİLİTLE", "#B71C1C") {}
        lockBtn.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 150)
        lockBtn.textSize = 16f
        lockBtn.setOnClickListener {
            vib()
            if (isLocked) {
                sendCmd(2)
                isLocked = false
                lockBtn.text = "KİLİT AÇ"
                lockBtn.setBackgroundColor(Color.parseColor("#1B5E20"))
            } else {
                sendCmd(1)
                isLocked = true
                lockBtn.text = "KİLİTLE"
                lockBtn.setBackgroundColor(Color.parseColor("#B71C1C"))
            }
        }
        p1.addView(lockBtn)

        val p2 = pageBox()
        val portBtn = makeBtn("ŞARJ PORTU AÇ", "#00838F") {}
        portBtn.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 150)
        portBtn.textSize = 14f
        portBtn.setOnClickListener {
            vib()
            if (!portOpen) {
                sendClosure(3)
                portOpen = true
                portBtn.text = "ŞARJ PORTU KAPAT"
                portBtn.setBackgroundColor(Color.parseColor("#004D40"))
            } else {
                sendClosure(4)
                portOpen = false
                portBtn.text = "ŞARJ PORTU AÇ"
                portBtn.setBackgroundColor(Color.parseColor("#00838F"))
            }
        }
        p2.addView(portBtn)

        val p3 = pageBox()
        val trunkBtn = makeBtn("ARKA BAGAJ\nAÇ / KAPAT", "#4527A0") { sendClosure(2) }
        trunkBtn.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 150)
        trunkBtn.textSize = 14f
        p3.addView(trunkBtn)

        val p4 = pageBox()
        p4.addView(makeBtn("ANAHTAR EŞLEŞTİR", "#E65100") { sendPair() })
        p4.addView(makeBtn("YENİDEN BAĞLAN", "#424242") { startScan() })

        val p5 = pageBox()
        val frunkBtn = makeBtn("FRUNK (ÖN BAGAJ)", "#1565C0") {}
        frunkBtn.setOnClickListener {
            vib()
            if (!frunkConfirm) {
                frunkConfirm = true
                frunkBtn.text = "EMİN MİSİN? BAS"
                frunkBtn.setBackgroundColor(Color.parseColor("#D84315"))
                frunkBtn.postDelayed({
                    frunkConfirm = false
                    frunkBtn.text = "FRUNK (ÖN BAGAJ)"
                    frunkBtn.setBackgroundColor(Color.parseColor("#1565C0"))
                }, 4000)
            } else {
                frunkConfirm = false
                frunkBtn.text = "FRUNK AÇILIYOR"
                frunkBtn.setBackgroundColor(Color.parseColor("#1565C0"))
                sendClosure(1)
            }
        }
        p5.addView(frunkBtn)
        p5.addView(makeBtn("UYANDIR / DURUM", "#37474F") { requestSessionInfo() })

        row.addView(p1); row.addView(p2); row.addView(p3); row.addView(p4); row.addView(p5)
        hsv.addView(row)

        hsv.setOnTouchListener { v, ev ->
            if (ev.action == android.view.MotionEvent.ACTION_UP || ev.action == android.view.MotionEvent.ACTION_CANCEL) {
                val page = ((v.scrollX + w / 2) / w).coerceIn(0, 4)
                v.post { (v as HorizontalScrollView).smoothScrollTo(page * w, 0) }
                dots.text = dotList[page]
            }
            false
        }

        root.addView(hsv)
        root.addView(statusText, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP))
        root.addView(dots, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
        setContentView(root)

        requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.ACCESS_FINE_LOCATION), 1)
    }

    override fun onRequestPermissionsResult(req: Int, perms: Array<out String>, res: IntArray) {
        if (res.all { it == PackageManager.PERMISSION_GRANTED }) startScan() else statusText.text = "İzin Gerekli!"
    }

    private fun makeBtn(label: String, hex: String, action: () -> Unit): Button {
        return Button(this).apply {
            text = label
            setTextColor(Color.WHITE)
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setBackgroundColor(Color.parseColor(hex))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 88).apply { setMargins(0, 6, 0, 6) }
            setOnClickListener {
                (getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator)?.vibrate(VibrationEffect.createOneShot(40, VibrationEffect.DEFAULT_AMPLITUDE))
                action()
            }
        }
    }

    private fun ensureKeyPair() {
        val prefs = getSharedPreferences("tesla_ble", Context.MODE_PRIVATE)
        if (!prefs.contains("priv")) {
            val kpg = KeyPairGenerator.getInstance("EC")
            kpg.initialize(ECGenParameterSpec("secp256r1"))
            val kp = kpg.generateKeyPair()
            val pub = kp.public as ECPublicKey
            val x = pub.w.affineX.toByteArray().takeLast(32).toByteArray().let { ByteArray(32 - it.size) + it }
            val y = pub.w.affineY.toByteArray().takeLast(32).toByteArray().let { ByteArray(32 - it.size) + it }
            prefs.edit().putString("priv", Base64.encodeToString(kp.private.encoded, Base64.NO_WRAP))
                .putString("pub", Base64.encodeToString(byteArrayOf(0x04) + x + y, Base64.NO_WRAP)).apply()
        }
    }

    private fun getPubBytes(): ByteArray = Base64.decode(getSharedPreferences("tesla_ble", Context.MODE_PRIVATE).getString("pub", ""), Base64.NO_WRAP)

    @SuppressLint("MissingPermission")
    private fun startScan() {
        gatt?.close()
        vehiclePubKey = null
        statusText.text = "Model Y Aranıyor..."
        val scanner = (getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter.bluetoothLeScanner
        val filter = ScanFilter.Builder().setServiceUuid(ParcelUuid(SVC_UUID)).build()
        scanner.startScan(listOf(filter), ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), object : ScanCallback() {
            override fun onScanResult(type: Int, res: ScanResult) {
                scanner.stopScan(this)
                runOnUiThread { statusText.text = "Bağlanıyor..." }
                gatt = res.device.connectGatt(this@MainActivity, false, gattCb, BluetoothDevice.TRANSPORT_LE)
            }
        })
    }

    @SuppressLint("MissingPermission")
    private val gattCb = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) g.requestMtu(512)
            else runOnUiThread { statusText.text = "Bağlantı Kesildi" }
        }
        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) { g.discoverServices() }
        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            val svc = g.getService(SVC_UUID) ?: return
            txChar = svc.getCharacteristic(TX_UUID)
            rxChar = svc.getCharacteristic(RX_UUID)
            rxChar?.let {
                g.setCharacteristicNotification(it, true)
                val desc = it.getDescriptor(UUID.fromString("00002902-0000-1000-8000-00805f9b34fb"))
                desc.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                g.writeDescriptor(desc)
            }
        }
        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
            runOnUiThread { statusText.text = "Oturum Açılıyor..." }
            requestSessionInfo()
        }
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            rxBuffer += c.value
            if (rxBuffer.size >= 2) {
                val len = ((rxBuffer[0].toInt() and 0xFF) shl 8) or (rxBuffer[1].toInt() and 0xFF)
                if (rxBuffer.size >= len + 2) {
                    val frame = rxBuffer.copyOfRange(2, len + 2)
                    rxBuffer = rxBuffer.copyOfRange(len + 2, rxBuffer.size)
                    parseFrame(frame)
                }
            }
        }
    }

    private fun parseFrame(data: ByteArray) {
        val idx = data.indexOf(0x04.toByte())
        if (idx >= 0 && data.size >= idx + 65) {
            vehiclePubKey = data.copyOfRange(idx, idx + 65)
            runOnUiThread { statusText.text = "HAZIR (BLE Bağlı)"; statusText.setTextColor(Color.GREEN) }
        } else {
            runOnUiThread { statusText.text = "Komut İletildi" }
        }
    }

    @SuppressLint("MissingPermission")
    private fun writePayload(proto: ByteArray) {
        val frame = byteArrayOf(((proto.size shr 8) and 0xFF).toByte(), (proto.size and 0xFF).toByte()) + proto
        txChar?.let { it.value = frame; gatt?.writeCharacteristic(it) }
    }

    private fun requestSessionInfo() {
        val pub = getPubBytes()
        val req = byteArrayOf(0x12, (pub.size + 4).toByte(), 0x0A, pub.size.toByte()) + pub + byteArrayOf(0x10, 0x02)
        val env = byteArrayOf(0x0A, 0x02, 0x08, 0x02, 0x1A, req.size.toByte()) + req
        writePayload(env)
    }

    private fun sendPair() {
        val pub = getPubBytes()
        val wl = byteArrayOf(0x0A, (pub.size + 4).toByte(), 0x0A, pub.size.toByte()) + pub + byteArrayOf(0x10, 0x01, 0x18, 0x02)
        val vc = byteArrayOf(0x12, wl.size.toByte()) + wl
        val env = byteArrayOf(0x0A, 0x02, 0x08, 0x02, 0x12, vc.size.toByte()) + vc
        writePayload(env)
        statusText.text = "Konsola Kart Okutun!"
    }

    private fun sendCmd(rke: Int) { sendEncrypted(byteArrayOf(0x12, 0x02, 0x08, rke.toByte())) }
    private fun sendClosure(tr: Int) { sendEncrypted(byteArrayOf(0x2A, 0x02, (if (tr == 1) 0x08 else 0x10), 0x03)) }

    private fun sendEncrypted(action: ByteArray) {
        val vPub = vehiclePubKey ?: run { statusText.text = "Önce Bağlanın"; return }
        try {
            val prefs = getSharedPreferences("tesla_ble", Context.MODE_PRIVATE)
            val kf = KeyFactory.getInstance("EC")
            val priv = kf.generatePrivate(java.security.spec.PKCS8EncodedKeySpec(Base64.decode(prefs.getString("priv", ""), Base64.NO_WRAP)))
            val ecSpec = org.bouncycastle.jce.ECNamedCurveTable.getParameterSpec("secp256r1")
            val pubSpec = org.bouncycastle.jce.spec.ECPublicKeySpec(ecSpec.curve.decodePoint(vPub), ecSpec)
            val bKey = org.bouncycastle.jce.provider.BouncyCastleProvider().let { KeyFactory.getInstance("EC", it).generatePublic(pubSpec) }
            val ka = KeyAgreement.getInstance("ECDH")
            ka.init(priv); ka.doPhase(bKey, true)
            val key = MessageDigest.getInstance("SHA-1").digest(ka.generateSecret()).copyOf(16)
            val nonce = ByteArray(12).apply { SecureRandom().nextBytes(this) }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
            val enc = cipher.doFinal(action)
            val ct = enc.copyOf(enc.size - 16)
            val tag = enc.copyOfRange(enc.size - 16, enc.size)
            val pub = getPubBytes()
            val sig = byteArrayOf(0x0A, (pub.size + 2).toByte(), 0x0A, pub.size.toByte()) + pub +
                      byteArrayOf(0x1A, (nonce.size + 6 + tag.size).toByte(), 0x0A, nonce.size.toByte()) + nonce +
                      byteArrayOf(0x10, (sessionCounter++).toByte(), 0x22, tag.size.toByte()) + tag
            val env = byteArrayOf(0x0A, 0x02, 0x08, 0x02, 0x12, ct.size.toByte()) + ct + byteArrayOf(0x1A, sig.size.toByte()) + sig
            writePayload(env)
            statusText.text = "Gönderildi (#$sessionCounter)"
        } catch (e: Exception) { statusText.text = "Hata: ${e.message}" }
    }
}
