import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

plugins {
    application
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

group = "sdui_frontend"
version = "0.0.1"

application {
    applicationDefaultJvmArgs = listOf("-XX:MaxRAMPercentage=75", "-XX:+ExitOnOutOfMemoryError")
    mainClass.set("sdui_frontend.ApplicationKt")
}

kotlin {
    jvmToolchain(21)
}

val buildInfoDir = layout.buildDirectory.dir("generated/build-info")

val generateBuildInfo = tasks.register("generateBuildInfo") {
    val outputDir = buildInfoDir
    outputs.dir(outputDir)
    outputs.upToDateWhen { false }
    doLast {
        outputDir.get().file("build-info.properties").asFile.apply {
            parentFile.mkdirs()
            writeText(
                "builtAt=" + DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'")
                    .withZone(ZoneOffset.UTC)
                    .format(Instant.now()) + "\n",
            )
        }
    }
}

sourceSets {
    main {
        kotlin.srcDir("../tabris/src/jvm/kotlin")
        resources.srcDir("../tabris/resources")
        resources.srcDir(generateBuildInfo)
    }
}

dependencies {
    implementation(libs.ktor.server.core)
    implementation(libs.ktor.server.cio)
    implementation(libs.ktor.server.content.negotiation)
    implementation(libs.ktor.server.call.logging)
    implementation(libs.ktor.server.auto.head.response)
    implementation(libs.ktor.server.compression)
    implementation(libs.ktor.server.rate.limit)
    implementation(libs.ktor.server.default.headers)
    implementation(libs.ktor.server.status.pages)
    implementation(libs.ktor.server.auth)
    implementation(libs.ktor.server.auth.jwt)
    implementation(libs.ktor.server.resources)
    implementation(libs.ktor.server.sse)
    implementation(libs.ktor.server.cors)
    implementation(libs.ktor.serialization.kotlinx.json)

    implementation(libs.ktor.client.core)
    implementation(libs.ktor.client.cio)
    implementation(libs.ktor.client.content.negotiation)
    implementation(libs.ktor.client.logging)

    implementation(libs.logback.classic)
    implementation(libs.java.jwt)
    implementation(libs.pdfbox)
    implementation(libs.zxing.core)
    implementation(libs.json.schema.validator)

    testImplementation(libs.ktor.server.test.host)
    testImplementation(libs.ktor.client.mock)
    testImplementation(kotlin("test"))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.test {
    useJUnitPlatform()
}

tasks.register("stage") {
    dependsOn("installDist")
}

tasks.register<JavaExec>("swtPipeline") {
    group = "application"
    description = "Compile SWT/Tabris Java pages or convert SWT UI JSON to SDUI page JSON"
    mainClass.set("sdui_frontend.swtbridge.SwtPipelineKt")
    classpath = sourceSets["main"].runtimeClasspath
}

tasks.processResources {
    // The protocol schemas live at the repository root (schema/) and the
    // Tabris schema in tabris/schema/ so server and client share the exact
    // files; bundle both under schema/ in the server JAR.
    from(rootProject.layout.projectDirectory.dir("../schema")) {
        into("schema")
    }
    from(rootProject.layout.projectDirectory.dir("../tabris/schema")) {
        into("schema")
    }
}
