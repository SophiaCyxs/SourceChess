package com.example.overlay

import android.content.Context
import com.example.data.SettingsRepository
import com.example.model.EngineLine
import com.example.model.EngineSettings
import com.example.model.OverlayBoardSnapshot
import com.example.model.OverlayChessRules
import com.example.model.OverlayState
import com.example.webview.StockfishEngineBridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicInteger

class OverlayEngineCoordinator private constructor(appContext: Context) {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private val repository = SettingsRepository(appContext)

  private val _settings = MutableStateFlow(EngineSettings())
  val settings: StateFlow<EngineSettings> = _settings.asStateFlow()

  private val _engineReady = MutableStateFlow(false)
  val engineReady: StateFlow<Boolean> = _engineReady.asStateFlow()

  private val _engineError = MutableStateFlow<String?>(null)
  val engineError: StateFlow<String?> = _engineError.asStateFlow()

  private val _overlayState = MutableStateFlow(OverlayState())
  val overlayState: StateFlow<OverlayState> = _overlayState.asStateFlow()

  private val overlayHistory = mutableListOf<OverlayBoardSnapshot>()
  private val requestCounter = AtomicInteger(1000)

  @Volatile
  private var activeBrowserRequestId: Int = -1
  @Volatile
  private var activeOverlayRequestId: Int = -1
  @Volatile
  private var browserUpdateListener: ((String) -> Unit)? = null

  private val engineBridge =
    StockfishEngineBridge(
      context = appContext,
      onStatusChanged = { ready, error ->
        _engineReady.value = ready
        _engineError.value = error
      },
      onEngineUpdate = ::dispatchEngineUpdate,
    )

  init {
    scope.launch {
      repository.settingsFlow.collect { saved ->
        _settings.value = saved
        if (_overlayState.value.isRunning) {
          reanalyzeOverlay()
        }
      }
    }
  }

  fun updateSettings(transform: (EngineSettings) -> EngineSettings) {
    val next = transform(_settings.value).clamped()
    _settings.value = next
    scope.launch {
      repository.saveSettings(next)
    }
    if (_overlayState.value.isRunning) {
      if (!next.enabled) {
        engineBridge.stopAnalysis()
        _overlayState.update { it.copy(searching = false, lines = emptyList()) }
      } else {
        reanalyzeOverlay()
      }
    }
  }

  fun requestBrowserAnalysis(
    payloadJson: String,
    requestId: Int,
    onUpdate: (String) -> Unit,
  ) {
    activeBrowserRequestId = requestId
    activeOverlayRequestId = -1
    browserUpdateListener = onUpdate
    engineBridge.startAnalysis(payloadJson)
  }

  fun stopBrowserAnalysis() {
    activeBrowserRequestId = -1
    engineBridge.stopAnalysis()
  }

  fun startOverlaySession(
    initialFen: String? = null,
    screenWidthPx: Int,
    screenHeightPx: Int,
  ) {
    val safeSize = (minOf(screenWidthPx, screenHeightPx) * 0.90f).toInt().coerceAtLeast(360)
    val left = ((screenWidthPx - safeSize) / 2).coerceAtLeast(0)
    val top = ((screenHeightPx - safeSize) / 3).coerceAtLeast(100)

    val startSnap =
      if (!initialFen.isNullOrBlank()) {
        OverlayBoardSnapshot.fromFen(initialFen)
      } else {
        _overlayState.value.snapshot
      }

    overlayHistory.clear()
    _overlayState.update {
      it.copy(
        isRunning = true,
        isLocked = false,
        isHudExpanded = true,
        boardLeftPx = if (it.boardSizePx > 0 && it.isRunning) it.boardLeftPx else left,
        boardTopPx = if (it.boardSizePx > 0 && it.isRunning) it.boardTopPx else top,
        boardSizePx = if (it.boardSizePx > 0 && it.isRunning) it.boardSizePx else safeSize,
        snapshot = startSnap,
        selectedSquare = null,
        legalTargets = emptySet(),
        lines = emptyList(),
        searching = false,
        currentDepth = 0,
        canUndo = false,
      )
    }
    reanalyzeOverlay()
  }

  fun stopOverlaySession() {
    activeOverlayRequestId = -1
    engineBridge.stopAnalysis()
    _overlayState.update {
      it.copy(
        isRunning = false,
        searching = false,
        selectedSquare = null,
        legalTargets = emptySet(),
      )
    }
  }

  fun toggleOverlayLocked() {
    _overlayState.update { it.copy(isLocked = !it.isLocked) }
  }

  fun setOverlayLocked(locked: Boolean) {
    _overlayState.update { it.copy(isLocked = locked) }
  }

  fun toggleHudExpanded() {
    _overlayState.update { it.copy(isHudExpanded = !it.isHudExpanded) }
  }

  fun toggleOverlayFlipped() {
    _overlayState.update { it.copy(isFlipped = !it.isFlipped) }
  }

  fun updateBoardBounds(left: Int, top: Int, size: Int) {
    _overlayState.update {
      it.copy(
        boardLeftPx = left,
        boardTopPx = top,
        boardSizePx = size.coerceAtLeast(260),
      )
    }
  }

  fun onOverlaySquareTap(row: Int, col: Int) {
    val current = _overlayState.value
    val snap = current.snapshot
    val sel = current.selectedSquare

    if (sel != null) {
      val legal = OverlayChessRules.legalMovesFrom(snap, sel.first, sel.second)
      val hit = legal.firstOrNull { it.toRow == row && it.toCol == col }
      if (hit != null) {
        overlayHistory.add(snap)
        val nextSnap = OverlayChessRules.applyMoveUnchecked(snap, hit, 'q')
        _overlayState.update {
          it.copy(
            snapshot = nextSnap,
            selectedSquare = null,
            legalTargets = emptySet(),
            canUndo = overlayHistory.isNotEmpty(),
          )
        }
        reanalyzeOverlay()
        return
      }
    }

    val tappedPiece = snap.grid[row][col]
    if (tappedPiece != null && OverlayChessRules.colorOf(tappedPiece) == snap.turn) {
      val legal = OverlayChessRules.legalMovesFrom(snap, row, col)
      _overlayState.update {
        it.copy(
          selectedSquare = row to col,
          legalTargets = legal.map { m -> m.toRow to m.toCol }.toSet(),
        )
      }
    } else {
      _overlayState.update {
        it.copy(
          selectedSquare = null,
          legalTargets = emptySet(),
        )
      }
    }
  }

  fun playOverlayUciMove(uci: String) {
    val snap = _overlayState.value.snapshot
    val nextSnap = OverlayChessRules.applyUciMove(snap, uci) ?: return
    overlayHistory.add(snap)
    _overlayState.update {
      it.copy(
        snapshot = nextSnap,
        selectedSquare = null,
        legalTargets = emptySet(),
        canUndo = overlayHistory.isNotEmpty(),
      )
    }
    reanalyzeOverlay()
  }

  fun undoOverlayMove() {
    if (overlayHistory.isEmpty()) return
    val prev = overlayHistory.removeAt(overlayHistory.lastIndex)
    _overlayState.update {
      it.copy(
        snapshot = prev,
        selectedSquare = null,
        legalTargets = emptySet(),
        canUndo = overlayHistory.isNotEmpty(),
      )
    }
    reanalyzeOverlay()
  }

  fun resetOverlayBoard() {
    overlayHistory.clear()
    _overlayState.update {
      it.copy(
        snapshot = OverlayBoardSnapshot.fromFen(OverlayBoardSnapshot.START_FEN),
        selectedSquare = null,
        legalTargets = emptySet(),
        canUndo = false,
      )
    }
    reanalyzeOverlay()
  }

  fun reanalyzeOverlay() {
    val state = _overlayState.value
    if (!state.isRunning) return
    val cfg = _settings.value
    if (!cfg.enabled) {
      engineBridge.stopAnalysis()
      _overlayState.update { it.copy(searching = false, lines = emptyList()) }
      return
    }

    val reqId = 200_000 + requestCounter.incrementAndGet()
    activeOverlayRequestId = reqId
    activeBrowserRequestId = -1

    _overlayState.update {
      it.copy(
        searching = true,
        currentDepth = 0,
        targetDepth = cfg.depth,
        lines = emptyList(),
      )
    }

    val payload =
      JSONObject().apply {
        put("requestId", reqId)
        put("fen", state.snapshot.toFen())
        put("depth", cfg.depth)
        put("movetimeSec", cfg.movetimeSec)
        put("finalMoveOnly", cfg.finalMoveOnly)
        put("multiPv", cfg.multiPv)
      }
    engineBridge.startAnalysis(payload.toString())
  }

  private fun dispatchEngineUpdate(jsonPayload: String) {
    val obj = runCatching { JSONObject(jsonPayload) }.getOrNull() ?: return
    val requestId = obj.optInt("requestId", -1)

    if (requestId == activeBrowserRequestId) {
      browserUpdateListener?.invoke(jsonPayload)
      return
    }

    if (requestId == activeOverlayRequestId) {
      val depth = obj.optInt("depth", 0)
      val targetDepth = obj.optInt("targetDepth", _settings.value.depth)
      val done = obj.optBoolean("done", false)
      val linesArray = obj.optJSONArray("lines") ?: JSONArray()
      val parsedLines = buildList {
        for (i in 0 until linesArray.length()) {
          val item = linesArray.optJSONObject(i) ?: continue
          val pvJson = item.optJSONArray("pv") ?: JSONArray()
          val pv = buildList {
            for (j in 0 until pvJson.length()) add(pvJson.optString(j))
          }
          add(
            EngineLine(
              multipv = item.optInt("multipv", i + 1),
              depth = item.optInt("depth", depth),
              scoreType = item.optString("scoreType", "cp"),
              scoreValue = item.optInt("scoreValue", 0),
              uciMove = item.optString("uciMove", ""),
              pv = pv,
            )
          )
        }
      }

      if (_settings.value.finalMoveOnly && !done) {
        _overlayState.update {
          it.copy(
            searching = true,
            currentDepth = depth,
            targetDepth = targetDepth,
          )
        }
        return
      }

      _overlayState.update { prev ->
        prev.copy(
          searching = !done,
          currentDepth = depth,
          targetDepth = targetDepth,
          lines = if (parsedLines.isNotEmpty() || done) parsedLines else prev.lines,
        )
      }
    }
  }

  companion object {
    @Volatile
    private var INSTANCE: OverlayEngineCoordinator? = null

    fun getInstance(context: Context): OverlayEngineCoordinator {
      return INSTANCE ?: synchronized(this) {
        INSTANCE ?: OverlayEngineCoordinator(context.applicationContext).also { INSTANCE = it }
      }
    }
  }
}
