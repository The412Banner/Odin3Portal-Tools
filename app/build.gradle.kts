import org.gradle.api.tasks.Sync
import org.gradle.api.tasks.bundling.Zip

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// The tools are taken from the repo folders at build time, so the APK carries exactly the
// files that are released and checked against npu/TESTED.sha256 and npu-odin2/TESTED.sha256.
val genTools = layout.buildDirectory.dir("generated/toolassets")
val genModule = layout.buildDirectory.dir("generated/moduleassets")

val bundleTools = tasks.register<Sync>("bundleTools") {
    into(genTools.map { it.dir("tools") })
    from(rootProject.file("root")) {
        into("root")
        include("run-*.sh", "RetroidRoot/tools/*.sh", "README-FIRST.txt")
    }
    from(rootProject.file("npu")) {
        into("npu")
        include("prebuilt/**", "settings/*.sh", "magisk/npu-on.sh", "TESTED.sha256")
    }
    from(rootProject.file("npu-odin2")) {
        into("npu-odin2")
        include("ev473/prebuilt/npu_enable.ko", "ev473/settings/*.sh")
        include("prebuilt/**", "settings/*.sh", "magisk/npu-on.sh", "TESTED.sha256")
    }
}

val bundleNpuModule = tasks.register<Zip>("bundleNpuModule") {
    archiveFileName.set("odinnpu-magisk-v1.0.0.zip")
    destinationDirectory.set(genModule.map { it.dir("tools/npu") })
    from(rootProject.file("npu/magisk"))
    from(rootProject.file("npu/prebuilt/enable_cdsp_own.ko"))
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}

android {
    namespace = "com.the412banner.odin3tools"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.O3PTools"
        minSdk = 30
        targetSdk = 34
        versionCode = 5
        versionName = "1.4.0"
        buildConfigField("String", "ROOTKIT_VERSION", "\"v1.1.0\"")
        buildConfigField("String", "NPU_VERSION", "\"v1.0.1\"")
    }

    // AOSP test key (public, same as the Pocket FIT Toolbox). A fixed key lets updates install
    // over the installed app.
    signingConfigs {
        create("release") {
            storeFile = file("testkey.jks")
            storePassword = "android"
            keyAlias = "testkey"
            keyPassword = "android"
            enableV1Signing = true
            enableV2Signing = true
            enableV3Signing = true
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
        }
    }

    sourceSets["main"].assets.srcDirs(
        genTools.get().asFile,
        genModule.get().asFile,
        file("src/ci/assets"), // npu_check binaries compiled by CI (build-app.yml)
    )

    androidResources {
        noCompress += listOf("zip", "ko")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
        freeCompilerArgs += listOf(
            "-opt-in=androidx.compose.foundation.layout.ExperimentalLayoutApi",
            "-opt-in=androidx.compose.foundation.ExperimentalFoundationApi",
        )
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

val bundleOdin2NpuModule = tasks.register<Zip>("bundleOdin2NpuModule") {
    archiveFileName.set("o2pnpu-magisk-v1.0.0.zip")
    destinationDirectory.set(genModule.map { it.dir("tools/npu-odin2") })
    from(rootProject.file("npu-odin2/magisk"))
    from(rootProject.file("npu-odin2/prebuilt/npu_enable.ko"))
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}

tasks.named("preBuild") {
    dependsOn(bundleTools, bundleNpuModule, bundleOdin2NpuModule)
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.2")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.2")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
