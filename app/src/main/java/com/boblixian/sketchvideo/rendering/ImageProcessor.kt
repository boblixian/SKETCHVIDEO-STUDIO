package com.boblixian.sketchvideo.rendering

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs

object ImageProcessor {
    suspend fun removeUniformBackground(
        context: Context,
        sourceUri: Uri,
        tolerance: Int = 28,
    ): Uri = withContext(Dispatchers.IO) {
        val source = context.contentResolver.openInputStream(sourceUri)?.use {
            BitmapFactory.decodeStream(it)
        } ?: throw IllegalStateException("Не удалось открыть изображение.")
        val bitmap = source.copy(Bitmap.Config.ARGB_8888, true)
        if (bitmap !== source && !source.isRecycled) source.recycle()

        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val corners = listOf(
            pixels[0],
            pixels[width - 1],
            pixels[(height - 1) * width],
            pixels[height * width - 1],
        )
        val red = corners.map { it shr 16 and 0xff }.average()
        val green = corners.map { it shr 8 and 0xff }.average()
        val blue = corners.map { it and 0xff }.average()

        val visited = BooleanArray(width * height)
        val queueX = IntArray(width * height)
        val queueY = IntArray(width * height)
        var queueStart = 0
        var queueEnd = 0

        fun enqueue(x: Int, y: Int) {
            if (x < 0 || y < 0 || x >= width || y >= height) return
            val index = y * width + x
            if (visited[index]) return
            val pixel = pixels[index]
            val pr = pixel shr 16 and 0xff
            val pg = pixel shr 8 and 0xff
            val pb = pixel and 0xff
            val distance =
                abs(pr - red) + abs(pg - green) + abs(pb - blue)
            if (distance <= tolerance * 3) {
                visited[index] = true
                pixels[index] = (0 shl 24) or (pr shl 16) or (pg shl 8) or pb
                queueX[queueEnd] = x
                queueY[queueEnd] = y
                queueEnd++
            }
        }

        for (x in 0 until width) {
            enqueue(x, 0)
            enqueue(x, height - 1)
        }
        for (y in 0 until height) {
            enqueue(0, y)
            enqueue(width - 1, y)
        }
        while (queueStart < queueEnd) {
            val x = queueX[queueStart]
            val y = queueY[queueStart]
            queueStart++
            enqueue(x - 1, y)
            enqueue(x + 1, y)
            enqueue(x, y - 1)
            enqueue(x, y + 1)
        }

        bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
        val file = File(context.cacheDir, "removed-bg-${System.currentTimeMillis()}.png")
        FileOutputStream(file).use { output ->
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) {
                "Не удалось сохранить изображение с прозрачностью."
            }
        }
        bitmap.recycle()
        Uri.fromFile(file)
    }
}
