package com.tangem.data.assetsdiscovery.store

import com.tangem.datasource.api.tangemTech.models.UserTokensResponse
import com.tangem.datasource.utils.AppDataStoreFactory
import com.tangem.datasource.utils.create
import com.tangem.domain.models.wallet.UserWalletId
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AssetsDiscoveryStoreFactory @Inject constructor(
    private val dataStoreFactory: AppDataStoreFactory,
) {

    private val stores = ConcurrentHashMap<String, AssetsDiscoveryStore>()

    fun provide(userWalletId: UserWalletId): AssetsDiscoveryStore {
        val userWalletStringId = userWalletId.formatted()
        return stores.computeIfAbsent(userWalletStringId) {
            DefaultAssetsDiscoveryStore(
                persistenceStore = dataStoreFactory.create(
                    defaultValue = emptyList<UserTokensResponse.Token>(),
                    fileName = "token_sync_$userWalletStringId",
                ),
            )
        }
    }

    private fun UserWalletId.formatted(): String = stringValue.lowercase()
}