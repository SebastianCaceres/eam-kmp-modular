package com.example.kotlin_cern_light_offline_rewrite.auth

import com.example.kotlin_cern_light_offline_rewrite.network.core.EamOidcAuthClient
import com.example.kotlin_cern_light_offline_rewrite.pbkdf2HmacSha256
import com.example.kotlin_cern_light_offline_rewrite.secureRandomBytes

/**
 * Salted PBKDF2-HMAC-SHA256 password hashing and RFC 2104 HMAC-SHA256 primitives.
 * Never logs or persists plaintext passwords.
 */
object PasswordHasher {
    const val DEFAULT_ITERATIONS = 100_000
    const val SALT_BYTES = 16
    const val DERIVED_KEY_BYTES = 32
    private const val PREFIX = "pbkdf2_sha256"

    fun hashPassword(rawPassword: String, iterations: Int = DEFAULT_ITERATIONS): String {
        require(rawPassword.isNotEmpty()) { "Password must not be empty." }
        require(iterations >= 10_000) { "PBKDF2 iteration count must be at least 10,000." }
        val salt = secureRandomBytes(SALT_BYTES)
        val derived = pbkdf2HmacSha256(
            password = rawPassword.encodeToByteArray(),
            salt = salt,
            iterations = iterations,
            keyLengthBytes = DERIVED_KEY_BYTES
        )
        return "$PREFIX$$iterations$${EamOidcAuthClient.base64UrlEncode(salt)}$${EamOidcAuthClient.base64UrlEncode(derived)}"
    }

    fun verifyPassword(rawPassword: String, encodedHash: String): Boolean {
        if (rawPassword.isEmpty() || encodedHash.isBlank()) return false
        val parts = encodedHash.trim().split('$')
        if (parts.size != 4 || parts[0] != PREFIX) return false
        val iterations = parts[1].toIntOrNull()?.takeIf { it >= 1 } ?: return false
        val salt = EamOidcAuthClient.base64UrlDecode(parts[2])
        val expected = EamOidcAuthClient.base64UrlDecode(parts[3])
        if (salt.isEmpty() || expected.isEmpty()) return false
        val actual = pbkdf2HmacSha256(
            password = rawPassword.encodeToByteArray(),
            salt = salt,
            iterations = iterations,
            keyLengthBytes = expected.size
        )
        return constantTimeEquals(actual, expected)
    }

    fun hmacSha256(key: ByteArray, message: ByteArray): ByteArray {
        val blockSize = 64
        val normalizedKey = if (key.size > blockSize) EamOidcAuthClient.sha256(key) else key
        val oKeyPad = ByteArray(blockSize)
        val iKeyPad = ByteArray(blockSize)
        for (i in 0 until blockSize) {
            val kb = if (i < normalizedKey.size) (normalizedKey[i].toInt() and 0xff) else 0
            oKeyPad[i] = (kb xor 0x5c).toByte()
            iKeyPad[i] = (kb xor 0x36).toByte()
        }
        val innerInput = ByteArray(blockSize + message.size)
        iKeyPad.copyInto(innerInput, 0)
        message.copyInto(innerInput, blockSize)
        val innerHash = EamOidcAuthClient.sha256(innerInput)

        val outerInput = ByteArray(blockSize + innerHash.size)
        oKeyPad.copyInto(outerInput, 0)
        innerHash.copyInto(outerInput, blockSize)
        return EamOidcAuthClient.sha256(outerInput)
    }

    fun pbkdf2HmacSha256Pure(
        password: ByteArray,
        salt: ByteArray,
        iterations: Int,
        keyLengthBytes: Int
    ): ByteArray {
        val hLen = 32
        val blockCount = (keyLengthBytes + hLen - 1) / hLen
        val output = ByteArray(blockCount * hLen)
        val u1Input = ByteArray(salt.size + 4)
        salt.copyInto(u1Input, 0)

        for (blockIdx in 1..blockCount) {
            u1Input[salt.size] = ((blockIdx ushr 24) and 0xff).toByte()
            u1Input[salt.size + 1] = ((blockIdx ushr 16) and 0xff).toByte()
            u1Input[salt.size + 2] = ((blockIdx ushr 8) and 0xff).toByte()
            u1Input[salt.size + 3] = (blockIdx and 0xff).toByte()

            var u = hmacSha256(password, u1Input)
            val t = u.copyOf()
            for (iter in 2..iterations) {
                u = hmacSha256(password, u)
                for (j in 0 until hLen) {
                    t[j] = (t[j].toInt() xor u[j].toInt()).toByte()
                }
            }
            t.copyInto(output, (blockIdx - 1) * hLen)
        }
        return output.copyOf(keyLengthBytes)
    }

    fun constantTimeEquals(a: ByteArray, b: ByteArray): Boolean {
        if (a.size != b.size) return false
        var diff = 0
        for (i in a.indices) {
            diff = diff or ((a[i].toInt() and 0xff) xor (b[i].toInt() and 0xff))
        }
        return diff == 0
    }
}
