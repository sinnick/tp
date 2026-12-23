package dev.sinnick.threadpocket.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DownloadForOffline
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.outlined.ArrowCircleDown
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.sinnick.threadpocket.App
import dev.sinnick.threadpocket.audio.AudioWorker
import dev.sinnick.threadpocket.audio.ElevenLabs
import dev.sinnick.threadpocket.data.Article
import dev.sinnick.threadpocket.data.AudioMeta
import dev.sinnick.threadpocket.data.Settings

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadSheet(app: App, article: Article, meta: AudioMeta?, job: AudioWorker.Job?, player: PlayerState, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val s = app.settings
    val chars = article.speechChars
    val estimate = s.estimateCredits(chars)
    var sub by remember { mutableStateOf<ElevenLabs.Subscription?>(null) }
    var subError by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        runCatching { app.eleven.subscription(s.elevenKey) }
            .onSuccess { sub = it }.onFailure { subError = it.message }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 24.dp).navigationBarsPadding().padding(bottom = 16.dp)) {
            Text(article.displayTitle, style = MaterialTheme.typography.titleMedium, maxLines = 2)
            Text(
                "%,d caracteres · ≈ %d min de audio".es(chars, article.listenMinutes),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            job?.error?.takeIf { job.active.not() }?.let {
                Spacer(Modifier.height(12.dp))
                Text("Falló la última descarga: $it", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.height(16.dp))

            if (meta != null) {
                Text(
                    "Descargado con ${meta.engineLabel} (${meta.voice})" + if (meta.credits > 0) " · usó ${meta.credits} créditos" else "",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(8.dp))
                SheetOption(Icons.Outlined.Delete, "Borrar descarga", "Libera espacio. Podés volver a descargarlo.") {
                    player.stopIfPlaying(article.id); app.audio.delete(article.id); onDismiss()
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                Text("Volver a generar", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            val remaining = sub?.remaining
            val enough = remaining == null || estimate <= remaining
            val modelLabel = if (s.model == Settings.MODEL_FLASH) "Flash" else "Multilingual v2"
            val creditsLine = when {
                remaining != null -> "≈ %,d créditos · te quedan %,d".es(estimate, remaining)
                subError != null -> "≈ %,d créditos · sin conexión para ver el saldo".es(estimate)
                else -> "≈ %,d créditos · consultando saldo…".es(estimate)
            }
            SheetOption(
                Icons.Rounded.AutoAwesome, "ElevenLabs · ${s.voiceName} ($modelLabel)",
                if (enough) creditsLine else "$creditsLine. No alcanza.", enabled = enough,
            ) {
                AudioWorker.start(ctx, article.id, AudioMeta.ENGINE_ELEVEN); onDismiss()
            }
            SheetOption(Icons.Rounded.PhoneAndroid, "Voz del teléfono", "Gratis. Se genera en el teléfono, sin internet.") {
                AudioWorker.start(ctx, article.id, AudioMeta.ENGINE_DEVICE); onDismiss()
            }
        }
    }
}

@Composable
private fun SheetOption(icon: ImageVector, title: String, subtitle: String, enabled: Boolean = true, onClick: () -> Unit) {
    val alpha = if (enabled) 1f else 0.45f
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Start,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary.copy(alpha = alpha))
        Spacer(Modifier.width(16.dp))
        Column {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha))
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha))
        }
    }
}

/** Small "downloaded" marker for the meta line. */
@Composable
fun DownloadedMark() = Icon(
    Icons.Rounded.DownloadForOffline, "Descargado",
    Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary,
)
