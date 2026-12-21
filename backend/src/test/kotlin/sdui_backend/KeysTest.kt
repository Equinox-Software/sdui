package sdui_backend

import sdui_backend.security.toJwk
import sdui_backend.security.toJwks
import sdui_backend.security.toPublicKey
import java.math.BigInteger
import java.security.spec.AlgorithmParameterSpec
import java.security.interfaces.RSAPrivateKey
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class KeysTest {

    private fun decodeBase64Url(value: String): BigInteger =
        BigInteger(1, Base64.getUrlDecoder().decode(value))

    @Test
    fun `public key is derived from the private key's modulus and exponent`() {
        val derived = TestKeys.privateKey.toPublicKey()

        assertEquals(TestKeys.publicKey.modulus, derived.modulus)
        assertEquals(TestKeys.publicKey.publicExponent, derived.publicExponent)
    }

    @Test
    fun `jwk describes an RS256 signing key`() {
        val jwk = TestKeys.publicKey.toJwk("kid-1")

        assertEquals("RSA", jwk.getValue("kty").toString().trim('"'))
        assertEquals("sig", jwk.getValue("use").toString().trim('"'))
        assertEquals("RS256", jwk.getValue("alg").toString().trim('"'))
        assertEquals("kid-1", jwk.getValue("kid").toString().trim('"'))
    }

    @Test
    fun `jwk modulus and exponent match the key`() {
        val jwk = TestKeys.publicKey.toJwk("kid-1")
        val n = jwk.getValue("n").toString().trim('"')
        val e = jwk.getValue("e").toString().trim('"')

        assertEquals(TestKeys.publicKey.modulus, decodeBase64Url(n))
        assertEquals(BigInteger.valueOf(65537), decodeBase64Url(e))
    }

    @Test
    fun `jwk values are unpadded base64url`() {
        val jwk = TestKeys.publicKey.toJwk("kid-1")
        for (field in listOf("n", "e")) {
            val value = jwk.getValue(field).toString().trim('"')
            assertTrue('=' !in value, "$field must not be padded: $value")
            assertTrue(value.none { it == '+' || it == '/' }, "$field must be url-safe: $value")
        }
    }

    @Test
    fun `jwks wraps the jwk in a keys array`() {
        val jwks = TestKeys.publicKey.toJwks("kid-1")
        val keys = jwks.getValue("keys").toString()

        assertTrue(keys.startsWith("["))
        assertEquals(TestKeys.publicKey.toJwk("kid-1").toString(), keys.removePrefix("[").removeSuffix("]"))
    }

    @Test
    fun `a non CRT private key cannot be turned into a public key`() {
        val nonCrt = object : RSAPrivateKey {
            override fun getAlgorithm() = "RSA"
            override fun getFormat() = "PKCS#8"
            override fun getEncoded(): ByteArray = ByteArray(0)
            override fun getParams(): AlgorithmParameterSpec? = null
            override fun getPrivateExponent() = BigInteger.ONE
            override fun getModulus() = BigInteger.ONE
        }

        assertFailsWith<IllegalStateException> { nonCrt.toPublicKey() }
    }
}
