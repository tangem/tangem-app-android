package com.tangem.features.moneyaccount.details

import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.moneyaccount.details.component.MoneyAccountDetailsAction
import com.tangem.features.moneyaccount.details.component.MoneyAccountDetailsRequester
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class DefaultMoneyAccountDetailsRequester @Inject constructor() : MoneyAccountDetailsRequester {

    private val pendingRequest = MutableStateFlow<Request?>(null)

    override fun request(userWalletId: UserWalletId, action: MoneyAccountDetailsAction) {
        pendingRequest.value = Request(userWalletId = userWalletId, action = action)
    }

    fun observe(userWalletId: UserWalletId): Flow<MoneyAccountDetailsAction> {
        return pendingRequest
            .filterNotNull()
            .filter { request -> request.userWalletId == userWalletId && pendingRequest.compareAndSet(request, null) }
            .map { request -> request.action }
    }

    private data class Request(
        val userWalletId: UserWalletId,
        val action: MoneyAccountDetailsAction,
    )
}