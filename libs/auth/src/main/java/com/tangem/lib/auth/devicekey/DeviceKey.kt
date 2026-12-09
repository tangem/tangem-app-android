package com.tangem.lib.auth.devicekey

/** The device key in use, as [DeviceKeyManager.withKey] hands it to its block. Valid only inside that block. */
interface DeviceKey {

    /**
     * Raw uncompressed EC point (0x04 || x || y, 65 bytes) of the public key. Use this to build the DPoP proof JWK,
     * where the `x` / `y` coordinates are sliced out directly.
     * @throws IllegalStateException if the key can't be read
     */
    fun getPublicKeyRawPoint(): ByteArray

    /**
     * Signs [data] with SHA256withECDSA and returns the signature as raw 64-byte `r || s` (each component zero-padded
     * to 32 bytes) — the form JOSE/JWS (ES256) expects. Use this for the DPoP proof.
     * @throws DeviceKeySigningException if signing fails
     */
    fun sign(data: ByteArray): ByteArray
}