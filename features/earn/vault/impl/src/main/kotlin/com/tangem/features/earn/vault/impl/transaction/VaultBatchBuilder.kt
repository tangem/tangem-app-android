package com.tangem.features.earn.vault.impl.transaction

import arrow.core.Either
import arrow.core.raise.Raise
import arrow.core.raise.either
import arrow.core.raise.ensure
import arrow.core.raise.ensureNotNull
import com.tangem.blockchain.blockchains.ethereum.EthereumTransactionExtras
import com.tangem.blockchain.blockchains.ethereum.tokenmethods.WrappedNativeDepositCallData
import com.tangem.blockchain.blockchains.ethereum.tokenmethods.WrappedNativeWithdrawCallData
import com.tangem.blockchain.common.Amount
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchain.common.TransactionData
import com.tangem.blockchain.common.smartcontract.CompiledSmartContractCallData
import com.tangem.blockchain.common.smartcontract.SmartContractCallData
import com.tangem.blockchain.common.transaction.Fee
import com.tangem.blockchain.common.transaction.withGasLimit
import com.tangem.domain.earn.vault.models.EarnVaultDepositPreparation
import com.tangem.domain.earn.vault.models.EarnVaultMarket
import com.tangem.domain.earn.vault.models.EarnVaultMode
import com.tangem.domain.earn.vault.models.EarnVaultStep
import com.tangem.domain.earn.vault.models.EarnVaultStepType
import com.tangem.domain.earn.vault.models.EarnVaultWithdrawPreparation
import com.tangem.utils.logging.TangemLogger
import java.math.BigDecimal
import java.math.BigInteger
import javax.inject.Inject

/** Adds the app's own native wrap/unwrap around the backend steps */
internal class VaultBatchBuilder @Inject constructor() {

    fun deposit(
        preparation: EarnVaultDepositPreparation,
        market: EarnVaultMarket,
        blockchain: Blockchain,
        owner: String,
        fee: Fee.Ethereum,
    ): Either<VaultTxError.Unverified, List<VaultStepTransaction>> = build("deposit") {
        val chainId = chainIdOf(blockchain)
        val wrapping = nativeWrapping(market, blockchain)
        val wrapSteps = wrapping?.let { native ->
            listOf(
                Step(
                    type = EarnVaultStepType.WRAP,
                    to = native.token,
                    callData = WrappedNativeDepositCallData,
                    value = preparation.amount,
                    gasLimit = native.wrapGasLimit,
                ),
            )
        }.orEmpty()

        transactions(
            steps = wrapSteps + backendSteps(preparation.batch.steps),
            chainId = chainId,
            blockchain = blockchain,
            owner = owner,
            fee = fee,
        )
    }

    fun withdraw(
        preparation: EarnVaultWithdrawPreparation,
        market: EarnVaultMarket,
        blockchain: Blockchain,
        owner: String,
        fee: Fee.Ethereum,
    ): Either<VaultTxError.Unverified, List<VaultStepTransaction>> = build("withdrawal") {
        val chainId = chainIdOf(blockchain)
        val wrapping = nativeWrapping(market, blockchain)
        val unwrapSteps = if (preparation.batch.mode == EarnVaultMode.INSTANT && wrapping != null) {
            val unwrapAmount = ensureNotNull(preparation.unwrapAmount) {
                VaultTxError.Unverified("missing unwrap amount")
            }
            listOf(unwrapStep(wrapping, unwrapAmount, blockchain))
        } else {
            emptyList()
        }

        transactions(
            steps = backendSteps(preparation.batch.steps) + unwrapSteps,
            chainId = chainId,
            blockchain = blockchain,
            owner = owner,
            fee = fee,
        )
    }

    /** The wrapped coin a queued withdrawal paid out, unwrapped on its own: the backend prepares no steps for it */
    fun unwrap(
        market: EarnVaultMarket,
        blockchain: Blockchain,
        owner: String,
        amount: BigDecimal,
        fee: Fee.Ethereum,
    ): Either<VaultTxError.Unverified, List<VaultStepTransaction>> = build("unwrap") {
        val chainId = chainIdOf(blockchain)
        val wrapping = ensureNotNull(nativeWrapping(market, blockchain)) {
            VaultTxError.Unverified("market does not wrap native")
        }

        transactions(
            steps = listOf(unwrapStep(wrapping, amount, blockchain)),
            chainId = chainId,
            blockchain = blockchain,
            owner = owner,
            fee = fee,
        )
    }

    private fun Raise<VaultTxError.Unverified>.unwrapStep(
        wrapping: NativeWrapping,
        amount: BigDecimal,
        blockchain: Blockchain,
    ): Step {
        ensure(amount.signum() > 0) { VaultTxError.Unverified("unwrap amount is not positive") }
        return Step(
            type = EarnVaultStepType.UNWRAP,
            to = wrapping.token,
            callData = WrappedNativeWithdrawCallData(Amount(amount, blockchain)),
            value = BigDecimal.ZERO,
            gasLimit = wrapping.unwrapGasLimit,
        )
    }

    private fun build(
        operation: String,
        block: Raise<VaultTxError.Unverified>.() -> List<VaultStepTransaction>,
    ): Either<VaultTxError.Unverified, List<VaultStepTransaction>> = either(block)
        .onLeft { error -> TangemLogger.e("Vault $operation transactions rejected: ${error.reason}") }

    private fun Raise<VaultTxError.Unverified>.chainIdOf(blockchain: Blockchain): Long =
        ensureNotNull(blockchain.getChainId()) { VaultTxError.Unverified("unsupported blockchain") }

    private fun Raise<VaultTxError.Unverified>.nativeWrapping(
        market: EarnVaultMarket,
        blockchain: Blockchain,
    ): NativeWrapping? {
        if (!market.isWrapNative) return null

        ensure(market.token.contractAddress == null && market.token.decimals == blockchain.decimals()) {
            VaultTxError.Unverified("wrapped token is not the native coin")
        }
        return NativeWrapping(
            token = ensureNotNull(market.wrappedTokenAddress) { VaultTxError.Unverified("missing wrapped token") },
            wrapGasLimit = ensureNotNull(market.wrapGasLimit) { VaultTxError.Unverified("missing wrap gas limit") },
            unwrapGasLimit = ensureNotNull(market.unwrapGasLimit) {
                VaultTxError.Unverified("missing unwrap gas limit")
            },
        )
    }

    private fun backendSteps(steps: List<EarnVaultStep>): List<Step> = steps.map { step ->
        Step(
            type = step.type,
            to = step.to,
            callData = CompiledSmartContractCallData(step.data),
            value = BigDecimal.ZERO,
            gasLimit = step.gasLimit,
            chainId = step.chainId,
        )
    }

    private fun Raise<VaultTxError.Unverified>.transactions(
        steps: List<Step>,
        chainId: Long,
        blockchain: Blockchain,
        owner: String,
        fee: Fee.Ethereum,
    ): List<VaultStepTransaction> {
        ensure(fee !is Fee.Ethereum.TokenCurrency) { VaultTxError.Unverified("unsupported fee") }
        return steps.map { step ->
            ensure(step.chainId == null || step.chainId == chainId) {
                VaultTxError.Unverified("unexpected chain ${step.chainId}")
            }
            VaultStepTransaction(
                type = step.type,
                transaction = TransactionData.Uncompiled(
                    amount = Amount(step.value, blockchain),
                    fee = ensureNotNull(fee.withGasLimit(step.gasLimit)) { VaultTxError.Unverified("unsupported fee") },
                    sourceAddress = owner,
                    destinationAddress = step.to,
                    extras = EthereumTransactionExtras(
                        callData = step.callData,
                        gasLimit = step.gasLimit,
                        nonce = null,
                    ),
                ),
            )
        }
    }

    private class NativeWrapping(val token: String, val wrapGasLimit: BigInteger, val unwrapGasLimit: BigInteger)

    private class Step(
        val type: EarnVaultStepType,
        val to: String,
        val callData: SmartContractCallData,
        val value: BigDecimal,
        val gasLimit: BigInteger,
        val chainId: Long? = null,
    )
}