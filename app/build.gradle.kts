import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.kotlin.serialization)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.vishy.player"
    minSdk = 24
    targetSdk = 36
    versionCode = 8
    versionName = "1.1.2"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

    fun resolveOptionalEnvValue(vararg keys: String): String {
      val envFile = rootProject.file(".env")
      val dotEnvMap = if (envFile.exists()) {
        envFile.readLines()
          .asSequence()
          .map { it.trim() }
          .filter { it.isNotEmpty() && !it.startsWith("#") && it.contains("=") }
          .associate { line ->
            val idx = line.indexOf('=')
            line.substring(0, idx).trim() to line.substring(idx + 1).trim().trim('"', '\'')
          }
      } else {
        emptyMap()
      }
      for (k in keys) {
        val fromEnv = System.getenv(k)?.trim().orEmpty()
        if (fromEnv.isNotEmpty()) return fromEnv
        val fromDotEnv = dotEnvMap[k]?.trim().orEmpty()
        if (fromDotEnv.isNotEmpty()) return fromDotEnv
        val fromProp = (project.findProperty(k) as? String)?.trim().orEmpty()
        if (fromProp.isNotEmpty()) return fromProp
      }
      return ""
    }

    val optMusixmatch = resolveOptionalEnvValue("MUSIXMATCH_API", "MUSIXMATCH_API_KEY")
      .replace("\\", "\\\\").replace("\"", "\\\"")
    val optGenius = resolveOptionalEnvValue("GENIUS_API_KEY")
      .replace("\\", "\\\\").replace("\"", "\\\"")
    buildConfigField("String", "OPTIONAL_MUSIXMATCH_API", "\"$optMusixmatch\"")
    buildConfigField("String", "OPTIONAL_GENIUS_API_KEY", "\"$optGenius\"")
  }

  // Do not remove or modify these signingConfigs. They are necessary for building, installing,
  // and updating Android apps in AI Studio.
  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
      storeFile = file(keystorePath)
      storePassword = System.getenv("STORE_PASSWORD")
      keyAlias = "upload"
      keyPassword = System.getenv("KEY_PASSWORD")
    }
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  buildTypes {
    release {
      isCrunchPngs = true
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("debugConfig")
    }
  }
  androidResources {
    localeFilters += listOf("en")
  }
  val requestedTaskNames = gradle.startParameter.taskNames
  val debugTargetAbi = (project.findProperty("debugTargetAbi") as? String)?.trim()?.takeIf { it.isNotEmpty() }
  val isSingleAbiDebugBuild = debugTargetAbi != null || requestedTaskNames.any {
    it.contains("exportVishArm64DebugApk", ignoreCase = true)
  }
  val isFourAbiBuild = requestedTaskNames.any {
    it.contains("release", ignoreCase = true) ||
      it.contains("production", ignoreCase = true) ||
      it.contains("bundle", ignoreCase = true) ||
      it.contains("exportVishDebugApk", ignoreCase = true) ||
      it.contains("exportVishProductionApks", ignoreCase = true)
  } || project.findProperty("enableAbiSplits")?.toString()?.toBoolean() == true
  splits {
    abi {
      // Enable strict 4-ABI splits for exportVishDebugApk, Production/Release builds, and
      // -PenableAbiSplits=true; enable single-ABI split for exportVishArm64DebugApk / -PdebugTargetAbi;
      // keep standard app-debug.apk for interactive emulator preview.
      isEnable = isFourAbiBuild || isSingleAbiDebugBuild
      reset()
      if (isSingleAbiDebugBuild && !isFourAbiBuild) {
        include(debugTargetAbi ?: "arm64-v8a")
      } else {
        include("arm64-v8a", "armeabi-v7a", "x86", "x86_64")
      }
      isUniversalApk = false
    }
  }
  packaging {
    resources {
      excludes += listOf(
        "/META-INF/{AL2.0,LGPL2.1}",
        "/META-INF/LICENSE*",
        "/META-INF/NOTICE*",
        "/META-INF/DEPENDENCIES",
        "/META-INF/INDEX.LIST",
        "/META-INF/*.version",
        "/META-INF/proguard/**",
        "/META-INF/com.android.tools/**",
        "DebugProbesKt.bin",
        "kotlin-tooling-metadata.json"
      )
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
  testOptions {
    unitTests {
      isIncludeAndroidResources = true
      all {
        it.systemProperty(
            "robolectric.dependency.repo.url",
            "https://maven-central.storage-download.googleapis.com/maven2"
        )
      }
    }
  }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
}

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  // implementation(platform(libs.firebase.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  // implementation(libs.androidx.camera.camera2)
  // implementation(libs.androidx.camera.core)
  // implementation(libs.androidx.camera.lifecycle)
  // implementation(libs.androidx.camera.view)
  implementation(libs.androidx.compose.material.icons.core)
  // implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.documentfile)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.media3.common)
  implementation(libs.androidx.media3.exoplayer)
  implementation(libs.androidx.media3.exoplayer.dash)
  implementation(libs.androidx.media3.exoplayer.hls)
  implementation(libs.androidx.media3.exoplayer.smoothstreaming)
  implementation(libs.androidx.media3.session)
  implementation(libs.libvlc.all)
  // implementation(libs.androidx.media3.ui)
  implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  implementation(libs.coil.compose)
  implementation(libs.coil.video)
  implementation(libs.kotlinx.serialization.json)
  // implementation(libs.converter.moshi)
  // implementation(libs.firebase.ai)
  // Uncomment to use Firestore:
  // implementation(libs.firebase.firestore)

  // Uncomment ALL FOUR of the following dependencies together to use Firebase Auth and Google
  // Sign-In via Credential Manager:
  // implementation(libs.firebase.auth)
  // implementation(libs.androidx.credentials)
  // implementation(libs.androidx.credentials.play.services)
  // implementation(libs.googleid)
  // implementation(libs.firebase.appcheck.recaptcha)
  // implementation(libs.firebase.appcheck.debug)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  // implementation(libs.logging.interceptor)
  // implementation(libs.moshi.kotlin)
  // implementation(libs.okhttp)
  // implementation(libs.play.services.location)
  // implementation(libs.retrofit)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
  "ksp"(libs.androidx.room.compiler)
  // "ksp"(libs.moshi.kotlin.codegen)
}

val vishSupportedAbis = listOf("arm64-v8a", "armeabi-v7a", "x86", "x86_64")
val vishDebugExportDir = rootProject.layout.projectDirectory.dir("src")
val vishProductionStageDir = layout.buildDirectory.dir("outputs/vish-production")

tasks.register<Copy>("exportVishArm64DebugApk") {
  dependsOn("assembleDebug")
  val targetAbi = "arm64-v8a"
  val debugApkDir = layout.buildDirectory.dir("outputs/apk/debug")
  val targetDir = vishDebugExportDir

  from(debugApkDir) {
    include("app-$targetAbi-debug.apk")
  }
  into(targetDir)
  rename { fileName ->
    if (fileName == "app-$targetAbi-debug.apk") "VISH-PLAYER-$targetAbi-debug.apk" else fileName
  }

  doFirst {
    val srcApk = File(debugApkDir.get().asFile, "app-$targetAbi-debug.apk")
    if (!srcApk.isFile || srcApk.length() == 0L) {
      throw GradleException("Missing or empty arm64-v8a Debug APK at ${srcApk.absolutePath}")
    }
    val outDir = targetDir.asFile
    outDir.mkdirs()
    val existing = File(outDir, "VISH-PLAYER-$targetAbi-debug.apk")
    if (existing.isFile) {
      existing.delete()
    }
  }

  doLast {
    val exported = File(targetDir.asFile, "VISH-PLAYER-$targetAbi-debug.apk")
    if (!exported.isFile || exported.length() == 0L) {
      throw GradleException("Expected arm64-v8a Debug APK at ${exported.absolutePath}")
    }
  }
}

tasks.register<Copy>("exportVishDebugApk") {
  dependsOn("assembleDebug")
  val abis = vishSupportedAbis
  val debugApkDir = layout.buildDirectory.dir("outputs/apk/debug")
  val targetDir = vishDebugExportDir

  from(debugApkDir) {
    abis.forEach { abi ->
      include("app-$abi-debug.apk")
    }
  }
  into(targetDir)
  rename { fileName ->
    val matchedAbi = abis.firstOrNull { fileName == "app-$it-debug.apk" }
    if (matchedAbi != null) "VISH-PLAYER-$matchedAbi-debug.apk" else fileName
  }

  doFirst {
    val srcDir = debugApkDir.get().asFile
    val missingBuilt = abis.filter { abi ->
      val apk = File(srcDir, "app-$abi-debug.apk")
      !apk.isFile || apk.length() == 0L
    }
    if (missingBuilt.isNotEmpty()) {
      throw GradleException(
        "Missing or empty ABI Debug APK(s) in ${srcDir.absolutePath}: ${missingBuilt.joinToString(", ")}"
      )
    }
    val outDir = targetDir.asFile
    outDir.mkdirs()
    // Remove only obsolete universal Debug APK and prior ABI Debug APKs; never delete unrelated files or Production APKs.
    val staleDebugApks = listOf("VISH-PLAYER-debug.apk") + abis.map { "VISH-PLAYER-$it-debug.apk" }
    staleDebugApks.forEach { name ->
      val existing = File(outDir, name)
      if (existing.isFile) {
        existing.delete()
      }
    }
  }

  doLast {
    val outDir = targetDir.asFile
    val missingExported = abis.filter { abi ->
      val apk = File(outDir, "VISH-PLAYER-$abi-debug.apk")
      !apk.isFile || apk.length() == 0L
    }
    if (missingExported.isNotEmpty()) {
      throw GradleException(
        "Expected all 4 ABI Debug APKs in ${outDir.absolutePath}; missing: ${missingExported.joinToString(", ")}"
      )
    }
  }
}

tasks.register<Copy>("exportVishProductionApks") {
  dependsOn("assembleRelease")
  val abis = vishSupportedAbis
  val releaseApkDir = layout.buildDirectory.dir("outputs/apk/release")
  val targetDir = vishProductionStageDir

  from(releaseApkDir) {
    abis.forEach { abi ->
      include("app-$abi-release.apk")
    }
  }
  into(targetDir)
  rename { fileName ->
    val matchedAbi = abis.firstOrNull { fileName == "app-$it-release.apk" }
    if (matchedAbi != null) "VISH-PLAYER-$matchedAbi-production.apk" else fileName
  }

  doFirst {
    val srcDir = releaseApkDir.get().asFile
    val missingBuilt = abis.filter { abi ->
      val apk = File(srcDir, "app-$abi-release.apk")
      !apk.isFile || apk.length() == 0L
    }
    if (missingBuilt.isNotEmpty()) {
      throw GradleException(
        "Missing or empty ABI Production APK(s) in ${srcDir.absolutePath}: ${missingBuilt.joinToString(", ")}"
      )
    }
    val outDir = targetDir.get().asFile
    outDir.mkdirs()
    abis.forEach { abi ->
      val existing = File(outDir, "VISH-PLAYER-$abi-production.apk")
      if (existing.isFile) {
        existing.delete()
      }
    }
  }

  doLast {
    val outDir = targetDir.get().asFile
    val missingExported = abis.filter { abi ->
      val apk = File(outDir, "VISH-PLAYER-$abi-production.apk")
      !apk.isFile || apk.length() == 0L
    }
    if (missingExported.isNotEmpty()) {
      throw GradleException(
        "Expected all 4 ABI Production APKs in ${outDir.absolutePath}; missing: ${missingExported.joinToString(", ")}"
      )
    }
  }
}
