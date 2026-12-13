package sdui_frontend.security

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.math.BigInteger
import java.security.KeyFactory
import java.security.interfaces.RSAPrivateCrtKey
import java.security.interfaces.RSAPrivateKey
import java.security.interfaces.RSAPublicKey
import java.security.spec.RSAPublicKeySpec
import java.util.Base64

/** Derives the matching public key from a CRT RSA private key - no network or JWKS fetch needed. */
fun RSAPrivateKey.toPublicKey(): RSAPublicKey {
    val crt = this as? RSAPrivateCrtKey
        ?: error("Only CRT RSA private keys are supported")
    val spec = RSAPublicKeySpec(crt.modulus, crt.publicExponent)
    return KeyFactory.getInstance("RSA").generatePublic(spec) as RSAPublicKey
}

/** JWK representation of this public key, e.g. for a /.well-known/jwks.json endpoint. */
fun RSAPublicKey.toJwk(keyId: String): JsonObject = buildJsonObject {
    put("kty", "RSA")
    put("use", "sig")
    put("alg", "RS256")
    put("kid", keyId)
    put("n", modulus.toBase64Url())
    put("e", publicExponent.toBase64Url())
}

fun RSAPublicKey.toJwks(keyId: String): JsonObject = buildJsonObject {
    putJsonArray("keys") { add(toJwk(keyId)) }
}

private fun BigInteger.toBase64Url(): String =
    Base64.getUrlEncoder().withoutPadding()
        .encodeToString(toByteArray().dropWhile { it == 0.toByte() }.toByteArray())
