package io.github.veritasx1.lical

import java.io.File
import java.security.Key
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * The calendar file sealed on the phone (card 401b90b4, like LiMail's Vault): AES-256-GCM by a key that lives in the
 * Android Keystore and never leaves it. Twin of vault.py; both write the same format: "LICAL1", 12 bytes nonce,
 * ciphertext + tag (the magic is also the additional data). Where there is no Keystore (Robolectric) a key per process
 * stands in, so a file written in a test can be read again.
 */
class Sealer(private val key: () -> Key) {
    fun seal(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val k = key()
        if (k is SecretKeySpec) cipher.init(Cipher.ENCRYPT_MODE, k, GCMParameterSpec(128, ByteArray(12).also { SecureRandom().nextBytes(it) }))
        else cipher.init(Cipher.ENCRYPT_MODE, k)   // the Keystore picks the nonce itself
        cipher.updateAAD(MAGIC)
        return MAGIC + cipher.iv + cipher.doFinal(plain)
    }

    /** Throws (javax.crypto.AEADBadTagException) for a wrong key or a changed file. */
    fun open(sealed: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, sealed, MAGIC.size, 12))
        cipher.updateAAD(MAGIC)
        return cipher.doFinal(sealed, MAGIC.size + 12, sealed.size - MAGIC.size - 12)
    }

    companion object {
        val MAGIC = "LICAL1".toByteArray()
        private const val ALIAS = "lical-kalender"
        private val processKey by lazy { SecretKeySpec(ByteArray(32).also { SecureRandom().nextBytes(it) }, "AES") }

        fun isSealed(bytes: ByteArray) = bytes.size > MAGIC.size && bytes.copyOf(MAGIC.size).contentEquals(MAGIC)

        /** Sealed by the given raw key (twin tests with a fixed key). */
        fun withKey(raw: ByteArray) = Sealer { SecretKeySpec(raw, "AES") }

        /** The Keystore's key, made once; without a Keystore (tests) the process key. */
        fun system(): Sealer {
            val store = runCatching { KeyStore.getInstance("AndroidKeyStore").apply { load(null) } }.getOrNull()
                ?: return Sealer { processKey }
            return Sealer {
                store.getKey(ALIAS, null) ?: javax.crypto.KeyGenerator.getInstance(android.security.keystore.KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
                    init(android.security.keystore.KeyGenParameterSpec.Builder(ALIAS,
                        android.security.keystore.KeyProperties.PURPOSE_ENCRYPT or android.security.keystore.KeyProperties.PURPOSE_DECRYPT)
                        .setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setKeySize(256).build())
                }.generateKey()
            }
        }

        /** Where the sealed calendar lives next to the old plain file: kalender.json → kalender.lical. */
        fun sealedFile(plain: File) = File(plain.parentFile, plain.nameWithoutExtension + ".lical")

        /** The old plain file: overwritten with zeros, then removed. */
        fun wipe(file: File) {
            runCatching { java.io.RandomAccessFile(file, "rws").use { it.write(ByteArray(it.length().toInt())) } }
            file.delete()
        }
    }
}
