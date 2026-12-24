package cc.skysparkle.matewave.analysis

import android.os.ParcelFileDescriptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream

internal object StockfishNative {
    /** Starts the engine once per process; returns the reply and command descriptors. */
    external fun start(): IntArray?
}

/** A Stockfish score from the side to move's point of view. */
data class EngineScore(val cp: Int?, val mate: Int?)

/** A secondary engine line (multipv 2 or 3): its score for the side to move and its PV in UCI. */
data class EngineLine(val score: EngineScore?, val pv: List<String>)

/** Best line and, when there is one, the second best and the other multi-PV lines, for the side to move. */
data class EngineEval(
    val bestMove: String?,
    val best: EngineScore?,
    val second: EngineScore?,
    /** Principal variation of the best line, in UCI moves, starting from the side to move. */
    val pv: List<String> = emptyList(),
    val depth: Int = 0,
    /** Next-best lines (multipv 2 and 3), best first. */
    val alts: List<EngineLine> = emptyList()
)

/**
 * Stockfish 15.1 with its classical evaluation, running inside the app. One search at a time;
 * the engine lives as long as the process.
 */
object Stockfish {
    private val lock = Mutex()
    private var reader: BufferedReader? = null
    private var writer: OutputStream? = null
    private var failed = false

    private fun ensureStarted(): Boolean {
        if (failed) return false
        if (reader != null) return true
        val fds = runCatching {
            System.loadLibrary("stockfish")
            StockfishNative.start()
        }.getOrNull()
        if (fds == null || fds.size != 2) {
            failed = true
            return false
        }
        // fromFd duplicates the descriptors, so the engine's own ones stay open.
        reader = BufferedReader(InputStreamReader(ParcelFileDescriptor.AutoCloseInputStream(ParcelFileDescriptor.fromFd(fds[0]))))
        writer = ParcelFileDescriptor.AutoCloseOutputStream(ParcelFileDescriptor.fromFd(fds[1]))
        send("setoption name Use NNUE value false")
        send("setoption name Hash value 32")
        send("setoption name MultiPV value 3")
        send("isready")
        if (!readUntil { it == "readyok" }) {
            failed = true
            return false
        }
        return true
    }

    private fun send(command: String) {
        val out = writer ?: return
        out.write((command + "\n").toByteArray())
        out.flush()
    }

    private inline fun readUntil(onLine: (String) -> Boolean): Boolean {
        val input = reader ?: return false
        while (true) {
            val line = input.readLine() ?: return false
            if (onLine(line)) return true
        }
    }

    /** Analyses [fen]; null if the engine could not run. */
    suspend fun evaluate(fen: String, depth: Int = 16, maxMillis: Int = 800): EngineEval? =
        withContext(Dispatchers.IO) {
            lock.withLock {
                // A search once started is read to its end, so the next one starts in step.
                withContext(NonCancellable) {
                    if (!runCatching { ensureStarted() }.getOrDefault(false)) {
                        failed = true
                        return@withContext null
                    }
                    runCatching {
                        send("position fen $fen")
                        send("go depth $depth movetime $maxMillis")
                        val scores = arrayOfNulls<EngineScore>(3)
                        val pvs = arrayOfNulls<List<String>>(3)
                        var bestMove: String? = null
                        var bestDepth = 0
                        val done = readUntil { line ->
                            if (line.startsWith("info ") && " score " in line) {
                                parseInfo(line)?.let { info ->
                                    val index = (info.multipv - 1).coerceIn(0, 2)
                                    scores[index] = info.score
                                    if (info.pv.isNotEmpty()) pvs[index] = info.pv
                                    if (index == 0) bestDepth = info.depth
                                }
                                false
                            } else if (line.startsWith("bestmove")) {
                                bestMove = line.split(' ').getOrNull(1)?.takeIf { it != "(none)" }
                                true
                            } else false
                        }
                        val alts = (1..2).mapNotNull { i ->
                            pvs[i]?.let { EngineLine(scores[i], it) }
                        }
                        if (!done) null else EngineEval(bestMove, scores[0], scores[1], pvs[0].orEmpty(), bestDepth, alts)
                    }.getOrNull()
                }
            }
        }

    private data class Info(val multipv: Int, val score: EngineScore, val pv: List<String>, val depth: Int)

    /** One `info` line with a score; null for bounds lines and lines without a usable score. */
    private fun parseInfo(line: String): Info? {
        val parts = line.split(' ')
        if ("lowerbound" in parts || "upperbound" in parts) return null
        var pv = 1
        var score: EngineScore? = null
        var depth = 0
        var linePv: List<String> = emptyList()
        var i = 0
        while (i < parts.size) {
            when (parts[i]) {
                "depth" -> depth = parts.getOrNull(i + 1)?.toIntOrNull() ?: depth
                "multipv" -> pv = parts.getOrNull(i + 1)?.toIntOrNull() ?: 1
                "score" -> {
                    val value = parts.getOrNull(i + 2)?.toIntOrNull()
                    score = when (parts.getOrNull(i + 1)) {
                        "cp" -> value?.let { EngineScore(it, null) }
                        "mate" -> value?.let { EngineScore(null, it) }
                        else -> null
                    }
                    i += 2
                }
                "pv" -> {
                    linePv = parts.drop(i + 1).filter { it.isNotBlank() }
                    break
                }
            }
            i++
        }
        if (score == null || pv !in 1..3) return null
        return Info(pv, score, linePv, depth)
    }
}
