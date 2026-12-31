import com.android.build.api.instrumentation.FramesComputationMode
import com.android.build.api.instrumentation.InstrumentationScope
import java.util.Properties

plugins {
    id("com.android.application")
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

// Release keys stay outside the project; keep supporting existing local key files.
val keyProps = Properties().apply {
    listOf("utako-keystore.properties", "spotifry-keystore.properties")
        .map { file(System.getProperty("user.home") + "/keys/$it") }
        .firstOrNull { it.isFile }?.reader()?.use { load(it) }
}
// Account settings live in local.properties too (it is in .gitignore), so none of them is committed.
// Missing ones only turn those features off; the app still builds and plays.
val localProps = Properties().apply {
    file("$rootDir/local.properties").takeIf { it.isFile }?.reader()?.use { load(it) }
}
// Precedence: the machine's local.properties, then a build property (-P, which CI passes from its secrets), then the
// environment. On CI the local file does not exist, so the secrets win; locally the file wins, so a stale CI value
// can never override what is on this machine.
fun setting(name: String): String =
    (localProps.getProperty(name) ?: providers.gradleProperty(name).orNull ?: providers.environmentVariable(name).orNull ?: "").trim()
if (providers.gradleProperty("requireReleaseSigning").orNull == "true") {
    require(listOf("storeFile", "storePassword", "keyAlias", "keyPassword").all { !keyProps.getProperty(it).isNullOrBlank() }) {
        "Release signing credentials are required; refusing to use the debug key."
    }
    require(file(keyProps.getProperty("storeFile")).isFile) { "Release keystore does not exist." }
}

android {
    namespace = "com.utako.app"
    compileSdk = 36
    ndkVersion = "28.2.13676358"
    externalNativeBuild.cmake {
        path = file("src/main/cpp/CMakeLists.txt")
        version = "3.22.1"
    }
    defaultConfig {
        externalNativeBuild.cmake { arguments += "-DANDROID_STL=c++_shared" }
        applicationId = "com.utako.app"
        minSdk = 24
        targetSdk = 36
        versionCode = 51
        versionName = "1.7.1"
        // shown under Settings > About, so it is clear when the YouTube reader is due an update
        buildConfigField("String", "NEWPIPE_VERSION", "\"${libs.versions.newpipe.get()}\"")
        // fanart.tv's key for this app (public on purpose: it only reads public logos); empty = listeners bring their own
        buildConfigField("String", "FANART_PROJECT_KEY", "\"${providers.gradleProperty("fanartProjectKey").getOrElse("")}\"")
        // Shared Google and read-only YouTube sign-in through Supabase.
        buildConfigField("String", "SUPABASE_URL", "\"${setting("supabaseUrl")}\"")
        buildConfigField("String", "SUPABASE_KEY", "\"${setting("supabaseKey")}\"")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    signingConfigs {
        if (keyProps.isNotEmpty()) create("release") {
            storeFile = file(keyProps.getProperty("storeFile"))
            storeType = keyProps.getProperty("storeType", "JKS")
            storePassword = keyProps.getProperty("storePassword")
            keyAlias = keyProps.getProperty("keyAlias")
            keyPassword = keyProps.getProperty("keyPassword")
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }
    buildFeatures { compose = true; buildConfig = true; prefab = true }
    sourceSets.getByName("main").assets.srcDir("$rootDir/licenses")
    sourceSets.getByName("main").kotlin.directories += "$rootDir/shared/src/compose/kotlin"
    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions { unitTests { isReturnDefaultValues = true; isIncludeAndroidResources = true; all {
        it.systemProperty("live", project.findProperty("live")?.toString() ?: "")
        // the tests expect English numbers and dates ("1,536 kbps"); without this they fail on a computer set to another language
        it.systemProperty("user.language", "en"); it.systemProperty("user.country", "US")
        // Robolectric's native graphics plus 1080 x 1920 share pictures need more than the 512 MB a test worker gets by
        // default; a fresh worker every few classes stops one class's leaked objects from weighing on the next.
        it.maxHeapSize = "2g"
        it.forkEvery = 20
    } } }
    // lint errors that were already there when CI started checking are listed in lint-baseline.xml; only new ones fail
    lint { baseline = file("lint-baseline.xml") }
}

androidComponents {
    onVariants { v ->
        v.instrumentation.transformClassesWith(OldAndroidCompat::class.java, InstrumentationScope.ALL) {}
        v.instrumentation.setAsmFramesComputationMode(FramesComputationMode.COPY_FRAMES)
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.navigation.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.core.ktx)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    implementation(libs.work.runtime)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.session)
    implementation(libs.media3.okhttp)
    implementation(libs.media3.transformer)
    implementation(libs.media3.effect)
    implementation(libs.oboe)
    implementation(libs.okhttp)
    implementation(libs.newpipe)
    implementation(libs.androidsvg)
    implementation(libs.zxing)
    implementation(libs.camerax.camera2)
    implementation(libs.camerax.lifecycle)
    implementation(libs.camerax.compose)
    implementation(libs.onnxruntime)
    implementation(project(":shared"))
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")
    implementation(libs.coroutines.android)
    implementation(libs.liquid.glass)
    // drag to change a playlist's order, with the list scrolling near the edges
    implementation(libs.reorderable)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.work.testing)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.coroutines.test)
    debugImplementation(libs.compose.ui.test.manifest)
}

