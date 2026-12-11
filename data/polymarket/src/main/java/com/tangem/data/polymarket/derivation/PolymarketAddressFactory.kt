package com.tangem.data.polymarket.derivation

import com.tangem.blockchain.common.Blockchain
import com.tangem.crypto.hdWallet.bip32.ExtendedPublicKey
import com.tangem.utils.extensions.toHexString
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Converts a secp256k1 [ExtendedPublicKey] into a Polygon ERC-55 checksummed address.
 */
@Singleton
class PolymarketAddressFactory @Inject constructor() {

    private val addressByPublicKey = ConcurrentHashMap<String, String>()

    fun createAddress(extendedPublicKey: ExtendedPublicKey): String {
        return addressByPublicKey.computeIfAbsent(extendedPublicKey.publicKey.toHexString()) {
            Blockchain.Polygon.makeAddressesFromExtendedPublicKey(
                extendedPublicKey = extendedPublicKey,
                rawPath = null,
                cachedIndex = null,
            ).address
        }
    }
}