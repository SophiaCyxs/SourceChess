package com.example.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.example.model.EngineSettings
import com.example.model.OverlayChessRules
import com.example.model.OverlayState
import kotlin.math.abs
import kotlin.math.roundToInt

@SuppressLint("ViewConstructor")
class OverlayHudView(
  context: Context,
  private val onDragBy: (dx: Int, dy: Int) -> Unit,
  private val onToggleExpand: () -> Unit,
  private val onToggleLock: () -> Unit,
  private val onToggleFlip: () -> Unit,
  private val onSquareTap: (row: Int, col: Int) -> Unit,
  private val onPlayMove: (uci: String) -> Unit,
  private val onUndo: () -> Unit,
  private val onReset: () -> Unit,
  private val onCloseOverlay: () -> Unit,
) : FrameLayout(context) {

  private val density = resources.displayMetrics.density
  private fun dp(value: Int): Int = (value * density).roundToInt()

  private val pillView: LinearLayout
  private val pillEvalText: TextView
  private val pillDepthText: TextView

  private val expandedPanel: LinearLayout
  private val statusText: TextView
  private val lockBtn: TextView
  private val flipBtn: TextView
  private val undoBtn: TextView
  private val linesContainer: LinearLayout
  private val miniBoardView: MiniMirrorBoardView

  init {
    // Collapsed Pill
    pillView =
      LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(12), dp(8), dp(12), dp(8))
        background =
          GradientDrawable().apply {
            setColor(Color.parseColor("#EE090707"))
            cornerRadius = 24f * density
            setStroke(dp(1), Color.parseColor("#AAF59E0B"))
          }
      }

    val pillBrand =
      TextView(context).apply {
        text = "SF19"
        setTextColor(Color.parseColor("#F59E0B"))
        textSize = 12f
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
      }
    pillEvalText =
      TextView(context).apply {
        text = "Ready"
        setTextColor(Color.parseColor("#10B981"))
        textSize = 12f
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        setPadding(dp(8), 0, dp(6), 0)
      }
    pillDepthText =
      TextView(context).apply {
        text = "▾"
        setTextColor(Color.parseColor("#A8A29E"))
        textSize = 13f
      }
    pillView.addView(pillBrand)
    pillView.addView(pillEvalText)
    pillView.addView(pillDepthText)
    attachDragOrTap(pillView, onTap = onToggleExpand)

    // Expanded Mini-HUD
    expandedPanel =
      LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(10), dp(10), dp(10), dp(10))
        background =
          GradientDrawable().apply {
            setColor(Color.parseColor("#F2090707"))
            cornerRadius = 14f * density
            setStroke(dp(1), Color.parseColor("#66FFE8D6"))
          }
      }

    // Header Row (draggable)
    val headerRow =
      LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(2), 0, dp(2), dp(6))
      }
    statusText =
      TextView(context).apply {
        text = "SF19 Overlay"
        setTextColor(Color.parseColor("#FAFAF9"))
        textSize = 12f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        layoutParams = LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
      }
    val collapseBtn = makeSmallButton("—", "#A8A29E", "#1E1816") { onToggleExpand() }
    val closeBtn = makeSmallButton("✕", "#F43F5E", "#2A1215") { onCloseOverlay() }
    headerRow.addView(statusText)
    headerRow.addView(collapseBtn)
    headerRow.addView(
      View(context).apply { layoutParams = LinearLayout.LayoutParams(dp(6), 1) }
    )
    headerRow.addView(closeBtn)
    attachDragOrTap(headerRow, onTap = {})

    // Mini Mirror Board
    miniBoardView = MiniMirrorBoardView(context, onSquareTap = onSquareTap)
    val boardSize = dp(200)
    miniBoardView.layoutParams =
      LinearLayout.LayoutParams(boardSize, boardSize).apply {
        gravity = Gravity.CENTER_HORIZONTAL
      }

    // Lines strip
    linesContainer =
      LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, dp(6), 0, dp(6))
      }

    // Action Buttons Row
    val actionsRow =
      LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
      }
    lockBtn = makeActionChip("Aligning") { onToggleLock() }
    flipBtn = makeActionChip("Flip") { onToggleFlip() }
    undoBtn = makeActionChip("Undo") { onUndo() }
    val resetBtn = makeActionChip("Reset") { onReset() }

    actionsRow.addView(lockBtn, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1.2f))
    actionsRow.addView(View(context).apply { layoutParams = LinearLayout.LayoutParams(dp(4), 1) })
    actionsRow.addView(flipBtn, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
    actionsRow.addView(View(context).apply { layoutParams = LinearLayout.LayoutParams(dp(4), 1) })
    actionsRow.addView(undoBtn, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
    actionsRow.addView(View(context).apply { layoutParams = LinearLayout.LayoutParams(dp(4), 1) })
    actionsRow.addView(resetBtn, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))

    expandedPanel.addView(headerRow)
    expandedPanel.addView(miniBoardView)
    expandedPanel.addView(linesContainer)
    expandedPanel.addView(actionsRow)

    addView(pillView, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
    addView(expandedPanel, LayoutParams(dp(224), LayoutParams.WRAP_CONTENT))
  }

  fun updateState(state: OverlayState, settings: EngineSettings) {
    pillView.visibility = if (state.isHudExpanded) GONE else VISIBLE
    expandedPanel.visibility = if (state.isHudExpanded) VISIBLE else GONE

    val topLine = state.lines.firstOrNull()
    pillEvalText.text = topLine?.formattedScore() ?: if (state.searching) "d${maxOf(1, state.currentDepth)}…" else "Ready"

    val turnText = if (state.snapshot.turn == 'w') "White" else "Black"
    val depthTag =
      when {
        state.searching -> "d${maxOf(1, state.currentDepth)}…"
        state.currentDepth > 0 -> "d${state.currentDepth}"
        else -> "Ready"
      }
    statusText.text = "SF19 · $turnText · $depthTag"

    lockBtn.text = if (state.isLocked) "Locked" else "Lock Grid"
    lockBtn.setTextColor(if (state.isLocked) Color.parseColor("#10B981") else Color.parseColor("#F59E0B"))
    flipBtn.text = if (state.isFlipped) "Flip: B" else "Flip: W"
    undoBtn.alpha = if (state.canUndo) 1f else 0.45f

    miniBoardView.update(state)

    linesContainer.removeAllViews()
    val toShow = state.lines.take(settings.multiPv)
    if (toShow.isEmpty()) {
      linesContainer.addView(
        TextView(context).apply {
          text = if (state.searching) "Calculating best moves…" else "Tap squares below to sync moves"
          setTextColor(Color.parseColor("#78716C"))
          textSize = 10.5f
          gravity = Gravity.CENTER
          setPadding(0, dp(2), 0, dp(2))
        }
      )
    } else {
      toShow.forEachIndexed { idx, line ->
        val accentHex =
          when (idx) {
            0 -> "#10B981"
            1 -> "#38BDF8"
            else -> "#F59E0B"
          }
        val row =
          LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), dp(5), dp(6), dp(5))
            background =
              GradientDrawable().apply {
                setColor(Color.parseColor("#181312"))
                cornerRadius = 6f * density
              }
            setOnClickListener {
              if (line.uciMove.length >= 4) onPlayMove(line.uciMove)
            }
          }
        val scoreView =
          TextView(context).apply {
            text = line.formattedScore()
            setTextColor(Color.parseColor(accentHex))
            textSize = 11f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setPadding(0, 0, dp(6), 0)
          }
        val pvView =
          TextView(context).apply {
            text = line.pv.take(4).joinToString(" ")
            setTextColor(Color.parseColor("#E7E5E4"))
            textSize = 11f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
          }
        val tapHint =
          TextView(context).apply {
            text = "▶"
            setTextColor(Color.parseColor("#78716C"))
            textSize = 10f
          }
        row.addView(scoreView)
        row.addView(pvView)
        row.addView(tapHint)
        val lp = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        if (idx > 0) lp.topMargin = dp(4)
        linesContainer.addView(row, lp)
      }
    }
  }

  private fun makeSmallButton(
    label: String,
    textColorHex: String,
    bgHex: String,
    onClick: () -> Unit,
  ): TextView =
    TextView(context).apply {
      text = label
      setTextColor(Color.parseColor(textColorHex))
      textSize = 12f
      typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
      gravity = Gravity.CENTER
      setPadding(dp(10), dp(6), dp(10), dp(6))
      background =
        GradientDrawable().apply {
          setColor(Color.parseColor(bgHex))
          cornerRadius = 8f * density
        }
      setOnClickListener { onClick() }
    }

  private fun makeActionChip(label: String, onClick: () -> Unit): TextView =
    TextView(context).apply {
      text = label
      setTextColor(Color.parseColor("#E7E5E4"))
      textSize = 10.5f
      typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
      gravity = Gravity.CENTER
      setPadding(dp(4), dp(8), dp(4), dp(8))
      background =
        GradientDrawable().apply {
          setColor(Color.parseColor("#1E1816"))
          cornerRadius = 8f * density
          setStroke(dp(1), Color.parseColor("#26FFE8D6"))
        }
      setOnClickListener { onClick() }
    }

  @SuppressLint("ClickableViewAccessibility")
  private fun attachDragOrTap(target: View, onTap: () -> Unit) {
    var downX = 0f
    var downY = 0f
    var prevX = 0f
    var prevY = 0f
    var moved = false

    target.setOnTouchListener { _, event ->
      when (event.actionMasked) {
        MotionEvent.ACTION_DOWN -> {
          downX = event.rawX
          downY = event.rawY
          prevX = event.rawX
          prevY = event.rawY
          moved = false
          true
        }
        MotionEvent.ACTION_MOVE -> {
          if (abs(event.rawX - downX) > 6f * density || abs(event.rawY - downY) > 6f * density) {
            moved = true
          }
          val dx = (event.rawX - prevX).roundToInt()
          val dy = (event.rawY - prevY).roundToInt()
          if (moved && (dx != 0 || dy != 0)) {
            prevX = event.rawX
            prevY = event.rawY
            onDragBy(dx, dy)
          }
          true
        }
        MotionEvent.ACTION_UP -> {
          if (!moved) onTap()
          true
        }
        else -> false
      }
    }
  }

  @SuppressLint("ViewConstructor")
  private class MiniMirrorBoardView(
    context: Context,
    private val onSquareTap: (row: Int, col: Int) -> Unit,
  ) : View(context) {
    private var state: OverlayState = OverlayState()
    private val density = resources.displayMetrics.density

    private val lightSqPaint = Paint().apply { color = Color.parseColor("#E9D9C3") }
    private val darkSqPaint = Paint().apply { color = Color.parseColor("#8B684C") }
    private val selectedPaint = Paint().apply { color = Color.argb(140, 245, 158, 11) }
    private val lastMovePaint = Paint().apply { color = Color.argb(120, 232, 213, 117) }
    private val legalDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(175, 16, 185, 129) }
    private val whitePiecePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.parseColor("#FFFFFF")
      textAlign = Paint.Align.CENTER
      setShadowLayer(1.5f * density, 0f, 1f * density, Color.parseColor("#1C1917"))
    }
    private val blackPiecePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.parseColor("#14100F")
      textAlign = Paint.Align.CENTER
      setShadowLayer(1f * density, 0f, 0f, Color.argb(180, 250, 250, 249))
    }

    fun update(newState: OverlayState) {
      state = newState
      invalidate()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
      if (event.actionMasked == MotionEvent.ACTION_UP) {
        val sqW = width / 8f
        val sqH = height / 8f
        if (sqW > 0f && sqH > 0f) {
          val vc = (event.x / sqW).toInt().coerceIn(0, 7)
          val vr = (event.y / sqH).toInt().coerceIn(0, 7)
          val r = if (state.isFlipped) 7 - vr else vr
          val c = if (state.isFlipped) 7 - vc else vc
          onSquareTap(r, c)
          return true
        }
      }
      return event.actionMasked == MotionEvent.ACTION_DOWN
    }

    override fun onDraw(canvas: Canvas) {
      super.onDraw(canvas)
      val sqW = width / 8f
      val sqH = height / 8f
      if (sqW <= 0f || sqH <= 0f) return

      whitePiecePaint.textSize = sqH * 0.78f
      blackPiecePaint.textSize = sqH * 0.78f

      val snap = state.snapshot
      for (vr in 0 until 8) {
        for (vc in 0 until 8) {
          val r = if (state.isFlipped) 7 - vr else vr
          val c = if (state.isFlipped) 7 - vc else vc
          val left = vc * sqW
          val top = vr * sqH
          val isLight = (r + c) % 2 == 0
          canvas.drawRect(left, top, left + sqW, top + sqH, if (isLight) lightSqPaint else darkSqPaint)

          val sqName = OverlayChessRules.rcToSq(r, c)
          if (sqName == snap.lastFrom || sqName == snap.lastTo) {
            canvas.drawRect(left, top, left + sqW, top + sqH, lastMovePaint)
          }
          if (state.selectedSquare == (r to c)) {
            canvas.drawRect(left, top, left + sqW, top + sqH, selectedPaint)
          }
          if ((r to c) in state.legalTargets) {
            canvas.drawCircle(left + sqW / 2f, top + sqH / 2f, sqW * 0.16f, legalDotPaint)
          }

          val piece = snap.grid[r][c]
          if (piece != null) {
            val glyph = pieceGlyph(piece)
            val paint = if (piece.isUpperCase()) whitePiecePaint else blackPiecePaint
            val ty = top + sqH / 2f - (paint.descent() + paint.ascent()) / 2f
            canvas.drawText(glyph, left + sqW / 2f, ty, paint)
          }
        }
      }
    }

    private fun pieceGlyph(ch: Char): String =
      when (ch) {
        'K' -> "♔"
        'Q' -> "♕"
        'R' -> "♖"
        'B' -> "♗"
        'N' -> "♘"
        'P' -> "♙"
        'k' -> "♚"
        'q' -> "♛"
        'r' -> "♜"
        'b' -> "♝"
        'n' -> "♞"
        'p' -> "♟"
        else -> ""
      }
  }
}
