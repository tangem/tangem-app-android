package com.tangem.features.tangempay.withdraw.bank.model

import com.tangem.blockchainsdk.utils.toBlockchain
import com.tangem.domain.models.account.MoneyAccountStatusValue
import com.tangem.domain.models.account.PaymentAccountStatusValue
import com.tangem.domain.models.account.PaymentNetworkStatus
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.moneyaccount.flow.MoneyAccountStatusSupplier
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
) {

    fun observe(account: BankWithdrawSourceAccount, offramp: BankOfframpOptions): Flow<BankWithdrawAvailability> =
        when (account) {
            is BankWithdrawSourceAccount.Payment -> observePaymentAccount(account.userWalletId, offramp)
            is BankWithdrawSourceAccount.Money -> observeMoneyAccount(account, offramp)
        }

    private fun observePaymentAccount(
        userWalletId: UserWalletId,
        offramp: BankOfframpOptions,
    ): Flow<BankWithdrawAvailability> = paymentAccountStatusSupplier(userWalletId)
        .filterNot { status -> status.value is PaymentAccountStatusValue.Loading }
        .map { status ->
            val networks = status.networksOrNull() ?: return@map BankWithdrawAvailability.Unavailable
            val heldStatuses = networks.filterIsInstance<PaymentNetworkStatus.Available>().flatMap { network ->
                network.cryptoCurrencyStatuses.map { currencyStatus -> network to currencyStatus }
            }
            val sources = heldStatuses.mapNotNull { (network, currencyStatus) ->
                currencyStatus.toWithdrawSource(
                    network = network.network,
                    chainId = network.chainId,
                    offramp = offramp,
                    fiatBalance = currencyStatus.value.fiatAmount,
                )
            }
            // Without a token, or with one that has no fiat value, an empty list does not prove an empty account.
            val isEveryBalanceKnown = heldStatuses.isNotEmpty() &&
                heldStatuses.all { (_, currencyStatus) -> currencyStatus.value.fiatAmount != null }
            if (sources.isEmpty() && !isEveryBalanceKnown) return@map BankWithdrawAvailability.Unavailable
            BankWithdrawOptionsFactory.create(
                destinations = offramp.destinations,
                sources = sources,
                balanceCurrencyCode = status.balanceOrNull()?.fiatBalance?.currency,
                isLimitedPerRail = false,
                isSpeiOffered = false,
            )
        }

    private fun observeMoneyAccount(
        account: BankWithdrawSourceAccount.Money,
        offramp: BankOfframpOptions,
    ): Flow<BankWithdrawAvailability> = moneyAccountStatusSupplier(account.userWalletId, account.currency)
        .map { status ->
            val active = status.value as? MoneyAccountStatusValue.Account.Active
                ?: return@map BankWithdrawAvailability.Unavailable
            if (active.isBankOfframpAvailable != true) return@map BankWithdrawAvailability.Unavailable
            val currencyStatus = active.cryptoCurrencyStatus ?: return@map BankWithdrawAvailability.Unavailable
            val network = active.cryptoCurrency.network
            val chainId = network.toBlockchain().getChainId()?.toLong()
                ?: return@map BankWithdrawAvailability.Unavailable
            val source = currencyStatus.toWithdrawSource(
                network = network,
                chainId = chainId,
                offramp = offramp,
                fiatBalance = currencyStatus.value.amount,
            )
            BankWithdrawOptionsFactory.create(
                destinations = offramp.destinations,
                sources = listOfNotNull(source),
                balanceCurrencyCode = active.balance?.currencyCode,
                isLimitedPerRail = true,
                isSpeiOffered = true,
                isEurAccount = account.isEurAccount,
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