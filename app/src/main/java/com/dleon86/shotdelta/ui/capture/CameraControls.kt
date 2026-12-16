package com.dleon86.shotdelta.ui.capture

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.dleon86.shotdelta.domain.CameraLens

/** The lens choices and the focus/exposure lock, shown above the shutter button. */
@Composable
fun CameraControls(
    lenses: List<CameraLens>,
    selected: CameraLens?,
    locked: Boolean,
    onLens: (CameraLens) -> Unit,
    onLock: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Unselected chips are see-through by default, which is unreadable over a bright camera picture.
    val colors = FilterChipDefaults.filterChipColors(
        containerColor = Color.Black.copy(alpha = 0.6f), labelColor = Color.White, iconColor = Color.White,
    )
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        if (selected == null) {
            Text(
                "This phone can't lock to one lens",
                color = Color.White,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.background(Color.Black.copy(alpha = 0.6f), MaterialTheme.shapes.small)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                lenses.forEach { lens ->
                    FilterChip(selected = lens == selected, onClick = { onLens(lens) }, label = { Text(lens.label) }, colors = colors)
                }
            }
        }
        FilterChip(
            selected = locked,
            onClick = { onLock(!locked) },
            label = { Text(if (locked) "Focus and light locked" else "Lock focus and light") },
            leadingIcon = { Icon(if (locked) Icons.Default.Lock else Icons.Default.LockOpen, contentDescription = null) },
            colors = colors,
        )
    }
}
