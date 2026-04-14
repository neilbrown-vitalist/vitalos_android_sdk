plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "co.vitalos.android.sample"
    compileSdk = 35

    defaultConfig {
        applicationId = "co.vitalos.android.sample"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
    }
}

/**
 * local  — always use project(":vitalos-sdk") / ":vitalos-sdk-ble"
 * published — always use Maven coordinates
 * auto (default) — local projects if :vitalos-sdk is included in settings; otherwise Maven (standalone clone)
 */
val vitalosSampleSdkMode = (findProperty("VITALOS_SAMPLE_USE_PUBLISHED_SDK") as String?)
    ?.trim()
    ?.lowercase()
    .orEmpty()

val vitalosUsePublishedSdk = when (vitalosSampleSdkMode) {
    "true", "published", "remote" -> true
    "false", "local" -> false
    else -> rootProject.findProject(":vitalos-sdk") == null
}

val vitalosGroup = findProperty("VITALOS_SDK_GROUP") as String? ?: "co.vitalos.android"
// For Maven: explicit version, or "+" to resolve the newest version from your repos (e.g. GitHub Packages / mavenLocal)
val vitalosVersion = findProperty("VITALOS_SDK_VERSION") as String? ?: "+"

dependencies {
    if (vitalosUsePublishedSdk) {
        implementation("$vitalosGroup:vitalos-sdk:$vitalosVersion")
        implementation("$vitalosGroup:vitalos-sdk-ble:$vitalosVersion")
    } else {
        implementation(project(":vitalos-sdk"))
        implementation(project(":vitalos-sdk-ble"))
    }

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)

    val composeBom = platform(libs.compose.bom)
    implementation(composeBom)
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.lifecycle.viewmodel)
    implementation(libs.compose.runtime)
    debugImplementation(libs.compose.ui.tooling)
}
