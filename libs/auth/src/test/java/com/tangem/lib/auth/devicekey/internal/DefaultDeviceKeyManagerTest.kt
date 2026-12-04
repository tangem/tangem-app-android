package com.tangem.lib.auth.devicekey.internal

import android.security.keystore.KeyGenParameterSpec
import arrow.core.None
import com.google.common.truth.Truth.assertThat
import com.tangem.lib.auth.devicekey.DeviceKeySigningException
import com.tangem.test.core.ProvideTestModels
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkConstructor
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.cert.Certificate

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class DefaultDeviceKeyManagerTest {

    private val keyStore: KeyStore = mockk(relaxed = true)
    private val strongBoxKeyDetector: StrongBoxKeyDetector = mockk()
    private val dispatchers = TestingCoroutineDispatcherProvider()
    private val manager: DefaultDeviceKeyManager = DefaultDeviceKeyManager(keyStore, strongBoxKeyDetector, dispatchers)

    @BeforeEach
    fun setup() {
        clearMocks(keyStore, strongBoxKeyDetector)
    }

    @AfterEach
    fun teardown() {
        unmockkAll()
    }

    @Test
    fun `generateIfMissing returns false when key already exists`() = runTest {
        every { keyStore.containsAlias(KEY_ALIAS) } returns true

        val result = manager.generateIfMissing()

        assertThat(result).isFalse()
    }

    @Test
    fun `generateIfMissing returns false when generation fails`() = runTest {
        every { keyStore.containsAlias(KEY_ALIAS) } returns false

        val keyPairGenerator = mockk<KeyPairGenerator>(relaxed = true)
        every { keyPairGenerator.generateKeyPair() } throws RuntimeException("keystore unavailable")

        mockkStatic(KeyPairGenerator::class)
        every { KeyPairGenerator.getInstance("EC", "AndroidKeyStore") } returns keyPairGenerator

        val result = manager.generateIfMissing()

        assertThat(result).isFalse()
    }

    @Test
    fun `getPublicKeyEncoded returns full X509 SPKI encoding`() = runTest {
        val rawPoint = ByteArray(65) { (it + 1).toByte() }.apply { this[0] = 0x04 }
        val x509Header = ByteArray(26) { 0x30 }
        val encoded = x509Header + rawPoint

        val publicKey = mockk<java.security.PublicKey>()
        every { publicKey.encoded } returns encoded

        val cert = mockk<Certificate>()
        every { cert.publicKey } returns publicKey
        every { keyStore.getCertificate(KEY_ALIAS) } returns cert

        val result = manager.getPublicKeyEncoded()

        assertThat(result.getOrNull()).isEqualTo(encoded)
    }

    @Test
    fun `getPublicKeyEncoded returns None when certificate not found`() = runTest {
        every { keyStore.getCertificate(KEY_ALIAS) } returns null

        val result = manager.getPublicKeyEncoded()

        assertThat(result).isEqualTo(None)
    }

    @Test
    fun `getPublicKeyRawPoint returns last 65 bytes from encoded key`() = runTest {
        val rawPoint = ByteArray(65) { (it + 1).toByte() }.apply { this[0] = 0x04 }
        val x509Header = ByteArray(26) { 0x30 }
        val encoded = x509Header + rawPoint

        val publicKey = mockk<java.security.PublicKey>()
        every { publicKey.encoded } returns encoded

        val cert = mockk<Certificate>()
        every { cert.publicKey } returns publicKey
        every { keyStore.getCertificate(KEY_ALIAS) } returns cert

        val result = manager.getPublicKeyRawPoint()

        assertThat(result.getOrNull()).isEqualTo(rawPoint)
    }

    @Test
    fun `getPublicKeyRawPoint returns None when certificate not found`() = runTest {
        every { keyStore.getCertificate(KEY_ALIAS) } returns null

        val result = manager.getPublicKeyRawPoint()

        assertThat(result).isEqualTo(None)
    }

    @Test
    fun `getPublicKeyRawPoint returns None when point prefix is not uncompressed`() = runTest {
        val rawPoint = ByteArray(65) { (it + 1).toByte() }.apply { this[0] = 0x02 }
        val x509Header = ByteArray(26) { 0x30 }
        val encoded = x509Header + rawPoint

        val publicKey = mockk<java.security.PublicKey>()
        every { publicKey.encoded } returns encoded

        val cert = mockk<Certificate>()
        every { cert.publicKey } returns publicKey
        every { keyStore.getCertificate(KEY_ALIAS) } returns cert

        val result = manager.getPublicKeyRawPoint()

        assertThat(result).isEqualTo(None)
    }

    @Test
    fun `sign returns raw 64-byte signature`() = runTest {
        val data = "test data".toByteArray()
        val r = ByteArray(32) { 0x01 }
        val s = ByteArray(32) { 0x02 }
        val derSignature = buildDer(r, s)

        val privateKey = mockk<PrivateKey>()
        every { keyStore.getKey(KEY_ALIAS, null) } returns privateKey

        val javaSig = mockk<java.security.Signature>()
        every { javaSig.initSign(privateKey) } returns Unit
        every { javaSig.update(data) } returns Unit
        every { javaSig.sign() } returns derSignature

        mockkSignatureGetInstance(javaSig)

        val result = manager.sign(data)

        assertThat(result).hasLength(64)
        assertThat(result.copyOfRange(0, 32)).isEqualTo(r)
        assertThat(result.copyOfRange(32, 64)).isEqualTo(s)
    }

    @Test
    fun `signDer returns the DER signature unchanged`() = runTest {
        val data = "test data".toByteArray()
        val r = ByteArray(32) { 0x01 }
        val s = ByteArray(32) { 0x02 }
        val derSignature = buildDer(r, s)

        val privateKey = mockk<PrivateKey>()
        every { keyStore.getKey(KEY_ALIAS, null) } returns privateKey

        val javaSig = mockk<java.security.Signature>()
        every { javaSig.initSign(privateKey) } returns Unit
        every { javaSig.update(data) } returns Unit
        every { javaSig.sign() } returns derSignature

        mockkSignatureGetInstance(javaSig)

        val result = manager.signDer(data)

        assertThat(result).isEqualTo(derSignature)
    }

    @Test
    fun `sign throws DeviceKeySigningException when key not found`() = runTest {
        every { keyStore.getKey(KEY_ALIAS, null) } returns null

        val exception = assertThrows<DeviceKeySigningException> {
            manager.sign("data".toByteArray())
        }
        assertThat(exception.message).contains("Device key not found")
    }

    @Test
    fun `sign wraps unexpected exception in DeviceKeySigningException`() = runTest {
        val privateKey = mockk<PrivateKey>()
        every { keyStore.getKey(KEY_ALIAS, null) } returns privateKey

        val javaSig = mockk<java.security.Signature>()
        every { javaSig.initSign(privateKey) } throws RuntimeException("hardware error")

        mockkSignatureGetInstance(javaSig)

        val exception = assertThrows<DeviceKeySigningException> {
            manager.sign("data".toByteArray())
        }
        assertThat(exception.message).isEqualTo("Signing failed")
        assertThat(exception.cause).isInstanceOf(RuntimeException::class.java)
    }

    @Test
    fun `GIVEN no key WHEN generateIfMissing THEN key generated outside StrongBox`() = runTest {
        // Arrange
        every { keyStore.containsAlias(KEY_ALIAS) } returns false
        val spec = mockk<KeyGenParameterSpec>()
        val keyPairGenerator = mockKeyGeneration(spec)

        // Act
        val result = manager.generateIfMissing()

        // Assert
        assertThat(result).isTrue()
        verify(exactly = 0) { anyConstructed<KeyGenParameterSpec.Builder>().setIsStrongBoxBacked(any()) }
        verify(exactly = 1) {
            keyPairGenerator.initialize(spec)
            keyPairGenerator.generateKeyPair()
        }
    }

    @Test
    fun `GIVEN key of an older version WHEN generateIfMissing THEN no key generated`() = runTest {
        // Arrange
        every { keyStore.containsAlias(LEGACY_KEY_ALIAS) } returns true
        every { keyStore.containsAlias(KEY_ALIAS) } returns false
        mockkStatic(KeyPairGenerator::class)

        // Act
        val result = manager.generateIfMissing()

        // Assert
        assertThat(result).isFalse()
        verify(exactly = 0) { KeyPairGenerator.getInstance(any<String>(), any<String>()) }
    }

    @Test
    fun `GIVEN key of an older version WHEN signDer THEN signs with it`() = runTest {
        // Arrange
        val data = "test data".toByteArray()
        val derSignature = buildDer(ByteArray(32) { 0x01 }, ByteArray(32) { 0x02 })
        val legacyKey = mockk<PrivateKey>()
        every { keyStore.containsAlias(LEGACY_KEY_ALIAS) } returns true
        every { keyStore.getKey(LEGACY_KEY_ALIAS, null) } returns legacyKey
        val javaSig = mockk<java.security.Signature>()
        every { javaSig.initSign(legacyKey) } returns Unit
        every { javaSig.update(data) } returns Unit
        every { javaSig.sign() } returns derSignature
        mockkSignatureGetInstance(javaSig)

        // Act
        val result = manager.signDer(data)

        // Assert
        assertThat(result).isEqualTo(derSignature)
        verify(exactly = 0) { keyStore.getKey(KEY_ALIAS, any()) }
    }

    @Test
    fun `GIVEN migration pending WHEN getPublicKeyEncoded THEN returns the key of the older version`() = runTest {
        // Arrange
        val legacyEncoded = ByteArray(91) { 1 }
        every { keyStore.containsAlias(LEGACY_KEY_ALIAS) } returns true
        every { keyStore.containsAlias(KEY_ALIAS) } returns true
        every { keyStore.getCertificate(LEGACY_KEY_ALIAS) } returns certificateOf(legacyEncoded)
        every { keyStore.getCertificate(KEY_ALIAS) } returns certificateOf(ByteArray(91) { 2 })

        // Act
        val result = manager.getPublicKeyEncoded()

        // Assert
        assertThat(result.getOrNull()).isEqualTo(legacyEncoded)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun isMigrationRequired(model: MigrationRequiredModel) = runTest {
        // Arrange
        val legacyKey = mockk<PrivateKey>()
        every { keyStore.getKey(LEGACY_KEY_ALIAS, null) } returns legacyKey.takeIf { model.hasLegacyKey }
        every { strongBoxKeyDetector.isInStrongBox(legacyKey) } returns model.isInStrongBox

        // Act
        val result = manager.isMigrationRequired()

        // Assert
        assertThat(result).isEqualTo(model.expected)
    }

    @Test
    fun `GIVEN key can't be inspected WHEN isMigrationRequired THEN false`() = runTest {
        // Arrange
        val legacyKey = mockk<PrivateKey>()
        every { keyStore.getKey(LEGACY_KEY_ALIAS, null) } returns legacyKey
        every { strongBoxKeyDetector.isInStrongBox(legacyKey) } throws IllegalStateException("no KeyInfo")

        // Act
        val result = manager.isMigrationRequired()

        // Assert
        assertThat(result).isFalse()
    }

    @Test
    fun `GIVEN no key to migrate to WHEN getMigrationPublicKeyEncoded THEN generates it in TEE`() = runTest {
        // Arrange
        val encoded = ByteArray(91) { 2 }
        every { keyStore.containsAlias(KEY_ALIAS) } returns false
        every { keyStore.getCertificate(KEY_ALIAS) } returns certificateOf(encoded)
        val spec = mockk<KeyGenParameterSpec>()
        val keyPairGenerator = mockKeyGeneration(spec)

        // Act
        val result = manager.getMigrationPublicKeyEncoded()

        // Assert
        assertThat(result.getOrNull()).isEqualTo(encoded)
        verify(exactly = 0) { anyConstructed<KeyGenParameterSpec.Builder>().setIsStrongBoxBacked(any()) }
        verify(exactly = 1) {
            keyPairGenerator.initialize(spec)
            keyPairGenerator.generateKeyPair()
        }
    }

    @Test
    fun `GIVEN key to migrate to WHEN getMigrationPublicKeyEncoded THEN reuses it`() = runTest {
        // Arrange
        val encoded = ByteArray(91) { 2 }
        every { keyStore.containsAlias(KEY_ALIAS) } returns true
        every { keyStore.getCertificate(KEY_ALIAS) } returns certificateOf(encoded)
        mockkStatic(KeyPairGenerator::class)

        // Act
        val result = manager.getMigrationPublicKeyEncoded()

        // Assert
        assertThat(result.getOrNull()).isEqualTo(encoded)
        verify(exactly = 0) { KeyPairGenerator.getInstance(any<String>(), any<String>()) }
    }

    @Test
    fun `GIVEN migration pending WHEN signDerWithMigrationKey THEN signs with the key to migrate to`() = runTest {
        // Arrange
        val data = "test data".toByteArray()
        val derSignature = buildDer(ByteArray(32) { 0x01 }, ByteArray(32) { 0x02 })
        val migrationKey = mockk<PrivateKey>()
        every { keyStore.containsAlias(LEGACY_KEY_ALIAS) } returns true
        every { keyStore.getKey(KEY_ALIAS, null) } returns migrationKey
        val javaSig = mockk<java.security.Signature>()
        every { javaSig.initSign(migrationKey) } returns Unit
        every { javaSig.update(data) } returns Unit
        every { javaSig.sign() } returns derSignature
        mockkSignatureGetInstance(javaSig)

        // Act
        val result = manager.signDerWithMigrationKey(data)

        // Assert
        assertThat(result).isEqualTo(derSignature)
        verify(exactly = 0) { keyStore.getKey(LEGACY_KEY_ALIAS, any()) }
    }

    @ParameterizedTest
    @MethodSource("providePendingMigrationModels")
    fun hasPendingMigration(model: PendingMigrationModel) = runTest {
        // Arrange
        every { keyStore.containsAlias(LEGACY_KEY_ALIAS) } returns model.hasLegacyKey
        every { keyStore.containsAlias(KEY_ALIAS) } returns model.hasMigrationKey

        // Act
        val result = manager.hasPendingMigration()

        // Assert
        assertThat(result).isEqualTo(model.expected)
    }

    @Test
    fun `GIVEN migration pending WHEN completeMigration THEN deletes the key of the older version`() = runTest {
        // Arrange
        every { keyStore.containsAlias(LEGACY_KEY_ALIAS) } returns true
        every { keyStore.containsAlias(KEY_ALIAS) } returns true

        // Act
        manager.completeMigration()

        // Assert
        verify(exactly = 1) { keyStore.deleteEntry(LEGACY_KEY_ALIAS) }
        verify(exactly = 0) { keyStore.deleteEntry(KEY_ALIAS) }
    }

    @Test
    fun `GIVEN no key to migrate to WHEN completeMigration THEN throws and keeps the key in use`() = runTest {
        // Arrange
        every { keyStore.containsAlias(LEGACY_KEY_ALIAS) } returns true
        every { keyStore.containsAlias(KEY_ALIAS) } returns false

        // Act
        val error = runCatching { manager.completeMigration() }.exceptionOrNull()

        // Assert
        assertThat(error).isInstanceOf(IllegalStateException::class.java)
        verify(exactly = 0) { keyStore.deleteEntry(any()) }
    }

    private fun provideTestModels() = listOf(
        MigrationRequiredModel(
            name = "no key of an older version",
            hasLegacyKey = false,
            isInStrongBox = true,
            expected = false,
        ),
        MigrationRequiredModel(
            name = "older key in StrongBox",
            hasLegacyKey = true,
            isInStrongBox = true,
            expected = true,
        ),
        MigrationRequiredModel(
            name = "older key in TEE",
            hasLegacyKey = true,
            isInStrongBox = false,
            expected = false,
        ),
    )

    private fun providePendingMigrationModels() = listOf(
        PendingMigrationModel(name = "both keys", hasLegacyKey = true, hasMigrationKey = true, expected = true),
        PendingMigrationModel(name = "only older key", hasLegacyKey = true, hasMigrationKey = false, expected = false),
        PendingMigrationModel(name = "only new key", hasLegacyKey = false, hasMigrationKey = true, expected = false),
    )

    private fun mockKeyGeneration(spec: KeyGenParameterSpec): KeyPairGenerator {
        mockkConstructor(KeyGenParameterSpec.Builder::class)
        every {
            anyConstructed<KeyGenParameterSpec.Builder>().setAlgorithmParameterSpec(any())
        } answers { self as KeyGenParameterSpec.Builder }
        every { anyConstructed<KeyGenParameterSpec.Builder>().setDigests(any()) } answers {
            self as KeyGenParameterSpec.Builder
        }
        every { anyConstructed<KeyGenParameterSpec.Builder>().setUserAuthenticationRequired(any()) } answers {
            self as KeyGenParameterSpec.Builder
        }
        every { anyConstructed<KeyGenParameterSpec.Builder>().build() } returns spec
        val keyPairGenerator = mockk<KeyPairGenerator>(relaxed = true)
        mockkStatic(KeyPairGenerator::class)
        every { KeyPairGenerator.getInstance("EC", "AndroidKeyStore") } returns keyPairGenerator
        return keyPairGenerator
    }

    private fun certificateOf(encoded: ByteArray): Certificate {
        val publicKey = mockk<java.security.PublicKey>()
        every { publicKey.encoded } returns encoded
        val cert = mockk<Certificate>()
        every { cert.publicKey } returns publicKey
        return cert
    }

    private fun mockkSignatureGetInstance(mock: java.security.Signature) {
        io.mockk.mockkStatic(java.security.Signature::class)
        every { java.security.Signature.getInstance("SHA256withECDSA") } returns mock
    }

    private fun buildDer(r: ByteArray, s: ByteArray): ByteArray {
        val rTlv = byteArrayOf(0x02, r.size.toByte()) + r
        val sTlv = byteArrayOf(0x02, s.size.toByte()) + s
        val body = rTlv + sTlv
        return byteArrayOf(0x30, body.size.toByte()) + body
    }

    data class MigrationRequiredModel(
        val name: String,
        val hasLegacyKey: Boolean,
        val isInStrongBox: Boolean,
        val expected: Boolean,
    ) {
        override fun toString(): String = name
    }

    data class PendingMigrationModel(
        val name: String,
        val hasLegacyKey: Boolean,
        val hasMigrationKey: Boolean,
        val expected: Boolean,
    ) {
        override fun toString(): String = name
    }

    private companion object {
        const val KEY_ALIAS = "tangem_device_tee_key"
        const val LEGACY_KEY_ALIAS = "tangem_device_key"
    }
}