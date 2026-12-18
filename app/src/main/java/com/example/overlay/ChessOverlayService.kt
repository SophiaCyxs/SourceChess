package com.example.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class ChessOverlayService : Service() {

  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private lateinit var coordinator: OverlayEngineCoordinator
  private lateinit var windowManager: WindowManager

  private var boardView: OverlayBoardView? = null
  private var boardParams: WindowManager.LayoutParams? = null
  private var hudView: OverlayHudView? = null
  private var hudParams: WindowManager.LayoutParams? = null

  private var lastLockedFlag: Boolean? = null
  private var lastX = -1
  private var lastY = -1
  private var lastSize = -1

  override fun onCreate() {
    super.onCreate()
    coordinator = OverlayEngineCoordinator.getInstance(this)
    windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
    createNotificationChannel()
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    if (intent?.action == ACTION_STOP) {
      coordinator.stopOverlaySession()
      stopSelf()
      return START_NOT_STICKY
    }

    if (!Settings.canDrawOverlays(this)) {
      stopSelf()
      return START_NOT_STICKY
    }

    val notification = buildNotification()
    val fgsType =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
      } else {
        0
      }
    ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)

    val dm = resources.displayMetrics
    val initialFen = intent?.getStringExtra(EXTRA_INITIAL_FEN)
    coordinator.startOverlaySession(
      initialFen = initialFen,
      screenWidthPx = dm.widthPixels,
      screenHeightPx = dm.heightPixels,
    )

    ensureOverlayViewsAttached()
    observeState()
    return START_STICKY
  }

  private fun observeState() {
    serviceScope.launch {
      combine(coordinator.overlayState, coordinator.settings) { overlayState, settings ->
        overlayState to settings
      }.collect { (overlayState, settings) ->
        if (!overlayState.isRunning) {
          stopSelf()
          return@collect
        }

        boardView?.updateState(overlayState, settings)
        hudView?.updateState(overlayState, settings)

        val bp = boardParams
        val bv = boardView
        if (bp != null && bv != null) {
          val targetFlags =
            if (overlayState.isLocked) {
              WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
            } else {
              WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
            }
          val changed =
            lastLockedFlag != overlayState.isLocked ||
              lastX != overlayState.boardLeftPx ||
              lastY != overlayState.boardTopPx ||
              lastSize != overlayState.boardSizePx

          if (changed) {
            lastLockedFlag = overlayState.isLocked
            lastX = overlayState.boardLeftPx
            lastY = overlayState.boardTopPx
            lastSize = overlayState.boardSizePx
            bp.flags = targetFlags
            bp.x = overlayState.boardLeftPx
            bp.y = overlayState.boardTopPx
            bp.width = overlayState.boardSizePx
            bp.height = overlayState.boardSizePx
            runCatching { windowManager.updateViewLayout(bv, bp) }
          }
        }
      }
    }
  }

  private fun ensureOverlayViewsAttached() {
    val overlayType =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
      } else {
        @Suppress("DEPRECATION")
        WindowManager.LayoutParams.TYPE_PHONE
      }

    val dm = resources.displayMetrics
    val current = coordinator.overlayState.value

    if (boardView == null) {
      val bv =
        OverlayBoardView(
          context = this,
          onDragMove = { dx, dy ->
            val st = coordinator.overlayState.value
            val maxX = (dm.widthPixels - st.boardSizePx / 3).coerceAtLeast(0)
            val maxY = (dm.heightPixels - st.boardSizePx / 3).coerceAtLeast(0)
            coordinator.updateBoardBounds(
              left = (st.boardLeftPx + dx).coerceIn(-st.boardSizePx / 3, maxX),
              top = (st.boardTopPx + dy).coerceIn(0, maxY),
              size = st.boardSizePx,
            )
          },
          onResizeDelta = { delta ->
            val st = coordinator.overlayState.value
            val maxSquare = minOf(dm.widthPixels, dm.heightPixels)
            coordinator.updateBoardBounds(
              left = st.boardLeftPx,
              top = st.boardTopPx,
              size = (st.boardSizePx + delta).coerceIn(280, maxSquare),
            )
          },
        )
      val params =
        WindowManager.LayoutParams(
          current.boardSizePx,
          current.boardSizePx,
          overlayType,
          WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
          PixelFormat.TRANSLUCENT,
        ).apply {
          gravity = Gravity.TOP or Gravity.START
          x = current.boardLeftPx
          y = current.boardTopPx
        }
      boardView = bv
      boardParams = params
      windowManager.addView(bv, params)
    }

    if (hudView == null) {
      val hv =
        OverlayHudView(
          context = this,
          onDragBy = { dx, dy ->
            val hp = hudParams ?: return@OverlayHudView
            val v = hudView ?: return@OverlayHudView
            hp.x = (hp.x + dx).coerceIn(0, (dm.widthPixels - 120).coerceAtLeast(0))
            hp.y = (hp.y + dy).coerceIn(0, (dm.heightPixels - 120).coerceAtLeast(0))
            runCatching { windowManager.updateViewLayout(v, hp) }
          },
          onToggleExpand = { coordinator.toggleHudExpanded() },
          onToggleLock = { coordinator.toggleOverlayLocked() },
          onToggleFlip = { coordinator.toggleOverlayFlipped() },
          onSquareTap = { r, c -> coordinator.onOverlaySquareTap(r, c) },
          onPlayMove = { uci -> coordinator.playOverlayUciMove(uci) },
          onUndo = { coordinator.undoOverlayMove() },
          onReset = { coordinator.resetOverlayBoard() },
          onCloseOverlay = {
            coordinator.stopOverlaySession()
            stopSelf()
          },
        )
      val params =
        WindowManager.LayoutParams(
          WindowManager.LayoutParams.WRAP_CONTENT,
          WindowManager.LayoutParams.WRAP_CONTENT,
          overlayType,
          WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
          PixelFormat.TRANSLUCENT,
        ).apply {
          gravity = Gravity.TOP or Gravity.START
          x = (dm.widthPixels * 0.04f).toInt()
          y = (dm.heightPixels * 0.62f).toInt()
        }
      hudView = hv
      hudParams = params
      windowManager.addView(hv, params)
    }
  }

  private fun createNotificationChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val channel =
        NotificationChannel(
          CHANNEL_ID,
          "Chess Hint Overlay",
          NotificationManager.IMPORTANCE_LOW,
        ).apply {
          description = "Keeps Stockfish 19 floating arrow hints active over other apps"
        }
      val nm = getSystemService(NotificationManager::class.java)
      nm.createNotificationChannel(channel)
    }
  }

  private fun buildNotification(): Notification {
    val openIntent =
      PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java).apply {
          flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
      )

    val stopIntent =
      PendingIntent.getService(
        this,
        1,
        Intent(this, ChessOverlayService::class.java).apply { action = ACTION_STOP },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
      )

    return NotificationCompat.Builder(this, CHANNEL_ID)
      .setSmallIcon(R.mipmap.ic_launcher)
      .setContentTitle("Grandmaster Sight Overlay")
      .setContentText("Stockfish 19 arrow hints active over screen")
      .setOngoing(true)
      .setPriority(NotificationCompat.PRIORITY_LOW)
      .setContentIntent(openIntent)
      .addAction(0, "Stop", stopIntent)
      .build()
  }

  override fun onDestroy() {
    serviceScope.cancel()
    boardView?.let { runCatching { windowManager.removeView(it) } }
    hudView?.let { runCatching { windowManager.removeView(it) } }
    boardView = null
    hudView = null
    super.onDestroy()
  }

  override fun onBind(intent: Intent?): IBinder? = null

  companion object {
    private const val CHANNEL_ID = "sf19_overlay_channel"
    private const val NOTIFICATION_ID = 1901
    const val ACTION_STOP = "com.example.overlay.ACTION_STOP"
    const val EXTRA_INITIAL_FEN = "extra_initial_fen"

    fun start(context: Context, initialFen: String? = null) {
      val intent =
        Intent(context, ChessOverlayService::class.java).apply {
          if (!initialFen.isNullOrBlank()) putExtra(EXTRA_INITIAL_FEN, initialFen)
        }
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        context.startForegroundService(intent)
      } else {
        context.startService(intent)
      }
    }

    fun stop(context: Context) {
      context.stopService(Intent(context, ChessOverlayService::class.java))
    }
  }
}
