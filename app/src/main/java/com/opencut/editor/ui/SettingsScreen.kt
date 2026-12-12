@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.opencut.editor.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.opencut.editor.EditorViewModel
import com.opencut.editor.UpdateState
import com.opencut.editor.model.Aspect
import com.opencut.editor.update.Updater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun SettingsScreen(vm: EditorViewModel, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val update by vm.updateState.collectAsState()
    val s = vm.settings
    var autoCheck by remember { mutableStateOf(s.autoCheckUpdates) }
    var res by remember { mutableIntStateOf(s.exportResolution) }
    var quality by remember { mutableIntStateOf(s.exportQuality) }
    var aspect by remember { mutableStateOf(s.defaultAspect) }
    var photoMs by remember { mutableLongStateOf(s.photoDurationMs) }
    var textMs by remember { mutableLongStateOf(s.textDurationMs) }
    var cacheMb by remember { mutableStateOf<Long?>(null) }
    val chipColors = FilterChipDefaults.filterChipColors(selectedContainerColor = Accent, selectedLabelColor = Color.Black)

    fun dirSize(f: File): Long = if (f.isDirectory) (f.listFiles()?.sumOf { dirSize(it) } ?: 0L) else f.length()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color(0xFF0E0E10)),
            )
        },
        containerColor = Color(0xFF0E0E10),
    ) { pad ->
        Column(
            Modifier
                .padding(pad)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Section("App updates") {
                Text("Installed: OpenCut ${Updater.currentVersionName}", fontWeight = FontWeight.SemiBold)
                Text(
                    "Every change pushed to the GitHub repository is built into a new release. Update here to get it.",
                    fontSize = 12.sp, color = Color.Gray,
                )
                when (val st = update) {
                    is UpdateState.Idle -> Button(
                        onClick = { vm.checkForUpdates(manual = true) },
                        colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.Black),
                    ) { Text("Check for updates") }
                    is UpdateState.Checking -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(color = Accent, modifier = Modifier.height(20.dp))
                        Spacer(Modifier.padding(4.dp))
                        Text("Checking GitHub…")
                    }
                    is UpdateState.UpToDate -> {
                        Text("✓ You have the latest version (${st.latest}).", color = Accent)
                        OutlinedButton(onClick = { vm.checkForUpdates(manual = true) }) { Text("Check again") }
                    }
                    is UpdateState.Available -> {
                        Text("New version ${st.release.tag} is available", fontWeight = FontWeight.Bold, color = Accent)
                        Text("${"%.1f".format(st.release.sizeBytes / 1_048_576f)} MB · ${st.release.apkName}", fontSize = 12.sp, color = Color.Gray)
                        if (st.release.notes.isNotBlank()) {
                            Text(
                                st.release.notes,
                                fontSize = 12.sp,
                                color = Color.LightGray,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 160.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Panel3)
                                    .verticalScroll(rememberScrollState())
                                    .padding(8.dp),
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { vm.downloadUpdate(st.release) },
                                colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.Black),
                            ) { Text("Download & install") }
                            TextButton(onClick = { vm.skipUpdate(st.release) }) { Text("Skip this version") }
                        }
                    }
                    is UpdateState.Downloading -> {
                        Text("Downloading ${st.release.tag}… ${st.progress}%")
                        LinearProgressIndicator(progress = { st.progress / 100f }, modifier = Modifier.fillMaxWidth(), color = Accent)
                        TextButton(onClick = { vm.cancelUpdateDownload() }) { Text("Cancel") }
                    }
                    is UpdateState.Ready -> {
                        Text("${st.release.tag} downloaded.", color = Accent)
                        Text("Your projects are kept when you update.", fontSize = 12.sp, color = Color.Gray)
                        Button(
                            onClick = { vm.installUpdate() },
                            colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.Black),
                        ) { Text("Install update") }
                    }
                    is UpdateState.Error -> {
                        Text(st.message, color = AccentPink, fontSize = 13.sp)
                        OutlinedButton(onClick = { vm.checkForUpdates(manual = true) }) { Text("Try again") }
                    }
                }
                SettingSwitch("Check for updates automatically", "When the app opens (at most every 6 hours)", autoCheck) {
                    autoCheck = it
                    s.autoCheckUpdates = it
                }
                TextButton(onClick = {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("${Updater.REPO_URL}/releases"))) }
                }) { Text("All releases on GitHub", color = Accent) }
            }

            Section("Export defaults") {
                Text("Resolution", fontSize = 12.sp, color = Color.LightGray)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(480 to "480p", 720 to "720p", 1080 to "1080p", 1440 to "2K", 2160 to "4K").forEach { (v, l) ->
                        FilterChip(selected = res == v, onClick = { res = v; s.exportResolution = v }, label = { Text(l) }, colors = chipColors)
                    }
                }
                Text("Quality", fontSize = 12.sp, color = Color.LightGray)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0 to "Smaller", 1 to "Standard", 2 to "High").forEach { (v, l) ->
                        FilterChip(selected = quality == v, onClick = { quality = v; s.exportQuality = v }, label = { Text(l) }, colors = chipColors)
                    }
                }
            }

            Section("New projects") {
                Text("Canvas", fontSize = 12.sp, color = Color.LightGray)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Aspect.entries.forEach { a ->
                        FilterChip(selected = aspect == a.name, onClick = { aspect = a.name; s.defaultAspect = a.name }, label = { Text(a.label) }, colors = chipColors)
                    }
                }
                Text("Photo length", fontSize = 12.sp, color = Color.LightGray)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(1000L, 2000L, 3000L, 5000L, 8000L).forEach { v ->
                        FilterChip(selected = photoMs == v, onClick = { photoMs = v; s.photoDurationMs = v }, label = { Text("${v / 1000}s") }, colors = chipColors)
                    }
                }
                Text("Text & sticker length", fontSize = 12.sp, color = Color.LightGray)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(1500L, 3000L, 5000L, 10000L).forEach { v ->
                        FilterChip(selected = textMs == v, onClick = { textMs = v; s.textDurationMs = v }, label = { Text("${"%.1f".format(v / 1000f).removeSuffix(".0")}s") }, colors = chipColors)
                    }
                }
            }

            Section("Storage") {
                Text(
                    cacheMb?.let { "Temporary files: $it MB" } ?: "Temporary files: tap to measure",
                    fontSize = 13.sp,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        scope.launch { cacheMb = withContext(Dispatchers.IO) { dirSize(context.cacheDir) / 1_048_576 } }
                    }) { Text("Measure") }
                    OutlinedButton(onClick = {
                        scope.launch {
                            withContext(Dispatchers.IO) { context.cacheDir.listFiles()?.forEach { it.deleteRecursively() } }
                            cacheMb = 0
                            vm.toast("Temporary files cleared")
                        }
                    }) { Text("Clear") }
                }
                Text("Speech models for captions and your projects are not removed.", fontSize = 11.sp, color = Color.Gray)
            }

            Section("About") {
                Text("OpenCut — free, open-source video editor. No ads, no watermark.", fontSize = 13.sp)
                TextButton(onClick = {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Updater.REPO_URL))) }
                }) { Text("Source code on GitHub", color = Accent) }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Panel2)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(title, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        content()
    }
}

@Composable
private fun SettingSwitch(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp)
            Text(subtitle, fontSize = 11.sp, color = Color.Gray)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
