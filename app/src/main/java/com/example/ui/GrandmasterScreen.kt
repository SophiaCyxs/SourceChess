package com.example.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.model.ChessSites
import com.example.ui.components.EngineControlsContent
import com.example.ui.components.TelemetryStrip
import com.example.ui.theme.EmberAmber
import com.example.ui.theme.EmberOrange
import com.example.ui.theme.EmeraldBest
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceHigh
import com.example.ui.theme.SliderTrackOff
import com.example.ui.theme.StoneDim
import com.example.ui.theme.StoneMuted
import com.example.ui.theme.StonePrimary
import com.example.webview.AssetRequestHandler

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GrandmasterScreen(
  viewModel: GrandmasterViewModel,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val focusManager = LocalFocusManager.current
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current

  DisposableEffect(lifecycleOwner, context) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        viewModel.refreshOverlayPermission(context)
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  val overlayPermissionLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.StartActivityForResult(),
    ) {
      viewModel.refreshOverlayPermission(context)
      if (Settings.canDrawOverlays(context)) {
        viewModel.startOverlay(context)
      }
    }

  val notificationPermissionLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.RequestPermission(),
    ) {
      if (Settings.canDrawOverlays(context)) {
        viewModel.startOverlay(context)
      }
    }

  val handleToggleOverlay = {
    if (uiState.overlayRunning) {
      viewModel.stopOverlay(context)
    } else if (!Settings.canDrawOverlays(context)) {
      val intent =
        Intent(
          Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
          Uri.parse("package:${context.packageName}"),
        )
      overlayPermissionLauncher.launch(intent)
    } else if (
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
      ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    ) {
      notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    } else {
      viewModel.startOverlay(context)
    }
  }

  BackHandler(enabled = uiState.isControlSheetOpen || uiState.canGoBack) {
    if (uiState.isControlSheetOpen) {
      viewModel.setControlSheetOpen(false)
    } else if (uiState.canGoBack) {
      viewModel.goBack()
    }
  }

  val browserWebView = remember {
    createConfiguredWebView(
      context = context,
      viewModel = viewModel,
    )
  }

  DisposableEffect(browserWebView) {
    onDispose {
      browserWebView.stopLoading()
      browserWebView.destroy()
    }
  }

  BoxWithConstraints(
    modifier = Modifier
      .fillMaxSize()
      .background(
        Brush.radialGradient(
          colors = listOf(
            EmberOrange.copy(alpha = 0.14f),
            ObsidianBg,
          ),
        )
      ),
  ) {
    val isExpandedLayout = maxWidth >= 840.dp

    Column(modifier = Modifier.fillMaxSize()) {
      // Top Obsidian Brand + Browser Bar
      Surface(
        color = ObsidianSurface.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, ObsidianBorder),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          // Brand Row + Master Switch
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
              modifier = Modifier.weight(1f),
            ) {
              Image(
                painter = painterResource(id = R.drawable.ic_launcher_art_1797603660832),
                contentDescription = stringResource(R.string.cd_brand_logo),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                  .size(34.dp)
                  .clip(RoundedCornerShape(8.dp)),
              )
              Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                  text = stringResource(R.string.app_name),
                  style = MaterialTheme.typography.titleMedium,
                  color = StonePrimary,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  text = stringResource(R.string.brand_subtitle),
                  style = MaterialTheme.typography.labelSmall,
                  color = StoneMuted,
                )
              }
            }

            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Surface(
                onClick = handleToggleOverlay,
                shape = RoundedCornerShape(999.dp),
                color = if (uiState.overlayRunning) EmeraldBest.copy(alpha = 0.2f) else ObsidianSurfaceHigh,
                border = BorderStroke(
                  1.dp,
                  if (uiState.overlayRunning) EmeraldBest else ObsidianBorder,
                ),
                modifier = Modifier.testTag("header_overlay_button"),
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(5.dp),
                  modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.Layers,
                    contentDescription = stringResource(R.string.cd_toggle_overlay),
                    tint = if (uiState.overlayRunning) EmeraldBest else EmberAmber,
                    modifier = Modifier.size(16.dp),
                  )
                  Text(
                    text = if (uiState.overlayRunning) "Overlay On" else "Overlay",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = if (uiState.overlayRunning) EmeraldBest else StonePrimary,
                  )
                }
              }

              Switch(
                checked = uiState.settings.enabled,
                onCheckedChange = { checked ->
                  viewModel.updateSettings { it.copy(enabled = checked) }
                },
                colors = SwitchDefaults.colors(
                  checkedThumbColor = StonePrimary,
                  checkedTrackColor = EmberAmber,
                  uncheckedThumbColor = StoneMuted,
                  uncheckedTrackColor = SliderTrackOff,
                  uncheckedBorderColor = Color.Transparent,
                ),
                modifier = Modifier.testTag("master_enable_switch"),
              )
            }
          }

          // Browser Navigation + URL Address Field
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
          ) {
            IconButton(
              onClick = { viewModel.goBack() },
              enabled = uiState.canGoBack,
              modifier = Modifier.testTag("nav_back_button"),
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = stringResource(R.string.cd_back),
                tint = if (uiState.canGoBack) StonePrimary else StoneDim,
                modifier = Modifier.size(20.dp),
              )
            }

            IconButton(
              onClick = { viewModel.goForward() },
              enabled = uiState.canGoForward,
              modifier = Modifier.testTag("nav_forward_button"),
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = stringResource(R.string.cd_forward),
                tint = if (uiState.canGoForward) StonePrimary else StoneDim,
                modifier = Modifier.size(20.dp),
              )
            }

            Surface(
              shape = RoundedCornerShape(10.dp),
              color = ObsidianBg,
              border = BorderStroke(1.dp, ObsidianBorder),
              modifier = Modifier
                .weight(1f)
                .height(42.dp),
            ) {
              Row(
                modifier = Modifier
                  .fillMaxSize()
                  .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Language,
                  contentDescription = null,
                  tint = StoneDim,
                  modifier = Modifier.size(16.dp),
                )
                BasicTextField(
                  value = uiState.urlInput,
                  onValueChange = viewModel::onUrlInputChange,
                  singleLine = true,
                  textStyle = MaterialTheme.typography.bodySmall.copy(color = StonePrimary),
                  cursorBrush = SolidColor(EmberAmber),
                  keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Go,
                  ),
                  keyboardActions = KeyboardActions(
                    onGo = {
                      focusManager.clearFocus()
                      viewModel.submitUrl(uiState.urlInput)
                    },
                  ),
                  modifier = Modifier
                    .weight(1f)
                    .testTag("url_input"),
                  decorationBox = { innerTextField ->
                    if (uiState.urlInput.isEmpty()) {
                      Text(
                        text = stringResource(R.string.url_placeholder),
                        style = MaterialTheme.typography.bodySmall,
                        color = StoneDim,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                    }
                    innerTextField()
                  },
                )
              }
            }

            IconButton(
              onClick = { viewModel.reloadPage() },
              modifier = Modifier.testTag("reload_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = stringResource(R.string.cd_reload),
                tint = StonePrimary,
                modifier = Modifier.size(20.dp),
              )
            }
          }

          // Quick Site Switcher Chips
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            ChessSites.presets.forEach { preset ->
              val isActive =
                if (preset.url == ChessSites.LOCAL_BOARD_URL) {
                  uiState.currentUrl == ChessSites.LOCAL_BOARD_URL
                } else {
                  uiState.currentUrl.contains(
                    preset.url.removePrefix("https://www.").substringBefore("/"),
                    ignoreCase = true,
                  )
                }
              Surface(
                onClick = {
                  focusManager.clearFocus()
                  viewModel.navigateTo(preset.url)
                },
                shape = RoundedCornerShape(999.dp),
                color = if (isActive) EmberAmber.copy(alpha = 0.18f) else ObsidianSurfaceHigh,
                border = BorderStroke(
                  1.dp,
                  if (isActive) EmberAmber.copy(alpha = 0.65f) else ObsidianBorder,
                ),
                modifier = Modifier.testTag("preset_${preset.id}"),
              ) {
                Text(
                  text = preset.label,
                  style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                  color = if (isActive) EmberAmber else StoneMuted,
                  modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                )
              }
            }
          }
        }
      }

      if (uiState.isPageLoading) {
        LinearProgressIndicator(
          color = EmberAmber,
          trackColor = ObsidianSurface,
          modifier = Modifier
            .fillMaxWidth()
            .height(2.dp),
        )
      }

      // Main Split / Single Body
      Row(
        modifier = Modifier
          .weight(1f)
          .fillMaxWidth(),
      ) {
        // Primary Chess Browser WebView
        Box(
          modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .background(ObsidianBg),
        ) {
          AndroidView(
            factory = { browserWebView },
            modifier = Modifier.fillMaxSize(),
          )
        }

        // Expanded Supporting Pane for Tablets/Foldables
        if (isExpandedLayout) {
          VerticalDivider(color = ObsidianBorder)
          Surface(
            color = ObsidianBg,
            modifier = Modifier
              .width(360.dp)
              .fillMaxHeight(),
          ) {
            EngineControlsContent(
              settings = uiState.settings,
              telemetry = uiState.telemetry,
              engineReady = uiState.engineReady,
              engineError = uiState.engineError,
              overlayRunning = uiState.overlayRunning,
              hasOverlayPermission = uiState.hasOverlayPermission,
              onToggleOverlay = handleToggleOverlay,
              onUpdateSettings = viewModel::updateSettings,
              onRescan = viewModel::triggerRescan,
            )
          }
        }
      }

      // Compact/Medium Docked Bottom Telemetry Strip
      if (!isExpandedLayout) {
        TelemetryStrip(
          settings = uiState.settings,
          telemetry = uiState.telemetry,
          engineReady = uiState.engineReady,
          engineError = uiState.engineError,
          showControlsButton = true,
          onRescan = viewModel::triggerRescan,
          onOpenControls = { viewModel.setControlSheetOpen(true) },
        )
      }
    }

    // Modal Bottom Sheet for Engine Settings on Compact/Medium Devices
    if (!isExpandedLayout && uiState.isControlSheetOpen) {
      val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
      ModalBottomSheet(
        onDismissRequest = { viewModel.setControlSheetOpen(false) },
        sheetState = sheetState,
        containerColor = ObsidianBg,
        contentColor = StonePrimary,
        dragHandle = null,
      ) {
        Column(modifier = Modifier.fillMaxWidth()) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column {
              Text(
                text = "Stockfish 19 Controls",
                style = MaterialTheme.typography.titleMedium,
                color = StonePrimary,
              )
              Text(
                text = "Engine parameters, arrows & automation",
                style = MaterialTheme.typography.labelSmall,
                color = StoneMuted,
              )
            }
            IconButton(
              onClick = { viewModel.setControlSheetOpen(false) },
              modifier = Modifier.testTag("close_controls_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = stringResource(R.string.cd_close_controls),
                tint = StoneMuted,
              )
            }
          }
          HorizontalDivider(color = ObsidianBorder)
          EngineControlsContent(
            settings = uiState.settings,
            telemetry = uiState.telemetry,
            engineReady = uiState.engineReady,
            engineError = uiState.engineError,
            overlayRunning = uiState.overlayRunning,
            hasOverlayPermission = uiState.hasOverlayPermission,
            onToggleOverlay = handleToggleOverlay,
            onUpdateSettings = viewModel::updateSettings,
            onRescan = viewModel::triggerRescan,
          )
        }
      }
    }
  }
}

@SuppressLint("SetJavaScriptEnabled")
private fun createConfiguredWebView(
  context: android.content.Context,
  viewModel: GrandmasterViewModel,
): WebView {
  val appContext = context.applicationContext
  val webView =
    WebView(context).apply {
      layoutParams =
        ViewGroup.LayoutParams(
          ViewGroup.LayoutParams.MATCH_PARENT,
          ViewGroup.LayoutParams.MATCH_PARENT,
        )
      setBackgroundColor(android.graphics.Color.parseColor("#090707"))
    }

  val cookieManager = CookieManager.getInstance()
  cookieManager.setAcceptCookie(true)
  cookieManager.setAcceptThirdPartyCookies(webView, true)

  webView.settings.apply {
    javaScriptEnabled = true
    domStorageEnabled = true
    databaseEnabled = true
    loadWithOverviewMode = true
    useWideViewPort = true
    builtInZoomControls = true
    displayZoomControls = false
    setSupportZoom(true)
    mediaPlaybackRequiresUserGesture = false
    mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
    // Remove '; wv' token so chess websites treat it as standard mobile Chrome
    userAgentString = userAgentString.replace("; wv", "")
  }

  webView.webChromeClient =
    object : WebChromeClient() {
      override fun onReceivedTitle(view: WebView?, title: String?) {
        super.onReceivedTitle(view, title)
        viewModel.updateNavCapabilities(
          canBack = view?.canGoBack() ?: false,
          canForward = view?.canGoForward() ?: false,
          title = title,
        )
      }
    }

  webView.webViewClient =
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

      override fun shouldOverrideUrlLoading(
        view: WebView?,
        request: WebResourceRequest?,
      ): Boolean {
        val scheme = request?.url?.scheme?.lowercase() ?: return false
        return scheme != "http" && scheme != "https"
      }

      override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
        super.onPageStarted(view, url, favicon)
        viewModel.onPageStarted(url)
      }

      override fun onPageFinished(view: WebView?, url: String?) {
        super.onPageFinished(view, url)
        viewModel.onPageFinished(
          url = url,
          canBack = view?.canGoBack() ?: false,
          canForward = view?.canGoForward() ?: false,
          title = view?.title,
        )
      }
    }

  webView.addJavascriptInterface(viewModel.browserBridge, "GrandmasterBridge")

  viewModel.attachBrowserControls(
    webView = webView,
    loadUrl = { url -> webView.loadUrl(url) },
    goBack = { if (webView.canGoBack()) webView.goBack() },
    goForward = { if (webView.canGoForward()) webView.goForward() },
    reload = { webView.reload() },
  )

  webView.loadUrl(viewModel.uiState.value.currentUrl)
  return webView
}
