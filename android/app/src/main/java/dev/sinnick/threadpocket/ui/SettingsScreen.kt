package dev.sinnick.threadpocket.ui

import android.content.Intent
import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.sinnick.threadpocket.App
import dev.sinnick.threadpocket.BuildConfig
import dev.sinnick.threadpocket.audio.ElevenLabs
import dev.sinnick.threadpocket.data.Settings
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(app: App, snackbar: SnackbarHostState, onBack: () -> Unit) {
    val s = app.settings
    val ctx = LocalContext.current
    val metas by app.audio.metas.collectAsStateWithLifecycle()
    var baseUrl by remember { mutableStateOf(s.baseUrl) }
    var key by remember { mutableStateOf(s.elevenKey) }
    var model by remember { mutableStateOf(s.model) }
    var voiceName by remember { mutableStateOf(s.voiceName) }
    var sub by remember { mutableStateOf<ElevenLabs.Subscription?>(null) }
    var subError by remember { mutableStateOf<String?>(null) }
    var voices by remember { mutableStateOf<List<ElevenLabs.Voice>>(emptyList()) }
    var pickVoice by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var size by remember { mutableLongStateOf(app.audio.sizeBytes()) }

    DisposableEffect(Unit) {
        onDispose { s.baseUrl = baseUrl; s.elevenKey = key }
    }
    LaunchedEffect(key) {
        subError = null
        runCatching { app.eleven.subscription(key) }.onSuccess { sub = it }.onFailure { sub = null; subError = it.message }
    }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Ajustes") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Volver") } },
        )
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp)) {
            Section("Servidor")
            OutlinedTextField(baseUrl, { baseUrl = it }, label = { Text("URL de Thread Pocket") }, singleLine = true, modifier = Modifier.fillMaxWidth())

            Section("ElevenLabs")
            OutlinedTextField(
                key, { key = it }, label = { Text("API key") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(6.dp))
            Text(
                when {
                    sub != null -> "Te quedan %,d de %,d créditos. Se renuevan el %s.".es(
                        sub!!.remaining, sub!!.limit, DateFormat.getDateInstance().format(Date(sub!!.resetUnix * 1000)),
                    )
                    subError != null -> subError!!
                    else -> "Consultando saldo…"
                },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            Text("Modelo", style = MaterialTheme.typography.labelLarge)
            ModelOption("Flash v2.5", "Gasta la mitad de créditos. Suena muy bien para artículos.", model == Settings.MODEL_FLASH) {
                model = Settings.MODEL_FLASH; s.model = model
            }
            ModelOption("Multilingual v2", "Mejor entonación, el doble de créditos.", model == Settings.MODEL_QUALITY) {
                model = Settings.MODEL_QUALITY; s.model = model
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Voz", style = MaterialTheme.typography.labelLarge)
                    Text(voiceName, style = MaterialTheme.typography.bodyMedium)
                }
                OutlinedButton(onClick = { pickVoice = true }) { Text("Cambiar") }
            }

            Section("Voz del teléfono")
            Text(
                "Usa el motor de texto a voz de Android. Para mejor calidad, elegí Google y bajá la voz en alta calidad para inglés y español.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = {
                runCatching { ctx.startActivity(Intent("com.android.settings.TTS_SETTINGS")) }
            }) { Text("Abrir ajustes de voz de Android") }

            Section("Descargas")
            Text(
                "${metas.size} audios · ${Formatter.formatShortFileSize(ctx, size)}",
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = { confirmClear = true }, enabled = metas.isNotEmpty()) { Text("Borrar todos los audios") }

            Spacer(Modifier.height(32.dp))
            Text("Thread Pocket ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(24.dp))
        }
    }

    if (pickVoice) {
        LaunchedEffect(Unit) {
            runCatching { app.eleven.voices(key) }.onSuccess { voices = it }.onFailure { snackbar.showSnackbar("No pude cargar las voces: ${it.message}") }
        }
        AlertDialog(
            onDismissRequest = { pickVoice = false },
            title = { Text("Elegí una voz") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (voices.isEmpty()) Text("Cargando…")
                    voices.forEach { v ->
                        Column(
                            Modifier.fillMaxWidth().clickable {
                                s.voiceId = v.id; s.voiceName = v.name.substringBefore(" - "); voiceName = s.voiceName; pickVoice = false
                            }.padding(vertical = 10.dp),
                        ) {
                            Text(v.name, style = MaterialTheme.typography.bodyLarge)
                            if (v.description.isNotBlank()) Text(v.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        HorizontalDivider()
                    }
                }
            },
            confirmButton = { TextButton(onClick = { pickVoice = false }) { Text("Cerrar") } },
        )
    }

    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("¿Borrar todos los audios?") },
        text = { Text("Los artículos quedan. Los audios de ElevenLabs habría que volver a pagarlos para regenerarlos.") },
        confirmButton = { TextButton(onClick = { app.audio.deleteAll(); size = 0; confirmClear = false }) { Text("Borrar") } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancelar") } },
    )
}

@Composable
private fun Section(title: String) {
    Spacer(Modifier.height(20.dp))
    Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun ModelOption(title: String, subtitle: String, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected, onClick)
        Column {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
