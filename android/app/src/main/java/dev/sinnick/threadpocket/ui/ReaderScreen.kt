package dev.sinnick.threadpocket.ui

import android.content.Intent
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.core.view.WindowCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import dev.sinnick.threadpocket.App
import dev.sinnick.threadpocket.audio.AudioWorker
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(app: App, player: PlayerState, id: String, job: AudioWorker.Job?, snackbar: SnackbarHostState, onBack: () -> Unit) {
    val articles by app.repo.articles.collectAsStateWithLifecycle()
    val metas by app.audio.metas.collectAsStateWithLifecycle()
    val a = articles.firstOrNull { it.id == id } ?: run { onBack(); return }
    val meta = metas[id]
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirmDelete by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf(false) }
    val blocks = remember(a.content) { parseMarkdown(a.content, skipImage = a.coverImage) }
    val link = MaterialTheme.colorScheme.primary

    val listState = rememberLazyListState()
    val cover = a.coverImage

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 48.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item(key = "header") {
                if (cover != null) CoverHeader(cover, listState)
                else Spacer(Modifier.statusBarsPadding().height(BAR_HEIGHT))
            }
            item(key = "meta") {
                Column(Modifier.padding(horizontal = 20.dp).widthIn(max = 680.dp).fillMaxWidth()) {
                    Text(
                        a.displayTitle, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "${a.byline} · ${a.listenMinutes} min de audio",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(14.dp))
                    ListenRow(player, id, meta != null, job, onOptions = { sheet = true })
                    Spacer(Modifier.height(8.dp))
                    HorizontalDivider()
                    Spacer(Modifier.height(8.dp))
                }
            }
            items(blocks) { b ->
                Box(Modifier.padding(horizontal = 20.dp).widthIn(max = 680.dp).fillMaxWidth()) { BlockView(b, link) }
            }
        }

        ReaderBar(
            title = a.displayTitle, hasCover = cover != null, listState = listState, onBack = onBack,
            menu = { close ->
                a.url?.let { u ->
                    DropdownMenuItem(
                        text = { Text("Abrir en X") }, leadingIcon = { Icon(Icons.Outlined.OpenInNew, null) },
                        onClick = { close(); ctx.startActivity(Intent(Intent.ACTION_VIEW, u.toUri())) },
                    )
                }
                DropdownMenuItem(
                    text = { Text("Borrar artículo") }, leadingIcon = { Icon(Icons.Outlined.Delete, null) },
                    onClick = { close(); confirmDelete = true },
                )
            },
        )
    }

    if (sheet) DownloadSheet(app, a, meta, job, player) { sheet = false }

    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("¿Borrar este artículo?") },
        text = { Text("Se borra del servidor y del teléfono, junto con su audio.") },
        confirmButton = {
            TextButton(onClick = {
                confirmDelete = false
                player.stopIfPlaying(id)
                scope.launch {
                    app.repo.delete(a).onSuccess { onBack() }.onFailure { snackbar.showSnackbar("No se pudo borrar: ${it.message}") }
                }
            }) { Text("Borrar") }
        },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancelar") } },
    )
}

private val BAR_HEIGHT = 64.dp

/** Blurred, zoomed copy of the cover as a backdrop, with the full uncropped cover floating on it. */
@Composable
private fun CoverHeader(url: String, listState: LazyListState) {
    val bg = MaterialTheme.colorScheme.background
    fun scrolled() = if (listState.firstVisibleItemIndex == 0) listState.firstVisibleItemScrollOffset.toFloat() else 0f
    Box(Modifier.fillMaxWidth().clipToBounds()) {
        AsyncImage(
            url, null,
            Modifier.matchParentSize()
                .graphicsLayer { translationY = scrolled() * 0.5f; scaleX = 1.4f; scaleY = 1.4f }
                .blur(40.dp),
            contentScale = ContentScale.Crop,
        )
        Box(
            Modifier.matchParentSize().background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.45f),
                    0.5f to Color.Black.copy(alpha = 0.12f),
                    1f to bg,
                )
            )
        )
        AsyncImage(
            url, null,
            Modifier.align(Alignment.Center)
                .statusBarsPadding()
                .padding(top = BAR_HEIGHT, start = 20.dp, end = 20.dp, bottom = 28.dp)
                .widthIn(max = 680.dp).fillMaxWidth()
                .graphicsLayer { translationY = scrolled() * 0.2f }
                .shadow(20.dp, RoundedCornerShape(16.dp))
                .clip(RoundedCornerShape(16.dp)),
            contentScale = ContentScale.FillWidth,
        )
    }
}

/**
 * Floating back/menu buttons over the cover. As the cover scrolls away the bar turns solid
 * and shows the title. Status bar icons stay light while they sit on the dark cover.
 */
@Composable
private fun ReaderBar(
    title: String, hasCover: Boolean, listState: LazyListState, onBack: () -> Unit,
    menu: @Composable (close: () -> Unit) -> Unit,
) {
    val density = LocalDensity.current
    val fadeDistance = with(density) { 160.dp.toPx() }
    val solid by remember(hasCover) {
        derivedStateOf {
            when {
                !hasCover || listState.firstVisibleItemIndex > 0 -> 1f
                else -> (listState.firstVisibleItemScrollOffset / fadeDistance).coerceIn(0f, 1f)
            }
        }
    }
    val dark = isSystemInDarkTheme()
    val activity = LocalActivity.current
    val lightIcons = hasCover && solid < 0.5f
    DisposableEffect(lightIcons, dark) {
        val ctrl = activity?.let { WindowCompat.getInsetsController(it.window, it.window.decorView) }
        ctrl?.isAppearanceLightStatusBars = !dark && !lightIcons
        onDispose { ctrl?.isAppearanceLightStatusBars = !dark }
    }

    val surface = MaterialTheme.colorScheme.surface
    val tint = lerp(Color.White, MaterialTheme.colorScheme.onSurface, solid)
    var open by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth().background(surface.copy(alpha = solid))) {
        Row(
            Modifier.statusBarsPadding().height(BAR_HEIGHT).fillMaxWidth().padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BarButton(Icons.AutoMirrored.Rounded.ArrowBack, "Volver", solid, tint, onBack)
            Text(
                title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f).padding(horizontal = 12.dp)
                    .graphicsLayer { alpha = ((solid - 0.6f) / 0.4f).coerceIn(0f, 1f) },
            )
            Box {
                BarButton(Icons.Rounded.MoreVert, "Más", solid, tint) { open = true }
                DropdownMenu(open, { open = false }) { menu { open = false } }
            }
        }
    }
}

@Composable
private fun BarButton(icon: ImageVector, label: String, solid: Float, tint: Color, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(44.dp).background(Color.Black.copy(alpha = 0.35f * (1f - solid)), CircleShape),
    ) { Icon(icon, label, tint = tint) }
}

@Composable
private fun ListenRow(player: PlayerState, id: String, downloaded: Boolean, job: AudioWorker.Job?, onOptions: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        when {
            job?.active == true -> {
                Column(Modifier.weight(1f)) {
                    Text(
                        if (job.waitingForNetwork && job.progress == 0f) "En cola, esperando conexión…" else "Generando audio… ${(job.progress * 100).toInt()}%",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(progress = { job.progress }, modifier = Modifier.fillMaxWidth())
                }
                val ctx = LocalContext.current
                TextButton(onClick = { AudioWorker.cancel(ctx, id) }) { Text("Cancelar") }
            }
            downloaded -> {
                val playing = player.currentId == id && player.isPlaying
                Button(onClick = { player.playOrToggle(id) }) {
                    Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (playing) "Pausar" else "Escuchar")
                }
                TextButton(onClick = onOptions) { Text("Descarga") }
            }
            else -> {
                OutlinedButton(onClick = onOptions) {
                    Icon(Icons.Rounded.ArrowDownward, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (job?.error != null) "Reintentar audio" else "Descargar audio")
                }
            }
        }
    }
}

// --- Minimal renderer for the markdown subset the server writes ---

sealed interface Block {
    data class Heading(val level: Int, val text: String) : Block
    data class Para(val text: String) : Block
    data class Image(val url: String) : Block
    data class Quote(val text: String) : Block
    data class Item(val marker: String, val text: String) : Block
    data object Rule : Block
}

fun parseMarkdown(md: String, skipImage: String? = null): List<Block> {
    val out = mutableListOf<Block>()
    val para = mutableListOf<String>()
    var skippedTitle = false
    var n = 0
    fun flush() { if (para.isNotEmpty()) { out += Block.Para(para.joinToString("\n")); para.clear() } }
    for (raw in md.lineSequence()) {
        val line = raw.trimEnd()
        val t = line.trim()
        when {
            t.isEmpty() -> flush()
            t == "---" || t == "***" -> { flush(); if (out.isNotEmpty() && out.last() != Block.Rule) out += Block.Rule }
            t.startsWith("#") -> {
                flush()
                val level = t.takeWhile { it == '#' }.length
                if (level == 1 && !skippedTitle) { skippedTitle = true; continue }
                out += Block.Heading(level, t.drop(level).trim())
            }
            Regex("^\\*[^*]+\\*\\s*·\\s*\\[").containsMatchIn(t) -> {}
            Regex("^!\\[[^]]*]\\(([^)\\s]+)\\)$").matches(t) -> {
                flush()
                val url = Regex("\\(([^)\\s]+)\\)").find(t)!!.groupValues[1]
                if (url != skipImage) out += Block.Image(url) // the cover is already shown in the header
            }
            t.startsWith(">") -> { flush(); out += Block.Quote(t.trimStart('>').trim()) }
            Regex("^[-*+]\\s+").containsMatchIn(t) -> { flush(); out += Block.Item("•", t.replaceFirst(Regex("^[-*+]\\s+"), "")) }
            Regex("^\\d+[.)]\\s+").containsMatchIn(t) -> {
                flush(); n = if (out.lastOrNull() is Block.Item) n + 1 else 1
                out += Block.Item("$n.", t.replaceFirst(Regex("^\\d+[.)]\\s+"), ""))
            }
            else -> para += t
        }
    }
    flush()
    while (out.firstOrNull() == Block.Rule) out.removeAt(0)
    return out
}

private val inlineToken = Regex("\\*\\*(.+?)\\*\\*|\\*(.+?)\\*|\\[([^]]+)]\\(([^)]+)\\)|(https?://\\S+)")

fun inline(text: String, link: androidx.compose.ui.graphics.Color): AnnotatedString = buildAnnotatedString {
    val style = TextLinkStyles(SpanStyle(color = link))
    var i = 0
    for (m in inlineToken.findAll(text)) {
        append(text.substring(i, m.range.first))
        val g = m.groupValues
        when {
            g[1].isNotEmpty() -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(g[1]) }
            g[2].isNotEmpty() -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(g[2]) }
            g[3].isNotEmpty() -> withLink(LinkAnnotation.Url(g[4], style)) { append(g[3]) }
            else -> withLink(LinkAnnotation.Url(g[5], style)) { append(g[5].removePrefix("https://").take(40)) }
        }
        i = m.range.last + 1
    }
    append(text.substring(i))
}

@Composable
private fun BlockView(b: Block, link: androidx.compose.ui.graphics.Color) {
    val body = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Serif, fontSize = 18.sp, lineHeight = 29.sp)
    when (b) {
        is Block.Heading -> Text(
            inline(b.text, link), fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold,
            style = if (b.level <= 2) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = 20.dp, bottom = 6.dp),
        )
        is Block.Para -> Text(inline(b.text, link), style = body, modifier = Modifier.padding(vertical = 8.dp))
        is Block.Image -> AsyncImage(
            b.url, null, Modifier.fillMaxWidth().padding(vertical = 10.dp).clip(RoundedCornerShape(10.dp)),
            contentScale = ContentScale.FillWidth,
        )
        is Block.Quote -> Row(Modifier.padding(vertical = 8.dp)) {
            Box(Modifier.width(3.dp).height(24.dp).clip(RoundedCornerShape(2.dp)).background(MaterialTheme.colorScheme.primary))
            Text(
                inline(b.text, link), style = body.copy(fontStyle = FontStyle.Italic),
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 12.dp),
            )
        }
        is Block.Item -> Row(Modifier.padding(vertical = 3.dp)) {
            Text(b.marker, style = body, modifier = Modifier.width(28.dp))
            Text(inline(b.text, link), style = body)
        }
        Block.Rule -> HorizontalDivider(Modifier.padding(vertical = 14.dp))
    }
}
