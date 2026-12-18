plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "com.smartype.skinlab"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.smartype.skinlab"
        minSdk = 35
        targetSdk = 35
        versionCode = 8
        versionName = "0.10.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk { abiFilters.add("arm64-v8a") }
    }

    // Keep one canonical copy of the physical template and the source mesh.
    sourceSets.getByName("main").assets.srcDir("../creator/smartype-skin/assets")
    sourceSets.getByName("androidTest").assets.srcDir("../examples")
    val sourceGLB = file("../../CN-demo/keyboard-cn.glb")
    val bakeScript = file("../tools/bake_shell.py")
    val meshFolder = layout.buildDirectory.dir("generated/smartype/mesh")
    val templateMesh = tasks.register<Exec>("stageKeyboardMesh") {
        val shell = meshFolder.get().file("keyboard-cn.glb").asFile
        inputs.files(sourceGLB, bakeScript)
        outputs.files(shell,meshFolder.get().file("studio.png"))
        commandLine("python3", bakeScript, sourceGLB, shell)
    }
    sourceSets.getByName("main").assets.srcDir(meshFolder)
    val soundScript = file("../tools/bake_sounds.py")
    val soundFolder = layout.buildDirectory.dir("generated/smartype/sounds")
    val samples = tasks.register<Exec>("stageKeyboardSounds") {
        inputs.file(soundScript)
        inputs.file(file("../tools/typewriter-source.json"))
        inputs.files(fileTree("src/main/res/raw") { include("tw_*.wav") })
        outputs.dir(soundFolder)
        commandLine("python3", "-B", soundScript, soundFolder.get().asFile)
    }
    sourceSets.getByName("main").res.srcDir(soundFolder)
    tasks.named("preBuild").configure { dependsOn(templateMesh, samples) }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions {
        jvmTarget = "11"
    }
    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation("com.google.code.gson:gson:2.11.0")
    implementation(libs.androidx.core.ktx)
    implementation(platform(libs.spatial.bom))
    implementation(libs.spatial.core)
    implementation(libs.spatial.ui.platform)
    implementation(libs.spatial.ui.foundation)
    implementation(libs.spatial.ui.design)
    implementation(libs.spatial.ui.sense)
    implementation(libs.spatial.ui.tracking)
    implementation(libs.androidx.ui.tooling)
    implementation(libs.androidx.annotation)
    implementation(libs.androidx.appcompat)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    debugImplementation(libs.androidx.ui.tooling.preview)
}

configurations.all {
    resolutionStrategy {
        exclude("androidx.compose.ui", "ui")
        exclude("androidx.compose.ui", "ui-graphics")
        exclude("androidx.compose.ui", "ui-text")
        exclude("androidx.compose.foundation", "foundation")
    }
}
