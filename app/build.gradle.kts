import java.util.Properties

plugins { id("com.android.application") }

val vp = Properties().apply {
    load(rootProject.file("version.properties").inputStream())
}

android {
    namespace = "com.zayan.netspeed"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.zayan.netspeed"
        minSdk = 33
        targetSdk = 35
        versionCode = vp.getProperty("VERSION_CODE").toInt()
        versionName = vp.getProperty("VERSION_NAME")
        ndk { abiFilters += listOf("arm64-v8a") }
    }
    signingConfigs {
        create("release") {
            val ks = System.getenv("KEYSTORE_FILE")
            if (!ks.isNullOrEmpty()) {
                storeFile = file(ks)
                storePassword = System.getenv("KEYSTORE_PASS")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASS")
            }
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
            val ks = System.getenv("KEYSTORE_FILE")
            signingConfig = if (!ks.isNullOrEmpty())
                signingConfigs.getByName("release")
            else
                signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    packaging {
        resources { excludes += listOf("META-INF/**", "kotlin/**", "DebugProbesKt.bin") }
    }
}
