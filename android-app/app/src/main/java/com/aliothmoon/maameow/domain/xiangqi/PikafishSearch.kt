package com.aliothmoon.maameow.domain.xiangqi

import java.io.IOException
import java.util.concurrent.TimeUnit

data class XiangqiAnalysis(
    val side: Char,
    val bestMove: String,
    val depth: Int?,
    val score: String?,
    val variation: List<String>,
    val positionCommand: String,
    val difficulty: XiangqiDifficulty = XiangqiDifficulty.STANDARD,
    val candidateRank: Int = 1,
    val candidateCount: Int = 1,
)

private val whitespace = Regex("\\s+")
private val scorePattern = Regex("""\bscore (cp|mate) (-?\d+)\b""")

/** Search only after the engine and the observed position agree on every legal move. */
internal fun searchPikafish(
    session: XiangqiGameSession,
    difficulty: XiangqiDifficulty,
    legal: Set<String>,
    send: (String) -> Unit,
    readLine: (deadlineNanos: Long) -> String,
): XiangqiAnalysis {
    // The process is reused, so switching back to a single line must reset MultiPV too.
    send("setoption name MultiPV value ${difficulty.multiPv}")
    send("isready")
    val readyDeadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
    while (true) {
        val line = readLine(readyDeadline)
        if (line.startsWith("info string CRITICAL ERROR")) throw IOException(line)
        if (line == "readyok") break
    }

    send("go movetime ${difficulty.moveTimeMs}")
    val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(difficulty.moveTimeMs + 11_000L)
    val lines = mutableMapOf<Int, XiangqiEngineCandidate>()
    val bestMove: String
    while (true) {
        val line = readLine(deadline)
        if (line.startsWith("info string CRITICAL ERROR")) throw IOException(line)
        if (line.startsWith("bestmove ")) {
            bestMove = line.split(whitespace).getOrNull(1)?.takeIf { it in legal }
                ?: throw IOException("Engine returned no legal bestmove")
            break
        }
        if (!line.startsWith("info ") || line.startsWith("info string ") || " pv " !in line) continue
        val fields = line.substringBefore(" pv ").split(whitespace)
        val rankIndex = fields.indexOf("multipv")
        val rank = if (rankIndex < 0) 1 else fields.getOrNull(rankIndex + 1)?.toIntOrNull() ?: continue
        if (rank !in 1..difficulty.multiPv) continue
        val variation = line.substringAfter(" pv ").trim().split(whitespace)
        val move = variation.first()
        if (move !in legal) continue
        val depthIndex = fields.indexOf("depth")
        val depth = if (depthIndex < 0) null else fields.getOrNull(depthIndex + 1)?.toIntOrNull()
        val score = scorePattern.find(line)?.let { "${it.groupValues[1]} ${it.groupValues[2]}" }
        lines[rank] = XiangqiEngineCandidate(rank, move, depth, score, variation)
    }

    // A timed search can stop partway through an iteration. Never attach another
    // line's score to bestmove, or fill missing ranks from a different depth.
    val first = lines[1]?.takeIf { it.move == bestMove }
        ?: XiangqiEngineCandidate(1, bestMove, null, null, listOf(bestMove))
    val candidates = mutableListOf(first)
    if (first.depth != null) {
        for (rank in 2..difficulty.multiPv) {
            val next = lines[rank] ?: break
            if (next.depth != first.depth || candidates.any { it.move == next.move }) break
            candidates += next
        }
    }
    val selected = XiangqiSkillPolicy.select(
        candidates, difficulty, "${session.positionCommand}|${difficulty.storedValue}",
    ) ?: first
    return XiangqiAnalysis(
        side = session.side,
        bestMove = selected.move,
        depth = selected.depth,
        score = selected.score,
        variation = selected.variation,
        positionCommand = session.positionCommand,
        difficulty = difficulty,
        candidateRank = selected.rank,
        candidateCount = candidates.size,
    )
}
