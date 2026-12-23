package com.boblixian.sketchvideo.presentation

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.RectF
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import java.util.UUID
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.boblixian.sketchvideo.ai.AiManager
import com.boblixian.sketchvideo.data.ProjectEntity
import com.boblixian.sketchvideo.data.ProjectRepository
import com.boblixian.sketchvideo.domain.DrawingStyle
import com.boblixian.sketchvideo.domain.SceneLayout
import com.boblixian.sketchvideo.domain.ScriptRequest
import com.boblixian.sketchvideo.domain.StudioScene
import com.boblixian.sketchvideo.rendering.VideoExportWorker

@Composable
fun ProjectEditor(projectId: String, repository: ProjectRepository, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val aiManager = remember(context) { AiManager(context) }
    val workManager = remember(context) { WorkManager.getInstance(context) }
    var project by remember { mutableStateOf<ProjectEntity?>(null) }
    var scenes by remember { mutableStateOf<List<StudioScene>>(emptyList()) }
    var selected by remember { mutableStateOf<StudioScene?>(null) }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var workId by remember { mutableStateOf<UUID?>(null) }
    var workInfo by remember { mutableStateOf<WorkInfo?>(null) }
    var imageTarget by remember { mutableStateOf<String?>(null) }
    var saveStatus by remember { mutableStateOf("Saved") }
    var saveRevision by remember { mutableStateOf(0) }
    val saveMutex = remember { Mutex() }

    LaunchedEffect(projectId) {
        try {
            project = repository.get(projectId)
            val loaded = project
            if (loaded == null) {
                onBack()
            } else {
                scenes = repository.scenes(loaded)
            }
        } catch (exception: Exception) {
            error = exception.message ?: "Could not load project."
        } finally {
            loading = false
        }
    }
    LaunchedEffect(workId) {
        workId?.let { id ->
            workManager.getWorkInfoByIdFlow(id).collect { workInfo = it }
        }
    }

    fun saveScenes(updated: List<StudioScene>) {
        scenes = updated
        val current = project ?: return
        val revision = ++saveRevision
        saveStatus = "Saving…"
        scope.launch {
            try {
                saveMutex.withLock { repository.saveScenes(current, updated) }
                if (revision == saveRevision) saveStatus = "Saved"
            } catch (exception: Exception) {
                if (revision == saveRevision) {
                    saveStatus = "Save failed"
                    error = exception.message ?: "Could not save scene changes."
                }
            }
        }
    }
    fun saveProject(updated: ProjectEntity) {
        project = updated
        val revision = ++saveRevision
        saveStatus = "Saving…"
        scope.launch {
            try {
                saveMutex.withLock { repository.save(updated) }
                if (revision == saveRevision) saveStatus = "Saved"
            } catch (exception: Exception) {
                if (revision == saveRevision) {
                    saveStatus = "Save failed"
                    error = exception.message ?: "Could not save the project."
                }
            }
        }
    }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            val target = imageTarget
            try {
                uris.forEach { uri ->
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                }
            } catch (exception: SecurityException) {
                error = exception.message ?: "Could not retain access to the selected image."
                return@rememberLauncherForActivityResult
            }
            val startAt = scenes.indexOfFirst { it.id == target }.coerceAtLeast(0)
            var index = startAt
            val updated = scenes.toMutableList()
            uris.forEach { uri ->
                if (updated.isEmpty()) {
                    updated += StudioScene(UUID.randomUUID().toString(), "Scene 1", "", uri.toString(), layout = SceneLayout.IMAGE_ONLY)
                    index = 1
                } else {
                    if (index >= updated.size) updated += StudioScene(UUID.randomUUID().toString(), "Scene ${index + 1}", "")
                    updated[index] = updated[index].copy(
                        imageUri = uri.toString(),
                        layout = if (updated[index].layout == SceneLayout.TEXT_ONLY) SceneLayout.TEXT_AND_IMAGE else updated[index].layout,
                    )
                    index++
                }
            }
            saveScenes(updated)
        }
    }
    val outputPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("video/mp4")) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            } catch (exception: SecurityException) {
                error = exception.message ?: "Could not retain access to the export destination."
                return@rememberLauncherForActivityResult
            }
            val request = OneTimeWorkRequestBuilder<VideoExportWorker>()
                .setInputData(
                    workDataOf(
                        VideoExportWorker.KEY_PROJECT_ID to projectId,
                        VideoExportWorker.KEY_OUTPUT_URI to uri.toString(),
                    ),
                )
                .build()
            workId = request.id
            workManager.enqueue(request)
        }
    }

    if (loading) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            CircularProgressIndicator()
        }
        return
    }
    val current = project ?: return
    Scaffold { innerPadding ->
        Column(
            Modifier.fillMaxSize().padding(innerPadding).padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onBack) { Text("← Projects") }
                Spacer(Modifier.weight(1f))
                Text(saveStatus.uppercase(), color = if (saveStatus == "Save failed") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
            OutlinedTextField(
                value = current.title,
                onValueChange = { saveProject(current.copy(title = it)) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Project title") },
                singleLine = true,
            )
            OutlinedTextField(
                value = current.topic,
                onValueChange = { saveProject(current.copy(topic = it)) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Topic") },
                singleLine = true,
            )
            Text("Preview", fontWeight = FontWeight.SemiBold)
            PreviewCard(scenes.firstOrNull())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = {
                        scope.launch {
                            busy = true
                            try {
                                val generated = aiManager.writeScript(
                                    ScriptRequest(current.title, current.topic, sceneCount = 4),
                                )
                                saveScenes(scenes + generated)
                            } catch (exception: Exception) {
                                error = exception.message ?: "Script generation failed."
                            } finally {
                                busy = false
                            }
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.weight(1f),
                ) { Text(if (busy) "Writing…" else "✦  Draft script") }
                OutlinedButton(onClick = { imageTarget = scenes.lastOrNull()?.id; imagePicker.launch(arrayOf("image/png", "image/jpeg", "image/webp")) }) {
                    Text("＋ Image")
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Scenes", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                TextButton(onClick = {
                    saveScenes(scenes + StudioScene(UUID.randomUUID().toString(), "Scene ${scenes.size + 1}", ""))
                }) { Text("＋ Add scene") }
            }
            if (scenes.isEmpty()) {
                Text("Add a scene or draft a script to get started.", color = MaterialTheme.colorScheme.onSurface.copy(alpha = .65f))
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    itemsIndexed(scenes, key = { _, scene -> scene.id }) { index, scene ->
                        SceneCard(
                            scene = scene,
                            index = index,
                            total = scenes.size,
                            onEdit = { selected = scene },
                            onImage = { imageTarget = scene.id; imagePicker.launch(arrayOf("image/png", "image/jpeg", "image/webp")) },
                            onMove = { direction ->
                                val destination = index + direction
                                if (destination in scenes.indices) {
                                    val updated = scenes.toMutableList()
                                    val moved = updated.removeAt(index)
                                    updated.add(destination, moved)
                                    saveScenes(updated)
                                }
                            },
                            onDuplicate = {
                                val copy = scene.copy(id = UUID.randomUUID().toString(), title = "${scene.title} copy")
                                saveScenes(scenes.toMutableList().apply { add(index + 1, copy) })
                            },
                            onDelete = { saveScenes(scenes.filterNot { it.id == scene.id }) },
                        )
                    }
                }
            }
            ExportStatus(workInfo = workInfo, onCancel = { workId?.let(workManager::cancelWorkById) })
            Button(
                onClick = { outputPicker.launch("${current.title.ifBlank { "sketchvideo" }.replace(Regex("[^A-Za-z0-9_-]"), "_")}.mp4") },
                enabled = scenes.isNotEmpty() && workInfo?.state != WorkInfo.State.RUNNING,
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            ) { Text("Export 720p MP4") }
        }
    }

    selected?.let { scene ->
        SceneEditDialog(
            scene = scene,
            onDismiss = { selected = null },
            onSave = { edited ->
                saveScenes(scenes.map { if (it.id == scene.id) edited else it })
                selected = null
            },
        )
    }
    error?.let { message ->
        AlertDialog(
            onDismissRequest = { error = null },
            title = { Text("Could not complete action") },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = { error = null }) { Text("OK") } },
        )
    }
}

@Composable
private fun PreviewCard(scene: StudioScene?) {
    val context = LocalContext.current
    val previewImage by produceState<Bitmap?>(initialValue = null, scene?.imageUri) {
        value = withContext(Dispatchers.IO) {
            val uri = scene?.imageUri?.let(android.net.Uri::parse) ?: return@withContext null
            val options = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            if (options.outWidth <= 0 || options.outHeight <= 0) return@withContext null
            options.inSampleSize = maxOf(1, minOf(options.outWidth / 500, options.outHeight / 350))
            options.inJustDecodeBounds = false
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        }
    }
    DisposableEffect(previewImage) {
        onDispose { previewImage?.takeIf { !it.isRecycled }?.recycle() }
    }
    val transition = rememberInfiniteTransition(label = "preview")
    val progress by transition.animateFloat(
        initialValue = 0.15f,
        targetValue = 0.98f,
        animationSpec = infiniteRepeatable(tween(2400), RepeatMode.Reverse),
        label = "drawProgress",
    )
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
    ) {
        Canvas(Modifier.fillMaxWidth().aspectRatio(16f / 9f).padding(16.dp)) {
            val native = drawContext.canvas.nativeCanvas
            native.drawColor(android.graphics.Color.WHITE)
            val titlePaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.rgb(35, 38, 47)
                textSize = size.width * .065f
                typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD)
            }
            val bodyPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.rgb(61, 65, 73)
                textSize = size.width * .045f
            }
            native.drawText(scene?.title ?: "A whiteboard story", 8f, size.height * .28f, titlePaint)
            val image = previewImage
            if (image != null && scene?.layout != SceneLayout.TEXT_ONLY) {
                val target = if (scene?.layout == SceneLayout.TEXT_AND_IMAGE) {
                    RectF(0f, size.height * .36f, size.width * .46f, size.height * .9f)
                } else {
                    RectF(size.width * .18f, size.height * .36f, size.width * .82f, size.height * .9f)
                }
                native.drawBitmap(image, null, target, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG))
            }
            val text = scene?.narration ?: "Add scenes to preview your animation."
            if (scene?.layout != SceneLayout.IMAGE_ONLY) {
                val textStart = if (scene?.layout == SceneLayout.TEXT_AND_IMAGE) size.width * .52f else 8f
                val textWidth = size.width - textStart - 8f
                val lines = wrapPreviewText(text, bodyPaint, textWidth).take(4)
                native.save()
                native.clipRect(textStart, size.height * .42f, textStart + textWidth * progress, size.height * .9f)
                lines.forEachIndexed { index, line ->
                    native.drawText(line, textStart, size.height * (.5f + index * .12f), bodyPaint)
                }
                native.restore()
            }
            val pencilPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.rgb(63, 104, 255)
                style = android.graphics.Paint.Style.STROKE
                strokeWidth = 4f
            }
            native.drawCircle(size.width * progress, size.height * .84f, 7f, pencilPaint)
        }
    }

    private fun wrapPreviewText(text: String, paint: android.graphics.Paint, width: Float): List<String> {
        val lines = mutableListOf<String>()
        var remaining = text.replace('\n', ' ')
        while (remaining.isNotBlank() && lines.size < 6) {
            val count = paint.breakText(remaining, true, width, null).coerceAtLeast(1)
            var end = count
            if (count < remaining.length) {
                val space = remaining.lastIndexOf(' ', count)
                if (space > 0) end = space
            }
            lines += remaining.take(end).trim()
            remaining = remaining.drop(end).trimStart()
        }
        return lines
    }
}

@Composable
private fun SceneCard(
    scene: StudioScene,
    index: Int,
    total: Int,
    onEdit: () -> Unit,
    onImage: () -> Unit,
    onMove: (Int) -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${(index + 1).toString().padStart(2, '0')}", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                TextButton(onClick = onEdit, modifier = Modifier.weight(1f)) {
                    Text(scene.title, maxLines = 1, fontWeight = FontWeight.SemiBold)
                }
                TextButton(onClick = { onMove(-1) }, enabled = index > 0) { Text("↑") }
                TextButton(onClick = { onMove(1) }, enabled = index < total - 1) { Text("↓") }
            }
            Text(scene.narration.ifBlank { "No narration yet." }, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .7f), maxLines = 2)
            Row {
                TextButton(onClick = onImage) { Text(if (scene.imageUri == null) "＋ Image" else "Replace image") }
                TextButton(onClick = onDuplicate) { Text("Duplicate") }
                TextButton(onClick = onDelete) { Text("Delete") }
            }
        }
    }
}

@Composable
private fun SceneEditDialog(scene: StudioScene, onDismiss: () -> Unit, onSave: (StudioScene) -> Unit) {
    var title by remember(scene.id) { mutableStateOf(scene.title) }
    var narration by remember(scene.id) { mutableStateOf(scene.narration) }
    var duration by remember(scene.id) { mutableStateOf(scene.durationSeconds.toString()) }
    var layout by remember(scene.id) { mutableStateOf(scene.layout) }
    var animation by remember(scene.id) { mutableStateOf(scene.animation) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit scene") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text("Title") }, singleLine = true)
                OutlinedTextField(narration, { narration = it }, label = { Text("Narration") }, minLines = 3)
                OutlinedTextField(duration, { duration = it.filter(Char::isDigit).take(2) }, label = { Text("Duration (seconds)") }, singleLine = true)
                ChoiceRow("Layout", layout.name.replace('_', ' '), SceneLayout.entries.map { it.name.replace('_', ' ') }) { choice ->
                    layout = SceneLayout.entries.first { it.name.replace('_', ' ') == choice }
                }
                ChoiceRow("Drawing", animation.name.lowercase(), DrawingStyle.entries.map { it.name.lowercase() }) {
                    animation = DrawingStyle.valueOf(it.uppercase())
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val seconds = duration.toIntOrNull()?.coerceIn(2, 20) ?: 5
                onSave(scene.copy(title = title, narration = narration, durationSeconds = seconds, layout = layout, animation = animation))
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun ChoiceRow(label: String, selected: String, choices: List<String>, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f))
        TextButton(onClick = { expanded = true }) { Text(selected) }
        androidx.compose.material3.DropdownMenu(expanded, { expanded = false }) {
            choices.forEach { choice ->
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text(choice) },
                    onClick = { expanded = false; onSelect(choice) },
                )
            }
        }
    }
}

@Composable
private fun ExportStatus(workInfo: WorkInfo?, onCancel: () -> Unit) {
    when (workInfo?.state) {
        WorkInfo.State.RUNNING -> {
            val progress = workInfo.progress.getInt(VideoExportWorker.KEY_PROGRESS, 0)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Rendering · $progress%", modifier = Modifier.weight(1f))
                    TextButton(onClick = onCancel) { Text("Cancel") }
                }
                LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
            }
        }
        WorkInfo.State.SUCCEEDED -> Text("MP4 export complete.", color = MaterialTheme.colorScheme.secondary)
        WorkInfo.State.FAILED -> Text(
            workInfo.outputData.getString(VideoExportWorker.KEY_ERROR) ?: "Export failed.",
            color = MaterialTheme.colorScheme.error,
        )
        WorkInfo.State.CANCELLED -> Text("Export cancelled.")
        else -> Unit
    }
}
