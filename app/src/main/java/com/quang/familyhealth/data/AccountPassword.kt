package com.quang.familyhealth.data

import android.util.Base64
import com.lambdapioneer.argon2kt.Argon2Kt
import com.lambdapioneer.argon2kt.Argon2Mode
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale

/** Dùng chung trường password dạng chuỗi trong JSON và SQLite để các bản đồng bộ giữ đủ thông tin. */
internal object AccountPassword {
    private const val PREFIX = "fh-argon2id-v1:"
    private val argon by lazy { Argon2Kt() }
    private const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private val random = SecureRandom()

    fun newRecoveryCode(): String = List(6) {
        buildString { repeat(4) { append(ALPHABET[random.nextInt(ALPHABET.length)]) } }
    }.joinToString("-")

    private fun recoveryDigest(code: String): String {
        val compact = code.filterNot { it == '-' || it.isWhitespace() }.uppercase(Locale.US)
        return encode(MessageDigest.getInstance("SHA-256").digest(compact.toByteArray()))
    }

    private fun encode(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP)

    private fun derive(password: String, salt: ByteArray): String {
        val bytes = password.toByteArray()
        return try {
            argon.hash(
                mode = Argon2Mode.ARGON2_ID, password = bytes, salt = salt,
                tCostInIterations = 2, mCostInKibibyte = 19 * 1024
            ).rawHashAsHexadecimal()
        } finally {
            bytes.fill(0)
        }
    }

    fun create(password: String, recoveryCode: String): String {
        val salt = ByteArray(16).also(random::nextBytes)
        return "$PREFIX${encode(salt)}:${derive(password, salt)}:${recoveryDigest(recoveryCode)}"
    }

    fun matches(stored: String, input: String): Boolean {
        // Tương thích với tài khoản cũ và dữ liệu mẫu.
        if (!stored.startsWith(PREFIX)) return stored == input
        val parts = stored.removePrefix(PREFIX).split(':')
        if (parts.size != 3) return false
        val salt = Base64.decode(parts[0], Base64.NO_WRAP)
        val actual = derive(input, salt)
        return MessageDigest.isEqual(actual.toByteArray(), parts[1].toByteArray())
    }

    fun acceptsRecoveryCode(stored: String, code: String): Boolean =
        stored.startsWith(PREFIX) && code.isNotBlank() && MessageDigest.isEqual(
            stored.substringAfterLast(':').toByteArray(), recoveryDigest(code).toByteArray()
        )

    fun replaceRecoveryCode(stored: String, password: String, code: String): String =
        if (stored.startsWith(PREFIX)) stored.substringBeforeLast(':') + ":" + recoveryDigest(code)
        else create(password, code)
}
