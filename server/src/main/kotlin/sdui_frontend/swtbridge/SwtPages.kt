package sdui_frontend.swtbridge

import org.eclipse.swt.SWT
import org.eclipse.swt.events.SelectionAdapter
import org.eclipse.swt.events.SelectionEvent
import org.eclipse.swt.layout.GridData
import org.eclipse.swt.layout.GridLayout
import org.eclipse.swt.widgets.Button
import org.eclipse.swt.widgets.Combo
import org.eclipse.swt.widgets.Display
import org.eclipse.swt.widgets.Group
import org.eclipse.swt.widgets.Label
import org.eclipse.swt.widgets.ProgressBar
import org.eclipse.swt.widgets.Shell
import org.eclipse.swt.widgets.Text
import sdui_frontend.i18n.Messages
import sdui_frontend.mvvm.PageInput
import sdui_frontend.schema.SduiSchemaDocument
import sdui_frontend.ui.component.AppComponent
import java.io.File

/**
 * Stateful demo page written with the SWT/Tabris compatibility API. It is
 * rebuilt per request, submitted field values are written back into the
 * widget tree and selection listeners run on the backend before the updated
 * tree is translated to SDUI.
 */
class SwtDemoPage {
    private var watered = 0

    fun render(messages: Messages, input: PageInput): AppComponent = SwtRuntime.render(
        route = "swt",
        input = input,
        options = SwtRenderOptions(route = "swt", inputPrefix = "swt-"),
        build = { buildShell(messages) },
    )

    private fun buildShell(messages: Messages): Shell {
        val shell = Shell(Display.getDefault(), SWT.SHELL_TRIM)
        shell.text = messages["swt.title"]
        shell.setData("sdui-subtitle", messages["swt.subtitle"])
        shell.layout = GridLayout(2, false).apply {
            horizontalSpacing = 12
            verticalSpacing = 12
        }

        Group(shell, SWT.NONE).apply {
            text = messages["swt.formTitle"]
            layoutData = GridData(SWT.FILL, SWT.CENTER, true, false, 2, 1)
            layout = GridLayout(2, false).apply {
                horizontalSpacing = 12
                verticalSpacing = 10
            }
            Label(this, SWT.NONE).apply { text = messages["swt.name"] }
            Text(this, SWT.BORDER).apply {
                message = messages["swt.nameHint"]
                text = "Anna"
                setData("sdui-key", "swt-name")
            }
            Label(this, SWT.NONE).apply { text = messages["swt.plantType"] }
            Combo(this, SWT.DROP_DOWN).apply {
                items = arrayOf(
                    messages["swt.plant.herb"],
                    messages["swt.plant.flower"],
                    messages["swt.plant.tree"],
                )
                select(0)
                setData("sdui-key", "swt-plant")
            }
            Button(this, SWT.CHECK).apply {
                text = messages["swt.remind"]
                selection = true
                setData("sdui-key", "swt-remind")
                layoutData = GridData(SWT.FILL, SWT.CENTER, true, false, 2, 1)
            }
        }

        Label(shell, SWT.NONE).apply {
            text = messages.format("swt.watered", watered)
            setData("sdui-role", "title")
            layoutData = GridData(SWT.FILL, SWT.CENTER, true, false, 2, 1)
        }
        ProgressBar(shell, SWT.HORIZONTAL).apply {
            minimum = 0
            maximum = 10
            selection = watered.coerceAtMost(10)
            layoutData = GridData(SWT.FILL, SWT.CENTER, true, false, 2, 1)
        }
        Button(shell, SWT.PUSH).apply {
            text = messages["swt.water"]
            setData("sdui-id", "water")
            layoutData = GridData(SWT.FILL, SWT.CENTER, true, false, 2, 1)
            addSelectionListener(object : SelectionAdapter() {
                override fun widgetSelected(event: SelectionEvent) {
                    watered++
                }
            })
        }
        Button(shell, SWT.PUSH).apply {
            text = messages["swt.openSample"]
            setData("sdui-route", "swt/plant")
            layoutData = GridData(SWT.FILL, SWT.CENTER, true, false, 2, 1)
        }
        return shell
    }
}

/** Loads SWT/Tabris pages compiled by `scripts/swt-tabris-pipeline.sh`. */
object SwtPageStore {
    private val namePattern = Regex("[a-z0-9][a-z0-9_-]*")

    fun load(name: String): String? {
        if (!namePattern.matches(name)) return null
        val external = System.getenv("SDUI_SWT_PAGES_DIR")?.takeIf { it.isNotBlank() }?.let(::File)
        if (external != null) {
            val file = File(external, "$name.json")
            if (file.isFile) return runCatching { file.readText() }.getOrNull()
        }
        val resource = "/swt-pages/$name.json"
        return SwtPageStore::class.java.getResourceAsStream(resource)?.use { stream ->
            stream.readBytes().toString(Charsets.UTF_8)
        }
    }

    fun loadValidated(name: String): String? {
        val json = load(name) ?: return null
        return runCatching {
            SduiSchemaDocument.PAGE.requireValid(json.trim())
            json
        }.getOrNull()
    }
}
