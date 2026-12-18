package com.example.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import com.example.model.EngineLine
import com.example.model.EngineSettings
import com.example.model.OverlayChessRules
import com.example.model.OverlayState
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sign

@SuppressLint("ViewConstructor")
class OverlayBoardView(
  context: Context,
  private val onDragMove: (dx: Int, dy: Int) -> Unit,
  private val onResizeDelta: (delta: Int) -> Unit,
) : View(context) {

  private var state: OverlayState = OverlayState()
  private var settings: EngineSettings = EngineSettings()

  private val density = resources.displayMetrics.density
  private val handleTouchSizePx = 52f * density

  private var dragMode = DragMode.NONE
  private var lastRawX = 0f
  private var lastRawY = 0f

  private enum class DragMode { NONE, MOVE, RESIZE }

  private val gridBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = Color.argb(46, 245, 158, 11)
    style = Paint.Style.FILL
  }

  private val gridLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = Color.argb(135, 245, 158, 11)
    style = Paint.Style.STROKE
    strokeWidth = 1.2f * density
  }

  private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = Color.argb(230, 245, 158, 11)
    style = Paint.Style.STROKE
    strokeWidth = 2.5f * density
  }

  private val cornerTickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = Color.argb(150, 245, 158, 11)
    style = Paint.Style.STROKE
    strokeWidth = 2.2f * density
    strokeCap = Paint.Cap.ROUND
  }

  private val handleFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = Color.argb(235, 245, 158, 11)
    style = Paint.Style.FILL
  }

  private val handleIconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = Color.parseColor("#1C1917")
    style = Paint.Style.STROKE
    strokeWidth = 2f * density
    strokeCap = Paint.Cap.ROUND
  }

  private val bannerBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = Color.argb(220, 9, 7, 7)
    style = Paint.Style.FILL
  }

  private val bannerTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = Color.parseColor("#FAFAF9")
    textSize = 11.5f * density
    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    textAlign = Paint.Align.CENTER
  }

  private val coordTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = Color.argb(215, 250, 250, 249)
    textSize = 10f * density
    typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
  }

  private val arrowFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.FILL
    setShadowLayer(4f * density, 0f, 2f * density, Color.argb(140, 0, 0, 0))
  }

  private val arrowStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    strokeWidth = 2f * density
    strokeJoin = Paint.Join.ROUND
  }

  private val badgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = Color.argb(240, 15, 23, 42)
    style = Paint.Style.FILL
    setShadowLayer(3f * density, 0f, 1.5f * density, Color.argb(150, 0, 0, 0))
  }

  private val badgeStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    strokeWidth = 1.4f * density
  }

  private val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = Color.parseColor("#F8FAFC")
    textSize = 11f * density
    typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    textAlign = Paint.Align.CENTER
  }

  fun updateState(newState: OverlayState, newSettings: EngineSettings) {
    state = newState
    settings = newSettings
    invalidate()
  }

  @SuppressLint("ClickableViewAccessibility")
  override fun onTouchEvent(event: MotionEvent): Boolean {
    if (state.isLocked) return false

    when (event.actionMasked) {
      MotionEvent.ACTION_DOWN -> {
        lastRawX = event.rawX
        lastRawY = event.rawY
        val inResizeCorner =
          event.x >= width - handleTouchSizePx && event.y >= height - handleTouchSizePx
        dragMode = if (inResizeCorner) DragMode.RESIZE else DragMode.MOVE
        return true
      }
      MotionEvent.ACTION_MOVE -> {
        val dx = (event.rawX - lastRawX).roundToInt()
        val dy = (event.rawY - lastRawY).roundToInt()
        if (dx != 0 || dy != 0) {
          lastRawX = event.rawX
          lastRawY = event.rawY
          when (dragMode) {
            DragMode.MOVE -> onDragMove(dx, dy)
            DragMode.RESIZE -> {
              val delta = if (abs(dx) > abs(dy)) dx else dy
              onResizeDelta(delta)
            }
            DragMode.NONE -> Unit
          }
        }
        return true
      }
      MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
        dragMode = DragMode.NONE
        return true
      }
    }
    return super.onTouchEvent(event)
  }

  override fun onDraw(canvas: Canvas) {
    super.onDraw(canvas)
    val w = width.toFloat()
    val h = height.toFloat()
    if (w < 40f || h < 40f) return

    if (!state.isLocked) {
      drawCalibrationGrid(canvas, w, h)
    } else {
      drawCornerTicks(canvas, w, h)
    }

    if (settings.enabled && state.lines.isNotEmpty()) {
      drawArrows(canvas, w, h)
    }
  }

  private fun drawCalibrationGrid(canvas: Canvas, w: Float, h: Float) {
    canvas.drawRect(0f, 0f, w, h, gridBgPaint)
    val sqW = w / 8f
    val sqH = h / 8f
    for (i in 1 until 8) {
      canvas.drawLine(i * sqW, 0f, i * sqW, h, gridLinePaint)
      canvas.drawLine(0f, i * sqH, w, i * sqH, gridLinePaint)
    }
    canvas.drawRect(1.5f * density, 1.5f * density, w - 1.5f * density, h - 1.5f * density, borderPaint)

    val bottomLeftLabel = if (state.isFlipped) "h8" else "a1"
    val topRightLabel = if (state.isFlipped) "a1" else "h8"
    canvas.drawText(bottomLeftLabel, 6f * density, h - 6f * density, coordTextPaint)
    val trWidth = coordTextPaint.measureText(topRightLabel)
    canvas.drawText(topRightLabel, w - trWidth - 6f * density, 14f * density, coordTextPaint)

    val bannerW = minOf(w * 0.86f, 250f * density)
    val bannerH = 26f * density
    val bLeft = (w - bannerW) / 2f
    val bTop = 8f * density
    canvas.drawRoundRect(
      RectF(bLeft, bTop, bLeft + bannerW, bTop + bannerH),
      8f * density,
      8f * density,
      bannerBgPaint,
    )
    canvas.drawText("Drag to align · Corner to resize", w / 2f, bTop + 17.5f * density, bannerTextPaint)

    // Bottom-right resize handle
    val handleSize = 28f * density
    val hRect = RectF(w - handleSize - 4f * density, h - handleSize - 4f * density, w - 4f * density, h - 4f * density)
    canvas.drawRoundRect(hRect, 6f * density, 6f * density, handleFillPaint)
    canvas.drawLine(hRect.left + 8f * density, hRect.bottom - 8f * density, hRect.right - 7f * density, hRect.top + 7f * density, handleIconPaint)
    canvas.drawLine(hRect.left + 15f * density, hRect.bottom - 7f * density, hRect.right - 7f * density, hRect.top + 15f * density, handleIconPaint)
  }

  private fun drawCornerTicks(canvas: Canvas, w: Float, h: Float) {
    val len = 14f * density
    val pad = 2f * density
    // Top-left
    canvas.drawLine(pad, pad, pad + len, pad, cornerTickPaint)
    canvas.drawLine(pad, pad, pad, pad + len, cornerTickPaint)
    // Top-right
    canvas.drawLine(w - pad - len, pad, w - pad, pad, cornerTickPaint)
    canvas.drawLine(w - pad, pad, w - pad, pad + len, cornerTickPaint)
    // Bottom-left
    canvas.drawLine(pad, h - pad, pad + len, h - pad, cornerTickPaint)
    canvas.drawLine(pad, h - pad - len, pad, h - pad, cornerTickPaint)
    // Bottom-right
    canvas.drawLine(w - pad - len, h - pad, w - pad, h - pad, cornerTickPaint)
    canvas.drawLine(w - pad, h - pad - len, w - pad, h - pad, cornerTickPaint)
  }

  private fun drawArrows(canvas: Canvas, w: Float, h: Float) {
    val palette =
      listOf(
        Color.parseColor("#10B981") to Color.parseColor("#064E3B"),
        Color.parseColor("#38BDF8") to Color.parseColor("#0C4A6E"),
        Color.parseColor("#F59E0B") to Color.parseColor("#78350F"),
      )

    val linesToDraw = state.lines.take(settings.multiPv)
    val unitScale = w / 800f

    for (i in linesToDraw.indices.reversed()) {
      val line = linesToDraw[i]
      val squares = OverlayChessRules.parseSquaresFromUci(line.uciMove) ?: continue
      val fromPos = squareCenter(squares.first.first, squares.first.second, state.isFlipped)
      val toPos = squareCenter(squares.second.first, squares.second.second, state.isFlipped)

      val path = buildArrowPath(fromPos, toPos, i, unitScale) ?: continue
      val (fillRgb, strokeRgb) = palette.getOrElse(i) { palette[2] }
      val alphaFactor =
        if (i == 0) settings.arrowOpacity else (settings.arrowOpacity - i * 0.18f).coerceAtLeast(0.38f)
      val alphaInt = (alphaFactor * 255).roundToInt().coerceIn(40, 255)

      arrowFillPaint.color = Color.argb(alphaInt, Color.red(fillRgb), Color.green(fillRgb), Color.blue(fillRgb))
      arrowStrokePaint.color = Color.argb(alphaInt, Color.red(strokeRgb), Color.green(strokeRgb), Color.blue(strokeRgb))

      canvas.drawPath(path, arrowFillPaint)
      canvas.drawPath(path, arrowStrokePaint)

      if (settings.showEvalBadge && i == 0) {
        drawEvalBadge(canvas, line, toPos, fillRgb, w, h)
      }
    }
  }

  private fun drawEvalBadge(
    canvas: Canvas,
    line: EngineLine,
    toPos: GridPos,
    borderRgb: Int,
    w: Float,
    h: Float,
  ) {
    val label = line.formattedScore()
    val badgeW = maxOf(44f * density, badgeTextPaint.measureText(label) + 14f * density)
    val badgeH = 20f * density
    val cx = ((toPos.col * (w / 8f)) + (w / 8f) * 0.72f).coerceIn(badgeW / 2f + 4f, w - badgeW / 2f - 4f)
    val cy = ((toPos.row * (h / 8f)) + (h / 8f) * 0.20f).coerceIn(badgeH / 2f + 4f, h - badgeH / 2f - 4f)

    val rect = RectF(cx - badgeW / 2f, cy - badgeH / 2f, cx + badgeW / 2f, cy + badgeH / 2f)
    badgeStrokePaint.color = borderRgb
    canvas.drawRoundRect(rect, 5f * density, 5f * density, badgeBgPaint)
    canvas.drawRoundRect(rect, 5f * density, 5f * density, badgeStrokePaint)

    val textY = cy - (badgeTextPaint.descent() + badgeTextPaint.ascent()) / 2f
    canvas.drawText(label, cx, textY, badgeTextPaint)
  }

  private data class GridPos(val col: Int, val row: Int, val x800: Float, val y800: Float)

  private fun squareCenter(boardRow: Int, boardCol: Int, flipped: Boolean): GridPos {
    val col = if (flipped) 7 - boardCol else boardCol
    val row = if (flipped) 7 - boardRow else boardRow
    return GridPos(col = col, row = row, x800 = col * 100f + 50f, y800 = row * 100f + 50f)
  }

  private fun buildArrowPath(
    fromPos: GridPos,
    toPos: GridPos,
    rankIdx: Int,
    scale: Float,
  ): Path? {
    val dCol = toPos.col - fromPos.col
    val dRow = toPos.row - fromPos.row
    val isKnight =
      (abs(dCol) == 1 && abs(dRow) == 2) ||
        (abs(dCol) == 2 && abs(dRow) == 1)

    val headLen = if (rankIdx == 0) 26f else 22f
    val headWidth = if (rankIdx == 0) 20f else 16.5f
    val shaftHalf = if (rankIdx == 0) 8.5f else 6.5f

    val pts: List<Pair<Float, Float>>
    if (isKnight) {
      val elbowX = if (abs(dCol) == 2) toPos.x800 else fromPos.x800
      val elbowY = if (abs(dRow) == 2) toPos.y800 else fromPos.y800

      val u1x = sign(elbowX - fromPos.x800)
      val u1y = sign(elbowY - fromPos.y800)
      val u2x = sign(toPos.x800 - elbowX)
      val u2y = sign(toPos.y800 - elbowY)

      val startX = fromPos.x800 + u1x * 20f
      val startY = fromPos.y800 + u1y * 20f
      val tipX = toPos.x800 - u2x * 4f
      val tipY = toPos.y800 - u2y * 4f
      val baseX = tipX - u2x * headLen
      val baseY = tipY - u2y * headLen

      val cross = u1x * u2y - u1y * u2x
      val p1x = -u1y
      val p1y = u1x
      val p2x = -u2y
      val p2y = u2x

      val outerSign = if (cross > 0f) 1f else -1f
      val cornerPosX = elbowX + p1x * shaftHalf - u1x * shaftHalf * outerSign
      val cornerPosY = elbowY + p1y * shaftHalf - u1y * shaftHalf * outerSign
      val cornerNegX = elbowX - p1x * shaftHalf + u1x * shaftHalf * outerSign
      val cornerNegY = elbowY - p1y * shaftHalf + u1y * shaftHalf * outerSign

      pts =
        listOf(
          (startX + p1x * shaftHalf) to (startY + p1y * shaftHalf),
          cornerPosX to cornerPosY,
          (baseX + p2x * shaftHalf) to (baseY + p2y * shaftHalf),
          (baseX + p2x * headWidth) to (baseY + p2y * headWidth),
          tipX to tipY,
          (baseX - p2x * headWidth) to (baseY - p2y * headWidth),
          (baseX - p2x * shaftHalf) to (baseY - p2y * shaftHalf),
          cornerNegX to cornerNegY,
          (startX - p1x * shaftHalf) to (startY - p1y * shaftHalf),
        )
    } else {
      val dx = toPos.x800 - fromPos.x800
      val dy = toPos.y800 - fromPos.y800
      val len = hypot(dx.toDouble(), dy.toDouble()).toFloat()
      if (len < 10f) return null

      val ux = dx / len
      val uy = dy / len
      val px = -uy
      val py = ux

      val startOffset = if (len <= 110f) 22f else 20f
      val startX = fromPos.x800 + ux * startOffset
      val startY = fromPos.y800 + uy * startOffset
      val tipX = toPos.x800 - ux * 4f
      val tipY = toPos.y800 - uy * 4f
      val baseX = tipX - ux * headLen
      val baseY = tipY - uy * headLen

      pts =
        listOf(
          (startX + px * shaftHalf) to (startY + py * shaftHalf),
          (baseX + px * shaftHalf) to (baseY + py * shaftHalf),
          (baseX + px * headWidth) to (baseY + py * headWidth),
          tipX to tipY,
          (baseX - px * headWidth) to (baseY - py * headWidth),
          (baseX - px * shaftHalf) to (baseY - py * shaftHalf),
          (startX - px * shaftHalf) to (startY - py * shaftHalf),
        )
    }

    val path = Path()
    pts.forEachIndexed { index, (x, y) ->
      if (index == 0) path.moveTo(x * scale, y * scale)
      else path.lineTo(x * scale, y * scale)
    }
    path.close()
    return path
  }
}
