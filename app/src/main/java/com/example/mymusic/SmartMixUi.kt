package com.example.mymusic

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.IconButton
import androidx.compose.foundation.border
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable internal fun SmartMixButton(onClick: () -> Unit, onNewMix: () -> Unit,
    enabled: Boolean, busy: Boolean, active: Boolean, playing: Boolean) {
    val tint = LocalMixTint.current
    val shape = RoundedCornerShape(18.dp)
    Row(Modifier.fillMaxWidth().clip(shape).background(panel).border(1.dp, tint.copy(alpha = .3f), shape),
        verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).clickable(enabled = enabled && !busy, role = Role.Button, onClick = onClick)
            .padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(tint),
                contentAlignment = Alignment.Center) {
                val content = tint.contrastingContent()
                if (busy) CircularProgressIndicator(Modifier.size(22.dp), color = content, strokeWidth = 2.dp)
                else PlayPauseGlyph(playing, content, Modifier.size(24.dp), animated = false)
            }
            Text(l(if (busy) "Finding your next discoveries" else "Smart Mix"), color = white, fontFamily = headingFont,
                fontWeight = FontWeight.Bold, fontSize = 17.sp)
        }
        if (active) IconButton(onClick = onNewMix, enabled = !busy, modifier = Modifier.padding(end = 4.dp)) {
            Icon(Icons.Default.Refresh, l("New mix"), tint = tint)
        }
    }
}