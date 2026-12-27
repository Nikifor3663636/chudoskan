package app.ruststeps.core

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.SecureRandom
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Код связи и шифрование.
 *
 * ПК по просьбе телефона запускает присланный код, поэтому слушать и говорить с ним может только тот,
 * кто знает код с экрана: 16 знаков — 80 случайных бит. Всё шифруется AES-256-GCM.
 */
class Secret(code: String) {
    private val key: SecretKeySpec

    /** По этому отпечатку телефон узнаёт свой ПК. Сам код из него не восстановить. */
    val id: ByteArray

    init {
        val spec = PBEKeySpec(normalize(code).toCharArray(), "rust-steps/v1".toByteArray(), 120_000, 256)
        val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        key = SecretKeySpec(bytes, "AES")
        id = Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(bytes, "HmacSHA256"))
            doFinal("id".toByteArray()).copyOf(ID_SIZE)
        }
    }

    /** @param bound к чему привязано сообщение; с другим значением оно не откроется */
    fun seal(text: String, bound: ByteArray): ByteArray {
        val packed = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(text.toByteArray()) } }.toByteArray()
        val iv = ByteArray(IV_SIZE).also(random::nextBytes)
        val c = Cipher.getInstance(ALGORITHM)
        c.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        c.updateAAD(bound)
        return iv + c.doFinal(packed)
    }

    /** @throws java.security.GeneralSecurityException если код другой или сообщение изменено */
    fun open(data: ByteArray, bound: ByteArray): String {
        if (data.size < IV_SIZE + 16) throw java.security.GeneralSecurityException("короткое сообщение")
        val c = Cipher.getInstance(ALGORITHM)
        c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, data, 0, IV_SIZE))
        c.updateAAD(bound)
        val packed = c.doFinal(data, IV_SIZE, data.size - IV_SIZE)
        return GZIPInputStream(ByteArrayInputStream(packed)).use { it.readBytes().decodeToString() }
    }

    companion object {
        const val ID_SIZE = 8
        private const val IV_SIZE = 12
        private const val ALGORITHM = "AES/GCM/NoPadding"
        private const val LETTERS = "0123456789ABCDEFGHJKMNPQRSTVWXYZ" // без I, L, O, U: их путают с цифрами
        private const val LENGTH = 16
        private val random = SecureRandom()

        /** «7K3M-9QXA-…» */
        fun newCode(): String = (1..LENGTH).map { LETTERS[random.nextInt(LETTERS.length)] }.joinToString("").chunked(4).joinToString("-")

        fun normalize(code: String) = code.uppercase().replace('O', '0').replace('I', '1').replace('L', '1').filter { it in LETTERS }
        fun isComplete(code: String) = normalize(code).length == LENGTH
        fun nonce() = ByteArray(16).also(random::nextBytes)
    }
}

/** Содержимое QR-кода: код связи и адреса ПК в домашней сети. */
data class Pairing(val code: String, val hosts: List<String>, val port: Int, val name: String) {
    fun toUri() = "ruststeps://pair?c=${Secret.normalize(code)}&h=${hosts.joinToString(",")}&p=$port&n=${java.net.URLEncoder.encode(name, "UTF-8")}"

    companion object {
        fun parse(uri: String): Pairing? {
            if (!uri.startsWith("ruststeps://pair?")) return null
            val q = uri.substringAfter('?').split('&').associate { it.substringBefore('=') to it.substringAfter('=', "") }
            val code = q["c"]?.takeIf(Secret::isComplete) ?: return null
            val hosts = q["h"].orEmpty().split(',').filter { it.isNotBlank() }
            val port = q["p"]?.toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
            val name = runCatching { java.net.URLDecoder.decode(q["n"].orEmpty(), "UTF-8") }.getOrDefault("")
            return Pairing(Secret.normalize(code).chunked(4).joinToString("-"), hosts, port, name.ifBlank { "Компьютер" })
        }
    }
}
