package ai.tambo.foundation.ngoma.bridge.tm

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Mots de passe : PBKDF2-HMAC-SHA256 avec un sel aléatoire par utilisateur.
 * Format stocké (autodescriptif, donc les paramètres peuvent évoluer) : `pbkdf2$sha256$<itérations>$<sel>$<empreinte>`.
 */
internal object Passwords {
    private const val ITERATIONS = 120_000
    private const val SALT_BYTES = 16
    private const val KEY_BITS = 256
    private const val PREFIX = "pbkdf2"
    private const val DIGEST = "sha256"

    private val random = SecureRandom()
    private val b64 = Base64.getEncoder().withoutPadding()
    private val unb64 = Base64.getDecoder()

    fun hash(password: String): String {
        val salt = ByteArray(SALT_BYTES).also { random.nextBytes(it) }
        return "$PREFIX$$DIGEST$$ITERATIONS$${b64.encodeToString(salt)}$${b64.encodeToString(derive(password, salt, ITERATIONS))}"
    }

    fun verify(password: String, stored: String): Boolean {
        val parts = stored.split('$')
        if (parts.size != 5 || parts[0] != PREFIX || parts[1] != DIGEST) return false
        return try {
            val iterations = parts[2].toInt()
            val salt = unb64.decode(parts[3])
            val expected = unb64.decode(parts[4])
            MessageDigest.isEqual(expected, derive(password, salt, iterations))
        } catch (_: IllegalArgumentException) {
            false
        }
    }

    /** Empreinte factice, vérifiée quand l'identifiant n'existe pas, pour que la durée ne révèle pas son existence. */
    val decoy: String by lazy { hash("decoy") }

    private fun derive(password: String, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, KEY_BITS)
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}
