package mk.velmar.couchha.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import mk.velmar.couchha.TvInput

/**
 * Picks one of the TV's inputs; also used to choose Magenta TV's input.
 * [names] are the user's own names by input label; Rename sets one (empty brings back the TV's name).
 */
@Composable
fun InputsDialog(
    inputs: List<TvInput>,
    names: Map<String, String>,
    title: String = "TV inputs",
    current: String? = null,
    onPick: (TvInput) -> Unit,
    onRename: (String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var renaming by remember { mutableStateOf<TvInput?>(null) }
    val r = renaming
    if (r != null) {
        RenameDialog(
            original = r.label,
            currentName = names[r.label] ?: "",
            onSave = { name ->
                onRename(r.label, name)
                renaming = null
            },
            onDismiss = { renaming = null },
        )
        return
    }
    GlassDialog(onDismiss, width = 440) {
        Text(title, Modifier.padding(start = 4.dp, bottom = 6.dp), color = Color(0xFFF4F2F7), fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        if (inputs.isEmpty()) {
            Text("The TV reports no inputs, and Home Assistant has none either.", color = Color(0xCCF4F2F7), fontSize = 14.sp)
        }
        inputs.forEachIndexed { i, input ->
            val name = names[input.label]
            val selected = input.label.equals(current, true)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                ActionButton(
                    (name ?: input.label) + (if (name != null) "  ·  ${input.label}" else "") + (if (selected) "  ✓" else ""),
                    glassy = true,
                    autoFocus = i == 0,
                    modifier = Modifier.weight(1f),
                ) { onPick(input) }
                ActionButton("Rename", glassy = true) { renaming = input }
            }
        }
        ActionButton("Close", glassy = true, autoFocus = inputs.isEmpty(), modifier = Modifier.fillMaxWidth()) { onDismiss() }
    }
}

@Composable
private fun RenameDialog(original: String, currentName: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(currentName) }
    GlassDialog(onDismiss, width = 440) {
        Text("Name for $original", Modifier.padding(start = 4.dp), color = Color(0xFFF4F2F7), fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        Text("Leave empty to use the TV's own name.", Modifier.padding(start = 4.dp, bottom = 4.dp), color = Color(0xCCF4F2F7), fontSize = 13.sp)
        OutlinedTextField(
            value = text,
            onValueChange = { text = it.take(30) },
            singleLine = true,
            placeholder = { Text(original) },
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                focusedBorderColor = Color.White, unfocusedBorderColor = Color(0x66FFFFFF),
                cursorColor = Color.White,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionButton("Save", glassy = true, autoFocus = true, modifier = Modifier.weight(1f)) { onSave(text.trim()) }
            ActionButton("Cancel", glassy = true, modifier = Modifier.weight(1f)) { onDismiss() }
        }
    }
}
