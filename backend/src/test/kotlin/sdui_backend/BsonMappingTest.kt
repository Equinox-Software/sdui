package sdui_backend

import com.mongodb.MongoClientSettings
import org.bson.BsonDocument
import org.bson.BsonDocumentReader
import org.bson.BsonDocumentWriter
import org.bson.BsonString
import org.bson.codecs.EncoderContext
import org.bson.codecs.DecoderContext
import org.bson.codecs.configuration.CodecRegistries
import org.bson.codecs.kotlinx.KotlinSerializerCodecProvider
import sdui_backend.data.ProfileDocument
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Verifies the MongoDB mapping of Kotlin models without needing a running database. */
class BsonMappingTest {

    private val registry = CodecRegistries.fromProviders(
        KotlinSerializerCodecProvider(),
        MongoClientSettings.getDefaultCodecRegistry(),
    )

    @Test
    fun `profile document is stored under _id`() {
        val codec = registry.get(ProfileDocument::class.java)

        val writer = BsonDocumentWriter(BsonDocument())
        codec.encode(writer, ProfileDocument("user-1"), EncoderContext.builder().build())

        val document = writer.document
        assertEquals(BsonString("user-1"), document["_id"])
        assertNull(document["id"])
        assertEquals(1, document.size)
    }

    @Test
    fun `profile document can be read back`() {
        val codec = registry.get(ProfileDocument::class.java)
        val source = BsonDocument("_id", BsonString("user-2"))

        val decoded = codec.decode(BsonDocumentReader(source), DecoderContext.builder().build())

        assertEquals(ProfileDocument("user-2"), decoded)
        assertEquals("user-2", decoded.toModel().id)
    }
}
