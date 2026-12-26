package com.boblixian.sketchvideo.presentation

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.RectF
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Offset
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
import com.boblixian.sketchvideo.animation.HandwritingLayoutOptions
import com.boblixian.sketchvideo.animation.HandwritingRenderer
import com.boblixian.sketchvideo.animation.PreparedHandwritingPlan
import com.boblixian.sketchvideo.animation.StrokeSequencer
import com.boblixian.sketchvideo.animation.TextLayoutEngine
import com.boblixian.sketchvideo.data.ProjectEntity
import com.boblixian.sketchvideo.data.ProjectRepository
import com.boblixian.sketchvideo.domain.DrawingStyle
import com.boblixian.sketchvideo.domain.HandwritingStyle
import com.boblixian.sketchvideo.domain.PenTool
import com.boblixian.sketchvideo.domain.SceneLayout
import com.boblixian.sketchvideo.domain.SceneTransition
import com.boblixian.sketchvideo.domain.ScriptImporter
import com.boblixian.sketchvideo.domain.ScriptRequest
import com.boblixian.sketchvideo.domain.StudioScene
import com.boblixian.sketchvideo.domain.TextOverlay
import com.boblixian.sketchvideo.domain.ImageOverlay
import com.boblixian.sketchvideo.domain.TextAnimation
import com.boblixian.sketchvideo.domain.BackgroundMode
import com.boblixian.sketchvideo.rendering.VideoExportWorker
import com.boblixian.sketchvideo.rendering.ImageProcessor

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
    var previewSceneId by remember { mutableStateOf<String?>(null) }
    var previewPlaying by remember { mutableStateOf(true) }
    var showExportSettings by remember { mutableStateOf(false) }
    var exportResolution by remember { mutableStateOf("720p") }
    var exportFps by remember { mutableStateOf("24 fps") }
    var pendingExportWidth by remember { mutableStateOf(1280) }
    var pendingExportHeight by remember { mutableStateOf(720) }
    var pendingExportFps by remember { mutableStateOf(24) }
    var saveStatus by remember { mutableStateOf("Сохранено") }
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
                if (revision == saveRevision) saveStatus = "Сохранено"
            } catch (exception: Exception) {
                if (revision == saveRevision) {
                    saveStatus = "Не сохранено"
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
                if (revision == saveRevision) saveStatus = "Сохранено"
            } catch (exception: Exception) {
                if (revision == saveRevision) {
                    saveStatus = "Не сохранено"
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
    val scriptPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                busy = true
                try {
                    val text = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
                            val result = StringBuilder()
                            val buffer = CharArray(8192)
                            var total = 0
                            while (true) {
                                val count = reader.read(buffer)
                                if (count < 0) break
                                total += count
                                require(total <= 2_000_000) { "Script file is larger than 2 MB." }
                                result.append(buffer, 0, count)
                            }
                            result.toString()
                        } ?: throw IllegalStateException("Could not open the selected script.")
                    }
                    val imported = ScriptImporter.split(text).mapIndexed { index, paragraph ->
                        StudioScene(
                            id = UUID.randomUUID().toString(),
                            title = "Scene ${scenes.size + index + 1}",
                            narration = paragraph,
                            durationSeconds = (paragraph.length / 18).coerceIn(3, 60),
                            drawDurationSeconds = (paragraph.length / 24).coerceIn(2, 12),
                        )
                    }
                    require(imported.isNotEmpty()) { "The script has no non-empty paragraphs." }
                    saveScenes(scenes + imported)
                } catch (exception: Exception) {
                    error = exception.message ?: "Could not import this script."
                } finally {
                    busy = false
                }
            }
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
                        VideoExportWorker.KEY_WIDTH to pendingExportWidth,
                        VideoExportWorker.KEY_HEIGHT to pendingExportHeight,
                        VideoExportWorker.KEY_FPS to pendingExportFps,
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
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding).padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onBack) { Text("← Projects") }
                    Spacer(Modifier.weight(1f))
                    Text(saveStatus.uppercase(), color = if (saveStatus == "Не сохранено") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
            item {
                OutlinedTextField(
                    value = current.title,
                    onValueChange = { saveProject(current.copy(title = it.take(100))) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Название проекта") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = current.topic,
                    onValueChange = { saveProject(current.copy(topic = it)) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Тема (необязательно)") },
                    singleLine = true,
                )
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Предпросмотр · от руки", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    TextButton(onClick = { previewPlaying = !previewPlaying }) {
                        Text(if (previewPlaying) "Пауза" else "Повторить письмо")
                    }
                }
                PreviewCard(
                    scenes.firstOrNull { it.id == previewSceneId } ?: scenes.firstOrNull(),
                    previewPlaying,
                    onSceneChange = { changed -> saveScenes(scenes.map { if (it.id == changed.id) changed else it }) },
                )
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = {
                            val newScene = StudioScene(UUID.randomUUID().toString(), "Scene ${scenes.size + 1}", "")
                            saveScenes(scenes + newScene)
                            previewSceneId = newScene.id
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("＋ Добавить сцену") }
                    OutlinedButton(onClick = { imageTarget = scenes.lastOrNull()?.id; imagePicker.launch(arrayOf("image/png", "image/jpeg", "image/webp")) }) {
                        Text("＋ Изображение")
                    }
                }
                OutlinedButton(
                    onClick = { scriptPicker.launch(arrayOf("text/plain", "text/markdown", "text/*")) },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Импортировать сценарий · пустые строки разделяют сцены") }
                TextButton(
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
                ) { Text(if (busy) "Создаётся план ИИ…" else "Создать план ИИ") }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Монтаж · ${scenes.size} сцен · ${scenes.sumOf { it.durationSeconds.coerceIn(2, 60) }} сек", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                }
                if (scenes.isEmpty()) {
                    Text("Add a scene and write every line yourself, or import a script.", color = MaterialTheme.colorScheme.onSurface.copy(alpha = .65f))
                }
            }
            itemsIndexed(scenes, key = { _, scene -> scene.id }) { index, scene ->
                SceneCard(
                            scene = scene,
                            index = index,
                            total = scenes.size,
                            isPreview = scene.id == previewSceneId || (previewSceneId == null && index == 0),
                            onPreview = { previewSceneId = scene.id },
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
            item {
                ExportStatus(workInfo = workInfo, onCancel = { workId?.let(workManager::cancelWorkById) })
                Button(
                    onClick = { showExportSettings = true },
                    enabled = scenes.isNotEmpty() && workInfo?.state != WorkInfo.State.RUNNING,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                ) { Text("Экспорт ${exportResolution} · $exportFps MP4") }
            }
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
    if (showExportSettings) {
        AlertDialog(
            onDismissRequest = { showExportSettings = false },
            title = { Text("Настройки экспорта") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("Выберите разрешение и частоту кадров готового видео.")
                    ChoiceRow("Разрешение", exportResolution, listOf("720p", "1080p")) { exportResolution = it }
                    ChoiceRow("Частота кадров", exportFps, listOf("24 fps", "30 fps")) { exportFps = it }
                    Text("Общая длительность: ${scenes.sumOf { it.durationSeconds.coerceIn(2, 60) }} сек")
                }
            },
            confirmButton = {
                Button(onClick = {
                    pendingExportWidth = if (exportResolution == "1080p") 1920 else 1280
                    pendingExportHeight = if (exportResolution == "1080p") 1080 else 720
                    pendingExportFps = exportFps.substringBefore(' ').toInt()
                    showExportSettings = false
                    outputPicker.launch("${current.title.ifBlank { "sketchvideo" }.replace(Regex("[^A-Za-z0-9_-]"), "_")}.mp4")
                }) { Text("Выбрать файл") }
            },
            dismissButton = { TextButton(onClick = { showExportSettings = false }) { Text("Отмена") } },
        )
    }
    error?.let { message ->
        AlertDialog(
            onDismissRequest = { error = null },
            title = { Text("Не удалось выполнить действие") },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = { error = null }) { Text("OK") } },
        )
    }
}

@Composable
private fun PreviewCard(
    scene: StudioScene?,
    playing: Boolean,
    onSceneChange: (StudioScene) -> Unit = {},
) {
    val context = LocalContext.current
    var selectedTextId by remember(scene?.id) { mutableStateOf<String?>(null) }
    val handwritingProgress = remember(scene?.id) { Animatable(0f) }
    var previewSize by remember { mutableStateOf(IntSize.Zero) }
    LaunchedEffect(
        scene?.id,
        scene?.narration,
        scene?.drawDurationSeconds,
        scene?.handwritingStyle,
        scene?.handwritingSlant,
        scene?.handwritingThickness,
        scene?.letterSpacing,
        scene?.wordSpacing,
        scene?.movementSmoothness,
        scene?.naturalVariation,
        scene?.penPauseMillis,
        scene?.penTool,
        playing,
    ) {
        if (playing && scene != null) {
            if (handwritingProgress.value >= 1f) handwritingProgress.snapTo(0f)
            handwritingProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(scene.drawDurationSeconds.coerceIn(1, 60) * 1_000),
            )
        } else {
            handwritingProgress.stop()
        }
    }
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
    val handwritingResult by produceState<PreviewHandwriting?>(null, scene, previewSize) {
        if (previewSize.width <= 0 || previewSize.height <= 0) {
            value = null
        } else {
            value = withContext(Dispatchers.Default) {
                try {
                    val text = scene?.narration ?: "Add scenes to preview your animation."
                    val textStart = if (scene?.layout == SceneLayout.TEXT_AND_IMAGE) previewSize.width * .52f else 8f
                    val textWidth = previewSize.width - textStart - 8f
                    val textSize = (scene?.textSizeSp ?: 34) * previewSize.width / 720f
                    val durationSeconds = (scene?.drawDurationSeconds ?: 3).coerceIn(1, 60)
                    val style = scene?.handwritingStyle ?: HandwritingStyle.NATURAL
                    val layout = TextLayoutEngine.layout(
                        HandwritingLayoutOptions(
                            text = text,
                            width = textWidth,
                            height = previewSize.height * .49f,
                            textSize = textSize,
                            style = style,
                            slant = scene?.handwritingSlant ?: .12f,
                            letterSpacing = scene?.letterSpacing ?: .08f,
                            wordSpacing = scene?.wordSpacing ?: .55f,
                            variation = scene?.naturalVariation ?: .12f,
                        ),
                    )
                    if (layout.unsupportedCharacters.isNotEmpty()) {
                        PreviewHandwriting(
                            error = "Unsupported characters: ${layout.unsupportedCharacters.joinToString("")}",
                        )
                    } else {
                        val timed = StrokeSequencer.sequence(
                            layout,
                            durationSeconds * 1_000L,
                            scene?.penPauseMillis ?: 90,
                            style,
                        )
                        PreviewHandwriting(
                            plan = HandwritingRenderer.prepare(
                                timed,
                                scene?.movementSmoothness ?: .72f,
                                offsetX = textStart,
                                offsetY = previewSize.height * .46f,
                            ),
                        )
                    }
                } catch (exception: IllegalArgumentException) {
                    PreviewHandwriting(error = exception.message ?: "Text does not fit in this preview.")
                }
            }
        }
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = runCatching {
            Color(android.graphics.Color.parseColor(scene?.backgroundColor ?: "#FFFFFF"))
        }.getOrDefault(Color.White)),
    ) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .padding(16.dp)
                .onSizeChanged { previewSize = it }
                .pointerInput(scene?.id, scene?.textObjects) {
                    detectTapGestures { offset ->
                        val hit = scene?.textObjects?.lastOrNull { overlay ->
                            val cx = overlay.x * size.width
                            val cy = overlay.y * size.height
                            val radiusX = 90f * overlay.scale
                            val radiusY = 34f * overlay.scale
                            offset.x in cx - radiusX..cx + radiusX &&
                                offset.y in cy - radiusY..cy + radiusY
                        }
                        selectedTextId = hit?.id
                    }
                }
                .pointerInput(scene?.id, selectedTextId) {
                    detectDragGestures { change, drag ->
                        change.consume()
                        val selected = scene?.textObjects?.firstOrNull { it.id == selectedTextId } ?: return@detectDragGestures
                        val changed = selected.copy(
                            x = ((selected.x * size.width + drag.x) / size.width).coerceIn(0f, 1f),
                            y = ((selected.y * size.height + drag.y) / size.height).coerceIn(0f, 1f),
                        )
                        onSceneChange(scene.copy(
                            textObjects = scene.textObjects.map {
                                if (it.id == changed.id) changed else it
                            },
                        ))
                    }
                }
        ) {
            val native = drawContext.canvas.nativeCanvas
            val sceneBackground = scene?.backgroundMode
            when (sceneBackground?.name) {
                "TRANSPARENT" -> native.drawColor(android.graphics.Color.TRANSPARENT, android.graphics.PorterDuff.Mode.CLEAR)
                "GRADIENT" -> {
                    val shader = android.graphics.LinearGradient(
                        0f,
                        0f,
                        size.width,
                        size.height,
                        runCatching { android.graphics.Color.parseColor(scene.gradientStart) }.getOrDefault(android.graphics.Color.WHITE),
                        runCatching { android.graphics.Color.parseColor(scene.gradientEnd) }.getOrDefault(android.graphics.Color.rgb(220, 230, 255)),
                        android.graphics.Shader.TileMode.CLAMP,
                    )
                    native.drawRect(0f, 0f, size.width, size.height, android.graphics.Paint().apply { this.shader = shader })
                }
                "IMAGE" -> scene.backgroundUri?.let { uri ->
                    runCatching {
                        context.contentResolver.openInputStream(android.net.Uri.parse(uri))?.use { input ->
                            val bitmap = BitmapFactory.decodeStream(input)
                            native.drawBitmap(
                                bitmap,
                                null,
                                RectF(0f, 0f, size.width, size.height),
                                android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG),
                            )
                            bitmap.recycle()
                        }
                    }
                }
                else -> native.drawColor(runCatching {
                    android.graphics.Color.parseColor(scene?.backgroundColor ?: "#FFFFFF")
                }.getOrDefault(android.graphics.Color.WHITE))
            }
            val titlePaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = runCatching { android.graphics.Color.parseColor(scene?.textColor ?: "#32363F") }
                    .getOrDefault(android.graphics.Color.DKGRAY)
                textSize = size.width * .065f
                typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD)
            }
            native.drawText(scene?.title ?: "A whiteboard story", 8f, size.height * .28f, titlePaint)
            val image = previewImage
            if (image != null && scene?.layout != SceneLayout.TEXT_ONLY) {
                val target = if (scene?.layout == SceneLayout.TEXT_AND_IMAGE) {
                    RectF(0f, size.height * .36f, size.width * .46f, size.height * .9f)
                } else {
                    RectF(size.width * .18f, size.height * .36f, size.width * .82f, size.height * .9f)
                }
                native.save()
                native.rotate(
                    (scene?.imageRotationDegrees ?: 0).toFloat(),
                    target.centerX(),
                    target.centerY(),
                )
                val scale = (scene?.imageScale ?: 1f).coerceIn(.5f, 2f)
                val scaled = RectF(
                    target.centerX() - target.width() * scale / 2f,
                    target.centerY() - target.height() * scale / 2f,
                    target.centerX() + target.width() * scale / 2f,
                    target.centerY() + target.height() * scale / 2f,
                )
                native.drawBitmap(image, null, scaled, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG))
                native.restore()
            }
            scene?.imageObjects?.forEach { overlay ->
                runCatching {
                    context.contentResolver.openInputStream(android.net.Uri.parse(overlay.uri))?.use { input ->
                        val bitmap = BitmapFactory.decodeStream(input)
                        val targetSize = size.width * .28f * overlay.scale
                        val cx = overlay.x * size.width
                        val cy = overlay.y * size.height
                        val target = RectF(
                            cx - targetSize / 2f,
                            cy - targetSize * bitmap.height / bitmap.width / 2f,
                            cx + targetSize / 2f,
                            cy + targetSize * bitmap.height / bitmap.width / 2f,
                        )
                        native.save()
                        native.rotate(overlay.rotationDegrees, cx, cy)
                        native.drawBitmap(
                            bitmap,
                            null,
                            target,
                            android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                                alpha = (overlay.alpha * 255).toInt().coerceIn(0, 255)
                            },
                        )
                        native.restore()
                        bitmap.recycle()
                    }
                }
            }
            scene?.textObjects?.forEach { overlay ->
                val textPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = runCatching { android.graphics.Color.parseColor(overlay.color) }.getOrDefault(android.graphics.Color.DKGRAY)
                    alpha = (overlay.alpha * 255).toInt().coerceIn(0, 255)
                    textSize = overlay.textSizeSp * size.width / 720f * overlay.scale
                    textAlign = when (overlay.alignment) {
                        "LEFT" -> android.graphics.Paint.Align.LEFT
                        "RIGHT" -> android.graphics.Paint.Align.RIGHT
                        else -> android.graphics.Paint.Align.CENTER
                    }
                    strokeWidth = overlay.strokeWidth * size.width / 720f
                    isFakeBoldText = overlay.bold
                    typeface = when (overlay.fontFamily) {
                        "serif" -> android.graphics.Typeface.SERIF
                        "monospace" -> android.graphics.Typeface.MONOSPACE
                        else -> android.graphics.Typeface.DEFAULT
                    }
                }
                val cx = overlay.x * size.width
                val cy = overlay.y * size.height
                native.save()
                native.rotate(overlay.rotationDegrees, cx, cy)
                val lines = overlay.text.split('\n')
                val lineHeight = textPaint.textSize * overlay.lineSpacing
                lines.forEachIndexed { lineIndex, line ->
                    val baseline = cy - (lines.size - 1) * lineHeight / 2f + lineIndex * lineHeight
                    native.drawText(line, cx, baseline, textPaint)
                }
                if (overlay.id == selectedTextId) {
                    val selection = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        style = android.graphics.Paint.Style.STROKE
                        strokeWidth = 2f
                        color = android.graphics.Color.rgb(63, 104, 255)
                    }
                    native.drawRoundRect(
                        android.graphics.RectF(cx - 100f * overlay.scale, cy - 50f * overlay.scale, cx + 100f * overlay.scale, cy + 50f * overlay.scale),
                        10f,
                        10f,
                        selection,
                    )
                }
                native.restore()
            }
            val text = scene?.narration ?: "Add scenes to preview your animation."
            if (scene?.layout != SceneLayout.IMAGE_ONLY) {
                val textStart = if (scene?.layout == SceneLayout.TEXT_AND_IMAGE) size.width * .52f else 8f
                val textWidth = size.width - textStart - 8f
                native.save()
                native.clipRect(textStart, size.height * .42f, textStart + textWidth, size.height * .94f)
                val preparedPlan = handwritingResult?.plan
                if (preparedPlan != null) {
                    HandwritingRenderer.draw(
                        canvas = native,
                        plan = preparedPlan,
                        elapsedMillis = (handwritingProgress.value * preparedPlan.durationMillis).toLong(),
                        inkColor = runCatching {
                            android.graphics.Color.parseColor(scene?.textColor ?: "#32363F")
                        }.getOrDefault(android.graphics.Color.DKGRAY),
                        thickness = (scene?.handwritingThickness ?: 3f) * size.width / 1280f,
                        tool = scene?.penTool ?: PenTool.BALLPOINT,
                    )
                } else {
                    val warning = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        color = android.graphics.Color.DKGRAY
                        textSize = 12f
                    }
                    native.drawText(
                        handwritingResult?.error ?: "Preparing handwriting…",
                        textStart,
                        size.height * .54f,
                        warning,
                    )
                }
                native.restore()
            }
        }
    }

}

private data class PreviewHandwriting(
    val plan: PreparedHandwritingPlan? = null,
    val error: String? = null,
)

@Composable
private fun SceneCard(
    scene: StudioScene,
    index: Int,
    total: Int,
    isPreview: Boolean,
    onPreview: () -> Unit,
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
                TextButton(onClick = onPreview, modifier = Modifier.weight(1f)) {
                    Text(if (isPreview) "▶  ${scene.title}" else scene.title, maxLines = 1, fontWeight = FontWeight.SemiBold)
                }
                TextButton(onClick = { onMove(-1) }, enabled = index > 0) { Text("↑") }
                TextButton(onClick = { onMove(1) }, enabled = index < total - 1) { Text("↓") }
            }
            Text(scene.narration.ifBlank { "No narration yet." }, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .7f), maxLines = 2)
            Row {
                TextButton(onClick = onEdit) { Text("Редактировать") }
                TextButton(onClick = onImage) { Text(if (scene.imageUri == null) "＋ Изображение" else "Сменить") }
                TextButton(onClick = onDuplicate) { Text("Дублировать") }
                TextButton(onClick = onDelete) { Text("Удалить") }
            }
        }
    }
}

@Composable
private fun SceneEditDialog(scene: StudioScene, onDismiss: () -> Unit, onSave: (StudioScene) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var title by remember(scene.id) { mutableStateOf(scene.title) }
    var narration by remember(scene.id) { mutableStateOf(scene.narration) }
    var duration by remember(scene.id) { mutableStateOf(scene.durationSeconds.toString()) }
    var drawDuration by remember(scene.id) { mutableStateOf(scene.drawDurationSeconds.toString()) }
    var textSize by remember(scene.id) { mutableStateOf(scene.textSizeSp.toString()) }
    var handwritingSlant by remember(scene.id) { mutableStateOf(scene.handwritingSlant.toString()) }
    var handwritingThickness by remember(scene.id) { mutableStateOf(scene.handwritingThickness.toString()) }
    var letterSpacing by remember(scene.id) { mutableStateOf(scene.letterSpacing.toString()) }
    var wordSpacing by remember(scene.id) { mutableStateOf(scene.wordSpacing.toString()) }
    var smoothness by remember(scene.id) { mutableStateOf(scene.movementSmoothness.toString()) }
    var variation by remember(scene.id) { mutableStateOf(scene.naturalVariation.toString()) }
    var pauseMillis by remember(scene.id) { mutableStateOf(scene.penPauseMillis.toString()) }
    var imageScale by remember(scene.id) { mutableStateOf(scene.imageScale.toString()) }
    var imageRotation by remember(scene.id) { mutableStateOf(scene.imageRotationDegrees.toString()) }
    var layout by remember(scene.id) { mutableStateOf(scene.layout) }
    var backgroundColor by remember(scene.id) { mutableStateOf(scene.backgroundColor) }
    var textColor by remember(scene.id) { mutableStateOf(scene.textColor) }
    var transition by remember(scene.id) { mutableStateOf(scene.transition) }
    var handwritingStyle by remember(scene.id) { mutableStateOf(scene.handwritingStyle) }
    var penTool by remember(scene.id) { mutableStateOf(scene.penTool) }
    var textObjects by remember(scene.id) { mutableStateOf(scene.textObjects) }
    var imageObjects by remember(scene.id) { mutableStateOf(scene.imageObjects) }
    var newOverlayText by remember(scene.id) { mutableStateOf("") }
    var backgroundMode by remember(scene.id) { mutableStateOf(scene.backgroundMode) }
    var gradientStart by remember(scene.id) { mutableStateOf(scene.gradientStart) }
    var gradientEnd by remember(scene.id) { mutableStateOf(scene.gradientEnd) }
    var backgroundUri by remember(scene.id) { mutableStateOf(scene.backgroundUri) }
    var sceneImageUri by remember(scene.id) { mutableStateOf(scene.imageUri) }
    val backgroundPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            backgroundUri = uri.toString()
            backgroundMode = BackgroundMode.IMAGE
        }
    }
    val overlayImagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            imageObjects = imageObjects + ImageOverlay(
                id = UUID.randomUUID().toString(),
                uri = uri.toString(),
                x = .5f,
                y = .5f,
                durationMillis = scene.durationSeconds * 1_000L,
            )
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Редактирование сцены") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(title, { title = it.take(100) }, label = { Text("Заголовок") }, singleLine = true)
                OutlinedTextField(narration, { narration = it.take(5000) }, label = { Text("Текст/озвучка") }, minLines = 3)
                Text("Текстовые объекты", fontWeight = FontWeight.SemiBold)
                OutlinedTextField(
                    newOverlayText,
                    { newOverlayText = it.take(1000) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Текст для нового объекта") },
                    minLines = 2,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        if (newOverlayText.isNotBlank()) {
                            textObjects = textObjects + TextOverlay(
                                id = UUID.randomUUID().toString(),
                                text = newOverlayText,
                                x = .5f,
                                y = .5f,
                                textSizeSp = 34,
                                durationMillis = scene.durationSeconds * 1_000L,
                            )
                            newOverlayText = ""
                        }
                    }, modifier = Modifier.weight(1f)) { Text("Добавить текст") }
                    OutlinedButton(onClick = {
                        textObjects = textObjects
                            .lastOrNull()
                            ?.let { it.copy(id = UUID.randomUUID().toString(), x = (it.x + .05f).coerceAtMost(.95f)) }
                            ?.let { textObjects + it }
                            ?: textObjects
                    }) { Text("Копировать") }
                    OutlinedButton(onClick = {
                        textObjects = textObjects.dropLast(1)
                    }) { Text("Удалить") }
                }
                Text("Слои изображений", fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { overlayImagePicker.launch(arrayOf("image/png", "image/jpeg", "image/webp")) }) {
                        Text("Добавить изображение")
                    }
                    OutlinedButton(onClick = { imageObjects = imageObjects.dropLast(1) }) {
                        Text("Удалить последнее")
                    }
                }
                imageObjects.forEachIndexed { imageIndex, overlay ->
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Изображение ${imageIndex + 1}", Modifier.weight(1f))
                            OutlinedButton(onClick = {
                                imageObjects = imageObjects.toMutableList().apply {
                                    this[imageIndex] = overlay.copy(scale = (overlay.scale - .1f).coerceAtLeast(.5f))
                                }
                            }) { Text("−") }
                            OutlinedButton(onClick = {
                                imageObjects = imageObjects.toMutableList().apply {
                                    this[imageIndex] = overlay.copy(scale = (overlay.scale + .1f).coerceAtMost(3f))
                                }
                            }) { Text("+") }
                        }
                    }
                }
                textObjects.forEachIndexed { overlayIndex, overlay ->
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(
                                overlay.text,
                                { updated ->
                                    textObjects = textObjects.toMutableList().apply {
                                        this[overlayIndex] = overlay.copy(text = updated)
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text("Текст") },
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = {
                                    textObjects = textObjects.toMutableList().apply {
                                        this[overlayIndex] = overlay.copy(scale = (overlay.scale - .1f).coerceAtLeast(.5f))
                                    }
                                }) { Text("A−") }
                                OutlinedButton(onClick = {
                                    textObjects = textObjects.toMutableList().apply {
                                        this[overlayIndex] = overlay.copy(scale = (overlay.scale + .1f).coerceAtMost(3f))
                                    }
                                }) { Text("A+") }
                                OutlinedButton(onClick = {
                                    textObjects = textObjects.toMutableList().apply {
                                        this[overlayIndex] = overlay.copy(rotationDegrees = overlay.rotationDegrees - 5f)
                                    }
                                }) { Text("↶") }
                                OutlinedButton(onClick = {
                                    textObjects = textObjects.toMutableList().apply {
                                        this[overlayIndex] = overlay.copy(rotationDegrees = overlay.rotationDegrees + 5f)
                                    }
                                }) { Text("↷") }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = {
                                    textObjects = textObjects.toMutableList().apply {
                                        this[overlayIndex] = overlay.copy(x = (overlay.x - .03f).coerceAtLeast(0f))
                                    }
                                }) { Text("←") }
                                OutlinedButton(onClick = {
                                    textObjects = textObjects.toMutableList().apply {
                                        this[overlayIndex] = overlay.copy(x = (overlay.x + .03f).coerceAtMost(1f))
                                    }
                                }) { Text("→") }
                                OutlinedButton(onClick = {
                                    textObjects = textObjects.toMutableList().apply {
                                        this[overlayIndex] = overlay.copy(y = (overlay.y - .03f).coerceAtLeast(0f))
                                    }
                                }) { Text("↑") }
                                OutlinedButton(onClick = {
                                    textObjects = textObjects.toMutableList().apply {
                                        this[overlayIndex] = overlay.copy(y = (overlay.y + .03f).coerceAtMost(1f))
                                    }
                                }) { Text("↓") }
                            }
                        }
                    }
                }
                OutlinedTextField(duration, { duration = it.filter(Char::isDigit).take(2) }, label = { Text("Scene duration (2–60 seconds)") }, singleLine = true)
                OutlinedTextField(drawDuration, { drawDuration = it.filter(Char::isDigit).take(2) }, label = { Text("Handwriting time (seconds)") }, singleLine = true)
                OutlinedTextField(textSize, { textSize = it.filter(Char::isDigit).take(2) }, label = { Text("Text size (18–64)") }, singleLine = true)
                ChoiceRow(
                    "Handwriting",
                    handwritingStyle.name.replace('_', ' ').lowercase(),
                    HandwritingStyle.entries.map { it.name.replace('_', ' ').lowercase() },
                ) { choice ->
                    handwritingStyle = HandwritingStyle.entries.first {
                        it.name.replace('_', ' ').lowercase() == choice
                    }
                }
                ChoiceRow("Pen tool", penTool.name.replace('_', ' ').lowercase(), PenTool.entries.map { it.name.lowercase() }) {
                    penTool = PenTool.valueOf(it.uppercase())
                }
                OutlinedTextField(
                    handwritingSlant,
                    { handwritingSlant = it.filter { character -> character.isDigit() || character == '.' || character == '-' }.take(5) },
                    label = { Text("Slant (-0.15 to 0.48)") },
                    singleLine = true,
                )
                OutlinedTextField(
                    handwritingThickness,
                    { handwritingThickness = it.filter { character -> character.isDigit() || character == '.' }.take(5) },
                    label = { Text("Stroke thickness (1–12)") },
                    singleLine = true,
                )
                OutlinedTextField(
                    letterSpacing,
                    { letterSpacing = it.filter { character -> character.isDigit() || character == '.' || character == '-' }.take(5) },
                    label = { Text("Letter spacing (-0.2 to 0.8)") },
                    singleLine = true,
                )
                OutlinedTextField(
                    wordSpacing,
                    { wordSpacing = it.filter { character -> character.isDigit() || character == '.' }.take(5) },
                    label = { Text("Word spacing (0.2–1.8)") },
                    singleLine = true,
                )
                OutlinedTextField(
                    smoothness,
                    { smoothness = it.filter { character -> character.isDigit() || character == '.' }.take(5) },
                    label = { Text("Movement smoothness (0–1)") },
                    singleLine = true,
                )
                OutlinedTextField(
                    variation,
                    { variation = it.filter { character -> character.isDigit() || character == '.' }.take(5) },
                    label = { Text("Natural variation (0–0.5)") },
                    singleLine = true,
                )
                OutlinedTextField(
                    pauseMillis,
                    { pauseMillis = it.filter(Char::isDigit).take(4) },
                    label = { Text("Pause between strokes (ms)") },
                    singleLine = true,
                )
                Text("Фон сцены", fontWeight = FontWeight.SemiBold)
                ChoiceRow(
                    "Фон",
                    when (backgroundMode) {
                        BackgroundMode.COLOR -> "Цвет"
                        BackgroundMode.GRADIENT -> "Градиент"
                        BackgroundMode.IMAGE -> "Изображение"
                        BackgroundMode.VIDEO -> "Видео"
                        BackgroundMode.TRANSPARENT -> "Прозрачный"
                    },
                    listOf("Цвет", "Градиент", "Изображение", "Прозрачный"),
                ) { selected ->
                    backgroundMode = when (selected) {
                        "Градиент" -> BackgroundMode.GRADIENT
                        "Изображение" -> BackgroundMode.IMAGE
                        "Прозрачный" -> BackgroundMode.TRANSPARENT
                        else -> BackgroundMode.COLOR
                    }
                    if (selected == "Изображение") backgroundPicker.launch(arrayOf("image/*"))
                }
                if (backgroundMode == BackgroundMode.GRADIENT) {
                    OutlinedTextField(gradientStart, { gradientStart = it.take(7) }, label = { Text("Начальный цвет (#RRGGBB)") }, singleLine = true)
                    OutlinedTextField(gradientEnd, { gradientEnd = it.take(7) }, label = { Text("Конечный цвет (#RRGGBB)") }, singleLine = true)
                }
                if (backgroundMode == BackgroundMode.IMAGE) {
                    OutlinedButton(onClick = { backgroundPicker.launch(arrayOf("image/*")) }) {
                        Text(if (backgroundUri.isNullOrBlank()) "Выбрать изображение фона" else "Сменить изображение фона")
                    }
                }
                if (sceneImageUri != null) {
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                try {
                                    sceneImageUri = ImageProcessor.removeUniformBackground(
                                        context,
                                        android.net.Uri.parse(sceneImageUri),
                                    ).toString()
                                } catch (error: Exception) {
                                    // The dialog keeps the original image and the renderer remains usable.
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Удалить фон у изображения") }
                }
                ChoiceRow("Layout", layout.name.replace('_', ' '), SceneLayout.entries.map { it.name.replace('_', ' ') }) { choice ->
                    layout = SceneLayout.entries.first { it.name.replace('_', ' ') == choice }
                }
                ChoiceRow("Background", colorLabel(backgroundColor), SCENE_COLORS.map { colorLabel(it) }) { selected ->
                    backgroundColor = SCENE_COLORS.first { colorLabel(it) == selected }
                }
                ChoiceRow("Text color", colorLabel(textColor), SCENE_COLORS.map { colorLabel(it) }) { selected ->
                    textColor = SCENE_COLORS.first { colorLabel(it) == selected }
                }
                ChoiceRow("Scene transition", transition.name, SceneTransition.entries.map { it.name }) { selected ->
                    transition = SceneTransition.valueOf(selected)
                }
                if (scene.imageUri != null) {
                    OutlinedTextField(imageScale, { imageScale = it.filter { char -> char.isDigit() || char == '.' }.take(4) }, label = { Text("Image scale (0.5–2.0)") }, singleLine = true)
                    OutlinedTextField(imageRotation, { imageRotation = it.filter { char -> char.isDigit() || char == '-' }.take(4) }, label = { Text("Image rotation (-180–180°)") }, singleLine = true)
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val sceneDuration = duration.toIntOrNull()?.coerceIn(2, 60) ?: 5
                val handwritingDuration = drawDuration.toIntOrNull()?.coerceIn(1, sceneDuration) ?: minOf(3, sceneDuration)
                onSave(
                    scene.copy(
                        title = title,
                        narration = narration,
                        imageUri = sceneImageUri,
                        durationSeconds = sceneDuration,
                        layout = layout,
                        animation = if (penTool == PenTool.MARKER) DrawingStyle.MARKER else DrawingStyle.PENCIL,
                        drawDurationSeconds = handwritingDuration,
                        backgroundColor = backgroundColor,
                        textColor = textColor,
                        textSizeSp = textSize.toIntOrNull()?.coerceIn(18, 64) ?: 34,
                        imageScale = imageScale.toFloatOrNull()?.coerceIn(.5f, 2f) ?: 1f,
                        imageRotationDegrees = imageRotation.toIntOrNull()?.coerceIn(-180, 180) ?: 0,
                        transition = transition,
                        handwritingStyle = handwritingStyle,
                        penTool = penTool,
                        handwritingSlant = handwritingSlant.toFloatOrNull()?.coerceIn(-.15f, .48f) ?: .12f,
                        handwritingThickness = handwritingThickness.toFloatOrNull()?.coerceIn(1f, 12f) ?: 3f,
                        letterSpacing = letterSpacing.toFloatOrNull()?.coerceIn(-.2f, .8f) ?: .08f,
                        wordSpacing = wordSpacing.toFloatOrNull()?.coerceIn(.2f, 1.8f) ?: .55f,
                        movementSmoothness = smoothness.toFloatOrNull()?.coerceIn(0f, 1f) ?: .72f,
                        naturalVariation = variation.toFloatOrNull()?.coerceIn(0f, .5f) ?: .12f,
                        penPauseMillis = pauseMillis.toIntOrNull()?.coerceIn(0, 1_000) ?: 90,
                        textObjects = textObjects,
                        imageObjects = imageObjects,
                        backgroundMode = backgroundMode,
                        gradientStart = gradientStart,
                        gradientEnd = gradientEnd,
                        backgroundUri = backgroundUri,
                        transparentBackground = backgroundMode == BackgroundMode.TRANSPARENT,
                    ),
                )
            }) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

private val SCENE_COLORS = listOf("#FFFFFF", "#F4EBDD", "#E9F1FF", "#141820", "#172A20")

private fun colorLabel(value: String): String = when (value) {
    "#FFFFFF" -> "Белый"
    "#F4EBDD" -> "Тёплая бумага"
    "#E9F1FF" -> "Холодная бумага"
    "#141820" -> "Ночной"
    "#172A20" -> "Лесной"
    else -> "Белый"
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
