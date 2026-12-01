package com.kmab.deft.core.designsystem

import android.animation.ValueAnimator
import androidx.compose.animation.Crossfade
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.kmab.deft.core.designsystem.icons.DeftActionIcons
import kotlinx.coroutines.delay

private const val RECORD_DISPLAY_MILLIS = 4000L

@Composable
fun PersonalBestStrip(
    records: List<String>,
    modifier: Modifier = Modifier,
    animate: Boolean = ValueAnimator.areAnimatorsEnabled(),
    onDismiss: (() -> Unit)? = null,
) {
    if (records.isEmpty()) return
    val colors = LocalDeftColors.current
    Surface(
        modifier = modifier.fillMaxWidth(),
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
                if (animate && records.size > 1) {
                    var index by remember(records) { mutableIntStateOf(0) }
                    LaunchedEffect(records) {
                        while (true) {
                            delay(RECORD_DISPLAY_MILLIS)
                            index = (index + 1) % records.size
                        }
                    }
                    Crossfade(
                        targetState = records[index],
                        modifier = Modifier.clearAndSetSemantics { contentDescription = records.joinToString(". ") },
                        label = "Personal best",
                    ) { RecordValue(it) }
                } else {
                    records.forEach { RecordValue(it) }
                }
            }
            onDismiss?.let {
                IconButton(onClick = it) { Icon(DeftActionIcons.Close, "Dismiss personal best", tint = colors.muted) }
            }
        }
    }
}

@Composable
private fun RecordValue(record: String) {
    val colors = LocalDeftColors.current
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
