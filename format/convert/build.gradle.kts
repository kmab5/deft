plugins { id("deft.jvm.library") }
dependencies {
    implementation(project(":core:model"))
    implementation("com.googlecode.juniversalchardet:juniversalchardet:1.0.3")
    compileOnly("xmlpull:xmlpull:1.1.3.1")
    testRuntimeOnly("net.sf.kxml:kxml2:2.3.0")
    testImplementation(platform("org.junit:junit-bom:5.11.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}
tasks.test { useJUnitPlatform() }
