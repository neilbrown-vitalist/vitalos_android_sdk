package co.vitalos.android.sample

import android.Manifest
import android.app.Activity
import android.bluetooth.BluetoothDevice
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.companion.AssociationRequest
import android.companion.BluetoothLeDeviceFilter
import android.companion.CompanionDeviceManager
import android.content.Context
import android.content.IntentSender
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.ParcelUuid
import android.util.Log
import co.vitalos.android.sdk.core.protocol.VitalOsProtocol
import java.util.regex.Pattern
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument

private const val TAG = "MainActivity"

class MainActivity : ComponentActivity() {

    private val companionDeviceManager: CompanionDeviceManager by lazy {
        getSystemService(Context.COMPANION_DEVICE_SERVICE) as CompanionDeviceManager
    }

    // Launcher for the system BLE device picker shown by CompanionDeviceManager.
    // When BluetoothLeDeviceFilter is used, EXTRA_DEVICE contains a ScanResult — NOT a
    // BluetoothDevice directly. Extract ScanResult first, then call .device on it.
    private val devicePickerLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val scanResult: ScanResult? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                result.data?.getParcelableExtra(
                    CompanionDeviceManager.EXTRA_DEVICE,
                    ScanResult::class.java,
                )
            } else {
                @Suppress("DEPRECATION")
                result.data?.getParcelableExtra(CompanionDeviceManager.EXTRA_DEVICE)
            }
            val device = scanResult?.device
            if (device != null) {
                onDeviceChosen(device)
            } else {
                scanViewModel?.onAssociationFailed("No device returned from picker.")
            }
        } else {
            scanViewModel?.onUserCancelled()
        }
    }

    // Permission request for ACCESS_FINE_LOCATION on Android < 12
    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchAssociation()
        } else {
            scanViewModel?.onAssociationFailed(
                "Location permission is required for Bluetooth scanning on this device."
            )
        }
    }

    /** Kept so CDM callbacks can post results into it. Set once viewModel() is resolved in Compose. */
    private var scanViewModel: ScanViewModel? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            MaterialTheme {
                Surface {
                    val navController = rememberNavController()
                    val vm: ScanViewModel = viewModel()
                    scanViewModel = vm

                    val scanUiState by vm.uiState.collectAsState()

                    // Consume pending navigation events emitted by the ViewModel
                    LaunchedEffect(scanUiState.pendingNavigation) {
                        scanUiState.pendingNavigation?.let { (address, name) ->
                            vm.onNavigationConsumed()
                            navController.navigate("device/$address/$name")
                        }
                    }

                    NavHost(navController = navController, startDestination = "scan") {
                        composable("scan") {
                            ScanScreen(
                                viewModel = vm,
                                onFindDeviceClicked = { startDeviceAssociation() },
                            )
                        }

                        composable(
                            route = "device/{deviceId}/{deviceName}",
                            arguments = listOf(
                                navArgument("deviceId") { type = NavType.StringType },
                                navArgument("deviceName") { type = NavType.StringType },
                            )
                        ) { backStackEntry ->
                            val deviceId = backStackEntry.arguments?.getString("deviceId")
                                ?: return@composable
                            val deviceName = backStackEntry.arguments?.getString("deviceName")
                                ?: "VitalOS Device"
                            val context = this@MainActivity

                            val deviceViewModel = remember(deviceId) {
                                DeviceViewModel(deviceId, deviceName, context)
                            }

                            DeviceScreen(
                                deviceName = deviceName,
                                viewModel = deviceViewModel,
                                onNavigateBack = { navController.popBackStack() },
                            )
                        }
                    }
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // CompanionDeviceManager association flow
    // -------------------------------------------------------------------------

    private fun startDeviceAssociation() {
        // Android < 12 needs ACCESS_FINE_LOCATION for BLE scanning
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                locationPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
                return
            }
        }
        launchAssociation()
    }

    private fun launchAssociation() {
        scanViewModel?.onAssociationStarted()

        // Filter by device name ("Kinetic") OR by the VitalOS GATT service UUID so only
        // relevant devices appear in the system picker. Both filters are OR-ed by adding them
        // as separate entries via addDeviceFilter().
        val nameFilter = BluetoothLeDeviceFilter.Builder()
            .setNamePattern(Pattern.compile("Kinetic.*", Pattern.CASE_INSENSITIVE))
            .build()

        val name2Filter = BluetoothLeDeviceFilter.Builder()
            .setNamePattern(Pattern.compile("FireFinch.*", Pattern.CASE_INSENSITIVE))
            .build()

        val serviceUuidFilter = BluetoothLeDeviceFilter.Builder()
            .setScanFilter(
                ScanFilter.Builder()
                    .setServiceUuid(ParcelUuid(VitalOsProtocol.SERVICE_UUID))
                    .build()
            )
            .build()

        val request = AssociationRequest.Builder()
            .addDeviceFilter(nameFilter)
            .addDeviceFilter(name2Filter)
            .setSingleDevice(false) // show all matching devices, not just the first one found
            .build()

        val callback = buildCompanionCallback()

        try {
            companionDeviceManager.associate(request, callback, null)
            Log.i(TAG, "CDM association request sent")
        } catch (e: Exception) {
            Log.e(TAG, "CDM associate() failed", e)
            scanViewModel?.onAssociationFailed("Bluetooth unavailable: ${e.message}")
        }
    }

    private fun showDevicePicker(intentSender: IntentSender) {
        val request = IntentSenderRequest.Builder(intentSender).build()
        devicePickerLauncher.launch(request)
    }

    private fun onDeviceChosen(device: BluetoothDevice) {
        val name = try { device.name?.takeIf { it.isNotBlank() } } catch (_: SecurityException) { null }
            ?: "VitalOS Device"
        Log.i(TAG, "Device chosen: $name (${device.address})")
        scanViewModel?.onDeviceSelected(device.address, name)
    }

    // -------------------------------------------------------------------------
    // CompanionDeviceManager.Callback — split by API level to avoid lint errors
    // -------------------------------------------------------------------------

    private fun buildCompanionCallback(): CompanionDeviceManager.Callback {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Api33CompanionCallback()
        } else {
            LegacyCompanionCallback()
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private inner class Api33CompanionCallback : CompanionDeviceManager.Callback() {
        override fun onAssociationPending(intentSender: IntentSender) {
            Log.d(TAG, "CDM onAssociationPending (API 33+)")
            showDevicePicker(intentSender)
        }

        override fun onFailure(error: CharSequence?) {
            Log.w(TAG, "CDM association failed: $error")
            scanViewModel?.onAssociationFailed(error?.toString())
        }
    }

    private inner class LegacyCompanionCallback : CompanionDeviceManager.Callback() {
        @Deprecated("Called on API 26–32; superseded by onAssociationPending in API 33+")
        override fun onDeviceFound(chooserLauncher: IntentSender) {
            Log.d(TAG, "CDM onDeviceFound (API < 33)")
            showDevicePicker(chooserLauncher)
        }

        override fun onFailure(error: CharSequence?) {
            Log.w(TAG, "CDM association failed: $error")
            scanViewModel?.onAssociationFailed(error?.toString())
        }
    }
}
