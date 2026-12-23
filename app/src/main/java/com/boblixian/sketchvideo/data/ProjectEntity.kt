package com.boblixian.sketchvideo.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey val id: String,
    val title: String,
    val topic: String,
    val scenesJson: String,
    val updatedAt: Long,
)
