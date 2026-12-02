package com.tangem.lib.auth.devicekey.internal

import arrow.core.None
import arrow.core.Option
import com.tangem.lib.auth.devicekey.DeviceKeyManager
import com.tangem.lib.auth.devicekey.DeviceKeySigningException

internal object DisabledDeviceKeyManager : DeviceKeyManager {

    override suspend fun generateIfMissing(): Boolean = false

    override suspend fun getPublicKeyEncoded(): Option<ByteArray> = None

    override suspend fun getPublicKeyRawPoint(): Option<ByteArray> = None

    override suspend fun sign(data: ByteArray): ByteArray {
        throw DeviceKeySigningException(
            "DeviceKeyManager is disabled: keystore is unavailable",
        )
    }

    override suspend fun signDer(data: ByteArray): ByteArray {
        throw DeviceKeySigningException(
            "DeviceKeyManager is disabled: keystore is unavailable",
        )
    }

    override suspend fun isMigrationRequired(): Boolean = false

    override suspend fun getMigrationPublicKeyEncoded(): Option<ByteArray> = None

    override suspend fun signDerWithMigrationKey(data: ByteArray): ByteArray {
        throw DeviceKeySigningException(
            "DeviceKeyManager is disabled: keystore is unavailable",
        )
    }

    override suspend fun hasPendingMigration(): Boolean = false

    override suspend fun completeMigration() {
        error("DeviceKeyManager is disabled: keystore is unavailable")
    }
}