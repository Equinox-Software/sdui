package sdui_frontend

import kotlinx.serialization.json.jsonPrimitive
import org.eclipse.swt.SWT
import org.eclipse.swt.events.SelectionAdapter
import org.eclipse.swt.events.SelectionEvent
import org.eclipse.swt.layout.GridData
import org.eclipse.swt.layout.GridLayout
import org.eclipse.swt.widgets.Button
import org.eclipse.swt.widgets.Combo
import org.eclipse.swt.widgets.Display
import org.eclipse.swt.widgets.Label
import org.eclipse.swt.widgets.ProgressBar
import org.eclipse.swt.widgets.Shell
import org.eclipse.swt.widgets.Text
import sdui_frontend.i18n.Language
import sdui_frontend.i18n.Messages
import sdui_frontend.mvvm.PageInput
import sdui_frontend.plugins.pageJson
import sdui_frontend.schema.SduiSchemaDocument
import sdui_frontend.swtbridge.SwtDemoPage
import sdui_frontend.swtbridge.SwtNodeMapper
import sdui_frontend.swtbridge.SwtPage
import sdui_frontend.swtbridge.SwtRenderOptions
import sdui_frontend.swtbridge.toSdui
import sdui_frontend.ui.component.AppComponent
import sdui_frontend.ui.type.ComponentType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SwtBridgeTest {
    private fun AppComponent.texts(): List<String> =
        (listOfNotNull(data?.jsonPrimitive?.content, label) + children.orEmpty().flatMap { it.texts() })
            .filter { it.isNotBlank() }

    private fun AppComponent.all(): List<AppComponent> =
        listOf(this) + children.orEmpty().flatMap { it.all() }

    private fun assertValid(page: AppComponent) {
        val json = pageJson.encodeToString(AppComponent.serializer(), page)
        val errors = SduiSchemaDocument.PAGE.validate(json)
        assertTrue(errors.isEmpty(), errors.joinToString("\n"))
    }

    @Test
    fun `programmatic SWT widget tree compiles to a native page with round-trip actions`() {
        val shell = Shell(Display.getDefault(), SWT.SHELL_TRIM)
        shell.text = "Hello SWT"
        shell.layout = GridLayout(1, false).apply {
            horizontalSpacing = 12
            verticalSpacing = 10
        }
        Label(shell, SWT.BOLD).apply {
            text = "Title"
            setData("sdui-role", "title")
        }
        Label(shell, SWT.NONE).apply { text = "Name" }
        Text(shell, SWT.BORDER).apply {
            setData("sdui-key", "name")
            message = "Your name"
            layoutData = GridData(SWT.FILL, SWT.CENTER, true, false)
        }
        Label(shell, SWT.NONE).apply { text = "Choice" }
        Combo(shell, SWT.DROP_DOWN).apply {
            setData("sdui-key", "choice")
            items = arrayOf("A", "B")
            select(1)
        }
        Button(shell, SWT.CHECK).apply {
            text = "Done"
            selection = true
            setData("sdui-key", "done")
        }
        Button(shell, SWT.PUSH).apply {
            text = "Save"
            setData("sdui-event", "save")
            addSelectionListener(object : SelectionAdapter() {
                override fun widgetSelected(event: SelectionEvent) = Unit
            })
        }
        ProgressBar(shell, SWT.HORIZONTAL).apply {
            minimum = 0
            maximum = 10
            selection = 4
        }
        Label(shell, SWT.NONE).apply {
            image = org.eclipse.swt.graphics.Image(null, "https://example.com/pic.png")
        }

        val app = SwtPage(
            title = "Hello SWT",
            route = "swt",
            root = SwtNodeMapper.fromWidget(shell),
        ).toSdui(SwtRenderOptions(route = "swt"))
        assertValid(app)
        val texts = app.texts()
        assertTrue(texts.containsAll(listOf("Hello SWT", "Title", "Save", "Done")), texts.toString())

        val nodes = app.all()
        assertEquals("Your name", nodes.first { it.id == "name" }.label)
        assertEquals("B", nodes.first { it.id == "choice" }.data?.jsonPrimitive?.content)
        assertEquals("true", nodes.first { it.id == "done" }.data?.jsonPrimitive?.content)
        assertTrue(nodes.any { it.type == ComponentType.PROGRESS && it.data?.jsonPrimitive?.content == "0.4" })
        assertTrue(nodes.any { it.type == ComponentType.IMAGE && it.data?.jsonPrimitive?.content == "https://example.com/pic.png" })

        val save = nodes.first { it.type == ComponentType.BUTTON && it.data?.jsonPrimitive?.content == "Save" }
        val action = save.action!!
        assertEquals("swt", action.navigate)
        assertEquals("save", action.payload["__swt_event"]?.jsonPrimitive?.content)
        assertTrue(action.keys.orEmpty().containsAll(listOf("name", "choice", "done")), action.keys.toString())
    }

    @Test
    fun `stateful SWT Tabris demo applies fields and runs listeners on the backend`() {
        val messages = Messages.forLanguage(Language.EN)
        val demo = SwtDemoPage()
        val initial = demo.render(messages, PageInput.Empty)
        assertValid(initial)
        assertTrue(initial.texts().contains("SWT / Tabris bridge"))
        assertTrue(initial.texts().contains("0 plants watered today"))

        val clicked = demo.render(
            messages,
            PageInput.of(
                "__swt_event" to "water",
                "swt-name" to "Mia",
                "swt-plant" to "Flower",
                "swt-remind" to "false",
            ),
        )
        assertValid(clicked)
        val texts = clicked.texts()
        assertTrue(texts.contains("1 plants watered today"), texts.toString())
        val nodes = clicked.all()
        assertEquals("Mia", nodes.first { it.id == "swt-name" }.data?.jsonPrimitive?.content)
        assertEquals("Flower", nodes.first { it.id == "swt-plant" }.data?.jsonPrimitive?.content)
        assertEquals("false", nodes.first { it.id == "swt-remind" }.data?.jsonPrimitive?.content)
        val progress = nodes.first { it.type == ComponentType.PROGRESS }
        assertEquals("0.1", progress.data?.jsonPrimitive?.content)
    }

    @Test
    fun `german SWT demo stays structurally identical`() {
        val en = SwtDemoPage().render(Messages.forLanguage(Language.EN), PageInput.Empty)
        val de = SwtDemoPage().render(Messages.forLanguage(Language.DE), PageInput.Empty)
        fun shape(page: AppComponent): List<Pair<ComponentType, String?>> =
            page.all().map { it.type to (it.dataKey ?: it.id) }
        assertEquals(shape(en), shape(de))
        assertTrue(de.texts().contains("Pflanzen gießen"))
        assertValid(de)
    }
}
