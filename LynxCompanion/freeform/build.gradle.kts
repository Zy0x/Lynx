plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.noir.lynx.freeform"
    resourcePrefix = "lynx_freeform_"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }
    defaultConfig {
        minSdk = 26
        consumerProguardFiles("consumer-rules.pro")
    }
    buildFeatures { aidl = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(libs.androidx.annotation)
    api(libs.kotlinx.coroutines.android)
    implementation(libs.libsu.service)
    testImplementation(libs.junit)
}

tasks.withType<Test>().configureEach {
    systemProperty("freeform.resources", file("src/main/res").absolutePath)
}
