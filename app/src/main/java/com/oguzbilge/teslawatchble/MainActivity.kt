package com.oguzbilge.teslawatchble

import android.Manifest
import android.view.View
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

    private fun fobBadge(
        iconType: String,
        title: String,
        ringHex: String,
        fillHex: String,
        sizePx: Int,
        onTap: (View) -> Unit
    ): View {
        val density = resources.displayMetrics.density
        val ringColor = Color.parseColor(ringHex)
        val fillColor = Color.parseColor(fillHex)

        val v = object : View(this) {
            var curRing = ringColor
            var curFill = fillColor
            var curIcon = iconType
            var curTitle = title

            val pFill = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { style = android.graphics.Paint.Style.FILL }
            val pRing = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { style = android.graphics.Paint.Style.STROKE; strokeWidth = 5f * density }
            val pGlow = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { style = android.graphics.Paint.Style.STROKE; strokeWidth = 14f * density }
            val pIcon = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                style = android.graphics.Paint.Style.STROKE
                strokeWidth = 4.5f * density
                strokeCap = android.graphics.Paint.Cap.ROUND
                strokeJoin = android.graphics.Paint.Join.ROUND
                color = Color.WHITE
            }
            val pText = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textAlign = android.graphics.Paint.Align.CENTER
                typeface = Typeface.DEFAULT_BOLD
                textSize = (if (sizePx > 260) 13f else 11f) * density
            }

            override fun onDraw(c: android.graphics.Canvas) {
                val cx = width / 2f
                val cy = height / 2f
                val r = (minOf(width, height) / 2f) - 10f * density

                pGlow.color = android.graphics.Color.argb(45, Color.red(curRing), Color.green(curRing), Color.blue(curRing))
                c.drawCircle(cx, cy, r - 2f * density, pGlow)

                pFill.color = curFill
                c.drawCircle(cx, cy, r - 4f * density, pFill)

                pRing.color = curRing
                c.drawCircle(cx, cy, r - 4f * density, pRing)

                val s = r * 0.34f
                val iy = cy - r * 0.14f
                pIcon.color = Color.WHITE

                when (curIcon) {
                    "LOCK", "UNLOCK" -> {
                        val bw = s * 1.15f
                        val bh = s * 0.9f
                        val rect = android.graphics.RectF(cx - bw / 2f, iy - bh * 0.1f, cx + bw / 2f, iy + bh * 0.9f)
                        c.drawRoundRect(rect, 5f * density, 5f * density, pIcon)
                        val sr = bw * 0.32f
                        val lift = if (curIcon == "UNLOCK") -s * 0.38f else 0f
                        val shackle = android.graphics.RectF(cx - sr, iy - bh * 0.1f - sr * 1.3f + lift, cx + sr, iy - bh * 0.1f + sr * 0.7f + lift)
                        c.drawArc(shackle, 180f, if (curIcon == "UNLOCK") 145f else 180f, false, pIcon)
                        c.drawCircle(cx, iy + bh * 0.4f, 2.2f * density, pIcon)
                    }
                    "PORT" -> {
                        val path = android.graphics.Path().apply {
                            moveTo(cx + s * 0.15f, iy - s * 0.85f)
                            lineTo(cx - s * 0.45f, iy + s * 0.08f)
                            lineTo(cx + s * 0.05f, iy + s * 0.08f)
                            lineTo(cx - s * 0.15f, iy + s * 0.9f)
                            lineTo(cx + s * 0.48f, iy - s * 0.08f)
                            lineTo(cx - s * 0.02f, iy - s * 0.08f)
                            close()
                        }
                        c.drawPath(path, pIcon)
                    }
                    "TRUNK" -> {
                        val path = android.graphics.Path().apply {
                            moveTo(cx - s * 0.95f, iy + s * 0.45f)
                            lineTo(cx - s * 0.85f, iy - s * 0.05f)
                            lineTo(cx - s * 0.25f, iy - s * 0.45f)
                            lineTo(cx + s * 0.45f, iy - s * 0.45f)
                            lineTo(cx + s * 0.95f, iy - s * 0.85f)
                            moveTo(cx + s * 0.45f, iy + s * 0.1f)
                            lineTo(cx + s * 0.95f, iy + s * 0.1f)
                            lineTo(cx + s * 0.95f, iy + s * 0.45f)
                            lineTo(cx - s * 0.95f, iy + s * 0.45f)
                        }
                        c.drawPath(path, pIcon)
                    }
                    "FRUNK" -> {
                        val path = android.graphics.Path().apply {
                            moveTo(cx - s * 0.95f, iy - s * 0.75f)
                            lineTo(cx - s * 0.45f, iy - s * 0.35f)
                            lineTo(cx + s * 0.35f, iy - s * 0.45f)
                            lineTo(cx + s * 0.9f, iy + s * 0.05f)
                            lineTo(cx + s * 0.95f, iy + s * 0.45f)
                            lineTo(cx - s * 0.95f, iy + s * 0.45f)
                            lineTo(cx - s * 0.95f, iy + s * 0.1f)
                            lineTo(cx - s * 0.45f, iy + s * 0.1f)
                        }
                        c.drawPath(path, pIcon)
                    }
                    "KEY" -> {
                        c.drawCircle(cx - s * 0.38f, iy, s * 0.36f, pIcon)
                        c.drawLine(cx - s * 0.02f, iy, cx + s * 0.85f, iy, pIcon)
                        c.drawLine(cx + s * 0.55f, iy, cx + s * 0.55f, iy + s * 0.32f, pIcon)
                        c.drawLine(cx + s * 0.82f, iy, cx + s * 0.82f, iy + s * 0.25f, pIcon)
                    }
                    else -> {
                        c.drawCircle(cx, iy, s * 0.65f, pIcon)
                        c.drawLine(cx, iy - s * 0.9f, cx, iy - s * 0.25f, pIcon)
                    }
                }

                c.drawText(curTitle, cx, cy + r * 0.52f, pText)
            }

            fun updateVisual(newIcon: String, newTitle: String, newRing: String, newFill: String) {
                curIcon = newIcon
                curTitle = newTitle
                curRing = Color.parseColor(newRing)
                curFill = Color.parseColor(newFill)
                invalidate()
            }
        }

        v.tag = v
        v.layoutParams = LinearLayout.LayoutParams(sizePx, sizePx).apply {
            setMargins(0, (4 * density).toInt(), 0, (4 * density).toInt())
        }
        v.setOnClickListener {
            (getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator)?.vibrate(
                VibrationEffect.createOneShot(45, VibrationEffect.DEFAULT_AMPLITUDE)
            )
            it.animate().scaleX(0.91f).scaleY(0.91f).setDuration(85).withEndAction {
                it.animate().scaleX(1f).scaleY(1f).setDuration(110).start()
            }.start()
            onTap(it)
        }
        return v
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val w = resources.displayMetrics.widthPixels
        val bigFob = (w * 0.56f).toInt()
        val subFob = (w * 0.35f).toInt()
        var isLocked = true
        var portOpen = false
        var frunkConfirm = false

        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }

        statusText = TextView(this).apply {
            text = "Model Y Taranıyor..."
            setTextColor(Color.parseColor("#80DEEA"))
            textSize = 11.5f
            gravity = Gravity.CENTER
            setPadding(24, 18, 24, 0)
        }

        val dotList = listOf("●  ○  ○  ○  ○", "○  ●  ○  ○  ○", "○  ○  ●  ○  ○", "○  ○  ○  ●  ○", "○  ○  ○  ○  ●")
        val dots = TextView(this).apply {
            text = dotList[0]
            setTextColor(Color.parseColor("#90A4AE"))
            textSize = 10f
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 14)
        }

        val hsv = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }

        fun pageBox(): LinearLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(w, LinearLayout.LayoutParams.MATCH_PARENT)
            setPadding(20, 36, 20, 28)
        }

        // 1. Sayfa: Dairesel Key Fob Kilit / Kilit Aç
        val p1 = pageBox()
        p1.addView(fobBadge("LOCK", "KİLİTLE", "#FF1744", "#2B090E", bigFob) { view ->
            val update = view.javaClass.getMethod("updateVisual", String::class.java, String::class.java, String::class.java, String::class.java)
            if (isLocked) {
                sendCmd(2)
                isLocked = false
                update.invoke(view, "UNLOCK", "KİLİT AÇ", "#00E676", "#072616")
            } else {
                sendCmd(1)
                isLocked = true
                update.invoke(view, "LOCK", "KİLİTLE", "#FF1744", "#2B090E")
            }
        })

        // 2. Sayfa: Şarj Portu Aç / Kapat
        val p2 = pageBox()
        p2.addView(fobBadge("PORT", "ŞARJ PORTU", "#00E5FF", "#062329", bigFob) { view ->
            val update = view.javaClass.getMethod("updateVisual", String::class.java, String::class.java, String::class.java, String::class.java)
            if (!portOpen) {
                sendClosure(3)
                portOpen = true
                update.invoke(view, "PORT", "PORTU KAPAT", "#1DE9B6", "#072921")
            } else {
                sendClosure(4)
                portOpen = false
                update.invoke(view, "PORT", "ŞARJ PORTU", "#00E5FF", "#062329")
            }
        })

        // 3. Sayfa: Arka Bagaj
        val p3 = pageBox()
        p3.addView(fobBadge("TRUNK", "ARKA BAGAJ", "#B388FF", "#1E1035", bigFob) {
            sendClosure(2)
        })

        // 4. Sayfa: Anahtar Eşleştirme
        val p4 = pageBox()
        p4.addView(fobBadge("KEY", "EŞLEŞTİR", "#FF9100", "#2B1800", subFob) { sendPair() })
        p4.addView(fobBadge("SYNC", "BAĞLAN", "#90A4AE", "#1A2024", subFob) { startScan() })

        // 5. Sayfa: Onaylı Frunk ve Uyandır
        val p5 = pageBox()
        p5.addView(fobBadge("FRUNK", "FRUNK", "#448AFF", "#0B1D3A", subFob) { view ->
            val update = view.javaClass.getMethod("updateVisual", String::class.java, String::class.java, String::class.java, String::class.java)
            if (!frunkConfirm) {
                frunkConfirm = true
                update.invoke(view, "FRUNK", "EMİN MİSİN?", "#FF3D00", "#330D00")
                view.postDelayed({
                    frunkConfirm = false
                    update.invoke(view, "FRUNK", "FRUNK", "#448AFF", "#0B1D3A")
                }, 4000)
            } else {
                frunkConfirm = false
                update.invoke(view, "FRUNK", "AÇILIYOR", "#00E676", "#072616")
                sendClosure(1)
            }
        })
        p5.addView(fobBadge("SYNC", "UYANDIR", "#78909C", "#161C20", subFob) { requestSessionInfo() })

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
    private var isScanning = false
    private val teslaNameRegex = Regex("^S[0-9a-fA-F]{16}C$")

    @SuppressLint("MissingPermission")
    private fun startScan() {
        gatt?.close()
        vehiclePubKey = null
        statusText.text = "Model Y Taranıyor..."
        val scanner = (getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter?.bluetoothLeScanner
        if (scanner == null) {
            statusText.text = "Bluetooth Kapalı!"
            return
        }
        isScanning = true
        val cb = object : ScanCallback() {
            override fun onScanResult(type: Int, res: ScanResult) {
                val devName = res.device?.name ?: res.scanRecord?.deviceName ?: ""
                val hasUuid = res.scanRecord?.serviceUuids?.any { it.uuid == SVC_UUID } == true
                if (!teslaNameRegex.matches(devName) && !hasUuid) return
                if (!isScanning) return
                isScanning = false
                scanner.stopScan(this)
                statusText.text = "Bulundu: $devName"
                res.device.connectGatt(this@MainActivity, false, gattCallback, android.bluetooth.BluetoothDevice.TRANSPORT_LE)
            }
            override fun onScanFailed(errorCode: Int) {
                isScanning = false
                statusText.text = "Tarama Hatası: $errorCode"
            }
        }
        scanner.startScan(null, ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), cb)
        statusText.postDelayed({
            if (isScanning) {
                isScanning = false
                scanner.stopScan(cb)
                statusText.text = "Araç Bulunamadı (4. Sayfa)"
            }
        }, 15000)
    }

