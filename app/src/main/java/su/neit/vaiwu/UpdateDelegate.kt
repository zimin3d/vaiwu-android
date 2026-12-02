package su.neit.vaiwu

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Coordinates GitHub release checks and APK downloads for [PetViewModel].
 */
internal class UpdateDelegate(
    private val scope: CoroutineScope,
    private val updater: GitHubUpdateManager,
    private val text: (Int) -> String,
    private val postSystemMessage: (String) -> Unit,
) {
    private val _state = MutableStateFlow<UpdateUiState>(UpdateUiState.Idle)
    val state: StateFlow<UpdateUiState> = _state.asStateFlow()

    fun checkForUpdates() {
        if (_state.value !is UpdateUiState.Idle &&
            _state.value !is UpdateUiState.NoUpdate &&
            _state.value !is UpdateUiState.Error
        ) return

        _state.value = UpdateUiState.Checking
        scope.launch {
            try {
                val release = withContext(Dispatchers.IO) {
                    updater.findLatestUpdate(BuildConfig.VERSION_NAME)
                }
                if (release == null) {
                    _state.value = UpdateUiState.Idle
                    postSystemMessage(text(R.string.update_none))
                } else {
                    _state.value = UpdateUiState.Available(release)
                }
            } catch (error: Exception) {
                _state.value = UpdateUiState.Error(
                    error.message ?: text(R.string.update_failed),
                )
            }
        }
    }

    fun downloadUpdate() {
        val available = _state.value as? UpdateUiState.Available ?: return
        _state.value = UpdateUiState.Downloading(available.release)
        scope.launch {
            try {
                val apk = withContext(Dispatchers.IO) {
                    updater.download(available.release) { received, total ->
                        _state.value =
                            UpdateUiState.Downloading(available.release, received, total)
                    }
                }
                updater.install(apk)
                _state.value = UpdateUiState.Idle
                postSystemMessage(text(R.string.update_confirm_install))
            } catch (_: UnknownAppSourcesRequiredException) {
                _state.value = UpdateUiState.Error(
                    text(R.string.update_unknown_source),
                )
            } catch (error: Exception) {
                _state.value = UpdateUiState.Error(
                    error.message ?: text(R.string.update_failed),
                )
            }
        }
    }

    fun dismissUpdate() {
        _state.value = UpdateUiState.Idle
    }
}
