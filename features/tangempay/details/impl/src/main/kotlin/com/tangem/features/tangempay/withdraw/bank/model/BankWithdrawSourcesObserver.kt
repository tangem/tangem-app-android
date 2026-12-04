package com.tangem.features.tangempay.withdraw.bank.model

import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.account.MoneyAccountStatusValue
import com.tangem.domain.models.account.PaymentAccountStatusValue
import com.tangem.domain.models.account.PaymentNetworkStatus
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.moneyaccount.MoneyAccountFeatureToggles
import com.tangem.domain.moneyaccount.flow.MoneyAccountStatusSupplier
import com.tangem.domain.tangempay.TangemPayCurrencyFactory
import com.tangem.domain.tangempay.flow.PaymentAccountStatusSupplier
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpOptions
import com.tangem.features.tangempay.common.balanceOrNull
import com.tangem.features.tangempay.common.networksOrNull
import com.tangem.features.tangempay.withdraw.bank.BankWithdrawSourceAccount
import com.tangem.utils.extensions.isPositive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterNot
import kotlinx.coroutines.flow.map
import java.math.BigDecimal
import javax.inject.Inject

internal class BankWithdrawSourcesObserver @Inject constructor(
    private val paymentAccountStatusSupplier: PaymentAccountStatusSupplier,
    private val moneyAccountStatusSupplier: MoneyAccountStatusSupplier,
    private val speiAvailability: BankWithdrawSpeiAvailability,
    private val moneyAccountFeatureToggles: MoneyAccountFeatureToggles,
) {

    fun observe(account: BankWithdrawSourceAccount, offramp: BankOfframpOptions): Flow<BankWithdrawOptions?> =
        when (account) {
            is BankWithdrawSourceAccount.Payment -> observePaymentAccount(account.userWalletId, offramp)
            is BankWithdrawSourceAccount.Money -> observeMoneyAccount(account, offramp)
        }

    private fun observePaymentAccount(
        userWalletId: UserWalletId,
        offramp: BankOfframpOptions,
    ): Flow<BankWithdrawOptions?> = paymentAccountStatusSupplier(userWalletId)
        .filterNot { status -> status.value is PaymentAccountStatusValue.Loading }
        .map { status ->
            val networks = status.networksOrNull() ?: return@map null
            BankWithdrawOptionsFactory.create(
                destinations = offramp.destinations,
                sources = networks.filterIsInstance<PaymentNetworkStatus.Available>().flatMap { network ->
                    network.cryptoCurrencyStatuses.mapNotNull { currencyStatus ->
                        currencyStatus.toWithdrawSource(
                            network = network.network,
                            chainId = network.chainId,
                            offramp = offramp,
                            fiatBalance = currencyStatus.value.fiatAmount,
                        )
                    }
                },
                balanceCurrencyCode = status.balanceOrNull()?.fiatBalance?.currency,
                isLimitedPerRail = false,
                isSpeiOffered = false,
            )
        }

    private fun observeMoneyAccount(
        account: BankWithdrawSourceAccount.Money,
        offramp: BankOfframpOptions,
    ): Flow<BankWithdrawOptions?> = moneyAccountStatusSupplier(account.userWalletId, MoneyAccountCurrency.USD)
        .map { status ->
            val active = status.value as? MoneyAccountStatusValue.Account.Active ?: return@map null
            if (active.isBankOfframpAvailable != true) return@map null
            val currencyStatus = active.cryptoCurrencyStatus
            BankWithdrawOptionsFactory.create(
                destinations = offramp.destinations,
                sources = listOfNotNull(
                    currencyStatus?.toWithdrawSource(
                        network = active.cryptoCurrency.network,
                        chainId = TangemPayCurrencyFactory.TOKEN_CHAIN_ID,
                        offramp = offramp,
                        fiatBalance = currencyStatus.value.amount,
                    ),
                ),
                balanceCurrencyCode = active.balance?.currencyCode,
                isLimitedPerRail = moneyAccountFeatureToggles.isMxnEnabled,
                isSpeiOffered = speiAvailability.isOffered(account),
            )
        }

    private fun CryptoCurrencyStatus.toWithdrawSource(
        network: Network,
        chainId: Long,
        offramp: BankOfframpOptions,
        fiatBalance: BigDecimal?,
    ): BankWithdrawSource? {
        val token = currency as? CryptoCurrency.Token ?: return null
        val positiveBalance = fiatBalance?.takeIf { it.isPositive() } ?: return null
        return BankWithdrawSource(
            network = network,
            chainId = chainId,
            token = token,
            fiatBalance = positiveBalance,
            isAvailable = offramp.sources.any { source ->
                source.chainId == chainId &&
                    source.tokens.any { it.contractAddress.equals(token.contractAddress, ignoreCase = true) }
            },
        )
    }
}