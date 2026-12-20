package mk.velmar.couchha.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import mk.velmar.couchha.AppEntry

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
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .width(380.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(C.Surface)
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    Modifier
                        .size(width = 80.dp, height = 45.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(C.Surface2),
                    contentAlignment = Alignment.Center,
                ) {
                    val pic = a.banner ?: a.icon
                    if (pic != null) {
                        Image(
                            pic, null,
                            if (a.banner != null) Modifier.fillMaxSize() else Modifier.size(30.dp),
                            contentScale = if (a.banner != null) ContentScale.Crop else ContentScale.Fit,
                        )
                    }
                }
                Column {
                    Text(a.label, color = C.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        if (position != null) "Place ${position + 1} of $rowSize in the row" else "Not in the row",
                        color = C.Sub, fontSize = 12.sp,
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            ActionButton("Open", accent = true, autoFocus = true) { onOpen() }
            if (position != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ActionButton("◀ Move left") { onMove(-1) }
                    ActionButton("Move right ▶") { onMove(1) }
                }
            }
            ActionButton(if (position != null) "Remove from row" else "Add to row") { onToggleRow() }
            ActionButton("App info") { onAppInfo() }
            ActionButton("Close") { onDismiss() }
        }
    }
}
