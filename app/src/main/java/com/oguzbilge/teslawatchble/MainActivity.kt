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

