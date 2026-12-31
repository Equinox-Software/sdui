import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

/**
 * Embeds schema/sdui-page.schema.json and schema/sdui-theme.schema.json into
 * commonMain as Kotlin string constants, so the client can validate responses
 * against the same contract files the server uses on every target without
 * platform resource loading.
 */
abstract class GenerateSduiSchemas : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sources: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        fun quote(value: String): String = buildString {
            append('"')
            for (ch in value) {
                when (ch) {
                    '\\' -> { append('\\'); append('\\') }
                    '"' -> { append('\\'); append('"') }
                    '$' -> { append('\\'); append('$') }
                    '\n' -> { append('\\'); append('n') }
                    '\r' -> { append('\\'); append('r') }
                    '\t' -> { append('\\'); append('t') }
                    else -> append(ch)
                }
            }
            append('"')
        }
        val files = sources.files
        val page = files.first { it.name == "sdui-page.schema.json" }.readText()
        val theme = files.first { it.name == "sdui-theme.schema.json" }.readText()
        val tabrisUi = files.first { it.name == "tabris-ui.schema.json" }.readText()
        val target = outputDir.get().file("nyx/sdui/schema/SduiSchemas.kt").asFile
        target.parentFile.mkdirs()
        target.writeText(
            buildString {
                appendLine("package nyx.sdui.schema")
                appendLine()
                appendLine("// Generated from the repository's schema/ directory by :shared:generateSduiSchemas.")
                appendLine("// Do not edit; change schema/sdui-page.schema.json or schema/sdui-theme.schema.json instead.")
                appendLine("internal object SduiSchemas {")
                appendLine("    val page: String = listOf(")
                page.trim().lines().forEach { appendLine("        ${quote(it)},") }
                appendLine("    ).joinToString(\"\\n\")")
                appendLine()
                appendLine("    val theme: String = listOf(")
                theme.trim().lines().forEach { appendLine("        ${quote(it)},") }
                appendLine("    ).joinToString(\"\\n\")")
                appendLine("}")
            }
        )
        val tabrisTarget = outputDir.get().file("nyx/tabris/schema/TabrisSchemas.kt").asFile
        tabrisTarget.parentFile.mkdirs()
        tabrisTarget.writeText(
            buildString {
                appendLine("package nyx.tabris.schema")
                appendLine()
                appendLine("// Generated from tabris/schema/tabris-ui.schema.json by :shared:generateSduiSchemas.")
                appendLine("// Do not edit; change tabris/schema/tabris-ui.schema.json instead.")
                appendLine("internal object TabrisSchemas {")
                appendLine("    val ui: String = listOf(")
                tabrisUi.trim().lines().forEach { appendLine("        ${quote(it)},") }
                appendLine("    ).joinToString(\"\\n\")")
                appendLine("}")
            }
        )
    }
}

val schemaDir = layout.projectDirectory.dir("../../schema")
val tabrisSchemaDir = layout.projectDirectory.dir("../../tabris/schema")
val generatedSchemaDir = layout.buildDirectory.dir("generated/sdui/commonMain/kotlin")
val generateSduiSchemas = tasks.register<GenerateSduiSchemas>("generateSduiSchemas") {
    sources.from(
        schemaDir.file("sdui-page.schema.json"),
        schemaDir.file("sdui-theme.schema.json"),
        tabrisSchemaDir.file("tabris-ui.schema.json"),
    )
    outputDir.set(generatedSchemaDir)
}

tasks.configureEach {
    if (name.startsWith("compile")) dependsOn(generateSduiSchemas)
}

kotlin {
    android {
        namespace = "nyx.sdui.shared"
        compileSdk {
            version = release(37) { minorApiLevel = 2 }
        }
        minSdk = 24
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
        withHostTest {
            isIncludeAndroidResources = true
        }
    }

    jvm("desktop")

    iosArm64()
    iosSimulatorArm64()

    wasmJs {
        browser()
        binaries.executable()
    }

    sourceSets {
        val commonMain = getByName("commonMain") {
            kotlin.srcDir(generatedSchemaDir)
            kotlin.srcDir("../../tabris/src/commonMain/kotlin")
        }
        commonMain.dependencies {
            implementation(libs.json.schema.validator)

            implementation(libs.compose.jb.runtime)
            implementation(libs.compose.jb.foundation)
            implementation(libs.compose.jb.material3)
            implementation(libs.compose.jb.material.icons.extended)
            implementation(libs.compose.jb.ui)
            implementation(libs.compose.ui.backhandler)

            implementation(libs.jb.lifecycle.viewmodel.compose)
            implementation(libs.jb.lifecycle.runtime.compose)

            api(libs.kotlinx.serialization.json)

            api(libs.ktor.client.core)
            implementation(libs.ktor.client.logging)
            implementation(libs.ktor.client.content.negotiation)
            implementation(libs.ktor.serialization.kotlinx.json)

            implementation(libs.coil.compose)
            implementation(libs.coil.network.ktor3)
        }

        androidMain.dependencies {
            implementation(libs.ktor.client.cio)
            implementation(libs.androidx.core.ktx)
            implementation(libs.androidx.security.crypto)
        }

        val desktopMain = getByName("desktopMain") {
            dependencies {
                implementation(libs.compose.jb.ui)
                implementation(libs.compose.jb.foundation)
                implementation(libs.compose.jb.material)
                implementation(libs.ktor.client.cio)
                implementation(libs.kotlinx.coroutines.swing)
            }
        }

        val desktopTest = getByName("desktopTest") {
            dependencies {
                implementation(libs.compose.jb.ui)
                implementation(libs.compose.jb.foundation)
                implementation(libs.compose.jb.material)
            }
        }

        iosMain.dependencies {
            implementation(libs.ktor.client.darwin)
        }

        wasmJsMain.dependencies {
            implementation(libs.ktor.client.js)
            implementation(libs.kotlinx.browser)
        }

        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.ktor.client.mock)
        }
    }
}

compose.desktop {
    application {
        mainClass = "nyx.sdui.MainKt"
    }
}
