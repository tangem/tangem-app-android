package com.tangem.features.commonfeatures.impl.portfolioselector.walletpicker

import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.commonfeatures.api.portfolioselector.WalletPickerRequester
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class WalletPickerRequesterProxy @Inject constructor() : WalletPickerRequester {

    val componentRequester = MutableStateFlow<WalletPickerRequester?>(null)

    override suspend fun pickWallet(enabledWalletIds: Set<UserWalletId>): UserWalletId? {
        return withTimeout(timeMillis = COMPONENT_WAIT_TIMEOUT_MS) {
            componentRequester.filterNotNull().first()
        }.pickWallet(enabledWalletIds)
    }

    private companion object {
        const val COMPONENT_WAIT_TIMEOUT_MS = 1_000L
    }
}