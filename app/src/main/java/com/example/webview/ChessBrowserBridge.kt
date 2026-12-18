package com.example.webview

import android.webkit.JavascriptInterface
import android.webkit.WebView
import org.json.JSONObject
import java.lang.ref.WeakReference

class ChessBrowserBridge(
  private val onMessageFromPage: (jsonPayload: String) -> Unit,
) {
  private var webViewRef: WeakReference<WebView>? = null

  fun attachWebView(webView: WebView) {
    webViewRef = WeakReference(webView)
  }

  fun sendMessageToPage(jsonPayload: String) {
    val wv = webViewRef?.get() ?: return
    val quoted = JSONObject.quote(jsonPayload)
    wv.post {
      wv.evaluateJavascript("window.__sf19ReceiveHostMessage && window.__sf19ReceiveHostMessage($quoted);", null)
    }
  }

  fun injectContentScript(scriptContent: String) {
    val wv = webViewRef?.get() ?: return
    wv.post {
      wv.evaluateJavascript(scriptContent, null)
    }
  }

  @JavascriptInterface
  fun postMessage(jsonPayload: String) {
    onMessageFromPage(jsonPayload)
  }
}
