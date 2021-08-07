package nyx.irene.data

import io.ktor.client.request.*
import nyx.irene.network.ktorHttpClient

object Repository {

    val client = ktorHttpClient

    suspend fun getText(): String = client.get("pxnx-rw.ddns.net:9090/text")
}