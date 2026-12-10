package com.tangem.features.staking.impl.presentation.state.helpers

import arrow.core.getOrElse
import com.squareup.moshi.Moshi
import com.tangem.blockchain.blockchains.ethereum.models.EthereumCompiledTransaction
import com.tangem.blockchain.common.TransactionData
import com.tangem.blockchain.common.transaction.Fee
import com.tangem.blockchain.extensions.formatHex
import com.tangem.common.extensions.toHexString
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.staking.model.NetworkType
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.staking.CheckStakingTransactionUseCase
import com.tangem.domain.staking.StakingTransactionVerdict
import com.tangem.domain.staking.model.P2PEthPoolIntegration
import com.tangem.domain.staking.model.ethpool.P2PEthPoolStakingConfig
import com.tangem.domain.staking.model.ethpool.P2PEthPoolUnsignedTx
import com.tangem.domain.staking.model.stakekit.StakingError
import com.tangem.domain.staking.repositories.P2PEthPoolRepository
import com.tangem.domain.staking.toggles.StakingFeatureToggles
import com.tangem.domain.transaction.usecase.PrepareForSendUseCase
import com.tangem.domain.txhistory.usecase.GetExplorerTransactionUrlUseCase
import com.tangem.utils.Provider
import com.tangem.utils.extensions.orZero
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import java.math.BigInteger

@Suppress("LongParameterList")
internal class P2PEthPoolTransactionSender @AssistedInject constructor(
    private val transactionCreator: P2PEthPoolTransactionCreator,
    private val stakingBalanceUpdater: StakingBalanceUpdater.Factory,
    private val prepareForSendUseCase: PrepareForSendUseCase,
    private val getExplorerTransactionUrlUseCase: GetExplorerTransactionUrlUseCase,
    private val p2pEthPoolRepository: P2PEthPoolRepository,
    private val checkStakingTransactionUseCase: CheckStakingTransactionUseCase,
    private val stakingFeatureToggles: StakingFeatureToggles,
    @Assisted private val cryptoCurrencyStatusProvider: Provider<CryptoCurrencyStatus>,
    @Assisted private val userWallet: UserWallet,
    @Assisted private val integration: P2PEthPoolIntegration,
    @Assisted private val isAmountSubtractAvailable: Boolean,
) : StakingTransactionSender {

    // Re-read on every use so the sender never operates on a stale frozen snapshot (CRASHAND-53)
    private val cryptoCurrencyStatus: CryptoCurrencyStatus
        get() = cryptoCurrencyStatusProvider()

    private val balanceUpdater: StakingBalanceUpdater
        get() = stakingBalanceUpdater.create(cryptoCurrencyStatus, userWallet, integration)

    private var cachedVerdict: CachedVerdict? = null

    // P2P transactions are built locally, but the user still signs an EVM transaction, so scan it
    // with Blockaid (defense-in-depth) the same way StakeKit transactions are checked.
    override suspend fun validate(): StakingTransactionVerdict {
        val params = transactionCreator.extractParams(cryptoCurrencyStatus, isAmountSubtractAvailable)
            ?: return StakingTransactionVerdict.SAFE
        val verdict = checkTransaction(params) ?: return StakingTransactionVerdict.SAFE
        cachedVerdict = CachedVerdict(params, verdict)
        return verdict
    }

    private suspend fun checkTransaction(
        params: P2PEthPoolTransactionCreator.TransactionParams,
    ): StakingTransactionVerdict? {
        val unsignedTx = transactionCreator.createTransaction(cryptoCurrencyStatus, isAmountSubtractAvailable)
            .getOrElse { return null }
        val compiledTxJson = createCompiledTransactionJson(unsignedTx, params.sourceAddress)
        return checkStakingTransactionUseCase(
            network = NetworkType.ETHEREUM,
            accountAddress = params.sourceAddress,
            unsignedTransaction = compiledTxJson,
            token = cryptoCurrencyStatus.currency.symbol,
            blockchain = cryptoCurrencyStatus.currency.network.name,
            provider = integration.integrationId.value,
            integrationId = integration.integrationId,
        )
    }

    // send() rebuilds the transaction with a fresh nonce and fees, so only the rebuilt one may be trusted
    private fun cachedVerdictFor(params: P2PEthPoolTransactionCreator.TransactionParams): StakingTransactionVerdict? {
        if (stakingFeatureToggles.isTransactionValidationV2Enabled) return null
        return cachedVerdict?.takeIf { it.params == params }?.verdict
    }

    override suspend fun send(callbacks: StakingTransactionSender.Callbacks) {
        val params = transactionCreator.extractParams(cryptoCurrencyStatus, isAmountSubtractAvailable)
            ?: run {
                callbacks.onConstructError(
                    StakingError.DomainError("Invalid state for transaction"),
                )
                return
            }

        val unsignedTx = transactionCreator.createTransaction(cryptoCurrencyStatus, isAmountSubtractAvailable)
            .getOrElse { error ->
                callbacks.onConstructError(error)
                return
            }

        val builtFee = unsignedTx.toFee(integration)
        if (unsignedTx.exceedsBalance(builtFee)) {
            callbacks.onFeeIncreased(builtFee, false)
            return
        }

        val compiledTxJson = createCompiledTransactionJson(unsignedTx, params.sourceAddress)

        val verdict = cachedVerdictFor(params) ?: checkStakingTransactionUseCase(
            network = NetworkType.ETHEREUM,
            accountAddress = params.sourceAddress,
            unsignedTransaction = compiledTxJson,
            token = cryptoCurrencyStatus.currency.symbol,
            blockchain = cryptoCurrencyStatus.currency.network.name,
            provider = integration.integrationId.value,
            integrationId = integration.integrationId,
        )
        if (verdict == StakingTransactionVerdict.UNSAFE) {
            callbacks.onConstructError(
                StakingError.TransactionValidationFailed("Transaction blocked by security validation"),
            )
            return
        }

        val transactionData = TransactionData.Compiled(
            value = TransactionData.Compiled.Data.RawString(compiledTxJson),
        )

        val signedTxBytes = prepareForSendUseCase(
            transactionData = transactionData,
            userWallet = userWallet,
            network = cryptoCurrencyStatus.currency.network,
        ).getOrElse { error ->
            callbacks.onSendError(error)
            return
        }

        val signedTxHex = signedTxBytes.toHexString().lowercase().formatHex()

        p2pEthPoolRepository.broadcastTransaction(
            network = P2PEthPoolStakingConfig.activeNetwork,
            signedTransaction = signedTxHex,
        ).fold(
            ifLeft = { error ->
                callbacks.onConstructError(error)
            },
            ifRight = { broadcastResult ->
                val txUrl = getExplorerTransactionUrlUseCase(
                    txHash = broadcastResult.hash,
                    currency = cryptoCurrencyStatus.currency,
                ).getOrNull().orEmpty()

                balanceUpdater.updateAfterTransaction()
                callbacks.onSendSuccess(txUrl)
            },
        )
    }

    private fun P2PEthPoolUnsignedTx.exceedsBalance(fee: Fee): Boolean {
        val balance = cryptoCurrencyStatus.value.amount ?: return false
        val decimals = integration.integrationId.blockchain.decimals()
        return value.movePointLeft(decimals) + fee.amount.value.orZero() > balance
    }

    private fun createCompiledTransactionJson(unsignedTx: P2PEthPoolUnsignedTx, fromAddress: String): String {
        val compiledTx = EthereumCompiledTransaction(
            from = fromAddress,
            to = unsignedTx.to,
            data = unsignedTx.data,
            value = unsignedTx.value.toBigInteger().toHexString(),
            nonce = unsignedTx.nonce,
            chainId = unsignedTx.chainId.toLong(),
            gasLimit = unsignedTx.gasLimit.toBigInteger().toHexString(),
            gasPrice = null, // EIP-1559: gasPrice is null
            maxFeePerGas = unsignedTx.maxFeePerGas.toBigInteger().toHexString(),
            maxPriorityFeePerGas = unsignedTx.maxPriorityFeePerGas.toBigInteger().toHexString(),
            type = EIP_1559_TX_TYPE,
        )
        return ethereumCompiledTxAdapter.toJson(compiledTx)
    }

    private fun BigInteger.toHexString(): String {
        val hex = toString(HEX_RADIX)
        val paddedHex = if (hex.length % 2 != 0) "0$hex" else hex
        return HEX_PREFIX + paddedHex
    }

    private data class CachedVerdict(
        val params: P2PEthPoolTransactionCreator.TransactionParams,
        val verdict: StakingTransactionVerdict,
    )

    @AssistedFactory
    interface Factory {
        fun create(
            cryptoCurrencyStatusProvider: Provider<CryptoCurrencyStatus>,
            userWallet: UserWallet,
            integration: P2PEthPoolIntegration,
            isAmountSubtractAvailable: Boolean,
        ): P2PEthPoolTransactionSender
    }

    private companion object {
        const val HEX_PREFIX = "0x"
        const val HEX_RADIX = 16
        const val EIP_1559_TX_TYPE = 2

        val ethereumCompiledTxAdapter: com.squareup.moshi.JsonAdapter<EthereumCompiledTransaction> =
            Moshi.Builder().build().adapter(EthereumCompiledTransaction::class.java)
    }
}