package sdui_frontend.locations

import io.ktor.resources.Resource

@Resource("/location/{name}")
class Profile(val name: String, val arg1: Int = 42, val arg2: String = "default")

@Resource("/type/{name}")
data class Type(val name: String) {
    @Resource("/edit")
    data class Edit(val type: Type)

    @Resource("/list/{page}")
    data class List(val type: Type, val page: Int)
}
