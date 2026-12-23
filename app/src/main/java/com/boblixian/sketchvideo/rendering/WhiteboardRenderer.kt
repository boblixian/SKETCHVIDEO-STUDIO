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
import com.boblixian.sketchvideo.domain.SceneLayout
import com.boblixian.sketchvideo.domain.StudioScene

class WhiteboardRenderer(private val context: Context) {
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
        val framesPerScene = project.scenes.sumOf { it.durationSeconds.coerceIn(2, 20) * project.fps }
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val pixels = IntArray(width * height)
        val buffer = ByteArray(width * height * 3 / 2)
        var image: Bitmap? = null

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
                                image?.recycle()
                                image = loadImage(scene)
                            }
                            val sceneFrames = scene.durationSeconds.coerceIn(2, 20) * project.fps
                            drawFrame(canvas, scene, image, frameInScene.toFloat() / sceneFrames, sceneIndex + 1)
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
            imageCleanup(bitmap, image)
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
        sceneNumber: Int,
    ) {
        val width = canvas.width.toFloat()
        val height = canvas.height.toFloat()
        canvas.drawColor(Color.WHITE)
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(28, 31, 38)
            textSize = 52f
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(50, 54, 63)
            textSize = 34f
            typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL)
            strokeWidth = 3f
        }
        val accent = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(63, 104, 255)
            strokeWidth = 4f
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
        canvas.drawText(scene.title.take(40), 76f, 108f, titlePaint)
        canvas.drawLine(76f, 134f, width - 76f, 134f, accent)

        val hasImage = image != null && scene.layout != SceneLayout.TEXT_ONLY
        val textLeft = if (hasImage && scene.layout == SceneLayout.TEXT_AND_IMAGE) width * 0.53f else 76f
        val textRight = width - 76f
        if (image != null && scene.layout != SceneLayout.TEXT_ONLY) {
            val target = if (scene.layout == SceneLayout.TEXT_AND_IMAGE) {
                RectF(76f, 190f, width * 0.47f, height - 130f)
            } else {
                RectF(width * 0.2f, 180f, width * 0.8f, height - 120f)
            }
            canvas.drawBitmap(image, null, target, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                isFilterBitmap = true
            })
            canvas.drawRoundRect(target, 14f, 14f, accent)
        }

        if (scene.layout != SceneLayout.IMAGE_ONLY) {
            val lines = wrap(scene.narration.ifBlank { "Add narration to this scene." }, bodyPaint, textRight - textLeft)
            val visibleCharacters = (scene.narration.length * progress).toInt()
            var consumed = 0
            lines.forEachIndexed { index, line ->
                val shown = (visibleCharacters - consumed).coerceIn(0, line.length)
                if (shown > 0) {
                    val y = 220f + index * 54f
                    canvas.save()
                    canvas.clipRect(textLeft, y - 42f, textRight, y + 14f)
                    canvas.drawText(line, textLeft, y, bodyPaint)
                    val revealX = textLeft + bodyPaint.measureText(line.take(shown))
                    canvas.drawLine(max(textLeft, revealX - 3f), y + 8f, revealX + 4f, y + 8f, accent)
                    canvas.restore()
                }
                consumed += line.length
            }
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

    private fun wrap(text: String, paint: Paint, maxWidth: Float): List<String> {
        val result = mutableListOf<String>()
        var remaining = text.replace('\n', ' ')
        while (remaining.isNotEmpty() && result.size < 7) {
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
}
