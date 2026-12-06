plugins {
    id("com.android.application")
}

android {
    namespace = "cz.voxelsoftworks.vcstudio"
    compileSdk = 36
    ndkVersion = "27.2.12479018"

    defaultConfig {
        applicationId = "cz.voxelsoftworks.vcstudio"
        minSdk = 24
        targetSdk = 36
        versionCode = 5
        versionName = "0.3.1-prototype"
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    signingConfigs {
        // Optional release key from the environment (VC_KEYSTORE, VC_KEY_ALIAS, VC_KEYSTORE_PASSWORD, VC_KEY_PASSWORD).
        System.getenv("VC_KEYSTORE")?.let { path ->
            create("vc") {
                storeFile = file(path)
                storePassword = System.getenv("VC_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("VC_KEY_ALIAS")
                keyPassword = System.getenv("VC_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("vc") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
