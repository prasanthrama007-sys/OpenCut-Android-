@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.opencut.editor.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Settings
import androidx.compose.foundation.layout.width
import com.opencut.editor.UpdateState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.opencut.editor.EditorViewModel
import com.opencut.editor.model.Project


@Composable
fun HomeScreen(vm: EditorViewModel, onOpen: (String) -> Unit, onSettings: () -> Unit) {
    val projects by vm.projects.collectAsState()
    val busy by vm.busy.collectAsState()
    val update by vm.updateState.collectAsState()
    var renaming by remember { mutableStateOf<Project?>(null) }
    var deleting by remember { mutableStateOf<Project?>(null) }

    LaunchedEffect(Unit) { vm.refreshProjects() }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris ->
        if (uris.isNotEmpty()) vm.createProject(uris) { onOpen(it) }
    }
    val newProject = {
        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Open", fontWeight = FontWeight.Black, fontSize = 24.sp)
                        Text("Cut", fontWeight = FontWeight.Black, fontSize = 24.sp, color = Accent)
                    }
                },
                actions = {
                    IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, contentDescription = "Settings") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color(0xFF0E0E10)),
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { newProject() },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("New project") },
                containerColor = Accent,
                contentColor = Color.Black,
            )
        },
        containerColor = Color(0xFF0E0E10),
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                val available = update as? UpdateState.Available
                if (available != null) {
                    item(span = { GridItemSpan(2) }) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF15403C))
                                .clickable(onClick = onSettings)
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("⬆️", fontSize = 22.sp)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Update available: ${available.release.tag}", fontWeight = FontWeight.Bold)
                                Text("Tap to see what's new and install", fontSize = 12.sp, color = Color.LightGray)
                            }
                        }
                    }
                }
                item(span = { GridItemSpan(2) }) { HeroCard(onClick = { newProject() }) }
                item(span = { GridItemSpan(2) }) {
                    Text(
                        if (projects.isEmpty()) "No projects yet" else "Your projects",
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                items(projects, key = { it.id }) { p ->
                    ProjectCard(
                        p,
                        onClick = { onOpen(p.id) },
                        onRename = { renaming = p },
                        onDelete = { deleting = p },
                    )
                }
                item(span = { GridItemSpan(2) }) { Spacer(Modifier.height(80.dp)) }
            }
            if (busy != null) {
                Box(Modifier.fillMaxSize().background(Color(0x99000000)), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Accent)
                }
            }
        }
    }

    renaming?.let { p ->
        var name by remember(p.id) { mutableStateOf(p.name) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Rename project") },
            text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = { vm.renameProject(p.id, name); renaming = null }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Cancel") } },
        )
    }

    deleting?.let { p ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete \"${p.name}\"?") },
            text = { Text("The project is removed from OpenCut. Your original videos and photos are not touched.") },
            confirmButton = {
                TextButton(onClick = { vm.deleteProject(p.id); deleting = null }) { Text("Delete", color = AccentPink) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun HeroCard(onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(120.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Brush.horizontalGradient(listOf(Color(0xFF00BFB2), Color(0xFF6A5CFF), AccentPink)))
            .clickable(onClick = onClick)
            .padding(18.dp),
    ) {
        Column(Modifier.align(Alignment.CenterStart)) {
            Text("✂  Start creating", fontSize = 22.sp, fontWeight = FontWeight.Black, color = Color.White)
            Text(
                "Cut, add music, text, filters and export in HD — free, no watermark.",
                fontSize = 13.sp,
                color = Color.White.copy(alpha = 0.9f),
            )
        }
    }
}

@Composable
private fun ProjectCard(p: Project, onClick: () -> Unit, onRename: () -> Unit, onDelete: () -> Unit) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = Panel2),
    ) {
        Column {
            Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
                val first = p.clips.firstOrNull()
                if (first != null) {
                    ClipThumb(first.uri, first.type, first.trimStartMs, Modifier.fillMaxSize(), maxSize = 360)
                } else {
                    Box(Modifier.fillMaxSize().background(Panel3))
                }
                Text(
                    formatTime(p.durationMs),
                    fontSize = 11.sp,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xAA000000))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            Row(Modifier.padding(start = 10.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(p.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Text("${p.clips.size} clips · ${p.aspect.label}", fontSize = 11.sp, color = Color.Gray)
                }
                IconButton(onClick = onRename, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Filled.Edit, contentDescription = "Rename", modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Filled.Delete, contentDescription = "Delete", modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}
