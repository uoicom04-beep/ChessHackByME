package com.chesshack

import java.io.*

class Stockfish(path: String, threads: Int, hashMb: Int) {
    private val proc = ProcessBuilder(path).redirectErrorStream(true).start()
    private val w = BufferedWriter(OutputStreamWriter(proc.outputStream))
    private val r = BufferedReader(InputStreamReader(proc.inputStream))
    @Volatile var pondering = false
    @Volatile var searching = false

    init {
        send("uci"); waitFor("uciok")
        send("setoption name Threads value $threads")
        send("setoption name Hash value $hashMb")
        send("setoption name Ponder value true")
        send("isready"); waitFor("readyok")
    }

    @Synchronized fun send(s: String) { w.write(s); w.write("\n"); w.flush() }

    fun waitFor(prefix: String): String {
        while (true) {
            val l = r.readLine() ?: throw IOException("engine closed")
            if (l.startsWith(prefix)) return l
        }
    }

    private fun parse(l: String): Pair<String, String?> {
        val t = l.split(" ")
        val i = t.indexOf("ponder")
        return Pair(t[1], if (i >= 0 && i + 1 < t.size) t[i + 1] else null)
    }

    private fun position(base: String, moves: List<String>) =
        send("position fen $base" + if (moves.isEmpty()) "" else " moves " + moves.joinToString(" "))

    fun search(base: String, moves: List<String>, ms: Long): Pair<String, String?> {
        position(base, moves)
        searching = true
        try { send("go movetime $ms"); return parse(waitFor("bestmove")) } finally { searching = false }
    }

    fun startPonder(base: String, moves: List<String>, mine: String, reply: String, ms: Long) {
        position(base, moves + mine + reply)
        send("go ponder movetime $ms")
        pondering = true
    }

    fun ponderHit(): Pair<String, String?> {
        searching = true
        try { send("ponderhit"); val l = waitFor("bestmove"); pondering = false; return parse(l) } finally { searching = false }
    }

    fun stopPonder() {
        if (pondering) { send("stop"); waitFor("bestmove"); pondering = false }
    }

    /** ทำนายตาตอบของคู่แข่งหลังเราเดิน mine: คืน (uci, เปอร์เซ็นต์) ด้วย MultiPV 3 + softmax ของคะแนน */
    fun predict(base: String, moves: List<String>, mine: String, ms: Long): List<Pair<String, Int>> {
        send("setoption name MultiPV value 3")
        position(base, moves + mine)
        searching = true
        val best = HashMap<Int, Pair<String, Int>>()
        try {
            send("go movetime $ms")
            while (true) {
                val l = r.readLine() ?: throw IOException("engine closed")
                if (l.startsWith("bestmove")) break
                if (l.startsWith("info") && l.contains(" pv ") && l.contains(" score ")) {
                    val t = l.split(" ")
                    val mi = t.indexOf("multipv"); val si = t.indexOf("score"); val pi = t.indexOf("pv")
                    val k = if (mi >= 0) t[mi + 1].toInt() else 1
                    val v = t[si + 2].toInt()
                    val cp = if (t[si + 1] == "mate") (if (v > 0) 10000 - v else -10000 - v) else v
                    best[k] = Pair(t[pi + 1], cp)
                }
            }
        } finally { searching = false; send("setoption name MultiPV value 1") }
        val lst = best.values.toList()
        if (lst.isEmpty()) return emptyList()
        val mx = lst.maxOf { it.second }
        val ws = lst.map { Math.exp((it.second - mx) / 100.0) }
        val sum = ws.sum()
        return lst.indices.map { Pair(lst[it].first, Math.round(ws[it] / sum * 100).toInt()) }.sortedByDescending { it.second }
    }

    fun close() { try { send("quit") } catch (e: Exception) { }; proc.destroy() }
}
