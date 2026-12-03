plugins {
    id("deft.android.library")
}

android {
    defaultConfig { consumerProguardFiles("consumer-rules.pro") }
    sourceSets["main"].jniLibs.srcDir(layout.buildDirectory.dir("native/libs"))
}

dependencies {
    implementation(project(":core:model"))
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
}

val buildPageEngines =
    tasks.register<Exec>("buildPageEngines") {
        inputs.files(fileTree("src/main/cpp"), file("build_native.py"), file("native_fixture.py"))
        outputs.dir(layout.buildDirectory.dir("native/libs"))
        val python = if (System.getProperty("os.name").startsWith("Windows")) "python" else "python3"
        val sdk = androidComponents.sdkComponents.sdkDirectory
        commandLine(python, file("build_native.py"), "--sdk", sdk.get().asFile.absolutePath)
    }

tasks
    .matching { it.name.startsWith("merge") && it.name.endsWith("JniLibFolders") }
    .configureEach { dependsOn(buildPageEngines) }
