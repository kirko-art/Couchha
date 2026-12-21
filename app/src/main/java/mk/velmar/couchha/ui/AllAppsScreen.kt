package mk.velmar.couchha.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import mk.velmar.couchha.AppEntry

@Composable
fun AllAppsScreen(
    apps: List<AppEntry>,
    favourites: List<String>,
    onLaunch: (AppEntry) -> Unit,
    onToggleFav: (AppEntry) -> Unit,
    onAppOptions: (AppEntry) -> Unit = onToggleFav,
    onArrange: () -> Unit = {},
) {
    val first = remember { FocusRequester() }
    LaunchedEffect(apps.isNotEmpty()) {
        delay(150)
        runCatching { first.requestFocus() }
    }
    Column(
        Modifier
            .fillMaxSize()
            .background(C.Bg)
            .padding(horizontal = 36.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("All apps", color = C.Text, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            Text("Hold OK for options: add to the row, move, app info", color = C.Sub, fontSize = 13.sp)
            Spacer(Modifier.width(16.dp))
            ActionButton("Arrange row") { onArrange() }
        }
        LazyVerticalGrid(
            GridCells.Fixed(6),
            Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(8.dp),
        ) {
            itemsIndexed(apps, key = { _, a -> a.pkg }) { i, a ->
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    AppTile(
                        a,
                        if (i == 0) Modifier.focusRequester(first) else Modifier,
                        width = 124.dp,
                        star = a.pkg in favourites,
                        onLongClick = { onAppOptions(a) },
                    ) { onLaunch(a) }
                    Text(a.label, color = C.Sub, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
