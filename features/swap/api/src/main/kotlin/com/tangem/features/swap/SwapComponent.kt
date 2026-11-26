package com.tangem.features.swap

import com.tangem.features.swap.SwapFeatureEntry.AccountFlow
import com.tangem.core.decompose.factory.ComponentFactory
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId
import java.math.BigDecimal

interface SwapComponent : ComposableContentComponent {

    /**
     * @property intentId the MCP exchange intent this swap fulfils. Sent with the swap's exchange-data requests, so
     *   Express links the resulting transaction to the intent, for as long as this swap screen stays open.
     */
    data class Params(
        val userWalletId: UserWalletId,
        val fromCryptoCurrency: CryptoCurrency? = null,
        val screenSource: String,
        val fromCurrencyPosition: CurrencyPosition = CurrencyPosition.ANY,
        val accountFlow: AccountFlow? = null,
        val toCryptoCurrency: CryptoCurrency? = null,
        val fromAmount: BigDecimal? = null,
        val providerId: String? = null,
        val intentId: String? = null,
    ) {
        /** Preferred position of the pre-selected currency on the swap screen. */
        enum class CurrencyPosition {
            /** Force-place as the FROM (send) currency. */
            FROM,
            /** Force-place as the TO (receive) currency. */
            TO,
            /** Auto-determine position based on availability and balance. */
            ANY,
        }
    }

    interface Factory : ComponentFactory<Params, SwapComponent>
}