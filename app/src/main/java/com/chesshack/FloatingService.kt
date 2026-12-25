package com.chesshack

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.*
import android.util.DisplayMetrics
import android.view.*
import android.widget.*
import kotlinx.coroutines.*
import kotlin.math.abs
import kotlin.math.sqrt

class HintView(c: Context) : View(c) {
    var rc: Rect8? = null
    var wb = true
    var board: IntArray? = null
    var mine: IntArray? = null
    var opp: IntArray? = null
    var preds: List<Triple<Int, Int, Int>> = emptyList()
    var trail: List<Int> = emptyList()
    val active get() = trail.isNotEmpty() || board != null || mine != null || opp != null || preds.isNotEmpty()
    private val ln = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val fl = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val tx = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER }
    private val bgp = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    private fun ctr(sq: Int, ox: Int, oy: Int, r: Rect8): PointF {
        val f = sq and 7; val rr = sq shr 3
        val col = if (wb) f else 7 - f
        val row = if (wb) 7 - rr else rr
        return PointF(r.x + (col + 0.5f) * r.cell - ox, r.y + (row + 0.5f) * r.cell - oy)
    }

    private fun arrow(c: Canvas, a: PointF, b: PointF, cell: Float, color: Int, w: Float) {
        val dx = b.x - a.x; val dy = b.y - a.y
        val len = sqrt(dx * dx + dy * dy)
        if (len < 1f) return
        val ux = dx / len; val uy = dy / len
        val hl = cell * 0.36f
        ln.color = color; ln.strokeWidth = w; fl.color = color
        c.drawLine(a.x, a.y, b.x - ux * hl * 0.8f, b.y - uy * hl * 0.8f, ln)
        val p = Path()
        p.moveTo(b.x, b.y)
        p.lineTo(b.x - ux * hl - uy * hl * 0.55f, b.y - uy * hl + ux * hl * 0.55f)
        p.lineTo(b.x - ux * hl + uy * hl * 0.55f, b.y - uy * hl - ux * hl * 0.55f)
        p.close()
        c.drawPath(p, fl)
    }

    private fun label(c: Canvas, x: Float, y: Float, s: String, cell: Float, color: Int) {
        tx.style = Paint.Style.FILL; tx.textSize = cell * 0.26f; tx.color = Color.WHITE
        val w = tx.measureText(s); val fm = tx.fontMetrics
        bgp.color = color
        c.drawRoundRect(RectF(x - w / 2 - 8, y + fm.ascent - 4, x + w / 2 + 8, y + fm.descent + 4), 12f, 12f, bgp)
        c.drawText(s, x, y, tx)
    }

    override fun onDraw(c: Canvas) {
        val r = rc ?: return
        val loc = IntArray(2); getLocationOnScreen(loc)
        val ox = loc[0]; val oy = loc[1]; val cell = r.cell
        board?.let { bd ->
            for (sq in 0..63) {
                val pc = bd[sq]
                if (pc == 0) continue
                val p = ctr(sq, ox, oy, r)
                val ch = "PNBRQK"[abs(pc) - 1].toString()
                tx.textSize = cell * 0.34f
                tx.style = Paint.Style.STROKE; tx.strokeWidth = cell * 0.07f
                tx.color = if (pc > 0) Color.BLACK else Color.WHITE
                c.drawText(ch, p.x - cell * 0.28f, p.y - cell * 0.2f, tx)
                tx.style = Paint.Style.FILL
                tx.color = if (pc > 0) Color.WHITE else Color.BLACK
                c.drawText(ch, p.x - cell * 0.28f, p.y - cell * 0.2f, tx)
            }
        }
        for ((i, m) in trail.withIndex()) {
            val a = ctr(Eng.from(m), ox, oy, r); val b = ctr(Eng.to(m), ox, oy, r)
            arrow(c, a, b, cell, 0xBB0288D1.toInt(), cell * 0.09f)
            label(c, (a.x + b.x) / 2, (a.y + b.y) / 2, "${i + 1}", cell, 0xDD01579B.toInt())
        }
        for ((f, t, pct) in preds) {
            val a = ctr(f, ox, oy, r); val b = ctr(t, ox, oy, r)
            arrow(c, a, b, cell, 0xBB7C4DFF.toInt(), cell * (0.05f + 0.10f * pct / 100f))
            label(c, a.x + (b.x - a.x) * 0.62f, a.y + (b.y - a.y) * 0.62f, "$pct%", cell, 0xDD5E35B1.toInt())
        }
        opp?.let {
            val a = ctr(it[0], ox, oy, r); val b = ctr(it[1], ox, oy, r)
            arrow(c, a, b, cell, 0xCCFF9100.toInt(), cell * 0.13f)
            label(c, a.x + (b.x - a.x) * 0.4f, a.y + (b.y - a.y) * 0.4f, "คู่แข่งเดิน", cell, 0xDDE65100.toInt())
        }
        mine?.let {
            val a = ctr(it[0], ox, oy, r); val b = ctr(it[1], ox, oy, r)
            arrow(c, a, b, cell, 0xCC00C853.toInt(), cell * 0.16f)
            ln.strokeWidth = cell * 0.07f
            ln.color = 0xFF00C853.toInt(); c.drawCircle(a.x, a.y, cell * 0.44f, ln)
            ln.color = 0xFFFF5252.toInt(); c.drawCircle(b.x, b.y, cell * 0.44f, ln)
        }
    }
}

@Suppress("DEPRECATION")
class FloatingService : Service() {
    private val lock = Any()
    private lateinit var wm: WindowManager
    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var mp: MediaProjection? = null
    private var reader: ImageReader? = null
    private var vd: VirtualDisplay? = null
    private var latest: Image? = null
    private lateinit var bubble: TextView
    private lateinit var panel: LinearLayout
    private lateinit var hint: HintView
    private lateinit var tv: TextView
    private lateinit var rowColor: LinearLayout
    private lateinit var rowMode: LinearLayout
    private val hidden = ArrayList<View>()
    @Volatile private var rect: Rect8? = null
    private var px = IntArray(0)
    private var sw = 0
    @Volatile private var whiteBottom = true
    @Volatile private var me = 1
    private var startPos: Pos? = null
    private var scanJob: Job? = null
    private val tmplFile get() = java.io.File(filesDir, "pieces.bin")
    private var job: Job? = null

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        if (mp != null || i == null) return START_NOT_STICKY
        val ch = "cap"
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(ch, "Chess Hack", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, ch).setContentTitle("Chess Hack ทำงานอยู่")
            .setSmallIcon(android.R.drawable.ic_menu_compass).build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        else startForeground(1, n)
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val code = i.getIntExtra("code", 0)
        val data = i.getParcelableExtra<Intent>("data") ?: return START_NOT_STICKY
        val m = (getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager).getMediaProjection(code, data)
        m.registerCallback(object : MediaProjection.Callback() { override fun onStop() { stopSelf() } }, main)
        mp = m
        val dm = DisplayMetrics()
        wm.defaultDisplay.getRealMetrics(dm)
        sw = dm.widthPixels
        val rd = ImageReader.newInstance(dm.widthPixels, dm.heightPixels, PixelFormat.RGBA_8888, 3)
        rd.setOnImageAvailableListener({ r ->
            try {
                val im = r.acquireLatestImage()
                if (im != null) synchronized(lock) { latest?.close(); latest = im }
            } catch (e: Exception) { }
        }, main)
        reader = rd
        vd = m.createVirtualDisplay("chesshack", dm.widthPixels, dm.heightPixels, dm.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, rd.surface, null, null)
        Vision.load(tmplFile)
        buildUi()
        onScan()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        try {
            scope.cancel()
            for (v in listOf<View>(bubble, panel, hint)) try { wm.removeView(v) } catch (e: Exception) { }
            vd?.release(); reader?.close()
            synchronized(lock) { latest?.close(); latest = null }
            sf?.close()
            mp?.stop()
        } catch (e: Throwable) { }
        super.onDestroy()
    }

    // ---------- UI ----------
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private val NF = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
    private fun lp(w: Int, h: Int, flags: Int) =
        WindowManager.LayoutParams(w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, flags, PixelFormat.TRANSLUCENT)

    private fun btn(t: String, f: () -> Unit) = Button(this).apply { text = t; textSize = 13f; isAllCaps = false; setOnClickListener { f() } }
    private fun ui(f: () -> Unit) { main.post(f) }
    private fun status(s: String) { main.post { tv.text = s } }
    private fun bub(s: String) { main.post { bubble.text = s } }

    private fun buildUi() {
        hint = HintView(this)
        wm.addView(hint, lp(-1, -1, NF or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS).apply {
            gravity = Gravity.TOP or Gravity.START
            if (Build.VERSION.SDK_INT >= 28) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        })

        panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = GradientDrawable().apply { setColor(0xEE1E1E1E.toInt()); cornerRadius = dp(16).toFloat() }
        }
        tv = TextView(this).apply { setTextColor(Color.WHITE); textSize = 14f; text = "เปิดเกมให้เห็นกระดาน แล้วกดสแกน" }
        panel.addView(tv)
        panel.addView(btn("🔍 สแกนกระดาน") { onScan() })
        rowColor = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; visibility = View.GONE
            addView(btn("⚪ ล่างเป็นขาว") { onColor(true) }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(btn("⚫ ล่างเป็นดำ") { onColor(false) }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        rowMode = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; visibility = View.GONE
            addView(btn("👉 ชี้ทาง") { startGame(false) }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(btn("🤖 เดินให้เอง") { startGame(true) }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        panel.addView(rowColor); panel.addView(rowMode)
        val row3 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(btn("⏹ หยุด") { stopGame() }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(btn("♻ เรียนรู้ใหม่") { Vision.tmpl.clear(); tmplFile.delete(); status("ล้างแล้ว สแกนใหม่ตอนต้นเกม") }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(btn("✖ ปิด") { stopSelf() }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        panel.addView(row3)
        wm.addView(panel, lp(dp(300), -2, NF).apply { gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL; y = dp(20) })

        bubble = TextView(this).apply {
            text = "♞"; textSize = 24f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xCC3F51B5.toInt()) }
        }
        val bp = lp(dp(52), dp(52), NF).apply { gravity = Gravity.TOP or Gravity.START; x = dp(8); y = dp(200) }
        bubble.setOnTouchListener(object : View.OnTouchListener {
            var sx = 0; var sy = 0; var tx = 0f; var ty = 0f; var moved = false
            override fun onTouch(v: View, e: MotionEvent): Boolean {
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> { sx = bp.x; sy = bp.y; tx = e.rawX; ty = e.rawY; moved = false }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = (e.rawX - tx).toInt(); val dy = (e.rawY - ty).toInt()
                        if (abs(dx) > 10 || abs(dy) > 10) moved = true
                        if (moved) { bp.x = sx + dx; bp.y = sy + dy; wm.updateViewLayout(bubble, bp) }
                    }
                    MotionEvent.ACTION_UP -> if (!moved)
                        panel.visibility = if (panel.visibility == View.VISIBLE) View.GONE else View.VISIBLE
                }
                return true
            }
        })
        wm.addView(bubble, bp)
    }

    private fun hideOverlays() {
        hidden.clear()
        val r = rect?.let { Rect(it.x, it.y, it.x + it.size, it.y + it.size) }
        for (v in listOf<View>(bubble, panel, hint)) {
            if (v.visibility != View.VISIBLE) continue
            val hide = if (v === hint) hint.active else if (r == null) true else {
                val l = IntArray(2); v.getLocationOnScreen(l)
                Rect.intersects(r, Rect(l[0], l[1], l[0] + v.width, l[1] + v.height))
            }
            if (hide) { v.visibility = View.INVISIBLE; hidden.add(v) }
        }
    }

    private fun showOverlays() { for (v in hidden) v.visibility = View.VISIBLE; hidden.clear() }

    // ---------- Capture ----------
    private fun grab(): Bitmap? = synchronized(lock) {
        val img = latest ?: return null
        try {
            val p = img.planes[0]
            val bmp = Bitmap.createBitmap(p.rowStride / p.pixelStride, img.height, Bitmap.Config.ARGB_8888)
            p.buffer.rewind()
            bmp.copyPixelsFromBuffer(p.buffer)
            if (bmp.width != img.width) Bitmap.createBitmap(bmp, 0, 0, img.width, img.height) else bmp
        } catch (e: Exception) { null }
    }

    private suspend fun capture(): Bitmap? {
        withContext(Dispatchers.Main) { hideOverlays() }
        delay(200)
        val b = grab()
        withContext(Dispatchers.Main) { showOverlays() }
        return b
    }

    // ---------- Flow ----------
    private fun onScan() {
        sf?.let { if (it.searching) try { it.send("stop") } catch (t: Throwable) { } }
        job?.cancel(); scanJob?.cancel()
        rect = null; startPos = null
        clearAll()
        ui { panel.visibility = View.VISIBLE; rowColor.visibility = View.GONE; rowMode.visibility = View.GONE }
        scanJob = scope.launch {
            status("กำลังหากระดานอัตโนมัติ... เปิดเกมได้เลย")
            var last: Rect8? = null
            while (isActive) {
                delay(1000)
                val bmp = grab() ?: continue
                val w = bmp.width
                val p = Vision.pixels(bmp); bmp.recycle()
                val r = Vision.findBoard(p, w, p.size / w)
                val l = last
                last = r
                // ต้องเจอตำแหน่งเดิม 2 รอบ กันสแกนตอนหน้าจอกำลังเลื่อน
                if (r == null || l == null || abs(r.x - l.x) > 4 || abs(r.y - l.y) > 4 || abs(r.size - l.size) > 8) continue
                rect = r
                if (setup(null)) break
            }
        }
    }

    private suspend fun setup(forced: Boolean?): Boolean {
        val r = rect ?: return false
        val bmp = capture() ?: return false
        sw = bmp.width
        px = Vision.pixels(bmp); bmp.recycle()
        val white = forced ?: Vision.whiteAtBottom(px, sw, r)
        me = if (white) 1 else -1; whiteBottom = white
        ui { rowColor.visibility = View.VISIBLE; rowMode.visibility = View.GONE }
        val tr = Vision.trace(Vision.occupancy(px, sw, r, white))
        val pos: Pos
        if (tr != null) {
            pos = tr.first
            Vision.learn(px, sw, r, white, pos.b)
            try { Vision.save(tmplFile) } catch (e: Exception) { }
        } else {
            val b = Vision.read(px, sw, r, white)
            if (b == null || b.count { it == 6 } != 1 || b.count { it == -6 } != 1) {
                status("เจอกระดานแล้วแต่ยังอ่านหมากไม่ได้ ครั้งแรกต้องสแกนภายใน 2 ตาแรกของเกม")
                return false
            }
            pos = Pos(b, me, guessCastle(b), -1)
        }
        startPos = pos
        val moves = tr?.second ?: emptyList()
        main.post { hint.rc = r; hint.wb = white; hint.board = pos.b; hint.trail = moves; hint.invalidate() }
        val info = if (moves.isEmpty()) "อ่านกระดานแล้ว" else "เดินไปแล้ว: " + moves.joinToString(", ") { Eng.moveStr(it) }
        status("$info\nคุณอยู่ฝั่ง${if (white) "ขาว" else "ดำ"} (ผิดก็กดเปลี่ยนได้) แล้วเลือกโหมด")
        ui { rowMode.visibility = View.VISIBLE }
        return true
    }

    private fun onColor(white: Boolean) {
        scanJob?.cancel()
        clearAll()
        scanJob = scope.launch { delay(100); setup(white) }
    }

    private fun stopGame() { sf?.let { if (it.searching) try { it.send("stop") } catch (t: Throwable) { } }; job?.cancel(); scanJob?.cancel(); clearAll(); bub("♞"); status("หยุดแล้ว") }

    private fun guessCastle(b: IntArray): Int {
        var c = 0
        if (b[4] == 6 && b[7] == 4) c = c or 1
        if (b[4] == 6 && b[0] == 4) c = c or 2
        if (b[60] == -6 && b[63] == -4) c = c or 4
        if (b[60] == -6 && b[56] == -4) c = c or 8
        return c
    }

    private fun mismatch(a: IntArray, b: IntArray): Int { var n = 0; for (i in 0..63) if (a[i] != b[i]) n++; return n }

    private fun startGame(auto: Boolean) {
        val p0 = startPos ?: return
        job?.cancel(); scanJob?.cancel()
        ui { rowColor.visibility = View.GONE; rowMode.visibility = View.GONE; panel.visibility = View.GONE }
        job = scope.launch { play(p0, auto) }
    }

    private fun center(sq: Int): PointF {
        val rc = rect!!
        val f = sq and 7; val r = sq shr 3
        val c = if (whiteBottom) f else 7 - f
        val row = if (whiteBottom) 7 - r else r
        return PointF(rc.x + (c + 0.5f) * rc.cell, rc.y + (row + 0.5f) * rc.cell)
    }

    private fun showHint(m: Int) {
        val rc = rect!!; val wbb = whiteBottom
        main.post { hint.rc = rc; hint.wb = wbb; hint.mine = intArrayOf(Eng.from(m), Eng.to(m)); hint.invalidate() }
    }

    private fun clearHint() { main.post { hint.mine = null; hint.invalidate() } }
    private fun clearAll() { main.post { hint.board = null; hint.mine = null; hint.opp = null; hint.preds = emptyList(); hint.trail = emptyList(); hint.invalidate() } }

    private suspend fun tapMove(m: Int) {
        val a = center(Eng.from(m)); val b = center(Eng.to(m))
        withContext(Dispatchers.Main) { hideOverlays() }
        delay(150)
        MoveAccessibilityService.tap(a.x, a.y); delay(350)
        MoveAccessibilityService.tap(b.x, b.y)
        if ((m shr 12) != 0) { delay(600); MoveAccessibilityService.tap(b.x, b.y) }
        delay(150)
        withContext(Dispatchers.Main) { showOverlays() }
    }

    @Volatile private var sf: Stockfish? = null

    private suspend fun ensureSf(): Stockfish? {
        sf?.let { return it }
        return withContext(Dispatchers.IO) {
            try {
                val f = java.io.File(applicationInfo.nativeLibraryDir + "/libstockfish.so")
                if (!f.exists()) null else {
                    val th = maxOf(1, minOf(Runtime.getRuntime().availableProcessors() - 1, 6))
                    Stockfish(f.absolutePath, th, 128).also { sf = it }
                }
            } catch (t: Throwable) { null }
        }
    }

    private suspend fun play(start: Pos, autoReq: Boolean) {
        var pos = start
        val hist = HashSet<Long>()
        val think = getSharedPreferences("cfg", 0).getLong("think", 15000)
        var auto = autoReq
        if (auto && MoveAccessibilityService.inst == null) { auto = false; status("ยังไม่ได้เปิด Accessibility → ใช้โหมดชี้ทางแทน") }
        status("กำลังเริ่ม engine...")
        val e = ensureSf()
        if (e == null) status("ไม่พบ Stockfish → ใช้ engine สำรอง (อ่อนกว่ามาก)")
        var base = Eng.fen(start)
        val mv = ArrayList<String>()
        var pLen = -1; var pB = ""; var pR = ""
        var suggested = 0; var lastTap = 0L; var taps = 0
        var pend = 0; var pendN = 0; var bad = 0
        var pendingPreds: List<Triple<Int, Int, Int>> = emptyList()
        var sugU = ""
        val rc = rect ?: return
        val wbNow = whiteBottom
        main.post { hint.rc = rc; hint.wb = wbNow; hint.invalidate() }
        try {
            if (e != null) withContext(Dispatchers.IO) { e.send("ucinewgame"); e.send("isready"); e.waitFor("readyok") }
            if (pos.side != me) { bub("⏳"); status("รอคู่ต่อสู้...") }
            while (currentCoroutineContext().isActive) {
                if (pos.side == me && suggested == 0) {
                    bub("🤔"); status("กำลังคิดลึก... (${think / 1000} วิ)")
                    var m = 0
                    pendingPreds = emptyList()
                    if (e != null) {
                        m = withContext(Dispatchers.IO) {
                            try {
                                val res = if (e.pondering) e.ponderHit() else e.search(base, mv, think)
                                val mm = Eng.fromUci(pos, res.first)
                                if (mm != 0) {
                                    val after = Eng.make(pos, mm)
                                    pendingPreds = try {
                                        e.predict(base, mv, res.first, 1500).mapNotNull { (u, pc) ->
                                            val om = Eng.fromUci(after, u)
                                            if (om == 0) null else Triple(Eng.from(om), Eng.to(om), pc)
                                        }
                                    } catch (t: Throwable) { emptyList() }
                                }
                                val rp = res.second
                                if (mm != 0 && rp != null) {
                                    e.startPonder(base, mv, res.first, rp, think)
                                    pLen = mv.size; pB = res.first; pR = rp
                                }
                                mm
                            } catch (t: Throwable) { 0 }
                        }
                    }
                    if (m == 0) m = Eng.think(pos, minOf(think, 8000L), hist)
                    if (m == 0) { status("เกมจบแล้ว"); bub("♞"); return }
                    suggested = m; taps = 0; sugU = Eng.uci(m)
                    status("ตาคุณ: ${Eng.moveStr(m)}"); bub("👉")
                    if (auto) { tapMove(m); lastTap = System.currentTimeMillis(); taps = 1 } else showHint(m)
                }
                delay(500)
                if (auto && suggested != 0 && taps < 3 && System.currentTimeMillis() - lastTap > 5000) {
                    tapMove(suggested); lastTap = System.currentTimeMillis(); taps++
                }
                val bmp = capture() ?: continue
                val pxs = Vision.pixels(bmp); bmp.recycle()
                val rd = Vision.read(pxs, sw, rc, whiteBottom) ?: continue
                val rdb = rd
                main.post { hint.board = rdb; hint.invalidate() }
                val cur = mismatch(pos.b, rd)
                var best = 0; var bm = 99
                for (m in Eng.legal(pos)) { val mm = mismatch(Eng.make(pos, m).b, rd); if (mm < bm) { bm = mm; best = m } }
                if (best != 0 && bm <= 1 && bm < cur) {
                    bad = 0
                    if (best == pend) pendN++ else { pend = best; pendN = 1 }
                    if (pendN >= 2) {
                        hist.add(Eng.hash(pos))
                        mv.add(Eng.uci(best))
                        val mover = pos.side
                        pos = Eng.make(pos, best)
                        main.post { hint.trail = emptyList() }
                        if (mover == me) {
                            val pp = if (Eng.uci(best) == sugU) pendingPreds else emptyList()
                            main.post { hint.opp = null; hint.preds = pp; hint.invalidate() }
                        } else {
                            val f1 = Eng.from(best); val t1 = Eng.to(best)
                            main.post { hint.opp = intArrayOf(f1, t1); hint.preds = emptyList(); hint.invalidate() }
                        }
                        pend = 0; pendN = 0; suggested = 0
                        clearHint()
                        if (e != null && e.pondering) {
                            val l = mv.size - pLen
                            val ok = if (l == 1) mv[pLen] == pB else if (l >= 2) (mv[pLen] == pB && mv[pLen + 1] == pR) else true
                            if (!ok) withContext(Dispatchers.IO) { try { e.stopPonder() } catch (t: Throwable) { } }
                        }
                        if (Eng.legal(pos).isEmpty()) { status("เกมจบแล้ว"); bub("♞"); return }
                        if (pos.side != me) { bub("⏳"); status("รอคู่ต่อสู้... (คิดล่วงหน้าอยู่)") }
                    }
                } else {
                    pend = 0; pendN = 0
                    // เข้ากลางเกมอาจเดาตาเดินผิดฝั่ง: ถ้าอีกฝั่งเป็นคนเดิน ให้สลับ
                    if (mv.isEmpty() && cur > 0) {
                        val alt = Pos(pos.b.copyOf(), -pos.side, pos.castle, -1)
                        if (Eng.legal(alt).any { mismatch(Eng.make(alt, it).b, rd) == 0 }) {
                            if (e != null) withContext(Dispatchers.IO) { try { e.stopPonder() } catch (t: Throwable) { } }
                            pos = alt; base = Eng.fen(alt); suggested = 0; clearHint()
                            continue
                        }
                    }
                    if (cur >= 3) bad++ else bad = 0
                    if (bad >= 14) { bub("♞"); main.post { onScan() }; return }
                }
            }
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { try { e?.stopPonder() } catch (t: Throwable) { } }
        }
    }
}
