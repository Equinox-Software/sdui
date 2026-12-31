package sdui_frontend.swtbridge

import com.eclipsesource.tabris.ui.AbstractPage
import com.eclipsesource.tabris.ui.PageData
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import org.eclipse.swt.SWT
import org.eclipse.swt.widgets.Display
import org.eclipse.swt.widgets.Shell
import sdui_frontend.plugins.pageJson
import sdui_frontend.schema.SduiSchemaDocument
import sdui_frontend.ui.component.AppComponent
import nyx.tabris.schema.TabrisSchemaValidator
import java.io.File
import java.lang.reflect.Modifier
import java.net.URLClassLoader
import java.nio.file.Files
import java.nio.file.Path
import javax.tools.DiagnosticCollector
import javax.tools.JavaFileObject
import javax.tools.ToolProvider

data class RenderedSwtPage(
    val id: String,
    val className: String,
    val route: String,
    val title: String,
    val json: String,
)

/**
 * Source pipeline: compiles SWT/Tabris Java pages against the bundled
 * headless compatibility runtime, runs their createContent method and emits
 * schema-valid SDUI page JSON that the native client can render.
 */
object SwtPipeline {
    private val pretty = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
    }
    private val lenient = Json { ignoreUnknownKeys = true }

    fun renderPage(page: SwtPage, route: String? = null): String {
        val targetRoute = route ?: page.route
        val app = page.toSdui(SwtRenderOptions(route = targetRoute))
        val raw = pageJson.encodeToString(AppComponent.serializer(), app)
        val prettyJson = pretty.encodeToString(JsonElement.serializer(), pretty.parseToJsonElement(raw))
        SduiSchemaDocument.PAGE.requireValid(prettyJson)
        return prettyJson
    }

    fun renderNode(node: SwtNode, title: String = "SWT page", route: String = "swt"): String =
        renderPage(SwtPage(title = title, route = route, root = node), route)

    fun convertJson(input: File, route: String? = null, title: String? = null): String {
        val text = input.readText()
        TabrisSchemaValidator.requireValid(text)
        val element = lenient.parseToJsonElement(text)
        val obj = element as? kotlinx.serialization.json.JsonObject
        if (obj != null && "root" in obj) {
            val page = lenient.decodeFromJsonElement(SwtPage.serializer(), element)
            return renderPage(
                page.copy(title = title ?: page.title),
                route ?: page.route,
            )
        }
        val node = lenient.decodeFromJsonElement(SwtNode.serializer(), element)
        return renderPage(
            SwtPage(
                title = title ?: node.text.ifBlank { "SWT page" },
                subtitle = node.data["sdui-subtitle"],
                route = route ?: "swt",
                root = node,
            ),
            route,
        )
    }

    fun compileAndRender(
        sourceDirs: List<File>,
        outDir: File? = null,
        pageClassNames: List<String> = emptyList(),
        language: String = "en",
        extraClasspath: List<File> = emptyList(),
        routeTemplate: String = "swt/{id}",
    ): List<RenderedSwtPage> {
        require(sourceDirs.isNotEmpty()) { "At least one source directory is required" }
        val classesDir = Files.createTempDirectory("sdui-swt-pipeline-").toFile()
        try {
            compileSources(sourceDirs, classesDir, extraClasspath)
            copyResources(sourceDirs, classesDir)
            val urls = (listOf(classesDir) + extraClasspath).map { it.toURI().toURL() }.toTypedArray()
            val previousLang = System.getProperty("sdui.swt.lang")
            System.setProperty("sdui.swt.lang", language)
            try {
                URLClassLoader(urls, SwtPipeline::class.java.classLoader).use { loader ->
                    val classNames = if (pageClassNames.isNotEmpty()) {
                        pageClassNames
                    } else {
                        findPageClasses(classesDir, loader)
                    }
                    check(classNames.isNotEmpty()) {
                        "No Tabris AbstractPage subclasses found in ${sourceDirs.joinToString { it.path }}"
                    }
                    val outputs = classNames.map { className ->
                        val cls = Class.forName(className, true, loader)
                        check(AbstractPage::class.java.isAssignableFrom(cls)) {
                            "$className does not extend ${AbstractPage::class.java.name}"
                        }
                        val page = cls.getDeclaredConstructor().newInstance() as AbstractPage
                        val id = pageId(className)
                        val title = page.title?.takeIf { it.isNotBlank() } ?: humanize(className)
                        val shell = Shell(Display.getDefault(), SWT.SHELL_TRIM)
                        shell.text = title
                        page.createContent(shell, PageData())
                        val node = SwtNodeMapper.fromWidget(shell)
                        val route = routeTemplate.replace("{id}", id)
                        val swtPage = SwtPage(
                            title = title,
                            subtitle = shell.getData("sdui-subtitle")?.toString(),
                            route = route,
                            root = node,
                        )
                        val json = renderPage(swtPage, route)
                        if (outDir != null) {
                            outDir.mkdirs()
                            File(outDir, "$id.json").writeText(json + "\n")
                        }
                        RenderedSwtPage(id = id, className = className, route = route, title = title, json = json)
                    }
                    return outputs
                }
            } finally {
                if (previousLang == null) System.clearProperty("sdui.swt.lang")
                else System.setProperty("sdui.swt.lang", previousLang)
            }
        } finally {
            classesDir.deleteRecursively()
        }
    }

    private fun compileSources(sourceDirs: List<File>, classesDir: File, extraClasspath: List<File>) {
        val compiler = ToolProvider.getSystemJavaCompiler()
            ?: error("A JDK (not a JRE) is required to compile SWT/Tabris sources")
        val sources = sourceDirs.flatMap { dir ->
            if (dir.isFile && dir.extension == "java") listOf(dir)
            else dir.walkTopDown().filter { it.isFile && it.extension == "java" }.toList()
        }
        check(sources.isNotEmpty()) { "No .java files found in ${sourceDirs.joinToString { it.path }}" }
        val classpath = buildList {
            add(System.getProperty("java.class.path"))
            addAll(extraClasspath.map { it.absolutePath })
        }.joinToString(File.pathSeparator)
        val diagnostics = DiagnosticCollector<JavaFileObject>()
        compiler.getStandardFileManager(diagnostics, null, Charsets.UTF_8).use { fileManager ->
            val units = fileManager.getJavaFileObjectsFromFiles(sources)
            val options = listOf(
                "-classpath", classpath,
                "-d", classesDir.absolutePath,
                "-encoding", "UTF-8",
                "-proc:none",
            )
            val ok = compiler.getTask(null, fileManager, diagnostics, options, null, units).call()
            if (!ok) {
                val message = diagnostics.diagnostics.joinToString("\n") { diagnostic ->
                    val source = diagnostic.source?.name?.let { File(it).name } ?: "source"
                    "$source:${diagnostic.lineNumber}: ${diagnostic.getMessage(null)}"
                }
                error("SWT/Tabris source compilation failed:\n$message")
            }
        }
    }

    private fun copyResources(sourceDirs: List<File>, classesDir: File) {
        val skipped = setOf("build", ".git", "target", "out", "node_modules")
        for (dir in sourceDirs) {
            if (dir.isFile) {
                val sibling = File(dir.parentFile, dir.nameWithoutExtension + ".properties")
                if (sibling.isFile) sibling.copyTo(File(classesDir, sibling.name), overwrite = true)
                continue
            }
            dir.walkTopDown().onEnter { it.name !in skipped }.forEach { file ->
                if (!file.isFile || file.extension == "java") return@forEach
                val relative = file.relativeTo(dir).path
                val target = File(classesDir, relative)
                target.parentFile?.mkdirs()
                file.copyTo(target, overwrite = true)
            }
        }
    }

    private fun findPageClasses(classesDir: File, loader: ClassLoader): List<String> {
        val names = classesDir.walkTopDown()
            .filter { it.isFile && it.extension == "class" && '$' !in it.name }
            .map { file ->
                val relative = file.relativeTo(classesDir).path
                relative.removeSuffix(".class").replace(File.separatorChar, '.')
            }
            .sorted()
            .filter { name ->
                runCatching {
                    val cls = Class.forName(name, false, loader)
                    !cls.isInterface && !Modifier.isAbstract(cls.modifiers) &&
                        AbstractPage::class.java.isAssignableFrom(cls)
                }.getOrDefault(false)
            }
        return names.toList()
    }

    fun pageId(className: String): String {
        val simple = className.substringAfterLast('.').substringAfterLast('$')
        val trimmed = simple.removeSuffix("Page").removeSuffix("Popup").removeSuffix("Dialog").ifBlank { simple }
        return trimmed
            .replace(Regex("([a-z0-9])([A-Z])"), "$1-$2")
            .lowercase()
    }

    private fun humanize(className: String): String {
        val simple = className.substringAfterLast('.').substringAfterLast('$')
        val trimmed = simple.removeSuffix("Page").removeSuffix("Popup").removeSuffix("Dialog").ifBlank { simple }
        val words = trimmed.replace(Regex("([a-z0-9])([A-Z])"), "$1 $2").split(' ', '-', '_')
            .filter { it.isNotBlank() }
        return words.joinToString(" ") { word -> word.replaceFirstChar { it.uppercase() } }
    }
}

fun main(args: Array<String>) {
    var sources = mutableListOf<File>()
    var out: File? = null
    var input: File? = null
    var pages = mutableListOf<String>()
    var extraCp = mutableListOf<File>()
    var language = "en"
    var routeTemplate = "swt/{id}"
    var route: String? = null
    var title: String? = null
    var index = 0
    while (index < args.size) {
        when (val arg = args[index]) {
            "--source" -> sources.add(File(args[++index]))
            "--out" -> out = File(args[++index])
            "--in" -> input = File(args[++index])
            "--page" -> pages.add(args[++index])
            "--classpath" -> extraCp.add(File(args[++index]))
            "--lang" -> language = args[++index]
            "--route-template" -> routeTemplate = args[++index]
            "--route" -> route = args[++index]
            "--title" -> title = args[++index]
            "--help", "-h" -> {
                println("Usage: swtPipeline (--source <dir>|--in <json>) [--out <path>] [--page <FQCN>] [--lang en|de] [--classpath <path>] [--route <route>] [--title <title>]")
                return
            }
            else -> error("Unknown argument: $arg")
        }
        index++
    }
    val inputFile = input
    if (inputFile != null) {
        val json = SwtPipeline.convertJson(inputFile, route = route, title = title)
        val target = out
        if (target != null) {
            target.parentFile?.mkdirs()
            target.writeText(json + "\n")
        } else {
            println(json)
        }
        return
    }
    val rendered = SwtPipeline.compileAndRender(
        sourceDirs = sources,
        outDir = out,
        pageClassNames = pages,
        language = language,
        extraClasspath = extraCp,
        routeTemplate = routeTemplate,
    )
    rendered.forEach { println("${it.id}\t${it.route}\t${it.title}") }
}
