package com.opencut.editor.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import com.opencut.editor.media.Thumbnails
import com.opencut.editor.model.ClipType

val Accent = Color(0xFF00E5D4)
val AccentPink = Color(0xFFFF4D8D)
val Panel2 = Color(0xFF1C1C20)
val Panel3 = Color(0xFF2A2A30)

private val scheme = darkColorScheme(
    primary = Accent,
    onPrimary = Color.Black,
    secondary = AccentPink,
    onSecondary = Color.White,
    background = Color(0xFF0E0E10),
    onBackground = Color.White,
    surface = Color(0xFF151518),
    onSurface = Color.White,
    surfaceVariant = Panel3,
    onSurfaceVariant = Color(0xFFCCCCD2),
)

@Composable
fun OpenCutTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, content = content)
}

fun formatTime(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0) / 1000)
    val m = totalSec / 60
    val s = totalSec % 60
    return "%d:%02d".format(m, s)
}

fun formatTimePrecise(ms: Long): String {
    val t = ms.coerceAtLeast(0)
    val m = t / 60000
    val s = (t / 1000) % 60
    val d = (t / 100) % 10
    return "%d:%02d.%d".format(m, s, d)
}

@Composable
fun ClipThumb(
    uri: String,
    type: ClipType,
    timeMs: Long,
    modifier: Modifier = Modifier,
    maxSize: Int = 240,
    contentScale: ContentScale = ContentScale.Crop,
) {
    val context = LocalContext.current
    val bmp by produceState<Bitmap?>(initialValue = null, uri, timeMs, maxSize) {
        value = Thumbnails.load(context, uri, type, timeMs, maxSize)
    }
    val b = bmp
    if (b != null) {
        Image(bitmap = b.asImageBitmap(), contentDescription = null, modifier = modifier, contentScale = contentScale)
    } else {
        Box(modifier.background(Panel3))
    }
}
