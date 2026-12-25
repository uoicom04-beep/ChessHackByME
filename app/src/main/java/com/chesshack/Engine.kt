package com.chesshack

import kotlin.math.abs

// ช่อง = rank*8+file (a1=0). หมาก: 1 P,2 N,3 B,4 R,5 Q,6 K  ขาว +  ดำ -
class Pos(val b: IntArray, var side: Int, var castle: Int, var ep: Int) {
    fun copy() = Pos(b.copyOf(), side, castle, ep)
    companion object {
        fun start(): Pos {
            val b = IntArray(64)
            val back = intArrayOf(4, 2, 3, 5, 6, 3, 2, 4)
            for (f in 0..7) { b[f] = back[f]; b[8 + f] = 1; b[48 + f] = -1; b[56 + f] = -back[f] }
            return Pos(b, 1, 15, -1)
        }
    }
}

object Eng {
    private val DR = intArrayOf(1, 1, -1, -1, 1, -1, 0, 0)
    private val DF = intArrayOf(1, -1, 1, -1, 0, 0, 1, -1)
    private val KR = intArrayOf(1, 2, 2, 1, -1, -2, -2, -1)
    private val KF = intArrayOf(2, 1, -1, -2, -2, -1, 1, 2)
    private val VAL = intArrayOf(0, 100, 320, 330, 500, 900, 0)
    private val PH = intArrayOf(0, 0, 1, 1, 2, 4, 0)
    const val MATE = 30000
    const val INF = 32000

    private val Z = Array(13) { LongArray(64) }
    private val ZS: Long
    private val ZC = LongArray(16)
    private val ZE = LongArray(64)
    private val mg = Array(7) { IntArray(64) }
    private val eg = Array(7) { IntArray(64) }
    private const val TTN = 1 shl 19
    private val tk = LongArray(TTN)
    private val ts = IntArray(TTN)
    private val td = IntArray(TTN)
    private val tf = IntArray(TTN)
    private val tm = IntArray(TTN)

    init {
        val rnd = java.util.Random(20240607L)
        for (i in 0..12) for (j in 0..63) Z[i][j] = rnd.nextLong()
        ZS = rnd.nextLong()
        for (i in 0..15) ZC[i] = rnd.nextLong()
        for (i in 0..63) ZE[i] = rnd.nextLong()
        val pawnR = intArrayOf(0, 0, 5, 10, 20, 35, 60, 0)
        for (sq in 0..63) {
            val r = sq shr 3; val f = sq and 7
            val cd = minOf(f, 7 - f) + minOf(r, 7 - r)
            mg[1][sq] = pawnR[r] + (if ((f == 3 || f == 4) && r in 2..4) 10 else 0)
            eg[1][sq] = pawnR[r] * 2
            mg[2][sq] = 8 * cd - 30; eg[2][sq] = mg[2][sq]
            mg[3][sq] = 4 * cd - 10; eg[3][sq] = mg[3][sq]
            mg[4][sq] = (if (r == 6) 15 else 0) + (if (f == 3 || f == 4) 5 else 0); eg[4][sq] = mg[4][sq]
            mg[5][sq] = 2 * cd - 5; eg[5][sq] = mg[5][sq]
            mg[6][sq] = if (r == 0) (if (f == 1 || f == 2 || f == 6) 25 else if (f == 3 || f == 4) -10 else 5) else -25 * r
            eg[6][sq] = 10 * cd - 20
        }
    }

    fun from(m: Int) = m and 63
    fun to(m: Int) = (m shr 6) and 63
    fun sqName(sq: Int) = "${'a' + (sq and 7)}${(sq shr 3) + 1}"
    fun moveStr(m: Int) = sqName(from(m)) + "→" + sqName(to(m))

    fun hash(p: Pos): Long {
        var h = 0L
        for (sq in 0..63) { val pc = p.b[sq]; if (pc != 0) h = h xor Z[pc + 6][sq] }
        if (p.side == -1) h = h xor ZS
        h = h xor ZC[p.castle]
        if (p.ep >= 0) h = h xor ZE[p.ep]
        return h
    }

    fun attacked(b: IntArray, sq: Int, by: Int): Boolean {
        val r = sq shr 3; val f = sq and 7
        val pr = r - by
        if (pr in 0..7) {
            if (f > 0 && b[pr * 8 + f - 1] == by) return true
            if (f < 7 && b[pr * 8 + f + 1] == by) return true
        }
        for (i in 0..7) {
            val rr = r + KR[i]; val ff = f + KF[i]
            if (rr in 0..7 && ff in 0..7 && b[rr * 8 + ff] == 2 * by) return true
        }
        for (dr in -1..1) for (df in -1..1) {
            if (dr == 0 && df == 0) continue
            val rr = r + dr; val ff = f + df
            if (rr in 0..7 && ff in 0..7 && b[rr * 8 + ff] == 6 * by) return true
        }
        for (d in 0..7) {
            var rr = r + DR[d]; var ff = f + DF[d]
            while (rr in 0..7 && ff in 0..7) {
                val p = b[rr * 8 + ff]
                if (p != 0) {
                    if (p * by > 0) {
                        val a = abs(p)
                        if (a == 5 || (d < 4 && a == 3) || (d >= 4 && a == 4)) return true
                    }
                    break
                }
                rr += DR[d]; ff += DF[d]
            }
        }
        return false
    }

    fun gen(p: Pos, out: IntArray, caps: Boolean): Int {
        var n = 0
        val s = p.side; val b = p.b
        for (sq in 0..63) {
            val pc = b[sq] * s
            if (pc <= 0) continue
            val r = sq shr 3; val f = sq and 7
            if (pc == 1) {
                val nr = r + s
                if (nr < 0 || nr > 7) continue
                val last = nr == (if (s == 1) 7 else 0)
                val t = nr * 8 + f
                if (b[t] == 0) {
                    if (last) out[n++] = sq or (t shl 6) or (5 shl 12)
                    else if (!caps) {
                        out[n++] = sq or (t shl 6)
                        if (r == (if (s == 1) 1 else 6) && b[t + 8 * s] == 0) out[n++] = sq or ((t + 8 * s) shl 6)
                    }
                }
                for (df in intArrayOf(-1, 1)) {
                    val ff = f + df
                    if (ff < 0 || ff > 7) continue
                    val t2 = nr * 8 + ff
                    if (b[t2] * s < 0 || t2 == p.ep) out[n++] = sq or (t2 shl 6) or (if (last) (5 shl 12) else 0)
                }
            } else if (pc == 2 || pc == 6) {
                val kn = pc == 2
                for (i in 0..7) {
                    val rr = r + (if (kn) KR[i] else DR[i]); val ff = f + (if (kn) KF[i] else DF[i])
                    if (rr < 0 || rr > 7 || ff < 0 || ff > 7) continue
                    val t = rr * 8 + ff
                    val v = b[t] * s
                    if (v > 0) continue
                    if (v < 0 || !caps) out[n++] = sq or (t shl 6)
                }
                if (!kn && !caps) {
                    val base = if (s == 1) 0 else 56
                    val sh = if (s == 1) 1 else 4
                    if (sq == base + 4 && !attacked(b, sq, -s)) {
                        if ((p.castle and sh) != 0 && b[base + 5] == 0 && b[base + 6] == 0 && b[base + 7] == 4 * s &&
                            !attacked(b, base + 5, -s) && !attacked(b, base + 6, -s)) out[n++] = sq or ((base + 6) shl 6)
                        if ((p.castle and (sh shl 1)) != 0 && b[base + 1] == 0 && b[base + 2] == 0 && b[base + 3] == 0 &&
                            b[base] == 4 * s && !attacked(b, base + 3, -s) && !attacked(b, base + 2, -s)) out[n++] = sq or ((base + 2) shl 6)
                    }
                }
            } else {
                val d0 = if (pc == 4) 4 else 0
                val d1 = if (pc == 3) 3 else 7
                for (d in d0..d1) {
                    var rr = r + DR[d]; var ff = f + DF[d]
                    while (rr in 0..7 && ff in 0..7) {
                        val t = rr * 8 + ff
                        val v = b[t] * s
                        if (v > 0) break
                        if (v == 0) { if (!caps) out[n++] = sq or (t shl 6) } else { out[n++] = sq or (t shl 6); break }
                        rr += DR[d]; ff += DF[d]
                    }
                }
            }
        }
        return n
    }

    private fun cr(sq: Int) = when (sq) { 0 -> 2; 7 -> 1; 4 -> 3; 56 -> 8; 63 -> 4; 60 -> 12; else -> 0 }

    fun make(p: Pos, m: Int): Pos {
        val n = p.copy()
        val f = m and 63; val t = (m shr 6) and 63; val pr = (m shr 12) and 7
        val pc = n.b[f]; val s = p.side
        val a = abs(pc)
        if (a == 1 && t == p.ep && (f and 7) != (t and 7) && n.b[t] == 0) n.b[t - 8 * s] = 0
        if (a == 6 && abs((t and 7) - (f and 7)) == 2) {
            if (t > f) { n.b[t - 1] = n.b[t + 1]; n.b[t + 1] = 0 } else { n.b[t + 1] = n.b[t - 2]; n.b[t - 2] = 0 }
        }
        n.b[t] = if (pr != 0) pr * s else pc
        n.b[f] = 0
        n.ep = if (a == 1 && abs(t - f) == 16) (f + t) / 2 else -1
        n.castle = p.castle and (cr(f) or cr(t)).inv()
        n.side = -s
        return n
    }

    fun kingSq(b: IntArray, side: Int): Int { val k = 6 * side; for (i in 0..63) if (b[i] == k) return i; return -1 }
    fun inCheck(b: IntArray, side: Int): Boolean { val k = kingSq(b, side); return k >= 0 && attacked(b, k, -side) }

    fun legal(p: Pos): IntArray {
        val t = IntArray(256)
        val n = gen(p, t, false)
        val res = ArrayList<Int>()
        for (i in 0 until n) { val q = make(p, t[i]); if (!inCheck(q.b, p.side)) res.add(t[i]) }
        return res.toIntArray()
    }

    fun eval(p: Pos): Int {
        val b = p.b
        var m = 0; var e = 0; var ph = 0; var bw = 0; var bb = 0
        for (sq in 0..63) {
            val pc = b[sq]
            if (pc == 0) continue
            val t = abs(pc); val col = if (pc > 0) 1 else -1
            val idx = if (col == 1) sq else sq xor 56
            m += col * (VAL[t] + mg[t][idx]); e += col * (VAL[t] + eg[t][idx]); ph += PH[t]
            if (t == 3) { if (col == 1) bw++ else bb++ }
            if (t == 1) {
                val r = sq shr 3; val f = sq and 7
                var passed = true
                var rr = r + col
                while (rr in 0..7 && passed) {
                    for (ff in maxOf(0, f - 1)..minOf(7, f + 1)) if (b[rr * 8 + ff] == -col) passed = false
                    rr += col
                }
                if (passed) { val adv = if (col == 1) r else 7 - r; val bon = adv * adv * 2; m += col * bon; e += col * bon * 2 }
            }
        }
        if (bw >= 2) { m += 30; e += 40 }
        if (bb >= 2) { m -= 30; e -= 40 }
        val phase = minOf(ph, 24)
        val sc = (m * phase + e * (24 - phase)) / 24
        return if (p.side == 1) sc else -sc
    }

    fun uci(m: Int) = sqName(from(m)) + sqName(to(m)) + (if ((m shr 12) != 0) "q" else "")
    fun fromUci(p: Pos, s: String): Int {
        if (s.length < 4) return 0
        val a = s.substring(0, 2); val b = s.substring(2, 4)
        return legal(p).firstOrNull { sqName(from(it)) == a && sqName(to(it)) == b } ?: 0
    }
    fun fen(p: Pos): String {
        val sb = StringBuilder()
        for (r in 7 downTo 0) {
            var e = 0
            for (f in 0..7) {
                val pc = p.b[r * 8 + f]
                if (pc == 0) e++ else {
                    if (e > 0) { sb.append(e); e = 0 }
                    val ch = "pnbrqk"[abs(pc) - 1]
                    sb.append(if (pc > 0) ch.uppercaseChar() else ch)
                }
            }
            if (e > 0) sb.append(e)
            if (r > 0) sb.append('/')
        }
        sb.append(if (p.side == 1) " w " else " b ")
        var c = ""
        if ((p.castle and 1) != 0) c += "K"
        if ((p.castle and 2) != 0) c += "Q"
        if ((p.castle and 4) != 0) c += "k"
        if ((p.castle and 8) != 0) c += "q"
        if (c.isEmpty()) c = "-"
        sb.append(c).append(' ').append(if (p.ep >= 0) sqName(p.ep) else "-").append(" 0 1")
        return sb.toString()
    }

    fun think(p: Pos, ms: Long, hist: Set<Long>): Int = Search(p, ms, hist).best()

    class Search(private val p0: Pos, private val limitMs: Long, private val hist: Set<Long>) {
        private val start = System.currentTimeMillis()
        private val deadline = start + limitMs
        private var nodes = 0L
        private var stop = false
        private var curDepth = 0
        private var rootBest = 0
        private val mv = Array(128) { IntArray(256) }
        private val sc = Array(128) { IntArray(256) }
        private val killers = Array(128) { IntArray(2) }
        private val hh = IntArray(2 * 64 * 64)
        private val path = LongArray(130)

        fun best(): Int {
            val lm = legal(p0)
            if (lm.isEmpty()) return 0
            if (lm.size == 1) return lm[0]
            var bm = lm[0]
            for (d in 1..40) {
                curDepth = d; rootBest = 0
                val s = nega(p0, d, -INF, INF, 0, false)
                if (stop) break
                if (rootBest != 0) bm = rootBest
                if (abs(s) > MATE - 100) break
                if (System.currentTimeMillis() - start > limitMs * 0.5) break
            }
            return bm
        }

        private fun timeCheck() {
            if ((++nodes and 1023L) == 0L && curDepth > 1 && System.currentTimeMillis() > deadline) stop = true
        }

        private fun score(p: Pos, n: Int, ply: Int, ttm: Int) {
            val b = p.b; val arr = mv[ply]; val s = sc[ply]
            for (i in 0 until n) {
                val m = arr[i]; val f = m and 63; val t = (m shr 6) and 63
                val cap = b[t]; val pt = abs(b[f])
                s[i] = when {
                    m == ttm -> 1_000_000
                    cap != 0 -> 100_000 + 10 * VAL[abs(cap)] - pt
                    pt == 1 && (f and 7) != (t and 7) -> 100_900
                    (m shr 12) != 0 -> 95_000
                    m == killers[ply][0] -> 90_000
                    m == killers[ply][1] -> 80_000
                    else -> hh[(if (p.side == 1) 0 else 4096) + f * 64 + t]
                }
            }
        }

        private fun pick(ply: Int, i: Int, n: Int) {
            val s = sc[ply]; val a = mv[ply]
            var bi = i
            for (j in i + 1 until n) if (s[j] > s[bi]) bi = j
            if (bi != i) { val t = s[i]; s[i] = s[bi]; s[bi] = t; val u = a[i]; a[i] = a[bi]; a[bi] = u }
        }

        private fun hasPieces(p: Pos): Boolean {
            for (i in 0..63) { val v = p.b[i] * p.side; if (v in 2..5) return true }
            return false
        }

        private fun nega(p: Pos, depthIn: Int, alphaIn: Int, beta: Int, ply: Int, nullOk: Boolean): Int {
            var alpha = alphaIn
            var depth = depthIn
            timeCheck()
            if (stop) return 0
            val h = hash(p)
            path[ply] = h
            if (ply > 0) {
                if (hist.contains(h)) return 0
                var i = ply - 2
                while (i >= 0) { if (path[i] == h) return 0; i -= 2 }
            }
            val chk = inCheck(p.b, p.side)
            if (chk) depth++
            if (ply >= 120) return eval(p)
            if (depth <= 0) return qs(p, alpha, beta, ply)
            val idx = (h and (TTN - 1).toLong()).toInt()
            var ttMove = 0
            if (tk[idx] == h) {
                ttMove = tm[idx]
                if (td[idx] >= depth && ply > 0) {
                    var s = ts[idx]
                    if (s > MATE - 200) s -= ply else if (s < -MATE + 200) s += ply
                    when (tf[idx]) {
                        0 -> return s
                        1 -> if (s >= beta) return s
                        2 -> if (s <= alpha) return s
                    }
                }
            }
            if (nullOk && !chk && depth >= 3 && ply > 0 && hasPieces(p)) {
                val q = Pos(p.b, -p.side, p.castle, -1)
                val s = -nega(q, depth - 3, -beta, -beta + 1, ply + 1, false)
                if (stop) return 0
                if (s >= beta) return beta
            }
            val n = gen(p, mv[ply], false)
            score(p, n, ply, ttMove)
            var legalN = 0
            var bestS = -INF
            var bestM = 0
            val orig = alpha
            for (i in 0 until n) {
                pick(ply, i, n)
                val m = mv[ply][i]
                val q = make(p, m)
                if (inCheck(q.b, p.side)) continue
                legalN++
                val t = (m shr 6) and 63
                val quiet = p.b[t] == 0 && (m shr 12) == 0 && !(abs(p.b[m and 63]) == 1 && t == p.ep)
                var s: Int
                if (legalN == 1) s = -nega(q, depth - 1, -beta, -alpha, ply + 1, true)
                else {
                    var red = 0
                    if (depth >= 3 && legalN > 4 && quiet && !chk) red = if (legalN > 10) 2 else 1
                    s = -nega(q, depth - 1 - red, -alpha - 1, -alpha, ply + 1, true)
                    if (s > alpha && !stop) s = -nega(q, depth - 1, -beta, -alpha, ply + 1, true)
                }
                if (stop) return 0
                if (s > bestS) { bestS = s; bestM = m; if (ply == 0) rootBest = m }
                if (s > alpha) {
                    alpha = s
                    if (alpha >= beta) {
                        if (quiet) {
                            if (killers[ply][0] != m) { killers[ply][1] = killers[ply][0]; killers[ply][0] = m }
                            val hi = (if (p.side == 1) 0 else 4096) + (m and 63) * 64 + t
                            hh[hi] = minOf(hh[hi] + depth * depth, 70000)
                        }
                        break
                    }
                }
            }
            if (legalN == 0) return if (chk) -MATE + ply else 0
            var st = bestS
            if (st > MATE - 200) st += ply else if (st < -MATE + 200) st -= ply
            tk[idx] = h; ts[idx] = st; td[idx] = depth; tm[idx] = bestM
            tf[idx] = if (bestS <= orig) 2 else if (bestS >= beta) 1 else 0
            return bestS
        }

        private fun qs(p: Pos, alphaIn: Int, beta: Int, ply: Int): Int {
            var alpha = alphaIn
            timeCheck()
            if (stop) return 0
            val stand = eval(p)
            if (ply >= 120 || stand >= beta) return stand
            if (stand > alpha) alpha = stand
            val n = gen(p, mv[ply], true)
            score(p, n, ply, 0)
            for (i in 0 until n) {
                pick(ply, i, n)
                val m = mv[ply][i]
                val victim = abs(p.b[(m shr 6) and 63])
                if ((m shr 12) == 0 && stand + VAL[victim] + 200 < alpha) continue
                val q = make(p, m)
                if (inCheck(q.b, p.side)) continue
                val s = -qs(q, -beta, -alpha, ply + 1)
                if (stop) return 0
                if (s >= beta) return s
                if (s > alpha) alpha = s
            }
            return alpha
        }
    }
}
