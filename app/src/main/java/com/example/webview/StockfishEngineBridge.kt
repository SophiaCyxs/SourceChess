package com.example.webview

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import org.json.JSONObject

class StockfishEngineBridge(
  context: Context,
  private val onStatusChanged: (ready: Boolean, error: String?) -> Unit,
  private val onEngineUpdate: (jsonPayload: String) -> Unit,
) {
  private val appContext = context.applicationContext
  private var webView: WebView = WebView(appContext)
  private var isDestroyed = false

  init {
    setupEngineWebView(webView)
  }

  @SuppressLint("SetJavaScriptEnabled")
  private fun setupEngineWebView(target: WebView) {
    target.settings.apply {
      javaScriptEnabled = true
      domStorageEnabled = true
      allowFileAccess = false
      allowContentAccess = false
      mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        safeBrowsingEnabled = false
      }
    }
    target.webChromeClient =
      object : WebChromeClient() {
        override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
          if (consoleMessage?.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
            onStatusChanged(false, consoleMessage.message())
          }
          return true
        }
      }
    target.webViewClient =
      object : WebViewClient() {
        override fun shouldInterceptRequest(
          view: WebView?,
          request: WebResourceRequest?,
        ): WebResourceResponse? {
          val uri = request?.url ?: return null
          return if (AssetRequestHandler.shouldIntercept(uri)) {
            AssetRequestHandler.handleRequest(appContext, uri)
          } else {
            super.shouldInterceptRequest(view, request)
          }
        }

        override fun onRenderProcessGone(
          view: WebView?,
          detail: RenderProcessGoneDetail?,
        ): Boolean {
          if (isDestroyed) return true
          onStatusChanged(false, "Restarting Stockfish 19 engine…")
          view?.destroy()
          val fresh = WebView(appContext)
          webView = fresh
          setupEngineWebView(fresh)
          return true
        }
      }
    target.addJavascriptInterface(JsInterface(), "EngineBridge")
    target.loadUrl("https://${AssetRequestHandler.ASSET_HOST}/assets/engine_host.html")
  }

  fun startAnalysis(payloadJson: String) {
    if (isDestroyed) return
    val quoted = JSONObject.quote(payloadJson)
    webView.post {
      if (!isDestroyed) {
        webView.evaluateJavascript("window.__sf19StartAnalysis && window.__sf19StartAnalysis($quoted);", null)
      }
    }
  }

  fun stopAnalysis() {
    if (isDestroyed) return
    webView.post {
      if (!isDestroyed) {
        webView.evaluateJavascript("window.__sf19StopAnalysis && window.__sf19StopAnalysis();", null)
      }
    }
  }

  fun destroy() {
    isDestroyed = true
    webView.post {
      webView.stopLoading()
      webView.destroy()
    }
  }

  private inner class JsInterface {
    @JavascriptInterface
    fun onEngineStatus(ready: Boolean, error: String?) {
      onStatusChanged(ready, error?.takeIf { it.isNotBlank() })
    }

    @JavascriptInterface
    fun onEngineUpdate(jsonPayload: String) {
      onEngineUpdate(jsonPayload)
    }
  }
}
