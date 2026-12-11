plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.hbx.music"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.hbx.music"
        minSdk = 29
        targetSdk = 34
        versionCode = 2
        versionName = "2.0"
        resourceConfigurations += "en"
    }

    signingConfigs {
        create("hbx") {
            val ks = System.getenv("HBX_KS")
            if (ks != null) {
                storeFile = file(ks)
                storePassword = System.getenv("HBX_KS_PASS")
                keyAlias = System.getenv("HBX_KEY_ALIAS")
                keyPassword = System.getenv("HBX_KEY_PASS")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (System.getenv("HBX_KS") != null)
                signingConfigs.getByName("hbx") else signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

dependencies {
    implementation("androidx.webkit:webkit:1.10.0")
}
