import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.pdfcraft.mobile"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.scag95.pdfreader"
        minSdk = 26
        targetSdk = 36
        versionCode = 9
        versionName = "1.0.2"

        ndk {
            // Phones use arm64-v8a (CI default). Local emulator builds pass
            // -Ppdfcraft.abis=arm64-v8a,x86_64 (see scripts/build-local.sh).
            val abis = (project.findProperty("pdfcraft.abis") as String?) ?: "arm64-v8a"
            val abiList = abis.split(",").map { it.trim() }.filter { it.isNotEmpty() }
            require(abiList.isNotEmpty()) { "pdfcraft.abis must list at least one ABI" }
            abiFilters += abiList
        }
    }

    // Upload key lives outside the repository (never committed). Path from
    // -Ppdfreader.signing=<file> or PDFREADER_SIGNING, default
    // ~/.android-keys/pdfreader-upload.properties with storeFile, storePassword,
    // keyAlias and keyPassword. Without it, release falls back to the debug key.
    val signingFile = file(
        (project.findProperty("pdfreader.signing") as String?)
            ?: System.getenv("PDFREADER_SIGNING")
            ?: "${System.getProperty("user.home")}/.android-keys/pdfreader-upload.properties"
    )
    val uploadSigning = signingFile.takeIf { it.isFile }?.let { f ->
        Properties().apply { f.inputStream().use { load(it) } }
    }
    signingConfigs {
        if (uploadSigning != null) {
            create("upload") {
                storeFile = file(uploadSigning.getProperty("storeFile"))
                storePassword = uploadSigning.getProperty("storePassword")
                keyAlias = uploadSigning.getProperty("keyAlias")
                keyPassword = uploadSigning.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = if (uploadSigning != null) {
                signingConfigs.getByName("upload")
            } else {
                logger.warn("pdfreader: no upload key at $signingFile, release signed with the debug key")
                signingConfigs.getByName("debug")
            }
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

    sourceSets {
        getByName("main") {
            jniLibs.srcDirs("src/main/jniLibs")
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.01.01")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    testImplementation("junit:junit:4.13.2")
}
