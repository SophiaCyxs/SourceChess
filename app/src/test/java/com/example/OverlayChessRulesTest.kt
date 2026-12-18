package com.example

import com.example.model.OverlayBoardSnapshot
import com.example.model.OverlayChessRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class OverlayChessRulesTest {

  @Test
  fun startPosition_appliesStandardOpeningMoves() {
    val start = OverlayBoardSnapshot.fromFen(OverlayBoardSnapshot.START_FEN)
    assertEquals('w', start.turn)

    val afterE4 = OverlayChessRules.applyUciMove(start, "e2e4")
    assertNotNull(afterE4)
    assertEquals("rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq e3 0 1", afterE4!!.toFen())

    val afterE5 = OverlayChessRules.applyUciMove(afterE4, "e7e5")
    assertNotNull(afterE5)
    assertEquals("rnbqkbnr/pppp1ppp/8/4p3/4P3/8/PPPP1PPP/RNBQKBNR w KQkq e6 0 2", afterE5!!.toFen())
  }

  @Test
  fun castling_movesRookAndUpdatesRights() {
    val fen = "r1bqk2r/pppp1ppp/2n2n2/2b1p3/2B1P3/5N2/PPPP1PPP/RNBQK2R w KQkq - 4 4"
    val snap = OverlayBoardSnapshot.fromFen(fen)
    val castled = OverlayChessRules.applyUciMove(snap, "e1g1")
    assertNotNull(castled)
    assertEquals("r1bqk2r/pppp1ppp/2n2n2/2b1p3/2B1P3/5N2/PPPP1PPP/RNBQ1RK1 b kq - 0 4", castled!!.toFen())
  }
}
