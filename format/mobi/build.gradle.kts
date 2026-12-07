plugins { id("deft.android.library") }

android {
    ndkVersion = "28.2.13676358"
    defaultConfig { consumerProguardFiles("consumer-rules.pro") }
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }
}

dependencies {
    implementation(project(":core:model"))
    implementation("org.jsoup:jsoup:1.22.2")
    testImplementation(libs.junit)
}

// Run the same source-built JNI bridge against real books on the developer/CI host.
val hostDir = layout.buildDirectory.dir("host")
val nativeInputs = files(fileTree("src/main/cpp"), fileTree("vendor"))
val configureHost by tasks.registering(Exec::class) {
    inputs.files(nativeInputs)
    outputs.file(hostDir.map { it.file("CMakeCache.txt") })
    commandLine("cmake", "-S", file("src/main/cpp"), "-B", hostDir.get().asFile, "-DCMAKE_BUILD_TYPE=Release")
}
val buildHost by tasks.registering(Exec::class) {
    dependsOn(configureHost)
    inputs.files(nativeInputs)
    val name = System.mapLibraryName("deftmobi")
    outputs.files(provider { fileTree(hostDir).matching { include("**/$name") }.files })
    commandLine("cmake", "--build", hostDir.get().asFile, "--config", "Release", "--parallel", "4")
}
tasks.withType<Test>().configureEach {
    dependsOn(buildHost)
    val dir = hostDir.get().asFile
    systemProperty("java.library.path", listOf(dir, dir.resolve("Release")).joinToString(File.pathSeparator))
}
