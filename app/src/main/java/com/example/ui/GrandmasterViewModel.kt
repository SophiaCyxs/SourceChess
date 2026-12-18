package com.example.ui

import android.app.Application
import android.content.Context
import android.provider.Settings
import android.webkit.WebView
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.SettingsRepository
import com.example.model.BoardTelemetry
import com.example.model.ChessSites
import com.example.model.EngineLine
import com.example.model.EngineSettings
import com.example.overlay.ChessOverlayService
import com.example.overlay.OverlayEngineCoordinator
import com.example.webview.ChessBrowserBridge
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

data class GrandmasterUiState(
  val settings: EngineSettings = EngineSettings(),
  val telemetry: BoardTelemetry = BoardTelemetry(),
  val engineReady: Boolean = false,
  val engineError: String? = null,
  val overlayRunning: Boolean = false,
  val hasOverlayPermission: Boolean = false,
  val currentUrl: String = ChessSites.LOCAL_BOARD_URL,
  val urlInput: String = "Practice Board",
  val pageTitle: String = "Grandmaster Sight",
  val isPageLoading: Boolean = false,
  val canGoBack: Boolean = false,
  val canGoForward: Boolean = false,
  val isControlSheetOpen: Boolean = false,
)

class GrandmasterViewModel(application: Application) : AndroidViewModel(application) {

  private val repository = SettingsRepository(application)
  private val coordinator = OverlayEngineCoordinator.getInstance(application)

  private val _uiState =
    MutableStateFlow(
      GrandmasterUiState(
        hasOverlayPermission = Settings.canDrawOverlays(application),
      )
    )
  val uiState: StateFlow<GrandmasterUiState> = _uiState.asStateFlow()

  private var pendingLoadUrl: ((String) -> Unit)? = null
  private var goBackAction: (() -> Unit)? = null
  private var goForwardAction: (() -> Unit)? = null
  private var reloadAction: (() -> Unit)? = null

  private val contentScript: String by lazy {
    application.assets.open("content_bridge.js").bufferedReader().use { it.readText() }
  }

  val browserBridge = ChessBrowserBridge(onMessageFromPage = ::handlePageMessage)

  init {
    viewModelScope.launch {
      val savedUrl = repository.lastUrlFlow.first()
      val previousUrl = _uiState.value.currentUrl
      _uiState.update {
        it.copy(
          currentUrl = savedUrl,
          urlInput = formatDisplayUrl(savedUrl),
        )
      }
      if (savedUrl != previousUrl) {
        pendingLoadUrl?.invoke(savedUrl)
      }
    }

    viewModelScope.launch {
      coordinator.settings.collect { cfg ->
        _uiState.update { it.copy(settings = cfg) }
        sendSettingsToPage(cfg)
      }
    }
    viewModelScope.launch {
      coordinator.engineReady.collect { ready ->
        _uiState.update { it.copy(engineReady = ready) }
      }
    }
    viewModelScope.launch {
      coordinator.engineError.collect { err ->
        _uiState.update { it.copy(engineError = err) }
      }
    }
    viewModelScope.launch {
      coordinator.overlayState.collect { ov ->
        _uiState.update { it.copy(overlayRunning = ov.isRunning) }
      }
    }
  }

  fun refreshOverlayPermission(context: Context) {
    _uiState.update { it.copy(hasOverlayPermission = Settings.canDrawOverlays(context)) }
  }

  fun startOverlay(context: Context) {
    refreshOverlayPermission(context)
    if (!Settings.canDrawOverlays(context)) return
    val currentFen = _uiState.value.telemetry.fen.takeIf { _uiState.value.telemetry.boardDetected && it.isNotBlank() }
    ChessOverlayService.start(context, initialFen = currentFen)
  }

  fun stopOverlay(context: Context) {
    coordinator.stopOverlaySession()
    ChessOverlayService.stop(context)
  }

  fun attachBrowserControls(
    webView: WebView,
    loadUrl: (String) -> Unit,
    goBack: () -> Unit,
    goForward: () -> Unit,
    reload: () -> Unit,
  ) {
    browserBridge.attachWebView(webView)
    pendingLoadUrl = loadUrl
    goBackAction = goBack
    goForwardAction = goForward
    reloadAction = reload
  }

  fun onPageStarted(url: String?) {
    val safeUrl = url ?: return
    _uiState.update {
      it.copy(
        isPageLoading = true,
        currentUrl = safeUrl,
        urlInput = formatDisplayUrl(safeUrl),
      )
    }
  }

  fun onPageFinished(url: String?, canBack: Boolean, canForward: Boolean, title: String?) {
    val safeUrl = url ?: _uiState.value.currentUrl
    _uiState.update {
      it.copy(
        isPageLoading = false,
        currentUrl = safeUrl,
        urlInput = formatDisplayUrl(safeUrl),
        canGoBack = canBack,
        canGoForward = canForward,
        pageTitle = title?.takeIf { t -> t.isNotBlank() } ?: "Grandmaster Sight",
      )
    }
    browserBridge.injectContentScript(contentScript)
    sendSettingsToPage(_uiState.value.settings)
  }

  fun updateNavCapabilities(canBack: Boolean, canForward: Boolean, title: String?) {
    _uiState.update {
      it.copy(
        canGoBack = canBack,
        canGoForward = canForward,
        pageTitle = title?.takeIf { t -> t.isNotBlank() } ?: it.pageTitle,
      )
    }
  }

  fun onUrlInputChange(newValue: String) {
    _uiState.update { it.copy(urlInput = newValue) }
  }

  fun submitUrl(rawInput: String) {
    val trimmed = rawInput.trim()
    if (trimmed.isEmpty() || trimmed.equals("Practice Board", ignoreCase = true) || trimmed.equals("Sandbox", ignoreCase = true)) {
      navigateTo(ChessSites.LOCAL_BOARD_URL)
      return
    }
    val target =
      when {
        trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true) -> trimmed
        !trimmed.contains(" ") && trimmed.contains(".") -> "https://$trimmed"
        else -> "https://www.google.com/search?q=${java.net.URLEncoder.encode(trimmed, "UTF-8")}"
      }
    navigateTo(target)
  }

  fun navigateTo(url: String) {
    _uiState.update {
      it.copy(
        currentUrl = url,
        urlInput = formatDisplayUrl(url),
        telemetry = BoardTelemetry(),
      )
    }
    coordinator.stopBrowserAnalysis()
    pendingLoadUrl?.invoke(url)
    viewModelScope.launch {
      repository.saveLastUrl(url)
    }
  }

  fun goBack() {
    goBackAction?.invoke()
  }

  fun goForward() {
    goForwardAction?.invoke()
  }

  fun reloadPage() {
    reloadAction?.invoke()
  }

  fun setControlSheetOpen(open: Boolean) {
    _uiState.update { it.copy(isControlSheetOpen = open) }
  }

  fun updateSettings(transform: (EngineSettings) -> EngineSettings) {
    coordinator.updateSettings(transform)
  }

  fun triggerRescan() {
    browserBridge.injectContentScript(contentScript)
    browserBridge.sendMessageToPage("""{"type":"FORCE_REANALYZE"}""")
  }

  private fun sendSettingsToPage(settings: EngineSettings) {
    browserBridge.sendMessageToPage("""{"type":"SETTINGS_UPDATED","settings":${settings.toJsonString()}}""")
  }

  private fun handlePageMessage(jsonPayload: String) {
    val msg = runCatching { JSONObject(jsonPayload) }.getOrNull() ?: return
    when (msg.optString("type")) {
      "CONTENT_READY" -> {
        sendSettingsToPage(_uiState.value.settings)
      }
      "BOARD_LOST" -> {
        coordinator.stopBrowserAnalysis()
        _uiState.update { it.copy(telemetry = BoardTelemetry()) }
      }
      "BOARD_STATE" -> {
        val stateObj = msg.optJSONObject("state") ?: return
        _uiState.update {
          it.copy(
            telemetry =
              it.telemetry.copy(
                boardDetected = true,
                fen = stateObj.optString("fen", it.telemetry.fen),
                turn = stateObj.optString("turn", "w"),
                flipped = stateObj.optBoolean("flipped", false),
                gameType = stateObj.optString("gameType", "Board"),
                pieceCount = stateObj.optInt("pieceCount", 0),
                detectionMethod = stateObj.optString("detectionMethod", ""),
              )
          )
        }
      }
      "ANALYZE_POSITION" -> {
        val requestId = msg.optInt("requestId", 0)
        val fen = msg.optString("fen", "")
        val turn = msg.optString("turn", "w")
        val flipped = msg.optBoolean("flipped", false)
        val gameType = msg.optString("gameType", "Board")
        val pieceCount = msg.optInt("pieceCount", 0)
        val detectionMethod = msg.optString("detectionMethod", "")
        val depth = msg.optInt("depth", _uiState.value.settings.depth)
        val movetimeSec = msg.optInt("movetimeSec", _uiState.value.settings.movetimeSec)
        val finalMoveOnly = msg.optBoolean("finalMoveOnly", _uiState.value.settings.finalMoveOnly)
        val multiPv = msg.optInt("multiPv", _uiState.value.settings.multiPv)

        _uiState.update {
          it.copy(
            telemetry =
              BoardTelemetry(
                boardDetected = true,
                fen = fen,
                turn = turn,
                flipped = flipped,
                gameType = gameType,
                pieceCount = pieceCount,
                detectionMethod = detectionMethod,
                searching = true,
                currentDepth = 0,
                targetDepth = depth,
                bestmove = null,
                lines = emptyList(),
              )
          )
        }

        val enginePayload =
          JSONObject().apply {
            put("requestId", requestId)
            put("fen", fen)
            put("depth", depth)
            put("movetimeSec", movetimeSec)
            put("finalMoveOnly", finalMoveOnly)
            put("multiPv", multiPv)
          }
        coordinator.requestBrowserAnalysis(
          payloadJson = enginePayload.toString(),
          requestId = requestId,
          onUpdate = ::handleEngineUpdate,
        )
      }
      "STOP_ANALYSIS" -> {
        coordinator.stopBrowserAnalysis()
        _uiState.update { it.copy(telemetry = it.telemetry.copy(searching = false)) }
      }
      "UNTHROTTLED_DELAY" -> {
        val token = msg.optInt("token", 0)
        val ms = msg.optLong("ms", 80L).coerceIn(20L, 2000L)
        viewModelScope.launch {
          delay(ms)
          browserBridge.sendMessageToPage("""{"type":"DELAY_COMPLETE","token":$token}""")
        }
      }
    }
  }

  private fun handleEngineUpdate(jsonPayload: String) {
    val obj = runCatching { JSONObject(jsonPayload) }.getOrNull() ?: return
    val requestId = obj.optInt("requestId", 0)
    val depth = obj.optInt("depth", 0)
    val targetDepth = obj.optInt("targetDepth", _uiState.value.settings.depth)
    val done = obj.optBoolean("done", false)
    val bestmove = obj.optString("bestmove", "").takeIf { it.isNotBlank() && it != "null" }
    val linesArray = obj.optJSONArray("lines") ?: JSONArray()

    val parsedLines = buildList {
      for (i in 0 until linesArray.length()) {
        val item = linesArray.optJSONObject(i) ?: continue
        val pvJson = item.optJSONArray("pv") ?: JSONArray()
        val pv = buildList {
          for (j in 0 until pvJson.length()) {
            add(pvJson.optString(j))
          }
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

    _uiState.update { state ->
      val prev = state.telemetry
      state.copy(
        telemetry =
          prev.copy(
            currentDepth = depth,
            targetDepth = targetDepth,
            searching = !done,
            bestmove = bestmove ?: prev.bestmove,
            lines = if (parsedLines.isNotEmpty() || done) parsedLines else prev.lines,
          )
      )
    }

    val forwardMsg =
      JSONObject().apply {
        put("type", "ENGINE_UPDATE")
        put("requestId", requestId)
        put("depth", depth)
        put("targetDepth", targetDepth)
        put("lines", linesArray)
        put("bestmove", bestmove ?: JSONObject.NULL)
        put("done", done)
      }
    browserBridge.sendMessageToPage(forwardMsg.toString())
  }

  private fun formatDisplayUrl(url: String): String {
    return if (url == ChessSites.LOCAL_BOARD_URL) "Practice Board" else url
  }
}
