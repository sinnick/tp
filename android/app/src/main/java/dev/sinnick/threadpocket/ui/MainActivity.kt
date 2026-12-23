package dev.sinnick.threadpocket.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import dev.sinnick.threadpocket.App
import dev.sinnick.threadpocket.audio.AudioWorker
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val player by lazy { PlayerState(this) }
    private var sharedUrl by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        handleIntent(intent)
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)

        setContent {
            ThreadPocketTheme {
                AppRoot(application as App, player, sharedUrl) { sharedUrl = null }
            }
        }
    }

    override fun onStart() { super.onStart(); player.connect() }
    override fun onStop() { player.release(); super.onStop() }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        val text = intent.getStringExtra(Intent.EXTRA_TEXT) ?: return
        sharedUrl = Regex("https?://\\S+").find(text)?.value
    }
}

@Composable
private fun AppRoot(app: App, player: PlayerState, sharedUrl: String?, onSharedHandled: () -> Unit) {
    // null = list, "settings", or an article id
    var screen by rememberSaveable { mutableStateOf<String?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val jobs by remember { AudioWorker.jobs(app) }.collectAsState(initial = emptyMap())

    BackHandler(enabled = screen != null) { screen = null }

    LaunchedEffect(Unit) {
        app.repo.sync().onFailure {
            if (app.repo.articles.value.isNotEmpty()) snackbar.showSnackbar("Sin conexión: mostrando lo guardado")
            else snackbar.showSnackbar("No pude sincronizar: ${it.message}")
        }
    }
    // null = closed; otherwise the dialog is open with this URL prefilled ("" from the + button).
    var addUrl by rememberSaveable { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(sharedUrl) {
        val url = sharedUrl ?: return@LaunchedEffect
        onSharedHandled()
        screen = null
        addUrl = url
    }
    // Keep the progress bar moving while audio plays.
    LaunchedEffect(player.isPlaying) {
        while (player.isPlaying) { player.refresh(); delay(500) }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = { PlayerBar(player, onOpen = { screen = it }) },
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(pad)) {
            AnimatedContent(screen, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "screen") { s ->
                when (s) {
                    null -> ListScreen(
                        app, player, jobs, snackbar,
                        onOpen = { screen = it }, onSettings = { screen = "settings" }, onAdd = { addUrl = "" },
                    )
                    "settings" -> SettingsScreen(app, snackbar, onBack = { screen = null })
                    else -> ReaderScreen(app, player, s, jobs[s], snackbar, onBack = { screen = null })
                }
            }
        }
    }

    addUrl?.let { initial ->
        AddUrlDialog(initial, app.settings.withReplies, onDismiss = { addUrl = null }) { url, replies ->
            addUrl = null
            app.settings.withReplies = replies
            scope.launch {
                launch { snackbar.showSnackbar(if (replies) "Guardando con respuestas…" else "Guardando…", duration = SnackbarDuration.Indefinite) }
                val result = app.repo.save(url, replies)
                snackbar.currentSnackbarData?.dismiss()
                result
                    .onSuccess { snackbar.showSnackbar(it.message) }
                    .onFailure { snackbar.showSnackbar("No se pudo guardar: ${it.message}") }
            }
        }
    }
}
