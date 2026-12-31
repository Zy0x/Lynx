import java.security.MessageDigest
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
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
val companionVersionCode = 20261734
val companionVersionName = "3.4.288"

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

val syncModuleAssets = tasks.register("syncModuleAssets") {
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
            val srcHash = sha256HexFile(lynxdSource)
            trackedEntries["system/bin/lynxd"] = srcHash
            val hudSo = layout.buildDirectory.file("generated/hudJni/arm64-v8a/liblynxhud.so").get().asFile
            if (!hudSo.exists() || sha256HexFile(hudSo) != srcHash) {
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

val buildHudCollector = tasks.register<Exec>("buildHudCollector") {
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
    }
}
tasks.named("preBuild").configure {
    dependsOn(buildHudCollector)
    dependsOn(syncModuleAssets)
}

android {
    namespace = "com.noir.lynx"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "com.noir.lynx"
        minSdk = 26
        targetSdk = 34
        versionCode = companionVersionCode
        versionName = companionVersionName
        val feedbackProps = Properties().apply {
            val f = rootProject.file("local.properties")
            if (f.exists()) f.inputStream().use { load(it) }
        }
        val feedbackEdgeUrl = (System.getenv("LYNX_FEEDBACK_EDGE_URL")
            ?: feedbackProps.getProperty("lynx.feedbackEdgeUrl")
            ?: "").trim().replace("\\", "\\\\").replace("\"", "\\\"")
        val feedbackAnonKey = (System.getenv("LYNX_FEEDBACK_ANON_KEY")
            ?: feedbackProps.getProperty("lynx.feedbackAnonKey")
            ?: "").trim().replace("\\", "\\\\").replace("\"", "\\\"")
        buildConfigField("String", "MODULE_VERSION_NAME", "\"$moduleVersionName\"")
        buildConfigField("int", "BUNDLED_LYNXD_REV", bundledLynxdRev.toString())
        buildConfigField("String", "FEEDBACK_EDGE_URL", "\"$feedbackEdgeUrl\"")
        buildConfigField("String", "FEEDBACK_ANON_KEY", "\"$feedbackAnonKey\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    val localProps = Properties().apply {
        val f = rootProject.file("local.properties")
        if (f.exists()) f.inputStream().use { load(it) }
    }
    val centralKeystore = file("E:/Data/GitHub/_Signing/Lynx/lynx.keystore")
    val permanentKeystore = if (centralKeystore.exists()) centralKeystore else rootProject.file("lynx.keystore")
    val ksStorePass = System.getenv("LYNX_STORE_PASSWORD") ?: localProps.getProperty("lynx.storePassword")
    val ksKeyAlias = System.getenv("LYNX_KEY_ALIAS") ?: localProps.getProperty("lynx.keyAlias") ?: "lynx"
    val ksKeyPass = System.getenv("LYNX_KEY_PASSWORD") ?: localProps.getProperty("lynx.keyPassword")
    signingConfigs {
        create("lynxKey") {
            if (permanentKeystore.exists() && !ksStorePass.isNullOrBlank() && !ksKeyPass.isNullOrBlank()) {
                storeFile = permanentKeystore
                storePassword = ksStorePass
                keyAlias = ksKeyAlias
                keyPassword = ksKeyPass
                enableV1Signing = true
                enableV2Signing = true
            } else {
                // Loud warning instead of silent fallback when local/CI signing credentials are absent
                logger.warn(
                    "WARNING: Lynx release signing credentials or keystore not found (checked ${permanentKeystore.absolutePath}). " +
                        "Falling back to debug keystore — DO NOT distribute a production release signed with debug keys."
                )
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
    val hudJniDir = layout.buildDirectory.dir("generated/hudJni").get().asFile
    val moduleAssetsDir = layout.buildDirectory.dir("generated/moduleAssets").get().asFile
    sourceSets.getByName("main").jniLibs.directories.add(hudJniDir.absolutePath)
    sourceSets.getByName("main").assets.directories.add(moduleAssetsDir.absolutePath)
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        aidl = true
        compose = true
        buildConfig = true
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
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.animation)

    // Coroutines for async state management
    implementation(libs.kotlinx.coroutines.android)

    // DataStore for local preferences
    implementation(libs.androidx.datastore.preferences)

    // TopJohnWu LibSU - Universal Root Bridge (Magisk, KernelSU, APatch)
    implementation(libs.libsu.core)

    // JSON parsing (lightweight)
    implementation(libs.kotlinx.serialization.json)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    testImplementation(libs.junit)
    testImplementation(libs.org.json)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
}
