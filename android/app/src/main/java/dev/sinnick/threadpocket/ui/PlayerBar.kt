package dev.sinnick.threadpocket.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Forward30
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.height
import androidx.compose.ui.text.font.FontWeight
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
fun PlayerBar(player: PlayerState, onOpen: (String) -> Unit) {
    val visible = player.currentId != null
    if (!visible) {
        Spacer(Modifier.navigationBarsPadding())
    }
    AnimatedVisibility(visible, enter = expandVertically(), exit = shrinkVertically()) {
        Surface(tonalElevation = 3.dp, shadowElevation = 8.dp) {
            Column(Modifier.navigationBarsPadding().padding(horizontal = 12.dp, vertical = 6.dp)) {
                var dragging by remember { mutableStateOf<Float?>(null) }
                val dur = player.duration.toFloat().coerceAtLeast(1f)
                Slider(
                    value = dragging ?: player.position.toFloat().coerceIn(0f, dur),
                    valueRange = 0f..dur,
                    onValueChange = { dragging = it },
                    onValueChangeFinished = { dragging?.let { player.seekTo(it.toLong()) }; dragging = null },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    colors = SliderDefaults.colors(),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(
                        Modifier.weight(1f).clickable { player.currentId?.let(onOpen) }.padding(start = 4.dp),
                    ) {
                        Text(player.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${fmt(dragging?.toLong() ?: player.position)} / ${fmt(player.duration)} · ${player.artist}",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    var speedSheet by remember { mutableStateOf(false) }
                    TextButton(onClick = { speedSheet = true }) { Text(speedLabel(player.speed)) }
                    if (speedSheet) SpeedSheet(player) { speedSheet = false }
                    IconButton(onClick = { player.seekBack() }) { Icon(Icons.Rounded.Replay, "Atrás 15 segundos") }
                    FilledIconButton(onClick = { player.toggle() }, modifier = Modifier.size(48.dp)) {
                        Icon(if (player.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (player.isPlaying) "Pausar" else "Reproducir")
                    }
                    Spacer(Modifier.width(4.dp))
                    IconButton(onClick = { player.seekForward() }) { Icon(Icons.Rounded.Forward30, "Adelante 30 segundos") }
                }
            }
        }
    }
}

/** Speed picker: big readout, fine slider, quick presets (after Spotify's speed sheet). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SpeedSheet(player: PlayerState, onDismiss: () -> Unit) {
    val presets = listOf(0.8f, 1f, 1.2f, 1.5f, 1.8f, 2f)
    var value by remember { mutableFloatStateOf(player.speed) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 24.dp).padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Velocidad", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Text(
                speedLabel(value), style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.SemiBold,
                color = if (abs(value - 1f) < 0.01f) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(8.dp))
            Slider(
                value = value, valueRange = 0.5f..3f, steps = 49,
                onValueChange = { value = (it * 20).roundToInt() / 20f },
                onValueChangeFinished = { player.changeSpeed(value) },
                modifier = Modifier.fillMaxWidth(),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                presets.forEach { p ->
                    val selected = abs(value - p) < 0.01f
                    FilterChip(selected, { value = p; player.changeSpeed(p) }, { Text(speedLabel(p)) })
                }
            }
        }
    }
}

private fun speedLabel(s: Float) = (if (s % 1f == 0f) "%.0f".format(s) else "%.1f".format(s)).replace('.', ',') + "×"

fun fmt(ms: Long): String {
    val t = ms / 1000
    val h = t / 3600; val m = (t % 3600) / 60; val s = t % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
