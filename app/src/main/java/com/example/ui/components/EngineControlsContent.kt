package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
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
import com.example.model.SideFilter
import com.example.ui.theme.EmberAmber
import com.example.ui.theme.EmeraldBest
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceHigh
import com.example.ui.theme.RosePremove
import com.example.ui.theme.SkySecond
import com.example.ui.theme.SliderTrackOff
import com.example.ui.theme.StoneDim
import com.example.ui.theme.StoneMuted
import com.example.ui.theme.StonePrimary
import com.example.ui.theme.StoneSecondary
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EngineControlsContent(
  settings: EngineSettings,
  telemetry: BoardTelemetry,
  engineReady: Boolean,
  engineError: String?,
  overlayRunning: Boolean,
  hasOverlayPermission: Boolean,
  onToggleOverlay: () -> Unit,
  onUpdateSettings: ((EngineSettings) -> EngineSettings) -> Unit,
  onRescan: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier
      .fillMaxWidth()
      .verticalScroll(rememberScrollState())
      .padding(horizontal = 16.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    // Card 0: Screen Arrow Overlay
    ControlSectionCard {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          modifier = Modifier
            .weight(1f)
            .padding(end = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.Layers,
            contentDescription = null,
            tint = if (overlayRunning) EmeraldBest else EmberAmber,
            modifier = Modifier.size(22.dp),
          )
          Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
              text = stringResource(R.string.overlay_title),
              style = MaterialTheme.typography.titleSmall,
              color = StonePrimary,
            )
            Text(
              text =
                when {
                  !hasOverlayPermission -> stringResource(R.string.overlay_permission_needed)
                  overlayRunning -> stringResource(R.string.overlay_subtitle_active)
                  else -> stringResource(R.string.overlay_subtitle_idle)
                },
              style = MaterialTheme.typography.labelSmall,
              color = if (overlayRunning) EmeraldBest else StoneMuted,
            )
          }
        }
        Button(
          onClick = onToggleOverlay,
          shape = RoundedCornerShape(10.dp),
          colors = ButtonDefaults.buttonColors(
            containerColor =
              when {
                overlayRunning -> RosePremove
                hasOverlayPermission -> EmeraldBest
                else -> EmberAmber
              },
            contentColor = if (overlayRunning) StonePrimary else Color(0xFF1C1917),
          ),
          modifier = Modifier.testTag("sheet_overlay_button"),
        ) {
          Text(
            text =
              when {
                !hasOverlayPermission -> stringResource(R.string.overlay_grant_permission)
                overlayRunning -> stringResource(R.string.overlay_stop)
                else -> stringResource(R.string.overlay_start)
              },
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
          )
        }
      }
    }

    // Card 1: Depth & Move Time
    ControlSectionCard {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = stringResource(R.string.search_depth),
          style = MaterialTheme.typography.bodyMedium,
          color = StoneSecondary,
        )
        Text(
          text = settings.depth.toString(),
          style = MaterialTheme.typography.labelMedium,
          color = EmberAmber,
        )
      }
      Slider(
        value = settings.depth.toFloat(),
        onValueChange = { v -> onUpdateSettings { it.copy(depth = v.roundToInt()) } },
        valueRange = 10f..40f,
        steps = 29,
        colors = SliderDefaults.colors(
          thumbColor = EmberAmber,
          activeTrackColor = EmberAmber,
          inactiveTrackColor = SliderTrackOff,
        ),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("depth_slider"),
      )
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text("10 · Fast", style = MaterialTheme.typography.labelSmall, color = StoneDim)
        Text("24 · Strong", style = MaterialTheme.typography.labelSmall, color = StoneDim)
        Text("40 · Deep", style = MaterialTheme.typography.labelSmall, color = StoneDim)
      }

      HorizontalDivider(color = ObsidianBorder, modifier = Modifier.padding(vertical = 4.dp))

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = stringResource(R.string.move_time_limit),
          style = MaterialTheme.typography.bodyMedium,
          color = StoneSecondary,
        )
        Text(
          text = "${settings.movetimeSec}s",
          style = MaterialTheme.typography.labelMedium,
          color = EmberAmber,
        )
      }
      Slider(
        value = settings.movetimeSec.toFloat(),
        onValueChange = { v -> onUpdateSettings { it.copy(movetimeSec = v.roundToInt()) } },
        valueRange = 1f..10f,
        steps = 8,
        colors = SliderDefaults.colors(
          thumbColor = EmberAmber,
          activeTrackColor = EmberAmber,
          inactiveTrackColor = SliderTrackOff,
        ),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("movetime_slider"),
      )
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text("1s · Blitz", style = MaterialTheme.typography.labelSmall, color = StoneDim)
        Text("5s · Rapid", style = MaterialTheme.typography.labelSmall, color = StoneDim)
        Text("10s · Deep", style = MaterialTheme.typography.labelSmall, color = StoneDim)
      }
    }

    // Card 2: Automation, MultiPV & Visuals
    ControlSectionCard {
      ToggleSettingRow(
        title = stringResource(R.string.final_move_only),
        checked = settings.finalMoveOnly,
        onCheckedChange = { checked -> onUpdateSettings { it.copy(finalMoveOnly = checked) } },
        testTag = "final_move_only_switch",
      )

      ToggleSettingRow(
        title = stringResource(R.string.auto_move),
        subtitle = stringResource(R.string.auto_move_note),
        checked = settings.autoMove,
        onCheckedChange = { checked -> onUpdateSettings { it.copy(autoMove = checked) } },
        icon = Icons.Rounded.Bolt,
        testTag = "auto_move_switch",
      )

      AnimatedVisibility(
        visible = settings.autoMove,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically(),
      ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          ToggleSettingRow(
            title = stringResource(R.string.premove_mode),
            subtitle = stringResource(R.string.premove_note),
            checked = settings.premoveMode,
            accentColor = RosePremove,
            onCheckedChange = { checked -> onUpdateSettings { it.copy(premoveMode = checked) } },
            icon = Icons.Rounded.AutoFixHigh,
            testTag = "premove_switch",
          )

          AnimatedVisibility(
            visible = settings.premoveMode,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
          ) {
            Column {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = stringResource(R.string.premove_limit),
                  style = MaterialTheme.typography.bodyMedium,
                  color = StoneSecondary,
                )
                Text(
                  text = settings.premoveLimit.toString(),
                  style = MaterialTheme.typography.labelMedium,
                  color = RosePremove,
                )
              }
              Slider(
                value = settings.premoveLimit.toFloat(),
                onValueChange = { v -> onUpdateSettings { it.copy(premoveLimit = v.roundToInt()) } },
                valueRange = 1f..5f,
                steps = 3,
                colors = SliderDefaults.colors(
                  thumbColor = RosePremove,
                  activeTrackColor = RosePremove,
                  inactiveTrackColor = SliderTrackOff,
                ),
                modifier = Modifier
                  .fillMaxWidth()
                  .testTag("premove_limit_slider"),
              )
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Text("1 · Safe", style = MaterialTheme.typography.labelSmall, color = StoneDim)
                Text("3 · Chain", style = MaterialTheme.typography.labelSmall, color = StoneDim)
                Text("5 · Max", style = MaterialTheme.typography.labelSmall, color = StoneDim)
              }
            }
          }
        }
      }

      HorizontalDivider(color = ObsidianBorder, modifier = Modifier.padding(vertical = 4.dp))

      // Best Move Arrows Segmented (1, 2, 3)
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = stringResource(R.string.best_move_arrows),
          style = MaterialTheme.typography.bodyMedium,
          color = StoneSecondary,
        )
        Row(
          modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color.Black.copy(alpha = 0.45f))
            .border(1.dp, ObsidianBorder, RoundedCornerShape(8.dp))
            .padding(2.dp),
          horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
          listOf(1, 2, 3).forEach { count ->
            val selected = settings.multiPv == count
            Box(
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(6.dp))
                .background(if (selected) EmberAmber else Color.Transparent)
                .clickable { onUpdateSettings { it.copy(multiPv = count) } }
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .testTag("multipv_$count"),
              contentAlignment = Alignment.Center,
            ) {
              Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) Color(0xFF1C1917) else StoneMuted,
              )
            }
          }
        }
      }

      // Analyze Turn
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
          text = stringResource(R.string.analyze_turn),
          style = MaterialTheme.typography.bodyMedium,
          color = StoneSecondary,
        )
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          SideFilter.entries.forEach { option ->
            val selected = settings.sideFilter == option
            Surface(
              onClick = { onUpdateSettings { it.copy(sideFilter = option) } },
              shape = RoundedCornerShape(8.dp),
              color = if (selected) EmberAmber.copy(alpha = 0.18f) else ObsidianSurfaceHigh,
              border = BorderStroke(
                1.dp,
                if (selected) EmberAmber.copy(alpha = 0.65f) else ObsidianBorder,
              ),
              modifier = Modifier.testTag("side_filter_${option.key}"),
            ) {
              Text(
                text = option.label,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                color = if (selected) EmberAmber else StoneMuted,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
              )
            }
          }
        }
      }

      ToggleSettingRow(
        title = stringResource(R.string.eval_tag_on_arrow),
        checked = settings.showEvalBadge,
        onCheckedChange = { checked -> onUpdateSettings { it.copy(showEvalBadge = checked) } },
        testTag = "eval_badge_switch",
      )

      Column {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = stringResource(R.string.arrow_opacity),
            style = MaterialTheme.typography.bodyMedium,
            color = StoneSecondary,
          )
          Text(
            text = "${(settings.arrowOpacity * 100).roundToInt()}%",
            style = MaterialTheme.typography.labelMedium,
            color = EmberAmber,
          )
        }
        Slider(
          value = settings.arrowOpacity,
          onValueChange = { v -> onUpdateSettings { it.copy(arrowOpacity = v) } },
          valueRange = 0.40f..1.0f,
          colors = SliderDefaults.colors(
            thumbColor = EmberAmber,
            activeTrackColor = EmberAmber,
            inactiveTrackColor = SliderTrackOff,
          ),
          modifier = Modifier.fillMaxWidth(),
        )
      }
    }

    // Card 3: Telemetry & Live Engine Lines
    ControlSectionCard {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          val statusTitle =
            if (!telemetry.boardDetected) {
              stringResource(R.string.waiting_for_board)
            } else {
              val turnLabel = if (telemetry.turn == "w") "White" else "Black"
              val depthState =
                when {
                  telemetry.searching -> "Calculating d${maxOf(1, telemetry.currentDepth)}…"
                  telemetry.currentDepth > 0 -> "Final d${telemetry.currentDepth}"
                  else -> "Ready"
                }
              "${telemetry.gameType} · $turnLabel · $depthState"
            }
          Text(
            text = statusTitle,
            style = MaterialTheme.typography.bodySmall,
            color = StoneMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Box(
              modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(
                  when {
                    engineError != null -> RosePremove
                    engineReady -> EmeraldBest
                    else -> EmberAmber
                  }
                )
            )
            Text(
              text = engineError ?: if (engineReady) "Stockfish 19 WASM Ready" else "Loading Stockfish 19 WASM…",
              style = MaterialTheme.typography.labelSmall,
              color = if (engineError != null) RosePremove else StoneDim,
            )
          }
        }

        Spacer(modifier = Modifier.width(8.dp))

        OutlinedButton(
          onClick = onRescan,
          shape = RoundedCornerShape(8.dp),
          border = BorderStroke(1.dp, ObsidianBorder),
          modifier = Modifier.testTag("sheet_rescan_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Refresh,
            contentDescription = stringResource(R.string.cd_rescan),
            tint = StonePrimary,
            modifier = Modifier.size(16.dp),
          )
          Spacer(modifier = Modifier.width(4.dp))
          Text(
            text = stringResource(R.string.rescan_label),
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
            color = StonePrimary,
          )
        }
      }

      if (telemetry.lines.isNotEmpty()) {
        HorizontalDivider(color = ObsidianBorder, modifier = Modifier.padding(vertical = 4.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          telemetry.lines.forEachIndexed { idx, line ->
            val accent =
              when (idx) {
                0 -> EmeraldBest
                1 -> SkySecond
                else -> EmberAmber
              }
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(6.dp))
                .background(Color.Black.copy(alpha = 0.25f))
                .padding(horizontal = 8.dp, vertical = 6.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Box(
                  modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(accent.copy(alpha = 0.16f))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                  Text(
                    text = line.formattedScore(),
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.labelMedium,
                    color = accent,
                  )
                }
                Text(
                  text = line.pv.take(5).joinToString(" "),
                  fontFamily = JetBrainsMonoFontFamily,
                  style = MaterialTheme.typography.bodySmall,
                  color = StoneSecondary,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              Text(
                text = "d${line.depth}",
                fontFamily = JetBrainsMonoFontFamily,
                style = MaterialTheme.typography.labelSmall,
                color = StoneDim,
              )
            }
          }
        }
      }
    }

    Spacer(modifier = Modifier.height(12.dp))
  }
}

@Composable
private fun ControlSectionCard(
  content: @Composable () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(12.dp),
    color = ObsidianSurface,
    border = BorderStroke(1.dp, ObsidianBorder),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      content()
    }
  }
}

@Composable
private fun ToggleSettingRow(
  title: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  subtitle: String? = null,
  accentColor: Color = EmberAmber,
  icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
  testTag: String,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Row(
      modifier = Modifier.weight(1f).padding(end = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      if (icon != null) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = if (checked) accentColor else StoneDim,
          modifier = Modifier.size(18.dp),
        )
      }
      Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(
          text = title,
          style = MaterialTheme.typography.bodyMedium,
          color = StoneSecondary,
        )
        if (subtitle != null) {
          Text(
            text = subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = StoneDim,
          )
        }
      }
    }
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      colors = SwitchDefaults.colors(
        checkedThumbColor = StonePrimary,
        checkedTrackColor = accentColor,
        uncheckedThumbColor = StoneMuted,
        uncheckedTrackColor = SliderTrackOff,
        uncheckedBorderColor = Color.Transparent,
      ),
      modifier = Modifier.testTag(testTag),
    )
  }
}
