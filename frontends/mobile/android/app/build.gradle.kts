import java.io.FileInputStream
import java.util.Properties

plugins {
    id("com.android.application")
    // The Flutter Gradle Plugin must be applied after the Android and Kotlin Gradle plugins.
    id("dev.flutter.flutter-gradle-plugin")
}

// Release builds (the ones uploaded to Google Play) are signed with the
// owner's upload key, named in android/key.properties. That file and the key
// are git-ignored and stay on the owner's PC (README, "Releasing on Google
// Play"). Without them a release build stops with a message instead of
// signing with the debug key, which Google Play refuses. Debug builds
// (flutter run) never need them.
val uploadKey = Properties().apply {
    val file = rootProject.file("key.properties")
    if (file.exists()) FileInputStream(file).use { load(it) }
}
val hasUploadKey = listOf("storeFile", "storePassword", "keyAlias", "keyPassword").all {
    !uploadKey.getProperty(it).isNullOrBlank()
}
// Phone-test release installs (tool/install_phone_build.ps1) pass a throwaway
// key via Gradle's injected signing properties so they never touch the upload
// key or require android/key.properties on a fresh machine.
val hasInjectedSigning = listOf(
    "android.injected.signing.store.file",
    "android.injected.signing.store.password",
    "android.injected.signing.key.alias",
    "android.injected.signing.key.password",
).all { !(project.findProperty(it) as? String).isNullOrBlank() }

// Map Flutter's -Ptarget-platform values to Android ABIs so single-ABI direct
// installs never bundle stray third-party .so files (like libdartjni.so) for
// other ABIs, which would trick Android into installing a 64-bit APK on a
// 32-bit phone and crashing immediately on launch.
val targetPlatformProp = (project.findProperty("target-platform") as? String).orEmpty()
val targetAbis: Set<String> = targetPlatformProp
    .split(",")
    .map { it.trim() }
    .mapNotNull {
        when (it) {
            "android-arm" -> "armeabi-v7a"
            "android-arm64" -> "arm64-v8a"
            "android-x64" -> "x86_64"
            "android-x86" -> "x86"
            else -> null
        }
    }
    .toSet()
val allAndroidAbis = setOf("armeabi-v7a", "arm64-v8a", "x86_64", "x86")

android {
    namespace = "com.habitspen.app"
    // Some plugins' Android libraries (androidx.core 1.19) need API 37 to
    // compile against. Use Flutter's default again once it is at least 37.
    compileSdk = maxOf(flutter.compileSdkVersion, 37)
    ndkVersion = flutter.ndkVersion

    compileOptions {
        // Required by flutter_local_notifications for scheduled reminders.
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    defaultConfig {
        applicationId = "com.habitspen.app"
        // You can update the following values to match your application needs.
        // For more information, see: https://flutter.dev/to/review-gradle-config.
        minSdk = flutter.minSdkVersion
        targetSdk = flutter.targetSdkVersion
        // Uses the version code from pubspec.yaml. When using split APKs, 1000 * ABI_VERSION
        // is added automatically by Flutter. (https://developer.android.com/studio/build/configure-apk-splits#configure-APK-versions)
        // You can force using the value of versionCode by specifying the `-P force-version-code-ignoring-abi=true`
        // flag during build.
        versionCode = flutter.versionCode
        versionName = flutter.versionName
        multiDexEnabled = true
    }

    signingConfigs {
        create("release") {
            if (hasUploadKey) {
                storeFile = file(uploadKey.getProperty("storeFile"))
                storePassword = uploadKey.getProperty("storePassword")
                keyAlias = uploadKey.getProperty("keyAlias")
                keyPassword = uploadKey.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            if (hasUploadKey) signingConfig = signingConfigs.getByName("release")
        }
    }

    if (targetAbis.isNotEmpty() && targetAbis.size < allAndroidAbis.size) {
        packaging {
            jniLibs {
                for (abi in allAndroidAbis - targetAbis) {
                    excludes += "lib/$abi/*.so"
                }
            }
        }
    }

    // Weak-phone measurements (docs/architecture/mobile-gotchas.md): a
    // profile build can draw with Impeller's OpenGL ES path, the one phones
    // with older graphics drivers get, instead of Vulkan. Set
    // ORG_GRADLE_PROJECT_hpImpellerBackend=opengles (or -P) for that run.
    // Profile builds only; release builds never read this.
    if (project.findProperty("hpImpellerBackend") == "opengles") {
        sourceSets.getByName("profile").manifest.srcFile("src/profileGles/AndroidManifest.xml")
    }
}

// The first step of every release build: stop here, with what to do, when the
// upload key isn't set up (see the top of this file).
tasks.matching { it.name == "preReleaseBuild" }.configureEach {
    doFirst {
        if (!hasUploadKey && !hasInjectedSigning) {
            throw GradleException(
                "Release builds are signed with the upload key, and android/key.properties " +
                    "is missing or incomplete (storeFile, storePassword, keyAlias, keyPassword). " +
                    "See README.md, \"Releasing on Google Play\". For a build to try on a phone, " +
                    "use flutter run or flutter build apk --debug.",
            )
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
    }
}

flutter {
    source = "../.."
}

dependencies {
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.4")
    // AppCompat themes for the launch screen (see res/values/styles.xml).
    implementation("androidx.appcompat:appcompat:1.7.1")
}
