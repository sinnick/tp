package dev.sinnick.threadpocket.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import dev.sinnick.threadpocket.App
import dev.sinnick.threadpocket.audio.AudioWorker
import dev.sinnick.threadpocket.data.Article
import dev.sinnick.threadpocket.data.AudioMeta
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ListScreen(
    app: App, player: PlayerState, jobs: Map<String, AudioWorker.Job>, snackbar: SnackbarHostState,
    onOpen: (String) -> Unit, onSettings: () -> Unit, onAdd: () -> Unit,
) {
    val articles by app.repo.articles.collectAsStateWithLifecycle()
    val metas by app.audio.metas.collectAsStateWithLifecycle()
    val syncing by app.repo.syncing.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()

    val shown = if (filter == 1) articles.filter { metas.containsKey(it.id) || jobs[it.id]?.active == true } else articles

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            TopAppBar(
                title = { Text("Thread Pocket", fontWeight = FontWeight.SemiBold) },
                actions = { IconButton(onClick = onSettings) { Icon(Icons.Outlined.Settings, "Ajustes") } },
            )
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(filter == 0, { filter = 0 }, { Text("Todos · ${articles.size}") })
                FilterChip(filter == 1, { filter = 1 }, { Text("Con audio · ${metas.size}") })
            }
            PullToRefreshBox(
                isRefreshing = syncing,
                onRefresh = {
                    scope.launch {
                        app.repo.sync()
                            .onSuccess { n -> if (n > 0) snackbar.showSnackbar(if (n == 1) "1 artículo nuevo" else "$n artículos nuevos") }
                            .onFailure { snackbar.showSnackbar("Sin conexión: ${it.message}") }
                    }
                },
                modifier = Modifier.fillMaxSize(),
            ) {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
                    item {
                        val last = app.settings.lastSync
                        Text(
                            if (last == 0L) "Todavía no se sincronizó" else "Sincronizado ${ago(last)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }
                    if (shown.isEmpty()) item {
                        Text(
                            if (filter == 1) "Todavía no hay audios. Abrí un artículo y tocá Descargar audio."
                            else "No hay artículos. Compartí un link de X con Thread Pocket o tocá +.",
                            modifier = Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    items(shown, key = { it.id }) { a ->
                        ArticleRow(app, a, metas[a.id], jobs[a.id], player, onClick = { onOpen(a.id) })
                    }
                }
            }
        }
        FloatingActionButton(
            onClick = onAdd,
            modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp),
        ) { Icon(Icons.Rounded.Add, "Guardar link") }
    }

}

@Composable
private fun ArticleRow(
    app: App, a: Article, meta: AudioMeta?, job: AudioWorker.Job?, player: PlayerState,
    onClick: () -> Unit,
) {
    val done = remember(player.currentId, meta) { app.settings.isDone(a.id) }
    val position = remember(player.currentId, player.isPlaying, meta) { app.settings.position(a.id) }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            if (a.coverImage != null) {
                AsyncImage(a.coverImage, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            } else {
                Text(a.byline.take(1).uppercase(), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                a.displayTitle, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                color = if (done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.size(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (meta != null) { DownloadedMark(); Spacer(Modifier.width(4.dp)) }
                if (done) {
                    Icon(Icons.Rounded.CheckCircle, "Escuchado", Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    buildString {
                        append(a.byline)
                        append(" · ${a.listenMinutes} min")
                        if (job?.active == true) append(if (job.waitingForNetwork && job.progress == 0f) " · audio en cola" else " · generando audio ${(job.progress * 100).toInt()}%")
                    },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            if (meta != null && position > 0 && !done) {
                val total = a.listenMinutes * 60_000f
                LinearProgressIndicator(
                    progress = { (position / total).coerceIn(0.02f, 1f) },
                    modifier = Modifier.padding(top = 6.dp).fillMaxWidth(0.6f),
                )
            }
        }
    }
}

@Composable
fun AddUrlDialog(
    initialUrl: String, initialReplies: Boolean,
    onDismiss: () -> Unit, onSave: (url: String, replies: Boolean) -> Unit,
) {
    var url by remember { mutableStateOf(initialUrl) }
    var replies by remember { mutableStateOf(initialReplies) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Guardar hilo o artículo") },
        text = {
            Column {
                OutlinedTextField(
                    url, { url = it }, label = { Text("Link de X") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                )
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { replies = !replies }
                        .padding(top = 14.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Incluir respuestas", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "Las más votadas, anidadas. Tarda hasta un minuto.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(replies, { replies = it })
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(url.trim(), replies) }, enabled = url.isNotBlank()) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

/** "recién", "hace 5 min", "hace 3 h", "hace 2 días" */
fun ago(ms: Long): String {
    val min = (System.currentTimeMillis() - ms) / 60_000
    return when {
        min < 1 -> "recién"
        min < 60 -> "hace $min min"
        min < 60 * 24 -> "hace ${min / 60} h"
        min < 60 * 48 -> "ayer"
        else -> "hace ${min / (60 * 24)} días"
    }
}
