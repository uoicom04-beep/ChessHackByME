package com.chesshack

import android.graphics.Bitmap
import kotlin.math.abs

class Rect8(val x: Int, val y: Int, val size: Int) { val cell: Float get() = size / 8f }

object Vision {
    private const val G = 10
    private const val EMPTY = 0.10f
    val tmpl = ArrayList<Pair<Int, FloatArray>>()

    fun pixels(b: Bitmap): IntArray { val a = IntArray(b.width * b.height); b.getPixels(a, 0, b.width, 0, 0, b.width, b.height); return a }
    fun sqOf(r: Int, c: Int, wb: Boolean) = if (wb) (7 - r) * 8 + c else r * 8 + (7 - c)

    private fun near(p: Int, c: Int, tol: Int) =
        abs(((p shr 16) and 255) - ((c shr 16) and 255)) <= tol &&
        abs(((p shr 8) and 255) - ((c shr 8) and 255)) <= tol &&
        abs((p and 255) - (c and 255)) <= tol

    private fun longestRun(a: IntArray, frac: Float): IntArray? {
        val mx = a.max()
        if (mx < 20) return null
        val thr = mx * frac
        var bs = -1; var be = -1; var s = -1; var last = -1
        for (i in a.indices) {
            if (a[i] >= thr) { if (s < 0) s = i; last = i }
            else if (s >= 0 && i - last > 3) { if (last - s > be - bs) { bs = s; be = last }; s = -1 }
        }
        if (s >= 0 && last - s > be - bs) { bs = s; be = last }
        return if (bs < 0) null else intArrayOf(bs, be)
    }

    private fun verify(px: IntArray, W: Int, H: Int, x0: Int, y0: Int, size: Int, a: Int, b: Int): Int {
        if (x0 < 0 || y0 < 0 || x0 + size > W || y0 + size > H || size < 64) return -1
        val cell = size / 8f
        var s1 = 0; var s2 = 0
        for (r in 0..7) for (c in 0..7) {
            var m1 = 0; var m2 = 0
            val even = ((r + c) and 1) == 0
            for (k in 0..3) {
                val fx = if ((k and 1) == 0) 0.07f else 0.93f
                val fy = if ((k and 2) == 0) 0.07f else 0.93f
                val p = px[(y0 + (r + fy) * cell).toInt() * W + (x0 + (c + fx) * cell).toInt()]
                if (near(p, if (even) a else b, 24)) m1++
                if (near(p, if (even) b else a, 24)) m2++
            }
            if (m1 >= 3) s1++
            if (m2 >= 3) s2++
        }
        return maxOf(s1, s2)
    }

    fun findBoard(px: IntArray, W: Int, H: Int): Rect8? {
        val cnt = IntArray(32768); val sr = LongArray(32768); val sg = LongArray(32768); val sb = LongArray(32768)
        var y = 0
        while (y < H) {
            var x = 0
            while (x < W) {
                val p = px[y * W + x]
                val r = (p shr 16) and 255; val g = (p shr 8) and 255; val b = p and 255
                val k = ((r shr 3) shl 10) or ((g shr 3) shl 5) or (b shr 3)
                cnt[k]++; sr[k] += r.toLong(); sg[k] += g.toLong(); sb[k] += b.toLong()
                x += 3
            }
            y += 3
        }
        val top = (0 until 32768).filter { cnt[it] > 0 }.sortedByDescending { cnt[it] }.take(12)
        val cols = top.map { k -> ((sr[k] / cnt[k]).toInt() shl 16) or ((sg[k] / cnt[k]).toInt() shl 8) or (sb[k] / cnt[k]).toInt() }
        var best: Rect8? = null
        var bestScore = 0
        for (i in cols.indices) for (j in i + 1 until cols.size) {
            val a = cols[i]; val b = cols[j]
            if (abs(((a shr 16) and 255) - ((b shr 16) and 255)) + abs(((a shr 8) and 255) - ((b shr 8) and 255)) + abs((a and 255) - (b and 255)) < 30) continue
            val rows = IntArray(H / 2 + 1); val cs = IntArray(W / 2 + 1)
            var yy = 0
            while (yy < H) {
                var xx = 0
                while (xx < W) {
                    val p = px[yy * W + xx]
                    if (near(p, a, 14) || near(p, b, 14)) { rows[yy / 2]++; cs[xx / 2]++ }
                    xx += 2
                }
                yy += 2
            }
            val ry = longestRun(rows, 0.3f) ?: continue
            val rx = longestRun(cs, 0.3f) ?: continue
            val y0 = ry[0] * 2; val h = (ry[1] - ry[0]) * 2 + 2
            val x0 = rx[0] * 2; val w = (rx[1] - rx[0]) * 2 + 2
            if (w < W * 0.3 || h < W * 0.3 || w.toFloat() / h !in 0.85f..1.18f) continue
            val size = (w + h) / 2
            var bs = -1; var bx = x0; var by = y0; var bsz = size
            for (ds in -8..8 step 2) for (dx in -4..4 step 2) for (dy in -4..4 step 2) {
                val s = verify(px, W, H, x0 + dx, y0 + dy, size + ds, a, b)
                if (s > bs) { bs = s; bx = x0 + dx; by = y0 + dy; bsz = size + ds }
            }
            if (bs > bestScore) { bestScore = bs; best = Rect8(bx, by, bsz) }
        }
        return if (bestScore >= 44) best else null
    }

    private fun feat(px: IntArray, W: Int, rc: Rect8, r: Int, c: Int): Pair<FloatArray, Float> {
        val cell = rc.cell
        val cx = rc.x + c * cell; val cy = rc.y + r * cell
        val br = IntArray(36); val bg = IntArray(36); val bl = IntArray(36)
        var n = 0
        for (sx in 0..1) for (sy in 0..1) {
            val bx = (cx + (if (sx == 0) 0.07f else 0.93f) * cell).toInt()
            val by = (cy + (if (sy == 0) 0.07f else 0.93f) * cell).toInt()
            for (dx in -1..1) for (dy in -1..1) {
                val p = px[(by + dy * 2) * W + bx + dx * 2]
                br[n] = (p shr 16) and 255; bg[n] = (p shr 8) and 255; bl[n] = p and 255; n++
            }
        }
        br.sort(); bg.sort(); bl.sort()
        val r0 = br[18]; val g0 = bg[18]; val b0 = bl[18]
        val x0 = (cx + 0.1f * cell).toInt(); val x1 = (cx + 0.9f * cell).toInt()
        val y0 = (cy + 0.1f * cell).toInt(); val y1 = (cy + 0.9f * cell).toInt()
        val g2 = G * G
        val fg = FloatArray(g2); val lm = FloatArray(g2); val ct = FloatArray(g2)
        var tot = 0f; var fgt = 0f
        var y = y0
        while (y < y1) {
            val gy = minOf((y - y0) * G / (y1 - y0), G - 1)
            var x = x0
            while (x < x1) {
                val gx = minOf((x - x0) * G / (x1 - x0), G - 1)
                val p = px[y * W + x]
                val pr = (p shr 16) and 255; val pg = (p shr 8) and 255; val pb = p and 255
                val k = gy * G + gx
                ct[k]++; tot++
                if (abs(pr - r0) + abs(pg - g0) + abs(pb - b0) > 60) {
                    fg[k]++; fgt++
                    lm[k] += (pr * 3 + pg * 6 + pb) / 10f / 255f
                }
                x += 2
            }
            y += 2
        }
        val v = FloatArray(2 * g2)
        for (k in 0 until g2) if (ct[k] > 0) { v[k] = fg[k] / ct[k]; v[g2 + k] = lm[k] / ct[k] }
        return Pair(v, fgt / tot)
    }

    private fun lum(v: FloatArray): Float {
        var f = 0f; var l = 0f
        for (k in 0 until G * G) { f += v[k]; l += v[G * G + k] }
        return if (f > 0f) l / f else 0f
    }

    /** เดาว่าด้านล่างจอเป็นหมากขาวไหม จากความสว่างของหมาก */
    fun whiteAtBottom(px: IntArray, W: Int, rc: Rect8): Boolean {
        var top = 0f; var bot = 0f; var nt = 0; var nb = 0
        for (r in 0..7) for (c in 0..7) {
            val (v, f) = feat(px, W, rc, r, c)
            if (f < EMPTY) continue
            if (r < 4) { top += lum(v); nt++ } else { bot += lum(v); nb++ }
        }
        return nt == 0 || nb == 0 || bot / nb >= top / nt
    }

    /** แต่ละช่อง: 1 = หมากขาว, -1 = หมากดำ, 0 = ว่าง (ไม่ต้องใช้ template) */
    fun occupancy(px: IntArray, W: Int, rc: Rect8, wb: Boolean): IntArray {
        val l = FloatArray(64) { -1f }
        for (r in 0..7) for (c in 0..7) {
            val (v, f) = feat(px, W, rc, r, c)
            if (f >= EMPTY) l[sqOf(r, c, wb)] = lum(v)
        }
        val used = l.filter { it >= 0f }
        if (used.isEmpty()) return IntArray(64)
        val mid = (used.minOf { it } + used.maxOf { it }) / 2
        return IntArray(64) { if (l[it] < 0f) 0 else if (l[it] > mid) 1 else -1 }
    }

    /** ไล่ตาเดินจากตำแหน่งเริ่มเกม (ไม่เกิน 4 ครึ่งตา) หาว่าตัวไหนเดินไปไหน */
    fun trace(occ: IntArray): Pair<Pos, List<Int>>? {
        for (depth in 0..4) {
            val found = HashMap<Int, Pair<Pos, List<Int>>>()
            val path = ArrayList<Int>()
            fun dfs(p: Pos, rem: Int) {
                var diff = 0
                for (i in 0..63) if (Integer.signum(p.b[i]) != occ[i]) diff++
                if (rem == 0) { if (diff == 0) found[p.b.contentHashCode()] = Pair(p, path.toList()); return }
                if (diff > 2 * rem + 2) return
                for (m in Eng.legal(p)) { path.add(m); dfs(Eng.make(p, m), rem - 1); path.removeAt(path.size - 1) }
            }
            dfs(Pos.start(), depth)
            if (found.size == 1) return found.values.first()
            if (found.size > 1) return null
        }
        return null
    }

    fun learn(px: IntArray, W: Int, rc: Rect8, wb: Boolean, board: IntArray) {
        tmpl.clear()
        for (r in 0..7) for (c in 0..7) {
            val pc = board[sqOf(r, c, wb)]
            if (pc != 0) tmpl.add(Pair(pc, feat(px, W, rc, r, c).first))
        }
    }

    fun save(f: java.io.File) {
        java.io.DataOutputStream(f.outputStream().buffered()).use { o ->
            o.writeInt(tmpl.size)
            for ((lab, v) in tmpl) { o.writeInt(lab); for (x in v) o.writeFloat(x) }
        }
    }

    fun load(f: java.io.File) {
        if (!f.exists()) return
        try {
            java.io.DataInputStream(f.inputStream().buffered()).use { i ->
                val list = List(i.readInt()) { Pair(i.readInt(), FloatArray(2 * G * G) { i.readFloat() }) }
                tmpl.clear(); tmpl.addAll(list)
            }
        } catch (e: Exception) { f.delete() }
    }

    fun read(px: IntArray, W: Int, rc: Rect8, wb: Boolean): IntArray? {
        if (tmpl.isEmpty()) return null
        val out = IntArray(64)
        for (r in 0..7) for (c in 0..7) {
            val (v, f) = feat(px, W, rc, r, c)
            if (f < EMPTY) continue
            var best = 0; var bd = Float.MAX_VALUE
            for ((lab, t) in tmpl) {
                var d = 0f
                for (i in v.indices) { val x = v[i] - t[i]; d += x * x }
                if (d < bd) { bd = d; best = lab }
            }
            out[sqOf(r, c, wb)] = best
        }
        return out
    }
}
