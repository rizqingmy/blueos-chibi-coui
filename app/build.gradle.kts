plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    jvmToolchain(21)
}

android {
    namespace = "com.rizqing.blueoschibi"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.rizqing.blueoschibi"
        minSdk = 33
        targetSdk = 35
        versionCode = 234
        versionName = "2.3.4"

        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
        debug {
            isMinifyEnabled = false
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        jniLibs {
            excludes += "lib/*/libandroidx.graphics.path.so"
        }
    }
}

dependencies {
    implementation(libs.coui.ui)
    implementation(libs.coui.preference)
    implementation(libs.coui.icons)
    implementation(libs.coui.blur)
    implementation(libs.filament.android)
    implementation(libs.gltfio.android)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
}
