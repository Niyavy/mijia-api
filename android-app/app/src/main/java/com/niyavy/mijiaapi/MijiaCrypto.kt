package com.niyavy.mijiaapi

import android.util.Base64
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

object MijiaCrypto {
    private val random = SecureRandom()

    fun nonce(): String {
        val result = ByteArray(12)
        val first = ByteArray(8)
        random.nextBytes(first)
        System.arraycopy(first, 0, result, 0, 8)
        ByteBuffer.wrap(result, 8, 4).putInt((System.currentTimeMillis() / 60000L).toInt())
        return Base64.encodeToString(result, Base64.NO_WRAP)
    }

    fun signedNonce(ssecurity: String, nonce: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(Base64.decode(ssecurity, Base64.DEFAULT))
        digest.update(Base64.decode(nonce, Base64.DEFAULT))
        return Base64.encodeToString(digest.digest(), Base64.NO_WRAP)
    }

    private fun signature(uri: String, method: String, signed: String, params: LinkedHashMap<String, String>): String {
        val input = buildString {
            append(method.uppercase()).append('&').append(uri)
            params.forEach { (key, value) -> append('&').append(key).append('=').append(value) }
            append('&').append(signed)
        }
        return Base64.encodeToString(MessageDigest.getInstance("SHA-1").digest(input.toByteArray()), Base64.NO_WRAP)
    }

    fun encryptedParams(uri: String, dataJson: String, ssecurity: String): Pair<LinkedHashMap<String, String>, String> {
        val nonce = nonce()
        val signed = signedNonce(ssecurity, nonce)
        val params = linkedMapOf("data" to dataJson)
        params["rc4_hash__"] = signature(uri, "POST", signed, params)
        val encrypted = LinkedHashMap<String, String>()
        params.forEach { (key, value) -> encrypted[key] = rc4(signed, value) }
        encrypted["signature"] = signature(uri, "POST", signed, encrypted)
        encrypted["ssecurity"] = ssecurity
        encrypted["_nonce"] = nonce
        return encrypted to nonce
    }

    fun decrypt(ssecurity: String, nonce: String, payload: String): String =
        String(rc4Bytes(signedNonce(ssecurity, nonce), Base64.decode(payload, Base64.DEFAULT)), Charsets.UTF_8)

    private fun rc4(password: String, payload: String): String = Base64.encodeToString(rc4Bytes(password, payload.toByteArray()), Base64.NO_WRAP)
    private fun rc4Bytes(password: String, input: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("RC4")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(Base64.decode(password, Base64.DEFAULT), "RC4"))
        cipher.update(ByteArray(1024))
        return cipher.doFinal(input)
    }
}
