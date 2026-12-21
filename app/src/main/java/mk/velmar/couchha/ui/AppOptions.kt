package mk.velmar.couchha.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import mk.velmar.couchha.AppEntry

/**
 * Ignores OK until it has been pressed again inside the menu. The menu opens while OK is still held
 * (a long press), and that same press's repeats and release must not pick the first item.
 */
@Composable
fun Modifier.freshOkOnly(): Modifier {
    var armed by remember { mutableStateOf(false) }
    return this.onPreviewKeyEvent { e ->
        val ok = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
        when {
            !ok -> false
            armed -> false
            e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0 -> {
                armed = true
                false
            }
            else -> true // still the long press that opened the menu
        }
    }
}

/** A glass panel in the middle of the screen, couch-tv style. */
@Composable
fun GlassDialog(onDismiss: () -> Unit, width: Int = 400, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier
                .width(width.dp)
                .glass(RoundedCornerShape(26.dp))
                .freshOkOnly()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content,
        )
    }
}

/** What hold OK (or Menu) on an app opens. Moving keeps the menu open so it can be pressed again. */
@Composable
fun AppOptionsDialog(
    a: AppEntry,
    position: Int?,
    rowSize: Int,
    onOpen: () -> Unit,
    onMove: (Int) -> Unit,
    onToggleRow: () -> Unit,
    onAppInfo: () -> Unit,
    onDismiss: () -> Unit,
) {
    GlassDialog(onDismiss) {
        Row(
            Modifier.padding(start = 4.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                Modifier
                    .size(width = 88.dp, height = 50.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0x33FFFFFF)),
                contentAlignment = Alignment.Center,
            ) {
                val pic = a.banner ?: a.icon
                if (pic != null) {
                    Image(
                        pic, null,
                        if (a.banner != null) Modifier.fillMaxSize() else Modifier.size(32.dp),
                        contentScale = if (a.banner != null) ContentScale.Crop else ContentScale.Fit,
                    )
                }
            }
            Column {
                Text(a.label, color = Color(0xFFF4F2F7), fontSize = 19.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (position != null) "Place ${position + 1} of $rowSize in the row" else "Not in the row",
                    color = Color(0xCCF4F2F7), fontSize = 12.sp,
                )
            }
        }
        val full = Modifier.fillMaxWidth()
        ActionButton("Open", glassy = true, autoFocus = true, modifier = full) { onOpen() }
        if (position != null) {
            Row(full, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionButton("◀  Move left", glassy = true, modifier = Modifier.weight(1f)) { onMove(-1) }
                ActionButton("Move right  ▶", glassy = true, modifier = Modifier.weight(1f)) { onMove(1) }
            }
        }
        ActionButton(if (position != null) "Remove from row" else "Add to row", glassy = true, modifier = full) { onToggleRow() }
        if (!a.pkg.startsWith("input:")) ActionButton("App info", glassy = true, modifier = full) { onAppInfo() }
        ActionButton("Close", glassy = true, modifier = full) { onDismiss() }
    }
}
