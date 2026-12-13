package sdui_backend.config

import com.auth0.jwk.JwkProvider
import com.auth0.jwk.JwkProviderBuilder
import com.mongodb.ConnectionString
import com.mongodb.MongoClientSettings
import com.mongodb.kotlin.client.coroutine.MongoClient
import org.bson.codecs.configuration.CodecRegistries
import org.bson.codecs.kotlinx.KotlinSerializerCodecProvider
import sdui_backend.data.MongoProfileRepository
import sdui_backend.data.ProfileRepository
import sdui_backend.security.AuthConfig
import java.security.KeyFactory
import java.security.interfaces.RSAPrivateKey
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Base64
import java.util.concurrent.TimeUnit

class AppDependencies(
    val profiles: ProfileRepository,
    val auth: AuthConfig,
) {
    companion object {
        fun fromEnvironment() = AppDependencies(
            profiles = MongoProfileRepository(createDatabase()),
            auth = AuthConfig.fromEnvironment(),
        )

        private fun createDatabase() = MongoClient.create(
            MongoClientSettings.builder()
                .applyConnectionString(ConnectionString(System.getenv("MONGODB") ?: "mongodb://localhost:27017"))
                .codecRegistry(
                    CodecRegistries.fromProviders(
                        KotlinSerializerCodecProvider(),
                        MongoClientSettings.getDefaultCodecRegistry(),
                    ),
                )
                .build(),
        ).getDatabase(System.getenv("MONGODB_DATABASE") ?: "rw-dev")
    }
}

private const val DEFAULT_ISSUER = "https://sdui-test-database.herokuapp.com"
private const val DEFAULT_KEY_ID = "6f8856ed-9189-488f-9011-0ff4b6c08edc"

// Demo signing key. Production deployments should provide JWT_PRIVATE_KEY instead.
private const val DEFAULT_PRIVATE_KEY =
    "MIIBVQIBADANBgkqhkiG9w0BAQEFAASCAT8wggE7AgEAAkEAtfJaLrzXILUg1U3N1KV8yJr92GHn5OtYZR7qWk1Mc4cy4JGjklYup7weMjBD9f3bBVoIsiUVX6xNcYIr0Ie0AQIDAQABAkEAg+FBquToDeYcAWBe1EaLVyC45HG60zwfG1S4S3IB+y4INz1FHuZppDjBh09jptQNd+kSMlG1LkAc/3znKTPJ7QIhANpyB0OfTK44lpH4ScJmCxjZV52mIrQcmnS3QzkxWQCDAiEA1Tn7qyoh+0rOO/9vJHP8U/beo51SiQMw0880a1UaiisCIQDNwY46EbhGeiLJR1cidr+JHl86rRwPDsolmeEF5AdzRQIgK3KXL3d0WSoS//K6iOkBX3KMRzaFXNnDl0U/XyeGMuUCIHaXv+n+Brz5BDnRbWS+2vkgIe9bUNlkiArpjWvX+2we"

fun AuthConfig.Companion.fromEnvironment(): AuthConfig {
    val issuer = System.getenv("JWT_ISSUER") ?: DEFAULT_ISSUER
    val privateKey = KeyFactory.getInstance("RSA").generatePrivate(
        PKCS8EncodedKeySpec(
            Base64.getDecoder().decode(System.getenv("JWT_PRIVATE_KEY") ?: DEFAULT_PRIVATE_KEY),
        ),
    ) as RSAPrivateKey
    return AuthConfig(
        issuer = issuer,
        audience = System.getenv("JWT_AUDIENCE") ?: "$issuer/hello",
        realm = System.getenv("JWT_REALM") ?: "realmeeee",
        keyId = System.getenv("JWT_KEY_ID") ?: DEFAULT_KEY_ID,
        users = (System.getenv("AUTH_USERS") ?: "abc:123")
            .split(',')
            .mapNotNull { entry -> entry.split(':').takeIf { it.size == 2 }?.let { it[0] to it[1] } }
            .toMap(),
        jwkProvider = JwkProviderBuilder(issuer)
            .cached(10, 24, TimeUnit.HOURS)
            .rateLimited(10, 1, TimeUnit.MINUTES)
            .build(),
        signingKey = privateKey,
    )
}
