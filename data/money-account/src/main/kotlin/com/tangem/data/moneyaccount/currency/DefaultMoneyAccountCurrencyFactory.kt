package com.tangem.data.moneyaccount.currency

import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchainsdk.utils.ExcludedBlockchains
import com.tangem.data.common.currency.CryptoCurrencyFactory
import com.tangem.data.common.network.NetworkFactory
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.common.wallets.getSyncStrict
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.moneyaccount.currency.MoneyAccountCurrencyFactory
import com.tangem.domain.moneyaccount.derivation.MONEY_ACCOUNT_DERIVATION_PATH
import com.tangem.domain.moneyaccount.derivation.MONEY_ACCOUNT_EUR_DERIVATION_PATH
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class DefaultMoneyAccountCurrencyFactory @Inject constructor(
    excludedBlockchains: ExcludedBlockchains,
    private val userWalletsListRepository: UserWalletsListRepository,
    private val networkFactory: NetworkFactory,
) : MoneyAccountCurrencyFactory {

    private val cryptoCurrencyFactory by lazy(mode = LazyThreadSafetyMode.NONE) {
        CryptoCurrencyFactory(excludedBlockchains)
    }

    override fun create(userWalletId: UserWalletId, currency: MoneyAccountCurrency): CryptoCurrency.Token {
        val userWallet = userWalletsListRepository.getSyncStrict(userWalletId)
        val token = TokenSpec.of(currency)
        val network = networkFactory.create(
            blockchain = token.blockchain,
            derivationPath = Network.DerivationPath.Custom(token.derivationRawPath),
            userWallet = userWallet,
        )
        return cryptoCurrencyFactory.createToken(
            network = requireNotNull(network) { "Unable to create ${token.blockchain} network for money account" },
            rawId = token.rawId,
            name = token.name,
            symbol = token.name,
            contractAddress = token.contractAddress,
            decimals = token.decimals,
        )
    }

    private data class TokenSpec(
        val blockchain: Blockchain,
        val derivationRawPath: String,
        val rawId: CryptoCurrency.RawID,
        val name: String,
        val contractAddress: String,
        val decimals: Int,
    ) {
        companion object {
            fun of(currency: MoneyAccountCurrency): TokenSpec = when (currency) {
                MoneyAccountCurrency.USD -> TokenSpec(
                    blockchain = Blockchain.Polygon,
                    derivationRawPath = MONEY_ACCOUNT_DERIVATION_PATH.rawPath,
                    rawId = MoneyAccountCurrencyFactory.USD_TOKEN_ID,
                    name = MoneyAccountCurrencyFactory.USD_TOKEN_NAME,
                    contractAddress = MoneyAccountCurrencyFactory.USD_TOKEN_CONTRACT_ADDRESS,
                    decimals = MoneyAccountCurrencyFactory.USD_TOKEN_DECIMALS,
                )
                MoneyAccountCurrency.EUR -> TokenSpec(
                    blockchain = Blockchain.Base,
                    derivationRawPath = MONEY_ACCOUNT_EUR_DERIVATION_PATH.rawPath,
                    rawId = MoneyAccountCurrencyFactory.EUR_TOKEN_ID,
                    name = MoneyAccountCurrencyFactory.EUR_TOKEN_NAME,
                    contractAddress = MoneyAccountCurrencyFactory.EUR_TOKEN_CONTRACT_ADDRESS,
                    decimals = MoneyAccountCurrencyFactory.EUR_TOKEN_DECIMALS,
                )
            }
        }
    }
}