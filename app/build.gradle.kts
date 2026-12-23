plugins {
    id("com.android.application")
}

android {
    namespace = "cz.voxelcraft"
    compileSdk = 36
    ndkVersion = "27.2.12479018"

    defaultConfig {
        applicationId = "cz.voxelsoftworks.voxelcraft"  // 2.4.0: new id and a lasting signing key (the old key was lost)
        minSdk = 21  // 2.5.0: Android 5.0 and newer
        targetSdk = 36
        versionCode = 43
        versionName = "4.0.0"
        // Test builds (test-build.yml sets VC_TEST_VERSION): own app id ".imgmine" so they sit beside the real game
        // with separate worlds, and a rising versionCode so each test APK updates over the one before.
        // 3.5.0: the tester edition has an id of its own, so no suffix here any more.
        // 3.1.0: the base moves from 9000 to 9300. Test builds already installed on the phone (9316, 9317)
        // sit above 9000 + run_number, so a CI build could not install over them
        // (INSTALL_FAILED_VERSION_DOWNGRADE). The base keeps every future CI build above those numbers.
        System.getenv("VC_TEST_VERSION")?.let { v ->
            versionCode = 9300 + v.toInt()
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    // 2.1.0: two editions from one code base. "normal" is the stable game (built by GitHub Actions
    // into release/), "preview" is the test build with the next version's features (built in chat),
    // installed beside it as its own app with its own worlds.
    flavorDimensions += "edition"
    productFlavors {
        create("normal") {
            dimension = "edition"
            versionName = "4.0.0"  // 4.0.0: the release carries everything of the preview and the Tester
            versionCode = 100
            resValue("string", "app_name", "VoxelCraft")
            ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
            externalNativeBuild { cmake { arguments += listOf("-DVC_PREVIEW=ON", "-DVC_RELEASE=ON") } }
        }
        create("preview") {
            dimension = "edition"
            applicationIdSuffix = ".preview"
            versionName = "3.5.0"  // the preview runs ahead of the normal edition
            versionCode = 91  // 3.5.0 final: the last preview (end of support; VoxelCraft Tester replaces it)
            versionNameSuffix = "-preview-final"
            resValue("string", "app_name", "VoxelCraft Preview")
            ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
            externalNativeBuild { cmake { arguments += listOf("-DVC_PREVIEW=ON") } }
        }
        // 3.5.0: VoxelCraft Tester, IMGMINE's test builds (test-build.yml): the preview's features under an id,
        // a name, an icon and a manifest of its own (src/devtest), so it never mixes with the game or the preview.
        create("devtest") {
            dimension = "edition"
            applicationId = "com.voxelsoftworks.tester"
            versionName = "3.5.0"
            versionNameSuffix = "-tester"
            resValue("string", "app_name", "VoxelCraft Tester")
            ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
            externalNativeBuild { cmake { arguments += listOf("-DVC_PREVIEW=ON", "-DVC_TESTER=ON") } }
        }
        // 4.0: VoxelCraft Server - the app that runs a world as a server (LAN and the VoxelSoftworks Relay),
        // with its dashboard: overview, players (kick, ban), console and settings.
        create("server") {
            dimension = "edition"
            applicationId = "com.voxelsoftworks.server"
            versionName = "4.0.0"
            versionCode = 1
            versionNameSuffix = "-server"
            resValue("string", "app_name", "VoxelCraft Server")
            ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
            externalNativeBuild { cmake { arguments += listOf("-DVC_PREVIEW=ON", "-DVC_TESTER=ON", "-DVC_SERVER=ON") } }
        }
        // VoxelCraft Classic 0.0.3: the old game as its own small app (at most 20 MB): the old world,
        // the old look and the textures of the first HTML version; no music files, no Rozhlas voice.
        create("classic") {
            dimension = "edition"
            applicationIdSuffix = ".classic"
            versionCode = 3
            versionName = "0.0.3"
            resValue("string", "app_name", "VoxelCraft Classic")
            ndk { abiFilters += listOf("arm64-v8a") }  // phones only: keeps the APK small
            externalNativeBuild { cmake { arguments += listOf("-DVC_CLASSIC=ON") } }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Signed with the debug key so the APK can be sideloaded right away.
            signingConfig = signingConfigs.getByName("debug")
            // GitHub Actions signs the normal edition with the project key (secrets), see
            // .github/workflows/release.yml: then every release installs over the one before.
            // Test builds: the stable throwaway test key (never the production key).
            if (System.getenv("VC_TEST_VERSION") != null) {
                signingConfig = signingConfigs.create("vctest") {
                    storeFile = rootProject.file("test-keys/vc-test.jks")
                    storePassword = "vctest123"
                    keyAlias = "vctest"
                    keyPassword = "vctest123"
                }
            }
            System.getenv("VC_KEYSTORE")?.let { path ->
                signingConfig = signingConfigs.create("project") {
                    storeFile = file(path)
                    storePassword = System.getenv("VC_KEYSTORE_PASSWORD")
                    keyAlias = System.getenv("VC_KEY_ALIAS")
                    keyPassword = System.getenv("VC_KEY_PASSWORD")
                }
            }
        }
    }

    // Classic leaves out the big assets (its sounds are synthesized, as they were back then).
    sourceSets {
        getByName("classic") { assets.srcDirs("src/classic/assets") }
        getByName("devtest") { assets.srcDirs("src/preview/assets") }
        getByName("server") { assets.srcDirs("src/preview/assets") }
    }
    applicationVariants.all {
        if (flavorName == "classic") {
            mergeAssetsProvider.configure {
                doLast {
                    val out = outputDir.get().asFile
                    listOf("espeak-ng-data", "trailers").forEach { project.delete(out.resolve(it)) }
                    // Only its own menu song (src/classic/assets/music/menu_theme.mp3) stays.
                    out.resolve("music").listFiles()?.filter { it.name != "menu_theme.mp3" }?.forEach { project.delete(it) }
                }
            }
        }
    }
    packaging { jniLibs { keepDebugSymbols.clear() } }

    androidResources {
        // Music is streamed straight from the APK (AssetFileDescriptor), so keep it uncompressed.
        noCompress += listOf("mp3")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
