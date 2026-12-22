package com.example.powerschedule.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.powerschedule.data.AppUpdateInfo
import com.example.powerschedule.data.UpdateUiState
import java.util.Locale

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
    when (state) {
        UpdateUiState.Idle -> Unit

        is UpdateUiState.Available -> {
            val info = state.info
            val hasApk = !info.apkDownloadUrl.isNullOrBlank()
            AlertDialog(
                onDismissRequest = onDismiss,
                title = {
                    Text(text = "Доступне оновлення v${info.versionName}")
                },
                text = {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        val sizeLabel = formatSize(info.apkSizeBytes)
                        Text(
                            text = buildString {
                                append("Поточна версія: v$currentVersion")
                                if (sizeLabel != null) {
                                    append(" · $sizeLabel")
                                }
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (info.releaseNotes.isNotBlank()) {
                            Text(
                                text = info.releaseNotes,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        } else {
                            Text(
                                text = "Вийшла нова версія додатку на GitHub.",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            if (hasApk) onDownloadClick(info) else onOpenBrowserClick(info.htmlUrl)
                        }
                    ) {
                        Text(if (hasApk) "Оновити" else "Відкрити")
                    }
                },
                dismissButton = {
                    TextButton(onClick = onDismiss) {
                        Text("Пізніше")
                    }
                }
            )
        }

        is UpdateUiState.Downloading -> {
            AlertDialog(
                onDismissRequest = {},
                title = {
                    Text(text = "Завантаження v${state.info.versionName}")
                },
                text = {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val percent = state.progressPercent
                        if (percent != null) {
                            LinearProgressIndicator(
                                progress = { percent / 100f },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                text = "$percent%",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            Text(
                                text = "Завантаження APK...",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                confirmButton = {}
            )
        }

        is UpdateUiState.ReadyToInstall -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                title = {
                    Text(text = "Оновлення готове")
                },
                text = {
                    Text(
                        text = if (canInstallPackages) {
                            "Файл v${state.info.versionName} завантажено. Натисніть «Встановити» для оновлення."
                        } else {
                            "Файл v${state.info.versionName} завантажено. Щоб встановити його, дозвольте встановлення з цього джерела в налаштуваннях."
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            if (canInstallPackages) onInstallClick() else onAllowInstallClick()
                        }
                    ) {
                        Text(if (canInstallPackages) "Встановити" else "Налаштування")
                    }
                },
                dismissButton = {
                    TextButton(onClick = onDismiss) {
                        Text("Пізніше")
                    }
                }
            )
        }

        is UpdateUiState.Error -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                title = {
                    Text(text = "Не вдалося оновити")
                },
                text = {
                    Text(
                        text = state.message,
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = { onOpenBrowserClick(state.info.htmlUrl) }
                    ) {
                        Text("Відкрити GitHub")
                    }
                },
                dismissButton = {
                    TextButton(onClick = onDismiss) {
                        Text("Закрити")
                    }
                }
            )
        }
    }
}

private fun formatSize(bytes: Long): String? {
    if (bytes <= 0L) return null
    val mb = bytes / (1024.0 * 1024.0)
    return String.format(Locale.ROOT, "%.1f МБ", mb)
}
