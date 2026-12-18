package com.example.model

import kotlin.math.abs

data class ChessMoveCandidate(
  val fromRow: Int,
  val fromCol: Int,
  val toRow: Int,
  val toCol: Int,
  val isCastleKingside: Boolean = false,
  val isCastleQueenside: Boolean = false,
  val isEnPassant: Boolean = false,
  val isDoublePawnPush: Boolean = false,
  val isPromotion: Boolean = false,
) {
  fun toUci(promo: Char = 'q'): String {
    val files = "abcdefgh"
    val base = "${files[fromCol]}${8 - fromRow}${files[toCol]}${8 - toRow}"
    return if (isPromotion) "$base${promo.lowercaseChar()}" else base
  }
}

data class OverlayBoardSnapshot(
  val grid: List<List<Char?>>,
  val turn: Char,
  val castling: String,
  val epSquare: String,
  val halfMoveClock: Int,
  val fullMoveNumber: Int,
  val lastFrom: String? = null,
  val lastTo: String? = null,
) {
  fun toFen(): String {
    val rows =
      grid.joinToString("/") { row ->
        val sb = StringBuilder()
        var empty = 0
        for (cell in row) {
          if (cell == null) {
            empty++
          } else {
            if (empty > 0) {
              sb.append(empty)
              empty = 0
            }
            sb.append(cell)
          }
        }
        if (empty > 0) sb.append(empty)
        sb.toString()
      }
    val cStr = castling.ifBlank { "-" }
    val epStr = epSquare.ifBlank { "-" }
    return "$rows $turn $cStr $epStr $halfMoveClock $fullMoveNumber"
  }

  companion object {
    const val START_FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"

    fun fromFen(fen: String): OverlayBoardSnapshot {
      val parts = fen.trim().split(Regex("\\s+"))
      if (parts.isEmpty()) return fromFen(START_FEN)
      val rankStrings = parts[0].split("/")
      if (rankStrings.size != 8) return fromFen(START_FEN)
      val grid = MutableList(8) { MutableList<Char?>(8) { null } }
      for (r in 0 until 8) {
        var c = 0
        for (ch in rankStrings[r]) {
          if (ch in '1'..'8') {
            c += (ch - '0')
          } else if (c < 8 && "PNBRQKpnbrqk".contains(ch)) {
            grid[r][c++] = ch
          }
        }
      }
      val turn = if (parts.getOrNull(1) == "b") 'b' else 'w'
      val castling = parts.getOrNull(2)?.takeIf { it.isNotBlank() } ?: "-"
      val ep = parts.getOrNull(3)?.takeIf { it.isNotBlank() } ?: "-"
      val halfMove = parts.getOrNull(4)?.toIntOrNull() ?: 0
      val fullMove = parts.getOrNull(5)?.toIntOrNull()?.coerceAtLeast(1) ?: 1
      return OverlayBoardSnapshot(
        grid = grid.map { it.toList() },
        turn = turn,
        castling = castling,
        epSquare = ep,
        halfMoveClock = halfMove,
        fullMoveNumber = fullMove,
      )
    }
  }
}

object OverlayChessRules {
  private const val FILES = "abcdefgh"

  fun colorOf(piece: Char?): Char? =
    when {
      piece == null -> null
      piece.isUpperCase() -> 'w'
      else -> 'b'
    }

  fun rcToSq(row: Int, col: Int): String = "${FILES[col]}${8 - row}"

  fun sqToRc(sq: String): Pair<Int, Int>? {
    if (sq.length < 2) return null
    val c = FILES.indexOf(sq[0].lowercaseChar())
    val rank = sq[1].digitToIntOrNull() ?: return null
    if (c !in 0..7 || rank !in 1..8) return null
    return (8 - rank) to c
  }

  fun legalMovesFrom(state: OverlayBoardSnapshot, row: Int, col: Int): List<ChessMoveCandidate> {
    val piece = state.grid[row][col] ?: return emptyList()
    val color = colorOf(piece) ?: return emptyList()
    if (color != state.turn) return emptyList()

    return pseudoMovesFrom(state, row, col).filter { move ->
      val next = applyMoveUnchecked(state, move, 'q')
      !isKingInCheck(next.grid, color)
    }
  }

  fun applyUciMove(state: OverlayBoardSnapshot, uci: String): OverlayBoardSnapshot? {
    if (uci.length < 4) return null
    val from = sqToRc(uci.substring(0, 2)) ?: return null
    val to = sqToRc(uci.substring(2, 4)) ?: return null
    val promo = uci.getOrNull(4)?.lowercaseChar() ?: 'q'
    val legal = legalMovesFrom(state, from.first, from.second)
    val match = legal.firstOrNull { it.toRow == to.first && it.toCol == to.second } ?: return null
    return applyMoveUnchecked(state, match, promo)
  }

  fun applyMoveUnchecked(
    state: OverlayBoardSnapshot,
    move: ChessMoveCandidate,
    promoPiece: Char = 'q',
  ): OverlayBoardSnapshot {
    val nextGrid = state.grid.map { it.toMutableList() }.toMutableList()
    val piece = nextGrid[move.fromRow][move.fromCol] ?: return state
    val color = colorOf(piece) ?: return state

    nextGrid[move.fromRow][move.fromCol] = null
    if (move.isEnPassant) {
      nextGrid[move.fromRow][move.toCol] = null
    }
    if (move.isCastleKingside) {
      nextGrid[move.fromRow][5] = nextGrid[move.fromRow][7]
      nextGrid[move.fromRow][7] = null
    } else if (move.isCastleQueenside) {
      nextGrid[move.fromRow][3] = nextGrid[move.fromRow][0]
      nextGrid[move.fromRow][0] = null
    }

    val placed =
      if (move.isPromotion) {
        if (color == 'w') promoPiece.uppercaseChar() else promoPiece.lowercaseChar()
      } else {
        piece
      }
    nextGrid[move.toRow][move.toCol] = placed

    var castling = state.castling
    if (piece == 'K') castling = castling.replace("K", "").replace("Q", "")
    if (piece == 'k') castling = castling.replace("k", "").replace("q", "")
    if ((move.fromRow == 7 && move.fromCol == 7) || (move.toRow == 7 && move.toCol == 7)) {
      castling = castling.replace("K", "")
    }
    if ((move.fromRow == 7 && move.fromCol == 0) || (move.toRow == 7 && move.toCol == 0)) {
      castling = castling.replace("Q", "")
    }
    if ((move.fromRow == 0 && move.fromCol == 7) || (move.toRow == 0 && move.toCol == 7)) {
      castling = castling.replace("k", "")
    }
    if ((move.fromRow == 0 && move.fromCol == 0) || (move.toRow == 0 && move.toCol == 0)) {
      castling = castling.replace("q", "")
    }
    if (castling.isEmpty()) castling = "-"

    val ep =
      if (move.isDoublePawnPush) {
        rcToSq((move.fromRow + move.toRow) / 2, move.fromCol)
      } else {
        "-"
      }

    val nextTurn = if (color == 'w') 'b' else 'w'
    val nextFullMove = if (color == 'b') state.fullMoveNumber + 1 else state.fullMoveNumber

    return OverlayBoardSnapshot(
      grid = nextGrid.map { it.toList() },
      turn = nextTurn,
      castling = castling,
      epSquare = ep,
      halfMoveClock = 0,
      fullMoveNumber = nextFullMove,
      lastFrom = rcToSq(move.fromRow, move.fromCol),
      lastTo = rcToSq(move.toRow, move.toCol),
    )
  }

  fun isKingInCheck(grid: List<List<Char?>>, color: Char): Boolean {
    val kingChar = if (color == 'w') 'K' else 'k'
    for (r in 0 until 8) {
      for (c in 0 until 8) {
        if (grid[r][c] == kingChar) {
          return isSquareAttacked(grid, r, c, if (color == 'w') 'b' else 'w')
        }
      }
    }
    return false
  }

  private fun isSquareAttacked(
    grid: List<List<Char?>>,
    tr: Int,
    tc: Int,
    byColor: Char,
  ): Boolean {
    val pawnDir = if (byColor == 'w') 1 else -1
    val pawnChar = if (byColor == 'w') 'P' else 'p'
    for (dc in listOf(-1, 1)) {
      val pr = tr + pawnDir
      val pc = tc + dc
      if (pr in 0..7 && pc in 0..7 && grid[pr][pc] == pawnChar) return true
    }
    val knightChar = if (byColor == 'w') 'N' else 'n'
    for ((dr, dc) in listOf(-2 to -1, -2 to 1, -1 to -2, -1 to 2, 1 to -2, 1 to 2, 2 to -1, 2 to 1)) {
      val nr = tr + dr
      val nc = tc + dc
      if (nr in 0..7 && nc in 0..7 && grid[nr][nc] == knightChar) return true
    }
    for ((dr, dc) in listOf(-1 to -1, -1 to 1, 1 to -1, 1 to 1)) {
      var nr = tr + dr
      var nc = tc + dc
      while (nr in 0..7 && nc in 0..7) {
        val p = grid[nr][nc]
        if (p != null) {
          val lc = p.lowercaseChar()
          if (colorOf(p) == byColor && (lc == 'b' || lc == 'q')) return true
          break
        }
        nr += dr
        nc += dc
      }
    }
    for ((dr, dc) in listOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1)) {
      var nr = tr + dr
      var nc = tc + dc
      while (nr in 0..7 && nc in 0..7) {
        val p = grid[nr][nc]
        if (p != null) {
          val lc = p.lowercaseChar()
          if (colorOf(p) == byColor && (lc == 'r' || lc == 'q')) return true
          break
        }
        nr += dr
        nc += dc
      }
    }
    val kingChar = if (byColor == 'w') 'K' else 'k'
    for (dr in -1..1) {
      for (dc in -1..1) {
        if (dr == 0 && dc == 0) continue
        val nr = tr + dr
        val nc = tc + dc
        if (nr in 0..7 && nc in 0..7 && grid[nr][nc] == kingChar) return true
      }
    }
    return false
  }

  private fun pseudoMovesFrom(
    state: OverlayBoardSnapshot,
    r: Int,
    c: Int,
  ): List<ChessMoveCandidate> {
    val piece = state.grid[r][c] ?: return emptyList()
    val color = colorOf(piece) ?: return emptyList()
    val opp = if (color == 'w') 'b' else 'w'
    val type = piece.lowercaseChar()
    val res = mutableListOf<ChessMoveCandidate>()

    when (type) {
      'p' -> {
        val dir = if (color == 'w') -1 else 1
        val startRow = if (color == 'w') 6 else 1
        val promoRow = if (color == 'w') 0 else 7
        if (r + dir in 0..7 && state.grid[r + dir][c] == null) {
          res.add(ChessMoveCandidate(r, c, r + dir, c, isPromotion = (r + dir == promoRow)))
          if (r == startRow && state.grid[r + dir * 2][c] == null) {
            res.add(ChessMoveCandidate(r, c, r + dir * 2, c, isDoublePawnPush = true))
          }
        }
        for (dc in listOf(-1, 1)) {
          val nr = r + dir
          val nc = c + dc
          if (nr in 0..7 && nc in 0..7) {
            val target = state.grid[nr][nc]
            if (target != null && colorOf(target) == opp) {
              res.add(ChessMoveCandidate(r, c, nr, nc, isPromotion = (nr == promoRow)))
            } else if (state.epSquare == rcToSq(nr, nc)) {
              res.add(ChessMoveCandidate(r, c, nr, nc, isEnPassant = true))
            }
          }
        }
      }
      'n' -> {
        for ((dr, dc) in listOf(-2 to -1, -2 to 1, -1 to -2, -1 to 2, 1 to -2, 1 to 2, 2 to -1, 2 to 1)) {
          val nr = r + dr
          val nc = c + dc
          if (nr in 0..7 && nc in 0..7 && colorOf(state.grid[nr][nc]) != color) {
            res.add(ChessMoveCandidate(r, c, nr, nc))
          }
        }
      }
      'k' -> {
        for (dr in -1..1) {
          for (dc in -1..1) {
            if (dr == 0 && dc == 0) continue
            val nr = r + dr
            val nc = c + dc
            if (nr in 0..7 && nc in 0..7 && colorOf(state.grid[nr][nc]) != color) {
              res.add(ChessMoveCandidate(r, c, nr, nc))
            }
          }
        }
        if (!isKingInCheck(state.grid, color)) {
          val homeRow = if (color == 'w') 7 else 0
          if (r == homeRow && c == 4) {
            val kFlag = if (color == 'w') 'K' else 'k'
            val qFlag = if (color == 'w') 'Q' else 'q'
            if (state.castling.contains(kFlag) &&
              state.grid[homeRow][5] == null &&
              state.grid[homeRow][6] == null &&
              !isSquareAttacked(state.grid, homeRow, 5, opp) &&
              !isSquareAttacked(state.grid, homeRow, 6, opp)
            ) {
              res.add(ChessMoveCandidate(homeRow, 4, homeRow, 6, isCastleKingside = true))
            }
            if (state.castling.contains(qFlag) &&
              state.grid[homeRow][3] == null &&
              state.grid[homeRow][2] == null &&
              state.grid[homeRow][1] == null &&
              !isSquareAttacked(state.grid, homeRow, 3, opp) &&
              !isSquareAttacked(state.grid, homeRow, 2, opp)
            ) {
              res.add(ChessMoveCandidate(homeRow, 4, homeRow, 2, isCastleQueenside = true))
            }
          }
        }
      }
      else -> {
        val dirs =
          when (type) {
            'b' -> listOf(-1 to -1, -1 to 1, 1 to -1, 1 to 1)
            'r' -> listOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1)
            else -> listOf(-1 to -1, -1 to 1, 1 to -1, 1 to 1, -1 to 0, 1 to 0, 0 to -1, 0 to 1)
          }
        for ((dr, dc) in dirs) {
          var nr = r + dr
          var nc = c + dc
          while (nr in 0..7 && nc in 0..7) {
            val t = state.grid[nr][nc]
            if (t == null) {
              res.add(ChessMoveCandidate(r, c, nr, nc))
            } else {
              if (colorOf(t) == opp) {
                res.add(ChessMoveCandidate(r, c, nr, nc))
              }
              break
            }
            nr += dr
            nc += dc
          }
        }
      }
    }
    return res
  }

  fun parseSquaresFromUci(uci: String): Pair<Pair<Int, Int>, Pair<Int, Int>>? {
    if (uci.length < 4) return null
    val from = sqToRc(uci.substring(0, 2)) ?: return null
    val to = sqToRc(uci.substring(2, 4)) ?: return null
    return from to to
  }
}

data class OverlayState(
  val isRunning: Boolean = false,
  val isLocked: Boolean = false,
  val isHudExpanded: Boolean = true,
  val isFlipped: Boolean = false,
  val boardLeftPx: Int = 40,
  val boardTopPx: Int = 260,
  val boardSizePx: Int = 820,
  val snapshot: OverlayBoardSnapshot = OverlayBoardSnapshot.fromFen(OverlayBoardSnapshot.START_FEN),
  val selectedSquare: Pair<Int, Int>? = null,
  val legalTargets: Set<Pair<Int, Int>> = emptySet(),
  val searching: Boolean = false,
  val currentDepth: Int = 0,
  val targetDepth: Int = 18,
  val lines: List<EngineLine> = emptyList(),
  val canUndo: Boolean = false,
)
