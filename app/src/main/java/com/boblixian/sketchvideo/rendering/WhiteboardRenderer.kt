package com.boblixian.sketchvideo.rendering

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.min
import com.boblixian.sketchvideo.domain.ExportProject
import com.boblixian.sketchvideo.domain.SceneTransition
import com.boblixian.sketchvideo.domain.SceneLayout
import com.boblixian.sketchvideo.domain.StudioScene
import com.boblixian.sketchvideo.domain.BackgroundMode
import com.boblixian.sketchvideo.domain.TextOverlay
import com.boblixian.sketchvideo.animation.HandwritingLayoutOptions
import com.boblixian.sketchvideo.animation.HandwritingRenderer
import com.boblixian.sketchvideo.animation.PreparedHandwritingPlan
import com.boblixian.sketchvideo.animation.StrokeSequencer
import com.boblixian.sketchvideo.animation.TextLayoutEngine

class WhiteboardRenderer(private val context: Context) {
    private val handwritingPlans = mutableMapOf<String, PreparedHandwritingPlan>()
    private val overlayImageCache = mutableMapOf<String, Bitmap>()

    suspend fun render(
        project: ExportProject,
        output: File,
        onProgress: suspend (Int) -> Unit,
        isCancelled: () -> Boolean,
    ) {
        require(project.scenes.isNotEmpty()) { "Add at least one scene before exporting." }
        val width = project.width
        val height = project.height
        require(width % 2 == 0 && height % 2 == 0) { "Video dimensions must be even." }
        output.parentFile?.mkdirs()

        val (colorFormat, encoderName) = selectEncoder()
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, colorFormat)
            setInteger(MediaFormat.KEY_BIT_RATE, 4_000_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, project.fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
        }
        val codec = MediaCodec.createByCodecName(encoderName)
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        var track = -1
        var inputEnded = false
        var frameIndex = 0
        var lastProgress = -1
        require(project.fps in setOf(24, 30)) { "Choose 24 or 30 FPS." }
        val framesPerScene = project.scenes.sumOf { it.durationSeconds.coerceIn(2, 60) * project.fps }
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val previousFrameBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val previousFrameCanvas = Canvas(previousFrameBitmap)
        val currentFrameBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val currentFrameCanvas = Canvas(currentFrameBitmap)
        val pixels = IntArray(width * height)
        val buffer = ByteArray(width * height * 3 / 2)
        var image: Bitmap? = null
        var previousImage: Bitmap? = null

        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            muxer = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val info = MediaCodec.BufferInfo()
            var sceneIndex = 0
            var frameInScene = 0

            while (true) {
                if (isCancelled()) throw InterruptedException("Video export was cancelled.")
                if (!inputEnded) {
                    val inputIndex = codec.dequeueInputBuffer(10_000)
                    if (inputIndex >= 0) {
                        val inputBuffer = codec.getInputBuffer(inputIndex)
                            ?: throw IllegalStateException("Video encoder did not provide an input buffer.")
                        inputBuffer.clear()
                        if (sceneIndex >= project.scenes.size) {
                            codec.queueInputBuffer(
                                inputIndex, 0, 0, frameIndex * 1_000_000L / project.fps,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                            )
                            inputEnded = true
                        } else {
                            val scene = project.scenes[sceneIndex]
                            if (frameInScene == 0) {
                                val plansToKeep = mutableSetOf(scene.id)
                                if (sceneIndex > 0 && scene.transition == SceneTransition.FADE) {
                                    plansToKeep += project.scenes[sceneIndex - 1].id
                                }
                                handwritingPlans.keys.retainAll(plansToKeep)
                                image?.recycle()
                                image = loadImage(scene)
                                previousImage?.recycle()
                                previousImage = if (
                                    sceneIndex > 0 && scene.transition == SceneTransition.FADE
                                ) loadImage(project.scenes[sceneIndex - 1]) else null
                            }
                            val sceneFrames = scene.durationSeconds.coerceIn(2, 60) * project.fps
                            val handwritingFrames = min(
                                sceneFrames,
                                scene.drawDurationSeconds.coerceIn(1, 60) * project.fps,
                            )
                            val sceneProgress = frameInScene.toFloat() / sceneFrames
                            val drawProgress = (
                                frameInScene.toFloat() / (handwritingFrames - 1).coerceAtLeast(1)
                                ).coerceIn(0f, 1f)
                            val fadeFrames = if (scene.transition == SceneTransition.FADE && sceneIndex > 0) {
                                (project.fps * 0.5f).toInt().coerceAtLeast(1)
                            } else {
                                0
                            }
                            if (fadeFrames > 0 && frameInScene < fadeFrames) {
                                val previous = project.scenes[sceneIndex - 1]
                                drawFrame(
                                    previousFrameCanvas,
                                    previous,
                                    previousImage,
                                    1f,
                                    1f,
                                    sceneIndex,
                                )
                                drawFrame(currentFrameCanvas, scene, image, sceneProgress, drawProgress, sceneIndex + 1)
                                val alpha = (255 * (frameInScene + 1f) / fadeFrames).toInt().coerceIn(0, 255)
                                canvas.drawColor(Color.BLACK)
                                canvas.drawBitmap(
                                    previousFrameBitmap,
                                    0f,
                                    0f,
                                    Paint().apply { this.alpha = 255 - alpha },
                                )
                                canvas.drawBitmap(currentFrameBitmap, 0f, 0f, Paint().apply { this.alpha = alpha })
                            } else {
                                drawFrame(canvas, scene, image, sceneProgress, drawProgress, sceneIndex + 1)
                            }
                            bitmapToYuv(bitmap, inputBuffer, colorFormat, pixels, buffer, width, height)
                            codec.queueInputBuffer(
                                inputIndex,
                                0,
                                buffer.size,
                                frameIndex * 1_000_000L / project.fps,
                                0,
                            )
                            frameIndex++
                            frameInScene++
                            if (frameInScene >= sceneFrames) {
                                sceneIndex++
                                frameInScene = 0
                            }
                            val progress = (frameIndex * 100 / max(1, framesPerScene)).coerceIn(0, 99)
                            if (progress != lastProgress) {
                                onProgress(progress)
                                lastProgress = progress
                            }
                        }
                    }
                }

                val outputIndex = codec.dequeueOutputBuffer(info, 10_000)
                when {
                    outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        if (muxerStarted) error("Video encoder changed its format more than once.")
                        track = muxer.addTrack(codec.outputFormat)
                        muxer.start()
                        muxerStarted = true
                    }
                    outputIndex >= 0 -> {
                        val encoded = codec.getOutputBuffer(outputIndex)
                            ?: throw IllegalStateException("Video encoder returned an empty output buffer.")
                        if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                        if (info.size > 0) {
                            check(muxerStarted) { "Video encoder produced frames before its output format." }
                            encoded.position(info.offset)
                            encoded.limit(info.offset + info.size)
                            muxer.writeSampleData(track, encoded, info)
                        }
                        val ended = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                        codec.releaseOutputBuffer(outputIndex, false)
                        if (ended) break
                    }
                }
            }
            onProgress(100)
        } finally {
            handwritingPlans.clear()
            overlayImageCache.values.forEach { if (!it.isRecycled) it.recycle() }
            overlayImageCache.clear()
            imageCleanup(bitmap, image)
            previousImage?.takeIf { !it.isRecycled }?.recycle()
            previousFrameBitmap.recycle()
            currentFrameBitmap.recycle()
            runCatching { codec.stop() }
            codec.release()
            if (muxerStarted) runCatching { muxer?.stop() }
            muxer?.release()
        }
    }

    private fun selectEncoder(): Pair<Int, String> {
        val supported = setOf(
            MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar,
            MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar,
        )
        for (codec in MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos) {
            if (!codec.isEncoder || !codec.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_VIDEO_AVC, true) }) continue
            val capabilities = codec.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC)
            val color = capabilities.colorFormats.firstOrNull { it in supported } ?: continue
            return color to codec.name
        }
        throw IllegalStateException("This device has no compatible H.264 YUV420 video encoder.")
    }

    private fun drawFrame(
        canvas: Canvas,
        scene: StudioScene,
        image: Bitmap?,
        progress: Float,
        drawProgress: Float,
        sceneNumber: Int,
    ) {
        val width = canvas.width.toFloat()
        val height = canvas.height.toFloat()
        when (scene.backgroundMode) {
            BackgroundMode.TRANSPARENT -> canvas.drawColor(Color.rgb(0, 255, 0))
            BackgroundMode.GRADIENT -> {
                val shader = android.graphics.LinearGradient(
                    0f,
                    0f,
                    width,
                    height,
                    scene.resolveColor(scene.gradientStart),
                    scene.resolveColor(scene.gradientEnd),
                    android.graphics.Shader.TileMode.CLAMP,
                )
                canvas.drawRect(0f, 0f, width, height, Paint().apply { this.shader = shader })
            }
            BackgroundMode.IMAGE -> {
                val background = scene.backgroundUri?.let(::loadOverlayBitmap)
                if (background != null) {
                    canvas.drawBitmap(background, null, RectF(0f, 0f, width, height), Paint(Paint.ANTI_ALIAS_FLAG).apply { isFilterBitmap = true })
                } else {
                    canvas.drawColor(scene.resolveColor(scene.backgroundColor))
                }
            }
            BackgroundMode.COLOR -> canvas.drawColor(scene.resolveColor(scene.backgroundColor))
            BackgroundMode.VIDEO -> canvas.drawColor(scene.resolveColor(scene.backgroundColor))
        }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = scene.resolveColor(scene.textColor)
            textSize = 52f
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = scene.resolveColor(scene.textColor)
            textSize = scene.textSizeSp.coerceIn(18, 64).toFloat()
            typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL)
        }
        val accent = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(63, 104, 255)
            strokeWidth = 4f
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
        var fittedTitleLines = wrap(scene.title, titlePaint, width - 152f)
        while (fittedTitleLines.size > 2 && titlePaint.textSize > 24f) {
            titlePaint.textSize -= 2f
            fittedTitleLines = wrap(scene.title, titlePaint, width - 152f)
        }
        fittedTitleLines.take(2).forEachIndexed { index, line ->
            canvas.drawText(line, 76f, 88f + index * (titlePaint.textSize * 1.15f), titlePaint)
        }
        canvas.drawLine(76f, 150f, width - 76f, 150f, accent)

        val hasImage = image != null && scene.layout != SceneLayout.TEXT_ONLY
        val textLeft = if (hasImage && scene.layout == SceneLayout.TEXT_AND_IMAGE) width * 0.53f else 76f
        val textRight = width - 76f
        if (image != null && scene.layout != SceneLayout.TEXT_ONLY) {
            val target = if (scene.layout == SceneLayout.TEXT_AND_IMAGE) {
                RectF(76f, 190f, width * 0.47f, height - 130f)
            } else {
                RectF(width * 0.2f, 180f, width * 0.8f, height - 120f)
            }
            canvas.save()
            canvas.rotate(scene.imageRotationDegrees.coerceIn(-180, 180).toFloat(), target.centerX(), target.centerY())
            val scale = scene.imageScale.coerceIn(0.5f, 2f)
            val scaled = RectF(
                target.centerX() - target.width() * scale / 2f,
                target.centerY() - target.height() * scale / 2f,
                target.centerX() + target.width() * scale / 2f,
                target.centerY() + target.height() * scale / 2f,
            )
            canvas.drawBitmap(image, null, scaled, Paint(Paint.ANTI_ALIAS_FLAG).apply { isFilterBitmap = true })
            canvas.restore()
            canvas.drawRoundRect(target, 14f, 14f, accent)
        }
        val elapsedMillis = (progress * scene.durationSeconds.coerceIn(2, 60) * 1_000f).toLong()
        scene.imageObjects.forEach { overlay ->
            if (elapsedMillis !in overlay.startMillis until overlay.startMillis + overlay.durationMillis) return@forEach
            val bitmap = loadOverlayBitmap(overlay.uri) ?: return@forEach
            val cx = overlay.x * width
            val cy = overlay.y * height
            val targetWidth = width * .24f * overlay.scale
            val targetHeight = targetWidth * bitmap.height / bitmap.width
            val target = RectF(
                cx - targetWidth / 2f,
                cy - targetHeight / 2f,
                cx + targetWidth / 2f,
                cy + targetHeight / 2f,
            )
            canvas.save()
            canvas.rotate(overlay.rotationDegrees, cx, cy)
            canvas.drawBitmap(
                bitmap,
                null,
                target,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    isFilterBitmap = true
                    alpha = (overlay.alpha * 255).toInt().coerceIn(0, 255)
                },
            )
            canvas.restore()
        }
        scene.textObjects.forEach { overlay ->
            if (elapsedMillis !in overlay.startMillis until overlay.startMillis + overlay.durationMillis) return@forEach
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = scene.resolveColor(overlay.color)
                alpha = (overlay.alpha * 255).toInt().coerceIn(0, 255)
                textSize = overlay.textSizeSp.toFloat() * overlay.scale
                textAlign = when (overlay.alignment) {
                    "LEFT" -> Paint.Align.LEFT
                    "RIGHT" -> Paint.Align.RIGHT
                    else -> Paint.Align.CENTER
                }
                isFakeBoldText = overlay.bold
                typeface = when (overlay.fontFamily) {
                    "serif" -> android.graphics.Typeface.SERIF
                    "monospace" -> android.graphics.Typeface.MONOSPACE
                    else -> android.graphics.Typeface.DEFAULT
                }
                strokeWidth = overlay.strokeWidth
            }
            val cx = overlay.x * width
            val cy = overlay.y * height
            canvas.save()
            canvas.rotate(overlay.rotationDegrees, cx, cy)
            val lines = overlay.text.split('\n')
            val lineHeight = paint.textSize * overlay.lineSpacing
            lines.forEachIndexed { lineIndex, line ->
                val baseline = cy - (lines.size - 1) * lineHeight / 2f + lineIndex * lineHeight
                canvas.drawText(line, cx, baseline, paint)
            }
            canvas.restore()
        }

        if (scene.layout != SceneLayout.IMAGE_ONLY) {
            val narration = scene.narration.ifBlank { "Add narration to this scene." }
            val handwriting = handwritingPlans.getOrPut(scene.id) {
                val layout = TextLayoutEngine.layout(
                    HandwritingLayoutOptions(
                        text = narration,
                        width = textRight - textLeft,
                        height = height - 350f,
                        textSize = bodyPaint.textSize,
                        style = scene.handwritingStyle,
                        slant = scene.handwritingSlant,
                        letterSpacing = scene.letterSpacing,
                        wordSpacing = scene.wordSpacing,
                        variation = scene.naturalVariation,
                    ),
                )
                require(layout.unsupportedCharacters.isEmpty()) {
                    "Scene $sceneNumber contains unsupported handwriting characters: " +
                        layout.unsupportedCharacters.joinToString("")
                }
                val timed = StrokeSequencer.sequence(
                    layout,
                    scene.drawDurationSeconds.coerceIn(1, 60) * 1_000L,
                    scene.penPauseMillis,
                    scene.handwritingStyle,
                )
                HandwritingRenderer.prepare(
                    timed,
                    scene.movementSmoothness,
                    offsetX = textLeft,
                    offsetY = 220f,
                )
            }
            HandwritingRenderer.draw(
                canvas = canvas,
                plan = handwriting,
                elapsedMillis = (drawProgress.coerceIn(0f, 1f) * handwriting.durationMillis).toLong(),
                inkColor = scene.resolveColor(scene.textColor),
                thickness = scene.handwritingThickness,
                tool = scene.penTool,
            )
        }
        val progressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(63, 104, 255)
            strokeWidth = 4f
            strokeCap = Paint.Cap.ROUND
        }
        val x = 76f + (width - 152f) * progress
        canvas.drawCircle(x, height - 68f, 8f, progressPaint)
        bodyPaint.textSize = 20f
        canvas.drawText("SCENE ${sceneNumber.toString().padStart(2, '0')}", 76f, height - 48f, bodyPaint)
    }

    private fun loadOverlayBitmap(uriString: String): Bitmap? {
        overlayImageCache[uriString]?.let { if (!it.isRecycled) return it }
        return runCatching {
            context.contentResolver.openInputStream(Uri.parse(uriString))?.use { input ->
                BitmapFactory.decodeStream(input)?.also { overlayImageCache[uriString] = it }
            }
        }.getOrNull()
    }

    private fun wrap(text: String, paint: Paint, maxWidth: Float): List<String> {
        val result = mutableListOf<String>()
        var remaining = text.replace('\n', ' ')
        while (remaining.isNotEmpty()) {
            val count = paint.breakText(remaining, true, maxWidth, null).coerceAtLeast(1)
            var end = count
            if (count < remaining.length) {
                val space = remaining.lastIndexOf(' ', count)
                if (space > 0) end = space
            }
            result += remaining.take(end).trim()
            remaining = remaining.drop(end).trimStart()
        }
        return result
    }

    private fun loadImage(scene: StudioScene): Bitmap? {
        val uri = scene.imageUri?.let(Uri::parse) ?: return null
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val boundsStream = context.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("Could not open image ${uri.lastPathSegment ?: ""}.")
        boundsStream.use { BitmapFactory.decodeStream(it, null, options) }
        if (options.outWidth <= 0 || options.outHeight <= 0) {
            throw IllegalStateException("The selected scene image is not a supported bitmap.")
        }
        options.inSampleSize = max(1, min(options.outWidth / 900, options.outHeight / 600))
        options.inJustDecodeBounds = false
        return context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?: throw IllegalStateException("Could not decode scene image ${uri.lastPathSegment ?: ""}.")
    }

    private fun bitmapToYuv(
        bitmap: Bitmap,
        target: ByteBuffer,
        colorFormat: Int,
        pixels: IntArray,
        scratch: ByteArray,
        width: Int,
        height: Int,
    ) {
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val frameSize = width * height
        var yIndex = 0
        var uvIndex = frameSize
        for (row in 0 until height) {
            for (column in 0 until width) {
                val color = pixels[row * width + column]
                val red = Color.red(color)
                val green = Color.green(color)
                val blue = Color.blue(color)
                scratch[yIndex++] = ((66 * red + 129 * green + 25 * blue + 128 shr 8) + 16)
                    .coerceIn(0, 255).toByte()
                if (row % 2 == 0 && column % 2 == 0) {
                    val u = ((-38 * red - 74 * green + 112 * blue + 128 shr 8) + 128).coerceIn(0, 255).toByte()
                    val v = ((112 * red - 94 * green - 18 * blue + 128 shr 8) + 128).coerceIn(0, 255).toByte()
                    scratch[uvIndex++] = if (colorFormat == MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar) u else 0
                    if (colorFormat == MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar) {
                        scratch[uvIndex++] = v
                    }
                }
            }
        }
        if (colorFormat == MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar) {
            var uIndex = frameSize
            var vIndex = frameSize + frameSize / 4
            for (row in 0 until height step 2) {
                for (column in 0 until width step 2) {
                    val color = pixels[row * width + column]
                    val red = Color.red(color)
                    val green = Color.green(color)
                    val blue = Color.blue(color)
                    scratch[uIndex++] = ((-38 * red - 74 * green + 112 * blue + 128 shr 8) + 128).coerceIn(0, 255).toByte()
                    scratch[vIndex++] = ((112 * red - 94 * green - 18 * blue + 128 shr 8) + 128).coerceIn(0, 255).toByte()
                }
            }
        }
        target.put(scratch, 0, frameSize * 3 / 2)
    }

    private fun imageCleanup(bitmap: Bitmap, image: Bitmap?) {
        image?.takeIf { !it.isRecycled }?.recycle()
        bitmap.takeIf { !it.isRecycled }?.recycle()
    }

    private fun StudioScene.resolveColor(value: String): Int =
        runCatching { Color.parseColor(value) }.getOrDefault(Color.WHITE)
}
