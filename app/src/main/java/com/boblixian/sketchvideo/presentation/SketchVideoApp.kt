package com.boblixian.sketchvideo.presentation

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.platform.LocalContext
import com.boblixian.sketchvideo.ai.AiManager
import com.boblixian.sketchvideo.data.ProjectEntity
import com.boblixian.sketchvideo.data.ProjectRepository
import com.boblixian.sketchvideo.data.StudioDatabase
import kotlinx.coroutines.launch

private enum class MainTab { PROJECTS, ASSISTANT, MODELS, SETTINGS }

@Composable
fun SketchVideoApp() {
    val context = LocalContext.current
    val repository = remember(context) { ProjectRepository(StudioDatabase.get(context).projectDao()) }
    val projects by repository.observeProjects().collectAsState(initial = emptyList())
    val aiManager = remember(context) { AiManager(context) }
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(MainTab.PROJECTS) }
    var activeProject by remember { mutableStateOf<String?>(null) }
    var showCreate by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var appLanguage by remember { mutableStateOf(AppLanguageStore.get(context)) }

    if (activeProject != null) {
        ProjectEditor(
            projectId = activeProject!!,
            repository = repository,
            onBack = { activeProject = null },
        )
        return
    }
    Scaffold(
        bottomBar = {
            NavigationBar {
                MainTab.entries.forEach { item ->
                    val label = when (item) {
                        MainTab.PROJECTS -> "Проекты"
                        MainTab.ASSISTANT -> "AI-помощник"
                        MainTab.MODELS -> "Модели ИИ"
                        MainTab.SETTINGS -> "Настройки"
                    }
                    NavigationBarItem(
                        selected = item == tab,
                        onClick = { tab = item },
                    icon = {
                        Text(
                            when (item) {
                                MainTab.PROJECTS -> "▤"
                                MainTab.ASSISTANT -> "✦"
                                MainTab.MODELS -> "⇩"
                                MainTab.SETTINGS -> "⚙"
                            },
                        )
                    },
                        label = { Text(label) },
                    )
                }
            }
        },
    ) { padding ->
        when (tab) {
            MainTab.PROJECTS -> ProjectsScreen(
                projects = projects,
                onCreate = { showCreate = true },
                onOpen = { activeProject = it.id },
                onDelete = { project -> scope.launch { repository.delete(project.id) } },
                modifier = Modifier.padding(padding),
            )
            MainTab.ASSISTANT -> AssistantScreen(
                aiManager = aiManager,
                modifier = Modifier.padding(padding),
                onError = { error = it },
            )
            MainTab.MODELS -> ModelCatalogScreen(
                modifier = Modifier.padding(padding),
                onError = { error = it },
            )
            MainTab.SETTINGS -> AiSettingsScreen(
                aiManager = aiManager,
                modifier = Modifier.padding(padding),
                onError = { error = it },
            )
        }
    }

    if (showCreate) {
        NewProjectDialog(
            onDismiss = { showCreate = false },
            onCreate = { title, topic ->
                scope.launch {
                    try {
                        activeProject = repository.create(title, topic).id
                        showCreate = false
                    } catch (exception: Exception) {
                        error = exception.message ?: "Could not create the project."
                    }
                }
            },
        )
    }
    error?.let { message ->
        AlertDialog(
            onDismissRequest = { error = null },
            title = { Text("Something went wrong") },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = { error = null }) { Text("OK") } },
        )
    }
}

@Composable
private fun ProjectsScreen(
    projects: List<ProjectEntity>,
    onCreate: () -> Unit,
    onOpen: (ProjectEntity) -> Unit,
    onDelete: (ProjectEntity) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Spacer(Modifier.size(22.dp))
        Text("SKETCHVIDEO", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Text("Studio", fontSize = 34.sp, fontWeight = FontWeight.Bold)
        Text("Turn a clear idea into a hand-drawn story.", color = MaterialTheme.colorScheme.onSurface.copy(alpha = .68f))
        Spacer(Modifier.size(20.dp))
        Button(onClick = onCreate, modifier = Modifier.fillMaxWidth()) {
            Text("＋   Create a project")
        }
        Spacer(Modifier.size(22.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Your projects", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            Text("${projects.size}", color = MaterialTheme.colorScheme.onSurface.copy(alpha = .6f))
        }
        Spacer(Modifier.size(10.dp))
        if (projects.isEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(Modifier.padding(20.dp)) {
                    Text("Your next video starts here", fontWeight = FontWeight.SemiBold)
                    Text("Create a project, add scenes, then export a 720p MP4.", color = MaterialTheme.colorScheme.onSurface.copy(alpha = .65f))
                }
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(projects, key = { it.id }) { project ->
                    Card(
                        modifier = Modifier.fillMaxWidth().clickable { onOpen(project) },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(project.title, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                                Text(project.topic.ifBlank { "No topic yet" }, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .65f))
                            }
                            TextButton(onClick = { onDelete(project) }) { Text("Delete") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NewProjectDialog(onDismiss: () -> Unit, onCreate: (String, String) -> Unit) {
    var title by remember { mutableStateOf("") }
    var topic by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create a video project") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text("Project name") }, singleLine = true)
                OutlinedTextField(topic, { topic = it }, label = { Text("Video topic") }, minLines = 2)
            }
        },
        confirmButton = { Button(onClick = { onCreate(title, topic) }) { Text("Create") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
