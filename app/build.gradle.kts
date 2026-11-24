import org.gradle.api.tasks.Sync

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val isaacRuntimeDir = providers.gradleProperty("isaacRuntimeDir")
val generatedRuntimeAssets = layout.buildDirectory.dir("generated/isaacRuntimeAssets")

// Optional private build input: never commit the game-derived runtime to Git.
// Example: gradle assembleDebug -PisaacRuntimeDir=/absolute/path/to/.scratch/game-dist
val prepareBundledRuntime by tasks.registering(Sync::class) {
    val sourcePath = isaacRuntimeDir.orNull?.takeIf { it.isNotBlank() }
    if (sourcePath != null) {
        val sourceDir = file(sourcePath)
        from(sourceDir)
        doFirst {
            require(sourceDir.isDirectory) {
                "isaacRuntimeDir does not point to a directory: $sourceDir"
            }
            listOf(
                "play.html",
                "play.mjs",
                "boot_web.mjs",
                "boot.mjs",
                "boot.wasm",
                "isaac.segs.bin",
                "instance_index.json",
                "dist.json"
            ).forEach { required ->
                require(sourceDir.resolve(required).isFile) {
                    "Runtime build is incomplete: missing $required"
                }
            }
            require(sourceDir.resolve("instance").isDirectory) {
                "Runtime build is incomplete: missing instance/ game data"
            }
        }
    }
    into(generatedRuntimeAssets.map { it.dir("game-runtime") })
}

android {
    namespace = "com.mage241.isaacandroid"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.mage241.isaacandroid"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "0.1.0-dev"
    }
    sourceSets.getByName("main").assets.srcDir(generatedRuntimeAssets)
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

tasks.named("preBuild").configure {
    dependsOn(prepareBundledRuntime)
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.documentfile:documentfile:1.0.1")
}
