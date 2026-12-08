package com.kmab.deft.feature.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.core.net.toUri
import com.kmab.deft.core.designsystem.DeftButton
import com.kmab.deft.core.designsystem.DeftButtonStyle
import com.kmab.deft.core.designsystem.DeftNoticeKind
import com.kmab.deft.core.designsystem.DeftTypography
import com.kmab.deft.core.designsystem.LocalDeftColors
import com.kmab.deft.core.designsystem.LocalDeftNoticeState
import com.kmab.deft.core.designsystem.icons.DeftActionIcons

private const val SOURCE_URL = "https://github.com/kmab5/deft"
private const val LICENSE_URL = "$SOURCE_URL/blob/main/LICENSE"
private const val AUTHOR_URL = "https://kmab5.github.io"

@Composable
internal fun AboutScreen(
    onBack: () -> Unit,
    updates: (@Composable () -> Unit)? = null,
) {
    val context = LocalContext.current
    var showNotices by rememberSaveable { mutableStateOf(false) }
    if (showNotices) {
        ThirdPartyNotices { showNotices = false }
        return
    }
    val notices = LocalDeftNoticeState.current
    val versionName =
        remember(context) {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "unavailable"
        }
    val icon =
        remember(context) {
            context.applicationInfo
                .loadIcon(context.packageManager)
                .toBitmap()
                .asImageBitmap()
        }
    AboutContent(
        versionName = versionName,
        onBack = onBack,
        openUri = { uri ->
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, uri.toUri()))
            } catch (_: ActivityNotFoundException) {
                notices?.show("No browser is available to open this link.", DeftNoticeKind.Error)
            }
        },
        icon = icon,
        onNotices = { showNotices = true },
        updates = updates,
    )
}

/**
 * [updates] draws the updates section, heading included. The code that checks for releases lives outside this
 * module. A null slot leaves no panel behind.
 */
@Composable
internal fun AboutContent(
    versionName: String,
    onBack: () -> Unit,
    openUri: (String) -> Unit,
    icon: ImageBitmap? = null,
    onNotices: () -> Unit = {},
    androidRelease: String = Build.VERSION.RELEASE.orEmpty(),
    updates: (@Composable () -> Unit)? = null,
) {
    SettingsPage("about", onBack) {
        IdentityPanel(versionName, icon, openUri, onNotices)
        if (updates != null) SettingsPanel(Modifier.testTag("about-updates")) { updates() }
        FeedbackPanel { type -> openUri(feedbackUrl(type, versionName, androidRelease)) }
        PrivacyPanel()
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun IdentityPanel(
    versionName: String,
    icon: ImageBitmap?,
    openUri: (String) -> Unit,
    onNotices: () -> Unit,
) {
    val colors = LocalDeftColors.current
    SettingsPanel {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) Image(icon, contentDescription = null, modifier = Modifier.size(56.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("deft", style = DeftTypography.display)
                Text("version $versionName", style = DeftTypography.mono, color = colors.muted)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Made by", style = DeftTypography.body)
            DeftButton(
                "kmab",
                { openUri(AUTHOR_URL) },
                style = DeftButtonStyle.Text,
                icon = DeftActionIcons.ExternalLink,
            )
        }
        HorizontalDivider(color = colors.line)
        Text("license", style = DeftTypography.title)
        Text("GNU General Public License v3.0", style = DeftTypography.body, color = colors.muted)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DeftButton(
                "source code",
                { openUri(SOURCE_URL) },
                style = DeftButtonStyle.Secondary,
                icon = DeftActionIcons.Source,
            )
            DeftButton(
                "GPL-3.0",
                { openUri(LICENSE_URL) },
                style = DeftButtonStyle.Secondary,
                icon = DeftActionIcons.License,
            )
            DeftButton("third-party licenses", onNotices, style = DeftButtonStyle.Secondary)
        }
    }
}

@Composable
private fun PrivacyPanel() {
    SettingsPanel {
        Text("privacy", style = DeftTypography.title)
        Text(
            "Deft works offline and needs no account. It stores your library and reading activity on this " +
                "device. When it starts, Deft asks GitHub whether a newer release exists; you can turn this " +
                "off under updates. An update is downloaded only when you ask for it. When you request " +
                "edition matching, Deft sends an ISBN or title and first author to Open Library. Cover " +
                "downloads also contact Open Library. Feedback opens a web page in your browser.",
            style = DeftTypography.body,
            color = LocalDeftColors.current.muted,
        )
    }
}
