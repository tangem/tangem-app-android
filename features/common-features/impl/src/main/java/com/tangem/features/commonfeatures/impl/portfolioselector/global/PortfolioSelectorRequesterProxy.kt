package com.tangem.features.commonfeatures.impl.portfolioselector.global

import com.tangem.domain.models.account.AccountId
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioSelectorRequester
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class PortfolioSelectorRequesterProxy @Inject constructor() : PortfolioSelectorRequester {

    val componentRequester = MutableStateFlow<PortfolioSelectorRequester?>(null)

    override suspend fun select(request: PortfolioSelectorRequester.Request): Set<AccountId> {
        return withTimeout(timeMillis = COMPONENT_WAIT_TIMEOUT_MS) {
            componentRequester.filterNotNull().first()
        }.select(request)
    }

    private companion object {
        const val COMPONENT_WAIT_TIMEOUT_MS = 1_000L
    }
}