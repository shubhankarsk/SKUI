plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// What of Android's tools for C++ is on the machine that builds this: the newest of the versions that are known to work. Without them SKUI is built all the same, only without
// the part that runs Jarvis's language model.
val sdk: File? = (System.getenv("ANDROID_HOME") ?: System.getenv("ANDROID_SDK_ROOT"))?.let { File(it) }
fun newest(folder: String, known: IntRange): String? = sdk?.resolve(folder)?.listFiles().orEmpty().filter { it.isDirectory }.map { it.name }
    .filter { name -> name.split('.').let { it.size >= 2 && it.all { part -> part.toIntOrNull() != null } && it[0].toInt() in known } }
    .sortedWith(compareBy({ it.split('.')[0].toInt() }, { it.split('.')[1].toInt() }, { it.split('.').getOrElse(2) { "0" }.toLong() })).lastOrNull()
val ndkHere = newest("ndk", 27..29)
val cmakeHere = newest("cmake", 3..3) ?: newest("cmake", 4..4)

android {
    namespace = "com.example.glasslauncher"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.example.glasslauncher"
        minSdk = 26
        targetSdk = 35
        versionCode = 36
        versionName = "0.30"
        // His language model runs on these processors only. On any other phone SKUI itself is the same.
        ndk { abiFilters += "arm64-v8a" }
        if (ndkHere != null && cmakeHere != null) externalNativeBuild {
            cmake { arguments += listOf("-DANDROID_STL=c++_static", "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON", "-DCMAKE_BUILD_TYPE=Release") }
        }
    }
    if (ndkHere != null && cmakeHere != null) {
        ndkVersion = ndkHere.orEmpty()
        externalNativeBuild {
            cmake {
                path = file("src/main/cpp/CMakeLists.txt")
                version = cmakeHere.orEmpty()
            }
        }
    } else {
        logger.warn("SKUI: no suitable NDK or CMake was found, so Jarvis comes without his language model.")
    }

    buildTypes {
        // Built like a release, because Compose runs far slower in a debuggable app. Keeping the debug
        // type keeps the same APK path and signing key, so updates still install over the old app.
        debug {
            isDebuggable = false
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }
    lint {
        checkReleaseBuilds = false
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
}
