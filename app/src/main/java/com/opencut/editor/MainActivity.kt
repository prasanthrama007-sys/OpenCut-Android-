package com.opencut.editor

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.opencut.editor.ui.EditorScreen
import com.opencut.editor.ui.HomeScreen
import com.opencut.editor.ui.OpenCutTheme

class MainActivity : ComponentActivity() {

    private val vm: EditorViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            OpenCutTheme {
                var openId by rememberSaveable { mutableStateOf<String?>(null) }
                LaunchedEffect(openId) {
                    openId?.let { vm.open(it) }
                }
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color(0xFF0E0E10))
                        .safeDrawingPadding()
                ) {
                    if (openId == null) {
                        HomeScreen(vm, onOpen = { openId = it })
                    } else {
                        EditorScreen(vm, onBack = {
                            vm.close()
                            openId = null
                        })
                    }
                }
            }
        }
    }

    override fun onPause() {
        super.onPause()
        vm.pause()
    }
}
