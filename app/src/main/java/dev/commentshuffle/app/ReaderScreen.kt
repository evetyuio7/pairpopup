package dev.commentshuffle.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.roundToInt

@Composable
internal fun ReaderScreen(
    text: String,
    rate: Float,
    voice: VoiceStatus,
    playback: Playback,
    onEdit: (String) -> Unit,
    onSpeed: (Float) -> Unit,
    onRead: () -> Unit,
    onStop: () -> Unit,
    onClear: () -> Unit,
    onRetry: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val count = remember(text) { text.lineSequence().count { it.isNotBlank() } }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val short = maxHeight < 440.dp
        val content = Modifier.widthIn(max = 680.dp).fillMaxSize().padding(horizontal = 20.dp)
        if (playback.running) {
            Column(content) {
                if (!short) {
                    Brand(voice)
                    Speed(rate, onSpeed)
                    Spacer(Modifier.height(10.dp))
                }
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (short) {
                        Speed(rate, onSpeed, Modifier.weight(1f), compact = true)
                    } else {
                        Text("Reading order", fontWeight = FontWeight.SemiBold, fontSize = 19.sp,
                            color = colors.onBackground, modifier = Modifier.weight(1f))
                    }
                    TextButton(onClick = onClear) { Text("Clear") }
                    Button(
                        onClick = onStop,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF49272D), contentColor = Color(0xFFFFB4AA)
                        ),
                        contentPadding = PaddingValues(horizontal = 18.dp),
                        modifier = Modifier.heightIn(min = 48.dp),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Box(Modifier.size(12.dp).background(Color(0xFFFFB4AA), RoundedCornerShape(3.dp)))
                        Spacer(Modifier.width(8.dp))
                        Text("Stop", fontWeight = FontWeight.Bold)
                    }
                }
                ReadingProgress(playback)
                val list = rememberLazyListState()
                LaunchedEffect(playback.completed) {
                    val next = playback.completed
                    val layout = list.layoutInfo
                    val visible = layout.visibleItemsInfo.firstOrNull { it.index == next }
                    if (visible == null || visible.offset < layout.viewportStartOffset ||
                        visible.offset + visible.size > layout.viewportEndOffset
                    ) {
                        list.scrollToItem(next)
                    }
                }
                LazyColumn(
                    state = list,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(top = 10.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(playback.order) { index, comment ->
                        CommentRow(comment, index, playback)
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = content,
                contentPadding = PaddingValues(bottom = 28.dp)
            ) {
                item {
                    Brand(voice)
                    if (voice is VoiceStatus.Unavailable) {
                        Problem(voice.help, onRetry)
                    }
                    Editor(text, count, onEdit, onClear)
                    Spacer(Modifier.height(22.dp))
                    Speed(rate, onSpeed)
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = onRead,
                        enabled = count > 0 && voice is VoiceStatus.Available,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 58.dp),
                        shape = RoundedCornerShape(18.dp),
                        colors = ButtonDefaults.buttonColors(
                            disabledContainerColor = Color(0xFF233D3B),
                            disabledContentColor = Color(0xFF99BDB4)
                        )
                    ) {
                        Icon(painterResource(R.drawable.ic_shuffle), contentDescription = null)
                        Spacer(Modifier.width(10.dp))
                        Text("Shuffle & Read Aloud", fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    }
                    if (playback.phase == Phase.FAILED) {
                        Spacer(Modifier.height(14.dp))
                        Problem("Speech stopped at comment ${playback.completed + 1}. Check the offline voice and retry.", onRetry)
                    }
                    Spacer(Modifier.height(26.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Reading order", color = colors.onBackground, fontSize = 19.sp,
                            fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        val summary = when (playback.phase) {
                            Phase.FINISHED -> "Finished · ${playback.completed} read"
                            Phase.STOPPED -> "Stopped · ${playback.completed} read"
                            else -> ""
                        }
                        Text(summary, color = colors.primary, fontSize = 13.sp)
                    }
                    if (playback.order.isEmpty()) {
                        Text("The shuffled list will appear here.", color = colors.onSurfaceVariant,
                            fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
                    }
                    Spacer(Modifier.height(12.dp))
                }
                itemsIndexed(playback.order) { index, comment ->
                    CommentRow(comment, index, playback)
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}

@Composable
private fun Brand(voice: VoiceStatus) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(top = 22.dp, bottom = 24.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(painterResource(R.drawable.ic_launcher), null, Modifier.size(48.dp))
        Spacer(Modifier.width(13.dp))
        Column {
            Text(stringResource(R.string.app_name), color = colors.onBackground, fontSize = 24.sp,
                fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp)
            Spacer(Modifier.height(3.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                val dot = when (voice) {
                    is VoiceStatus.Available -> colors.primary
                    is VoiceStatus.Unavailable -> colors.error
                    VoiceStatus.Loading -> colors.onSurfaceVariant
                }
                Box(Modifier.size(7.dp).background(dot, CircleShape))
                Spacer(Modifier.width(7.dp))
                val status = when (voice) {
                    is VoiceStatus.Available -> "Offline voice · ${voice.language}"
                    is VoiceStatus.Unavailable -> "Offline voice unavailable"
                    VoiceStatus.Loading -> "Starting offline voice…"
                }
                Text(status, fontSize = 13.sp, color = colors.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun Problem(message: String, retry: () -> Unit) {
    Surface(color = Color(0xFF352328), shape = RoundedCornerShape(14.dp)) {
        Row(Modifier.padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(message, color = MaterialTheme.colorScheme.error, fontSize = 14.sp,
                lineHeight = 20.sp, modifier = Modifier.weight(1f))
            TextButton(onClick = retry) { Text("Retry") }
        }
    }
    Spacer(Modifier.height(14.dp))
}

@Composable
private fun Editor(text: String, count: Int, edit: (String) -> Unit, clear: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    var focused by remember { mutableStateOf(false) }
    Surface(
        color = colors.surface, shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, if (focused) colors.primary else colors.outline)
    ) {
        Column(Modifier.padding(horizontal = 17.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Comments", color = colors.onSurface, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(10.dp))
                Text(count.toString(), color = colors.primary, fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.background(Color(0xFF243C3B), CircleShape)
                        .padding(horizontal = 9.dp, vertical = 2.dp))
                Spacer(Modifier.weight(1f))
                TextButton(
                    onClick = clear, enabled = text.isNotEmpty(),
                    contentPadding = PaddingValues(horizontal = 6.dp),
                    colors = ButtonDefaults.textButtonColors(disabledContentColor = Color(0xFF929BAC))
                ) { Text("Clear") }
            }
            HorizontalDivider(color = colors.outline)
            BasicTextField(
                value = text,
                onValueChange = edit,
                modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp)
                    .heightIn(min = 164.dp, max = 250.dp)
                    .onFocusChanged { focused = it.isFocused }
                    .semantics { contentDescription = "Comments, one per line" },
                textStyle = TextStyle(color = colors.onSurface, fontSize = 17.sp, lineHeight = 25.sp),
                cursorBrush = SolidColor(colors.primary),
                decorationBox = { input ->
                    Box {
                        if (text.isEmpty()) {
                            Text("Type or paste your comments here.\nOne comment per line.",
                                color = Color(0xFF9DA7B9), fontSize = 16.sp, lineHeight = 25.sp)
                        }
                        input()
                    }
                }
            )
        }
    }
}

@Composable
private fun Speed(value: Float, change: (Float) -> Unit, modifier: Modifier = Modifier, compact: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val label = String.format(Locale.getDefault(), "%.1f×", value)
    Column(modifier) {
        if (!compact) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Speech speed", fontWeight = FontWeight.Medium, fontSize = 16.sp,
                    color = colors.onSurface, modifier = Modifier.weight(1f))
                Text(label, color = colors.primary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (compact) Text(label, fontSize = 14.sp, color = colors.primary)
            Slider(
                value = value,
                onValueChange = { change((it * 10).roundToInt() / 10f) },
                valueRange = 0.5f..2f,
                steps = 14,
                modifier = Modifier.weight(1f).semantics {
                    contentDescription = "Speech speed"
                    stateDescription = label
                },
                colors = SliderDefaults.colors(
                    inactiveTrackColor = colors.outline,
                    inactiveTickColor = Color(0xFF758195),
                    activeTickColor = Color(0xFF277360)
                )
            )
        }
    }
}

@Composable
private fun ReadingProgress(playback: Playback) {
    val colors = MaterialTheme.colorScheme
    val position = playback.completed + 1
    val total = playback.order.size
    val status = when (playback.phase) {
        Phase.SPEAKING -> "Speaking $position of $total"
        Phase.GAP -> "Next up · $position of $total"
        else -> "Preparing $position of $total"
    }
    Text(status, color = colors.primary, fontWeight = FontWeight.Medium, fontSize = 14.sp,
        modifier = Modifier.padding(vertical = 6.dp))
    LinearProgressIndicator(
        progress = { playback.completed.toFloat() / total },
        modifier = Modifier.fillMaxWidth().clip(CircleShape),
        color = colors.primary,
        trackColor = colors.outline
    )
}

@Composable
private fun CommentRow(comment: String, index: Int, playback: Playback) {
    val colors = MaterialTheme.colorScheme
    val speaking = playback.speakingIndex == index
    val done = index < playback.completed
    val background = when {
        speaking -> Color(0xFF15362F)
        done -> Color(0xFF14181F)
        else -> colors.surface
    }
    Surface(
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {
            stateDescription = when {
                speaking -> "Speaking"
                done -> "Read"
                else -> "Waiting"
            }
        },
        color = background, shape = RoundedCornerShape(16.dp),
        border = if (speaking) BorderStroke(1.dp, colors.primary) else null
    ) {
        Row(Modifier.padding(horizontal = 15.dp, vertical = 15.dp),
            verticalAlignment = Alignment.Top) {
            Text((index + 1).toString().padStart(2, '0'), fontSize = 14.sp, lineHeight = 23.sp,
                color = if (speaking) colors.primary else colors.onSurfaceVariant,
                fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(13.dp))
            Text(comment, color = if (done) colors.onSurfaceVariant else colors.onSurface,
                fontSize = 16.sp, lineHeight = 23.sp, modifier = Modifier.weight(1f),
                fontWeight = if (speaking) FontWeight.SemiBold else FontWeight.Normal)
            if (speaking || done) {
                Spacer(Modifier.width(10.dp))
                if (done) {
                    Icon(painterResource(R.drawable.ic_check), null,
                        modifier = Modifier.size(21.dp), tint = colors.primary)
                } else {
                    Row(Modifier.height(23.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        for (height in listOf(7, 15, 21, 12, 6)) {
                            Box(Modifier.width(3.dp).height(height.dp).background(colors.primary, CircleShape))
                        }
                    }
                }
            }
        }
    }
}
