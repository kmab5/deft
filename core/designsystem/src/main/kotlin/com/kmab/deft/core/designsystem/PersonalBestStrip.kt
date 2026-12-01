package com.kmab.deft.core.designsystem

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.kmab.deft.core.designsystem.icons.DeftActionIcons

@Composable
fun PersonalBestStrip(
    records: List<String>,
    modifier: Modifier = Modifier,
    onDismiss: (() -> Unit)? = null,
) {
    if (records.isEmpty()) return
    val colors = LocalDeftColors.current
    Surface(
        modifier = modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        shape = DeftShapes.card,
        color = colors.surface2,
        border = BorderStroke(1.dp, colors.line),
    ) {
        Row(
            Modifier.padding(start = 12.dp, end = if (onDismiss == null) 16.dp else 4.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier.padding(top = 14.dp).size(32.dp).background(colors.accent.copy(alpha = .16f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(DeftActionIcons.Trophy, null, Modifier.size(20.dp), tint = colors.accentText)
            }
            Column(Modifier.weight(1f).padding(vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    if (records.size == 1) "Personal best" else "Personal bests",
                    style = DeftTypography.title,
                    color = colors.text,
                )
                records.forEach { record ->
                    val label = record.substringBefore(" · ")
                    val value = record.substringAfter(" · ", "")
                    Text(
                        buildAnnotatedString {
                            append(label)
                            if (value.isNotEmpty()) {
                                append(" · ")
                                withStyle(SpanStyle(color = colors.accentText, fontWeight = FontWeight.Bold)) {
                                    append(value)
                                }
                            }
                        },
                        style = DeftTypography.body,
                        color = colors.muted,
                    )
                }
            }
            onDismiss?.let {
                IconButton(onClick = it) { Icon(DeftActionIcons.Close, "Dismiss personal best", tint = colors.muted) }
            }
        }
    }
}
