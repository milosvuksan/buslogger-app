package com.losmi.findmybus.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import com.losmi.findmybus.ui.theme.Tokens
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

@Composable
fun MinimalDropdown(
    options: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val expanded = remember { mutableStateOf(false) }
    val anchorWidth = remember { mutableIntStateOf(0) }
    val density = LocalDensity.current

    Surface(
        modifier = modifier
            .fillMaxWidth(0.9f)
            .height(44.dp)
            .onGloballyPositioned { coords -> anchorWidth.intValue = coords.size.width },
        color = Tokens.Surface,
        shape = RoundedCornerShape(8.dp),
        tonalElevation = 2.dp
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable { expanded.value = !expanded.value }
                .padding(horizontal = 12.dp)
        ) {
            Text(
                text = options[selectedIndex],
                color = Tokens.Text,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.align(Alignment.Center),
                textAlign = TextAlign.Center
            )
            Icon(
                imageVector = Icons.Filled.ArrowDropDown,
                contentDescription = null,
                tint = Tokens.Text,
                modifier = Modifier.align(Alignment.CenterEnd)
            )

            val menuModifier = if (anchorWidth.intValue > 0) {
                Modifier.width((anchorWidth.intValue / density.density).dp)
            } else Modifier

            DropdownMenu(
                expanded = expanded.value,
                onDismissRequest = { expanded.value = false },
                modifier = menuModifier.background(Tokens.Surface)
            ) {
                options.forEachIndexed { idx, opt ->
                    DropdownMenuItem(
                        text = { Text(opt, color = Tokens.Text) },
                        onClick = {
                            onSelected(idx)
                            expanded.value = false
                        }
                    )
                }
            }
        }
    }
}

