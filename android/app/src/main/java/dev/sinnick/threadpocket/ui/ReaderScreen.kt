package dev.sinnick.threadpocket.ui

import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import dev.sinnick.threadpocket.data.TextCleaner
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import android.content.Intent
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import dev.sinnick.threadpocket.data.Article
import dev.sinnick.threadpocket.data.AudioMeta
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
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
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

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 48.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item(key = "header") {
                ArticleHeader(a, listState) {
                    ListenCard(player, id, meta, job, onOptions = { sheet = true })
                }
            }
            item(key = "gap") { Spacer(Modifier.height(16.dp)) }
            items(blocks) { b ->
                Box(Modifier.padding(horizontal = 20.dp).widthIn(max = 680.dp).fillMaxWidth()) { BlockView(b, link) }
            }
        }

        ReaderBar(
            title = a.displayTitle, byline = a.byline, subtitle = savedLine(a),
            listState = listState, onBack = onBack,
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

private val CARD_OVERLAP = 34.dp

/**
 * The cover is the background of a rounded header block (after Swiggy Dineout's bill header):
 * bar and title sit on the image, and the listen card floats across its bottom edge.
 */
@Composable
private fun ArticleHeader(a: Article, listState: LazyListState, card: @Composable () -> Unit) {
    fun scrolled() = if (listState.firstVisibleItemIndex == 0) listState.firstVisibleItemScrollOffset.toFloat() else 0f
    val shape = RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp)
    val fallback = Brush.linearGradient(listOf(MaterialTheme.colorScheme.primary, Color(0xFF0B1A2A)))
    Box(Modifier.fillMaxWidth()) {
        Box(
            Modifier.padding(bottom = CARD_OVERLAP).fillMaxWidth().heightIn(min = 380.dp)
                .clip(shape).background(fallback),
        ) {
            a.coverImage?.let {
                AsyncImage(
                    it, null,
                    // a light blur turns the cover (often full of its own text) into a backdrop for ours
                    Modifier.matchParentSize().graphicsLayer { translationY = scrolled() * 0.45f }.blur(3.dp),
                    contentScale = ContentScale.Crop,
                )
            }
            Box(
                Modifier.matchParentSize().background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.62f),
                        0.3f to Color.Black.copy(alpha = 0.2f),
                        0.72f to Color.Black.copy(alpha = 0.5f),
                        1f to Color.Black.copy(alpha = 0.78f),
                    )
                )
            )
            Column(
                Modifier.align(Alignment.BottomStart).statusBarsPadding()
                    .padding(top = BAR_HEIGHT + 40.dp, start = 22.dp, end = 22.dp, bottom = CARD_OVERLAP + 26.dp)
                    .widthIn(max = 680.dp),
            ) {
                Text(
                    (if (a.isArticle) "ARTÍCULO" else "HILO") +
                        (if (a.replyCount > 0) " · ${a.replyCount} RESPUESTAS" else "") + " · ${a.listenMinutes} MIN",
                    style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.75f),
                    letterSpacing = 1.2.sp,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    a.displayTitle, color = Color.White, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.headlineMedium,
                )
            }
        }
        Box(
            Modifier.align(Alignment.BottomCenter).padding(horizontal = 16.dp).widthIn(max = 680.dp).fillMaxWidth(),
        ) { card() }
    }
}

private fun savedLine(a: Article): String {
    val handle = a.author?.takeIf { it.startsWith("@") } ?: ""
    val saved = runCatching { java.time.Instant.parse(a.savedAt).toEpochMilli() }.getOrNull()
    return listOfNotNull(handle.ifBlank { null }, saved?.let { "guardado ${ago(it)}" }).joinToString(" · ")
}

/**
 * Floating back/menu buttons over the cover. As the cover scrolls away the bar turns solid
 * and shows the title. Status bar icons stay light while they sit on the dark cover.
 */
@Composable
private fun ReaderBar(
    title: String, byline: String, subtitle: String, listState: LazyListState, onBack: () -> Unit,
    menu: @Composable (close: () -> Unit) -> Unit,
) {
    val density = LocalDensity.current
    val fadeDistance = with(density) { 220.dp.toPx() }
    val solid by remember {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) 1f
            else (listState.firstVisibleItemScrollOffset / fadeDistance).coerceIn(0f, 1f)
        }
    }
    val dark = isSystemInDarkTheme()
    val activity = LocalActivity.current
    val lightIcons = solid < 0.5f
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
            Box(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Column(Modifier.graphicsLayer { alpha = 1f - (solid / 0.5f).coerceIn(0f, 1f) }) {
                    Text(byline, color = Color.White, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (subtitle.isNotBlank()) Text(
                        subtitle, color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelSmall,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.graphicsLayer { alpha = ((solid - 0.6f) / 0.4f).coerceIn(0f, 1f) },
                )
            }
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

/** Floating card on the header's edge: listen, download, or follow the download. */
@Composable
private fun ListenCard(player: PlayerState, id: String, meta: AudioMeta?, job: AudioWorker.Job?, onOptions: () -> Unit) {
    val ctx = LocalContext.current
    val active = job?.active == true
    val playing = player.currentId == id && player.isPlaying
    val primary = MaterialTheme.colorScheme.primary
    Surface(
        onClick = { if (meta != null) player.playOrToggle(id) else if (!active) onOptions() },
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 10.dp,
        modifier = Modifier.fillMaxWidth().height(CARD_OVERLAP * 2),
    ) {
        Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(CircleShape).background(primary), contentAlignment = Alignment.Center) {
                when {
                    active -> CircularProgressIndicator(
                        progress = { job!!.progress.coerceAtLeast(0.03f) }, color = MaterialTheme.colorScheme.onPrimary,
                        trackColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.25f),
                        strokeWidth = 3.dp, modifier = Modifier.size(28.dp),
                    )
                    meta != null -> Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, tint = MaterialTheme.colorScheme.onPrimary)
                    else -> Icon(Icons.Rounded.ArrowDownward, null, tint = MaterialTheme.colorScheme.onPrimary)
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    when {
                        active && job!!.waitingForNetwork && job.progress == 0f -> "Esperando conexión…"
                        active -> "Generando audio · ${(job!!.progress * 100).toInt()}%"
                        meta != null -> if (playing) "Escuchando" else "Escuchar"
                        job?.error != null -> "Reintentar audio"
                        else -> "Descargar audio"
                    },
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    when {
                        active -> if (job!!.engine == AudioMeta.ENGINE_ELEVEN) "ElevenLabs" else "Voz del teléfono"
                        meta != null -> "Descargado · ${meta.engineLabel}"
                        job?.error != null -> job.error
                        else -> "Para escuchar sin conexión"
                    },
                    style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (job?.error != null && meta == null && !active) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            when {
                active -> TextButton(onClick = { AudioWorker.cancel(ctx, id) }) { Text("Cancelar") }
                meta != null -> IconButton(onClick = onOptions) { Icon(Icons.Rounded.MoreHoriz, "Opciones de la descarga") }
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
    /** A fenced ``` block: prompts, templates, ASCII diagrams. [text] keeps its indentation. */
    data class Code(val text: String, val diagram: Boolean) : Block
    /** A reply saved with the thread; [depth] 1 answers the author, 2 answers that reply, etc. */
    data class Reply(val depth: Int, val name: String, val handle: String, val meta: String, val text: String) : Block
    /** A quoted tweet card (articles embed them); [quoted] is the tweet it quotes, if any. */
    data class Tweet(
        val name: String, val handle: String, val url: String, val date: String, val avatar: String?,
        val text: String, val images: List<String>, val quoted: Tweet?,
    ) : Block
    data class Item(val marker: String, val text: String) : Block
    data object Rule : Block
}

/** Collects a quoted tweet's lines: "> ![](avatar) **Name** [@handle](url) · date", text, "> ![](img)". */
private class TweetBuilder(val depth: Int, val name: String, val handle: String, val url: String, val date: String, val avatar: String?) {
    val text = StringBuilder()
    val images = mutableListOf<String>()
    var quoted: TweetBuilder? = null
    fun add(body: String) {
        val img = imageOnly.matchEntire(body)
        when {
            img != null -> images += img.groupValues[1]
            body.isEmpty() -> if (text.isNotEmpty()) text.append("\n\n")
            else -> text.append(if (text.isEmpty() || text.endsWith("\n")) "" else "\n").append(body)
        }
    }
    fun build(): Block.Tweet = Block.Tweet(name, handle, url, date, avatar, text.toString().trim(), images.toList(), quoted?.build())
}

fun parseMarkdown(md: String, skipImage: String? = null): List<Block> {
    val out = mutableListOf<Block>()
    val para = mutableListOf<String>()
    var skippedTitle = false
    var n = 0
    // Reply being collected: "> **Name** (@handle) · meta" then "> text" lines at the same depth.
    var reply: Block.Reply? = null
    val replyText = StringBuilder()
    var tweet: TweetBuilder? = null
    fun flushReply() {
        reply?.let { out += it.copy(text = replyText.toString().trim()) }
        reply = null; replyText.clear()
        tweet?.let { out += it.build() }
        tweet = null
    }
    fun flush() {
        flushReply()
        if (para.isNotEmpty()) { out += Block.Para(para.joinToString("\n")); para.clear() }
    }
    var code: StringBuilder? = null
    for (raw in md.lineSequence()) {
        val line = raw.trimEnd()
        val t = line.trim()
        if (t.startsWith("```")) {
            val c = code
            if (c == null) { flush(); code = StringBuilder() }
            else {
                val text = c.toString().trimEnd('\n')
                if (text.isNotBlank()) out += Block.Code(text, TextCleaner.isDiagram(text))
                code = null
            }
            continue
        }
        code?.let { it.append(line).append('\n'); continue }
        if (t.startsWith(">")) {
            val prefix = quotePrefix.find(t)!!.value
            val depth = prefix.count { it == '>' }
            val body = t.substring(prefix.length).trim()
            val header = replyHeader.matchEntire(body)
            val tweetHead = tweetHeader.matchEntire(body)
            val current = tweet
            when {
                tweetHead != null -> {
                    val (avatar, name, handle, url, date) = tweetHead.destructured
                    val b = TweetBuilder(depth, name, handle, url, date.trim(), avatar.ifEmpty { null })
                    if (current != null && depth == current.depth + 1 && current.quoted == null) current.quoted = b
                    else { flush(); tweet = b }
                }
                current != null -> {
                    val inner = current.quoted
                    when (depth) {
                        current.depth -> if (inner == null) current.add(body)
                        inner?.depth -> inner.add(body)
                        else -> {}
                    }
                }
                header != null -> {
                    flush()
                    val (name, handle, meta) = header.destructured
                    reply = Block.Reply(depth, name, handle, meta.trim().removePrefix("·").trim(), "")
                }
                reply != null && depth == reply!!.depth ->
                    if (body.isEmpty()) replyText.append("\n\n")
                    else replyText.append(if (replyText.isEmpty() || replyText.endsWith("\n")) "" else "\n").append(body)
                reply != null -> {} // a blank "> >" spacer before a nested reply
                body.isNotEmpty() -> { flush(); out += Block.Quote(body) }
            }
            continue
        }
        if (reply != null || tweet != null) flushReply()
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
            Regex("^[-*+]\\s+").containsMatchIn(t) -> {
                flush()
                val item = t.replaceFirst(Regex("^[-*+]\\s+"), "")
                // Task lists ("- [ ] do this") get a box instead of a bullet.
                val task = Regex("^\\[([ xX])]\\s+").find(item)
                out += if (task != null) Block.Item(if (task.groupValues[1] == " ") "☐" else "☑", item.substring(task.range.last + 1))
                else Block.Item("•", item)
            }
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

private val imageOnly = Regex("^!\\[[^]]*]\\(([^)\\s]+)\\)$")
private val tweetHeader = Regex("^(?:!\\[[^]]*]\\(([^)\\s]+)\\)\\s*)?\\*\\*(.+?)\\*\\*\\s*\\[@(\\w+)]\\(([^)\\s]+)\\)\\s*(?:·\\s*(.*))?$")
private val quotePrefix = Regex("^(?:>\\s?)+")
private val replyHeader = Regex("^\\*\\*(.+?)\\*\\*\\s*\\(@(\\w+)\\)(.*)$")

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
        is Block.Code -> Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
        ) {
            val style = MaterialTheme.typography.bodySmall.copy(
                fontFamily = FontFamily.Monospace, fontSize = if (b.diagram) 11.sp else 13.sp,
                lineHeight = if (b.diagram) 15.sp else 19.sp,
            )
            // Diagrams keep their columns and scroll sideways; prompts and templates wrap.
            if (b.diagram) {
                Box(Modifier.horizontalScroll(rememberScrollState()).padding(14.dp)) {
                    Text(b.text, style = style, softWrap = false)
                }
            } else {
                SelectionContainer { Text(b.text, style = style, modifier = Modifier.padding(14.dp)) }
            }
        }
        is Block.Quote -> Row(Modifier.padding(vertical = 8.dp)) {
            Box(Modifier.width(3.dp).height(24.dp).clip(RoundedCornerShape(2.dp)).background(MaterialTheme.colorScheme.primary))
            Text(
                inline(b.text, link), style = body.copy(fontStyle = FontStyle.Italic),
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 12.dp),
            )
        }
        is Block.Tweet -> TweetCard(b, link, nested = false)
        is Block.Reply -> Row(
            Modifier.padding(start = (16 * (b.depth - 1)).dp, top = if (b.depth == 1) 14.dp else 6.dp, bottom = 4.dp)
                .height(IntrinsicSize.Min),
        ) {
            Box(
                Modifier.width(2.dp).fillMaxHeight().clip(RoundedCornerShape(1.dp))
                    .background(if (b.depth == 1) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant),
            )
            Column(Modifier.padding(start = 12.dp)) {
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)) { append(b.name) }
                        append("  @${b.handle}")
                        if (b.meta.isNotEmpty()) append(" · ${b.meta}")
                    },
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    inline(b.text, link), style = body.copy(fontSize = 16.sp, lineHeight = 25.sp),
                    modifier = Modifier.padding(top = 3.dp),
                )
            }
        }
        is Block.Item -> Row(Modifier.padding(vertical = 3.dp)) {
            Text(b.marker, style = body, modifier = Modifier.width(28.dp))
            Text(inline(b.text, link), style = body)
        }
        Block.Rule -> HorizontalDivider(Modifier.padding(vertical = 14.dp))
    }
}

@Composable
private fun TweetCard(t: Block.Tweet, link: Color, nested: Boolean) {
    val uri = LocalUriHandler.current
    Surface(
        shape = RoundedCornerShape(if (nested) 12.dp else 16.dp),
        color = Color.Transparent,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().padding(vertical = if (nested) 0.dp else 10.dp),
    ) {
        Column(Modifier.clickable { runCatching { uri.openUri(t.url) } }.padding(if (nested) 12.dp else 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (t.avatar != null) {
                    AsyncImage(
                        t.avatar, null, Modifier.size(if (nested) 22.dp else 32.dp).clip(CircleShape),
                        contentScale = ContentScale.Crop,
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)) { append(t.name) }
                        append("  @${t.handle}")
                        if (t.date.isNotEmpty()) append(" · ${t.date}")
                    },
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            if (t.text.isNotEmpty()) {
                Text(
                    inline(t.text, link),
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = if (nested) 14.sp else 15.sp, lineHeight = if (nested) 20.sp else 22.sp),
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            for (img in t.images) {
                AsyncImage(
                    img, null,
                    Modifier.fillMaxWidth().padding(top = 10.dp).heightIn(max = 360.dp).clip(RoundedCornerShape(12.dp)),
                    contentScale = ContentScale.Crop,
                )
            }
            t.quoted?.let {
                Spacer(Modifier.height(10.dp))
                TweetCard(it, link, nested = true)
            }
        }
    }
}
