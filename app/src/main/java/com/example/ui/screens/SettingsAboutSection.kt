package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Copyright
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.folioIconTint

private data class ChangelogRelease(
    val title: String,
    val tag: String,
    val highlights: List<String>,
)

private val LATEST_CHANGELOG_RELEASES = listOf(
    ChangelogRelease(
        title = "Latest Release",
        tag = "NEW",
        highlights = listOf(
            "Full Google Drive External Drive support: sign in & mount Google Drive directly inside Folio (Files & Storage tabs) with auto-reconnect, browse My Drive / Shared / Starred / Recent / Trash, cross-drive copy/move & drag-and-drop, duplicate Skip All / Overwrite All checks, in-app viewer & printing, plus quick Drive App & SAF import tools.",
            "Live transfer notifications across local/USB, Google Drive uploads/downloads & ZIP packing, and FTP/SMB transfers—with dynamic transfer speed, remaining time, Background mode, Cancel, and Skip / Skip All / Overwrite / Overwrite All conflict handling.",
            "Privacy-safe diagnostic logs: file names, folder paths, emails, IPs, Wi-Fi names, and usernames are automatically excluded and redacted before saving or sharing.",
            "Expanded file printing across PDF, images (JPG, PNG, WebP, HEIC/HEIF, AVIF, GIF, BMP, SVG), HTML pages, Office documents, Markdown, CSV, text, and source code—shown only when a printable file or photo batch is selected.",
            "About section added with latest updates changelog, creator credits, and copyright notice.",
        ),
    ),
    ChangelogRelease(
        title = "File Operations & Controls",
        tag = "PREVIOUS",
        highlights = listOf(
            "Streamlined single-line Cut, Copy, Paste, and Delete quick bar inside the file operations menu and removed redundant Duplicate actions.",
            "Drag & drop and file selection checkboxes now start disabled by default and can be enabled anytime in Settings.",
            "Dedicated Root Options menu in Settings with safety warnings and usage guidance, plus persistent last-opened folder memory per drive.",
            "Reliable in-place APK updates from external file managers and from within Folio.",
        ),
    ),
)

@Composable
internal fun SettingsAboutSection(
    modifier: Modifier = Modifier,
) {
    var showPreviousUpdates by rememberSaveable { mutableStateOf(false) }
    val latestRelease = LATEST_CHANGELOG_RELEASES.first()
    val previousReleases = LATEST_CHANGELOG_RELEASES.drop(1)

    SettingsSectionCard(
        icon = Icons.Rounded.Info,
        title = stringResource(R.string.about_section_title),
        subtitle = stringResource(R.string.about_section_subtitle),
    ) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .testTag("settings_about_section"),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // 1. App Maker / Creator info (ef1x)
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("about_maker_card"),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Code,
                            contentDescription = null,
                            tint = folioIconTint(MaterialTheme.colorScheme.primary),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.about_maker_label),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = stringResource(R.string.about_maker_name),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.about_maker_role),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // 2. Latest Updates Changelog
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("about_changelog_card"),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.NewReleases,
                        contentDescription = null,
                        tint = folioIconTint(MaterialTheme.colorScheme.secondary),
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(R.string.about_changelog_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                ChangelogReleaseBlock(release = latestRelease, isLatest = true)

                if (previousReleases.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { showPreviousUpdates = !showPreviousUpdates }
                            .padding(vertical = 6.dp, horizontal = 4.dp)
                            .testTag("about_toggle_previous_changelog"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = if (showPreviousUpdates) "Hide earlier updates" else "Show earlier updates",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Medium,
                        )
                        Icon(
                            imageVector = if (showPreviousUpdates) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = if (showPreviousUpdates) "Collapse earlier updates" else "Expand earlier updates",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    AnimatedVisibility(visible = showPreviousUpdates) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            previousReleases.forEach { release ->
                                ChangelogReleaseBlock(release = release, isLatest = false)
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // 3. Copyright Notice (tied to ef1x as creator and maintainer)
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("about_copyright_card"),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Copyright,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(R.string.about_copyright_notice),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun ChangelogReleaseBlock(
    release: ChangelogRelease,
    isLatest: Boolean,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = release.title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = if (isLatest) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                ) {
                    Text(
                        text = release.tag,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (isLatest) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                release.highlights.forEach { bullet ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(top = 6.dp)
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isLatest) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                ),
                        )
                        Text(
                            text = bullet,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}
