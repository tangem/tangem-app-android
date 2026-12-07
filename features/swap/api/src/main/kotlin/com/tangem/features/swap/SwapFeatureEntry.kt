package com.tangem.features.swap

import com.tangem.core.navigation.FeatureEntry
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.serialization.SerializedBigDecimal
import com.tangem.domain.models.wallet.UserWalletId

data class SwapFeatureEntry(
    val userWalletId: UserWalletId,
    val fromCryptoCurrency: CryptoCurrency? = null,
    val screenSource: String,
    val fromCurrencyPosition: CurrencyPosition = CurrencyPosition.ANY,
    val accountFlow: AccountFlow? = null,
    val toCryptoCurrency: CryptoCurrency? = null,
    val fromAmount: SerializedBigDecimal? = null,
    val providerId: String? = null,
    val intentId: String? = null,
) : FeatureEntry {
    enum class CurrencyPosition {
        FROM,
        TO,
        ANY,
    }

    /**
     * Explicit mode for account top-up / withdraw flows opened on the swap screen.
     * TopUp anchors the account as an abstract TO; Withdraw anchors it as the concrete FROM.
     * Single Payment account per wallet — resolved by userWalletId on the swap side, no id needed here.
     * PredictionWithdraw anchors the prediction account as the concrete FROM; the debit is not signed with
     * a wallet key but submitted as a signed batch through our backend.
     * PredictionTopUp anchors the prediction account as the concrete TO — its deposit token at the bridge
     * address — and is the only way the app funds that account through the swap screen.
     * CollectiblesWithdraw anchors the Collectibles vault's USDC as the concrete FROM; the vault is a program
     * account, so the debit is signed by the account's owner key, not by the token's own derivation.
     * MoneyTopUp anchors the Money account's USDC as the concrete TO at its deposit address.
     * MoneyWithdraw anchors the token of the Money account in [MoneyWithdraw.currency] as the concrete FROM, spent
     * with the wallet's key at the account's derivation path. A wallet holds one Money account per currency, and the
     * token the entry point passes may be a legacy one the account does not hold, so the currency names the account.
     */
    sealed interface AccountFlow {
        data object TopUp : AccountFlow

        data object Withdraw : AccountFlow

        data object PredictionWithdraw : AccountFlow

        data object PredictionTopUp : AccountFlow

        data object CollectiblesTopUp : AccountFlow

        data object CollectiblesWithdraw : AccountFlow

        data object MoneyTopUp : AccountFlow

        data class MoneyWithdraw(val currency: MoneyAccountCurrency) : AccountFlow
    }
}