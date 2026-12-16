import java.util.Properties

plugins {
    id("com.android.application")
}

val versionProps = Properties().apply {
    load(rootProject.file("version.properties").inputStream())
}

android {
    namespace = "com.zayan.netspeed"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.zayan.netspeed"
        minSdk = 33
        targetSdk = 35
        versionCode = versionProps.getProperty("VERSION_CODE").toInt()
        versionName = versionProps.getProperty("VERSION_NAME")

        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // Signed with debug key so CI builds install directly; swap to a release keystore anytime.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources {
            excludes += listOf(
                "META-INF/**",
                "kotlin/**",
                "DebugProbesKt.bin"
            )
        }
    }
}
