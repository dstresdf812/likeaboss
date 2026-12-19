plugins {
    kotlin("jvm") version "2.4.21"
    application
}

group = "com.dstresdf"
version = "1.0-SNAPSHOT"

repositories {
    mavenCentral()
}

dependencies {
    testImplementation(kotlin("test-junit5"))
    testImplementation("org.junit.jupiter:junit-jupiter:5.13.4")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.11.0")
}

kotlin {
    jvmToolchain(24)
}

tasks.test {
    useJUnitPlatform()
}

application {
    mainClass = "com.dstresdf.MainKt"
}

tasks.named<JavaExec>("run") {
    doFirst {
        if (args?.contains("--stats") == true) {
            jvmArgs(
                "-Xlog:gc*:file=gc_%t.log:uptimemillis,level,tags"
            )
        }
    }
}