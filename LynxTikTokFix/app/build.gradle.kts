plugins {
    id("com.android.application")
}

android {
    namespace = "com.noir.lynx.tiktokfix"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "com.noir.lynx.tiktokfix"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0.0"
    }

    val centralKeystore = file("E:/Data/GitHub/_Signing/Lynx/lynx.keystore")
    val siblingKeystore = rootProject.file("../LynxCompanion/lynx.keystore")
    signingConfigs {
        create("lynxKey") {
            val chosen = if (centralKeystore.exists()) centralKeystore else siblingKeystore
            if (chosen.exists()) {
                storeFile = chosen
                storePassword = "lynxcompanion"
                keyAlias = "lynx"
                keyPassword = "lynxcompanion"
                enableV1Signing = true
                enableV2Signing = true
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            if (signingConfigs.getByName("lynxKey").storeFile != null) {
                signingConfig = signingConfigs.getByName("lynxKey")
            }
        }
        debug {
            if (signingConfigs.getByName("lynxKey").storeFile != null) {
                signingConfig = signingConfigs.getByName("lynxKey")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

dependencies {
    compileOnly(project(":xposed-api"))
}
