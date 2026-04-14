package co.vitalos.android.sample

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import co.vitalist.protocol.VitalOSProtocolHealth.HealthAggregatedDataEntry
import co.vitalist.protocol.VitalOSProtocolSleep.SleepDay
import co.vitalos.android.sdk.ble.AndroidBleConnectionProvider
import co.vitalos.android.sdk.device.DeviceConnectionState
import co.vitalos.android.sdk.device.VitalOsDevice
import co.vitalos.android.sdk.features.health.VitalOsHealthPlugin
import co.vitalos.android.sdk.features.messaging.VitalOsMessagingPlugin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Date

private const val TAG = "DeviceViewModel"

data class DeviceUiState(
    val connectionState: DeviceConnectionState = DeviceConnectionState.DISCONNECTED,
    val isLoading: Boolean = false,
    val healthRecords: List<HealthAggregatedDataEntry> = emptyList(),
    val sleepDays: List<SleepDay> = emptyList(),
    val error: String? = null,
    val statusMessage: String? = null,
)

class DeviceViewModel(
    private val deviceId: String,
    private val deviceName: String,
    context: Context,
) : ViewModel() {

    private val _uiState = MutableStateFlow(DeviceUiState())
    val uiState: StateFlow<DeviceUiState> = _uiState.asStateFlow()

    private val connectionProvider = AndroidBleConnectionProvider(context.applicationContext)
    private val healthPlugin = VitalOsHealthPlugin()

    private val device: VitalOsDevice = VitalOsDevice.create(
        connectionProvider = connectionProvider,
        deviceId = deviceId,
        name = deviceName,
        plugins = listOf(VitalOsMessagingPlugin(), healthPlugin),
    )

    init {
        observeConnectionState()
    }

    private fun observeConnectionState() {
        viewModelScope.launch {
            device.connectionState.collect { state ->
                _uiState.value = _uiState.value.copy(connectionState = state)
                Log.d(TAG, "Connection state changed: $state")
            }
        }
    }

    fun connect() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            try {
                device.connect()
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    statusMessage = "Connected to $deviceName",
                )
            } catch (e: Exception) {
                Log.e(TAG, "Connect failed", e)
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    error = "Connection failed: ${e.message}",
                )
            }
        }
    }

    fun disconnect() {
        viewModelScope.launch {
            try {
                device.disconnect()
                _uiState.value = _uiState.value.copy(
                    statusMessage = "Disconnected",
                    healthRecords = emptyList(),
                    sleepDays = emptyList(),
                )
            } catch (e: Exception) {
                Log.e(TAG, "Disconnect failed", e)
            }
        }
    }

    fun syncHealthData() {
        if (_uiState.value.connectionState != DeviceConnectionState.CONNECTED) return

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null, statusMessage = "Syncing health data...")
            try {
                val to = Date()
                val from = Date(to.time - 7 * 24 * 60 * 60 * 1000L) // Last 7 days
                val uploads = healthPlugin.getHealthData(from, to)
                val allRecords = uploads.flatMap { it.recordsList }
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    healthRecords = allRecords,
                    statusMessage = "Synced ${allRecords.size} records",
                )
                Log.i(TAG, "Health sync complete: ${allRecords.size} records")
            } catch (e: Exception) {
                Log.e(TAG, "Health sync failed", e)
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    error = "Health sync failed: ${e.message}",
                )
            }
        }
    }

    fun syncSleepData() {
        if (_uiState.value.connectionState != DeviceConnectionState.CONNECTED) return

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null, statusMessage = "Syncing sleep data...")
            try {
                val to = Date()
                val from = Date(to.time - 7 * 24 * 60 * 60 * 1000L)
                val days = healthPlugin.getSleepData(from, to)
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    sleepDays = days,
                    statusMessage = "Synced ${days.size} sleep days",
                )
                Log.i(TAG, "Sleep sync complete: ${days.size} days")
            } catch (e: Exception) {
                Log.e(TAG, "Sleep sync failed", e)
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    error = "Sleep sync failed: ${e.message}",
                )
            }
        }
    }

    override fun onCleared() {
        viewModelScope.launch {
            try { device.dispose() } catch (e: Exception) { /* ignore */ }
            connectionProvider.dispose()
        }
        super.onCleared()
    }
}
