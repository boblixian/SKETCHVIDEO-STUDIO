package com.boblixian.sketchvideo.data

import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import com.boblixian.sketchvideo.domain.StudioScene

class ProjectRepository(private val dao: ProjectDao) {
    private val json = Json { ignoreUnknownKeys = true }

    fun observeProjects(): Flow<List<ProjectEntity>> = dao.observeProjects()

    suspend fun get(id: String): ProjectEntity? = dao.getProject(id)

    suspend fun save(project: ProjectEntity) = dao.save(project.copy(updatedAt = System.currentTimeMillis()))

    suspend fun create(title: String, topic: String): ProjectEntity {
        val project = ProjectEntity(
            id = java.util.UUID.randomUUID().toString(),
            title = title.ifBlank { "Untitled project" },
            topic = topic,
            scenesJson = json.encodeToString(ListSerializer(StudioScene.serializer()), emptyList()),
            updatedAt = System.currentTimeMillis(),
        )
        dao.save(project)
        return project
    }

    suspend fun scenes(project: ProjectEntity): List<StudioScene> =
        json.decodeFromString(ListSerializer(StudioScene.serializer()), project.scenesJson)

    suspend fun saveScenes(project: ProjectEntity, scenes: List<StudioScene>) {
        save(project.copy(scenesJson = json.encodeToString(ListSerializer(StudioScene.serializer()), scenes)))
    }

    suspend fun delete(id: String) = dao.delete(id)
}
