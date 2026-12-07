package com.tangem.store.features.adoffer.impl

import com.tangem.store.features.adoffer.api.AdOfferTesterTools
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

internal class DefaultAdOfferTesterTools @Inject constructor(
    private val keyStore: AdOfferKeyStore,
) : AdOfferTesterTools {

    override val storedKey: Flow<String?> = keyStore.observe()

    override suspend fun clearStoredKey() {
        keyStore.clear()
    }
}