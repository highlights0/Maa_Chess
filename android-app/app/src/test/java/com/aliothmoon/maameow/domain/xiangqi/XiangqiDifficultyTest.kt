package com.aliothmoon.maameow.domain.xiangqi

import com.aliothmoon.maameow.presentation.state.XiangqiRecognitionUiState
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class XiangqiDifficultyTest {
    private val session = XiangqiGameSession.fresh(XiangqiRules.START_BOARD, 'w')
    private val legal = XiangqiRules.legalMoves(session.rows, session.side).map { it.iccs }.toSet()
    private val moves = listOf("b2e2", "h2e2", "b0c2", "h0g2", "c3c4")

    private fun search(
        level: XiangqiDifficulty,
        info: List<String> = emptyList(),
        best: String = moves.first(),
        sent: MutableList<String> = mutableListOf(),
    ): XiangqiAnalysis {
        val replies = (listOf("readyok") + info + "bestmove $best ponder b9c7").iterator()
        return searchPikafish(session, level, legal, { sent += it }, { replies.next() })
    }

    @Test fun persistedValuesRoundTripAndUnknownValuesKeepTheOriginalStandardSearch() {
        for (level in XiangqiDifficulty.entries) {
            assertEquals(level, XiangqiDifficulty.fromStored(level.storedValue))
            assertEquals(level, XiangqiDifficulty.fromStored(" ${level.storedValue.lowercase()} "))
        }
        for (stored in listOf("", "unknown", "6", XiangqiDifficulty.DEFAULT)) {
            assertEquals(XiangqiDifficulty.STANDARD, XiangqiDifficulty.fromStored(stored))
        }
    }

    @Test fun eachSearchResetsMultiPvAndUsesTheSelectedTimeBudget() {
        val sent = mutableListOf<String>()
        val expected = listOf(
            Triple(150, 5, 5), Triple(300, 4, 3), Triple(1000, 1, 1),
            Triple(2000, 1, 1), Triple(5000, 1, 1),
        )
        assertEquals(expected.size, XiangqiDifficulty.entries.size)
        XiangqiDifficulty.entries.forEachIndexed { index, level ->
            val (time, lines, limit) = expected[index]
            val result = search(level, sent = sent)
            assertEquals(level, result.difficulty)
            assertEquals(limit, level.maximumCandidateRank)
            assertEquals(listOf("setoption name MultiPV value $lines", "isready", "go movetime $time"), sent.takeLast(3))
            assertEquals("b2e2", result.bestMove)
            assertEquals(listOf(result.bestMove), result.variation)
            assertEquals(1, result.candidateCount)
        }
    }

    @Test fun weakLevelsAreReproducibleAndNeverExceedTheActualRankLimit() {
        val candidates = moves.mapIndexed { i, move ->
            XiangqiEngineCandidate(i + 1, move, 12, "cp 30", listOf(move))
        }
        for (level in XiangqiDifficulty.entries) {
            val ranks = (0..255).map { seed ->
                val selected = XiangqiSkillPolicy.select(candidates, level, seed.toString())!!
                assertEquals(selected, XiangqiSkillPolicy.select(candidates.reversed(), level, seed.toString()))
                selected.rank
            }
            assertEquals((1..level.maximumCandidateRank).toSet(), ranks.toSet())
        }
        val sparse = listOf(candidates.first(), candidates[3], candidates.first().copy(rank = 2))
        repeat(20) {
            assertEquals(1, XiangqiSkillPolicy.select(sparse, XiangqiDifficulty.EASY, it.toString())!!.rank)
        }
        assertNull(XiangqiSkillPolicy.select(candidates.drop(3), XiangqiDifficulty.EASY, "test"))
    }

    @Test fun selectedVariationKeepsItsOwnMoveDepthScoreAndRank() {
        val lines = moves.mapIndexed { i, move ->
            "info depth 12 seldepth 13 multipv ${i + 1} score cp -${i + 1} nodes 5 pv $move b9c7"
        }
        for (level in XiangqiDifficulty.entries) {
            val result = search(level, lines)
            assertEquals(level.multiPv, result.candidateCount)
            assertTrue(result.candidateRank in 1..level.maximumCandidateRank)
            assertEquals(moves[result.candidateRank - 1], result.bestMove)
            assertTrue(result.bestMove in legal)
            assertEquals(12, result.depth)
            assertEquals("cp -${result.candidateRank}", result.score)
            assertEquals(listOf(result.bestMove, "b9c7"), result.variation)
            assertEquals(session.positionCommand, result.positionCommand)
            assertEquals(result, search(level, lines))
        }
    }

    @Test fun incompleteIterationsInvalidRanksDuplicatesAndIllegalMovesDoNotFillGaps() {
        val first = "info depth 9 multipv 1 score mate -3 pv b2e2"
        for (other in listOf(
            "info depth 8 multipv 2 pv b0c2", "info depth 9 multipv 3 pv h0g2",
            "info depth 9 multipv 2 pv b2e2", "info depth 9 multipv 2 pv a0a9",
            "info depth 9 multipv nonsense pv h2e2", "info depth 9 multipv 0 pv h2e2",
            "info string depth 9 multipv 2 pv h2e2",
        )) {
            val result = search(XiangqiDifficulty.BEGINNER, listOf(first, other))
            assertEquals("b2e2", result.bestMove)
            assertEquals("mate -3", result.score)
            assertEquals(1, result.candidateCount)
        }
    }

    @Test fun finalBestMoveOverridesOldInfoWithoutBorrowingItsScore() {
        for (level in XiangqiDifficulty.entries) {
            val result = search(level, listOf("info depth 12 score cp 17 pv b2e2 b9c7"), "h0g2")
            assertEquals("h0g2", result.bestMove)
            assertEquals(listOf("h0g2"), result.variation)
            assertNull(result.score)
            assertNull(result.depth)
            assertEquals(1, result.candidateCount)
        }
    }

    @Test fun anIllegalFinalMoveOrEngineFailureStopsEvenWithALegalVariation() {
        for (bad in listOf("0000", "(none)", "a0a9")) {
            assertThrows(IOException::class.java) {
                search(XiangqiDifficulty.BEGINNER, listOf("info depth 4 pv b2e2"), bad)
            }
        }
        assertThrows(IOException::class.java) {
            search(XiangqiDifficulty.STANDARD, listOf("info string CRITICAL ERROR: missing net"))
        }
    }

    @Test fun switchingLevelsInvalidatesOnlyTheRecommendationAndNeverDiscardsPendingInput() {
        val state = XiangqiRecognitionUiState(analysis = search(XiangqiDifficulty.EASY), session = session)
        assertTrue(state.canChangeDifficulty)
        assertSame(state, state.invalidateStaleAnalysis(XiangqiDifficulty.EASY))
        assertEquals(state.copy(analysis = null), state.invalidateStaleAnalysis(XiangqiDifficulty.STRONG))
        val pending = state.copy(inputUnverified = true, moveError = "pending")
        assertEquals(pending.copy(analysis = null), pending.invalidateStaleAnalysis(XiangqiDifficulty.STANDARD))
        for (busy in listOf(
            pending, state.copy(isRecognizing = true), state.copy(isAnalyzing = true),
            state.copy(isExecutingMove = true), state.copy(isAutoPlaying = true),
            state.copy(isAutoHinting = true), state.copy(isStoppingAutomation = true),
            state.copy(isSavingDifficulty = true),
        )) assertFalse(busy.canChangeDifficulty)
    }
}
