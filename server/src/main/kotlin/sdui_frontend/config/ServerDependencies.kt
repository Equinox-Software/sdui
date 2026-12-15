package sdui_frontend.config

import io.ktor.client.HttpClient
import sdui_frontend.backend.BackendApi
import sdui_frontend.backend.CachedBackendApi
import sdui_frontend.backend.HttpBackendApi
import sdui_frontend.backend.MockBackendApi
import sdui_frontend.pages.ALL_MODULES
import sdui_frontend.theme.ThemeConfig
import sdui_frontend.theme.ThemeSource
import sdui_frontend.network.createBackendClient
import sdui_frontend.security.AuthConfig
import java.security.KeyFactory
import java.security.interfaces.RSAPrivateKey
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Base64

class ServerDependencies(
    val backendClient: HttpClient,
    val auth: AuthConfig,
    /** Backend to proxy logins to; null means the local mock users are used. */
    val backendHost: String? = null,
    /** Data source for the apps: mocked on Vercel, HTTP when a backend is configured. */
    /** UI theme read at server start from THEME_FILE or theme.json. */
    val theme: ThemeConfig = ThemeSource.load(),
    val backendApi: BackendApi = CachedBackendApi(
        if (backendHost == null) {
            MockBackendApi()
        } else {
            HttpBackendApi(backendClient, "https://$backendHost")
        },
    ),
) {
    companion object {
        fun fromEnvironment() = ServerDependencies(
            backendClient = createBackendClient(),
            auth = AuthConfig.fromEnvironment(),
            backendHost = System.getenv("BACKEND_HOST"),
        )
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
    val users = (System.getenv("AUTH_USERS") ?: "admin:admin,pos:pos,delivery:delivery,inhouse:inhouse,warehouse:warehouse,user:user")
        .split(',')
        .mapNotNull { entry -> entry.split(':').takeIf { it.size == 2 }?.let { it[0] to it[1] } }
        .toMap()
    // Licenses are the commercial truth: "userA:pos,revenue;userB:warehouse".
    // Without configuration this is a self-contained demo, so every demo user
    // gets every module; once configured, unlisted users get nothing.
    val licensesEnv = System.getenv("LICENSES")
    val licenses: Map<String, Set<String>> = if (licensesEnv.isNullOrBlank()) {
        users.keys.associateWith { ALL_MODULES }
    } else {
        licensesEnv.split(';').mapNotNull { entry ->
            entry.split(':').takeIf { it.size == 2 }?.let { (user, modules) ->
                user to modules.split(',').map { it.trim() }.filter { it.isNotBlank() }.toSet()
            }
        }.toMap()
    }
    return AuthConfig(
        issuer = issuer,
        audience = System.getenv("JWT_AUDIENCE") ?: "$issuer/hello",
        realm = System.getenv("JWT_REALM") ?: "realmeeee",
        keyId = System.getenv("JWT_KEY_ID") ?: DEFAULT_KEY_ID,
        users = users,
        licenses = licenses,
        signingKey = privateKey,
    )
}
