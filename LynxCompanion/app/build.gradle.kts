import java.security.MessageDigest

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val repoRootDir = rootProject.projectDir.resolve("..")
val modulePropFile = repoRootDir.resolve("module.prop")
val moduleVersionName = if (modulePropFile.exists()) {
    modulePropFile.readLines().firstOrNull { it.startsWith("version=") }?.substringAfter("=")?.trim() ?: "7.0.0"
} else "7.0.0"
val bundledLynxdRev = if (modulePropFile.exists()) {
    modulePropFile.readLines().firstOrNull { it.startsWith("versionCode=") }?.substringAfter("=")?.trim()?.toIntOrNull() ?: 0
} else 0
val moduleId = if (modulePropFile.exists()) {
    modulePropFile.readLines().firstOrNull { it.startsWith("id=") }?.substringAfter("=")?.trim() ?: "Lynx"
} else "Lynx"
val companionVersionCode = 20261675
val companionVersionName = "3.4.229"

fun sha256HexFile(f: java.io.File): String {
    val md = MessageDigest.getInstance("SHA-256")
    f.inputStream().use { input ->
        val buf = ByteArray(16384)
        var read = input.read(buf)
        while (read > 0) {
            md.update(buf, 0, read)
            read = input.read(buf)
        }
    }
    return md.digest().joinToString("") { "%02x".format(it) }
}

val syncModuleAssets by tasks.registering {
    val outRoot = layout.buildDirectory.dir("generated/moduleAssets")
    val includeDirs = listOf("META-INF", "addon", "core", "platforms", "system", "webroot", "zygisk")
    val includeFiles = listOf(
        "action.sh", "config.json", "credit.md", "customize.sh", "LICENSE",
        "module.prop", "post-fs-data.sh", "README.md", "sepolicy.rule",
        "service.sh", "system.prop", "uninstall.sh", "update.json"
    )
    includeDirs.forEach { d ->
        val dir = repoRootDir.resolve(d)
        if (dir.exists()) inputs.dir(dir)
    }
    includeFiles.forEach { name ->
        val f = repoRootDir.resolve(name)
        if (f.exists()) inputs.file(f)
    }
    val assetBinLynxd = projectDir.resolve("src/main/assets/bin/lynxd")
    if (assetBinLynxd.exists()) inputs.file(assetBinLynxd)
    outputs.dir(outRoot)
    doLast {
        val modOut = outRoot.get().asFile.resolve("module")
        if (modOut.exists()) modOut.deleteRecursively()
        modOut.mkdirs()

        includeDirs.forEach { d ->
            val srcDir = repoRootDir.resolve(d)
            if (srcDir.exists()) {
                copy {
                    from(srcDir)
                    into(modOut.resolve(d))
                    // Keep lynxd single-sourced from assets/bin/lynxd to avoid duplicating 1.8 MB inside APK.
                    if (d == "system") {
                        exclude("bin/lynxd")
                    }
                    exclude("*.apk", "*.zip", "*.sha256", "*.bak*", "*.tmp", "*.log", ".git*")
                }
            }
        }
        includeFiles.forEach { name ->
            val srcFile = repoRootDir.resolve(name)
            if (srcFile.exists()) {
                srcFile.copyTo(modOut.resolve(name), overwrite = true)
            }
        }

        // Compute deterministic SHA-256 manifest for unmodified runtime files (enables safe silent 2-way sync).
        val trackedCandidates = listOf(
            "service.sh", "post-fs-data.sh", "sepolicy.rule", "uninstall.sh", "action.sh",
            "core/audio_policy_guard.sh", "core/bypass_charging.sh",
            "core/freezer_profile_guard.sh", "core/network_turbo.sh", "core/ufs_hotcache.sh",
            "webroot/app.js", "webroot/index.html", "webroot/style.css",
            "webroot/locales.js", "webroot/locale-data.js", "webroot/media-decoder.js"
        )
        val trackedEntries = linkedMapOf<String, String>()
        trackedCandidates.forEach { rel ->
            val f = modOut.resolve(rel)
            if (f.isFile) trackedEntries[rel] = sha256HexFile(f)
        }
        val lynxdSource = if (assetBinLynxd.isFile) assetBinLynxd else repoRootDir.resolve("system/bin/lynxd")
        if (lynxdSource.isFile) {
            trackedEntries["system/bin/lynxd"] = sha256HexFile(lynxdSource)
            val hudSo = layout.buildDirectory.file("generated/hudJni/arm64-v8a/liblynxhud.so").get().asFile
            if (!hudSo.exists()) {
                hudSo.parentFile?.mkdirs()
                lynxdSource.copyTo(hudSo, overwrite = true)
            }
        }

        val esc = { s: String -> s.replace("\\", "\\\\").replace("\"", "\\\"") }
        val trackedJson = trackedEntries.entries.joinToString(",\n") { (k, v) ->
            "    \"${esc(k)}\": \"${esc(v)}\""
        }
        val manifestJson = """
            {
              "moduleId": "${esc(moduleId)}",
              "moduleVersion": "${esc(moduleVersionName)}",
              "moduleVersionCode": $bundledLynxdRev,
              "appVersionName": "${esc(companionVersionName)}",
              "appVersionCode": $companionVersionCode,
              "trackedFiles": {
            $trackedJson
              }
            }
        """.trimIndent() + "\n"
        modOut.resolve("module_manifest.json").writeText(manifestJson, Charsets.UTF_8)
    }
}

val buildHudCollector by tasks.registering(Exec::class) {
    val nativeRoot = rootProject.projectDir.resolve("../native/lynxd")
    workingDir(nativeRoot)
    inputs.dir(nativeRoot.resolve("src"))
    inputs.file(nativeRoot.resolve("Cargo.toml"))
    inputs.file(modulePropFile)
    val packaged = layout.buildDirectory.file("generated/hudJni/arm64-v8a/liblynxhud.so")
    outputs.file(packaged)
    commandLine("cargo", "build", "--release", "--target", "aarch64-linux-android")
    doLast {
        copy {
            from(nativeRoot.resolve("target/aarch64-linux-android/release/lynxd"))
            into(packaged.get().asFile.parentFile)
            rename { "liblynxhud.so" }
        }
        copy {
            from(nativeRoot.resolve("target/aarch64-linux-android/release/lynxd"))
            into(projectDir.resolve("src/main/assets/bin"))
            rename { "lynxd" }
        }
        copy {
            from(nativeRoot.resolve("target/aarch64-linux-android/release/lynxd"))
            into(projectDir.resolve("src/main/assets"))
            rename { "lynxd" }
        }
    }
}
tasks.named("preBuild").configure {
    dependsOn(buildHudCollector)
    dependsOn(syncModuleAssets)
}

android {
    namespace = "com.noir.lynx"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.noir.lynx"
        minSdk = 26
        targetSdk = 34
        versionCode = companionVersionCode
        versionName = companionVersionName
        buildConfigField("String", "MODULE_VERSION_NAME", "\"$moduleVersionName\"")
        buildConfigField("int", "BUNDLED_LYNXD_REV", bundledLynxdRev.toString())

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    val centralKeystore = file("E:/Data/GitHub/_Signing/Lynx/lynx.keystore")
    val permanentKeystore = if (centralKeystore.exists()) centralKeystore else rootProject.file("lynx.keystore")
    signingConfigs {
        create("lynxKey") {
            if (permanentKeystore.exists()) {
                storeFile = permanentKeystore
                storePassword = "lynxcompanion"
                keyAlias = "lynx"
                keyPassword = "lynxcompanion"
                enableV1Signing = true
                enableV2Signing = true
            } else {
                // Graceful fallback to default debug keystore if cloned in clean environment without the private keystore
                val debugConfig = signingConfigs.getByName("debug")
                storeFile = debugConfig.storeFile
                storePassword = debugConfig.storePassword
                keyAlias = debugConfig.keyAlias
                keyPassword = debugConfig.keyPassword
                enableV1Signing = true
                enableV2Signing = true
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.getByName("lynxKey")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("lynxKey")
        }
    }
    sourceSets.getByName("main").jniLibs.srcDir(layout.buildDirectory.dir("generated/hudJni"))
    sourceSets.getByName("main").assets.srcDir(layout.buildDirectory.dir("generated/moduleAssets"))
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        aidl = true
        compose = true
        buildConfig = true
    }
    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.8"
    }
    packaging {
        jniLibs {
            useLegacyPackaging = true
            keepDebugSymbols += "**/liblynxhud.so"
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

dependencies {
    implementation(project(":freeform"))
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.7.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.7.0")
    implementation("androidx.activity:activity-compose:1.8.2")
    implementation(platform("androidx.compose:compose-bom:2024.02.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.animation:animation")

    // Coroutines for async state management
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3")

    // DataStore for local preferences
    implementation("androidx.datastore:datastore-preferences:1.0.0")

    // TopJohnWu LibSU - Universal Root Bridge (Magisk, KernelSU, APatch)
    implementation("com.github.topjohnwu.libsu:core:5.2.2")
    implementation("com.github.topjohnwu.libsu:io:5.2.2")

    // JSON parsing (lightweight)
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.6.3")

    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    androidTestImplementation(platform("androidx.compose:compose-bom:2024.02.00"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test:runner:1.5.2")
    androidTestImplementation("androidx.test.ext:junit:1.1.5")
}
