package com.kmab.deft.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.kmab.deft.core.designsystem.DeftButton
import com.kmab.deft.core.designsystem.DeftButtonStyle
import com.kmab.deft.core.designsystem.DeftTypography
import com.kmab.deft.core.designsystem.LocalDeftColors
import com.kmab.deft.core.designsystem.icons.DeftActionIcons
import java.net.URLEncoder

private const val FEEDBACK_URL = "https://kmab5.github.io/kmab-feedback/"

internal enum class FeedbackType(
    val query: String,
    val label: String,
) {
    Bug("bug", "report a bug"),
    Idea("idea", "suggest an idea"),
    Other("other", "other feedback"),
}

/**
 * Address of the feedback form, prefilled with the app version and Android release. Deft sends nothing itself.
 * The reader's browser opens the page and the reader submits the form.
 */
internal fun feedbackUrl(
    type: FeedbackType,
    versionName: String,
    androidRelease: String,
): String =
    listOf(
        "product" to "deft",
        "type" to type.query,
        "source" to "android",
        "version" to versionName,
        "ctx_android" to androidRelease,
    ).joinToString("&", prefix = "$FEEDBACK_URL?") { (name, value) -> "$name=${queryValue(value)}" }

// URLEncoder writes form encoding, where a space is a plus sign. A query value read as a URI needs %20.
private fun queryValue(value: String): String = URLEncoder.encode(value, "UTF-8").replace("+", "%20")

@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun FeedbackPanel(onFeedback: (FeedbackType) -> Unit) {
    SettingsPanel {
        Text("feedback", style = DeftTypography.title)
        Text(
            "Opens the feedback page in your browser. Nothing is sent until you submit the form.",
            style = DeftTypography.body,
            color = LocalDeftColors.current.muted,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FeedbackType.entries.forEach { type ->
                DeftButton(
                    type.label,
                    { onFeedback(type) },
                    style = DeftButtonStyle.Secondary,
                    icon = DeftActionIcons.ExternalLink,
                )
            }
        }
    }
}
