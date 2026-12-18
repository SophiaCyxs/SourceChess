package com.example.webview

import android.content.Context
import android.net.Uri
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream

object AssetRequestHandler {
  const val ASSET_HOST = "appassets.androidplatform.net"
  private const val ASSET_PREFIX = "/assets/"

  fun shouldIntercept(url: Uri?): Boolean {
    return url != null && url.scheme == "https" && url.host == ASSET_HOST && url.path?.startsWith(ASSET_PREFIX) == true
  }

  fun handleRequest(context: Context, url: Uri): WebResourceResponse? {
    if (!shouldIntercept(url)) return null
    val rawPath = url.path ?: return null
    val assetPath = rawPath.removePrefix(ASSET_PREFIX).trimStart('/')
    if (assetPath.contains("..")) return null

    return try {
      val inputStream = context.assets.open(assetPath)
      val mimeType = mimeTypeFor(assetPath)
      val headers =
        mapOf(
          "Access-Control-Allow-Origin" to "*",
          "Access-Control-Allow-Methods" to "GET, OPTIONS",
          "Cache-Control" to "no-cache",
        )
      WebResourceResponse(mimeType, if (isTextMime(mimeType)) "UTF-8" else null, 200, "OK", headers, inputStream)
    } catch (_: Exception) {
      WebResourceResponse(
        "text/plain",
        "UTF-8",
        404,
        "Not Found",
        mapOf("Access-Control-Allow-Origin" to "*"),
        ByteArrayInputStream(ByteArray(0)),
      )
    }
  }

  private fun mimeTypeFor(path: String): String =
    when {
      path.endsWith(".wasm", ignoreCase = true) -> "application/wasm"
      path.endsWith(".js", ignoreCase = true) -> "application/javascript"
      path.endsWith(".html", ignoreCase = true) -> "text/html"
      path.endsWith(".css", ignoreCase = true) -> "text/css"
      path.endsWith(".png", ignoreCase = true) -> "image/png"
      path.endsWith(".svg", ignoreCase = true) -> "image/svg+xml"
      path.endsWith(".json", ignoreCase = true) -> "application/json"
      else -> "application/octet-stream"
    }

  private fun isTextMime(mime: String): Boolean =
    mime.startsWith("text/") || mime == "application/javascript" || mime == "application/json"
}
