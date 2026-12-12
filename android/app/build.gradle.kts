plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.headunit.fmradio"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.headunit.fmradio"
        minSdk = 23
        targetSdk = 35
        versionCode = 10
        versionName = "0.5.1"

        // updates.json on GitHub: the newest app and radio firmware (Radio options -> Updates).
        buildConfigField(
            "String",
            "UPDATE_MANIFEST_URL",
            "\"https://raw.githubusercontent.com/stavragi/TEF6686-Android-FM-Radio/main/updates.json\"",
        )
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        // BuildConfig.VERSION_NAME, shown in Radio options.
        buildConfig = true
    }
}

/**
 * Copies the XIAO firmware into the app's assets (firmware/xiao_fm_bridge.bin),
 * so the app can offer it as an update. Does nothing if the file is missing.
 */
abstract class BundleFirmwareTask : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val firmware: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun copy() {
        val out = outputDir.get().asFile
        out.deleteRecursively()
        if (firmware.isEmpty) return
        val bin = firmware.files.firstOrNull { it.isFile }
        if (bin == null) {
            logger.lifecycle("No XIAO firmware at ${firmware.asPath}: building the app without it.")
            return
        }
        bin.copyTo(out.resolve("firmware/xiao_fm_bridge.bin"), overwrite = true)
    }
}

// Off unless fmradio.firmwareBin is set (gradle.properties or -P), relative to the android folder.
val firmwareBin: File? = providers.gradleProperty("fmradio.firmwareBin").orNull
    ?.takeIf { it.isNotBlank() }
    ?.let { rootProject.file(it) }

androidComponents {
    onVariants { variant ->
        val name = variant.name.replaceFirstChar { it.uppercase() }
        val bundle = tasks.register<BundleFirmwareTask>("bundle${name}Firmware") {
            firmware.from(listOfNotNull(firmwareBin))
        }
        variant.sources.assets?.addGeneratedSourceDirectory(bundle, BundleFirmwareTask::outputDir)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.kotlinx.coroutines.android)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
