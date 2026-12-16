package com.losmi.findmybus.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.losmi.findmybus.data.LogDetail
import com.losmi.findmybus.ui.components.Hairline
import com.losmi.findmybus.ui.components.Panel
import com.losmi.findmybus.ui.theme.Tokens

@Composable
internal fun LogDetailSelector(detail: String, enabled: Boolean = true, onSelect: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Log details", modifier = Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        Text("Every ride starts with a boarding time. Choose which details to show first. Uncheck Keep log open to save without a reminder.",
            color = Tokens.TextSoft, style = MaterialTheme.typography.bodySmall)
        Panel(contentPadding = PaddingValues(horizontal = 4.dp)) {
            LogDetail.entries.forEachIndexed { index, option ->
                if (index > 0) Hairline()
                val current = detail == option.key
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 52.dp)
                        .selectable(current, enabled = enabled, role = Role.RadioButton) { onSelect(option.key) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(current, onClick = null, enabled = enabled)
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(option.label, color = if (current) Tokens.Eyebrow else Tokens.Text,
                            style = MaterialTheme.typography.titleSmall)
                        Text(option.summary, color = Tokens.TextSoft, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}
