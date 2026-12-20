package dev.lyd.gimbal

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

enum class CaptureMode(val label: String) { PHOTO("Photo"), VIDEO("Video") }

@Composable
fun ModeSelector(mode: CaptureMode, select: (CaptureMode) -> Unit) {
    Row(Modifier.background(Color.Black.copy(alpha = .6f), CircleShape).padding(horizontal = 4.dp)) {
        CaptureMode.entries.forEach { item ->
            val selected = mode == item
            TextButton(
                onClick = { select(item) },
                modifier = Modifier.width(96.dp),
                colors = ButtonDefaults.textButtonColors(
                    containerColor = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                    contentColor = if (selected) Color.Black else Color.White
                )
            ) { Text(item.label) }
        }
    }
}

@Composable
fun CaptureButton(mode: CaptureMode, recording: Boolean, ready: Boolean, cancel: Boolean, click: () -> Unit) {
    val red = Color(0xffff535b)
    val size by animateDpAsState(if (recording || cancel) 28.dp else 62.dp, label = "Shutter")
    val label = when {
        cancel -> "Cancel countdown"
        recording -> "Stop recording"
        mode == CaptureMode.VIDEO -> "Record video"
        else -> "Take photo"
    }
    IconButton(onClick = click, enabled = ready || recording || cancel,
        modifier = Modifier.size(78.dp).border(3.dp, Color.White, CircleShape)
            .background(Color.Black.copy(alpha = .38f), CircleShape)
            .semantics { contentDescription = label }) {
        val color = if (mode == CaptureMode.VIDEO) red else Color.White
        Box(Modifier.size(size).background(
            color.copy(alpha = if (ready || recording || cancel) 1f else .38f),
            if (recording || cancel) RoundedCornerShape(6.dp) else CircleShape))
    }
}

@Composable
fun RecordingClock(start: Long, sound: Boolean) {
    var seconds by remember(start) { mutableLongStateOf(0) }
    LaunchedEffect(start) {
        while (true) {
            seconds = (android.os.SystemClock.elapsedRealtime() - start) / 1000
            delay(250)
        }
    }
    Text("●  %02d:%02d  ·  %s".format(seconds/60,seconds%60, if (sound) "Mic on" else "Silent"),
        Modifier.background(Color(0xffaa2333),CircleShape).padding(horizontal=16.dp,vertical=6.dp),
        color = Color.White, fontSize = 14.sp)
}
