package com.boblixian.sketchvideo.presentation

import android.app.ActivityManager
import android.content.Context
import android.os.StatFs
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class CatalogModel(
    val id: String,
    val name: String,
    val description: String,
    val tasks: String,
    val sizeBytes: Long,
    val ramMb: Int,
    val license: String,
    val url: String,
)

private val catalogs = listOf(
    CatalogModel(
        "qwen25-05b",
        "Qwen2.5 0.5B Instruct",
        "Маленькая универсальная чат-модель для сценариев и кратких ответов.",
        "Сценарии, описание сцен, AI-помощник",
        398_458_880L,
        1_800,
        "Apache 2.0",
        "https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/qwen2.5-0.5b-instruct-q4_k_m.gguf?download=true",
    ),
    CatalogModel(
        "tinyllama-11b",
        "TinyLlama 1.1B Chat",
        "Компактная модель чата для ARM64 с умеренным объёмом памяти.",
        "Сценарии, редактирование текста, AI-помощник",
        668_000_000L,
        3_000,
        "Apache 2.0",
        "https://huggingface.co/TheBloke/TinyLlama-1.1B-Chat-v1.0-GGUF/resolve/main/tinyllama-1.1b-chat-v1.0.Q4_K_M.gguf?download=true",
    ),
)

@Composable
fun ModelCatalogScreen(modifier: Modifier = Modifier, onError: (String) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var refresh by remember { mutableStateOf(0) }
    val downloads = remember { mutableMapOf<String, DownloadState>() }
    var downloadStates by remember { mutableStateOf<Map<String, DownloadState>>(emptyMap()) }

    fun publish() {
        downloadStates = downloads.mapValues { it.value.copy() }
    }

    fun directory() = File(context.filesDir, "models").apply { mkdirs() }

    Column(modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Text("Модели ИИ", fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Text(
            "Настоящие GGUF-модели из проверенных Hugging Face репозиториев.",
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = .68f),
        )
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
            label = { Text("Поиск моделей") },
            singleLine = true,
        )
        val visible = catalogs.filter {
            query.isBlank() || (it.name + it.tasks + it.description).contains(query, ignoreCase = true)
        }
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(visible, key = { it.id }) { model ->
                val state = downloadStates[model.id]
                val file = File(directory(), "${model.id}.gguf")
                val partial = File(directory(), "${model.id}.part")
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(model.name, fontWeight = FontWeight.SemiBold)
                        Text(model.description, fontSize = 13.sp)
                        Text("Задачи: ${model.tasks}", fontSize = 12.sp)
                        Text(
                            "${humanSize(model.sizeBytes)} · RAM ≈ ${humanSize(model.ramMb * 1024L * 1024L)} · ${model.license}",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = .68f),
                        )
                        val available = StatFs(directory().absolutePath).availableBytes
                        if (model.sizeBytes + 128 * 1024 * 1024 > available) {
                            Text("Недостаточно свободного места", color = MaterialTheme.colorScheme.error)
                        }
                        when {
                            file.exists() -> {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("Установлена", Modifier.weight(1f), color = MaterialTheme.colorScheme.secondary)
                                    TextButton(onClick = {
                                        if (!file.delete()) onError("Не удалось удалить модель.") else {
                                            refresh++
                                            publish()
                                        }
                                    }) { Text("Удалить") }
                                }
                            }
                            state?.status == DownloadStatus.DOWNLOADING -> {
                                LinearProgressIndicator(
                                    progress = { state.progress },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Text("${(state.progress * 100).toInt()}%")
                                Row {
                                    TextButton(onClick = {
                                        downloads[model.id] = state.copy(status = DownloadStatus.PAUSED)
                                        publish()
                                    }) { Text("Пауза") }
                                    TextButton(onClick = {
                                        downloads[model.id] = state.copy(status = DownloadStatus.CANCELLED)
                                        publish()
                                        partial.delete()
                                    }) { Text("Отменить") }
                                }
                            }
                            state?.status == DownloadStatus.PAUSED -> {
                                Row {
                                    Text("Загрузка приостановлена", Modifier.weight(1f))
                                    TextButton(onClick = {
                                        val resumed = state.copy(status = DownloadStatus.DOWNLOADING)
                                        downloads[model.id] = resumed
                                        publish()
                                        scope.launch { downloadModel(context, model, downloads, ::publish, onError) }
                                    }) { Text("Продолжить") }
                                }
                            }
                            else -> {
                                Button(
                                    onClick = {
                                        val state0 = DownloadState(status = DownloadStatus.DOWNLOADING)
                                        downloads[model.id] = state0
                                        publish()
                                        scope.launch { downloadModel(context, model, downloads, ::publish, onError) }
                                    },
                                    enabled = model.sizeBytes + 128 * 1024 * 1024 <= available,
                                ) { Text("Скачать") }
                            }
                        }
                    }
                }
            }
            item {
                val root = directory()
                val used = root.listFiles()?.sumOf { it.length() } ?: 0L
                Text("Занято моделями: ${humanSize(used)}", Modifier.padding(vertical = 12.dp))
            }
        }
    }
}

private enum class DownloadStatus { DOWNLOADING, PAUSED, CANCELLED, FAILED }

private data class DownloadState(
    val status: DownloadStatus = DownloadStatus.DOWNLOADING,
    val progress: Float = 0f,
)

private suspend fun downloadModel(
    context: Context,
    model: CatalogModel,
    states: MutableMap<String, DownloadState>,
    publish: () -> Unit,
    onError: (String) -> Unit,
) = withContext(Dispatchers.IO) {
    val directory = File(context.filesDir, "models").apply { mkdirs() }
    val part = File(directory, "${model.id}.part")
    val output = File(directory, "${model.id}.gguf")
    var connection: HttpURLConnection? = null
    try {
        val existing = if (part.exists()) part.length() else 0L
        connection = (URL(model.url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 60_000
            instanceFollowRedirects = true
            if (existing > 0) setRequestProperty("Range", "bytes=$existing-")
        }
        val statusCode = connection.responseCode
        if (statusCode !in 200..299) throw IllegalStateException("Сервер вернул HTTP $statusCode.")
        val append = existing > 0 && statusCode == 206
        val expected = existing + connection.contentLengthLong.coerceAtLeast(0L)
        val total = if (append && expected > 0) expected else connection.contentLengthLong.coerceAtLeast(model.sizeBytes)
        val input = connection.inputStream
        val outputStream = if (append) {
            FileOutputStream(part, true).buffered()
        } else {
            FileOutputStream(part, false).buffered()
        }
        input.buffered().use { source ->
            outputStream.use { destination ->
                var downloaded = if (append) existing else 0L
                val buffer = ByteArray(256 * 1024)
                while (isActive) {
                    val state = states[model.id] ?: break
                    if (state.status == DownloadStatus.CANCELLED) break
                    if (state.status == DownloadStatus.PAUSED) {
                        withContext(Dispatchers.Main) { delay(150) }
                        continue
                    }
                    val count = source.read(buffer)
                    if (count < 0) break
                    if (count == 0) continue
                    destination.write(buffer, 0, count)
                    downloaded += count
                    states[model.id] = DownloadState(
                        DownloadStatus.DOWNLOADING,
                        (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f),
                    )
                    withContext(Dispatchers.Main) { publish() }
                    if (downloaded >= total) break
                }
            }
        }
        val state = states[model.id]
        if (state?.status == DownloadStatus.CANCELLED) return@withContext
        if (state?.status == DownloadStatus.PAUSED) return@withContext
        if (part.length() < 1024) throw IllegalStateException("Файл модели повреждён или загрузился неполностью.")
        if (!part.renameTo(output)) throw IllegalStateException("Не удалось сохранить загруженную модель.")
        states[model.id] = DownloadState(DownloadStatus.DOWNLOADING, 1f)
        withContext(Dispatchers.Main) { publish() }
    } catch (error: Exception) {
        states[model.id] = DownloadState(DownloadStatus.FAILED, 0f)
        withContext(Dispatchers.Main) {
            publish()
            onError(error.message ?: "Не удалось скачать модель.")
        }
    } finally {
        connection?.disconnect()
    }
}

private fun humanSize(bytes: Long): String {
    val units = arrayOf("Б", "КБ", "МБ", "ГБ")
    var value = bytes.toDouble()
    var unit = 0
    while (value >= 1024 && unit < units.lastIndex) {
        value /= 1024
        unit++
    }
    return if (unit == 0) "${bytes.toLong()} ${units[unit]}" else "%.1f ${units[unit]}".format(value)
}
