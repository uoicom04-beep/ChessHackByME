package com.chesshack

import android.app.Activity
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.*

class MainActivity : Activity() {
    private val times = longArrayOf(5000, 15000, 30000, 60000)

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val d = resources.displayMetrics.density
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = (20 * d).toInt(); setPadding(p, p, p, p)
        }
        fun btn(t: String, f: () -> Unit) { col.addView(Button(this).apply { text = t; isAllCaps = false; setOnClickListener { f() } }) }
        col.addView(TextView(this).apply {
            textSize = 15f
            text = "Chess Hack\n\nทำตามลำดับ 1 → 2 → 3 แล้วเปิดเกมหมากรุก จะมีปุ่ม ♞ ลอยอยู่ กดเพื่อเปิดแผงควบคุม\n(ครั้งแรกต้องสแกนตอนกระดานอยู่ตำแหน่งเริ่มเกม)"
        })
        btn("1) อนุญาตแสดงทับแอปอื่น") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        btn("2) เปิด Accessibility 'Chess Hack' (สำหรับโหมดเดินให้เอง)") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        col.addView(TextView(this).apply { text = "เวลาคิดต่อตา Stockfish (ยิ่งนานยิ่งเก่ง + คิดล่วงหน้าตอนรอคู่ต่อสู้):" })
        val sp = Spinner(this)
        sp.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, arrayOf("5 วินาที (เร็ว)", "15 วินาที (แนะนำ)", "30 วินาที (โหด)", "60 วินาที (โหดสุด)"))
        sp.setSelection(1)
        col.addView(sp)
        btn("3) เริ่ม (ขอสิทธิ์จับภาพหน้าจอ)") {
            if (!Settings.canDrawOverlays(this)) { Toast.makeText(this, "ทำข้อ 1 ก่อน", Toast.LENGTH_SHORT).show(); return@btn }
            getSharedPreferences("cfg", 0).edit().putLong("think", times[sp.selectedItemPosition]).apply()
            if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 2)
            val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            startActivityForResult(mpm.createScreenCaptureIntent(), 1)
        }
        setContentView(ScrollView(this).apply { addView(col) })
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        if (req == 1 && res == RESULT_OK && data != null) {
            startForegroundService(Intent(this, FloatingService::class.java).putExtra("code", res).putExtra("data", data))
            moveTaskToBack(true)
        }
    }
}
