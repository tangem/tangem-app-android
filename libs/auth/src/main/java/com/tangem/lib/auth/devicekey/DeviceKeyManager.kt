package com.tangem.lib.auth.devicekey

import arrow.core.Option

/**
 * Manages a device-bound secp256r1 keypair in Android Keystore (TEE).
 * The private key never leaves the secure hardware.
 */
interface DeviceKeyManager {

    /**
     * Ensures the device keypair exists. Generates one if missing.
     * Never throws — generation failures are logged and reported via the return value.
     * @return `true` if a new keypair was generated, `false` if it already existed or generation failed
     */
    suspend fun generateIfMissing(): Boolean

    /**
     * X.509 `SubjectPublicKeyInfo` (DER) encoding of the device public key — the form the auth
     * service parses via `X509EncodedKeySpec`. Use this for the `devicePublicKey` field of auth
     * requests (nonce / register / authenticate) and for signed-payload canonicalisation.
     * @return the SPKI-encoded key, or [arrow.core.None] if it cannot be read.
     */
    suspend fun getPublicKeyEncoded(): Option<ByteArray>

    /**
     * Runs [block] with the device key in use. The public key [block] reads and the signatures it makes come from one
     * key: [completeMigration] waits for [block] to return before it swaps the key.
     * @throws DeviceKeySigningException if the key manager is disabled
     */
    suspend fun <T> withKey(block: (DeviceKey) -> T): T

    /**
     * Signs [data] with SHA256withECDSA and returns the signature in ASN.1 **DER** form
     * (`SEQUENCE { INTEGER r, INTEGER s }`) — the form `java.security.Signature.verify` expects.
     * Use this for the `/register` and `/authenticate` payload signature the auth service verifies.
     * @throws DeviceKeySigningException if signing fails
     */
    suspend fun signDer(data: ByteArray): ByteArray

    /**
     * Whether the device key is one an older app version generated in StrongBox, to be moved to a TEE key through
     * the backend. Stays `true` until [completeMigration]. Returns `false` if the key can't be inspected.
     */
    suspend fun isMigrationRequired(): Boolean

    /**
     * SPKI encoding of the TEE key the device migrates to. Generated on the first call and reused until
     * [completeMigration], so a retried migration presents the same key.
     * @return the SPKI-encoded key, or [arrow.core.None] if it cannot be generated or read.
     */
    suspend fun getMigrationPublicKeyEncoded(): Option<ByteArray>

    /**
     * Like [signDer], with the key the device migrates to.
     * @throws DeviceKeySigningException if signing fails
     */
    suspend fun signDerWithMigrationKey(data: ByteArray): ByteArray

    /** Whether the key the device migrates to exists while the StrongBox key is still in use. */
    suspend fun hasPendingMigration(): Boolean

    /**
     * Puts the key the device migrated to in use by deleting the StrongBox key. Irreversible: call it only once the
     * backend has moved the device to the new key.
     * @throws IllegalStateException if there is no key to migrate to
     */
    suspend fun completeMigration()
}