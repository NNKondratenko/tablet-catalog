plugins {
    // AGP 9 compiles Kotlin itself.
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// The RuStore signing key never enters the repository. CI writes it from secrets and passes
// these four values as environment variables; locally they can be set the same way.
// Without them the release build is signed with the debug key: it installs and runs,
// but such a file must not be uploaded to the store (CI refuses to publish it).
val releaseKeystore: String? = System.getenv("RELEASE_KEYSTORE")?.takeIf { it.isNotBlank() && file(it).exists() }

android {
    namespace = "ru.nnk.tabletcatalog"
    compileSdk = 37

    defaultConfig {
        applicationId = "ru.nnk.tabletcatalog"
        // Android 8.0+: covers every tablet still sold for showrooms.
        minSdk = 26
        targetSdk = 36
        // CI passes the run number: every upload to RuStore needs a higher versionCode.
        versionCode = (findProperty("versionCode") as String?)?.toIntOrNull() ?: 1
        versionName = "1.0.0"
    }

    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = file(releaseKeystore)
                storeType = "PKCS12"
                storePassword = System.getenv("RELEASE_STORE_PASSWORD")
                keyAlias = System.getenv("RELEASE_KEY_ALIAS")
                keyPassword = System.getenv("RELEASE_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // JPEGs are already compressed; storing them as is keeps asset reads cheap.
    androidResources {
        noCompress += listOf("jpg", "jpeg", "png", "webp")
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.coil.compose)
    implementation(libs.kotlinx.serialization.json)
    testImplementation(libs.junit)
}
