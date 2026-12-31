// SPDX-License-Identifier: GPL-3.0-or-later
import javax.inject.Inject
import org.gradle.process.ExecOperations

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "org.example.dictation"
    compileSdk {
        version = release(37) { minorApiLevel = 1 } // required by Compose 1.13
    }
    ndkVersion = "28.2.13676358"

    defaultConfig {
        applicationId = "org.example.dictation" // TODO: replace before the first release
        minSdk = 28 // UniFFI's Kotlin bindings call Reference.reachabilityFence
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk { abiFilters += "arm64-v8a" }
    }

    buildFeatures { compose = true }

    buildTypes {
        // A separate app, so that a debug build never blocks installing the release one.
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            vcsInfo.include = false // reproducible builds
        }
    }

    // Build and tooling metadata that nothing reads at run time.
    packaging.resources.excludes += listOf("DebugProbesKt.bin", "kotlin-tooling-metadata.json", "META-INF/*.version")

    // The encrypted dependency blob is readable only by Google; F-Droid rejects it.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // The test model is downloaded by scripts/fetch-test-model.sh into the test APK only.
    sourceSets.getByName("androidTest").assets.directories.add(
        rootProject.file("testmodels").path,
    )
}

/** Cross-compiles the Rust core with cargo-ndk. */
abstract class CargoNdkBuild : DefaultTask() {
    @get:Inject abstract val exec: ExecOperations
    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE) abstract val sources: ConfigurableFileCollection
    @get:Internal abstract val rustDir: DirectoryProperty
    @get:Internal abstract val ndkDir: DirectoryProperty
    @get:Input abstract val platform: Property<Int>
    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    @TaskAction
    fun build() {
        val rust = rustDir.get().asFile
        val cargoHome = System.getenv("CARGO_HOME") ?: "${System.getProperty("user.home")}/.cargo"
        exec.exec {
            workingDir(rust)
            environment("ANDROID_NDK_HOME", ndkDir.get().asFile.path)
            // Keep build-machine paths out of the binary.
            environment("RUSTFLAGS", "--remap-path-prefix=${rust.path}=/rust --remap-path-prefix=$cargoHome=/cargo")
            commandLine(
                "cargo", "ndk", "-t", "arm64-v8a", "-P", platform.get().toString(),
                "-o", outputDir.get().asFile.path,
                "build", "--release", "--locked", "-p", "dictation-core",
            )
        }
    }
}

/** Generates the Kotlin bindings from the metadata inside the built library. */
abstract class UniffiBindgen : DefaultTask() {
    @get:Inject abstract val exec: ExecOperations
    @get:InputDirectory @get:PathSensitive(PathSensitivity.RELATIVE) abstract val jniLibs: DirectoryProperty
    @get:Internal abstract val rustDir: DirectoryProperty
    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        exec.exec {
            workingDir(rustDir.get().asFile)
            commandLine(
                "cargo", "run", "--locked", "--release", "-p", "uniffi-bindgen", "--",
                "generate", "--library", "${jniLibs.get().asFile.path}/arm64-v8a/libdictation_core.so",
                "--language", "kotlin", "--no-format", "--out-dir", outputDir.get().asFile.path,
            )
        }
    }
}

val rustRoot = rootProject.layout.projectDirectory.dir("rust")

val cargoBuild = tasks.register<CargoNdkBuild>("cargoBuild") {
    sources.from(fileTree(rustRoot) { exclude("target/**") })
    rustDir.set(rustRoot)
    ndkDir.set(androidComponents.sdkComponents.ndkDirectory)
    platform.set(android.defaultConfig.minSdk!!)
    outputDir.set(layout.buildDirectory.dir("rust/jniLibs"))
}

val uniffiBindgen = tasks.register<UniffiBindgen>("uniffiBindgen") {
    jniLibs.set(cargoBuild.flatMap { it.outputDir })
    rustDir.set(rustRoot)
    outputDir.set(layout.buildDirectory.dir("generated/uniffi"))
}

androidComponents {
    onVariants { variant ->
        variant.sources.jniLibs!!.addGeneratedSourceDirectory(cargoBuild, CargoNdkBuild::outputDir)
        variant.sources.kotlin!!.addGeneratedSourceDirectory(uniffiBindgen, UniffiBindgen::outputDir)
    }
}

dependencies {
    implementation(variantOf(libs.jna) { artifactType("aar") })
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui)
    implementation(libs.activity.compose)
    testImplementation(libs.junit)
    androidTestImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
}
