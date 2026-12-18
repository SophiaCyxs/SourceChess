package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.BoardTelemetry
import com.example.model.EngineSettings
import com.example.ui.theme.EmberAmber
import com.example.ui.theme.EmeraldBest
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceHigh
import com.example.ui.theme.RosePremove
import com.example.ui.theme.StoneDim
import com.example.ui.theme.StoneMuted
import com.example.ui.theme.StonePrimary
import com.example.ui.theme.StoneSecondary

@Composable
fun TelemetryStrip(
  settings: EngineSettings,
  telemetry: BoardTelemetry,
  engineReady: Boolean,
  engineError: String?,
  showControlsButton: Boolean,
  onRescan: () -> Unit,
  onOpenControls: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    color = ObsidianSurface,
    border = BorderStroke(1.dp, ObsidianBorder),
    modifier = modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .navigationBarsPadding()
        .padding(horizontal = 12.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      val topLine = telemetry.lines.firstOrNull()
      if (topLine != null) {
        Box(
          modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(EmeraldBest.copy(alpha = 0.16f))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        ) {
          Text(
            text = topLine.formattedScore(),
            fontFamily = JetBrainsMonoFontFamily,
            style = MaterialTheme.typography.labelMedium,
            color = EmeraldBest,
          )
        }
      } else {
        Box(
          modifier = Modifier
            .size(10.dp)
            .clip(CircleShape)
            .background(
              when {
                engineError != null -> RosePremove
                engineReady -> EmeraldBest
                else -> EmberAmber
              }
            ),
        )
      }

      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(1.dp),
      ) {
        val primaryText =
          if (topLine != null) {
            topLine.pv.take(4).joinToString(" ")
          } else if (telemetry.boardDetected) {
            "${telemetry.gameType} · ${if (telemetry.turn == "w") "White" else "Black"}"
          } else {
            engineError ?: if (engineReady) "Open or tap any chess board" else "Initializing Stockfish 19…"
          }
        Text(
          text = primaryText,
          fontFamily = if (topLine != null) JetBrainsMonoFontFamily else MaterialTheme.typography.bodyMedium.fontFamily,
          style = MaterialTheme.typography.bodyMedium,
          color = StonePrimary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )

        val secondaryText =
          buildString {
            if (telemetry.boardDetected) {
              append(telemetry.gameType)
              append(" · ")
              append(if (telemetry.turn == "w") "White" else "Black")
              append(" · ")
              append(
                when {
                  telemetry.searching -> "d${maxOf(1, telemetry.currentDepth)}/${telemetry.targetDepth}…"
                  telemetry.currentDepth > 0 -> "d${telemetry.currentDepth}"
                  else -> "Ready"
                }
              )
            } else {
              append("Depth ${settings.depth} · ${settings.movetimeSec}s · ${settings.multiPv} arrows")
            }
            if (settings.autoMove) {
              append(if (settings.premoveMode) " · Auto+Pre" else " · Auto")
            }
          }
        Text(
          text = secondaryText,
          style = MaterialTheme.typography.labelSmall,
          color = StoneMuted,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      IconButton(
        onClick = onRescan,
        modifier = Modifier.testTag("rescan_button"),
      ) {
        Icon(
          imageVector = Icons.Rounded.Refresh,
          contentDescription = stringResource(R.string.cd_rescan),
          tint = StoneSecondary,
          modifier = Modifier.size(20.dp),
        )
      }

      if (showControlsButton) {
        Button(
          onClick = onOpenControls,
          shape = RoundedCornerShape(10.dp),
          colors = ButtonDefaults.buttonColors(
            containerColor = EmberAmber,
            contentColor = Color(0xFF1C1917),
          ),
          contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
          modifier = Modifier.testTag("open_controls_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Tune,
            contentDescription = stringResource(R.string.cd_open_controls),
            modifier = Modifier.size(16.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = stringResource(R.string.controls_label),
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
          )
        }
      }
    }
  }
}
