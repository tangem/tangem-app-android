package com.tangem.features.earn.vault.impl.transaction

import arrow.core.Either
import arrow.core.raise.Raise
import arrow.core.raise.either
import arrow.core.raise.ensure
import arrow.core.raise.ensureNotNull
import com.tangem.blockchain.common.transaction.Fee
import com.tangem.blockchainsdk.utils.toBlockchain
import com.tangem.domain.earn.vault.EarnVaultContractReader
import com.tangem.domain.earn.vault.EarnVaultRepository
import com.tangem.domain.earn.vault.models.EarnVaultBatch
import com.tangem.domain.earn.vault.models.EarnVaultDepositPreparation
import com.tangem.domain.earn.vault.models.EarnVaultError
import com.tangem.domain.earn.vault.models.EarnVaultWithdrawPreparation
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.features.earn.vault.impl.supplier.VaultMarketState
import java.math.BigDecimal
import javax.inject.Inject

internal interface VaultTransactions {

    suspend fun prepareDeposit(
        userWallet: UserWallet,
        state: VaultMarketState,
        amount: BigDecimal,
    ): Either<VaultTxError, VerifiedVaultBatch.Deposit>

    suspend fun prepareWithdraw(
        userWallet: UserWallet,
        state: VaultMarketState,
        amount: BigDecimal?,
    ): Either<VaultTxError, VerifiedVaultBatch.Withdrawal>

    /** Unwraps what the wallet really holds, at most [owed]: the backend's figure may lag behind the chain */
    suspend fun prepareUnwrap(
        userWallet: UserWallet,
        state: VaultMarketState,
        owed: BigDecimal,
        batchId: String,
    ): Either<VaultTxError, VerifiedVaultBatch.Unwrap>

    fun build(batch: VerifiedVaultBatch, fee: Fee.Ethereum): Either<VaultTxError, List<VaultStepTransaction>>
}

internal class DefaultVaultTransactions @Inject constructor(
    private val repository: EarnVaultRepository,
    private val contractReader: EarnVaultContractReader,
    private val verifier: VaultBatchVerifier,
    private val builder: VaultBatchBuilder,
) : VaultTransactions {

    override suspend fun prepareDeposit(
        userWallet: UserWallet,
        state: VaultMarketState,
        amount: BigDecimal,
    ): Either<VaultTxError, VerifiedVaultBatch.Deposit> = either {
        val prepared = prepareVerified(
            userWallet = userWallet,
            state = state,
            prepare = { address ->
                repository.prepareDeposit(
                    userWalletId = userWallet.walletId,
                    marketId = state.market.id,
                    address = address,
                    amount = amount,
                )
            },
            batchOf = EarnVaultDepositPreparation::batch,
            expectationOf = { preparation, owner ->
                VaultBatchExpectation.Deposit(owner = owner, amount = preparation.amountUnits)
            },
        )
        VerifiedVaultBatch.Deposit(
            preparation = prepared.preparation,
            market = state.market,
            blockchain = state.currency.network.toBlockchain(),
            owner = prepared.owner,
        )
    }

    override suspend fun prepareWithdraw(
        userWallet: UserWallet,
        state: VaultMarketState,
        amount: BigDecimal?,
    ): Either<VaultTxError, VerifiedVaultBatch.Withdrawal> = either {
        val prepared = prepareVerified(
            userWallet = userWallet,
            state = state,
            prepare = { address ->
                repository.prepareWithdraw(
                    userWalletId = userWallet.walletId,
                    marketId = state.market.id,
                    address = address,
                    amount = amount,
                )
            },
            batchOf = EarnVaultWithdrawPreparation::batch,
            expectationOf = { preparation, owner ->
                VaultBatchExpectation.withdrawal(
                    mode = preparation.batch.mode,
                    owner = owner,
                    minAmount = preparation.minAmountUnits,
                )
            },
        )
        VerifiedVaultBatch.Withdrawal(
            preparation = prepared.preparation,
            market = state.market,
            blockchain = state.currency.network.toBlockchain(),
            owner = prepared.owner,
        )
    }

    override suspend fun prepareUnwrap(
        userWallet: UserWallet,
        state: VaultMarketState,
        owed: BigDecimal,
        batchId: String,
    ): Either<VaultTxError, VerifiedVaultBatch.Unwrap> = either {
        val address = ensureNotNull(state.address) { VaultTxError.MissingAddress }
        val wrappedToken = ensureNotNull(state.market.wrappedTokenAddress) {
            VaultTxError.Unverified("missing wrapped token")
        }
        val held = contractReader.getTokenBalance(
            userWalletId = userWallet.walletId,
            network = state.currency.network,
            tokenAddress = wrappedToken,
            owner = address,
            decimals = state.market.token.decimals,
        ).mapLeft { VaultTxError.BalanceUnavailable }.bind()
        val amount = owed.min(held)
        ensure(amount.signum() > 0) { VaultTxError.Unverified("nothing to unwrap") }

        VerifiedVaultBatch.Unwrap(
            market = state.market,
            blockchain = state.currency.network.toBlockchain(),
            owner = address,
            batchId = batchId,
            amount = amount,
        )
    }

    override fun build(
        batch: VerifiedVaultBatch,
        fee: Fee.Ethereum,
    ): Either<VaultTxError, List<VaultStepTransaction>> = when (batch) {
        is VerifiedVaultBatch.Deposit -> builder.deposit(
            preparation = batch.preparation,
            market = batch.market,
            blockchain = batch.blockchain,
            owner = batch.owner,
            fee = fee,
        )
        is VerifiedVaultBatch.Withdrawal -> builder.withdraw(
            preparation = batch.preparation,
            market = batch.market,
            blockchain = batch.blockchain,
            owner = batch.owner,
            fee = fee,
        )
        is VerifiedVaultBatch.Unwrap -> builder.unwrap(
            market = batch.market,
            blockchain = batch.blockchain,
            owner = batch.owner,
            amount = batch.amount,
            fee = fee,
        )
    }

    private suspend fun <P> Raise<VaultTxError>.prepareVerified(
        userWallet: UserWallet,
        state: VaultMarketState,
        prepare: suspend (address: String) -> Either<EarnVaultError, P>,
        batchOf: (P) -> EarnVaultBatch,
        expectationOf: (P, owner: String) -> VaultBatchExpectation,
    ): Prepared<P> {
        val address = ensureNotNull(state.address) { VaultTxError.MissingAddress }
        val preparation = prepare(address).mapLeft { VaultTxError.Backend(it) }.bind()
        val provisioner = provisionerOf(userWallet, state).bind()

        verifier.verify(
            batch = batchOf(preparation),
            market = state.market,
            provisioner = provisioner,
            expectation = expectationOf(preparation, address),
        ).bind()

        return Prepared(preparation = preparation, owner = address)
    }

    private suspend fun provisionerOf(userWallet: UserWallet, state: VaultMarketState): Either<VaultTxError, String> =
        contractReader.getProvisioner(userWallet.walletId, state.currency.network, state.market.vaultAddress)
            .mapLeft { VaultTxError.ProvisionerUnavailable }

    private data class Prepared<P>(val preparation: P, val owner: String)
}