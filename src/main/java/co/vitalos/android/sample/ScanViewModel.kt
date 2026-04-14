package co.vitalos.android.sample

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ScanUiState(
    val isAssociating: Boolean = false,
    val error: String? = null,
    /** Non-null when a device has just been selected and we should navigate to DeviceScreen. */
    val pendingNavigation: Pair<String, String>? = null, // (macAddress, displayName)
)

class ScanViewModel : ViewModel() {

    private val _uiState = MutableStateFlow(ScanUiState())
    val uiState: StateFlow<ScanUiState> = _uiState.asStateFlow()

    fun onAssociationStarted() {
        _uiState.value = _uiState.value.copy(isAssociating = true, error = null)
    }

    fun onAssociationFailed(reason: String?) {
        _uiState.value = _uiState.value.copy(
            isAssociating = false,
            error = reason ?: "Could not find a device. Make sure the device is nearby and powered on.",
        )
    }

    fun onDeviceSelected(macAddress: String, name: String) {
        _uiState.value = _uiState.value.copy(
            isAssociating = false,
            error = null,
            pendingNavigation = Pair(macAddress, name),
        )
    }

    /** Called after the navigation has been consumed so it doesn't re-trigger. */
    fun onNavigationConsumed() {
        _uiState.value = _uiState.value.copy(pendingNavigation = null)
    }

    fun onUserCancelled() {
        _uiState.value = _uiState.value.copy(isAssociating = false, error = null)
    }
}
