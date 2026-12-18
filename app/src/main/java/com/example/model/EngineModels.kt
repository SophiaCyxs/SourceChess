package com.example.model

enum class SideFilter(val key: String, val label: String) {
  AUTO("auto", "My Turn Only"),
  BOTH("both", "Both Sides"),
  WHITE("white", "White Only"),
  BLACK("black", "Black Only");

  companion object {
    fun fromKey(key: String?): SideFilter =
      entries.firstOrNull { it.key == key } ?: AUTO
  }
}

data class EngineSettings(
  val enabled: Boolean = true,
  val depth: Int = 18,
  val movetimeSec: Int = 3,
  val finalMoveOnly: Boolean = true,
  val autoMove: Boolean = false,
  val premoveMode: Boolean = false,
  val premoveLimit: Int = 2,
  val multiPv: Int = 2,
  val sideFilter: SideFilter = SideFilter.AUTO,
  val arrowOpacity: Float = 0.88f,
  val showEvalBadge: Boolean = true,
) {
  fun clamped(): EngineSettings =
    copy(
      depth = depth.coerceIn(10, 40),
      movetimeSec = movetimeSec.coerceIn(1, 10),
      premoveLimit = premoveLimit.coerceIn(1, 5),
      multiPv = multiPv.coerceIn(1, 3),
      arrowOpacity = arrowOpacity.coerceIn(0.4f, 1.0f),
    )

  fun toJsonString(): String {
    val safe = clamped()
    return """{"enabled":${safe.enabled},"depth":${safe.depth},"movetimeSec":${safe.movetimeSec},"finalMoveOnly":${safe.finalMoveOnly},"autoMove":${safe.autoMove},"premoveMode":${safe.premoveMode},"premoveLimit":${safe.premoveLimit},"multiPv":${safe.multiPv},"sideFilter":"${safe.sideFilter.key}","arrowOpacity":${safe.arrowOpacity},"showEvalBadge":${safe.showEvalBadge}}"""
  }
}

data class EngineLine(
  val multipv: Int,
  val depth: Int,
  val scoreType: String,
  val scoreValue: Int,
  val uciMove: String,
  val pv: List<String>,
) {
  fun formattedScore(): String {
    if (scoreType == "mate") {
      val sign = if (scoreValue > 0) "+" else "-"
      return "${sign}M${kotlin.math.abs(scoreValue)}"
    }
    val pawns = scoreValue / 100.0
    val formatted = String.format(java.util.Locale.US, "%.2f", pawns)
    return if (scoreValue > 0) "+$formatted" else formatted
  }
}

data class BoardTelemetry(
  val boardDetected: Boolean = false,
  val fen: String = "",
  val turn: String = "w",
  val flipped: Boolean = false,
  val gameType: String = "Waiting for chess board",
  val pieceCount: Int = 0,
  val detectionMethod: String = "",
  val searching: Boolean = false,
  val currentDepth: Int = 0,
  val targetDepth: Int = 18,
  val bestmove: String? = null,
  val lines: List<EngineLine> = emptyList(),
)

data class SitePreset(
  val id: String,
  val label: String,
  val url: String,
)

object ChessSites {
  const val LOCAL_BOARD_URL = "https://appassets.androidplatform.net/assets/local_board.html"

  val presets =
    listOf(
      SitePreset(id = "local", label = "Sandbox", url = LOCAL_BOARD_URL),
      SitePreset(id = "chesscom", label = "Chess.com", url = "https://www.chess.com/play/computer"),
      SitePreset(id = "lichess", label = "Lichess", url = "https://lichess.org/analysis"),
      SitePreset(id = "chesstempo", label = "ChessTempo", url = "https://chesstempo.com/chess-tactics/"),
    )
}
