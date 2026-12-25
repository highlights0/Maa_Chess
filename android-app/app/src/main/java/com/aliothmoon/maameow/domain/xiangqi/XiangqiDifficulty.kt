package com.aliothmoon.maameow.domain.xiangqi

/**
 * Controls engine search effort and, at weaker levels, which MultiPV line may
 * be selected. Board recognition remains unchanged at every level.
 */
enum class XiangqiDifficulty(
    val storedValue: String,
    val moveTimeMs: Long,
    val multiPv: Int,
    val maximumCandidateRank: Int,
) {
    BEGINNER("BEGINNER", moveTimeMs = 150L, multiPv = 5, maximumCandidateRank = 5),
    EASY("EASY", moveTimeMs = 300L, multiPv = 4, maximumCandidateRank = 3),
    STANDARD("STANDARD", moveTimeMs = 1_000L, multiPv = 1, maximumCandidateRank = 1),
    STRONG("STRONG", moveTimeMs = 2_000L, multiPv = 1, maximumCandidateRank = 1),
    MAXIMUM("MAXIMUM", moveTimeMs = 5_000L, multiPv = 1, maximumCandidateRank = 1),
    ;

    companion object {
        const val DEFAULT = "STANDARD"

        fun fromStored(value: String): XiangqiDifficulty =
            entries.firstOrNull { it.storedValue.equals(value.trim(), ignoreCase = true) } ?: STANDARD
    }
}

/** One principal variation reported by Pikafish for a MultiPV rank. */
internal data class XiangqiEngineCandidate(
    val rank: Int,
    val move: String,
    val depth: Int?,
    val score: String?,
    val variation: List<String>,
)

/** Deterministic weaker-line selection, so repeated screenshots are reproducible. */
internal object XiangqiSkillPolicy {
    fun select(
        candidates: List<XiangqiEngineCandidate>,
        difficulty: XiangqiDifficulty,
        seed: String,
    ): XiangqiEngineCandidate? {
        val ordered = candidates
            .filter { it.rank in 1..difficulty.maximumCandidateRank && it.move.isNotBlank() }
            .sortedBy { it.rank }
            .distinctBy { it.rank }
            .distinctBy { it.move }
        if (ordered.isEmpty()) return null
        if (ordered.size == 1 || difficulty.maximumCandidateRank == 1) return ordered.first()

        val hash = seed.fold(0x811c9dc5.toInt()) { acc, character ->
            (acc xor character.code) * 0x01000193
        }
        return ordered[(hash and Int.MAX_VALUE) % ordered.size]
    }
}
