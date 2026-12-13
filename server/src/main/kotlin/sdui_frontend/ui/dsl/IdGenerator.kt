package sdui_frontend.ui.dsl

internal class IdGenerator {
    private var counter = 0

    fun next(prefix: String): String = "$prefix-${counter++}"
}
