package sdui_backend.data

import com.mongodb.client.model.Filters
import com.mongodb.kotlin.client.coroutine.MongoCollection
import kotlinx.coroutines.flow.firstOrNull
import sdui_backend.model.Model

interface Repo<T : Any> {
    var mongoCollection: MongoCollection<T>

    suspend fun getById(id: String): T =
        mongoCollection.find(Filters.eq("_id", id)).firstOrNull()
            ?: throw NoSuchElementException("No item with id $id exists")

    suspend fun delete(id: String): Boolean {
        mongoCollection.findOneAndDelete(Filters.eq("_id", id))
            ?: throw NoSuchElementException("No item with id $id exists")
        return true
    }

    suspend fun add(entry: T): T = entry.also { mongoCollection.insertOne(it) }

    suspend fun update(entry: Model): T {
        val existing = mongoCollection.find(Filters.eq("_id", entry.id)).firstOrNull()
            ?: throw NoSuchElementException("No item with id ${entry.id} exists")
        return existing
    }
}
