package com.vaanilink.ai.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.unit.dp

@Composable
fun ChatMark() {
    Box(Modifier.size(74.dp, 54.dp)) {
        Icon(Icons.Rounded.ChatBubble, null, Modifier.size(44.dp).arrive(150).rotate(-12f),
            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = .24f))
        Icon(Icons.Rounded.Sms, null, Modifier.align(Alignment.BottomEnd).size(46.dp).arrive(220).rotate(8f))
    }
}
