package co.vitalos.android.sample

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import co.vitalist.protocol.VitalOSProtocolHealth.HealthAggregatedDataEntry
import co.vitalist.protocol.VitalOSProtocolSleep.SleepDay
import co.vitalos.android.sdk.device.DeviceConnectionState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceScreen(
    deviceName: String,
    viewModel: DeviceViewModel,
    onNavigateBack: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(deviceName) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                        )
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ConnectionStatusCard(
                connectionState = uiState.connectionState,
                isLoading = uiState.isLoading,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (uiState.connectionState == DeviceConnectionState.CONNECTED) {
                    OutlinedButton(
                        onClick = { viewModel.disconnect() },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Disconnect")
                    }
                    Button(
                        onClick = { viewModel.syncHealthData() },
                        modifier = Modifier.weight(1f),
                        enabled = !uiState.isLoading,
                    ) {
                        Text("Health (7d)")
                    }
                    Button(
                        onClick = { viewModel.syncSleepData() },
                        modifier = Modifier.weight(1f),
                        enabled = !uiState.isLoading,
                    ) {
                        Text("Sleep (7d)")
                    }
                } else if (uiState.connectionState == DeviceConnectionState.DISCONNECTED) {
                    Button(
                        onClick = { viewModel.connect() },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !uiState.isLoading,
                    ) {
                        if (uiState.isLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Text("Connect")
                        }
                    }
                }
            }

            uiState.error?.let { error ->
                Text(
                    text = error,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            uiState.statusMessage?.let { msg ->
                Text(
                    text = msg,
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            if (uiState.healthRecords.isNotEmpty() || uiState.sleepDays.isNotEmpty()) {
                LazyColumn(
                    contentPadding = PaddingValues(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (uiState.healthRecords.isNotEmpty()) {
                        item {
                            Text(
                                text = "Health Records (${uiState.healthRecords.size})",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        items(uiState.healthRecords) { record ->
                            HealthRecordCard(record = record)
                        }
                    }
                    if (uiState.sleepDays.isNotEmpty()) {
                        item {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Sleep Days (${uiState.sleepDays.size})",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        items(uiState.sleepDays) { day ->
                            SleepDayCard(day = day)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConnectionStatusCard(
    connectionState: DeviceConnectionState,
    isLoading: Boolean,
) {
    val (label, color) = when (connectionState) {
        DeviceConnectionState.CONNECTED -> "Connected" to MaterialTheme.colorScheme.primary
        DeviceConnectionState.CONNECTING -> "Connecting..." to MaterialTheme.colorScheme.tertiary
        DeviceConnectionState.DISCONNECTED -> "Disconnected" to MaterialTheme.colorScheme.error
    }
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .padding(16.dp)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Status: $label",
                style = MaterialTheme.typography.bodyLarge,
                color = color,
                fontWeight = FontWeight.Medium,
            )
            if (connectionState == DeviceConnectionState.CONNECTING || isLoading) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            }
        }
    }
}

@Composable
private fun SleepDayCard(day: SleepDay) {
    val formatter = SimpleDateFormat("MMM d", Locale.getDefault())
    val summary = day.summary
    fun Long.toHM(): String {
        val h = this / 3_600_000
        val m = (this % 3_600_000) / 60_000
        return "${h}h ${m}m"
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = formatter.format(Date(summary.dayStartTs)),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Column {
                    Text("Total", style = MaterialTheme.typography.labelSmall)
                    Text(
                        summary.totalSleepMs.toHM(),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                }
                Column {
                    Text("Deep", style = MaterialTheme.typography.labelSmall)
                    Text(
                        summary.deepMs.toHM(),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                }
                Column {
                    Text("REM", style = MaterialTheme.typography.labelSmall)
                    Text(
                        summary.remMs.toHM(),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                }
                Column {
                    Text("Light", style = MaterialTheme.typography.labelSmall)
                    Text(
                        summary.lightMs.toHM(),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }
}

@Composable
private fun HealthRecordCard(record: HealthAggregatedDataEntry) {
    val formatter = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault())
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = formatter.format(Date(record.timestamp)),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Column {
                    Text("HR", style = MaterialTheme.typography.labelSmall)
                    Text(
                        "${record.avgHeartRate} bpm",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                }
                Column {
                    Text("Steps", style = MaterialTheme.typography.labelSmall)
                    Text(
                        "${record.steps}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                }
                Column {
                    Text("Cal", style = MaterialTheme.typography.labelSmall)
                    Text(
                        "${"%.1f".format(record.activeCalories)} kcal",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                }
                Column {
                    Text("SpO₂", style = MaterialTheme.typography.labelSmall)
                    Text(
                        "${"%.1f".format(record.spo2)}%",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }
}
