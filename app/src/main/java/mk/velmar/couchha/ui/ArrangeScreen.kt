package mk.velmar.couchha.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import mk.velmar.couchha.AppEntry

/** Arrange the bottom row with plain OK presses: move left/right, remove, add. */
@Composable
fun ArrangeScreen(
    dock: List<AppEntry>,
    onMove: (String, Int) -> Unit,
    onRemove: (AppEntry) -> Unit,
    onAddApps: () -> Unit,
    onDone: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .background(C.Bg)
            .padding(horizontal = 48.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Arrange the app row", color = C.Text, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            ActionButton("Add apps") { onAddApps() }
            ActionButton("Done", accent = true, autoFocus = dock.isEmpty()) { onDone() }
        }
        Text("Left to right as on the home screen. Back also saves.", color = C.Sub, fontSize = 13.sp)
        LazyColumn(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(6.dp),
        ) {
            itemsIndexed(dock, key = { _, a -> a.pkg }) { i, a ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(C.Surface)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text("${i + 1}", color = C.Sub, fontSize = 14.sp, modifier = Modifier.width(22.dp))
                    AppTile(a, width = 80.dp) {}
                    Text(
                        a.label, Modifier.weight(1f), color = C.Text, fontSize = 16.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    ActionButton("◀ Left", autoFocus = i == 0) { onMove(a.pkg, -1) }
                    ActionButton("Right ▶") { onMove(a.pkg, 1) }
                    ActionButton("Remove") { onRemove(a) }
                }
            }
        }
    }
}
