package com.example.powerschedule.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.powerschedule.data.AppUpdateInfo
import com.example.powerschedule.data.UpdateUiState
import com.example.powerschedule.ui.icons.AppIcons
import com.example.powerschedule.ui.theme.AppTheme
import com.example.powerschedule.ui.theme.BodyMd
import com.example.powerschedule.ui.theme.BodySm
import com.example.powerschedule.ui.theme.LabelLg
import com.example.powerschedule.ui.theme.MonoSm
import com.example.powerschedule.ui.theme.PowerScheduleTheme
import com.example.powerschedule.ui.theme.TitleMd
import java.io.File
import java.util.Locale

private val UpdateCardShape = RoundedCornerShape(26.dp)
private val UpdateNotesShape = RoundedCornerShape(16.dp)
private val UpdateButtonShape = RoundedCornerShape(14.dp)

@Composable
fun UpdateDialog(
    state: UpdateUiState,
    currentVersion: String,
    canInstallPackages: Boolean,
    onDownloadClick: (AppUpdateInfo) -> Unit,
    onInstallClick: () -> Unit,
    onAllowInstallClick: () -> Unit,
    onOpenBrowserClick: (String) -> Unit,
    onDismiss: () -> Unit
) {
    if (state is UpdateUiState.Idle) return

    val isCancellable = state !is UpdateUiState.Downloading
    val extended = AppTheme.extendedColors
    val colors = MaterialTheme.colorScheme

    Dialog(
        onDismissRequest = { if (isCancellable) onDismiss() },
        properties = DialogProperties(
            dismissOnBackPress = isCancellable,
            dismissOnClickOutside = isCancellable,
            usePlatformDefaultWidth = false
        )
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            shape = UpdateCardShape,
            color = extended.surfaceContainerLowest,
            tonalElevation = 0.dp,
            shadowElevation = 18.dp,
            border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.45f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val isError = state is UpdateUiState.Error
                val badgeBg = if (isError) colors.errorContainer else extended.primaryTint
                val badgeFg = if (isError) colors.onErrorContainer else extended.onPrimaryTint

                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(badgeBg),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isError) AppIcons.Bolt else AppIcons.Sync,
                        contentDescription = null,
                        tint = badgeFg,
                        modifier = Modifier.size(28.dp)
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                when (state) {
                    UpdateUiState.Idle -> Unit

                    is UpdateUiState.Available -> {
                        val info = state.info
                        val hasApk = !info.apkDownloadUrl.isNullOrBlank()
                        val sizeLabel = formatSize(info.apkSizeBytes)

                        Text(
                            text = "Доступне оновлення",
                            style = TitleMd.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.onSurface,
                            textAlign = TextAlign.Center
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        VersionTransitionPill(
                            currentVersion = currentVersion,
                            newVersion = info.versionName,
                            sizeLabel = sizeLabel
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 200.dp)
                                .clip(UpdateNotesShape)
                                .background(extended.surfaceContainerLow)
                                .border(
                                    width = 1.dp,
                                    color = colors.outlineVariant.copy(alpha = 0.3f),
                                    shape = UpdateNotesShape
                                )
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                        ) {
                            Text(
                                text = info.releaseNotes.ifBlank {
                                    "На GitHub вийшла нова версія додатку. Оновіться, щоб отримати останні зміни та виправлення."
                                },
                                style = BodySm,
                                color = colors.onSurfaceVariant
                            )
                        }

                        Spacer(modifier = Modifier.height(18.dp))

                        Button(
                            onClick = {
                                if (hasApk) onDownloadClick(info) else onOpenBrowserClick(info.htmlUrl)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                            shape = UpdateButtonShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.primary,
                                contentColor = colors.onPrimary
                            )
                        ) {
                            Text(
                                text = if (hasApk) "Оновити до v${info.versionName}" else "Відкрити GitHub",
                                style = LabelLg
                            )
                        }

                        Spacer(modifier = Modifier.height(4.dp))

                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Пізніше",
                                style = LabelLg,
                                color = colors.onSurfaceVariant
                            )
                        }
                    }

                    is UpdateUiState.Downloading -> {
                        Text(
                            text = "Завантаження оновлення",
                            style = TitleMd.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.onSurface,
                            textAlign = TextAlign.Center
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        VersionTransitionPill(
                            currentVersion = currentVersion,
                            newVersion = state.info.versionName,
                            sizeLabel = formatSize(state.info.apkSizeBytes)
                        )

                        Spacer(modifier = Modifier.height(20.dp))

                        val percent = state.progressPercent
                        if (percent != null) {
                            LinearProgressIndicator(
                                progress = { percent / 100f },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(CircleShape),
                                color = colors.primary,
                                trackColor = extended.surfaceContainerHigh,
                                strokeCap = StrokeCap.Round
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "$percent%",
                                style = MonoSm.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.primary
                            )
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(CircleShape),
                                color = colors.primary,
                                trackColor = extended.surfaceContainerHigh,
                                strokeCap = StrokeCap.Round
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "Підготовка файлу APK...",
                                style = BodySm,
                                color = colors.onSurfaceVariant
                            )
                        }
                    }

                    is UpdateUiState.ReadyToInstall -> {
                        Text(
                            text = "Оновлення готове",
                            style = TitleMd.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.onSurface,
                            textAlign = TextAlign.Center
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        VersionTransitionPill(
                            currentVersion = currentVersion,
                            newVersion = state.info.versionName,
                            sizeLabel = null
                        )

                        Spacer(modifier = Modifier.height(14.dp))

                        Text(
                            text = if (canInstallPackages) {
                                "Файл v${state.info.versionName} завантажено. Натисніть «Встановити», щоб оновити додаток."
                            } else {
                                "Файл завантажено. Дозвольте встановлення з цього джерела в налаштуваннях, потім поверніться і натисніть «Встановити»."
                            },
                            style = BodyMd,
                            color = colors.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )

                        Spacer(modifier = Modifier.height(20.dp))

                        Button(
                            onClick = {
                                if (canInstallPackages) onInstallClick() else onAllowInstallClick()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                            shape = UpdateButtonShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.primary,
                                contentColor = colors.onPrimary
                            )
                        ) {
                            Text(
                                text = if (canInstallPackages) "Встановити" else "Відкрити налаштування",
                                style = LabelLg
                            )
                        }

                        Spacer(modifier = Modifier.height(4.dp))

                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Пізніше",
                                style = LabelLg,
                                color = colors.onSurfaceVariant
                            )
                        }
                    }

                    is UpdateUiState.Error -> {
                        Text(
                            text = "Не вдалося оновити",
                            style = TitleMd.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.onSurface,
                            textAlign = TextAlign.Center
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        Text(
                            text = state.message,
                            style = BodyMd,
                            color = colors.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )

                        Spacer(modifier = Modifier.height(20.dp))

                        Button(
                            onClick = { onOpenBrowserClick(state.info.htmlUrl) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                            shape = UpdateButtonShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.primary,
                                contentColor = colors.onPrimary
                            )
                        ) {
                            Text(
                                text = "Відкрити GitHub",
                                style = LabelLg
                            )
                        }

                        Spacer(modifier = Modifier.height(4.dp))

                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Закрити",
                                style = LabelLg,
                                color = colors.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VersionTransitionPill(
    currentVersion: String,
    newVersion: String,
    sizeLabel: String?
) {
    val extended = AppTheme.extendedColors
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(extended.primaryTint)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "v$currentVersion",
            style = MonoSm,
            color = extended.onPrimaryTint.copy(alpha = 0.72f)
        )
        Text(
            text = "→",
            style = MonoSm,
            color = extended.onPrimaryTint
        )
        Text(
            text = "v$newVersion",
            style = MonoSm.copy(fontWeight = FontWeight.Bold),
            color = extended.onPrimaryTint
        )
        if (sizeLabel != null) {
            Text(
                text = "· $sizeLabel",
                style = MonoSm,
                color = extended.onPrimaryTint.copy(alpha = 0.72f)
            )
        }
    }
}

private fun formatSize(bytes: Long): String? {
    if (bytes <= 0L) return null
    val mb = bytes / (1024.0 * 1024.0)
    return String.format(Locale.ROOT, "%.1f МБ", mb)
}

@Preview(showBackground = true)
@Composable
private fun UpdateDialogAvailablePreview() {
    PowerScheduleTheme {
        UpdateDialog(
            state = UpdateUiState.Available(
                info = AppUpdateInfo(
                    versionName = "1.1",
                    tagName = "v1.1",
                    releaseNotes = "• Автоматична перевірка оновлень з GitHub\n• Покращена швидкість синхронізації графіка",
                    apkDownloadUrl = "https://example.com/app.apk",
                    htmlUrl = "https://github.com/xx0loxi/graph/releases/latest",
                    apkSizeBytes = 14L * 1024L * 1024L
                )
            ),
            currentVersion = "1.0",
            canInstallPackages = true,
            onDownloadClick = {},
            onInstallClick = {},
            onAllowInstallClick = {},
            onOpenBrowserClick = {},
            onDismiss = {}
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun UpdateDialogReadyPreview() {
    PowerScheduleTheme {
        UpdateDialog(
            state = UpdateUiState.ReadyToInstall(
                info = AppUpdateInfo(
                    versionName = "1.1",
                    tagName = "v1.1",
                    releaseNotes = "",
                    apkDownloadUrl = "https://example.com/app.apk",
                    htmlUrl = "https://github.com/xx0loxi/graph/releases/latest",
                    apkSizeBytes = 14L * 1024L * 1024L
                ),
                apkFile = File("dummy.apk")
            ),
            currentVersion = "1.0",
            canInstallPackages = true,
            onDownloadClick = {},
            onInstallClick = {},
            onAllowInstallClick = {},
            onOpenBrowserClick = {},
            onDismiss = {}
        )
    }
}
