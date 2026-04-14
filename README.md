# Getting Started with the VitalOS Android SDK

This guide walks you through integrating the VitalOS Android SDK into your app — from adding dependencies to syncing your first health data record.

---

## Requirements

- Android minSdk **26** (Android 8.0+)
- Kotlin **1.9+** or Java **17+**
- A physical Android device with Bluetooth LE support (BLE cannot be tested on an emulator)

---

## Step 1 — Add the Modules

The SDK ships as two Gradle modules. Copy them into your project (or publish them to your local/private Maven repository), then declare them in your `settings.gradle.kts`:

```kotlin
// settings.gradle.kts
include(":vitalos-sdk")
include(":vitalos-sdk-ble")      // default native BLE implementation (optional)
```

Then add the dependencies to your app module:

```kotlin
// app/build.gradle.kts
dependencies {
    implementation(project(":vitalos-sdk"))
    implementation(project(":vitalos-sdk-ble"))   // include for the built-in BLE implementation
}
```

> **Tip:** If you want to use your own BLE library, only depend on `:vitalos-sdk` and implement `BleConnectionProvider` yourself (see [Bring Your Own BLE](#bring-your-own-ble) below).

### Consuming from a private Maven repository

If VitalOS publishes AARs to your registry (for example GitHub Packages), add that repository next to `google()` / `mavenCentral()` in `settings.gradle.kts` (or your version catalog / `dependencyResolutionManagement`), then depend on published coordinates instead of `project(...)`:

```kotlin
dependencies {
    implementation("co.vitalos.android:vitalos-sdk:0.1.0-SNAPSHOT")
    implementation("co.vitalos.android:vitalos-sdk-ble:0.1.0-SNAPSHOT")
}
```

Use the version VitalOS gives you for each drop. For GitHub Packages, you typically authenticate with a personal access token that has `read:packages` (the exact `maven { url = ... }` block is provided by whoever hosts the repo).

---

## Step 2 — Add Permissions

Add the following to your app's `AndroidManifest.xml`:

```xml
<!-- Android 12+ -->
<uses-permission android:name="android.permission.BLUETOOTH_CONNECT" />
<uses-permission android:name="android.permission.BLUETOOTH_SCAN" />

<!-- Android 11 and below -->
<uses-permission android:name="android.permission.BLUETOOTH" android:maxSdkVersion="30" />
<uses-permission android:name="android.permission.BLUETOOTH_ADMIN" android:maxSdkVersion="30" />
<uses-permission android:name="android.permission.ACCESS_FINE_LOCATION" />

<!-- Mark as BLE-required (optional) -->
<uses-feature android:name="android.hardware.bluetooth_le" android:required="true" />
```

You must also request `BLUETOOTH_SCAN` and `BLUETOOTH_CONNECT` at runtime on Android 12+. A minimal example:

```kotlin
ActivityCompat.requestPermissions(
    this,
    arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT),
    MY_PERMISSION_REQUEST_CODE
)
```

---

## Step 3 — Scan for Devices

Use Android's built-in `BluetoothLeScanner` to find nearby VitalOS devices. They advertise the VitalOS service UUID and a manufacturer ID of `0xF157`.

```kotlin
import co.vitalos.android.sdk.core.protocol.VitalOsProtocol

val bluetoothManager = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
val scanner = bluetoothManager.adapter.bluetoothLeScanner

val filter = ScanFilter.Builder()
    .setServiceUuid(ParcelUuid(VitalOsProtocol.SERVICE_UUID))
    .build()

val settings = ScanSettings.Builder()
    .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
    .build()

scanner.startScan(listOf(filter), settings, object : ScanCallback() {
    override fun onScanResult(callbackType: Int, result: ScanResult) {
        val deviceId = result.device.address   // use this as the deviceId
        val name = result.device.name ?: "VitalOS Device"
        println("Found: $name ($deviceId)")
    }
})
```

---

## Step 4 — Create a Device

Once you have a device MAC address from the scan, create a `VitalOsDevice`. Pass in the plugins you want to use:

```kotlin
import co.vitalos.android.sdk.ble.AndroidBleConnectionProvider
import co.vitalos.android.sdk.device.VitalOsDevice
import co.vitalos.android.sdk.features.health.VitalOsHealthPlugin
import co.vitalos.android.sdk.features.messaging.VitalOsMessagingPlugin

val connectionProvider = AndroidBleConnectionProvider(context)

val device = VitalOsDevice.create(
    connectionProvider = connectionProvider,
    deviceId = "AA:BB:CC:DD:EE:FF",   // MAC address from scan
    name = "My VitalOS Watch",
    plugins = listOf(
        VitalOsMessagingPlugin(),
        VitalOsHealthPlugin(),
    )
)
```

---

## Step 5 — Connect

Call `connect()` from a coroutine (e.g. inside a `ViewModel`):

```kotlin
viewModelScope.launch {
    try {
        device.connect()
        println("Connected!")
    } catch (e: VitalOsConnectionFailedException) {
        println("Failed to connect: ${e.message}")
    }
}
```

Observe connection state changes reactively:

```kotlin
viewModelScope.launch {
    device.connectionState.collect { state ->
        when (state) {
            DeviceConnectionState.CONNECTED    -> showConnectedUI()
            DeviceConnectionState.CONNECTING   -> showSpinner()
            DeviceConnectionState.DISCONNECTED -> showDisconnectedUI()
        }
    }
}
```

---

## Step 6 — Sync Health Data

Once connected, use the `VitalOsHealthPlugin` to fetch aggregated health records. Bulk range sync is delivered over the command router as `HEALTH_SYNC_NOTIFICATION` / `SLEEP_SYNC_NOTIFICATION` (you do **not** need `VitalOsMessagingPlugin` for health/sleep sync):

```kotlin
val health = device.getPlugin<VitalOsHealthPlugin>()

viewModelScope.launch {
    val to = Date()
    val from = Date(to.time - 7 * 24 * 60 * 60 * 1000L)   // last 7 days

    val uploads = health.getHealthData(from, to)

    uploads.forEach { upload ->
        upload.recordsList.forEach { record ->
            println("${Date(record.timestamp)}: HR=${record.avgHeartRate} bpm, steps=${record.steps}")
        }
    }
}
```

Subscribe to real-time notifications whenever new data is available on the device:

```kotlin
viewModelScope.launch {
    health.healthDataNotifications.collect { notification ->
        println("New health data: ${notification.recordCount} records available")
    }
}
```

---

## Step 7 — Disconnect and Clean Up

Always disconnect and dispose when finished (e.g. in `onCleared()` or `onDestroy()`):

```kotlin
viewModelScope.launch {
    device.disconnect()
    device.dispose()
    connectionProvider.dispose()
}
```

---

## Java Usage

Every `suspend` function has a `CompletableFuture` equivalent in the `interop` package:

```java
import co.vitalos.android.sdk.interop.VitalOsDeviceJavaExt;
import co.vitalos.android.sdk.interop.HealthPluginJavaExt;

// Connect
VitalOsDeviceJavaExt.connectAsync(device, scope)
    .thenAccept(unit -> System.out.println("Connected!"))
    .exceptionally(err -> { System.err.println(err.getMessage()); return null; });

// Observe state
VitalOsDeviceJavaExt.addConnectionStateListener(device, scope, state ->
    System.out.println("State: " + state)
);

// Fetch health data (list of chunks; sum record counts as needed)
HealthPluginJavaExt.getHealthDataAsync(healthPlugin, from, to, scope)
    .thenAccept(uploads -> {
        int n = 0;
        for (co.vitalist.protocol.VitalOSProtocolHealth.HealthDataUpload u : uploads) {
            n += u.getRecordsCount();
        }
        System.out.println(n + " records");
    });
```

---

## Bring Your Own BLE

If you prefer a different BLE library (e.g. Nordic Android-BLE-Library, RxAndroidBle), you can skip `:vitalos-sdk-ble` entirely and implement two interfaces:

### `BleTransport`

Represents the connected characteristic pair, ready for reading and writing:

```kotlin
class MyBleTransport : BleTransport {
    override val mtu: Int = 247
    override val onDataReceived: Flow<ByteArray> = /* your library's indication flow */
    override suspend fun write(data: ByteArray) { /* write to characteristic */ }
    override suspend fun enableIndications() { /* write 0x0002 to CCCD */ }
    override suspend fun disableIndications() { /* write 0x0000 to CCCD */ }
    override fun close() { /* disconnect / close */ }
}
```

### `BleConnectionProvider`

Manages the full lifecycle: connect, bond, MTU, service discovery:

```kotlin
class MyBleConnectionProvider : BleConnectionProvider {
    override fun connectionState(deviceId: String): Flow<BleConnectionState> = TODO()
    override fun bondState(deviceId: String): Flow<BleBondState> = TODO()
    override suspend fun connect(deviceId: String, requestedMtu: Int): BleTransport = TODO()
    override suspend fun disconnect(deviceId: String) = TODO()
    override suspend fun createBond(deviceId: String) = TODO()
    override suspend fun removeBond(deviceId: String) = TODO()
}
```

Use `VitalOsProtocol.SERVICE_UUID`, `WRITE_CHAR_UUID`, and `INDICATE_CHAR_UUID` to locate the correct GATT characteristics during service discovery.

Then pass your implementation to `VitalOsDevice.create()`:

```kotlin
val device = VitalOsDevice.create(
    connectionProvider = MyBleConnectionProvider(),
    deviceId = deviceId,
    plugins = listOf(VitalOsMessagingPlugin(), VitalOsHealthPlugin())
)
```

---

## Error Handling

All SDK operations throw subclasses of `VitalOsException`:

| Exception | When it's thrown |
|---|---|
| `VitalOsConnectionFailedException` | BLE connection or setup failed |
| `VitalOsBondingFailedException` | Bluetooth pairing failed or timed out |
| `VitalOsServiceDiscoveryException` | VitalOS GATT service or characteristics not found |
| `VitalOsRequestTimedOutException` | Device did not respond within 15 seconds |
| `VitalOsDeviceException` | Device returned an error response |
| `VitalOsUnsupportedFeatureException` | Feature not supported on this device firmware |
| `VitalOsDisconnectedException` | Device disconnected mid-operation |
| `VitalOsPermissionException` | Required Bluetooth permission not granted |
| `VitalOsBluetoothUnavailableException` | Bluetooth adapter is off or unavailable |

---

## Sample App

A complete working example is included in the `sample-app` module. It demonstrates:

- Requesting BLE permissions
- Scanning for VitalOS devices
- Connecting and displaying connection state
- Syncing and displaying 7 days of health records

Open `vitalos_android` as a project in Android Studio and run the `sample-app` configuration on a physical device.

**How dependencies are chosen (default: automatic):**

- **`VITALOS_SAMPLE_USE_PUBLISHED_SDK` unset or `auto`** — If this Gradle build **includes** `:vitalos-sdk` (full `vitalos_android` checkout), the sample uses **`project(":vitalos-sdk")` / `project(":vitalos-sdk-ble")`**. If you open **only** a standalone repo that contains `sample-app` and does **not** include those modules, Gradle uses **Maven coordinates** instead (same as your clients).
- **`true` / `published` / `remote`** — Always use Maven (`co.vitalos.android:vitalos-sdk` / `vitalos-sdk-ble`).
- **`false` / `local`** — Always use project dependencies (fails if the SDK modules are not included).

For the **Maven** path, set **`VITALOS_SDK_VERSION`** to a released version, or leave it unset to default to **`+`** (resolve the **latest** version Gradle finds in your repositories). Configure **`VITALOS_MAVEN_REPOSITORY_URL`** (and credentials if needed) for GitHub Packages, or run **`publishToMavenLocal`** so **`mavenLocal()`** can satisfy **`+`**.

**Note:** The sample is an Android **application**, not a library, so it is not uploaded to Maven with the SDK. For a release bundle you typically attach a **built APK** (or App Bundle) to your release process, or ship the `sample-app` **source tree** so it exercises the packaged AARs when the SDK is not on the classpath as projects.

---

## Publishing the SDK (maintainers)

Published coordinates are defined in `gradle.properties` as `VITALOS_SDK_GROUP` and `VITALOS_SDK_VERSION`.

**Documentation on the package page:** Maven registries (including GitHub Packages) do **not** render a full README on the package the way npm does. The **`<description>`** in the published **`.pom`** (and the **`getting-started`** `.md` artifact on `vitalos-sdk`) is what carries the GETTING_STARTED link; GitHub’s web UI may show little or no POM text—open the **`.pom`** file for your version under **Assets** if you need to confirm.

This project:

- Writes **POM metadata** (`name`, `description`, optional `url`) for each library. Set **`VITALOS_SDK_PROJECT_URL`** (e.g. your repo) in `gradle.properties` if you want a **`url`** in the POM. For **`VITALOS_SDK_DOCS_URL`**, **`./scripts/publish-maven.sh`** (local or remote) **auto-sets** `-PVITALOS_SDK_DOCS_URL` to **`GETTING_STARTED.md` at the current commit** when `git` `origin` is **Bitbucket** or **GitHub** (e.g. `https://bitbucket.org/workspace/repo/src/<commit>/GETTING_STARTED.md`). Use **`--no-doc-url`** to skip that and rely on `gradle.properties` instead.
- Publishes an extra file **`vitalos-sdk-*-getting-started.md`** (classifier `getting-started`) with the contents of **`GETTING_STARTED.md`**, so the integration guide appears as a **downloadable artifact** next to the AAR on registries that list files per version.

Artifacts:

| Artifact ID       | Contents                          |
|-------------------|-----------------------------------|
| `vitalos-sdk`     | Core SDK                          |
| `vitalos-sdk-ble` | Default BLE implementation (depends on `vitalos-sdk`) |

**1. Set the version** — Bump `VITALOS_SDK_VERSION` for each client-facing drop (use a release label such as `0.1.0-beta1` when you are past snapshot testing).

**2. Publish locally to verify**

```bash
./gradlew :vitalos-sdk:publishReleasePublicationToMavenLocal \
         :vitalos-sdk-ble:publishReleasePublicationToMavenLocal
```

Or use the helper script (same result for local): `./scripts/publish-maven.sh` or `./scripts/publish-maven.sh local`.

Artifacts land under `~/.m2/repository/co/vitalos/android/`.

**3. Publish to a private Maven remote** — Set `VITALOS_MAVEN_PUBLISH_URL` to your repository URL. For **GitHub Packages** use `https://maven.pkg.github.com/OWNER/REPO`. Set `VITALOS_MAVEN_PUBLISH_USERNAME` and `VITALOS_MAVEN_PUBLISH_PASSWORD` if the registry requires basic auth (for GitHub, username is your GitHub username or `GITHUB_ACTOR`, password is a PAT with `write:packages`).

You can put those in project or `~/.gradle/gradle.properties`, **export them as environment variables** (same names), or add a **`.env` file** in the project root (copy from `.env.example`). Gradle reads **gradle.properties first, then environment, then `.env`** — so secrets can live in `.env` locally; add `.env` to `.gitignore` (already done). For **CI**, use secrets-backed env vars and do not commit passwords or `.env`.

Example before publishing from a shell:

```bash
export VITALOS_MAVEN_PUBLISH_URL="https://maven.pkg.github.com/OWNER/REPO"
export VITALOS_MAVEN_PUBLISH_USERNAME="your-github-username"
export VITALOS_MAVEN_PUBLISH_PASSWORD="ghp_xxxxxxxx"   # PAT with write:packages
./scripts/publish-maven.sh remote
```

That is equivalent to running `./gradlew :vitalos-sdk:publishReleasePublicationToVitalosRemoteRepository :vitalos-sdk-ble:publishReleasePublicationToVitalosRemoteRepository`.

Share read-only credentials (or a machine user with `read:packages`) with the client for the same URL.

**4. Client handoff** — Send the repository URL, authentication approach, exact version string, and a pointer to this guide’s “Consuming from a private Maven repository” section.

**5. Sample app against published artifacts** — With **`VITALOS_SAMPLE_USE_PUBLISHED_SDK=true`** (or a standalone clone without SDK modules), align **`VITALOS_SDK_VERSION`** with what you published or use **`+`**. Publish the libraries, then build the sample: `./gradlew :sample-app:assembleDebug` (or `assembleRelease`). In the full repo, leaving the default **auto** mode uses **local** SDK modules, so set **`published`** to force testing against remote AARs. Optionally add a CI step or GitHub Release asset that uploads the resulting APK.

---

## Further Reading

- [Full API documentation — README.md](README.md)
- [BLE protocol constants — VitalOsProtocol.kt](vitalos-sdk/src/main/java/co/vitalos/android/sdk/core/protocol/VitalOsProtocol.kt)
- [All command IDs — VitalOsCommand.kt](vitalos-sdk/src/main/java/co/vitalos/android/sdk/core/protocol/VitalOsCommand.kt)
