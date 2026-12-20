package mk.velmar.couchha.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import mk.velmar.couchha.AppEntry
import mk.velmar.couchha.LocalServer

/**
 * Arrange the bottom row with plain OK presses only (no hold): move left/right, remove, add.
 * The same list is on the phone page, opened from the QR code.
 */
@Composable
fun ArrangeScreen(
    dock: List<AppEntry>,
    others: List<AppEntry>,
    onMove: (String, Int) -> Unit,
    onRemove: (AppEntry) -> Unit,
    onAdd: (AppEntry) -> Unit,
    onDone: () -> Unit,
) {
    val phoneUrl = remember { LocalServer.url("/apps") }
    val qr = remember(phoneUrl) { phoneUrl?.let { qrBitmap(it, 360) } }
    Row(
        Modifier
            .fillMaxSize()
            .background(C.Bg)
            .padding(horizontal = 40.dp, vertical = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(32.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Arrange the app row", color = C.Text, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                ActionButton("Done", accent = true, autoFocus = dock.isEmpty()) { onDone() }
            }
            LazyColumn(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(6.dp),
            ) {
                item(key = "h-row") { Header("In the row, left to right") }
                itemsIndexed(dock, key = { _, a -> "row-" + a.pkg }) { i, a ->
                    AppLine(a, "${i + 1}") {
                        ActionButton("◀", autoFocus = i == 0) { onMove(a.pkg, -1) }
                        ActionButton("▶") { onMove(a.pkg, 1) }
                        ActionButton("Remove") { onRemove(a) }
                    }
                }
                item(key = "h-others") { Header("Not in the row: Add puts it at the end") }
                items(others, key = { "other-" + it.pkg }) { a ->
                    AppLine(a, "") {
                        ActionButton("Add") { onAdd(a) }
                    }
                }
            }
        }
        Column(
            Modifier.width(220.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Spacer(Modifier.height(40.dp))
            Text("Or arrange on your phone", color = C.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            if (qr != null && phoneUrl != null) {
                Image(
                    qr, "Code for the phone page",
                    Modifier
                        .size(200.dp)
                        .clip(RoundedCornerShape(10.dp))
                )
                Text(phoneUrl, color = C.Sub, fontSize = 12.sp)
                Text("Same Wi-Fi as the TV. Changes show here at once.", color = C.Sub, fontSize = 12.sp)
            } else {
                Text("No network address found.", color = C.Sub, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun Header(text: String) {
    Text(text, Modifier.padding(top = 8.dp, bottom = 2.dp), color = C.Sub, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun AppLine(a: AppEntry, number: String, actions: @Composable RowScope.() -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(C.Surface)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(number, color = C.Sub, fontSize = 13.sp, modifier = Modifier.width(20.dp))
        Box(
            Modifier
                .size(width = 72.dp, height = 40.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(C.Surface2),
            contentAlignment = Alignment.Center,
        ) {
            val pic = a.banner ?: a.icon
            if (pic != null) {
                Image(
                    pic, null,
                    if (a.banner != null) Modifier.fillMaxSize() else Modifier.size(28.dp),
                    contentScale = if (a.banner != null) ContentScale.Crop else ContentScale.Fit,
                )
            }
        }
        Text(a.label, Modifier.weight(1f), color = C.Text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        actions()
    }
}
