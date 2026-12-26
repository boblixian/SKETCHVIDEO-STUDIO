package com.boblixian.sketchvideo.presentation

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.activity.ComponentActivity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.boblixian.sketchvideo.ai.AiManager
import com.boblixian.sketchvideo.ai.AiProvider
import com.boblixian.sketchvideo.domain.ScriptRequest

@Composable
fun AiSettingsScreen(aiManager: AiManager, modifier: Modifier = Modifier, onError: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var provider by remember { mutableStateOf(aiManager.provider()) }
    var endpoint by remember { mutableStateOf(aiManager.endpoint().ifBlank { defaultEndpoint(provider) }) }
    var model by remember { mutableStateOf(aiManager.model()) }
    var apiKey by remember { mutableStateOf("") }
    var testing by remember { mutableStateOf(false) }
    var discovering by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var models by remember { mutableStateOf<List<String>>(emptyList()) }
    var showClear by remember { mutableStateOf(false) }

    Column(
        modifier.fillMaxSize().padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Spacer(Modifier.size(20.dp))
        Text("AI connections", fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Text(
            "Choose explicitly where prompts are sent. The offline writer never uses a network or API key.",
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = .68f),
        )
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Язык интерфейса", fontWeight = FontWeight.SemiBold)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(
                                selected = AppLanguageStore.get(context) == AppLanguage.RU,
                                onClick = {
                                    AppLanguageStore.set(context, AppLanguage.RU)
                                    (context as? ComponentActivity)?.recreate()
                                },
                            )
                            Text("Русский")
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(
                                selected = AppLanguageStore.get(context) == AppLanguage.EN,
                                onClick = {
                                    AppLanguageStore.set(context, AppLanguage.EN)
                                    (context as? ComponentActivity)?.recreate()
                                },
                            )
                            Text("English")
                        }
                    }
                }
            }
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Provider", fontWeight = FontWeight.SemiBold)
                        AiProvider.entries.forEach { item ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(
                                    selected = provider == item,
                                    onClick = {
                                        provider = item
                                        endpoint = defaultEndpoint(item)
                                        status = null
                                    },
                                )
                                Column {
                                    Text(providerLabel(item))
                                    Text(providerHint(item), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .6f))
                                }
                            }
                        }
                    }
                }
            }
            if (provider != AiProvider.OFFLINE) {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Connection", fontWeight = FontWeight.SemiBold)
                            OutlinedTextField(
                                endpoint,
                                { endpoint = it },
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text("Server URL") },
                                singleLine = true,
                            )
                            OutlinedTextField(
                                model,
                                { model = it },
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text("Model name") },
                                singleLine = true,
                            )
                            if (provider != AiProvider.OLLAMA) {
                                OutlinedTextField(
                                    apiKey,
                                    { apiKey = it },
                                    modifier = Modifier.fillMaxWidth(),
                                    label = { Text(if (aiManager.hasApiKey(provider)) "API key (saved securely; blank keeps it)" else "API key") },
                                    visualTransformation = PasswordVisualTransformation(),
                                    singleLine = true,
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        aiManager.configure(provider, endpoint, model, apiKey)
                                        apiKey = ""
                                        testing = true
                                        status = null
                                        scope.launch {
                                            try {
                                                status = aiManager.testConnection()
                                            } catch (exception: Exception) {
                                                status = exception.message ?: "Connection test failed."
                                            } finally {
                                                testing = false
                                            }
                                        }
                                    },
                                    enabled = !testing && !discovering,
                                ) { Text(if (testing) "Checking…" else "Test & save") }
                                if (provider == AiProvider.OLLAMA || provider == AiProvider.OPENAI_COMPATIBLE) {
                                    OutlinedButton(
                                        onClick = {
                                            aiManager.configure(provider, endpoint, model, apiKey)
                                            apiKey = ""
                                            discovering = true
                                            scope.launch {
                                                try {
                                                    models = aiManager.discoverModels()
                                                    status = "Found ${models.size} available model(s)."
                                                } catch (exception: Exception) {
                                                    status = exception.message ?: "Model discovery failed."
                                                } finally {
                                                    discovering = false
                                                }
                                            }
                                        },
                                        enabled = !discovering && !testing,
                                    ) { Text(if (discovering) "Finding…" else "Find models") }
                                }
                            }
                            models.forEach { found ->
                                TextButton(onClick = { model = found }) { Text(found) }
                            }
                            status?.let { Text(it, color = if (it.contains("success", true) || it.contains("found", true) || it.contains("ready", true)) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error) }
                            if (aiManager.hasApiKey(provider)) {
                                TextButton(onClick = { showClear = true }) { Text("Remove saved connection and key") }
                            }
                        }
                    }
                }
            } else {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Offline Script Writer", fontWeight = FontWeight.SemiBold)
                            Text("Creates an editable scene outline on-device with no account, model download, network access, or subscription. This is a lightweight template writer, not a local language model.", color = MaterialTheme.colorScheme.onSurface.copy(alpha = .7f))
                        }
                    }
                }
            }
            item { LocalModelStorage(context, onError) }
            item {
                Text(
                    "Cloud requests are sent only to the provider you select. API keys are encrypted with an Android Keystore-backed AES-GCM key.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = .6f),
                )
            }
        }
    }
    if (showClear) {
        AlertDialog(
            onDismissRequest = { showClear = false },
            title = { Text("Remove AI connection?") },
            text = { Text("The saved endpoint, model, and encrypted API key will be removed from this device.") },
            confirmButton = {
                Button(onClick = {
                    aiManager.clear()
                    provider = AiProvider.OFFLINE
                    endpoint = defaultEndpoint(provider)
                    model = ""
                    status = null
                    showClear = false
                }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { showClear = false }) { Text("Keep") } },
        )
    }
}

@Composable
fun AssistantScreen(aiManager: AiManager, modifier: Modifier = Modifier, onError: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var prompt by remember { mutableStateOf("") }
    var response by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(false) }
    Column(
        modifier.fillMaxSize().padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Spacer(Modifier.size(20.dp))
        Text("AI assistant", fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Text("Current source: ${providerLabel(aiManager.provider())}", color = MaterialTheme.colorScheme.primary)
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(16.dp)) {
                Text(response ?: "Ask for a scene idea, an explanation, or a whiteboard script outline.", lineHeight = 24.sp)
            }
        }
        Spacer(Modifier.weight(1f))
        OutlinedTextField(
            value = prompt,
            onValueChange = { prompt = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("What are you making a video about?") },
            minLines = 2,
        )
        Button(
            onClick = {
                scope.launch {
                    working = true
                    try {
                        val result = aiManager.writeScript(ScriptRequest("Assistant", prompt, sceneCount = 1))
                        response = result.first().narration
                    } catch (exception: Exception) {
                        onError(exception.message ?: "Assistant request failed.")
                    } finally {
                        working = false
                    }
                }
            },
            enabled = prompt.isNotBlank() && !working,
            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
        ) {
            if (working) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            else Text("Generate with ${providerLabel(aiManager.provider())}")
        }
    }
}

@Composable
private fun LocalModelStorage(context: Context, onError: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableStateOf(0) }
    var importing by remember { mutableStateOf(false) }
    val models = remember(refresh) { modelDirectory(context).listFiles()?.filter { it.isFile }?.sortedBy { it.name }.orEmpty() }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            importing = true
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        val name = uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':')
                            ?.takeIf { it.endsWith(".gguf", true) }
                            ?: throw IllegalArgumentException("Select a .gguf model file.")
                        val destination = uniqueFile(modelDirectory(context), name)
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            destination.outputStream().buffered().use { output -> input.copyTo(output) }
                        } ?: throw IllegalStateException("Could not open the selected model file.")
                    }
                    refresh++
                } catch (exception: Exception) {
                    onError(exception.message ?: "Model import failed.")
                } finally {
                    importing = false
                }
            }
        }
    }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Local model files", fontWeight = FontWeight.SemiBold)
            Text(
                "GGUF storage and size estimates are provided for preparation only. A llama.cpp inference runtime is not included in this Android build, so imported files cannot currently run as an on-device model.",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = .68f),
            )
            OutlinedButton(onClick = { picker.launch(arrayOf("application/octet-stream", "*/*")) }, enabled = !importing) {
                Text(if (importing) "Importing…" else "Import GGUF model")
            }
            models.forEach { file ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(file.name, maxLines = 1)
                        val mib = file.length() / (1024.0 * 1024.0)
                        Text(
                            "${"%.1f".format(mib)} MiB · about ${"%.1f".format(mib * 1.2)} MiB memory",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = .6f),
                        )
                    }
                    TextButton(onClick = {
                        if (!file.delete()) onError("Could not remove ${file.name}.") else refresh++
                    }) { Text("Remove") }
                }
            }
        }
    }
}

private fun modelDirectory(context: Context): File = File(context.filesDir, "models").apply { mkdirs() }

private fun uniqueFile(directory: File, original: String): File {
    val safeName = original.replace(Regex("[^A-Za-z0-9._-]"), "_")
    var candidate = File(directory, safeName)
    var suffix = 1
    while (candidate.exists()) {
        val base = safeName.substringBeforeLast('.')
        val extension = safeName.substringAfterLast('.', "")
        candidate = File(directory, "$base-$suffix${if (extension.isBlank()) "" else ".$extension"}")
        suffix++
    }
    return candidate
}

private fun providerLabel(provider: AiProvider): String = when (provider) {
    AiProvider.OFFLINE -> "Offline writer"
    AiProvider.OPENAI_COMPATIBLE -> "OpenAI-compatible"
    AiProvider.OLLAMA -> "Ollama server"
    AiProvider.GEMINI -> "Google Gemini"
    AiProvider.ANTHROPIC -> "Anthropic Claude"
}

private fun providerHint(provider: AiProvider): String = when (provider) {
    AiProvider.OFFLINE -> "On-device outline templates · no model or key"
    AiProvider.OPENAI_COMPATIBLE -> "OpenAI, OpenRouter, or a custom HTTPS endpoint"
    AiProvider.OLLAMA -> "Your Ollama server on a local network"
    AiProvider.GEMINI -> "Google Generative Language API"
    AiProvider.ANTHROPIC -> "Anthropic Messages API"
}

private fun defaultEndpoint(provider: AiProvider): String = when (provider) {
    AiProvider.OFFLINE -> ""
    AiProvider.OPENAI_COMPATIBLE -> "https://api.openai.com"
    AiProvider.OLLAMA -> "http://192.168.1.10:11434"
    AiProvider.GEMINI -> "https://generativelanguage.googleapis.com"
    AiProvider.ANTHROPIC -> "https://api.anthropic.com"
}
