package com.example.powerschedule

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.lifecycleScope
import com.example.powerschedule.data.AppUpdateInfo
import com.example.powerschedule.data.AppUpdater
import com.example.powerschedule.data.UpdateUiState
import com.example.powerschedule.ui.ScheduleScreen
import com.example.powerschedule.ui.ScheduleViewModel
import com.example.powerschedule.ui.UpdateDialog
import com.example.powerschedule.ui.theme.PowerScheduleTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val viewModel: ScheduleViewModel by viewModels()
    private val updateState = MutableStateFlow<UpdateUiState>(UpdateUiState.Idle)
    private val canInstallPackages = MutableStateFlow(false)
    private var currentVersionName: String = "1.0"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        currentVersionName = AppUpdater.getCurrentVersionName(this)
        canInstallPackages.value = AppUpdater.canRequestPackageInstalls(this)
        checkForAppUpdate()

        setContent {
            PowerScheduleTheme {
                val uiState by viewModel.uiState.collectAsState()
                val currentUpdateState by updateState.collectAsState()
                val allowInstall by canInstallPackages.collectAsState()

                ScheduleScreen(
                    uiState = uiState,
                    onRefreshClick = viewModel::refresh,
                    onFilterSelected = viewModel::setFilter,
                    onDaySelected = viewModel::setSelectedDay,
                    onToggleChangelog = viewModel::toggleChangelog
                )

                UpdateDialog(
                    state = currentUpdateState,
                    currentVersion = currentVersionName,
                    canInstallPackages = allowInstall,
                    onDownloadClick = ::startApkDownload,
                    onInstallClick = {
                        val ready = updateState.value as? UpdateUiState.ReadyToInstall ?: return@UpdateDialog
                        AppUpdater.installApk(this, ready.apkFile)
                    },
                    onAllowInstallClick = {
                        AppUpdater.openUnknownSourcesSettings(this)
                    },
                    onOpenBrowserClick = { url ->
                        AppUpdater.openInBrowser(this, url)
                        updateState.value = UpdateUiState.Idle
                    },
                    onDismiss = {
                        updateState.value = UpdateUiState.Idle
                    }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        canInstallPackages.value = AppUpdater.canRequestPackageInstalls(this)
    }

    private fun checkForAppUpdate() {
        lifecycleScope.launch {
            delay(3_000L)
            val info = AppUpdater.checkForUpdate(currentVersionName) ?: return@launch
            updateState.value = UpdateUiState.Available(info)
        }
    }

    private fun startApkDownload(info: AppUpdateInfo) {
        updateState.value = UpdateUiState.Downloading(info, progressPercent = null)
        lifecycleScope.launch {
            val result = AppUpdater.downloadApk(
                context = applicationContext,
                info = info,
                onProgress = { percent ->
                    if (updateState.value is UpdateUiState.Downloading) {
                        updateState.value = UpdateUiState.Downloading(info, percent)
                    }
                }
            )
            result.onSuccess { file ->
                canInstallPackages.value = AppUpdater.canRequestPackageInstalls(this@MainActivity)
                updateState.value = UpdateUiState.ReadyToInstall(info, file)
                if (canInstallPackages.value) {
                    AppUpdater.installApk(this@MainActivity, file)
                }
            }.onFailure { error ->
                updateState.value = UpdateUiState.Error(
                    info = info,
                    message = error.message ?: "Помилка завантаження оновлення."
                )
            }
        }
    }
}
