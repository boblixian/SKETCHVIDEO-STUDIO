package com.boblixian.sketchvideo.rendering

import android.content.Context
import android.net.Uri
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import com.boblixian.sketchvideo.data.ProjectRepository
import com.boblixian.sketchvideo.data.StudioDatabase
import com.boblixian.sketchvideo.domain.ExportProject

class VideoExportWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val projectId = inputData.getString(KEY_PROJECT_ID)
            ?: return Result.failure(errorData("Missing project id."))
        val outputUri = inputData.getString(KEY_OUTPUT_URI)?.let(Uri::parse)
            ?: return Result.failure(errorData("Missing destination file."))
        val dao = StudioDatabase.get(applicationContext).projectDao()
        val repository = ProjectRepository(dao)
        val project = dao.getProject(projectId)
            ?: return Result.failure(errorData("Project no longer exists."))
        val scenes = try {
            repository.scenes(project)
        } catch (error: Exception) {
            return Result.failure(errorData("Could not read project scenes: ${error.message}"))
        }
        val width = inputData.getInt(KEY_WIDTH, 1280)
        val height = inputData.getInt(KEY_HEIGHT, 720)
        val fps = inputData.getInt(KEY_FPS, 24)
        val file = java.io.File(applicationContext.cacheDir, "export-$id.mp4")
        return try {
            WhiteboardRenderer(applicationContext).render(
                ExportProject(project.title, scenes, width = width, height = height, fps = fps),
                file,
                onProgress = { percent -> setProgress(androidx.work.workDataOf(KEY_PROGRESS to percent)) },
                isCancelled = { isStopped },
            )
            if (isStopped) return Result.failure(errorData("Export was cancelled."))
            applicationContext.contentResolver.openOutputStream(outputUri, "wt")?.use { destination ->
                file.inputStream().use { source -> source.copyTo(destination) }
            } ?: return Result.failure(errorData("Could not open the selected destination."))
            Result.success(androidx.work.workDataOf(KEY_PROGRESS to 100))
        } catch (error: InterruptedException) {
            Result.failure(errorData("Export was cancelled."))
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Result.failure(errorData(error.message ?: "Video export failed."))
        } finally {
            file.delete()
        }
    }

    private fun errorData(message: String) = androidx.work.workDataOf(KEY_ERROR to message)

    companion object {
        const val KEY_PROJECT_ID = "project_id"
        const val KEY_OUTPUT_URI = "output_uri"
        const val KEY_PROGRESS = "progress"
        const val KEY_ERROR = "error"
        const val KEY_WIDTH = "width"
        const val KEY_HEIGHT = "height"
        const val KEY_FPS = "fps"
    }
}
