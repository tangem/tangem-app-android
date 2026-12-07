package com.tangem.lib.auth.devicekey.internal

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import arrow.core.None
import arrow.core.Option
import com.tangem.crypto.Secp256r1
import com.tangem.lib.auth.devicekey.DeviceKey
import com.tangem.lib.auth.devicekey.DeviceKeyManager
import com.tangem.lib.auth.devicekey.DeviceKeySigningException
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.withContext
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.read
import kotlin.concurrent.write

/**
 * Keeps the key of older app versions, which went to StrongBox whenever the device had one, under [LEGACY_KEY_ALIAS]
 * and every key generated since under [KEY_ALIAS]. While both exist the legacy key is in use and the other one is the
 * key the device migrates to.
 */
internal class DefaultDeviceKeyManager(
    private val keyStore: KeyStore,
    private val strongBoxKeyDetector: StrongBoxKeyDetector,
    private val dispatchers: CoroutineDispatcherProvider,
) : DeviceKeyManager {

    // Calls that pick the key in use read or sign with it under the read lock, so completeMigration can't delete the
    // legacy key between the pick and the keystore operation
    private val keyInUseLock = ReentrantReadWriteLock()

    override suspend fun generateIfMissing(): Boolean = withContext(dispatchers.io) {
        try {
            if (keyStore.containsAlias(LEGACY_KEY_ALIAS) || keyStore.containsAlias(KEY_ALIAS)) return@withContext false

            generateKey()
            TangemLogger.i("Device key generated")
            true
        } catch (e: Exception) {
            TangemLogger.e("Failed to generate device key", e)
            false
        }
    }

    override suspend fun getPublicKeyEncoded(): Option<ByteArray> = withContext(dispatchers.io) {
        Option.catch(
            recover = { e ->
                TangemLogger.e("Failed to get device public key", e)
                None
            },
            f = { keyInUseLock.read { getEncodedPublicKeyBytes(activeAlias()) } },
        )
    }

    override suspend fun <T> withKey(block: (DeviceKey) -> T): T = withContext(dispatchers.io) {
        keyInUseLock.read { block(KeystoreDeviceKey(alias = activeAlias())) }
    }

    override suspend fun signDer(data: ByteArray): ByteArray = withContext(dispatchers.io) {
        keyInUseLock.read { computeDerSignature(data, ::activeAlias) }
    }

    override suspend fun isMigrationRequired(): Boolean = withContext(dispatchers.io) {
        try {
            val legacyKey = keyStore.getKey(LEGACY_KEY_ALIAS, null) as? PrivateKey ?: return@withContext false
            strongBoxKeyDetector.isInStrongBox(legacyKey)
        } catch (e: Exception) {
            TangemLogger.e("Failed to inspect the device key", e)
            false
        }
    }

    override suspend fun getMigrationPublicKeyEncoded(): Option<ByteArray> = withContext(dispatchers.io) {
        Option.catch(
            recover = { e ->
                TangemLogger.e("Failed to prepare the device key to migrate to", e)
                None
            },
            f = {
                if (!keyStore.containsAlias(KEY_ALIAS)) {
                    generateKey()
                    TangemLogger.i("Device key to migrate to generated")
                }
                getEncodedPublicKeyBytes(KEY_ALIAS)
            },
        )
    }

    override suspend fun signDerWithMigrationKey(data: ByteArray): ByteArray = withContext(dispatchers.io) {
        computeDerSignature(data) { KEY_ALIAS }
    }

    override suspend fun hasPendingMigration(): Boolean = withContext(dispatchers.io) {
        try {
            keyStore.containsAlias(LEGACY_KEY_ALIAS) && keyStore.containsAlias(KEY_ALIAS)
        } catch (e: Exception) {
            TangemLogger.e("Failed to inspect the device key", e)
            false
        }
    }

    override suspend fun completeMigration() {
        withContext(dispatchers.io) {
            keyInUseLock.write {
                check(keyStore.containsAlias(KEY_ALIAS)) { "No device key to migrate to" }
                if (keyStore.containsAlias(LEGACY_KEY_ALIAS)) {
                    keyStore.deleteEntry(LEGACY_KEY_ALIAS)
                    TangemLogger.i("Device key migrated")
                }
            }
        }
    }

    private fun activeAlias(): String = if (keyStore.containsAlias(LEGACY_KEY_ALIAS)) LEGACY_KEY_ALIAS else KEY_ALIAS

    private fun computeDerSignature(data: ByteArray, alias: () -> String): ByteArray {
        return try {
            val privateKey = keyStore.getKey(alias(), null)
                ?: throw DeviceKeySigningException("Device key not found")

            Signature.getInstance(SIGNATURE_ALGORITHM).apply {
                initSign(privateKey as PrivateKey)
                update(data)
            }.sign()
        } catch (e: DeviceKeySigningException) {
            TangemLogger.e("Device key signing failed", e)
            throw e
        } catch (e: Exception) {
            TangemLogger.e("Device key signing failed", e)
            throw DeviceKeySigningException("Signing failed", e)
        }
    }

    private fun generateKey() {
        val generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, KEYSTORE_PROVIDER)
        generator.initialize(buildKeyGenSpec())
        generator.generateKeyPair()
    }

    private fun buildKeyGenSpec(): KeyGenParameterSpec {
        return KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY,
        )
            .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
            .setDigests(KeyProperties.DIGEST_SHA256)
            .setUserAuthenticationRequired(false)
            .build()
    }

    /** X.509 `SubjectPublicKeyInfo` (DER) encoding — sent as `devicePublicKey` and parsed server-side. */
    private fun getEncodedPublicKeyBytes(alias: String): ByteArray {
        val cert = checkNotNull(keyStore.getCertificate(alias)) { "Device key not found" }
        return cert.publicKey.encoded
    }

    /** Raw uncompressed EC point (0x04 || x || y) sliced from the SPKI encoding — used for the DPoP JWK. */
    private fun getPublicKeyRawPointBytes(alias: String): ByteArray {
        val encoded = getEncodedPublicKeyBytes(alias)
        check(encoded.size >= EC_UNCOMPRESSED_POINT_SIZE) {
            "Invalid encoded public key: expected at least $EC_UNCOMPRESSED_POINT_SIZE bytes, got ${encoded.size}"
        }
        val point = encoded.copyOfRange(encoded.size - EC_UNCOMPRESSED_POINT_SIZE, encoded.size)
        check(point[0] == UNCOMPRESSED_POINT_PREFIX) {
            "Invalid EC public key: expected uncompressed point prefix 0x04, got 0x${"%02x".format(point[0])}"
        }
        return point
    }

    private inner class KeystoreDeviceKey(private val alias: String) : DeviceKey {

        override fun getPublicKeyRawPoint(): ByteArray = getPublicKeyRawPointBytes(alias)

        override fun sign(data: ByteArray): ByteArray = Secp256r1.toByte64(computeDerSignature(data) { alias })
    }

    private companion object {
        const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        const val LEGACY_KEY_ALIAS = "tangem_device_key"
        const val KEY_ALIAS = "tangem_device_tee_key"
        const val SIGNATURE_ALGORITHM = "SHA256withECDSA"
        const val EC_UNCOMPRESSED_POINT_SIZE = 65
        const val UNCOMPRESSED_POINT_PREFIX = 0x04.toByte()
    }
}