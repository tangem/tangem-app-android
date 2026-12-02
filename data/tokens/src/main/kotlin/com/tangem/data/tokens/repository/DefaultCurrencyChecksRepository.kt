package com.tangem.data.tokens.repository

import com.tangem.blockchain.blockchains.ethereum.eip1559.isGaslessTxSupported
import com.tangem.blockchain.blockchains.polkadot.ExistentialDepositProvider
import com.tangem.blockchain.common.FeeResourceAmountProvider
import com.tangem.blockchain.common.IncompleteBalanceProvider
import com.tangem.blockchain.common.MinimumSendAmountProvider
import com.tangem.blockchain.common.ReserveAmountProvider
import com.tangem.blockchain.common.UtxoAmountLimitProvider
import com.tangem.blockchainsdk.utils.toBlockchain
import com.tangem.common.getTotalStakingBalance
import com.tangem.data.tokens.converters.UtxoConverter
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.staking.model.stakingBalanceData
import com.tangem.domain.tokens.model.CurrencyAmount
import com.tangem.domain.tokens.model.blockchains.UtxoAmountLimit
import com.tangem.domain.tokens.model.warnings.CryptoCurrencyWarning
import com.tangem.domain.tokens.repository.CurrencyChecksRepository
import com.tangem.domain.transaction.MemoValidatorFacade
import com.tangem.domain.walletmanager.WalletManagersFacade
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.extensions.isZero
import com.tangem.utils.extensions.orZero
import kotlinx.coroutines.withContext
import java.math.BigDecimal

internal class DefaultCurrencyChecksRepository(
    private val walletManagersFacade: WalletManagersFacade,
    private val memoValidatorFacade: MemoValidatorFacade,
    private val coroutineDispatchers: CoroutineDispatcherProvider,
) : CurrencyChecksRepository {

    override suspend fun getExistentialDeposit(userWalletId: UserWalletId, network: Network): BigDecimal? {
        val manager = walletManagersFacade.getOrCreateWalletManager(
            userWalletId = userWalletId,
            network = network,
        )

        return if (manager is ExistentialDepositProvider) manager.getExistentialDeposit() else null
    }

    override suspend fun getDustValue(userWalletId: UserWalletId, network: Network): BigDecimal? {
        val manager = walletManagersFacade.getOrCreateWalletManager(
            userWalletId = userWalletId,
            network = network,
        )

        return manager?.dustValue
    }

    override suspend fun getReserveAmount(userWalletId: UserWalletId, network: Network): BigDecimal? {
        val manager = walletManagersFacade.getOrCreateWalletManager(
            userWalletId = userWalletId,
            network = network,
        )

        return if (manager is ReserveAmountProvider) manager.getReserveAmount() else null
    }

    override suspend fun getMinimumSendAmount(userWalletId: UserWalletId, network: Network): BigDecimal? {
        return withContext(coroutineDispatchers.io) {
            val manager = walletManagersFacade.getOrCreateWalletManager(
                userWalletId = userWalletId,
                network = network,
            )

            if (manager is MinimumSendAmountProvider) manager.getMinimumSendAmount() else null
        }
    }

    override fun isNetworkSupportedForGaslessTx(network: Network): Boolean {
        val blockchain = network.toBlockchain()
        return blockchain.isGaslessTxSupported
    }

    override suspend fun getFeeResourceAmount(userWalletId: UserWalletId, network: Network): CurrencyAmount? {
        val manager = walletManagersFacade.getOrCreateWalletManager(
            userWalletId = userWalletId,
            network = network,
        )

        return if (manager is FeeResourceAmountProvider) {
            val feeResource = manager.getFeeResource()
            CurrencyAmount(
                value = feeResource.value,
                maxValue = feeResource.maxValue,
            )
        } else {
            null
        }
    }

    override suspend fun getIncompleteBalanceWarning(
        userWalletId: UserWalletId,
        network: Network,
    ): CryptoCurrencyWarning.IncompleteBalance? {
        val manager = walletManagersFacade.getOrCreateWalletManager(
            userWalletId = userWalletId,
            network = network,
        )

        if (manager !is IncompleteBalanceProvider || !manager.isBalanceIncomplete) return null

        return CryptoCurrencyWarning.IncompleteBalance(
            unspentsLimit = manager.unspentsLimit,
            networkName = network.name,
            currencySymbol = network.currencySymbol,
        )
    }

    override suspend fun checkIfFeeResourceEnough(
        amount: BigDecimal,
        userWalletId: UserWalletId,
        network: Network,
    ): Boolean {
        val manager = walletManagersFacade.getOrCreateWalletManager(
            userWalletId = userWalletId,
            network = network,
        )

        return if (manager is FeeResourceAmountProvider) {
            manager.isFeeEnough(amount)
        } else {
            false
        }
    }

    override suspend fun checkIfAccountFunded(userWalletId: UserWalletId, network: Network, address: String): Boolean {
        val manager = walletManagersFacade.getOrCreateWalletManager(
            userWalletId = userWalletId,
            network = network,
        )

        return if (manager is ReserveAmountProvider) manager.isAccountFunded(address) else true
    }

    override suspend fun checkIfMemoRequired(network: Network, address: String): Boolean {
        return memoValidatorFacade.isMemoRequired(network, address)
    }

    override suspend fun checkUtxoAmountLimit(
        userWalletId: UserWalletId,
        network: Network,
        currency: CryptoCurrency,
        amount: BigDecimal,
        fee: BigDecimal,
    ): UtxoAmountLimit? {
        val manager = walletManagersFacade.getOrCreateWalletManager(
            userWalletId = userWalletId,
            network = network,
        )
        val utxoAmount = if (manager is UtxoAmountLimitProvider) {
            manager.checkUtxoAmountLimit(amount, fee)
        } else {
            null
        }
        return utxoAmount?.let(UtxoConverter()::convert)
    }

    override suspend fun getRentInfoWarning(
        userWalletId: UserWalletId,
        currencyStatus: CryptoCurrencyStatus,
    ): CryptoCurrencyWarning.Rent? {
        if (currencyStatus.currency !is CryptoCurrency.Coin) return null

        val rentData = walletManagersFacade.getRentInfo(userWalletId, currencyStatus.currency.network) ?: return null
        val balanceValue = currencyStatus.value as? CryptoCurrencyStatus.Loaded ?: return null
        val stakingBalance = balanceValue.stakingBalanceData
        val stakingTotalBalance = stakingBalance?.getTotalStakingBalance(
            blockchainId = currencyStatus.currency.network.rawId,
        ).orZero()
        return when {
            balanceValue.amount.isZero() && stakingTotalBalance.isZero() -> null
            balanceValue.amount < rentData.exemptionAmount && stakingTotalBalance.isZero() -> {
                CryptoCurrencyWarning.Rent(
                    rent = rentData.rent,
                    exemptionAmount = rentData.exemptionAmount,
                    cryptoCurrency = currencyStatus.currency,
                )
            }
            else -> null
        }
    }

    override suspend fun getRentExemptionError(
        userWalletId: UserWalletId,
        currencyStatus: CryptoCurrencyStatus?,
        balanceAfterTransaction: BigDecimal,
    ): CryptoCurrencyWarning.Rent? {
        if (currencyStatus == null) return null
        val rentData = walletManagersFacade.getRentInfo(userWalletId, currencyStatus.currency.network) ?: return null
        return when {
            balanceAfterTransaction <= BigDecimal.ZERO -> null
            balanceAfterTransaction < rentData.exemptionAmount -> {
                CryptoCurrencyWarning.Rent(
                    rent = rentData.rent,
                    exemptionAmount = rentData.exemptionAmount,
                    cryptoCurrency = currencyStatus.currency,
                )
            }
            else -> null
        }
    }
}