package com.yamibo.pocket300.ui

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.yamibo.pocket300.BuildConfig
import com.yamibo.pocket300.R
import com.yamibo.pocket300.api.AppUpdateChecker
import com.yamibo.pocket300.api.AppUpdateCheckResult
import com.yamibo.pocket300.api.AvailableAppUpdate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val STARTUP_UPDATE_CHECK_DELAY_MS = 3_000L

@Composable
internal fun rememberAppUpdateState(): AppUpdateState {
    val appContext = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val state = remember(appContext, scope) {
        AppUpdateState(scope) { message ->
            Toast.makeText(appContext, message, Toast.LENGTH_SHORT).show()
        }
    }
    LaunchedEffect(state) {
        delay(STARTUP_UPDATE_CHECK_DELAY_MS)
        state.checkOnStartup()
    }
    return state
}

internal class AppUpdateState(
    private val scope: CoroutineScope,
    private val showMessage: (Int) -> Unit,
) {
    var availableUpdate by mutableStateOf<AvailableAppUpdate?>(null)
        private set
    var isChecking by mutableStateOf(false)
        private set
    var detailsVisible by mutableStateOf(false)
        private set

    suspend fun checkOnStartup() = check(manual = false)

    fun checkManually() {
        scope.launch { check(manual = true) }
    }

    fun showDetails() {
        detailsVisible = availableUpdate != null
    }

    fun dismissDetails() {
        detailsVisible = false
    }

    private suspend fun check(manual: Boolean) {
        if (isChecking) return
        isChecking = true
        try {
            when (val result = AppUpdateChecker.checkForUpdateResult(BuildConfig.VERSION_NAME)) {
                is AppUpdateCheckResult.UpdateAvailable -> {
                    availableUpdate = result.update
                    if (manual) showDetails()
                }
                AppUpdateCheckResult.UpToDate -> {
                    availableUpdate = null
                    if (manual) showMessage(R.string.update_check_up_to_date)
                }
                AppUpdateCheckResult.Failed -> {
                    if (manual) showMessage(R.string.update_check_failed)
                }
            }
        } finally {
            isChecking = false
        }
    }
}
