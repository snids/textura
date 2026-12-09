plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.example.textura"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.textura"
        minSdk = 28   // Android 9: the bridge uses aligned_alloc (bionic declares it from API 28)
        targetSdk = 37
        versionCode = 1
        versionName = "0.1"

        ndk {
            abiFilters += listOf("arm64-v8a")
        }

        externalNativeBuild {
            cmake {
                arguments += "-DANDROID_STL=c++_shared"
            }
        }
    }

    buildTypes {
        release {
            // Code shrinking is off: it can remove parts the app needs and make it crash.
            // The sound engine (C) is always built optimised (src/main/cpp/CMakeLists.txt).
            optimization {
                enable = false
            }
            // Signed with the built-in test key, so the APK installs on your own tablet.
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }
    buildFeatures {
        prefab = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.oboe)
}
