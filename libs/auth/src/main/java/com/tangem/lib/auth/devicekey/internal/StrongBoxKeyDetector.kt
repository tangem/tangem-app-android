package com.tangem.lib.auth.devicekey.internal

import android.content.pm.PackageManager
import android.os.Build
import android.security.keystore.KeyInfo
import android.security.keystore.KeyProperties
import java.security.KeyFactory
import java.security.PrivateKey

internal fun interface StrongBoxKeyDetector {

    fun isInStrongBox(key: PrivateKey): Boolean
}

internal class AndroidStrongBoxKeyDetector(
    private val packageManager: PackageManager,
) : StrongBoxKeyDetector {

    override fun isInStrongBox(key: PrivateKey): Boolean = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val keyInfo = KeyFactory.getInstance(key.algorithm, KEYSTORE_PROVIDER).getKeySpec(key, KeyInfo::class.java)
            keyInfo.securityLevel == KeyProperties.SECURITY_LEVEL_STRONGBOX
        }
        // KeyInfo can't tell StrongBox from TEE before Android 12, and older app versions put the key in StrongBox
        // whenever the device had one
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.P -> {
            packageManager.hasSystemFeature(PackageManager.FEATURE_STRONGBOX_KEYSTORE)
        }
        else -> false
    }

    private companion object {
        const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    }
}