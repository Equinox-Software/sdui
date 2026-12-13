package sdui_backend.data

import com.mongodb.client.model.Filters
import com.mongodb.kotlin.client.coroutine.MongoDatabase
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import sdui_backend.model.UserProfile

/**
 * Storage abstraction for user profiles. The production implementation talks to MongoDB,
 * tests use an in-memory fake.
 */
interface ProfileRepository {
    suspend fun create(id: String): UserProfile
    suspend fun findById(id: String): UserProfile?
}

/** Persistence document: keeps the public [UserProfile] model free of storage details. */
@Serializable
internal data class ProfileDocument(@SerialName("_id") val id: String) {
    fun toModel() = UserProfile(id)

    companion object {
        fun from(model: UserProfile) = ProfileDocument(model.id)
    }
}

class MongoProfileRepository(database: MongoDatabase) : ProfileRepository {

    private val collection = database.getCollection<ProfileDocument>("userProfiles")

    override suspend fun create(id: String): UserProfile =
        UserProfile(id).also { collection.insertOne(ProfileDocument.from(it)) }

    override suspend fun findById(id: String): UserProfile? =
        collection.find(Filters.eq("_id", id)).firstOrNull()?.toModel()
}
