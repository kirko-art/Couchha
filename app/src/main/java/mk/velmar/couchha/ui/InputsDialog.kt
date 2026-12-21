package mk.velmar.couchha.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import mk.velmar.couchha.TvInput

/** Picks one of the TV's inputs; also used to choose Magenta TV's input. */
@Composable
fun InputsDialog(
    inputs: List<TvInput>,
    title: String = "TV inputs",
    current: String? = null,
    onPick: (TvInput) -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .width(340.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(C.Surface)
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(title, color = C.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            if (inputs.isEmpty()) {
                Text("The TV reports no inputs, and Home Assistant has none either.", color = C.Sub, fontSize = 14.sp)
            }
            inputs.forEachIndexed { i, input ->
                ActionButton(
                    input.label + if (input.label.equals(current, true)) "  ✓" else "",
                    accent = input.label.equals(current, true),
                    autoFocus = i == 0,
                ) { onPick(input) }
            }
            ActionButton("Close", autoFocus = inputs.isEmpty()) { onDismiss() }
        }
    }
}
